/** 部署撒花：在视口坐标 (x, y) 处炸开星星、爱心、音符与彩纸屑 */
const COLORS = ['#FF9DB2', '#FFD15C', '#8DC4FF', '#F7A93B', '#FF8FA8', '#FFE08A', '#FFB6C6']
const ICONS = ['star', 'heart', 'note', 'spark']

export function burstConfetti(x: number, y: number, count = 28) {
  if (typeof document === 'undefined') return
  for (let i = 0; i < count; i += 1) {
    const piece = document.createElement('span')
    piece.className = 'confetti'
    const size = 9 + Math.random() * 12
    piece.style.width = `${size}px`
    piece.style.height = `${size}px`
    piece.style.left = `${x}px`
    piece.style.top = `${y}px`
    const color = COLORS[Math.floor(Math.random() * COLORS.length)] ?? '#FFD15C'
    piece.style.color = color
    if (Math.random() > 0.38) {
      const icon = ICONS[Math.floor(Math.random() * ICONS.length)] ?? 'star'
      piece.innerHTML = `<svg viewBox="0 0 24 24"><use href="#i-${icon}"></use></svg>`
      piece.style.background = 'transparent'
    } else {
      piece.style.background = color
      piece.style.borderRadius = Math.random() > 0.5 ? '50%' : '3px'
    }
    const angle = Math.random() * Math.PI * 2
    const dist = 50 + Math.random() * 130
    piece.style.setProperty('--dx', `${(Math.cos(angle) * dist * 1.15).toFixed(1)}px`)
    piece.style.setProperty('--dy', `${(Math.sin(angle) * dist - 40).toFixed(1)}px`)
    piece.style.setProperty('--rot', `${(-220 + Math.random() * 440).toFixed(0)}deg`)
    piece.style.animationDuration = `${(0.8 + Math.random() * 0.5).toFixed(2)}s`
    document.body.appendChild(piece)
    window.setTimeout(() => {
      piece.remove()
    }, 1500)
  }
}

export function burstAt(el: Element | null | undefined, count = 28) {
  if (!el) return
  const rect = el.getBoundingClientRect()
  burstConfetti(rect.left + rect.width / 2, rect.top + rect.height / 2, count)
}
