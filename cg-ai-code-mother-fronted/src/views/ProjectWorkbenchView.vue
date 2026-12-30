<script setup lang="ts">
import { computed, nextTick, onMounted, onUnmounted, ref, watch } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { message, Modal } from 'ant-design-vue'
import AppIcon from '@/components/AppIcon.vue'
import AppEditModal from '@/components/AppEditModal.vue'
import ProjectFileTree from '@/components/ProjectFileTree.vue'
import VisualSelectionChip from '@/components/VisualSelectionChip.vue'
import VisualSelectionBadge from '@/components/VisualSelectionBadge.vue'
import mascotAvatar from '@/assets/mascot-avatar.jpg'
import { useAppDisplay } from '@/composables/useAppDisplay'
import { highlightCode, codeKind } from '@/composables/useCodeHighlight'
import { burstAt } from '@/composables/useConfetti'
import { useProjectBuild } from '@/composables/useProjectBuild'
import { useVisualSelection } from '@/composables/useVisualSelection'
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
  VisualSelection,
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
}

type LiveBlock = LiveTextBlock | LiveCodeBlock

const liveBlocks = ref<LiveBlock[]>([])
let liveBlockSeq = 0
/** 本轮流式写入/修改后的文件内容快照（path → content），用于右侧代码实时展示 */
const liveFileContents = ref<Record<string, string>>({})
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
    returnToPreviewIfNeeded()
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

/** 生成中自动切到源码页签后，生成结束且构建成功时自动切回预览 */
const autoPreviewReturn = ref(false)

function returnToPreviewIfNeeded() {
  if (!autoPreviewReturn.value) return
  autoPreviewReturn.value = false
  rightTab.value = 'preview'
}

function switchTab(tab: RightTab) {
  rightTab.value = tab
  // 用户手动切到源码/日志：视为主动查看，生成结束后不再强制拉回预览
  if (tab !== 'preview') autoPreviewReturn.value = false
  if (tab === 'log') void refreshLog(true)
}

/* ---- 预览 ---- */
const previewUrl = ref('')
const previewKey = ref(0)
const previewLoading = ref(false)
const previewError = ref('')

/* ==================== 可视化修改：选择页面元素（方案 21） ==================== */
const previewFrame = ref<HTMLIFrameElement | null>(null)
const canSelectElement = computed(
  () =>
    loaded.value &&
    buildStatus.value === 'SUCCESS' &&
    Boolean(previewUrl.value) &&
    !generating.value &&
    !building.value &&
    !previewLoading.value,
)
const selectHint = computed(() => {
  if (buildStatus.value === 'BUILDING' || building.value) return '项目正在构建中，构建完成后可选择元素'
  if (buildStatus.value === 'FAILED') return '项目构建失败，构建成功后可选择元素'
  if (buildStatus.value !== 'SUCCESS') return '构建完成后可选择元素'
  if (!previewUrl.value || previewLoading.value) return '预览加载中，请稍候'
  if (generating.value) return '正在生成中，请稍候'
  if (!agentReady.value) return '当前预览暂不支持选择元素，请刷新预览后重试'
  if (selectingElement.value) return '点击右侧预览中的元素进行选择（按 Esc 取消）'
  if (selectedElement.value) return '可直接点击预览中的其他元素替换；按 Esc 或点 × 清除'
  return '在右侧预览中点选要修改的页面元素'
})

const {
  selecting: selectingElement,
  selected: selectedElement,
  agentReady,
  onFrameLoad,
  toggleSelecting,
  reselect: reselectElement,
  clearSelection,
  restoreSelection,
  resetForPreview,
} = useVisualSelection({
  iframeRef: previewFrame,
  // 预览 iframe 带 sandbox（无 allow-same-origin），文档 origin 为不透明 null：
  // 宿主 → 子页面 postMessage 必须用 '*'，否则按精确 origin 发送会被浏览器丢弃导致握手无响应
  getTargetOrigin: () => '*',
  canOperate: canSelectElement,
  onInvalidated: (reason) => {
    message.info(
      reason === 'route-change'
        ? '页面已切换，请重新选择要修改的元素'
        : '已选元素已不存在，请重新选择',
    )
  },
})

// 进入构建态（自动构建或手动重新构建）时清空已选与选择态
watch(building, (value) => {
  if (value) resetForPreview()
})

async function loadPreview() {
  if (!app.value || app.value.codeGenType !== 'vue') return
  if (buildStatus.value !== 'SUCCESS') return
  previewLoading.value = true
  previewError.value = ''
  try {
    previewUrl.value = await fetchPreviewUrl()
    previewKey.value += 1
    resetForPreview()
  } catch (e) {
    previewUrl.value = ''
    previewError.value = e instanceof Error ? e.message : '预览地址获取失败'
    resetForPreview()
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
/** 右侧代码区打开的文件页签（生成中自动写入的文件会置顶并激活） */
const openFiles = ref<string[]>([])
/** 「全部文件」折叠面板开关 */
const allFilesOpen = ref(false)

/** 正在写入 / 修改的文件路径（实时读自工具调用轨迹） */
const runningFilePaths = computed<Set<string>>(() => {
  const set = new Set<string>()
  for (const call of liveToolCalls.value) {
    if (call.status === 'running' && call.path && isCodeFileTool(call.tool)) {
      set.add(call.path)
    }
  }
  return set
})

const activeFileRunning = computed(
  () => Boolean(activeFile.value) && runningFilePaths.value.has(activeFile.value),
)

/** 当前文件内容：生成中优先用本轮写入的最新内容，否则用已保存的工程源码 */
const activeFileContent = computed(() => {
  const path = activeFile.value
  if (!path) return ''
  const live = liveFileContents.value[path]
  if (live !== undefined) return live
  return sourceFiles.value.find((file) => file.path === path)?.content || ''
})
const highlightedCode = computed(() =>
  highlightCode(activeFileContent.value, codeKind(activeFile.value)),
)
const activeLineCount = computed(() =>
  activeFileContent.value ? activeFileContent.value.split('\n').length : 0,
)

function baseName(path: string) {
  const index = path.lastIndexOf('/')
  return index >= 0 ? path.slice(index + 1) : path
}

/** 文件页签图标类别（与文件树 ProjectFileTree 保持一致） */
function fileIconKind(path: string) {
  const name = baseName(path).toLowerCase()
  if (name.endsWith('.vue')) return 'vue'
  if (name.endsWith('.css')) return 'css'
  if (name.endsWith('.js') || name.endsWith('.mjs') || name.endsWith('.ts') || name.endsWith('.json')) {
    return 'js'
  }
  if (name.endsWith('.html') || name.endsWith('.htm')) return 'html'
  return 'other'
}

function pickDefaultFile(files: AppFile[]) {
  const preferred = ['src/views/HomeView.vue', 'src/App.vue', 'src/main.js', 'src/main.ts']
  for (const path of preferred) {
    if (files.some((file) => file.path === path)) return path
  }
  const vueFile = files.find((file) => file.path.endsWith('.vue'))
  return vueFile?.path || files[0]?.path || ''
}

/** 保证文件在右侧页签中存在；front=true 时放到最前（最近改动优先） */
function ensureOpenFile(path: string, front = false) {
  if (!path) return
  const list = openFiles.value
  if (!list.includes(path)) {
    openFiles.value = front ? [path, ...list] : [...list, path]
  } else if (front && list[0] !== path) {
    openFiles.value = [path, ...list.filter((item) => item !== path)]
  }
}

/** 右侧打开指定文件的代码并切到源码页签 */
function focusCodeFile(path: string) {
  if (!path) return
  const exists =
    liveFileContents.value[path] !== undefined ||
    runningFilePaths.value.has(path) ||
    sourceFiles.value.some((file) => file.path === path)
  if (!exists) {
    message.info('该文件当前不存在，可能已被后续修改或删除')
    return
  }
  ensureOpenFile(path, true)
  activeFile.value = path
  autoPreviewReturn.value = false
  rightTab.value = 'source'
  allFilesOpen.value = false
}

/** 生成中：工具开始写/改文件时，右侧实时切到该文件 */
function followLiveFile(path: string) {
  if (!path) return
  ensureOpenFile(path, true)
  activeFile.value = path
  allFilesOpen.value = false
  rightTab.value = 'source'
  autoPreviewReturn.value = true
}

function switchFile(path: string) {
  ensureOpenFile(path)
  activeFile.value = path
  allFilesOpen.value = false
  autoPreviewReturn.value = false
  rightTab.value = 'source'
}

async function loadSourceFiles() {
  sourceLoading.value = true
  sourceError.value = false
  try {
    const files = await getPlatformSourceApi(appId)
    sourceFiles.value = files
    // 只保留仍存在的打开页签（生成中被删除的文件会被移除）
    openFiles.value = openFiles.value.filter((path) => files.some((file) => file.path === path))
    if (!activeFile.value || !files.some((file) => file.path === activeFile.value)) {
      activeFile.value = pickDefaultFile(files)
    }
    if (activeFile.value) ensureOpenFile(activeFile.value)
  } catch {
    sourceError.value = true
  } finally {
    sourceLoading.value = false
  }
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

/** 「本次改动」文件行：点击跳到右侧对应文件的代码页签 */
function openChangeFile(item: FileChangeItem) {
  if (item.action === 'delete') {
    message.info('该文件已删除，没有可查看的代码')
    return
  }
  focusCodeFile(item.path)
}

/** 生成中「STEP 卡片」：点击跳到右侧对应文件的代码页签 */
function openStepFile(block: LiveCodeBlock) {
  if (block.tool === 'delete_file' || block.action === 'delete') {
    message.info('该文件已删除，没有可查看的代码')
    return
  }
  focusCodeFile(block.path)
}

/** 生成中步骤卡片编号（按写入/修改/删除动作出现顺序 STEP 1、2、3…） */
const liveStepNumbers = computed<Record<string, number>>(() => {
  const map: Record<string, number> = {}
  let n = 0
  for (const block of liveBlocks.value) {
    if (block.type === 'code') {
      n += 1
      map[block.key] = n
    }
  }
  return map
})

function stepActionText(block: LiveCodeBlock) {
  if (block.tool === 'delete_file' || block.action === 'delete') return '删除'
  if (block.action === 'create') return '创建'
  return '更新'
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

function isCodeFileTool(tool: string) {
  return tool === 'write_file' || tool === 'edit_file'
}

function isFileChangeTool(tool: string) {
  return tool === 'write_file' || tool === 'edit_file' || tool === 'delete_file'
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
    if (isFileChangeTool(tool.tool) && tool.path) {
      pushLiveCodeStart(tool.tool, tool.path)
      // 写/改文件时右侧实时切到该文件；删除文件只留步骤卡片，不切走
      if (isCodeFileTool(tool.tool)) followLiveFile(tool.path)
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
  // 写入/修改/删除文件结束：步骤卡片转为完成态；写入内容同步到右侧代码实时展示（失败则移除占位）
  if (isFileChangeTool(tool.tool) && tool.path) {
    const running = takeRunningCodeBlock(tool.tool, tool.path)
    if (tool.status === 'failed') {
      if (running) removeLiveBlock(running)
    } else if (tool.tool === 'delete_file') {
      let block = running
      if (!block) {
        pushLiveCodeStart(tool.tool, tool.path)
        block = liveBlocks.value[liveBlocks.value.length - 1] as LiveCodeBlock
      }
      block.status = 'success'
      block.action = 'delete'
      const next = { ...liveFileContents.value }
      delete next[tool.path]
      liveFileContents.value = next
    } else if (typeof tool.content === 'string') {
      let block = running
      if (!block) {
        pushLiveCodeStart(tool.tool, tool.path)
        block = liveBlocks.value[liveBlocks.value.length - 1] as LiveCodeBlock
      }
      block.status = 'success'
      block.action = (tool.action as FileChangeAction | null) ?? null
      liveFileContents.value = { ...liveFileContents.value, [tool.path]: tool.content }
    } else if (running) {
      running.status = 'success'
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

function pushUserMessage(text: string, id: number, selection?: VisualSelection | null) {
  messages.value.push({
    id,
    appId,
    role: 'user',
    content: text,
    status: 'SUCCESS',
    visualSelection: selection ?? null,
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
  const selectionSnapshot = automatic ? null : selectedElement.value
  if (!automatic && !text) {
    triggerComposerShake()
    if (selectionSnapshot) {
      message.warning('请描述要如何修改这个元素')
      nextTick(() => document.getElementById('projectChatInput')?.focus())
    } else {
      message.warning('先告诉 LULU 你想怎么改吧')
    }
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
  autoPreviewReturn.value = false
  cancelTextFlush()
  resetForPreview()
  chatAutoFollow.value = true
  const tempUserId = -Date.now()
  const tempAssistantId = tempUserId - 1
  pushUserMessage(text, tempUserId, selectionSnapshot)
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
        // 修改完成即切回预览：构建中展示「正在构建」占位，构建成功后自动刷新出预览
        returnToPreviewIfNeeded()
        message.success(
          deployStatus.value === 'DEPLOYED'
            ? '工程代码已更新并开始重新构建，重新部署后线上链接才会生效'
            : '工程代码已生成并保存，正在构建项目…',
        )
      } else if (latest === 'SUCCESS') {
        await loadPreview()
        returnToPreviewIfNeeded()
        message.success(
          deployStatus.value === 'DEPLOYED'
            ? '工程代码已更新，重新部署后线上链接才会生效'
            : '工程项目生成完成，快在右边看看效果吧',
        )
      } else {
        returnToPreviewIfNeeded()
        message.success('工程代码已保存')
      }
    },
    onError: (error) => {
      settled = true
      cancelTextFlush()
      autoPreviewReturn.value = false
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
        if (selectionSnapshot) restoreSelection(selectionSnapshot)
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
  }, selectionSnapshot)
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
                <VisualSelectionBadge v-if="msg.visualSelection" :selection="msg.visualSelection" />
              </div>
              <div class="avatar avatar-me">{{ meChar }}</div>
            </div>

            <!-- AI 消息 -->
            <div v-else class="msg-row ai">
              <div class="avatar avatar-ai"><img :src="mascotAvatar" alt="LULU" /></div>
              <div class="msg-stack">
                <!-- 生成中：按发生顺序展示文字段落与写入/修改文件的步骤卡片（代码在右侧实时展示） -->
                <template v-if="isStreamingAssistant(msg) && msg.status !== 'FAILED'">
                  <template v-for="block in liveBlocks" :key="block.key">
                    <div v-if="block.type === 'text'" class="bubble bubble-ai">
                      {{ block.text }}
                    </div>
                    <button
                      v-else
                      type="button"
                      class="step-card"
                      :class="{ running: block.status === 'running' }"
                      :title="block.path"
                      @click="openStepFile(block)"
                    >
                      <span class="step-no">STEP {{ liveStepNumbers[block.key] }}</span>
                      <span class="step-ic"><AppIcon name="code" /></span>
                      <span class="step-body">
                        <span class="step-title">
                          {{ stepActionText(block) }} {{ baseName(block.path) }}
                        </span>
                        <span class="step-path">{{ block.path }}</span>
                      </span>
                      <span v-if="block.status === 'running'" class="mini-spinner step-spin"></span>
                      <AppIcon v-else name="check" class="step-check" />
                    </button>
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

                <!-- 本次改动：历史消息汇总；点击文件行跳到右侧对应文件的代码页签 -->
                <div
                  v-if="
                    !isStreamingAssistant(msg) &&
                    msg.status !== 'FAILED' &&
                    fileChangesOf(msg).length
                  "
                  class="file-card"
                >
                  <button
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
                  <div v-if="isChangesOpen(msg)" class="file-list">
                    <div
                      v-for="item in fileChangesOf(msg)"
                      :key="item.path"
                      class="file-item"
                    >
                      <button
                        type="button"
                        class="file-row file-row-btn"
                        :title="
                          item.action === 'delete' ? '该文件已删除' : `查看 ${item.path} 的代码`
                        "
                        @click="openChangeFile(item)"
                      >
                        <span class="file-badge" :class="item.action">
                          {{ fileActionText(item.action) }}
                        </span>
                        <span class="file-path">{{ item.path }}</span>
                        <span v-if="item.running" class="mini-spinner file-spinner"></span>
                        <span v-else class="file-toggle">
                          {{ item.action === 'delete' ? '已删除' : '查看代码' }}
                        </span>
                      </button>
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
            <VisualSelectionChip
              v-if="selectedElement"
              :selection="selectedElement"
              class="ve-chip-inline"
              @clear="clearSelection()"
              @reselect="reselectElement"
            />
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
                <button
                  type="button"
                  class="ve-toggle"
                  :class="{ active: selectingElement }"
                  :disabled="!canSelectElement || !agentReady"
                  :title="selectHint"
                  @click="toggleSelecting"
                >
                  <AppIcon name="magic" />
                  <span>{{ selectingElement ? '选择中…' : selectedElement ? '重选元素' : '选择元素' }}</span>
                </button>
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
                  ref="previewFrame"
                  class="preview-frame wb-preview-frame"
                  :src="previewUrl"
                  sandbox="allow-scripts allow-forms allow-modals"
                  title="工程项目预览"
                  @load="onFrameLoad"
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

          <!-- 源码：多文件 Tab 栏 + 行号代码（生成中实时跟随正在写入的文件） -->
          <div v-else-if="rightTab === 'source'" class="wb-source">
            <div class="code-tabs" role="tablist" aria-label="工程代码文件">
              <div class="code-tab-scroll">
                <button
                  v-for="file in openFiles"
                  :key="file"
                  type="button"
                  role="tab"
                  class="code-tab"
                  :class="{ active: activeFile === file }"
                  :aria-selected="activeFile === file"
                  :title="file"
                  @click="switchFile(file)"
                >
                  <i class="ft-ic" :class="fileIconKind(file)"></i>
                  <span class="code-tab-name">{{ baseName(file) }}</span>
                  <span
                    v-if="runningFilePaths.has(file)"
                    class="mini-spinner code-tab-spin"
                  ></span>
                </button>
                <span v-if="!openFiles.length" class="code-tab-empty">暂无打开的文件</span>
              </div>
              <button
                type="button"
                class="code-all-btn"
                :class="{ active: allFilesOpen }"
                :aria-expanded="allFilesOpen"
                aria-controls="project-all-files"
                @click="allFilesOpen = !allFilesOpen"
              >
                <AppIcon name="code" />
                <span>全部文件</span>
                <b v-if="sourceFiles.length">{{ sourceFiles.length }}</b>
              </button>
            </div>
            <div class="source-view">
              <div class="source-head">
                <span class="source-path" :title="activeFile">{{ activeFile || '未选择文件' }}</span>
                <span v-if="activeFile" class="source-meta">
                  <span v-if="activeFileRunning" class="source-running">
                    <span class="mini-spinner"></span>正在生成…
                  </span>
                  <template v-else>
                    {{ activeLineCount }} 行 · {{ activeFileContent.length }} 字符
                  </template>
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
              <div
                v-else-if="activeFileRunning && !activeFileContent"
                class="wb-state"
              >
                <span class="mini-spinner"></span>
                <h4>AI 正在生成 {{ baseName(activeFile) }}</h4>
                <p>写入完成后这里会自动显示代码</p>
              </div>
              <div v-else-if="!sourceFiles.length" class="wb-state">
                <h4>{{ generating ? 'AI 正在生成工程文件' : '还没有工程源码' }}</h4>
                <p>{{ generating ? '文件写入后会显示在这里' : '在左侧描述你的需求，LULU 会搭建出完整工程' }}</p>
              </div>
              <div v-else-if="activeFile" class="code-view">
                <div class="code-gutter" aria-hidden="true">
                  <div v-for="n in activeLineCount" :key="n" class="code-ln">{{ n }}</div>
                </div>
                <pre class="source-pre"><code v-html="highlightedCode"></code></pre>
              </div>
              <div v-else class="wb-state">
                <h4>选择一个文件查看代码</h4>
                <p>从上方文件页签或「全部文件」中选择一个文件</p>
              </div>
            </div>
            <div v-if="allFilesOpen" class="code-all-mask" @click="allFilesOpen = false"></div>
            <div v-if="allFilesOpen" id="project-all-files" class="code-all-pop">
              <div class="code-all-head">
                <AppIcon name="code" />
                <span>全部工程文件</span>
                <b>{{ sourceFiles.length }}</b>
                <button
                  type="button"
                  class="mini-icon-btn"
                  aria-label="关闭文件列表"
                  @click="allFilesOpen = false"
                >
                  <AppIcon name="close" />
                </button>
              </div>
              <ProjectFileTree
                :files="sourceFiles"
                :active-path="activeFile"
                @select="switchFile"
              />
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
