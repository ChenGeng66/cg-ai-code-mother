<script setup lang="ts">
import { computed, nextTick, onMounted, onUnmounted, ref } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { message, Modal } from 'ant-design-vue'
import AppIcon from '@/components/AppIcon.vue'
import AppEditModal from '@/components/AppEditModal.vue'
import mascotAvatar from '@/assets/mascot-avatar.jpg'
import { useAppDisplay } from '@/composables/useAppDisplay'
import { highlightCode, codeKind } from '@/composables/useCodeHighlight'
import { burstAt } from '@/composables/useConfetti'
import { useUserStore } from '@/stores/user'
import {
  chatToGenCodeApi,
  deployAppApi,
  downloadPlatformAppApi,
  getDeployStatusApi,
  getMessagesApi,
  getPlatformAppApi,
  getPlatformPreviewApi,
  getPlatformSourceApi,
  updatePlatformAppApi,
  deletePlatformAppApi,
} from '@/api/app'
import type {
  ChatHistoryPage,
  ChatMessage,
  DeployStatus,
  DeployVO,
  PlatformApp,
  SseCode,
  SseStatus,
} from '@/types/app'

const route = useRoute()
const router = useRouter()
const appId = Number(route.params.id)
const { formatTime, timeAgo, deployClass, modeText, modeClass } = useAppDisplay()
const userStore = useUserStore()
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
const genFiles = ref<Record<string, string>>({})
/** 已落盘的最新源码（历史回显用）：进入页面或生成完成后从 /source 读取 */
const historyFiles = ref<Record<string, string>>({})
const genFailed = ref(false)
const activeFile = ref('')
const previewHtml = ref('')
const previewKey = ref(0)
const previewLoading = ref(false)

const lastMessage = computed(() => messages.value[messages.value.length - 1])
/** 生成中/流式占位消息存在时展示流式缓冲，否则展示已落盘源码 */
const usingStreamCode = computed(
  () =>
    generating.value ||
    Boolean(lastMessage.value && lastMessage.value.role === 'assistant' && lastMessage.value.id < 0),
)
const codeFiles = computed<Record<string, string>>(() =>
  usingStreamCode.value ? genFiles.value : historyFiles.value,
)
const fileNames = computed(() => Object.keys(codeFiles.value))
const activeCode = computed(
  () => codeFiles.value[activeFile.value] || codeFiles.value[fileNames.value[0] ?? ''] || '',
)
const highlightedCode = computed(() =>
  highlightCode(activeCode.value, codeKind(activeFile.value || fileNames.value[0] || 'index.html')),
)
const streamCodeLength = computed(() =>
  fileNames.value.reduce((sum, name) => sum + (codeFiles.value[name]?.length || 0), 0),
)
const hasPreview = computed(() => Boolean(previewHtml.value) && !generating.value)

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

function fileKind(name: string) {
  if (name.endsWith('.css')) return 'css'
  if (name.endsWith('.js')) return 'js'
  if (name.endsWith('.html') || name.endsWith('.htm')) return 'html'
  return 'other'
}

function showCodeCard(msg: ChatMessage) {
  if (msg.role !== 'assistant') return false
  // 失败消息不展示代码卡片；历史中未结束的 GENERATING 占位也不展示（流式临时消息 id<0 仍展示实时缓冲）
  if (msg.status === 'FAILED') return false
  if (msg.status === 'GENERATING' && msg.id > 0) return false
  const list = messages.value
  // 只在最后一条 AI 消息下方展示代码：历史回显最新源码，流式时展示实时缓冲
  if (list[list.length - 1] !== msg) return false
  if (genFailed.value) return false
  if (generating.value) return true
  return fileNames.value.length > 0
}

function formatCount(value: number) {
  return value.toLocaleString('en-US')
}

// ===== 流式代码展示：rAF 合批刷新 + 跟随滚动 =====
// 后端 code 事件可能在短时间内大量到达，逐个事件改响应式状态会压死主线程（页面无响应），
// 这里先写入普通缓冲区，每帧最多合并刷新一次。
const codeAutoFollow = ref(true)
const chatAutoFollow = ref(true)
let codeBuffer: Record<string, string> = {}
let codeRafId: number | null = null
const NEAR_BOTTOM_OFFSET = 24

const composerShake = ref(false)
let shakeTimer: ReturnType<typeof setTimeout> | undefined
let scrollRaf: number | null = null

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
  return el.scrollHeight - el.scrollTop - el.clientHeight <= NEAR_BOTTOM_OFFSET
}

function onChatScroll() {
  const list = document.getElementById('chat-message-list')
  if (!list) return
  chatAutoFollow.value = isNearBottom(list)
  // 上滑到顶部附近自动向前加载更早历史（rAF 节流，loadingMore 互斥防重）
  if (list.scrollTop <= 40 && hasMore.value && !loadingMore.value && messages.value.length > 0) {
    if (scrollRaf !== null) return
    scrollRaf = window.requestAnimationFrame(() => {
      scrollRaf = null
      void loadOlder()
    })
  }
}

function onCodeScroll() {
  const box = document.getElementById('stream-code-box')
  if (box) codeAutoFollow.value = isNearBottom(box)
}

function scrollCodeToBottom() {
  if (!codeAutoFollow.value) return
  nextTick(() => {
    const box = document.getElementById('stream-code-box')
    if (box) box.scrollTop = box.scrollHeight
  })
}

function flushCodeBuffer() {
  codeRafId = null
  const paths = Object.keys(codeBuffer)
  if (!paths.length) return
  const next = { ...genFiles.value }
  for (const path of paths) {
    next[path] = (next[path] || '') + codeBuffer[path]
  }
  codeBuffer = {}
  genFiles.value = next
  scrollCodeToBottom()
}

function scheduleCodeFlush() {
  if (codeRafId !== null) return
  codeRafId = window.requestAnimationFrame(flushCodeBuffer)
}

function cancelCodeFlush() {
  if (codeRafId !== null) {
    window.cancelAnimationFrame(codeRafId)
    codeRafId = null
  }
}

function resetCodeStream() {
  cancelCodeFlush()
  codeBuffer = {}
  genFiles.value = {}
  activeFile.value = ''
  codeAutoFollow.value = true
}

function selectFile(name: string) {
  activeFile.value = name
  codeAutoFollow.value = true
  scrollCodeToBottom()
}

const deployStatus = ref<DeployStatus>('NOT_DEPLOYED')
const deployUrl = ref('')
const deploying = ref(false)
const downloading = ref(false)
const deployBtn = ref<HTMLButtonElement | null>(null)
let pollTimer: number | null = null
let pollCount = 0
let autoStarted = false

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

/** 部署按钮悬浮说明：解释「重新部署」是把最新代码更新到同一个线上链接 */
const deployHint = computed(() => {
  switch (deployStatus.value) {
    case 'DEPLOYED':
      return '重新部署：把最新生成的代码同步到线上网站，访问链接保持不变'
    case 'DEPLOYING':
      return '正在部署，请稍候片刻'
    case 'FAILED':
      return '上次部署失败了，点击重新尝试部署'
    default:
      return '把当前生成的网站发布到线上，生成一个可分享的访问链接'
  }
})

const canDeploy = computed(
  () => loaded.value && app.value?.generated === 1 && deployStatus.value !== 'DEPLOYING' && !generating.value,
)

const stageMap: Record<string, string> = {
  GENERATING: 'AI 正在理解需求并生成代码',
  VALIDATING: '正在检查代码完整性',
  SAVING: '正在保存生成结果',
  RETRY: '正在优化并重新生成',
}

onMounted(async () => {
  if (!appId || Number.isNaN(appId)) {
    message.error('应用 ID 非法')
    router.push('/')
    return
  }
  // 并行请求应用详情 + 最新 10 条历史；详情失败则直接返回，不触发任何自动生成
  const [detailRes, historyRes] = await Promise.allSettled([
    getPlatformAppApi(appId),
    getMessagesApi(appId, undefined, HISTORY_PAGE_SIZE),
  ])
  if (detailRes.status !== 'fulfilled') {
    // 请求层已统一提示错误
    return
  }
  app.value = detailRes.value
  // 工程项目使用专用工作台（工具时间线 / 预览 / 源码 / 构建日志）
  if (app.value.codeGenType === 'vue') {
    await router.replace(`/app/project/${appId}`)
    return
  }
  loaded.value = true
  await loadDeploy()

  let historyOk = false
  if (historyRes.status === 'fulfilled') {
    applyFirstPage(historyRes.value)
    historyOk = true
  } else {
    historyError.value = true
  }

  if (app.value.generated === 1) {
    await Promise.all([loadSourceFiles(), loadPreview()])
    scrollMessages(true)
    void maybeFillHistory()
  } else if (historyOk && !messages.value.length && !autoStarted) {
    // 严格条件：历史加载成功 + 没有任何历史 + 未生成 + initPrompt 非空，才自动首生成
    autoStarted = true
    const prompt = app.value.initPrompt?.trim()
    if (prompt) await send(prompt, true)
  } else if (historyOk) {
    // 有历史但已生成标记缺失（异常数据）：只展示历史，不自动重发
    void maybeFillHistory()
  }
})

onUnmounted(() => {
  stopPolling()
  cancelCodeFlush()
  if (shakeTimer) clearTimeout(shakeTimer)
  if (scrollRaf !== null) {
    window.cancelAnimationFrame(scrollRaf)
    scrollRaf = null
  }
})

/** 应用首屏历史（最新一页）：覆盖消息列表并更新游标状态 */
function applyFirstPage(page: ChatHistoryPage) {
  messages.value = page.list
  hasMore.value = page.hasMore
  nextCursor.value = page.nextCursor
  historyError.value = false
}

/** 首次历史加载失败后点击重试（不触发自动生成） */
async function retryHistory() {
  if (loadingMore.value) return
  loadingMore.value = true
  loadMoreError.value = false
  try {
    const page = await getMessagesApi(appId, undefined, HISTORY_PAGE_SIZE)
    applyFirstPage(page)
    if (app.value?.generated === 1) {
      await Promise.all([loadSourceFiles(), loadPreview()])
    }
    scrollMessages(true)
    void maybeFillHistory()
  } catch {
    historyError.value = true
  } finally {
    loadingMore.value = false
  }
}

/** 向前加载更早 10 条历史：拼接头部并保持滚动位置 */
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

/** 首屏内容不足一屏但还有更早历史时，主动加载一次填满滚动区 */
async function maybeFillHistory() {
  await nextTick()
  const el = document.getElementById('chat-message-list')
  if (el && hasMore.value && !loadingMore.value && el.scrollHeight <= el.clientHeight + 4) {
    void loadOlder()
  }
}

/** 把本轮乐观插入的临时消息就地替换为后端真实消息 id / 状态 / 内容 */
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
    // 用户主动上滑查看历史时不再强行拉回底部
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

async function send(text = input.value.trim(), automatic = false) {
  if (!automatic && !text) {
    triggerComposerShake()
    message.warning('先告诉 LULU 你想怎么改吧')
    return
  }
  if (generating.value || !loaded.value) return
  generating.value = true
  errorText.value = ''
  genFailed.value = false
  stageText.value = 'AI 正在理解需求并生成代码'
  resetCodeStream()
  previewHtml.value = ''
  chatAutoFollow.value = true
  const tempUserId = -Date.now()
  const tempAssistantId = tempUserId - 1
  pushUserMessage(text, tempUserId)
  upsertAssistantMessage(stageText.value, tempAssistantId)
  if (!automatic) input.value = ''
  scrollMessages(true)

  await chatToGenCodeApi(appId, text, {
    onStatus: (status: SseStatus) => {
      stageText.value = stageMap[status.stage] || status.message
      upsertAssistantMessage(stageText.value)
      if (status.stage === 'RETRY') {
        resetCodeStream()
      }
    },
    onCode: (code: SseCode) => {
      if (!code.path) return
      if (!activeFile.value) activeFile.value = code.path
      // 先写入非响应式缓冲区，按帧合并后再更新界面，避免高频重渲染卡死页面
      codeBuffer[code.path] = (codeBuffer[code.path] || '') + code.text
      scheduleCodeFlush()
    },
    onResult: async (result) => {
      stageText.value = '生成完成'
      if (typeof result.userMessageId === 'number' && typeof result.assistantMessageId === 'number') {
        // 用后端返回的真实 id 就地替换临时消息，不重拉整页历史（保留已向前加载的更早消息）
        replaceTempMessages(
          tempUserId,
          tempAssistantId,
          result.userMessageId,
          result.assistantMessageId,
          { status: 'SUCCESS', content: result.summary || '生成完成' },
        )
      } else {
        messages.value = messages.value.filter(
          (item) => item.id !== tempUserId && item.id !== tempAssistantId,
        )
      }
      try {
        app.value = await getPlatformAppApi(appId)
      } catch {
        // 保留旧详情，请求层已提示
      }
      // 拉取最新落盘源码，替换流式缓冲用于完成后的代码展示
      await loadSourceFiles()
      await loadPreview()
      if (deployStatus.value === 'DEPLOYED') {
        message.success('应用已更新，重新部署后线上链接才会生效')
      } else {
        message.success('网站生成完成，快在右边看看效果吧')
      }
    },
    onError: (error) => {
      if (
        typeof error.assistantMessageId === 'number' &&
        typeof error.userMessageId === 'number'
      ) {
        // 已受理落库的失败：就地替换为真实 id 并标记 FAILED，失败记录已由后端落库
        genFailed.value = true
        errorText.value = `生成失败（${error.code}）：${error.message}`
        replaceTempMessages(
          tempUserId,
          tempAssistantId,
          error.userMessageId,
          error.assistantMessageId,
          { status: 'FAILED', content: error.message },
        )
        message.error(errorText.value)
      } else {
        // 前置校验失败（42900/40010/40300/50300 等）或网络异常：未落库，移除乐观气泡
        messages.value = messages.value.filter(
          (item) => item.id !== tempUserId && item.id !== tempAssistantId,
        )
        if (!automatic) input.value = text
        scrollMessages(true)
        message.error(`生成失败（${error.code}）：${error.message}`)
      }
    },
    onDone: () => {
      cancelCodeFlush()
      flushCodeBuffer()
      generating.value = false
      scrollMessages()
    },
  })
}

async function loadSourceFiles() {
  try {
    const files = await getPlatformSourceApi(appId)
    const map: Record<string, string> = {}
    for (const file of files) map[file.path] = file.content
    historyFiles.value = map
    if (!activeFile.value || !(activeFile.value in map)) {
      activeFile.value = files[0]?.path || ''
    }
  } catch {
    historyFiles.value = {}
  }
}

async function loadPreview() {
  // 注意：result 事件先于 done 到达，此时 generating 仍为 true，不能以它作为拦截条件
  if (!app.value || app.value.generated !== 1) return
  previewLoading.value = true
  try {
    const preview = await getPlatformPreviewApi(appId)
    previewHtml.value = preview.html
    previewKey.value += 1
  } catch {
    previewHtml.value = ''
  } finally {
    previewLoading.value = false
  }
}

function refreshPreview() {
  previewKey.value += 1
  message.success('预览已刷新')
}

function applyDeploy(vo: DeployVO) {
  deployStatus.value = vo.deployStatus || 'NOT_DEPLOYED'
  deployUrl.value = vo.deployUrl || ''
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
    startPolling()
  }
}

function stopPolling() {
  if (pollTimer !== null) {
    window.clearInterval(pollTimer)
    pollTimer = null
  }
}

function startPolling() {
  stopPolling()
  pollCount = 0
  pollTimer = window.setInterval(async () => {
    pollCount += 1
    try {
      const vo = await getDeployStatusApi(appId)
      applyDeploy(vo)
      if (vo.deployStatus === 'DEPLOYED') {
        stopPolling()
        deploying.value = false
        celebrateDeploy()
        message.success('部署成功，线上链接已可用，快分享给朋友吧')
        return
      }
      if (vo.deployStatus === 'FAILED') {
        stopPolling()
        deploying.value = false
        message.error('部署失败，可点击「重试部署」再试一次')
        return
      }
    } catch {
      // 单次轮询失败时继续重试
    }
    if (pollCount >= 40) {
      stopPolling()
      deploying.value = false
      message.warning('部署还在路上，稍后刷新看看状态吧')
    }
  }, 1500)
}

/** 下载源码 ZIP：后端打包当前应用原始源码（过滤 node_modules/dist/build/隐藏文件），浏览器保存到本地 */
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
      startPolling()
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

async function copyDeployUrl() {
  if (!deployUrl.value) return
  try {
    if (navigator.clipboard?.writeText) {
      await navigator.clipboard.writeText(deployUrl.value)
    } else {
      const textarea = document.createElement('textarea')
      textarea.value = deployUrl.value
      textarea.style.position = 'fixed'
      textarea.style.opacity = '0'
      document.body.appendChild(textarea)
      textarea.select()
      document.execCommand('copy')
      document.body.removeChild(textarea)
    }
    message.success('链接已复制，快去分享给朋友吧')
  } catch {
    message.warning('复制失败，请手动选中链接复制')
  }
}

// 应用详情
const detailVisible = ref(false)

function openDetail() {
  if (loaded.value && app.value) detailVisible.value = true
}

async function handleDeleteApp() {
  if (!app.value) return
  Modal.confirm({
    title: `确认删除「${app.value.appName}」？`,
    content: '删除后应用、代码、对话和部署链接都会失效，且不可恢复。',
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

// 应用名称修改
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

// 修改应用信息：在当前页弹出编辑弹窗，不跳转独立编辑页
const editVisible = ref(false)

function editApp() {
  detailVisible.value = false
  editVisible.value = true
}

function onAppSaved(updated: PlatformApp) {
  app.value = { ...(app.value || updated), ...updated }
}
</script>

<template>
  <div class="workspace">
    <header class="ws-header">
      <button type="button" class="round-btn" aria-label="返回首页" @click="router.push('/')">
        <AppIcon name="arrow-l" />
      </button>
      <div class="ws-app">
        <span class="ws-app-icon"><img :src="mascotAvatar" alt="" /></span>
        <div class="ws-app-text">
          <div class="ws-app-title">
            <h1>{{ app?.appName || '应用对话' }}</h1>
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
            {{
              app?.codeGenType === 'vue'
                ? '工程项目（Vue 3）'
                : app?.codeGenType === 'multi'
                  ? '多文件网站'
                  : '单文件网站'
            }}
            <template v-if="app?.createTime"> · {{ timeAgo(app.createTime) }}创建</template>
          </span>
        </div>
      </div>
      <div class="ws-actions">
        <span class="status-tag big" :class="deployClass(deployStatus)">
          <i></i>{{ deployStatusText }}
        </span>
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
          type="button"
          class="btn btn-ghost btn-sm"
          :disabled="!loaded || downloading"
          title="把当前应用源码打包成 ZIP 下载到本地，继续二次开发"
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

    <div class="ws-body">
      <!-- 左：对话 -->
      <section class="chat-panel">
        <div id="chat-message-list" class="msg-list" @scroll.passive="onChatScroll">
          <!-- 顶部历史加载状态条：首次历史失败重试 / 向前加载中 / 失败重试 / 没有更多 -->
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
            <div class="day-divider"><span>今天 · 和 LULU 一起创作</span></div>
          </template>

          <div v-if="!messages.length && !generating" class="conversation-empty">
            <img :src="mascotAvatar" alt="LULU" />
            <h3>和 LULU 一起创作吧</h3>
            <p>描述你想创建或优化的网站，LULU 会一步步陪你完成。</p>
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
                <div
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
                  <template v-else>
                    <span v-if="generating && msg.id < 0" class="m-typing"><i></i><i></i><i></i></span>{{
                      msg.content
                    }}
                  </template>
                </div>
                <div v-if="showCodeCard(msg)" class="code-card">
                  <div class="code-head">
                    <div class="code-tabs">
                      <span v-if="!fileNames.length" class="code-tab active">等待生成代码…</span>
                      <button
                        v-for="name in fileNames"
                        :key="name"
                        type="button"
                        class="code-tab"
                        :class="{ active: (activeFile || fileNames[0]) === name }"
                        @click="selectFile(name)"
                      >
                        <i class="ft" :class="fileKind(name)"></i>{{ name }}
                      </button>
                    </div>
                    <span class="code-state" :class="{ done: !generating }">
                      <template v-if="generating">
                        <span class="mini-spinner"></span>逐字生成中 · {{ formatCount(streamCodeLength) }} 字符
                      </template>
                      <template v-else>
                        <AppIcon name="check" />生成完成 · {{ formatCount(streamCodeLength) }} 字符
                      </template>
                    </span>
                  </div>
                  <pre id="stream-code-box" class="code-body" @scroll.passive="onCodeScroll"><code v-html="highlightedCode"></code><span v-if="generating" class="code-caret"></span></pre>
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
            <label class="sr-only" for="chatInput">描述你想创建或优化的网站</label>
            <textarea
              id="chatInput"
              v-model="input"
              rows="2"
              maxlength="2000"
              :disabled="generating || !loaded"
              placeholder="继续描述你想优化的地方，比如：再把价格字体放大一点…"
              @keydown="onComposerKeydown"
            ></textarea>
            <div class="composer-bottom">
              <span class="composer-hint">
                <template v-if="generating">
                  <span class="mini-spinner"></span>{{ stageText }}
                </template>
                <template v-else>
                  <AppIcon name="spark" />Enter 发送 · Shift + Enter 换行
                </template>
              </span>
              <button
                type="button"
                class="send-round"
                :disabled="generating || !loaded || !input.trim()"
                aria-label="发送消息"
                @click="send()"
              >
                <AppIcon name="arrow-up" />
              </button>
            </div>
          </div>
        </div>
      </section>

      <!-- 右：实时预览 -->
      <section class="preview-panel">
        <div class="browser sticker">
          <div class="browser-bar">
            <div class="browser-dots"><i></i><i></i><i></i></div>
            <div class="address-pill">
              <AppIcon name="lock" />
              {{ hasPreview ? 'your-app.preview / 实时预览' : '等待网站生成…' }}
            </div>
            <button
              type="button"
              class="browser-refresh"
              :disabled="!hasPreview"
              aria-label="刷新预览"
              @click="refreshPreview"
            >
              <AppIcon name="refresh" />
            </button>
          </div>
          <div class="browser-body" :class="{ 'has-frame': hasPreview }">
            <div v-if="previewLoading" class="preview-loading">
              <span class="mini-spinner"></span>正在加载预览…
            </div>
            <iframe
              v-if="hasPreview"
              :key="previewKey"
              class="preview-frame"
              :srcdoc="previewHtml"
              sandbox="allow-scripts"
              title="生成的网站预览"
            />
            <div v-else class="preview-placeholder">
              <div class="preview-illustration">
                <div class="illustration-browser">
                  <span></span><span></span><span></span>
                  <div><i></i><i></i><i></i></div>
                </div>
                <div class="illustration-spark"><AppIcon name="spark" /></div>
              </div>
              <h3>{{ generating ? '正在为你搭建网站' : '生成的网站会显示在这里' }}</h3>
              <p>{{ generating ? stageText : '完成对话生成后，即可查看完整的网页效果' }}</p>
            </div>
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
              <span class="type-pill" :class="modeClass(app.codeGenType)">
                {{ modeText(app.codeGenType) }}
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
            <button type="button" class="mini-icon-btn copy-mini" aria-label="复制链接" @click="copyDeployUrl">
              <AppIcon name="copy" />
            </button>
          </div>
          <p v-else class="deploy-panel-empty">还没有部署，回到工作台点「立即部署」后，这里会显示可分享的网址。</p>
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
