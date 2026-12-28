import { onUnmounted, ref } from 'vue'
import {
  getBuildLogApi,
  getBuildStatusApi,
  getProjectPreviewApi,
  triggerBuildApi,
} from '@/api/app'
import type { BuildStatus, BuildVO } from '@/types/app'

export interface ProjectBuildOptions {
  /** 轮询检测到构建结束（SUCCESS / FAILED）时回调 */
  onFinished?: (status: BuildStatus, buildError: string | null) => void
}

/**
 * 工程项目构建状态 / 日志 / 预览地址管理（组合式 API）。
 *
 * - 构建中每 800ms 轮询状态，增量拉取构建日志；
 * - 构建结束后自动停止轮询并通知页面刷新预览；
 * - 组件卸载时自动清理定时器。
 */
export function useProjectBuild(appId: number, options: ProjectBuildOptions = {}) {
  const buildStatus = ref<BuildStatus>('NOT_BUILT')
  const buildTime = ref<string | null>(null)
  const buildError = ref<string | null>(null)
  const logContent = ref('')
  const logLoading = ref(false)
  const refreshing = ref(false)

  const POLL_INTERVAL = 800
  const MAX_LOG_CHARS = 200_000
  let logOffset = 0
  let pollTimer: number | null = null
  /** 轮询代次：停止 / 重启后让在途的旧轮询结果失效 */
  let pollSeq = 0

  function applyStatus(vo: BuildVO | null | undefined) {
    if (!vo) return
    buildStatus.value = vo.buildStatus || 'NOT_BUILT'
    buildTime.value = vo.buildTime || null
    buildError.value = vo.buildError || null
  }

  /** 查询构建状态并同步到响应式状态 */
  async function refreshStatus(): Promise<BuildStatus> {
    refreshing.value = true
    try {
      const vo = await getBuildStatusApi(appId)
      applyStatus(vo)
    } catch {
      // 请求层已统一提示错误，保留当前状态
    } finally {
      refreshing.value = false
    }
    return buildStatus.value
  }

  /** 读取构建日志：reset=true 时从偏移 0 重新拉取 */
  async function refreshLog(reset = false) {
    if (reset) {
      logOffset = 0
      logContent.value = ''
    }
    logLoading.value = true
    try {
      const vo = await getBuildLogApi(appId, logOffset)
      if (vo.content) {
        let next = logContent.value + vo.content
        if (next.length > MAX_LOG_CHARS) {
          next = `[较早日志已截断]\n${next.slice(next.length - MAX_LOG_CHARS)}`
        }
        logContent.value = next
      }
      if (typeof vo.nextOffset === 'number') logOffset = vo.nextOffset
    } catch {
      // 请求层已统一提示错误
    } finally {
      logLoading.value = false
    }
  }

  function stopPolling() {
    pollSeq += 1
    if (pollTimer !== null) {
      window.clearInterval(pollTimer)
      pollTimer = null
    }
  }

  /** 开始轮询构建状态（构建中接口；构建结束自动停止并回调） */
  function startPolling() {
    stopPolling()
    const seq = pollSeq
    pollTimer = window.setInterval(async () => {
      if (seq !== pollSeq) return
      const status = await refreshStatus()
      if (seq !== pollSeq) return
      if (status === 'BUILDING') {
        void refreshLog(false)
        return
      }
      stopPolling()
      await refreshLog(false)
      options.onFinished?.(status, buildError.value)
    }, POLL_INTERVAL)
  }

  /** 手动触发构建：成功返回 BUILDING 时自动开始轮询 */
  async function triggerBuild(): Promise<BuildVO | null> {
    try {
      const vo = await triggerBuildApi(appId)
      applyStatus(vo)
      if (vo.buildStatus === 'BUILDING') {
        logOffset = 0
        logContent.value = ''
        startPolling()
      }
      return vo
    } catch {
      return null
    }
  }

  /** 获取构建产物预览地址（短时签名 URL） */
  async function fetchPreviewUrl(): Promise<string> {
    const vo = await getProjectPreviewApi(appId)
    return vo.previewUrl
  }

  onUnmounted(() => {
    stopPolling()
  })

  return {
    buildStatus,
    buildTime,
    buildError,
    logContent,
    logLoading,
    refreshing,
    refreshStatus,
    refreshLog,
    startPolling,
    stopPolling,
    triggerBuild,
    fetchPreviewUrl,
  }
}
