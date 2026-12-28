/**
 * 轻量代码高亮（零依赖正则分词）
 *
 * 用于对话工作台里的代码卡片：HTML / CSS / JS 三类文件按 token 着色，
 * 输出为已转义的 HTML 字符串（通过 v-html 渲染到 <code> 中）。
 * 所有 token 类名以 tk- 开头，配色定义在 theme.css。
 */

export type CodeKind = 'html' | 'css' | 'js' | 'other'

export function codeKind(path?: string | null): CodeKind {
  const name = (path || '').toLowerCase()
  // Vue SFC 复用 HTML 分词器（标签 / script / style 基本结构可覆盖）
  if (name.endsWith('.vue') || name.endsWith('.html') || name.endsWith('.htm')) return 'html'
  if (name.endsWith('.css')) return 'css'
  if (name.endsWith('.js') || name.endsWith('.mjs') || name.endsWith('.ts') || name.endsWith('.json')) {
    return 'js'
  }
  return 'other'
}

function escapeHtml(text: string): string {
  return text.replace(/&/g, '&amp;').replace(/</g, '&lt;').replace(/>/g, '&gt;')
}

function span(cls: string, text: string): string {
  return `<span class="tk-${cls}">${escapeHtml(text)}</span>`
}

interface TokenRule {
  cls: string
  re: RegExp
}

/** 通用组合正则扫描：按规则顺序匹配，未命中片段按普通文本转义 */
function scan(source: string, rules: TokenRule[]): string {
  if (!source) return ''
  // 规则内部只使用非捕获分组，保证外层分组与规则一一对应
  const combined = new RegExp(rules.map((rule) => `(${rule.re.source})`).join('|'), 'gm')
  let out = ''
  let last = 0
  for (const match of source.matchAll(combined)) {
    const index = match.index ?? 0
    if (index < last) continue
    let ruleIdx = -1
    for (let i = 0; i < rules.length; i += 1) {
      if (match[i + 1] !== undefined) {
        ruleIdx = i
        break
      }
    }
    if (ruleIdx < 0) continue
    if (index > last) out += escapeHtml(source.slice(last, index))
    out += span(rules[ruleIdx]!.cls, match[0])
    last = index + match[0].length
  }
  if (last < source.length) out += escapeHtml(source.slice(last))
  return out
}

/* ==================== HTML ==================== */

const HTML_VOID_TAGS = new Set([
  'area',
  'base',
  'br',
  'col',
  'embed',
  'hr',
  'img',
  'input',
  'link',
  'meta',
  'param',
  'source',
  'track',
  'wbr',
])

function highlightTag(rawTag: string): string {
  const head = /^(<\/?)([A-Za-z][\w:-]*)/.exec(rawTag)
  if (!head) return escapeHtml(rawTag)
  let out = span('punc', head[1] ?? '') + span('tag', head[2] ?? '')
  const rest = rawTag.slice(head[0].length)
  let k = 0
  while (k < rest.length) {
    const ch = rest[k]!
    if (ch === '>') {
      out += span('punc', '>')
      k += 1
      continue
    }
    if (ch === '/' && rest[k + 1] === '>') {
      out += span('punc', '/>')
      k += 2
      continue
    }
    if (/\s/.test(ch)) {
      out += escapeHtml(ch)
      k += 1
      continue
    }
    const nameMatch = /^[A-Za-z_:@][\w:.-]*/.exec(rest.slice(k))
    if (nameMatch) {
      out += span('attr', nameMatch[0])
      k += nameMatch[0].length
      const eqMatch = /^\s*=\s*/.exec(rest.slice(k))
      if (eqMatch) {
        out += escapeHtml(eqMatch[0])
        k += eqMatch[0].length
        const valMatch = /^(?:"[^"]*"|'[^']*'|[^\s>]+)/.exec(rest.slice(k))
        if (valMatch) {
          out += span('str', valMatch[0])
          k += valMatch[0].length
        }
      }
      continue
    }
    out += escapeHtml(ch)
    k += 1
  }
  return out
}

function highlightHtml(source: string): string {
  let out = ''
  let i = 0
  while (i < source.length) {
    const lt = source.indexOf('<', i)
    if (lt < 0) {
      out += escapeHtml(source.slice(i))
      break
    }
    if (lt > i) out += escapeHtml(source.slice(i, lt))
    if (source.startsWith('<!--', lt)) {
      const end = source.indexOf('-->', lt + 4)
      const stop = end < 0 ? source.length : end + 3
      out += span('com', source.slice(lt, stop))
      i = stop
      continue
    }
    if (source.startsWith('<!', lt)) {
      const end = source.indexOf('>', lt + 2)
      const stop = end < 0 ? source.length : end + 1
      out += span('meta', source.slice(lt, stop))
      i = stop
      continue
    }
    const tagHead = /^<(\/?)([A-Za-z][\w:-]*)/.exec(source.slice(lt, lt + 80))
    if (!tagHead) {
      out += escapeHtml('<')
      i = lt + 1
      continue
    }
    // 找到标签结束的 '>'（忽略引号内的 '>'）
    let j = lt + tagHead[0].length
    let quote = ''
    while (j < source.length) {
      const ch = source[j]!
      if (quote) {
        if (ch === quote) quote = ''
      } else if (ch === '"' || ch === "'") {
        quote = ch
      } else if (ch === '>') {
        break
      }
      j += 1
    }
    const tagEnd = j < source.length ? j + 1 : source.length
    const rawTag = source.slice(lt, tagEnd)
    out += highlightTag(rawTag)
    i = tagEnd

    const tagName = (tagHead[2] || '').toLowerCase()
    const isClosing = tagHead[1] === '/'
    const selfClosing = rawTag.endsWith('/>') || HTML_VOID_TAGS.has(tagName)
    if (!isClosing && !selfClosing && (tagName === 'script' || tagName === 'style')) {
      const rest = source.slice(i)
      const closeMatch = new RegExp(`</${tagName}\\s*>`, 'i').exec(rest)
      const contentEnd = closeMatch ? i + closeMatch.index : source.length
      const content = source.slice(i, contentEnd)
      if (content) out += tagName === 'style' ? highlightCss(content) : highlightJs(content)
      i = contentEnd
    }
  }
  return out
}

/* ==================== CSS ==================== */

const CSS_RULES: TokenRule[] = [
  { cls: 'com', re: /\/\*[\s\S]*?\*\// },
  { cls: 'str', re: /"(?:\\.|[^"\\])*"|'(?:\\.|[^'\\])*'/ },
  { cls: 'val', re: /#[0-9a-fA-F]{3,8}\b/ },
  { cls: 'key', re: /@[\w-]+/ },
  { cls: 'prop', re: /[a-zA-Z-]+(?=\s*:[^;{}]*(?:;|\}|$))/ },
  { cls: 'num', re: /\b\d+(?:\.\d+)?(?:px|rem|em|%|vh|vw|vmin|vmax|ms|s|deg|fr|ch)?\b/ },
  { cls: 'fn', re: /[.#][a-zA-Z_][\w-]*|[\w-]+(?=\()/ },
  { cls: 'key', re: /!important\b/ },
  { cls: 'punc', re: /[{}:;,()]/ },
]

function highlightCss(source: string): string {
  return scan(source, CSS_RULES)
}

/* ==================== JS ==================== */

const JS_RULES: TokenRule[] = [
  { cls: 'com', re: /\/\*[\s\S]*?\*\/|\/\/[^\n]*/ },
  {
    cls: 'str',
    re: /"(?:\\.|[^"\\\n])*"|'(?:\\.|[^'\\\n])*'|`(?:\\[\s\S]|[^`\\])*`/,
  },
  {
    cls: 'key',
    re: /\b(?:const|let|var|function|return|if|else|for|while|do|switch|case|default|break|continue|new|class|extends|super|this|typeof|instanceof|in|of|try|catch|finally|throw|async|await|yield|import|export|from|delete|void|static|get|set|true|false|null|undefined)\b/,
  },
  { cls: 'num', re: /\b\d+(?:\.\d+)?\b/ },
  { cls: 'fn', re: /[A-Za-z_$][\w$]*(?=\s*\()/ },
  { cls: 'punc', re: /[{}()[\];,.]/ },
]

function highlightJs(source: string): string {
  return scan(source, JS_RULES)
}

/** 高亮入口：按文件类型选择分词器，返回带 span 的 HTML 字符串 */
export function highlightCode(source: string, kind: CodeKind): string {
  if (!source) return ''
  if (kind === 'html') return highlightHtml(source)
  if (kind === 'css') return highlightCss(source)
  if (kind === 'js') return highlightJs(source)
  return escapeHtml(source)
}
