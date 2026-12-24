import type { DeployStatus, GenerateMode, PlatformApp } from '@/types/app'

export function useAppDisplay() {
  function formatTime(value?: string | null) {
    return value ? value.replace('T', ' ').slice(0, 19) : '-'
  }

  /** 本地化日期：2026-12-21（用于资料/详情等展示） */
  function formatDate(value?: string | null) {
    if (!value) return '-'
    const date = new Date(value)
    if (Number.isNaN(date.getTime())) return value.replace('T', ' ').slice(0, 10)
    const y = date.getFullYear()
    const m = String(date.getMonth() + 1).padStart(2, '0')
    const d = String(date.getDate()).padStart(2, '0')
    return `${y}-${m}-${d}`
  }

  function formatRelativeTime(value?: string | null) {
    if (!value) return '刚刚创建'
    const time = new Date(value).getTime()
    if (Number.isNaN(time)) return '刚刚创建'
    const diff = Date.now() - time
    const minute = 60 * 1000
    const hour = 60 * minute
    const day = 24 * hour
    if (diff < minute) return '刚刚创建'
    if (diff < hour) return `创建于 ${Math.floor(diff / minute)} 分钟前`
    if (diff < day) return `创建于 ${Math.floor(diff / hour)} 小时前`
    if (diff < 7 * day) return `创建于 ${Math.floor(diff / day)} 天前`
    return `创建于 ${new Date(value).toLocaleDateString('zh-CN')}`
  }

  /** 口语化时间：刚刚 / N 分钟前 / N 小时前 / 昨天 / N 天前 / 日期 */
  function timeAgo(value?: string | null) {
    if (!value) return '刚刚'
    const time = new Date(value).getTime()
    if (Number.isNaN(time)) return '刚刚'
    const diff = Math.max(0, Date.now() - time)
    const minute = 60 * 1000
    const hour = 60 * minute
    const day = 24 * hour
    if (diff < minute) return '刚刚'
    if (diff < hour) return `${Math.floor(diff / minute)} 分钟前`
    if (diff < day) return `${Math.floor(diff / hour)} 小时前`
    if (diff < 2 * day) return '昨天'
    if (diff < 30 * day) return `${Math.floor(diff / day)} 天前`
    return formatDate(value)
  }

  function modeText(mode?: GenerateMode | null) {
    return mode === 'multi' ? '多文件' : '单文件'
  }

  function deployText(status?: DeployStatus | null) {
    const map: Record<DeployStatus, string> = {
      NOT_DEPLOYED: '未部署',
      DEPLOYING: '部署中',
      DEPLOYED: '已部署',
      FAILED: '部署失败',
    }
    return status ? map[status] : '未部署'
  }

  /** 部署状态对应的贴纸风 class 后缀：notyet / deploying / deployed / failed */
  function deployClass(status?: DeployStatus | null) {
    const map: Record<DeployStatus, string> = {
      NOT_DEPLOYED: 'notyet',
      DEPLOYING: 'deploying',
      DEPLOYED: 'deployed',
      FAILED: 'failed',
    }
    return status ? map[status] : 'notyet'
  }

  function deployColor(status?: DeployStatus | null) {
    const map: Record<DeployStatus, string> = {
      NOT_DEPLOYED: 'default',
      DEPLOYING: 'processing',
      DEPLOYED: 'success',
      FAILED: 'error',
    }
    return status ? map[status] : 'default'
  }

  /** 无头像时的字母头像配色 p1~p4 */
  function avatarClass(seed?: number | null) {
    const n = Math.abs(seed ?? 1)
    return `p${(n % 4) + 1}`
  }

  function coverFallback(app?: Pick<PlatformApp, 'appName'> | null) {
    const name = app?.appName?.trim() || 'A'
    const code = name.codePointAt(0) || 65
    // 暖色系封面占位：奶油黄 / 蜜桃 / 晴空 / 蜂蜜 四组轮换
    const palettes: [string, string][] = [
      ['#FFE9A8', '#FFC97A'],
      ['#FFE0E1', '#FFC7A8'],
      ['#E4F1FF', '#FFE9A8'],
      ['#FFF3C4', '#F6D383'],
    ]
    const palette = palettes[code % palettes.length] ?? (['#FFE9A8', '#FFC97A'] as [string, string])
    const [from, to] = palette
    return `linear-gradient(135deg, ${from}, ${to})`
  }

  return {
    formatTime,
    formatDate,
    formatRelativeTime,
    timeAgo,
    modeText,
    deployText,
    deployClass,
    deployColor,
    avatarClass,
    coverFallback,
  }
}
