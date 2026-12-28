<script setup lang="ts">
import { computed, nextTick, onMounted, onUnmounted, ref, watch } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { message, Modal } from 'ant-design-vue'
import AppIcon from '@/components/AppIcon.vue'
import AppEditModal from '@/components/AppEditModal.vue'
import ProjectFileTree from '@/components/ProjectFileTree.vue'
import mascotAvatar from '@/assets/mascot-avatar.jpg'
import { useAppDisplay } from '@/composables/useAppDisplay'
import { highlightCode, codeKind } from '@/composables/useCodeHighlight'
import { burstAt } from '@/composables/useConfetti'
import { useProjectBuild } from '@/composables/useProjectBuild'
import { useUserStore } from '@/stores/user'
import {
  chatToGenCodeApi,
  deletePlatformAppApi,
  deployAppApi,
  downloadPlatformAppApi,
  getDeployStatusApi,
  getMessagesApi,
  getPlatformAppApi,
  getPlatformSourceApi,
  offlineAppApi,
  updatePlatformAppApi,
} from '@/api/app'
import type {
  AppFile,
  BuildStatus,
  ChatHistoryPage,
  ChatMessage,
  DeployStatus,
  DeployVO,
  PlatformApp,
  SseStatus,
  SseText,
  SseTool,
  ToolCallRecord,
} from '@/types/app'

const route = useRoute()
const router = useRouter()
const appId = Number(route.params.id)
const userStore = useUserStore()
const { formatTime, timeAgo, deployClass, modeText, modeClass, buildText, buildClass } = useAppDisplay()

const app = ref<PlatformApp | null>(null)
const messages = ref<ChatMessage[]>([])
const input = ref('')
const loaded = ref(false)
/** 对话历史加载状态：加载失败时展示顶部重试入口（不误触发自动发送 initPrompt） */
const historyError = ref(false)
const hasMore = ref(false)
const nextCursor = ref<number | null>(null)
const loadingMore = ref(false)
const loadMoreError = ref(false)
const HISTORY_PAGE_SIZE = 10
const generating = ref(false)
const stageText = ref('')
const errorText = ref('')
const genFailed = ref(false)
/** 本轮流式工具轨迹（仅用于归并「本次改动」文件清单与本地落库） */
const liveToolCalls = ref<ToolCallRecord[]>([])

/* ---- 生成中气泡内容块：文字段落 + 写入/修改文件的代码块（按发生顺序） ---- */
interface LiveTextBlock {
  type: 'text'
  key: string
  text: string
}

interface LiveCodeBlock {
  type: 'code'
  key: string
  tool: string
  path: string
  status: 'running' | 'success'
  action: FileChangeAction | null
  content: string
  html: string
}

type LiveBlock = LiveTextBlock | LiveCodeBlock

const liveBlocks = ref<LiveBlock[]>([])
let liveBlockSeq = 0
/** 本轮流式写入/修改后的文件内容快照（path → content） */
const liveFileContents = ref<Record<string, string>>({})
/** 消息 id → 该轮改动文件的内容快照（用于「本次改动」卡片展开代码；刷新后回退到当前源码） */
const messageFileContents = ref<Record<number, Record<string, string>>>({})
const chatAutoFollow = ref(true)
const composerShake = ref(false)
let shakeTimer: ReturnType<typeof setTimeout> | undefined
let scrollRaf: number | null = null
let autoStarted = false

/* ==================== 构建状态 / 日志 / 预览地址 ==================== */
const {
  buildStatus,
  buildTime,
  buildError,
  logContent,
  logLoading,
  refreshStatus,
  refreshLog,
  startPolling,
  stopPolling,
  triggerBuild,
  fetchPreviewUrl,
} = useProjectBuild(appId, {
  onFinished: (status: BuildStatus) => {
    void handleBuildFinished(status)
  },
})
const building = computed(() => buildStatus.value === 'BUILDING')
const canBuild = computed(() => loaded.value && !building.value && !generating.value)

async function handleBuildFinished(status: BuildStatus) {
  try {
    app.value = await getPlatformAppApi(appId)
  } catch {
    // 请求层已提示
  }
  if (status === 'SUCCESS') {
    await loadPreview()
    message.success('项目构建成功，可以预览和部署啦')
  } else if (status === 'FAILED') {
    message.error('项目构建失败，请查看构建日志定位原因')
  }
}

async function handleBuild() {
  if (!canBuild.value) return
  const vo = await triggerBuild()
  if (!vo) return
  if (vo.buildStatus === 'BUILDING') {
    message.info('已开始构建，请稍候')
    rightTab.value = 'log'
    await refreshLog(true)
  }
}

/* ==================== 右侧页签：预览 / 源码 / 构建日志 ==================== */
type RightTab = 'preview' | 'source' | 'log'
const rightTab = ref<RightTab>('preview')
const rightTabs: { key: RightTab; label: string }[] = [
  { key: 'preview', label: '预览' },
  { key: 'source', label: '源码' },
  { key: 'log', label: '构建日志' },
]

function switchTab(tab: RightTab) {
  rightTab.value = tab
  if (tab === 'log') void refreshLog(true)
}

/* ---- 预览 ---- */
const previewUrl = ref('')
const previewKey = ref(0)
const previewLoading = ref(false)
const previewError = ref('')

async function loadPreview() {
  if (!app.value || app.value.codeGenType !== 'vue') return
  if (buildStatus.value !== 'SUCCESS') return
  previewLoading.value = true
  previewError.value = ''
  try {
    previewUrl.value = await fetchPreviewUrl()
    previewKey.value += 1
  } catch (e) {
    previewUrl.value = ''
    previewError.value = e instanceof Error ? e.message : '预览地址获取失败'
  } finally {
    previewLoading.value = false
  }
}

async function refreshPreview() {
  if (buildStatus.value !== 'SUCCESS') return
  await loadPreview()
  if (previewUrl.value) message.success('预览已刷新')
}

/* ---- 源码 ---- */
const sourceFiles = ref<AppFile[]>([])
const sourceLoading = ref(false)
const sourceError = ref(false)
const activeFile = ref('')

const activeFileContent = computed(
  () => sourceFiles.value.find((file) => file.path === activeFile.value)?.content || '',
)
const sourceFileMap = computed<Record<string, string>>(() => {
  const map: Record<string, string> = {}
  for (const file of sourceFiles.value) map[file.path] = file.content
  return map
})
const highlightedCode = computed(() =>
  highlightCode(activeFileContent.value, codeKind(activeFile.value)),
)
const activeLineCount = computed(() =>
  activeFileContent.value ? activeFileContent.value.split('\n').length : 0,
)

function pickDefaultFile(files: AppFile[]) {
  const preferred = ['src/views/HomeView.vue', 'src/App.vue', 'src/main.js', 'src/main.ts']
  for (const path of preferred) {
    if (files.some((file) => file.path === path)) return path
  }
  const vueFile = files.find((file) => file.path.endsWith('.vue'))
  return vueFile?.path || files[0]?.path || ''
}

async function loadSourceFiles() {
  sourceLoading.value = true
  sourceError.value = false
  try {
    const files = await getPlatformSourceApi(appId)
    sourceFiles.value = files
    if (!activeFile.value || !files.some((file) => file.path === activeFile.value)) {
      activeFile.value = pickDefaultFile(files)
    }
  } catch {
    sourceError.value = true
  } finally {
    sourceLoading.value = false
  }
}

function selectFile(path: string) {
  activeFile.value = path
}

async function copyText(text: string, tip: string) {
  try {
    if (navigator.clipboard?.writeText) {
      await navigator.clipboard.writeText(text)
    } else {
      const textarea = document.createElement('textarea')
      textarea.value = text
      textarea.style.position = 'fixed'
      textarea.style.opacity = '0'
      document.body.appendChild(textarea)
      textarea.select()
      document.execCommand('copy')
      document.body.removeChild(textarea)
    }
    message.success(tip)
  } catch {
    message.warning('复制失败，请手动复制')
  }
}

function copyActivePath() {
  if (activeFile.value) void copyText(activeFile.value, '路径已复制')
}

function copyActiveContent() {
  if (activeFileContent.value) void copyText(activeFileContent.value, '代码已复制')
}

/* ---- 构建日志 ---- */
const logAutoFollow = ref(true)

function onLogScroll() {
  const el = document.getElementById('project-log-box')
  if (!el) return
  logAutoFollow.value = el.scrollHeight - el.scrollTop - el.clientHeight <= 24
}

function scrollLogToBottom() {
  if (!logAutoFollow.value) return
  nextTick(() => {
    const el = document.getElementById('project-log-box')
    if (el) el.scrollTop = el.scrollHeight
  })
}

watch(logContent, () => scrollLogToBottom())

/* ==================== 对话历史 ==================== */
const meChar = computed(() => {
  const name = userStore.user?.userName || userStore.user?.userAccount || '我'
  return name.slice(0, 1).toUpperCase()
})

const userMsgOrder = computed(() => {
  const map = new Map<number, number>()
  let index = 0
  for (const msg of messages.value) {
    if (msg.role === 'user') {
      map.set(msg.id, index)
      index += 1
    }
  }
  return map
})

function userBubbleLabel(msg: ChatMessage) {
  return (userMsgOrder.value.get(msg.id) ?? 0) === 0 ? '我的需求' : '继续优化'
}

function isStreamingAssistant(msg: ChatMessage) {
  return msg.role === 'assistant' && msg.id < 0
}

/* ==================== 文件改动清单（只展示文件增删改，不暴露工具调用细节） ==================== */
type FileChangeAction = 'create' | 'modify' | 'delete'

interface FileChangeItem {
  path: string
  action: FileChangeAction
  running: boolean
}

const FILE_ACTION_TEXT: Record<FileChangeAction, string> = {
  create: '新增',
  modify: '修改',
  delete: '删除',
}

/** 历史消息改动卡的展开状态（未记录时：最新一条默认展开） */
const expandedChanges = ref<Record<number, boolean>>({})
const latestAssistantId = computed(() => {
  for (let i = messages.value.length - 1; i >= 0; i -= 1) {
    const msg = messages.value[i]
    if (msg && msg.role === 'assistant') return msg.id
  }
  return null
})

function callsOf(msg: ChatMessage): ToolCallRecord[] {
  return isStreamingAssistant(msg) ? liveToolCalls.value : msg.toolCalls || []
}

function resolveChangeAction(call: ToolCallRecord): FileChangeAction | null {
  if (call.action === 'create' || call.action === 'modify' || call.action === 'delete') {
    return call.action
  }
  // 兼容旧轨迹（无 action）：write_file 视为新增、edit_file 视为修改、delete_file 视为删除
  if (call.tool === 'write_file') return 'create'
  if (call.tool === 'edit_file') return 'modify'
  if (call.tool === 'delete_file') return 'delete'
  return null
}

/** 从工具轨迹归并出「新增 / 修改 / 删除」的文件清单（只读类工具与失败操作不计入） */
function fileChangesOf(msg: ChatMessage): FileChangeItem[] {
  const items = new Map<string, FileChangeItem>()
  for (const call of callsOf(msg)) {
    const path = call.path || ''
    if (!path || call.status === 'failed') continue
    if (call.tool === 'list_files') continue
    const action = resolveChangeAction(call)
    if (!action) continue
    const prev = items.get(path)
    if (!prev) {
      items.set(path, { path, action, running: call.status === 'running' })
      continue
    }
    // 同一文件多次操作合并：删除后再写入视为新增；新建后再修改仍为新增
    if (action === 'delete') prev.action = 'delete'
    else if (prev.action === 'delete') prev.action = 'create'
    else if (prev.action === 'modify' && action === 'create') prev.action = 'create'
    prev.running = call.status === 'running'
  }
  return [...items.values()]
}

function fileChangeCounts(msg: ChatMessage) {
  const changes = fileChangesOf(msg)
  let created = 0
  let modified = 0
  let deleted = 0
  for (const item of changes) {
    if (item.action === 'create') created += 1
    else if (item.action === 'modify') modified += 1
    else deleted += 1
  }
  return { total: changes.length, created, modified, deleted }
}

function fileActionText(action: FileChangeAction) {
  return FILE_ACTION_TEXT[action]
}

function isChangesOpen(msg: ChatMessage) {
  const saved = expandedChanges.value[msg.id]
  if (saved !== undefined) return saved
  return msg.id === latestAssistantId.value
}

function toggleChanges(msg: ChatMessage) {
  expandedChanges.value = { ...expandedChanges.value, [msg.id]: !isChangesOpen(msg) }
}

/* ---- 「本次改动」文件行展开查看代码 ---- */
const expandedFiles = ref<Record<string, boolean>>({})

function fileKey(msg: ChatMessage, path: string) {
  return `${msg.id}::${path}`
}

/** 新增/修改且已结束的文件行可展开查看代码；删除的文件没有代码 */
function canPreviewFile(msg: ChatMessage, item: FileChangeItem) {
  return (
    !isStreamingAssistant(msg) &&
    msg.status !== 'FAILED' &&
    item.action !== 'delete' &&
    !item.running
  )
}

function isFileOpen(msg: ChatMessage, path: string) {
  return !!expandedFiles.value[fileKey(msg, path)]
}

function toggleFile(msg: ChatMessage, path: string) {
  const key = fileKey(msg, path)
  const next = !expandedFiles.value[key]
  expandedFiles.value = { ...expandedFiles.value, [key]: next }
  if (
    next &&
    messageFileContents.value[msg.id]?.[path] === undefined &&
    sourceFileMap.value[path] === undefined
  ) {
    void loadSourceFiles()
  }
}

function fileCodeOf(msgId: number, path: string) {
  const snapshot = messageFileContents.value[msgId]
  if (snapshot && snapshot[path] !== undefined) return snapshot[path]
  return sourceFileMap.value[path] ?? ''
}

/** 已展开文件的高亮代码缓存（避免流式刷新时重复高亮） */
const expandedFileCode = computed<Record<string, { content: string; html: string }>>(() => {
  const out: Record<string, { content: string; html: string }> = {}
  for (const key of Object.keys(expandedFiles.value)) {
    if (!expandedFiles.value[key]) continue
    const sep = key.indexOf('::')
    const msgId = Number(key.slice(0, sep))
    const path = key.slice(sep + 2)
    const content = fileCodeOf(msgId, path)
    out[key] = { content, html: content ? highlightCode(content, codeKind(path)) : '' }
  }
  return out
})

function expandedFileOf(msg: ChatMessage, path: string) {
  return expandedFileCode.value[fileKey(msg, path)] ?? { content: '', html: '' }
}

function triggerComposerShake() {
  composerShake.value = false
  if (shakeTimer) clearTimeout(shakeTimer)
  requestAnimationFrame(() => {
    composerShake.value = true
    shakeTimer = setTimeout(() => {
      composerShake.value = false
    }, 420)
  })
}

function isNearBottom(el: HTMLElement) {
  return el.scrollHeight - el.scrollTop - el.clientHeight <= 24
}

function onChatScroll() {
  const list = document.getElementById('chat-message-list')
  if (!list) return
  chatAutoFollow.value = isNearBottom(list)
  if (list.scrollTop <= 40 && hasMore.value && !loadingMore.value && messages.value.length > 0) {
    if (scrollRaf !== null) return
    scrollRaf = window.requestAnimationFrame(() => {
      scrollRaf = null
      void loadOlder()
    })
  }
}

/* ==================== 文本流式合批（rAF 节流） ==================== */
let textBuffer = ''
let textRafId: number | null = null

function flushTextBuffer() {
  textRafId = null
  if (!textBuffer) return
  const delta = textBuffer
  textBuffer = ''
  const last = messages.value[messages.value.length - 1]
  if (last && last.role === 'assistant' && last.id < 0) {
    last.content = (last.content || '') + delta
  } else {
    messages.value.push({
      id: -Date.now() - 1,
      appId,
      role: 'assistant',
      content: delta,
      status: 'GENERATING',
      createTime: new Date().toISOString(),
    })
  }
  appendLiveText(delta)
  scrollMessages()
}

function scheduleTextFlush() {
  if (textRafId !== null) return
  textRafId = window.requestAnimationFrame(flushTextBuffer)
}

function cancelTextFlush() {
  if (textRafId !== null) {
    window.cancelAnimationFrame(textRafId)
    textRafId = null
  }
  textBuffer = ''
}

function flushTextBufferSync() {
  if (textRafId !== null) {
    window.cancelAnimationFrame(textRafId)
    textRafId = null
  }
  flushTextBuffer()
}

/* ==================== 工具调用事件 ==================== */
/** 生成中的文字块：紧接在最后一段文字后追加；代码块之后的新文字另起一段 */
function appendLiveText(delta: string) {
  const blocks = liveBlocks.value
  const last = blocks[blocks.length - 1]
  if (last && last.type === 'text') {
    last.text += delta
    return
  }
  liveBlockSeq += 1
  blocks.push({ type: 'text', key: `live-${liveBlockSeq}`, text: delta })
}

function isFileWriteTool(tool: string) {
  return tool === 'write_file' || tool === 'edit_file'
}

function pushLiveCodeStart(tool: string, path: string) {
  liveBlockSeq += 1
  liveBlocks.value.push({
    type: 'code',
    key: `live-${liveBlockSeq}`,
    tool,
    path,
    status: 'running',
    action: null,
    content: '',
    html: '',
  })
}

function takeRunningCodeBlock(tool: string, path: string): LiveCodeBlock | null {
  const blocks = liveBlocks.value
  for (let i = blocks.length - 1; i >= 0; i -= 1) {
    const block = blocks[i]
    if (
      block &&
      block.type === 'code' &&
      block.status === 'running' &&
      block.tool === tool &&
      block.path === path
    ) {
      return block
    }
  }
  return null
}

function removeLiveBlock(target: LiveBlock) {
  liveBlocks.value = liveBlocks.value.filter((block) => block !== target)
}

function onToolEvent(tool: SseTool) {
  // 先刷新文字缓冲，保证文字段落与代码块的出现顺序与生成过程一致
  flushTextBufferSync()
  if (tool.phase === 'start') {
    liveToolCalls.value.push({
      tool: tool.tool,
      path: tool.path ?? null,
      status: 'running',
      summary: null,
      action: null,
    })
    if (isFileWriteTool(tool.tool) && tool.path) {
      pushLiveCodeStart(tool.tool, tool.path)
    }
    scrollMessages()
    return
  }
  const calls = liveToolCalls.value
  let target: ToolCallRecord | undefined
  for (let i = calls.length - 1; i >= 0; i -= 1) {
    const item = calls[i] as ToolCallRecord
    if (
      item.status === 'running' &&
      item.tool === tool.tool &&
      (item.path ?? null) === (tool.path ?? null)
    ) {
      target = item
      break
    }
  }
  if (!target) {
    calls.push({
      tool: tool.tool,
      path: tool.path ?? null,
      status: tool.status || 'success',
      summary: tool.summary ?? null,
      action: tool.action ?? null,
    })
  } else {
    target.status = tool.status || 'success'
    target.summary = tool.summary ?? null
    target.action = tool.action ?? null
  }
  // 写入/修改文件成功：把最新文件内容渲染为代码块（失败则移除占位，不展示错误代码）
  if (isFileWriteTool(tool.tool) && tool.path) {
    const running = takeRunningCodeBlock(tool.tool, tool.path)
    if (tool.status === 'failed') {
      if (running) removeLiveBlock(running)
    } else if (typeof tool.content === 'string') {
      let block = running
      if (!block) {
        pushLiveCodeStart(tool.tool, tool.path)
        block = liveBlocks.value[liveBlocks.value.length - 1] as LiveCodeBlock
      }
      block.status = 'success'
      block.action = (tool.action as FileChangeAction | null) ?? null
      block.content = tool.content
      block.html = highlightCode(tool.content, codeKind(tool.path))
      liveFileContents.value = { ...liveFileContents.value, [tool.path]: tool.content }
    } else if (running) {
      removeLiveBlock(running)
    }
  }
  scrollMessages()
}

/* ==================== 发送 / 流式生成 ==================== */
const stageMap: Record<string, string> = {
  GENERATING: 'AI 正在规划并生成工程项目…',
  SAVING: '正在保存工程代码…',
  BUILDING: '工程代码已保存，正在构建项目…',
  REPAIR: '工程结构校验未通过，正在修复…',
  RETRY: '正在优化并重新生成…',
}

/** 应用首屏历史（最新一页）：覆盖消息列表并更新游标状态 */
function applyFirstPage(page: ChatHistoryPage) {
  messages.value = page.list
  hasMore.value = page.hasMore
  nextCursor.value = page.nextCursor
  historyError.value = false
}

async function retryHistory() {
  if (loadingMore.value) return
  loadingMore.value = true
  loadMoreError.value = false
  try {
    const page = await getMessagesApi(appId, undefined, HISTORY_PAGE_SIZE)
    applyFirstPage(page)
    if (app.value?.generated === 1) {
      await Promise.all([loadSourceFiles(), refreshStatus()])
    }
    scrollMessages(true)
    void maybeFillHistory()
  } catch {
    historyError.value = true
  } finally {
    loadingMore.value = false
  }
}

async function loadOlder() {
  if (!hasMore.value || loadingMore.value || nextCursor.value == null) return
  loadingMore.value = true
  loadMoreError.value = false
  const el = document.getElementById('chat-message-list')
  const oldHeight = el?.scrollHeight ?? 0
  const oldTop = el?.scrollTop ?? 0
  try {
    const page = await getMessagesApi(appId, nextCursor.value, HISTORY_PAGE_SIZE)
    messages.value = [...page.list, ...messages.value]
    hasMore.value = page.hasMore
    nextCursor.value = page.nextCursor
    await nextTick()
    if (el) el.scrollTop = oldTop + (el.scrollHeight - oldHeight)
  } catch {
    loadMoreError.value = true
  } finally {
    loadingMore.value = false
  }
}

async function maybeFillHistory() {
  await nextTick()
  const el = document.getElementById('chat-message-list')
  if (el && hasMore.value && !loadingMore.value && el.scrollHeight <= el.clientHeight + 4) {
    void loadOlder()
  }
}

function replaceTempMessages(
  tempUserId: number,
  tempAssistantId: number,
  realUserMessageId: number,
  realAssistantMessageId: number,
  patch: Partial<ChatMessage>,
) {
  for (const msg of messages.value) {
    if (msg.id === tempUserId) {
      msg.id = realUserMessageId
      msg.status = 'SUCCESS'
    } else if (msg.id === tempAssistantId) {
      msg.id = realAssistantMessageId
      Object.assign(msg, patch)
    }
  }
}

function scrollMessages(force = false) {
  nextTick(() => {
    const list = document.getElementById('chat-message-list')
    if (!list) return
    if (force || chatAutoFollow.value) list.scrollTop = list.scrollHeight
  })
}

function pushUserMessage(text: string, id: number) {
  messages.value.push({
    id,
    appId,
    role: 'user',
    content: text,
    status: 'SUCCESS',
    createTime: new Date().toISOString(),
  })
}

function upsertAssistantMessage(content: string, id?: number) {
  const last = messages.value[messages.value.length - 1]
  if (last?.role === 'assistant' && last.id < 0) {
    last.content = content
  } else {
    messages.value.push({
      id: id ?? -Date.now() - 1,
      appId,
      role: 'assistant',
      content,
      status: 'GENERATING',
      createTime: new Date().toISOString(),
    })
  }
  scrollMessages()
}

function onComposerKeydown(event: KeyboardEvent) {
  if (event.key !== 'Enter' || event.shiftKey || event.isComposing) return
  event.preventDefault()
  void send()
}

/** 流中断（网络断开等）后的状态恢复：重拉历史中的临时消息 / 详情 / 源码 / 构建状态 */
async function recoverState() {
  try {
    if (messages.value.some((msg) => msg.id < 0)) {
      const page = await getMessagesApi(appId, undefined, HISTORY_PAGE_SIZE)
      applyFirstPage(page)
    }
    app.value = await getPlatformAppApi(appId)
    await loadSourceFiles()
    const status = await refreshStatus()
    if (status === 'BUILDING') startPolling()
    else if (status === 'SUCCESS') await loadPreview()
  } catch {
    // 请求层已统一提示错误
  }
}

async function send(text = input.value.trim(), automatic = false) {
  if (!automatic && !text) {
    triggerComposerShake()
    message.warning('先告诉 LULU 你想怎么改吧')
    return
  }
  if (generating.value || !loaded.value) return
  if (building.value) {
    message.info('项目正在构建中，请稍候再发送修改')
    return
  }
  generating.value = true
  errorText.value = ''
  genFailed.value = false
  stageText.value = 'AI 正在规划并生成工程项目…'
  liveToolCalls.value = []
  liveBlocks.value = []
  liveFileContents.value = {}
  cancelTextFlush()
  chatAutoFollow.value = true
  const tempUserId = -Date.now()
  const tempAssistantId = tempUserId - 1
  pushUserMessage(text, tempUserId)
  upsertAssistantMessage('', tempAssistantId)
  if (!automatic) input.value = ''
  scrollMessages(true)

  let resultReceived = false
  let settled = false

  await chatToGenCodeApi(appId, text, {
    onStatus: (status: SseStatus) => {
      stageText.value = stageMap[status.stage] || status.message
    },
    onText: (payload: SseText) => {
      if (!payload.text) return
      textBuffer += payload.text
      scheduleTextFlush()
    },
    onTool: onToolEvent,
    onResult: async (result) => {
      resultReceived = true
      settled = true
      flushTextBufferSync()
      stageText.value = '工程代码已保存'
      // 保存本轮写入/修改过的文件内容快照，供结束后「本次改动」卡片展开查看代码
      if (
        typeof result.assistantMessageId === 'number' &&
        Object.keys(liveFileContents.value).length
      ) {
        messageFileContents.value = {
          ...messageFileContents.value,
          [result.assistantMessageId]: { ...liveFileContents.value },
        }
      }
      const trace: ToolCallRecord[] = liveToolCalls.value.map((item) => ({
        tool: item.tool,
        path: item.path ?? null,
        status: item.status === 'running' ? 'success' : item.status,
        summary: item.summary ?? null,
        action: item.action ?? null,
      }))
      if (typeof result.userMessageId === 'number' && typeof result.assistantMessageId === 'number') {
        replaceTempMessages(
          tempUserId,
          tempAssistantId,
          result.userMessageId,
          result.assistantMessageId,
          {
            status: 'SUCCESS',
            content: result.content || result.summary || '工程项目已生成',
            toolCalls: trace.length ? trace : null,
          },
        )
      } else {
        messages.value = messages.value.filter(
          (item) => item.id !== tempUserId && item.id !== tempAssistantId,
        )
      }
      liveToolCalls.value = []
      liveBlocks.value = []
      liveFileContents.value = {}
      try {
        app.value = await getPlatformAppApi(appId)
      } catch {
        // 保留旧详情，请求层已提示
      }
      await loadSourceFiles()
      const latest = await refreshStatus()
      if (latest === 'BUILDING') {
        startPolling()
        message.success(
          deployStatus.value === 'DEPLOYED'
            ? '工程代码已更新并开始重新构建，重新部署后线上链接才会生效'
            : '工程代码已生成并保存，正在构建项目…',
        )
      } else if (latest === 'SUCCESS') {
        await loadPreview()
        message.success(
          deployStatus.value === 'DEPLOYED'
            ? '工程代码已更新，重新部署后线上链接才会生效'
            : '工程项目生成完成，快在右边看看效果吧',
        )
      } else {
        message.success('工程代码已保存')
      }
    },
    onError: (error) => {
      settled = true
      cancelTextFlush()
      if (
        typeof error.assistantMessageId === 'number' &&
        typeof error.userMessageId === 'number'
      ) {
        genFailed.value = true
        errorText.value = `生成失败（${error.code}）：${error.message}`
        const trace: ToolCallRecord[] = liveToolCalls.value.map((item) => ({ ...item }))
        replaceTempMessages(
          tempUserId,
          tempAssistantId,
          error.userMessageId,
          error.assistantMessageId,
          { status: 'FAILED', content: error.message, toolCalls: trace.length ? trace : null },
        )
        liveToolCalls.value = []
        liveBlocks.value = []
        liveFileContents.value = {}
        message.error(errorText.value)
      } else {
        liveToolCalls.value = []
        liveBlocks.value = []
        liveFileContents.value = {}
        messages.value = messages.value.filter(
          (item) => item.id !== tempUserId && item.id !== tempAssistantId,
        )
        if (!automatic) input.value = text
        scrollMessages(true)
        message.error(`生成失败（${error.code}）：${error.message}`)
      }
    },
    onDone: () => {
      cancelTextFlush()
      generating.value = false
      scrollMessages()
      if (!resultReceived && !settled) void recoverState()
    },
  })
}

/* ==================== 部署 ==================== */
const deployStatus = ref<DeployStatus>('NOT_DEPLOYED')
const deployUrl = ref('')
const deployedTime = ref('')
const deploying = ref(false)
const downloading = ref(false)
const deployBtn = ref<HTMLButtonElement | null>(null)
let pollTimer: number | null = null
let pollCount = 0

const deployStatusText = computed(() => {
  const map: Record<DeployStatus, string> = {
    NOT_DEPLOYED: '未部署',
    DEPLOYING: '部署中',
    DEPLOYED: '已部署',
    FAILED: '部署失败',
  }
  return map[deployStatus.value]
})

const deployActionText = computed(() => {
  if (deployStatus.value === 'DEPLOYED') return '重新部署'
  if (deployStatus.value === 'FAILED') return '重试部署'
  return '立即部署'
})

const deployIcon = computed(() => {
  if (deployStatus.value === 'DEPLOYED' || deployStatus.value === 'FAILED') return 'refresh'
  return 'rocket'
})

const deployHint = computed(() => {
  if (deployStatus.value === 'DEPLOYING') return '正在部署，请稍候片刻'
  if (buildStatus.value === 'BUILDING') return '项目正在构建中，构建完成后才能部署'
  if (buildStatus.value === 'FAILED') return '项目构建失败，请先重新构建成功后再部署'
  if (buildStatus.value === 'NOT_BUILT') return '项目还没有成功构建，保存工程代码后会自动构建'
  switch (deployStatus.value) {
    case 'DEPLOYED':
      return '重新部署：把最新构建产物同步到线上网站，访问链接保持不变'
    case 'FAILED':
      return '上次部署失败了，点击重新尝试部署'
    default:
      return '把当前构建产物发布到线上，生成一个可分享的访问链接'
  }
})

const canDeploy = computed(
  () =>
    loaded.value &&
    buildStatus.value === 'SUCCESS' &&
    deployStatus.value !== 'DEPLOYING' &&
    !generating.value,
)

function applyDeploy(vo: DeployVO) {
  deployStatus.value = vo.deployStatus || 'NOT_DEPLOYED'
  deployUrl.value = vo.deployUrl || ''
  deployedTime.value = vo.deployedTime || ''
}

function celebrateDeploy() {
  burstAt(deployBtn.value, 34)
}

async function loadDeploy() {
  try {
    applyDeploy(await getDeployStatusApi(appId))
  } catch {
    return
  }
  if (deployStatus.value === 'DEPLOYING') {
    deploying.value = true
    startDeployPolling()
  }
}

function stopDeployPolling() {
  if (pollTimer !== null) {
    window.clearInterval(pollTimer)
    pollTimer = null
  }
}

function startDeployPolling() {
  stopDeployPolling()
  pollCount = 0
  pollTimer = window.setInterval(async () => {
    pollCount += 1
    try {
      const vo = await getDeployStatusApi(appId)
      applyDeploy(vo)
      if (vo.deployStatus === 'DEPLOYED') {
        stopDeployPolling()
        deploying.value = false
        celebrateDeploy()
        message.success('部署成功，线上链接已可用，快分享给朋友吧')
        return
      }
      if (vo.deployStatus === 'FAILED') {
        stopDeployPolling()
        deploying.value = false
        message.error('部署失败，可点击「重试部署」再试一次')
        return
      }
    } catch {
      // 单次轮询失败时继续重试
    }
    if (pollCount >= 40) {
      stopDeployPolling()
      deploying.value = false
      message.warning('部署还在路上，稍后刷新看看状态吧')
    }
  }, 1500)
}

/** 下载源码 ZIP：后端打包当前工程原始源码（过滤 node_modules/dist/build/隐藏文件），浏览器保存到本地 */
async function handleDownload() {
  if (downloading.value || !loaded.value) return
  downloading.value = true
  try {
    await downloadPlatformAppApi(appId, `${app.value?.appName || `app-${appId}`}.zip`)
  } catch {
    // 下载层已统一提示错误
  } finally {
    downloading.value = false
  }
}

async function handleDeploy() {
  if (!canDeploy.value || deploying.value) return
  deploying.value = true
  try {
    const vo = await deployAppApi(appId)
    applyDeploy(vo)
    if (vo.deployStatus === 'DEPLOYING') {
      message.info('正在部署，请稍候')
      startDeployPolling()
    } else {
      deploying.value = false
      if (vo.deployStatus === 'DEPLOYED') {
        celebrateDeploy()
        message.success('部署成功！链接已生成，快分享给朋友吧')
      }
    }
  } catch {
    deploying.value = false
  }
}

function handleOffline() {
  if (deployStatus.value !== 'DEPLOYED') return
  Modal.confirm({
    title: `确认下线「${app.value?.appName || '应用'}」？`,
    content: '下线后线上访问链接会立即失效，需要重新部署才能恢复。',
    okText: '确认下线',
    okType: 'danger',
    cancelText: '取消',
    async onOk() {
      try {
        const vo = await offlineAppApi(appId)
        applyDeploy(vo)
        message.success('已下线，线上链接已失效')
      } catch {
        // 请求层已统一提示错误
      }
    },
  })
}

async function copyDeployUrl() {
  if (!deployUrl.value) return
  await copyText(deployUrl.value, '链接已复制，快去分享给朋友吧')
}

/* ==================== 页面生命周期 ==================== */
onMounted(async () => {
  if (!appId || Number.isNaN(appId)) {
    message.error('应用 ID 非法')
    router.push('/')
    return
  }
  const [detailRes, historyRes] = await Promise.allSettled([
    getPlatformAppApi(appId),
    getMessagesApi(appId, undefined, HISTORY_PAGE_SIZE),
  ])
  if (detailRes.status !== 'fulfilled') {
    // 请求层已统一提示错误
    return
  }
  app.value = detailRes.value
  if (app.value.codeGenType !== 'vue') {
    // 非工程项目：回到普通对话工作台
    await router.replace(`/app/chat/${appId}`)
    return
  }
  loaded.value = true
  await loadDeploy()
  const status = await refreshStatus()
  if (status === 'BUILDING') {
    startPolling()
    void refreshLog(true)
  } else if (status === 'SUCCESS') {
    void loadPreview()
  }

  let historyOk = false
  if (historyRes.status === 'fulfilled') {
    applyFirstPage(historyRes.value)
    historyOk = true
  } else {
    historyError.value = true
  }

  if (app.value.generated === 1) {
    await loadSourceFiles()
    scrollMessages(true)
    void maybeFillHistory()
  } else if (historyOk && !messages.value.length && !autoStarted) {
    autoStarted = true
    const prompt = app.value.initPrompt?.trim()
    if (prompt) await send(prompt, true)
  } else if (historyOk) {
    void maybeFillHistory()
  }
})

onUnmounted(() => {
  stopDeployPolling()
  stopPolling()
  cancelTextFlush()
  if (shakeTimer) clearTimeout(shakeTimer)
  if (scrollRaf !== null) {
    window.cancelAnimationFrame(scrollRaf)
    scrollRaf = null
  }
})

/* ==================== 应用详情 / 删改 ==================== */
const detailVisible = ref(false)

function openDetail() {
  if (loaded.value && app.value) detailVisible.value = true
}

function handleDeleteApp() {
  if (!app.value) return
  Modal.confirm({
    title: `确认删除「${app.value.appName}」？`,
    content: '删除后应用、工程代码、构建产物、对话和部署链接都会失效，且不可恢复。',
    okText: '删除',
    okType: 'danger',
    cancelText: '取消',
    async onOk() {
      try {
        await deletePlatformAppApi(appId)
        message.success('应用已删除')
        detailVisible.value = false
        router.push('/')
      } catch {
        // 请求层已统一提示错误
      }
    },
  })
}

const renameVisible = ref(false)
const renameValue = ref('')
const renaming = ref(false)

function openRename() {
  if (!loaded.value || !app.value) return
  renameValue.value = app.value.appName
  renameVisible.value = true
}

async function submitRename() {
  const name = renameValue.value.trim()
  if (!name) {
    message.warning('应用名称不能为空')
    return
  }
  if (name.length > 256) {
    message.warning('应用名称不能超过 256 个字符')
    return
  }
  if (name === app.value?.appName) {
    renameVisible.value = false
    return
  }
  renaming.value = true
  try {
    await updatePlatformAppApi(appId, { appName: name })
    if (app.value) app.value = { ...app.value, appName: name }
    message.success('应用名称已修改')
    renameVisible.value = false
  } catch {
    // 请求层已统一提示错误
  } finally {
    renaming.value = false
  }
}

const editVisible = ref(false)

function editApp() {
  detailVisible.value = false
  editVisible.value = true
}

function onAppSaved(updated: PlatformApp) {
  app.value = { ...(app.value || updated), ...updated }
}

const typePillClass = computed(() => modeClass(app.value?.codeGenType))
</script>

<template>
  <div class="workspace project-workbench">
    <header class="ws-header">
      <button type="button" class="round-btn" aria-label="返回首页" @click="router.push('/')">
        <AppIcon name="arrow-l" />
      </button>
      <div class="ws-app">
        <span class="ws-app-icon"><img :src="mascotAvatar" alt="" /></span>
        <div class="ws-app-text">
          <div class="ws-app-title">
            <h1>{{ app?.appName || '工程项目工作台' }}</h1>
            <button
              type="button"
              class="mini-icon-btn"
              aria-label="修改应用名称"
              :disabled="!loaded"
              @click="openRename"
            >
              <AppIcon name="edit" />
            </button>
          </div>
          <span class="ws-app-meta">
            <b class="dot"></b>
            工程项目 · Vue 3
            <template v-if="app?.createTime"> · {{ timeAgo(app.createTime) }}创建</template>
          </span>
        </div>
      </div>
      <div class="ws-actions">
        <button
          ref="deployBtn"
          type="button"
          class="btn btn-primary btn-sm"
          :class="{ 'is-loading': deploying }"
          :title="deployHint"
          :disabled="!canDeploy || deploying"
          @click="handleDeploy"
        >
          <span v-if="deploying" class="mini-spinner"></span>
          <AppIcon v-else :name="deployIcon" />
          <span>{{ deploying ? '部署中…' : deployActionText }}</span>
        </button>
        <button
          v-if="deployStatus === 'DEPLOYED'"
          type="button"
          class="btn btn-ghost btn-sm"
          title="下线后线上链接立即失效"
          @click="handleOffline"
        >
          <AppIcon name="close" />
          <span>下线</span>
        </button>
        <button
          type="button"
          class="btn btn-ghost btn-sm"
          :disabled="!loaded || downloading"
          title="把当前工程源码打包成 ZIP 下载到本地，继续二次开发"
          @click="handleDownload"
        >
          <span v-if="downloading" class="mini-spinner"></span>
          <AppIcon v-else name="download" />
          <span>{{ downloading ? '打包中…' : '下载代码' }}</span>
        </button>
        <button type="button" class="btn btn-ghost btn-sm" :disabled="!loaded" @click="openDetail">
          <AppIcon name="info" />应用详情
        </button>
      </div>
    </header>

    <div class="ws-body project-body">
      <!-- 左：对话与文件改动 -->
      <section class="chat-panel">
        <div id="chat-message-list" class="msg-list" @scroll.passive="onChatScroll">
          <div v-if="messages.length || historyError" class="history-bar">
            <button
              v-if="historyError && !messages.length"
              type="button"
              class="history-btn"
              :disabled="loadingMore"
              @click="retryHistory"
            >
              <span v-if="loadingMore" class="mini-spinner"></span>
              {{ loadingMore ? '正在加载历史…' : '历史加载失败，点击重试' }}
            </button>
            <button
              v-else-if="loadMoreError"
              type="button"
              class="history-btn"
              :disabled="loadingMore"
              @click="loadOlder"
            >
              加载失败，点击重试
            </button>
            <span v-else-if="loadingMore" class="history-status">
              <span class="mini-spinner"></span>加载中…
            </span>
            <span v-else-if="hasMore" class="history-status">上滑加载更早消息</span>
            <span v-else class="history-status">没有更多历史</span>
          </div>

          <template v-if="messages.length || generating">
            <div class="day-divider"><span>今天 · 一起搭建你的工程项目</span></div>
          </template>

          <div v-if="!messages.length && !generating" class="conversation-empty">
            <img :src="mascotAvatar" alt="LULU" />
            <h3>和 LULU 一起搭建工程项目</h3>
            <p>描述你想创建或优化的网站，LULU 会一步步帮你搭建 Vue 3 工程并自动构建。</p>
          </div>

          <template v-for="msg in messages" :key="msg.id">
            <!-- 用户消息 -->
            <div v-if="msg.role === 'user'" class="msg-row user">
              <div class="bubble bubble-user">
                <span class="bubble-label">{{ userBubbleLabel(msg) }}</span>{{ msg.content }}
              </div>
              <div class="avatar avatar-me">{{ meChar }}</div>
            </div>

            <!-- AI 消息 -->
            <div v-else class="msg-row ai">
              <div class="avatar avatar-ai"><img :src="mascotAvatar" alt="LULU" /></div>
              <div class="msg-stack">
                <!-- 生成中：按发生顺序展示文字段落与写入/修改文件的代码块 -->
                <template v-if="isStreamingAssistant(msg) && msg.status !== 'FAILED'">
                  <template v-for="block in liveBlocks" :key="block.key">
                    <div v-if="block.type === 'text'" class="bubble bubble-ai">
                      {{ block.text }}
                    </div>
                    <div v-else class="live-code">
                      <div class="live-code-head">
                        <AppIcon name="code" />
                        <span class="live-code-kind">
                          {{ block.tool === 'edit_file' ? '修改文件' : '写入文件' }}
                        </span>
                        <span class="live-code-path" :title="block.path">{{ block.path }}</span>
                        <span v-if="block.status === 'running'" class="mini-spinner"></span>
                      </div>
                      <pre v-if="block.content" class="live-code-pre"><code v-html="block.html"></code></pre>
                      <div v-else class="live-code-wait">正在生成代码…</div>
                    </div>
                  </template>
                  <div v-if="!liveBlocks.length" class="bubble bubble-ai">
                    <span class="m-typing"><i></i><i></i><i></i></span
                    >{{ generating ? stageText : '' }}
                  </div>
                </template>

                <!-- 生成结束（含历史消息）：气泡只展示收尾总结 -->
                <div
                  v-else
                  class="bubble bubble-ai"
                  :class="{
                    'bubble-failed': msg.status === 'FAILED',
                    'bubble-pending': msg.status === 'GENERATING' && msg.id > 0,
                  }"
                >
                  <template v-if="msg.status === 'FAILED'">
                    <span class="bubble-flag"><AppIcon name="info" />生成失败</span>
                    <span>{{ msg.content }}</span>
                  </template>
                  <template v-else-if="msg.status === 'GENERATING' && msg.id > 0">
                    <span class="m-typing"><i></i><i></i><i></i></span>AI 正在生成中…
                  </template>
                  <template v-else>{{ msg.content }}</template>
                </div>

                <!-- 文件改动清单：只展示新增/修改/删除的文件，不展示工具名与调用次数 -->
                <div
                  v-if="msg.status !== 'FAILED' && fileChangesOf(msg).length"
                  class="file-card"
                >
                  <button
                    v-if="!isStreamingAssistant(msg)"
                    type="button"
                    class="file-card-head"
                    :aria-expanded="isChangesOpen(msg)"
                    @click="toggleChanges(msg)"
                  >
                    <AppIcon name="code" />
                    <span>本次改动</span>
                    <span class="file-counts">
                      <span v-if="fileChangeCounts(msg).created" class="file-count create">
                        新增 {{ fileChangeCounts(msg).created }}
                      </span>
                      <span v-if="fileChangeCounts(msg).modified" class="file-count modify">
                        修改 {{ fileChangeCounts(msg).modified }}
                      </span>
                      <span v-if="fileChangeCounts(msg).deleted" class="file-count delete">
                        删除 {{ fileChangeCounts(msg).deleted }}
                      </span>
                    </span>
                    <span class="file-caret">{{ isChangesOpen(msg) ? '收起' : '展开' }}</span>
                  </button>
                  <div v-else class="file-card-head live">
                    <span class="mini-spinner"></span>
                    <span>正在更新文件</span>
                    <span class="file-counts">
                      <span class="file-count">已改动 {{ fileChangeCounts(msg).total }} 个文件</span>
                    </span>
                  </div>
                  <div
                    v-if="isStreamingAssistant(msg) || isChangesOpen(msg)"
                    class="file-list"
                  >
                    <div
                      v-for="item in fileChangesOf(msg)"
                      :key="item.path"
                      class="file-item"
                    >
                      <button
                        v-if="canPreviewFile(msg, item)"
                        type="button"
                        class="file-row file-row-btn"
                        :class="{ open: isFileOpen(msg, item.path) }"
                        :aria-expanded="isFileOpen(msg, item.path)"
                        @click="toggleFile(msg, item.path)"
                      >
                        <span class="file-badge" :class="item.action">
                          {{ fileActionText(item.action) }}
                        </span>
                        <span class="file-path" :title="item.path">{{ item.path }}</span>
                        <span class="file-toggle">
                          {{ isFileOpen(msg, item.path) ? '收起' : '代码' }}
                        </span>
                      </button>
                      <div v-else class="file-row">
                        <span class="file-badge" :class="item.action">
                          {{ fileActionText(item.action) }}
                        </span>
                        <span class="file-path" :title="item.path">{{ item.path }}</span>
                        <span v-if="item.running" class="mini-spinner file-spinner"></span>
                      </div>
                      <div
                        v-if="canPreviewFile(msg, item) && isFileOpen(msg, item.path)"
                        class="file-code"
                      >
                        <pre
                          v-if="expandedFileOf(msg, item.path).html"
                          class="file-code-pre"
                        ><code v-html="expandedFileOf(msg, item.path).html"></code></pre>
                        <div v-else class="file-code-empty">
                          当前源码中没有这个文件的内容（可能已被后续修改或删除）
                        </div>
                      </div>
                    </div>
                  </div>
                </div>
              </div>
            </div>
          </template>
        </div>

        <div class="composer-wrap">
          <div v-if="errorText" class="error-banner">
            <AppIcon name="info" /><span>{{ errorText }}</span>
          </div>
          <div class="composer sticker" :class="{ shake: composerShake }">
            <label class="sr-only" for="projectChatInput">描述你想创建或优化的网站</label>
            <textarea
              id="projectChatInput"
              v-model="input"
              rows="2"
              maxlength="2000"
              :disabled="generating || !loaded || building"
              placeholder="继续描述你想优化的功能，比如：把首页改成卡片式布局，再加一个筛选栏…"
              @keydown="onComposerKeydown"
            ></textarea>
            <div class="composer-bottom">
              <span class="composer-hint">
                <template v-if="generating">
                  <span class="mini-spinner"></span>{{ stageText }}
                </template>
                <template v-else-if="building">
                  <span class="mini-spinner"></span>项目正在构建中，请稍候…
                </template>
                <template v-else>
                  <AppIcon name="spark" />Enter 发送 · Shift + Enter 换行
                </template>
              </span>
              <button
                type="button"
                class="send-round"
                :disabled="generating || building || !loaded || !input.trim()"
                aria-label="发送消息"
                @click="send()"
              >
                <AppIcon name="arrow-up" />
              </button>
            </div>
          </div>
        </div>
      </section>

      <!-- 右：预览 / 源码 / 构建日志 -->
      <section class="project-panel">
        <div class="wb-tabs" role="tablist" aria-label="工程产物视图">
          <button
            v-for="tab in rightTabs"
            :key="tab.key"
            type="button"
            role="tab"
            class="wb-tab"
            :class="{ active: rightTab === tab.key }"
            :aria-selected="rightTab === tab.key"
            @click="switchTab(tab.key)"
          >
            {{ tab.label }}
            <span v-if="tab.key === 'source' && sourceFiles.length" class="wb-tab-count">
              {{ sourceFiles.length }}
            </span>
            <span v-if="tab.key === 'log' && building" class="wb-tab-dot"></span>
          </button>
        </div>

        <div class="wb-pane sticker">
          <!-- 预览 -->
          <div v-if="rightTab === 'preview'" class="wb-preview">
            <div v-if="deployStatus === 'DEPLOYED' && deployUrl" class="deploy-link-card wb-deploy-card">
              <span class="link-emoji"><AppIcon name="globe" /></span>
              <div class="link-text">
                <span class="link-label">
                  线上访问链接<template v-if="deployedTime"> · {{ formatTime(deployedTime) }} 部署</template>
                </span>
                <code>{{ deployUrl }}</code>
              </div>
              <button
                type="button"
                class="mini-icon-btn copy-mini"
                aria-label="复制链接"
                @click="copyDeployUrl"
              >
                <AppIcon name="copy" />
              </button>
              <a
                class="mini-icon-btn copy-mini"
                :href="deployUrl"
                target="_blank"
                rel="noopener noreferrer"
                aria-label="新窗口打开线上网站"
              >
                <AppIcon name="arrow-r" />
              </a>
            </div>
            <div class="browser wb-browser">
              <div class="browser-bar">
                <div class="browser-dots"><i></i><i></i><i></i></div>
                <div class="address-pill">
                  <AppIcon name="lock" />
                  {{
                    previewUrl
                      ? previewUrl
                      : building
                        ? '正在构建，完成后可预览…'
                        : buildStatus === 'SUCCESS'
                          ? '项目预览'
                          : '等待构建完成…'
                  }}
                </div>
                <a
                  v-if="previewUrl"
                  class="browser-refresh"
                  :href="previewUrl"
                  target="_blank"
                  rel="noopener noreferrer"
                  aria-label="新窗口打开预览"
                  title="新窗口打开预览"
                >
                  <AppIcon name="globe" />
                </a>
                <button
                  type="button"
                  class="browser-refresh"
                  :disabled="buildStatus !== 'SUCCESS'"
                  aria-label="刷新预览"
                  title="刷新预览"
                  @click="refreshPreview"
                >
                  <AppIcon name="refresh" />
                </button>
              </div>
              <div class="browser-body wb-preview-body" :class="{ 'has-frame': Boolean(previewUrl) }">
                <div v-if="!loaded" class="wb-state">
                  <span class="mini-spinner"></span>
                  <h4>正在加载工程信息…</h4>
                </div>
                <div v-else-if="buildStatus === 'BUILDING'" class="wb-state">
                  <span class="mini-spinner"></span>
                  <h4>正在构建项目…</h4>
                  <p>构建完成后这里会自动显示预览效果</p>
                  <button type="button" class="btn btn-ghost btn-sm" @click="switchTab('log')">
                    <AppIcon name="code" />查看构建日志
                  </button>
                </div>
                <div v-else-if="buildStatus === 'FAILED'" class="wb-state failed">
                  <AppIcon name="info" />
                  <h4>项目构建失败</h4>
                  <p>{{ buildError || '请查看构建日志定位失败原因' }}</p>
                  <div class="wb-state-actions">
                    <button type="button" class="btn btn-ghost btn-sm" @click="switchTab('log')">
                      查看日志
                    </button>
                    <button
                      type="button"
                      class="btn btn-primary btn-sm"
                      :disabled="!canBuild"
                      @click="handleBuild"
                    >
                      重新构建
                    </button>
                  </div>
                </div>
                <div v-else-if="buildStatus !== 'SUCCESS'" class="wb-state">
                  <h4>{{ generating ? '正在为你生成工程项目' : '工程还没有构建' }}</h4>
                  <p>
                    {{ generating ? stageText : '保存工程代码后会自动构建，完成后即可在这里预览' }}
                  </p>
                </div>
                <iframe
                  v-else-if="previewUrl"
                  :key="previewKey"
                  class="preview-frame wb-preview-frame"
                  :src="previewUrl"
                  sandbox="allow-scripts allow-forms allow-modals"
                  title="工程项目预览"
                />
                <div v-else-if="previewLoading" class="preview-loading">
                  <span class="mini-spinner"></span>正在加载预览…
                </div>
                <div v-else-if="previewError" class="wb-state failed">
                  <h4>预览加载失败</h4>
                  <p>{{ previewError }}</p>
                  <button type="button" class="btn btn-ghost btn-sm" @click="refreshPreview">重试</button>
                </div>
                <div v-else class="wb-state">
                  <h4>暂无预览</h4>
                  <p>构建成功但还没有拿到预览地址，点一下重新获取试试</p>
                  <button type="button" class="btn btn-ghost btn-sm" @click="refreshPreview">
                    重新获取预览
                  </button>
                </div>
              </div>
            </div>
          </div>

          <!-- 源码 -->
          <div v-else-if="rightTab === 'source'" class="wb-source">
            <div class="source-tree">
              <div class="source-tree-head">
                <AppIcon name="code" />
                <span>工程文件</span>
                <b>{{ sourceFiles.length }}</b>
              </div>
              <ProjectFileTree
                :files="sourceFiles"
                :active-path="activeFile"
                @select="selectFile"
              />
            </div>
            <div class="source-view">
              <div class="source-head">
                <span class="source-path" :title="activeFile">{{ activeFile || '未选择文件' }}</span>
                <span v-if="activeFile" class="source-meta">
                  {{ activeLineCount }} 行 · {{ activeFileContent.length }} 字符
                </span>
                <div class="source-actions">
                  <button
                    v-if="activeFile"
                    type="button"
                    class="mini-icon-btn"
                    title="复制路径"
                    aria-label="复制路径"
                    @click="copyActivePath"
                  >
                    <AppIcon name="copy" />
                  </button>
                  <button
                    v-if="activeFileContent"
                    type="button"
                    class="mini-icon-btn"
                    title="复制代码"
                    aria-label="复制代码"
                    @click="copyActiveContent"
                  >
                    <AppIcon name="copy" />
                  </button>
                </div>
              </div>
              <div v-if="sourceLoading && !sourceFiles.length" class="wb-state">
                <span class="mini-spinner"></span>正在加载源码…
              </div>
              <div v-else-if="sourceError && !sourceFiles.length" class="wb-state failed">
                <h4>源码加载失败</h4>
                <button type="button" class="btn btn-ghost btn-sm" @click="loadSourceFiles">重试</button>
              </div>
              <div v-else-if="!sourceFiles.length" class="wb-state">
                <h4>{{ generating ? 'AI 正在生成工程文件' : '还没有工程源码' }}</h4>
                <p>{{ generating ? '文件写入后会显示在这里' : '在左侧描述你的需求，LULU 会搭建出完整工程' }}</p>
              </div>
              <pre v-else class="source-pre"><code v-html="highlightedCode"></code></pre>
            </div>
          </div>

          <!-- 构建日志 -->
          <div v-else class="wb-log">
            <div class="log-status">
              <span class="status-tag sm" :class="buildClass(buildStatus)">
                <i></i>{{ buildText(buildStatus) }}
              </span>
              <span v-if="buildTime" class="log-time">构建于 {{ formatTime(buildTime) }}</span>
              <span v-if="buildError" class="log-error" :title="buildError">{{ buildError }}</span>
              <button
                type="button"
                class="btn btn-ghost btn-xs log-refresh"
                :disabled="logLoading"
                @click="refreshLog(true)"
              >
                <span v-if="logLoading" class="mini-spinner"></span>
                <AppIcon v-else name="refresh" />刷新
              </button>
            </div>
            <pre
              id="project-log-box"
              class="log-pre"
              @scroll.passive="onLogScroll"
            >{{ logContent || '暂无构建日志' }}</pre>
          </div>
        </div>
      </section>
    </div>

    <a-modal
      v-model:open="detailVisible"
      title="应用详情"
      :footer="null"
      width="920px"
      wrap-class-name="app-detail-modal"
    >
      <div v-if="app" class="app-detail">
        <dl class="meta-list">
          <div>
            <dt>应用名称</dt>
            <dd>{{ app.appName }}</dd>
          </div>
          <div>
            <dt>创建者</dt>
            <dd>
              <span class="detail-owner">
                <span class="mini-ava">
                  <img v-if="userStore.user?.userAvatar" :src="userStore.user.userAvatar" alt="" />
                  <template v-else>{{ meChar }}</template>
                </span>
                {{ userStore.user?.userName || userStore.user?.userAccount || `用户 ${app.userId}` }}
              </span>
            </dd>
          </div>
          <div>
            <dt>生成模式</dt>
            <dd>
              <span class="type-pill" :class="typePillClass">
                {{ modeText(app.codeGenType) }}
              </span>
            </dd>
          </div>
          <div>
            <dt>构建状态</dt>
            <dd>
              <span class="status-tag sm" :class="buildClass(buildStatus)">
                <i></i>{{ buildText(buildStatus) }}
              </span>
            </dd>
          </div>
          <div>
            <dt>创建时间</dt>
            <dd>{{ formatTime(app.createTime) }}</dd>
          </div>
          <div>
            <dt>更新时间</dt>
            <dd>{{ formatTime(app.updateTime) }}</dd>
          </div>
        </dl>

        <div class="deploy-panel" :class="{ live: deployStatus === 'DEPLOYED' && deployUrl }">
          <div class="deploy-panel-head">
            <span class="deploy-panel-label">部署状态</span>
            <span class="status-tag sm" :class="deployClass(deployStatus)">
              <i></i>{{ deployStatusText }}
            </span>
          </div>
          <div v-if="deployStatus === 'DEPLOYED' && deployUrl" class="deploy-panel-link">
            <code>{{ deployUrl }}</code>
            <button
              type="button"
              class="mini-icon-btn copy-mini"
              aria-label="复制链接"
              @click="copyDeployUrl"
            >
              <AppIcon name="copy" />
            </button>
          </div>
          <p v-else class="deploy-panel-empty">
            还没有部署，点击工作台顶栏「立即部署」后，这里会显示可分享的网址。
          </p>
        </div>

        <div class="detail-actions">
          <button type="button" class="btn btn-ghost btn-sm" @click="editApp">
            <AppIcon name="edit" />修改
          </button>
          <button type="button" class="btn btn-pink btn-sm" @click="handleDeleteApp">
            <AppIcon name="trash" />删除
          </button>
        </div>
      </div>
    </a-modal>

    <AppEditModal v-model:open="editVisible" :app="app" @saved="onAppSaved" />

    <a-modal
      v-model:open="renameVisible"
      title="修改应用名称"
      :confirm-loading="renaming"
      ok-text="保存"
      cancel-text="取消"
      @ok="submitRename"
    >
      <div class="field">
        <span class="field-label">应用名称</span>
        <span class="input-wrap">
          <AppIcon name="edit" class="input-icon" />
          <input
            v-model="renameValue"
            class="input"
            maxlength="256"
            placeholder="请输入应用名称"
            :disabled="renaming"
            @keydown.enter.prevent="submitRename"
          />
        </span>
        <span class="field-hint">还能输入 {{ 256 - renameValue.length }} 个字符</span>
      </div>
    </a-modal>
  </div>
</template>
