(function () {
  'use strict';
  if (window.__CG_VE_AGENT__) {
    return;
  }
  window.__CG_VE_AGENT__ = true;

  var HOST_SOURCE = 'cg-ve-host';
  var AGENT_SOURCE = 'cg-ve-agent';
  var MAX_TOTAL = 2048;
  var ATTR_WHITELIST = ['aria-label', 'placeholder', 'title', 'alt', 'name', 'type', 'role', 'href'];

  var state = 'IDLE';
  var sessionId = '';
  var selectedEl = null;
  var hoverEl = null;
  var overlay = null;
  var box = null;
  var label = null;
  var selectListeners = [];
  var observer = null;
  var observerTimer = 0;
  var rafId = 0;
  var pendingClientX = 0;
  var pendingClientY = 0;

  function safe(fn) {
    return function () {
      try {
        return fn.apply(this, arguments);
      } catch (e) {
        return undefined;
      }
    };
  }

  function post(payload) {
    try {
      window.parent.postMessage(payload, '*');
    } catch (e) {
      // 宿主不可达时静默
    }
  }

  function reply(type, extra) {
    var msg = { source: AGENT_SOURCE, type: type };
    if (extra) {
      for (var k in extra) {
        if (Object.prototype.hasOwnProperty.call(extra, k)) {
          msg[k] = extra[k];
        }
      }
    }
    post(msg);
  }

  function norm(s) {
    if (s === null || s === undefined) {
      return '';
    }
    return String(s).replace(/\s+/g, ' ').trim();
  }

  function cut(s, max) {
    return s.length > max ? s.slice(0, max) : s;
  }

  function cutEllipsis(s, max) {
    return s.length > max ? s.slice(0, max) + '…' : s;
  }

  function cssEscape(id) {
    try {
      if (window.CSS && typeof window.CSS.escape === 'function') {
        return window.CSS.escape(id);
      }
    } catch (e) {
      // 回退手写转义
    }
    return String(id).replace(/[^a-zA-Z0-9_-]/g, '\\$&');
  }

  function isUniqueId(id) {
    try {
      return document.querySelectorAll('#' + cssEscape(id)).length === 1;
    } catch (e) {
      return false;
    }
  }

  function isOverlayNode(el) {
    if (!el || !overlay) {
      return false;
    }
    return el === overlay || overlay.contains(el);
  }

  // ==================== 摘要采集 ====================

  function readText(el) {
    var t = '';
    try {
      t = el.innerText || el.textContent || '';
    } catch (e) {
      t = '';
    }
    t = norm(t);
    if (!t) {
      for (var i = 0; i < ATTR_WHITELIST.length; i++) {
        var v = '';
        try {
          v = el.getAttribute(ATTR_WHITELIST[i]);
        } catch (e) {
          v = '';
        }
        if (v && norm(v)) {
          t = norm(v);
          break;
        }
      }
    }
    return cutEllipsis(t, 80);
  }

  function siblingSegment(node, tag) {
    var parent = node.parentElement;
    if (!parent) {
      return tag;
    }
    var children = parent.children;
    var total = 0;
    var index = 0;
    for (var i = 0; i < children.length; i++) {
      var c = children[i];
      if (c.tagName && c.tagName.toLowerCase() === tag) {
        total++;
        if (c === node) {
          index = total;
        }
      }
    }
    if (total <= 1) {
      return tag;
    }
    return tag + ':nth-of-type(' + index + ')';
  }

  function collectPath(el) {
    var parts = [];
    var node = el;
    var levels = 0;
    while (node && node.nodeType === 1 && node !== document.body
      && node !== document.documentElement && levels < 12) {
      var tag = node.tagName.toLowerCase();
      var id = '';
      try {
        id = norm(node.id || '');
      } catch (e) {
        id = '';
      }
      if (id && isUniqueId(id)) {
        parts.unshift('#' + cssEscape(id));
        break;
      }
      parts.unshift(siblingSegment(node, tag));
      node = node.parentElement;
      levels++;
    }
    var path = parts.join(' > ');
    if (path.length > 240) {
      path = path.slice(path.length - 239);
    }
    return path;
  }

  function collectSummary(el) {
    var summary = {};
    var tag = '';
    try {
      tag = norm(el.tagName || '').toLowerCase();
    } catch (e) {
      tag = '';
    }
    summary.tag = cut(tag, 32) || 'element';

    var text = readText(el);
    if (text) {
      summary.text = text;
    }

    var id = '';
    try {
      id = cut(norm(el.id || ''), 64);
    } catch (e) {
      id = '';
    }
    if (id) {
      summary.id = id;
    }

    var classes = [];
    try {
      var cl = el.classList;
      for (var i = 0; i < cl.length && classes.length < 10; i++) {
        var c = cut(norm(cl[i]), 32);
        if (c) {
          classes.push(c);
        }
      }
    } catch (e) {
      classes = [];
    }
    if (classes.length > 0) {
      summary.classes = classes;
    }

    var attrs = {};
    var attrCount = 0;
    for (var j = 0; j < ATTR_WHITELIST.length && attrCount < 8; j++) {
      var key = ATTR_WHITELIST[j];
      var val = '';
      try {
        val = cut(norm(el.getAttribute(key)), 120);
      } catch (e) {
        val = '';
      }
      if (val) {
        attrs[key] = val;
        attrCount++;
      }
    }
    if (attrCount > 0) {
      summary.attrs = attrs;
    }

    var path = collectPath(el);
    if (path) {
      summary.path = cut(path, 240);
    }

    var route = '';
    try {
      route = cut(norm(location.hash || ''), 160);
    } catch (e) {
      route = '';
    }
    if (route) {
      summary.route = route;
    }

    var title = '';
    try {
      title = cut(norm(document.title || ''), 60);
    } catch (e) {
      title = '';
    }
    if (title) {
      summary.pageTitle = title;
    }

    var dropOrder = ['path', 'attrs', 'classes', 'text'];
    var json = JSON.stringify(summary);
    for (var d = 0; d < dropOrder.length && json.length > MAX_TOTAL; d++) {
      delete summary[dropOrder[d]];
      json = JSON.stringify(summary);
    }
    return summary;
  }

  // ==================== 遮罩渲染 ====================

  function ensureOverlay() {
    if (overlay && overlay.parentNode) {
      return;
    }
    overlay = document.createElement('div');
    overlay.id = '__cg-ve-overlay';
    overlay.setAttribute('data-cg-ve-overlay', '1');
    var st = overlay.style;
    st.position = 'fixed';
    st.left = '0';
    st.top = '0';
    st.width = '100%';
    st.height = '100%';
    st.pointerEvents = 'none';
    st.zIndex = '2147483647';
    st.display = 'none';

    box = document.createElement('div');
    var bst = box.style;
    bst.position = 'absolute';
    bst.border = '2px solid #e39a2e';
    bst.background = 'rgba(227,154,46,0.12)';
    bst.boxSizing = 'border-box';
    bst.borderRadius = '4px';
    bst.pointerEvents = 'none';
    bst.display = 'none';

    label = document.createElement('div');
    var lst = label.style;
    lst.position = 'absolute';
    lst.background = '#e39a2e';
    lst.color = '#ffffff';
    lst.fontSize = '12px';
    lst.lineHeight = '16px';
    lst.padding = '2px 6px';
    lst.borderRadius = '4px';
    lst.whiteSpace = 'nowrap';
    lst.pointerEvents = 'none';
    lst.display = 'none';

    overlay.appendChild(box);
    overlay.appendChild(label);
    document.documentElement.appendChild(overlay);
  }

  function describe(el) {
    var text = '';
    try {
      text = el.tagName ? el.tagName.toLowerCase() : '';
    } catch (e) {
      text = '';
    }
    try {
      if (el.id) {
        text += '#' + el.id;
      } else if (el.classList && el.classList.length > 0) {
        text += '.' + el.classList[0];
      }
    } catch (e) {
      // 忽略
    }
    return text || 'element';
  }

  function hideBox() {
    if (box) {
      box.style.display = 'none';
    }
    if (label) {
      label.style.display = 'none';
    }
    if (overlay) {
      overlay.style.display = 'none';
    }
  }

  function drawBox(el) {
    if (!el || typeof el.getBoundingClientRect !== 'function') {
      hideBox();
      return;
    }
    var rect;
    try {
      rect = el.getBoundingClientRect();
    } catch (e) {
      hideBox();
      return;
    }
    if (!rect || (rect.width === 0 && rect.height === 0)) {
      hideBox();
      return;
    }
    ensureOverlay();
    overlay.style.display = 'block';
    box.style.display = 'block';
    box.style.left = rect.left + 'px';
    box.style.top = rect.top + 'px';
    box.style.width = rect.width + 'px';
    box.style.height = rect.height + 'px';

    label.style.display = 'block';
    label.textContent = describe(el);
    var top = rect.top - 22;
    if (top < 0) {
      top = rect.top + 2;
    }
    label.style.top = top + 'px';
    label.style.left = Math.max(0, rect.left) + 'px';
  }

  function resetVisual() {
    stopObserver();
    detachSelectListeners();
    if (rafId) {
      try {
        window.cancelAnimationFrame(rafId);
      } catch (e) {
        // 忽略
      }
      rafId = 0;
    }
    selectedEl = null;
    hoverEl = null;
    if (overlay && overlay.parentNode) {
      overlay.parentNode.removeChild(overlay);
    }
    overlay = null;
    box = null;
    label = null;
    if (observerTimer) {
      window.clearTimeout(observerTimer);
      observerTimer = 0;
    }
  }

  // ==================== 选择态交互 ====================

  function detachSelectListeners() {
    for (var i = 0; i < selectListeners.length; i++) {
      var entry = selectListeners[i];
      try {
        window.removeEventListener(entry.type, entry.fn, true);
      } catch (e) {
        // 忽略
      }
    }
    selectListeners = [];
  }

  function addSelectListener(type, fn) {
    var wrapped = safe(fn);
    window.addEventListener(type, wrapped, true);
    selectListeners.push({ type: type, fn: wrapped });
  }

  function onPointerMove(e) {
    if (state !== 'SELECTING') {
      return;
    }
    pendingClientX = e.clientX;
    pendingClientY = e.clientY;
    if (rafId) {
      return;
    }
    try {
      rafId = window.requestAnimationFrame(function () {
        rafId = 0;
        try {
          if (state !== 'SELECTING') {
            return;
          }
          var el = document.elementFromPoint(pendingClientX, pendingClientY);
          if (!el || isOverlayNode(el) || el === document.documentElement) {
            return;
          }
          hoverEl = el;
          drawBox(el);
        } catch (err) {
          // 忽略
        }
      });
    } catch (e) {
      // rAF 不可用时直接同步更新
      rafId = 0;
      try {
        var el = document.elementFromPoint(pendingClientX, pendingClientY);
        if (el && !isOverlayNode(el) && el !== document.documentElement) {
          hoverEl = el;
          drawBox(el);
        }
      } catch (err2) {
        // 忽略
      }
    }
  }

  function pick(e) {
    if (state !== 'SELECTING' && state !== 'SELECTED') {
      return;
    }
    var el = null;
    try {
      el = document.elementFromPoint(e.clientX, e.clientY);
    } catch (err) {
      el = null;
    }
    if (!el || isOverlayNode(el)) {
      el = e.target;
    }
    if (!el || isOverlayNode(el) || el === document.documentElement) {
      return;
    }
    var sid = sessionId;
    state = 'SELECTED';
    selectedEl = el;
    hoverEl = null;
    // 保持 click 等拦截监听：已选状态下再点其他元素直接替换选中，避免触发页面跳转把预览点白；
    // 希望操作页面时由宿主清除选择（× / Esc）即可退出拦截
    if (rafId) {
      try {
        window.cancelAnimationFrame(rafId);
      } catch (err) {
        // 忽略
      }
      rafId = 0;
    }
    drawBox(el);
    startObserver();
    var summary;
    try {
      summary = collectSummary(el);
    } catch (err) {
      summary = { tag: 'element' };
    }
    reply('selected', { sessionId: sid, element: summary });
  }

  function onIntercept(e) {
    try {
      e.preventDefault();
    } catch (err) {
      // 忽略
    }
    try {
      e.stopPropagation();
    } catch (err) {
      // 忽略
    }
    try {
      e.stopImmediatePropagation();
    } catch (err) {
      // 忽略
    }
    if (e.type === 'click') {
      pick(e);
    }
  }

  function onKeyDown(e) {
    if (state !== 'SELECTING' && state !== 'SELECTED') {
      return;
    }
    if (e.key === 'Escape' || e.key === 'Esc' || e.keyCode === 27) {
      try {
        e.preventDefault();
        e.stopPropagation();
      } catch (err) {
        // 忽略
      }
      var sid = sessionId;
      resetVisual();
      state = 'IDLE';
      sessionId = '';
      reply('cancelled', { sessionId: sid });
    }
  }

  function enterSelecting(sid) {
    resetVisual();
    sessionId = sid;
    state = 'SELECTING';
    addSelectListener('pointermove', onPointerMove);
    addSelectListener('pointerdown', onIntercept);
    addSelectListener('mousedown', onIntercept);
    addSelectListener('mouseup', onIntercept);
    addSelectListener('click', onIntercept);
    addSelectListener('dblclick', onIntercept);
    addSelectListener('submit', onIntercept);
    addSelectListener('keydown', onKeyDown);
  }

  function reposition() {
    try {
      if (state === 'SELECTED' && selectedEl && selectedEl.isConnected) {
        drawBox(selectedEl);
      } else if (state === 'SELECTING' && hoverEl && hoverEl.isConnected) {
        drawBox(hoverEl);
      }
    } catch (e) {
      // 忽略
    }
  }

  // ==================== 元素失效与路由变化 ====================

  function stopObserver() {
    if (observer) {
      try {
        observer.disconnect();
      } catch (e) {
        // 忽略
      }
      observer = null;
    }
  }

  function startObserver() {
    stopObserver();
    if (typeof MutationObserver === 'undefined') {
      return;
    }
    try {
      observer = new MutationObserver(function () {
        if (observerTimer) {
          return;
        }
        observerTimer = window.setTimeout(function () {
          observerTimer = 0;
          try {
            if (selectedEl && !selectedEl.isConnected) {
              var sid = sessionId;
              resetVisual();
              state = 'IDLE';
              sessionId = '';
              reply('selection-lost', { sessionId: sid });
            }
          } catch (e) {
            // 忽略
          }
        }, 200);
      });
      observer.observe(document.documentElement, { childList: true, subtree: true });
    } catch (e) {
      observer = null;
    }
  }

  function onRouteChange() {
    var hadSelection = state !== 'IDLE' || !!selectedEl || !!sessionId;
    resetVisual();
    state = 'IDLE';
    sessionId = '';
    if (hadSelection) {
      var route = '';
      try {
        route = cut(norm(location.hash || ''), 160);
      } catch (e) {
        route = '';
      }
      reply('route-change', { route: route });
    }
  }

  // ==================== 消息入口 ====================

  function onMessage(e) {
    if (!e || !e.data) {
      return;
    }
    try {
      if (e.source !== window.parent) {
        return;
      }
    } catch (err) {
      return;
    }
    var d = e.data;
    if (!d || d.source !== HOST_SOURCE) {
      return;
    }
    var t = d.type;
    if (t === 'ping') {
      reply('ready');
      return;
    }
    if (t === 'enable') {
      if (typeof d.sessionId !== 'string' || !d.sessionId) {
        return;
      }
      enterSelecting(d.sessionId);
      return;
    }
    if (t === 'disable') {
      resetVisual();
      state = 'IDLE';
      sessionId = '';
      return;
    }
    if (t === 'clear') {
      resetVisual();
      state = 'IDLE';
      sessionId = '';
    }
  }

  window.addEventListener('message', safe(onMessage));
  window.addEventListener('scroll', safe(reposition), true);
  window.addEventListener('resize', safe(reposition));
  window.addEventListener('hashchange', safe(onRouteChange));
  window.addEventListener('popstate', safe(onRouteChange));
})();
