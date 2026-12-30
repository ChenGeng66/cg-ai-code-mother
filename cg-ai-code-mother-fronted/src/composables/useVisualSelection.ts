import { onMounted, onUnmounted, ref, type ComputedRef, type Ref } from 'vue'
import { message } from 'ant-design-vue'
import type { VisualSelection } from '@/types/app'
import { clampSelection } from '@/utils/visualSelection'

/** 与 agent.js 约定的消息来源标识（方案 21 3.2） */
const HOST_SOURCE = 'cg-ve-host'
const AGENT_SOURCE = 'cg-ve-agent'

export interface UseVisualSelectionOptions {
  iframeRef: Ref<HTMLIFrameElement | null>
  /** 原生传 '*'；工程传 () => new URL(previewUrl).origin */
  getTargetOrigin: () => string
  /** 当前是否允许操作（非生成中 / 非构建中 / 预览就绪） */
  canOperate: ComputedRef<boolean>
  /** 预览内路由切换 / 已选元素失效时的回调（由页面给出提示文案） */
  onInvalidated?: (reason: 'route-change' | 'selection-lost' | 'preview-reset') => void
}

/**
 * 可视化选择状态机与父子页面 postMessage 通信（方案 21 3.2 / 3.5 / 8.2）。
 *
 * 宿主只通过事件回调更新界面状态，不直接操作 iframe 内部 DOM；
 * 接收消息必须通过「来源窗口 + 来源标识 + 类型白名单 + sessionId」校验。
 */
export function useVisualSelection(options: UseVisualSelectionOptions) {
  /** 是否处于选择态（已发 enable，尚未选中 / 取消） */
  const selecting = ref(false)
  /** 当前已选中的元素摘要 */
  const selected = ref<VisualSelection | null>(null)
  /** 选择脚本是否已握手就绪（收到 ready） */
  const agentReady = ref(false)

  let seq = 0
  let activeSessionId = ''
  let handshakeTimer: number | null = null

  function clearHandshakeTimer() {
    if (handshakeTimer !== null) {
      window.clearTimeout(handshakeTimer)
      handshakeTimer = null
    }
  }

  /** 向 iframe 内选择脚本发送消息（targetOrigin：srcdoc 沙箱用 '*'，工程用精确 origin） */
  function sendToFrame(payload: Record<string, unknown>): boolean {
    const win = options.iframeRef.value?.contentWindow
    if (!win) return false
    let origin = '*'
    try {
      origin = options.getTargetOrigin() || '*'
    } catch {
      origin = '*'
    }
    try {
      win.postMessage(payload, origin)
      return true
    } catch {
      return false
    }
  }

  function newSessionId(): string {
    try {
      if (typeof crypto !== 'undefined' && typeof crypto.randomUUID === 'function') {
        return crypto.randomUUID()
      }
    } catch {
      // 回退手写随机串
    }
    seq += 1
    return `ve-${Date.now().toString(36)}-${seq}-${Math.random().toString(16).slice(2)}`
  }

  /** 退出选择态并清空已选（不提示） */
  function resetAll() {
    clearHandshakeTimer()
    selecting.value = false
    selected.value = null
    agentReady.value = false
    activeSessionId = ''
  }

  /** 预览重建 / 刷新前调用：通知旧 iframe 退出拦截（若仍在）并重置握手标记 */
  function resetForPreview() {
    const sid = activeSessionId
    if (sid) {
      sendToFrame({ source: HOST_SOURCE, type: 'disable', sessionId: sid })
    }
    resetAll()
  }

  /** 发送 ping 握手，1.5s 内未收到 ready 则视为当前预览不支持选择元素 */
  function pingFrame() {
    clearHandshakeTimer()
    agentReady.value = false
    if (!sendToFrame({ source: HOST_SOURCE, type: 'ping' })) return
    handshakeTimer = window.setTimeout(() => {
      handshakeTimer = null
      // 超时仍未 ready：保持 agentReady=false，按钮禁用并提示刷新预览
    }, 1500)
  }

  /** iframe @load：重置状态后发 ping 握手（兼容 srcdoc 时序） */
  function onFrameLoad() {
    resetAll()
    pingFrame()
  }

  function startSelecting() {
    if (!options.canOperate.value) return
    if (!agentReady.value) {
      message.warning('当前预览暂不支持选择元素，请刷新预览后重试')
      return
    }
    activeSessionId = newSessionId()
    selecting.value = true
    if (!sendToFrame({ source: HOST_SOURCE, type: 'enable', sessionId: activeSessionId })) {
      selecting.value = false
      activeSessionId = ''
    }
  }

  function cancelSelecting(notifyAgent = true) {
    const sid = activeSessionId
    selecting.value = false
    if (notifyAgent && sid) {
      sendToFrame({ source: HOST_SOURCE, type: 'disable', sessionId: sid })
    }
    activeSessionId = ''
  }

  /** 工具条按钮：选择态 → 取消；否则开启（已选状态下开启即重选，保留旧摘要直到新选中） */
  function toggleSelecting() {
    if (selecting.value) {
      cancelSelecting(true)
      return
    }
    startSelecting()
  }

  /** 输入区 chip 上的「重选」 */
  function reselect() {
    if (selecting.value) return
    startSelecting()
  }

  /** 清除已选元素 */
  function clearSelection(silent = false) {
    const sid = activeSessionId
    const had = Boolean(selected.value)
    selected.value = null
    selecting.value = false
    if (sid) {
      sendToFrame({ source: HOST_SOURCE, type: 'clear', sessionId: sid })
    }
    activeSessionId = ''
    if (had && !silent) {
      // 仅清 UI 状态，不额外提示
    }
  }

  /** 前置拒绝（限流 / 并发 / 网络异常）时回滚已选状态 */
  function restoreSelection(selection: VisualSelection) {
    selected.value = selection
  }

  /** 接收 iframe 消息：来源窗口 + 来源标识 + 类型白名单 + sessionId 校验 */
  function onWindowMessage(event: MessageEvent) {
    const frameWindow = options.iframeRef.value?.contentWindow
    if (!frameWindow || event.source !== frameWindow) return
    const data = event.data as Record<string, unknown> | null
    if (!data || typeof data !== 'object') return
    if (data.source !== AGENT_SOURCE) return

    const type = data.type
    if (type === 'ready') {
      clearHandshakeTimer()
      agentReady.value = true
      return
    }
    if (type === 'selected') {
      if (!selecting.value && !selected.value) return
      if (typeof data.sessionId !== 'string' || data.sessionId !== activeSessionId) return
      const selection = clampSelection(data.element)
      if (!selection) return
      selecting.value = false
      selected.value = selection
      // 保留 activeSessionId：同一会话内继续点选替换 / selection-lost 需要匹配
      return
    }
    if (type === 'cancelled') {
      if (typeof data.sessionId !== 'string' || data.sessionId !== activeSessionId) return
      selecting.value = false
      selected.value = null
      activeSessionId = ''
      return
    }
    if (type === 'route-change') {
      const had = Boolean(selected.value) || selecting.value
      selecting.value = false
      selected.value = null
      activeSessionId = ''
      if (had) {
        options.onInvalidated?.('route-change')
      }
      return
    }
    if (type === 'selection-lost') {
      const had = Boolean(selected.value)
      selecting.value = false
      selected.value = null
      activeSessionId = ''
      if (had) {
        options.onInvalidated?.('selection-lost')
      }
    }
  }

  /** 宿主侧 Esc 兜底：选择时 mousedown 被拦截，iframe 可能拿不到焦点，需监听顶层页面键盘事件 */
  function onHostKeydown(event: KeyboardEvent) {
    if (event.key !== 'Escape' && event.key !== 'Esc') return
    if (!selecting.value && !selected.value) return
    const sid = activeSessionId
    selecting.value = false
    selected.value = null
    activeSessionId = ''
    if (sid) {
      sendToFrame({ source: HOST_SOURCE, type: 'disable', sessionId: sid })
    }
  }

  onMounted(() => {
    window.addEventListener('message', onWindowMessage)
    window.addEventListener('keydown', onHostKeydown)
  })

  onUnmounted(() => {
    window.removeEventListener('message', onWindowMessage)
    window.removeEventListener('keydown', onHostKeydown)
    clearHandshakeTimer()
  })

  return {
    selecting,
    selected,
    agentReady,
    onFrameLoad,
    toggleSelecting,
    reselect,
    clearSelection,
    restoreSelection,
    resetForPreview,
    onWindowMessage,
  }
}
