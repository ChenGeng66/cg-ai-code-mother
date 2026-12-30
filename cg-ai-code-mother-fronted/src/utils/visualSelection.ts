import type { VisualSelection } from '@/types/app'

/** 与服务端上限保持一致（方案 21 3.4） */
const MAX = {
  tag: 32,
  text: 120,
  id: 64,
  classes: 10,
  classLen: 32,
  attrs: 10,
  attrVal: 120,
  path: 240,
  route: 160,
  pageTitle: 60,
  total: 2048,
} as const

const ATTR_WHITELIST = new Set([
  'aria-label',
  'placeholder',
  'title',
  'alt',
  'name',
  'type',
  'role',
  'href',
])

function norm(value: unknown): string {
  if (value === null || value === undefined) return ''
  return String(value).replace(/\s+/g, ' ').trim()
}

function cut(value: string, max: number): string {
  return value.length > max ? value.slice(0, max) : value
}

/**
 * 防御性裁剪：对来自 iframe 的选中摘要做白名单提取与长度截断，
 * 即使页面被篡改伪造也不会把超长 / 非法结构带进请求。
 * 解析失败（非对象 / 无 tag）返回 null。
 */
export function clampSelection(raw: unknown): VisualSelection | null {
  if (!raw || typeof raw !== 'object') return null
  const source = raw as Record<string, unknown>
  const tag = cut(norm(source.tag), MAX.tag)
  if (!tag) return null

  const selection: VisualSelection = { tag }
  const text = cut(norm(source.text), MAX.text)
  if (text) selection.text = text
  const id = cut(norm(source.id), MAX.id)
  if (id) selection.id = id

  if (Array.isArray(source.classes)) {
    const classes: string[] = []
    for (const item of source.classes) {
      if (classes.length >= MAX.classes) break
      const value = cut(norm(item), MAX.classLen)
      if (value) classes.push(value)
    }
    if (classes.length) selection.classes = classes
  }

  if (source.attrs && typeof source.attrs === 'object' && !Array.isArray(source.attrs)) {
    const attrs: Record<string, string> = {}
    for (const [key, value] of Object.entries(source.attrs as Record<string, unknown>)) {
      if (Object.keys(attrs).length >= MAX.attrs) break
      if (!ATTR_WHITELIST.has(key)) continue
      const v = cut(norm(value), MAX.attrVal)
      if (v) attrs[key] = v
    }
    if (Object.keys(attrs).length) selection.attrs = attrs
  }

  const path = cut(norm(source.path), MAX.path)
  if (path) selection.path = path
  const route = cut(norm(source.route), MAX.route)
  if (route) selection.route = route
  const pageTitle = cut(norm(source.pageTitle), MAX.pageTitle)
  if (pageTitle) selection.pageTitle = pageTitle

  const dropOrder: (keyof VisualSelection)[] = ['path', 'attrs', 'classes', 'text']
  let size = JSON.stringify(selection).length
  for (const key of dropOrder) {
    if (size <= MAX.total) break
    if (key in selection) {
      delete selection[key]
      size = JSON.stringify(selection).length
    }
  }
  return selection
}

/** 是否为空摘要（无有效元素） */
export function isEmptySelection(selection: VisualSelection | null | undefined): boolean {
  return !selection || !selection.tag
}

/** 短标签：h3「活动策划」 / h3#hero / h3.card-title / h3 */
export function selectionLabel(selection: VisualSelection | null | undefined): string {
  if (!selection || !selection.tag) return ''
  const tag = selection.tag
  const text = norm(selection.text)
  if (text) {
    const shown = text.length > 16 ? `${text.slice(0, 16)}…` : text
    return `${tag}「${shown}」`
  }
  if (selection.id) return `${tag}#${selection.id}`
  const firstClass = selection.classes?.find((c) => norm(c))
  if (firstClass) return `${tag}.${norm(firstClass)}`
  return tag
}

/** 悬浮提示：完整路径 / 路由 / 页面标题 */
export function selectionDetail(selection: VisualSelection | null | undefined): string {
  if (!selection) return ''
  const lines: string[] = []
  if (selection.path) lines.push(`位置：${selection.path}`)
  if (selection.route) lines.push(`路由：${selection.route}`)
  if (selection.pageTitle) lines.push(`页面：${selection.pageTitle}`)
  if (selection.attrs && Object.keys(selection.attrs).length) {
    const attrs = Object.entries(selection.attrs)
      .map(([k, v]) => `${k}=${v}`)
      .join('；')
    lines.push(`属性：${attrs}`)
  }
  return lines.join('\n') || selectionLabel(selection)
}
