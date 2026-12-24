/* 蜜糖贴纸风原型 · 交互脚本 */
(function () {
  'use strict';

  /* ================= 屏幕切换 ================= */
  var screens = {};
  Array.prototype.forEach.call(document.querySelectorAll('.screen'), function (el) {
    screens[el.dataset.screen] = el;
  });
  var dockBtns = Array.prototype.slice.call(document.querySelectorAll('.dock-btn'));
  var navBtns = Array.prototype.slice.call(document.querySelectorAll('.nav-pill'));
  var navMap = { home: 'home', about: 'about', 'admin-app': 'admin-app', 'admin-user': 'admin-user' };
  var currentScreen = 'home';

  function go(name) {
    if (!screens[name]) return;
    currentScreen = name;
    Object.keys(screens).forEach(function (key) {
      screens[key].classList.toggle('active', key === name);
    });
    dockBtns.forEach(function (btn) {
      btn.classList.toggle('active', btn.dataset.dock === name);
    });
    navBtns.forEach(function (btn) {
      btn.classList.toggle('active', btn.dataset.nav === navMap[name]);
    });
    document.body.classList.toggle('is-guest', name === 'login' || name === 'register');
    window.scrollTo(0, 0);
    try {
      history.replaceState(null, '', '#' + name);
    } catch (err) { /* file:// 环境忽略 */ }
    if (name === 'chat') {
      scrollChatToBottom();
      flashPreview();
    }
  }

  /* ================= Toast ================= */
  var toastEl = document.getElementById('toast');
  var toastTimer = null;
  function showToast(msg) {
    if (!toastEl || !msg) return;
    toastEl.textContent = msg;
    toastEl.classList.add('show');
    clearTimeout(toastTimer);
    toastTimer = setTimeout(function () {
      toastEl.classList.remove('show');
    }, 2300);
  }

  /* ================= 复制 ================= */
  function copyText(text) {
    if (!text) return;
    var done = function () { showToast('链接已复制到剪贴板'); };
    if (navigator.clipboard && navigator.clipboard.writeText) {
      navigator.clipboard.writeText(text).then(done, function () { fallbackCopy(text, done); });
    } else {
      fallbackCopy(text, done);
    }
  }
  function fallbackCopy(text, done) {
    var ta = document.createElement('textarea');
    ta.value = text;
    ta.style.position = 'fixed';
    ta.style.opacity = '0';
    document.body.appendChild(ta);
    ta.select();
    try {
      document.execCommand('copy');
      done();
    } catch (err) {
      showToast('复制失败，请手动复制链接');
    }
    document.body.removeChild(ta);
  }

  /* ================= 撒花 ================= */
  var confettiColors = ['#FF9DB2', '#FFD15C', '#8DC4FF', '#F7A93B', '#FF8FA8', '#FFE08A', '#FFB6C6'];
  var confettiIcons = [
    '<svg viewBox="0 0 24 24"><use href="#i-star"/></svg>',
    '<svg viewBox="0 0 24 24"><use href="#i-heart"/></svg>',
    '<svg viewBox="0 0 24 24"><use href="#i-note"/></svg>',
    '<svg viewBox="0 0 24 24"><use href="#i-spark"/></svg>'
  ];
  function burstConfetti(x, y, count) {
    count = count || 28;
    for (var i = 0; i < count; i++) {
      var piece = document.createElement('span');
      piece.className = 'confetti';
      var size = 9 + Math.random() * 12;
      piece.style.width = size + 'px';
      piece.style.height = size + 'px';
      piece.style.left = x + 'px';
      piece.style.top = y + 'px';
      piece.style.color = confettiColors[Math.floor(Math.random() * confettiColors.length)];
      if (Math.random() > 0.38) {
        piece.innerHTML = confettiIcons[Math.floor(Math.random() * confettiIcons.length)];
        piece.style.background = 'transparent';
      } else {
        piece.style.background = confettiColors[Math.floor(Math.random() * confettiColors.length)];
        piece.style.borderRadius = Math.random() > 0.5 ? '50%' : '3px';
      }
      var angle = Math.random() * Math.PI * 2;
      var dist = 50 + Math.random() * 130;
      piece.style.setProperty('--dx', (Math.cos(angle) * dist * 1.15).toFixed(1) + 'px');
      piece.style.setProperty('--dy', (Math.sin(angle) * dist - 40).toFixed(1) + 'px');
      piece.style.setProperty('--rot', (-220 + Math.random() * 440).toFixed(0) + 'deg');
      piece.style.animationDuration = (0.8 + Math.random() * 0.5).toFixed(2) + 's';
      document.body.appendChild(piece);
      (function (el) {
        setTimeout(function () { if (el.parentNode) el.parentNode.removeChild(el); }, 1500);
      })(piece);
    }
  }
  function burstAt(el, count) {
    if (!el) return;
    var r = el.getBoundingClientRect();
    burstConfetti(r.left + r.width / 2, r.top + r.height / 2, count);
  }

  /* ================= 全局点击委托 ================= */
  document.addEventListener('click', function (e) {
    var target = e.target;
    if (!(target instanceof Element)) return;

    var copyEl = target.closest('[data-copy]');
    if (copyEl) copyText(copyEl.dataset.copy);

    var toastTarget = target.closest('[data-toast]');
    if (toastTarget) showToast(toastTarget.dataset.toast);

    var fillEl = target.closest('[data-fill]');
    if (fillEl) {
      var promptEl = document.getElementById('heroPrompt');
      if (promptEl) {
        promptEl.value = fillEl.dataset.fill;
        updateHeroCount();
        promptEl.focus();
        var card = promptEl.closest('.prompt-card');
        if (card) {
          card.classList.remove('pulse');
          void card.offsetWidth;
          card.classList.add('pulse');
        }
      }
    }

    var goEl = target.closest('[data-go]');
    if (goEl) go(goEl.dataset.go);
  });

  document.addEventListener('keydown', function (e) {
    if (e.key !== 'Enter' && e.key !== ' ') return;
    var el = e.target;
    if (el instanceof Element && el.matches('[role="button"][data-go]')) {
      e.preventDefault();
      go(el.dataset.go);
    }
  });

  /* ================= 顶部 Dock ================= */
  dockBtns.forEach(function (btn) {
    btn.addEventListener('click', function () {
      go(btn.dataset.dock);
    });
  });

  /* ================= 首页 Hero ================= */
  var heroPrompt = document.getElementById('heroPrompt');
  var heroCount = document.getElementById('heroCount');
  var heroSend = document.getElementById('heroSend');
  function updateHeroCount() {
    if (heroCount && heroPrompt) heroCount.textContent = String(heroPrompt.value.length);
  }
  function heroCreate() {
    if (!heroPrompt) return;
    var text = heroPrompt.value.trim();
    var card = heroPrompt.closest('.prompt-card');
    if (!text) {
      if (card) {
        card.classList.remove('shake');
        void card.offsetWidth;
        card.classList.add('shake');
      }
      showToast('先描述一下你想创建的网站吧');
      heroPrompt.focus();
      return;
    }
    showToast('收到！LULU 正在为你创建应用…');
    if (heroSend) heroSend.disabled = true;
    setTimeout(function () {
      if (heroSend) heroSend.disabled = false;
      go('chat');
      showToast('应用已创建，进入对话工作台（原型演示）');
    }, 650);
  }
  if (heroPrompt) {
    heroPrompt.addEventListener('input', updateHeroCount);
    heroPrompt.addEventListener('keydown', function (e) {
      if (e.key === 'Enter' && !e.shiftKey) {
        e.preventDefault();
        heroCreate();
      }
    });
  }
  if (heroSend) heroSend.addEventListener('click', heroCreate);

  /* ================= 登录 / 注册 ================= */
  var fillDemoBtn = document.getElementById('fillDemo');
  if (fillDemoBtn) {
    fillDemoBtn.addEventListener('click', function () {
      var a = document.getElementById('loginAccount');
      var p = document.getElementById('loginPassword');
      if (a) a.value = 'admin';
      if (p) p.value = 'admin123';
      showToast('已填入演示账号');
    });
  }
  function markError(input) {
    if (!input) return;
    var wrap = input.closest('.field') || input;
    wrap.classList.remove('shake');
    void wrap.offsetWidth;
    wrap.classList.add('shake');
    input.focus();
  }
  var loginForm = document.getElementById('loginForm');
  if (loginForm) {
    loginForm.addEventListener('submit', function (e) {
      e.preventDefault();
      var a = document.getElementById('loginAccount');
      var p = document.getElementById('loginPassword');
      if (a && !a.value.trim()) { showToast('请输入账号'); markError(a); return; }
      if (p && !p.value.trim()) { showToast('请输入密码'); markError(p); return; }
      showToast('登录成功，欢迎回来！');
      setTimeout(function () { go('home'); }, 650);
    });
  }
  var registerForm = document.getElementById('registerForm');
  if (registerForm) {
    registerForm.addEventListener('submit', function (e) {
      e.preventDefault();
      var inputs = registerForm.querySelectorAll('input');
      for (var i = 0; i < inputs.length; i++) {
        if (!inputs[i].value.trim()) {
          showToast(i === 0 ? '先取一个账号吧' : '请把密码填写完整');
          markError(inputs[i]);
          return;
        }
      }
      if (inputs[1].value !== inputs[2].value) {
        showToast('两次输入的密码不一致，再检查一下');
        markError(inputs[2]);
        return;
      }
      showToast('注册成功，欢迎加入蜜糖创作屋！');
      setTimeout(function () { go('home'); }, 700);
    });
  }

  /* ================= 对话工作台 ================= */
  var FILES = {
    'index.html': [
      '<span class="tk-com">&lt;!-- 奶油烘焙小店 · 首页 --&gt;</span>',
      '<span class="tk-tag">&lt;!DOCTYPE html&gt;</span>',
      '<span class="tk-tag">&lt;html</span> <span class="tk-attr">lang</span>=<span class="tk-str">"zh-CN"</span><span class="tk-tag">&gt;</span>',
      '<span class="tk-tag">&lt;head&gt;</span>',
      '  <span class="tk-tag">&lt;meta</span> <span class="tk-attr">charset</span>=<span class="tk-str">"UTF-8"</span> <span class="tk-tag">/&gt;</span>',
      '  <span class="tk-tag">&lt;title&gt;</span>奶油烘焙小店<span class="tk-tag">&lt;/title&gt;</span>',
      '  <span class="tk-tag">&lt;link</span> <span class="tk-attr">rel</span>=<span class="tk-str">"stylesheet"</span> <span class="tk-attr">href</span>=<span class="tk-str">"style.css"</span> <span class="tk-tag">/&gt;</span>',
      '<span class="tk-tag">&lt;/head&gt;</span>',
      '<span class="tk-tag">&lt;body&gt;</span>',
      '  <span class="tk-tag">&lt;header</span> <span class="tk-attr">class</span>=<span class="tk-str">"nav"</span><span class="tk-tag">&gt;</span>',
      '    <span class="tk-tag">&lt;a</span> <span class="tk-attr">class</span>=<span class="tk-str">"logo"</span><span class="tk-tag">&gt;</span>奶油烘焙小店<span class="tk-tag">&lt;/a&gt;</span>',
      '    <span class="tk-tag">&lt;nav&gt;&lt;a</span> <span class="tk-attr">href</span>=<span class="tk-str">"#menu"</span><span class="tk-tag">&gt;</span>招牌甜品<span class="tk-tag">&lt;/a&gt;&lt;/nav&gt;</span>',
      '  <span class="tk-tag">&lt;/header&gt;</span>',
      '  <span class="tk-tag">&lt;section</span> <span class="tk-attr">class</span>=<span class="tk-str">"hero"</span><span class="tk-tag">&gt;</span>',
      '    <span class="tk-tag">&lt;span</span> <span class="tk-attr">class</span>=<span class="tk-str">"limited-badge"</span><span class="tk-tag">&gt;</span>本周限定 · 蜂蜜栗子卷<span class="tk-tag">&lt;/span&gt;</span>',
      '    <span class="tk-tag">&lt;h1&gt;</span>把今天的甜，装进奶油里<span class="tk-tag">&lt;/h1&gt;</span>',
      '    <span class="tk-tag">&lt;a</span> <span class="tk-attr">class</span>=<span class="tk-str">"book-btn"</span> <span class="tk-attr">href</span>=<span class="tk-str">"#book"</span><span class="tk-tag">&gt;</span>在线预约<span class="tk-tag">&lt;/a&gt;</span>',
      '  <span class="tk-tag">&lt;/section&gt;</span>',
      '  <span class="tk-tag">&lt;script</span> <span class="tk-attr">src</span>=<span class="tk-str">"script.js"</span><span class="tk-tag">&gt;&lt;/script&gt;</span>',
      '<span class="tk-tag">&lt;/body&gt;</span>',
      '<span class="tk-tag">&lt;/html&gt;</span>'
    ].join('\n'),
    'style.css': [
      '<span class="tk-com">/* 蜂蜜奶油主视觉 */</span>',
      '<span class="tk-prop">body</span> {',
      '  <span class="tk-key">margin</span>: <span class="tk-val">0</span>;',
      '  <span class="tk-key">font-family</span>: <span class="tk-str">"PingFang SC"</span>, sans-serif;',
      '  <span class="tk-key">background</span>: <span class="tk-val">#FFF7E2</span>;',
      '  <span class="tk-key">color</span>: <span class="tk-val">#5B3A18</span>;',
      '}',
      '<span class="tk-prop">.limited-badge</span> {',
      '  <span class="tk-key">padding</span>: <span class="tk-val">6px 14px</span>;',
      '  <span class="tk-key">border</span>: <span class="tk-val">2px solid #fff</span>;',
      '  <span class="tk-key">border-radius</span>: <span class="tk-val">999px</span>;',
      '  <span class="tk-key">background</span>: <span class="tk-val">#FFF7E2</span>;',
      '  <span class="tk-key">box-shadow</span>: <span class="tk-val">0 4px 0 #EECB86</span>;',
      '  <span class="tk-key">transform</span>: <span class="tk-val">rotate(-2deg)</span>;',
      '}',
      '<span class="tk-prop">.book-btn</span> {',
      '  <span class="tk-key">background</span>: <span class="tk-val">linear-gradient(180deg, #FFD772, #F8AC3F)</span>;',
      '  <span class="tk-key">border-radius</span>: <span class="tk-val">999px</span>;',
      '  <span class="tk-key">box-shadow</span>: <span class="tk-val">0 5px 0 #DDA23E</span>;',
      '  <span class="tk-key">transition</span>: <span class="tk-val">transform .18s</span>;',
      '}'
    ].join('\n'),
    'script.js': [
      '<span class="tk-com">// 预约表单校验</span>',
      '<span class="tk-key">const</span> form = document.<span class="tk-prop">querySelector</span>(<span class="tk-str">\'#book-form\'</span>);',
      'form?.<span class="tk-prop">addEventListener</span>(<span class="tk-str">\'submit\'</span>, (e) =&gt; {',
      '  e.<span class="tk-prop">preventDefault</span>();',
      '  <span class="tk-key">const</span> name = form.name.value.<span class="tk-prop">trim</span>();',
      '  <span class="tk-key">if</span> (!name) {',
      '    <span class="tk-prop">toast</span>(<span class="tk-str">\'先留下你的称呼吧\'</span>);',
      '    <span class="tk-key">return</span>;',
      '  }',
      '  <span class="tk-prop">toast</span>(<span class="tk-str">`预约成功，${name} 明天见！`</span>);',
      '  form.<span class="tk-prop">reset</span>();',
      '});'
    ].join('\n')
  };

  var msgList = document.getElementById('msgList');
  var codeView = document.getElementById('codeView');
  var chatInput = document.getElementById('chatInput');
  var chatSend = document.getElementById('chatSend');
  var composerHint = document.getElementById('composerHint');
  var previewBody = document.getElementById('previewBody');
  var chatPanel = document.querySelector('.chat-panel');
  var generating = false;

  if (codeView) codeView.innerHTML = FILES['index.html'];

  function scrollChatToBottom() {
    if (msgList) msgList.scrollTop = msgList.scrollHeight;
  }
  function flashPreview() {
    if (!previewBody) return;
    previewBody.classList.remove('preview-flash');
    void previewBody.offsetWidth;
    previewBody.classList.add('preview-flash');
  }
  function escapeHtml(str) {
    return str.replace(/[&<>"']/g, function (ch) {
      return { '&': '&amp;', '<': '&lt;', '>': '&gt;', '"': '&quot;', "'": '&#39;' }[ch];
    });
  }
  function setHint(html) {
    if (!composerHint) return;
    composerHint.innerHTML = html;
  }

  if (msgList) {
    msgList.addEventListener('click', function (e) {
      var target = e.target instanceof Element ? e.target.closest('.code-tab') : null;
      if (!target || !target.dataset.file) return;
      var card = target.closest('.code-card');
      if (!card) return;
      var tabs = card.querySelectorAll('.code-tab');
      Array.prototype.forEach.call(tabs, function (tab) {
        tab.classList.toggle('active', tab === target);
      });
      var codeEl = card.querySelector('code');
      if (codeEl && FILES[target.dataset.file]) codeEl.innerHTML = FILES[target.dataset.file];
    });
  }

  var STREAM_SNIPPET = [
    '/* 本周限定 · 蜂蜜奶油主题 */',
    '.hero {',
    '  background: linear-gradient(180deg, #FFF3C9, #FFE7B0);',
    '  padding: 48px 28px 56px;',
    '}',
    '.limited-badge {',
    '  display: inline-flex;',
    '  align-items: center;',
    '  gap: 6px;',
    '  padding: 6px 14px;',
    '  border: 2px solid #fff;',
    '  border-radius: 999px;',
    '  background: #FFF7E2;',
    '  color: #C57314;',
    '  font-weight: 800;',
    '  box-shadow: 0 0 0 2px #F3D08A, 0 4px 0 #EECB86;',
    '  transform: rotate(-2deg);',
    '}',
    '.book-btn {',
    '  border-radius: 999px;',
    '  background: linear-gradient(180deg, #FFD772, #F8AC3F);',
    '  box-shadow: 0 0 0 2px #fff, 0 5px 0 #DDA23E;',
    '  transition: transform .18s cubic-bezier(.34, 1.56, .64, 1);',
    '}',
    '.book-btn:hover {',
    '  transform: translateY(-2px) rotate(-1.5deg);',
    '}'
  ].join('\n');

  function appendUserMessage(text) {
    var row = document.createElement('div');
    row.className = 'msg-row user';
    row.innerHTML =
      '<div class="bubble bubble-user"><span class="bubble-label">继续优化</span>' +
      escapeHtml(text) +
      '</div><div class="avatar avatar-me">噜</div>';
    msgList.appendChild(row);
  }

  function sendChat() {
    if (!chatInput || !msgList || generating) return;
    var text = chatInput.value.trim();
    var composer = chatInput.closest('.composer');
    if (!text) {
      if (composer) {
        composer.classList.remove('shake');
        void composer.offsetWidth;
        composer.classList.add('shake');
      }
      chatInput.focus();
      return;
    }

    generating = true;
    chatInput.value = '';
    chatInput.disabled = true;
    if (chatSend) chatSend.disabled = true;
    setHint('<svg><use href="#i-spark"/></svg>LULU 正在思考…');

    appendUserMessage(text);
    scrollChatToBottom();

    /* 思考气泡 */
    var thinkRow = document.createElement('div');
    thinkRow.className = 'msg-row ai';
    thinkRow.innerHTML =
      '<div class="avatar avatar-ai"><img src="assets/mascot-avatar.jpg" alt="LULU" /></div>' +
      '<div class="msg-stack"><div class="bubble bubble-ai">' +
      '<span class="m-typing" style="display:inline-flex;vertical-align:-2px;margin-right:7px"><i></i><i></i><i></i></span>' +
      'LULU 正在思考怎么改更好看…</div></div>';
    msgList.appendChild(thinkRow);
    scrollChatToBottom();

    setTimeout(function () {
      if (thinkRow.parentNode) thinkRow.parentNode.removeChild(thinkRow);

      var row = document.createElement('div');
      row.className = 'msg-row ai';
      row.innerHTML =
        '<div class="avatar avatar-ai"><img src="assets/mascot-avatar.jpg" alt="LULU" /></div>' +
        '<div class="msg-stack">' +
        '<div class="bubble bubble-ai">收到！主视觉已经换成蜂蜜奶油色，贴纸标签和圆润按钮也都安排上了，正在逐字写样式代码…</div>' +
        '<div class="code-card">' +
        '<div class="code-head">' +
        '<div class="code-tabs"><button type="button" class="code-tab active"><i class="ft css"></i>style.css</button></div>' +
        '<span class="code-state"><span class="mini-spinner"></span><span class="state-text">逐字生成中 · 0 字符</span></span>' +
        '</div>' +
        '<pre class="code-body"><code class="streaming"></code></pre>' +
        '</div></div>';
      msgList.appendChild(row);
      scrollChatToBottom();

      var codeEl = row.querySelector('code');
      var stateEl = row.querySelector('.code-state');
      var textEl = row.querySelector('.state-text');
      setHint('<svg><use href="#i-spark"/></svg>正在逐字生成 style.css…');

      var total = STREAM_SNIPPET.length;
      var cursor = 0;
      var timer = setInterval(function () {
        cursor = Math.min(total, cursor + 5);
        codeEl.textContent = STREAM_SNIPPET.slice(0, cursor);
        if (textEl) textEl.textContent = '逐字生成中 · ' + cursor + ' 字符';
        var body = codeEl.closest('.code-body');
        if (body) body.scrollTop = body.scrollHeight;
        scrollChatToBottom();

        if (cursor >= total) {
          clearInterval(timer);
          codeEl.classList.remove('streaming');
          if (stateEl) {
            stateEl.classList.remove('done');
            stateEl.innerHTML =
              '<svg><use href="#i-check"/></svg>生成完成 · ' + total + ' 字符';
          }
          var doneRow = document.createElement('div');
          doneRow.className = 'msg-row ai';
          doneRow.innerHTML =
            '<div class="avatar avatar-ai"><img src="assets/mascot-avatar.jpg" alt="LULU" /></div>' +
            '<div class="msg-stack"><div class="bubble bubble-ai">改好啦！右侧预览已经同步更新，看看这次的蜂蜜色喜不喜欢？满意的话点右上角「立即部署」就能生成分享链接。</div></div>';
          msgList.appendChild(doneRow);
          flashPreview();
          scrollChatToBottom();

          generating = false;
          chatInput.disabled = false;
          chatInput.focus();
          if (chatSend) chatSend.disabled = false;
          setHint('<svg><use href="#i-spark"/></svg>Enter 发送 · Shift + Enter 换行');
        }
      }, 26);
    }, 950);
  }

  if (chatInput) {
    chatInput.addEventListener('keydown', function (e) {
      if (e.key === 'Enter' && !e.shiftKey) {
        e.preventDefault();
        sendChat();
      }
    });
  }
  if (chatSend) chatSend.addEventListener('click', sendChat);

  /* 部署 */
  var deployBtn = document.getElementById('deployBtn');
  var deployStatus = document.getElementById('deployStatus');
  var deployLinkCard = document.getElementById('deployLinkCard');
  var copyLinkBtn = document.getElementById('copyLink');
  var deploying = false;
  if (deployBtn && deployStatus) {
    deployBtn.addEventListener('click', function () {
      if (deploying) return;
      deploying = true;
      deployBtn.disabled = true;
      deployBtn.classList.add('is-loading');
      deployBtn.innerHTML = '<svg><use href="#i-rocket"/></svg><span>部署中…</span>';
      deployStatus.className = 'status-tag big deploying';
      deployStatus.innerHTML = '<i></i>部署中';
      if (deployLinkCard) deployLinkCard.hidden = true;

      setTimeout(function () {
        deploying = false;
        deployBtn.disabled = false;
        deployBtn.classList.remove('is-loading');
        deployBtn.innerHTML = '<svg><use href="#i-refresh"/></svg><span>重新部署</span>';
        deployStatus.className = 'status-tag big deployed';
        deployStatus.innerHTML = '<i></i>已部署';
        if (deployLinkCard) deployLinkCard.hidden = false;
        burstAt(deployBtn, 34);
        flashPreview();
        showToast('部署成功！链接已生成，快分享给朋友吧');
      }, 1600);
    });
  }
  if (copyLinkBtn) copyLinkBtn.addEventListener('click', function () { copyText('http://localhost:8090/IKlfpd/'); });

  /* ================= 编辑应用 ================= */
  var prioValue = document.getElementById('prioValue');
  var prio = 3;
  function renderPrio() {
    if (prioValue) prioValue.textContent = String(prio);
  }
  var prioMinus = document.getElementById('prioMinus');
  var prioPlus = document.getElementById('prioPlus');
  if (prioMinus) prioMinus.addEventListener('click', function () { prio = Math.max(0, prio - 1); renderPrio(); });
  if (prioPlus) prioPlus.addEventListener('click', function () { prio = Math.min(9, prio + 1); renderPrio(); });

  var editForm = document.getElementById('editForm');
  if (editForm) {
    editForm.addEventListener('submit', function (e) {
      e.preventDefault();
      var nameInput = document.getElementById('editName');
      var name = nameInput ? nameInput.value.trim() : '';
      if (!name) {
        showToast('应用名称不能为空');
        markError(nameInput);
        return;
      }
      showToast('应用信息已保存');
      setTimeout(function () { go('detail'); }, 600);
    });
  }

  /* ================= 个人资料 ================= */
  var profileForm = document.getElementById('profileForm');
  if (profileForm) {
    profileForm.addEventListener('submit', function (e) {
      e.preventDefault();
      var nameInput = profileForm.querySelector('input:not([disabled])');
      var newName = nameInput ? nameInput.value.trim() : '';
      if (newName) {
        var profileName = document.querySelector('.profile-name-row h1');
        var chipName = document.querySelector('.user-chip-name');
        if (profileName) profileName.textContent = newName;
        if (chipName) chipName.textContent = newName;
      }
      showToast('资料已保存，今天也元气满满！');
    });
  }

  /* ================= 管理端筛选 ================= */
  var toggleAdvanced = document.getElementById('toggleAdvanced');
  var advancedFilter = document.getElementById('advancedFilter');
  if (toggleAdvanced && advancedFilter) {
    toggleAdvanced.addEventListener('click', function () {
      var willShow = advancedFilter.hidden;
      advancedFilter.hidden = !willShow;
      toggleAdvanced.classList.toggle('open', willShow);
      toggleAdvanced.innerHTML = (willShow ? '收起高级筛选' : '高级筛选') + '<svg><use href="#i-plus"/></svg>';
    });
  }

  /* ================= 设计语言：撒花按钮 ================= */
  var confettiDemo = document.getElementById('confettiDemo');
  if (confettiDemo) {
    confettiDemo.addEventListener('click', function () {
      burstAt(confettiDemo, 34);
      showToast('部署成功时就会这样撒花');
    });
  }

  /* ================= 初始化 ================= */
  var initial = (location.hash || '').replace('#', '');
  if (initial && screens[initial]) {
    go(initial);
  } else {
    go('home');
  }
  updateHeroCount();
  renderPrio();

  window.addEventListener('hashchange', function () {
    var name = (location.hash || '').replace('#', '');
    if (name && screens[name] && name !== currentScreen) go(name);
  });
})();
