(function () {
  'use strict';

  var $ = function (sel, root) { return (root || document).querySelector(sel); };
  var $$ = function (sel, root) { return Array.prototype.slice.call((root || document).querySelectorAll(sel)); };
  var reduce = window.matchMedia('(prefers-reduced-motion: reduce)').matches;
  document.documentElement.classList.add('js');

  var head = $('.site-head');
  var progress = $('[data-progress]');
  function onScroll() {
    if (head) head.classList.toggle('scrolled', window.scrollY > 12);
    if (progress) {
      var max = document.documentElement.scrollHeight - window.innerHeight;
      progress.style.width = (max > 0 ? Math.min(100, (window.scrollY / max) * 100) : 0) + '%';
    }
  }
  window.addEventListener('scroll', onScroll, { passive: true });
  window.addEventListener('resize', onScroll);
  onScroll();

  var menu = $('.menu-toggle');
  var nav = $('#nav');
  if (menu && nav) {
    menu.addEventListener('click', function () {
      var open = menu.getAttribute('aria-expanded') === 'true';
      menu.setAttribute('aria-expanded', String(!open));
      menu.setAttribute('aria-label', open ? 'Открыть меню' : 'Закрыть меню');
      nav.classList.toggle('open', !open);
    });
    $$('a', nav).forEach(function (a) {
      a.addEventListener('click', function () {
        menu.setAttribute('aria-expanded', 'false');
        nav.classList.remove('open');
      });
    });
  }

  var reveals = $$('.reveal');
  if ('IntersectionObserver' in window && !reduce) {
    var rio = new IntersectionObserver(function (entries) {
      entries.forEach(function (entry) {
        if (entry.isIntersecting) { entry.target.classList.add('in'); rio.unobserve(entry.target); }
      });
    }, { threshold: 0.1, rootMargin: '0px 0px -30px' });
    reveals.forEach(function (el) { rio.observe(el); });
  } else {
    reveals.forEach(function (el) { el.classList.add('in'); });
  }

  var liveLevel = 0;
  var liveActive = false;

  function setupCanvas(canvas) {
    if (!canvas) return null;
    var ctx = canvas.getContext('2d');
    var dpr = Math.min(2, window.devicePixelRatio || 1);
    var w = 0, h = 0;
    function resize() {
      var r = canvas.getBoundingClientRect();
      w = Math.max(1, r.width);
      h = Math.max(1, r.height);
      canvas.width = Math.round(w * dpr);
      canvas.height = Math.round(h * dpr);
      ctx.setTransform(dpr, 0, 0, dpr, 0, 0);
    }
    resize();
    window.addEventListener('resize', resize);
    return { ctx: ctx, size: function () { return { w: w, h: h }; } };
  }

  var scopeCanvas = $('[data-scope]');
  var scope = setupCanvas(scopeCanvas);
  var scopeState = { energy: 0.12, target: 0.12, phase: 0, scan: 0 };

  var linearCanvas = $('[data-linear]');
  var linear = setupCanvas(linearCanvas);
  var linearState = { energy: 0.08, target: 0.08, phase: 0 };

  function drawScope() {
    if (!scope) return;
    var s = scope.size(), ctx = scope.ctx, w = s.w, h = s.h;
    if (!w || !h) return;
    ctx.clearRect(0, 0, w, h);
    var cx = w / 2, cy = h / 2, R = Math.min(w, h) * 0.365;

    ctx.strokeStyle = 'rgba(85,230,255,.12)';
    ctx.lineWidth = 1;
    ctx.beginPath(); ctx.arc(cx, cy, R + 26, 0, Math.PI * 2); ctx.stroke();
    ctx.beginPath(); ctx.arc(cx, cy, R - 38, 0, Math.PI * 2); ctx.stroke();

    ctx.strokeStyle = 'rgba(85,230,255,.2)';
    for (var t = 0; t < 72; t++) {
      var a = (t / 72) * Math.PI * 2;
      var long = t % 6 === 0;
      var r1 = R + 26;
      var r2 = r1 + (long ? 12 : 5);
      ctx.beginPath();
      ctx.moveTo(cx + Math.cos(a) * r1, cy + Math.sin(a) * r1);
      ctx.lineTo(cx + Math.cos(a) * r2, cy + Math.sin(a) * r2);
      ctx.stroke();
    }

    var energy = scopeState.energy;
    var N = 220;
    var grad = ctx.createLinearGradient(cx - R, cy - R, cx + R, cy + R);
    grad.addColorStop(0, '#55e6ff');
    grad.addColorStop(0.55, '#8b5cff');
    grad.addColorStop(1, '#ff4f9a');
    ctx.strokeStyle = grad;
    ctx.lineWidth = 1.5;
    ctx.shadowBlur = 16;
    ctx.shadowColor = 'rgba(85,230,255,.45)';
    ctx.beginPath();
    for (var i = 0; i <= N; i++) {
      var ang = (i / N) * Math.PI * 2;
      var amp = 4 + energy * 34;
      var r = R + Math.sin(ang * 7 + scopeState.phase * 1.3) * amp + Math.sin(ang * 13 - scopeState.phase) * amp * 0.32;
      var x = cx + Math.cos(ang) * r;
      var y = cy + Math.sin(ang) * r;
      if (i === 0) ctx.moveTo(x, y); else ctx.lineTo(x, y);
    }
    ctx.closePath();
    ctx.stroke();
    ctx.shadowBlur = 0;

    var scanA = scopeState.scan;
    var sx = cx + Math.cos(scanA) * R;
    var sy = cy + Math.sin(scanA) * R;
    ctx.fillStyle = '#55e6ff';
    ctx.shadowBlur = 14;
    ctx.shadowColor = '#55e6ff';
    ctx.beginPath(); ctx.arc(sx, sy, 2.6, 0, Math.PI * 2); ctx.fill();
    ctx.shadowBlur = 0;

    ctx.strokeStyle = 'rgba(234,242,255,.045)';
    ctx.beginPath(); ctx.moveTo(cx, 18); ctx.lineTo(cx, h - 18); ctx.stroke();
    ctx.beginPath(); ctx.moveTo(18, cy); ctx.lineTo(w - 18, cy); ctx.stroke();
  }

  function drawLinear() {
    if (!linear) return;
    var s = linear.size(), ctx = linear.ctx, w = s.w, h = s.h;
    if (!w || !h) return;
    ctx.clearRect(0, 0, w, h);
    ctx.strokeStyle = 'rgba(85,230,255,.07)';
    ctx.lineWidth = 1;
    for (var x = 0; x < w; x += 28) {
      ctx.beginPath(); ctx.moveTo(x, 0); ctx.lineTo(x, h); ctx.stroke();
    }
    for (var y = 0; y < h; y += 28) {
      ctx.beginPath(); ctx.moveTo(0, y); ctx.lineTo(w, y); ctx.stroke();
    }
    var count = 96;
    var gap = w / count;
    var bw = Math.max(1, gap * 0.42);
    var grad = ctx.createLinearGradient(0, h, 0, 0);
    grad.addColorStop(0, 'rgba(85,230,255,.35)');
    grad.addColorStop(0.6, '#55e6ff');
    grad.addColorStop(1, '#ff4f9a');
    ctx.fillStyle = grad;
    for (var i = 0; i < count; i++) {
      var base = Math.sin(i * 0.37 + linearState.phase) * 0.5 + 0.5;
      var fine = Math.sin(i * 1.77 - linearState.phase * 1.7) * 0.5 + 0.5;
      var level = 0.12 + linearState.energy * 0.8;
      var v = 0.05 + level * (0.18 + base * 0.5 + fine * 0.32);
      var bh = Math.max(2, v * h * 0.86);
      var bx = i * gap + (gap - bw) / 2;
      ctx.fillRect(bx, h / 2 - bh / 2, bw, bh);
    }
  }

  var last = 0;
  function frame(ts) {
    var dt = last ? Math.min(40, ts - last) : 16;
    last = ts;
    if (!reduce) {
      scopeState.phase += dt * 0.00085;
      scopeState.scan += dt * 0.00055;
      linearState.phase += dt * 0.0012;
    }
    var target = scopeState.target;
    if (liveActive) target = Math.min(1, 0.2 + liveLevel * 2.6);
    scopeState.energy += (target - scopeState.energy) * 0.07;
    linearState.energy += (linearState.target - linearState.energy) * 0.07;
    drawScope();
    drawLinear();
    requestAnimationFrame(frame);
  }
  if (reduce) {
    drawScope();
    drawLinear();
    window.addEventListener('resize', function () { drawScope(); drawLinear(); });
  } else {
    requestAnimationFrame(frame);
  }

  function copyText(text) {
    if (!text) return Promise.reject(new Error('empty'));
    if (navigator.clipboard && window.isSecureContext) return navigator.clipboard.writeText(text);
    return new Promise(function (resolve, reject) {
      var ta = document.createElement('textarea');
      ta.value = text;
      ta.style.position = 'fixed';
      ta.style.left = '-9999px';
      document.body.appendChild(ta);
      ta.select();
      try {
        var ok = document.execCommand('copy');
        document.body.removeChild(ta);
        ok ? resolve() : reject(new Error('copy'));
      } catch (err) {
        document.body.removeChild(ta);
        reject(err);
      }
    });
  }
  function escapeHtml(str) {
    return str.replace(/[&<>"']/g, function (ch) {
      return ({ '&': '&amp;', '<': '&lt;', '>': '&gt;', '"': '&quot;', "'": '&#39;' })[ch];
    });
  }
  function decorate(text) {
    return escapeHtml(text).replace(/Docker|GitHub|pull request/g, function (m) {
      return '<span class="term">' + m + '</span>';
    });
  }

  var heroPhrases = [
    'Привет! Скинь, пожалуйста, финальный макет до обеда.',
    'Запушил фикс в Docker и создал pull request в GitHub.',
    'Встретимся после обеда и всё обсудим.'
  ];
  var heroIndex = 0;
  var heroBusy = false;
  var heroTimer = null;
  var heroStatus = $('[data-scope-status]');
  var heroText = $('[data-scope-text]');
  var heroMic = $('[data-hero-record]');
  var heroMicLabel = heroMic && $('span', heroMic);

  function finishHero() {
    if (!heroBusy) return;
    heroBusy = false;
    clearTimeout(heroTimer);
    scopeState.target = 0.12;
    if (heroMic) heroMic.classList.remove('is-live');
    if (heroMicLabel) heroMicLabel.textContent = 'ГОВОРИТЬ';
    if (heroStatus) heroStatus.textContent = 'DONE';
    if (heroText) heroText.textContent = heroPhrases[heroIndex];
    heroIndex = (heroIndex + 1) % heroPhrases.length;
  }

  if (heroMic) {
    heroMic.addEventListener('click', function () {
      if (heroBusy) { finishHero(); return; }
      heroBusy = true;
      scopeState.target = 0.92;
      heroMic.classList.add('is-live');
      if (heroMicLabel) heroMicLabel.textContent = 'СТОП';
      if (heroStatus) heroStatus.textContent = 'LISTENING';
      if (heroText) heroText.textContent = 'Говорите… паузы отбрасываются.';
      heroTimer = setTimeout(function () {
        if (!heroBusy) return;
        if (heroStatus) heroStatus.textContent = 'DECODING';
        if (heroText) heroText.textContent = 'GigaAM считает текст на CPU…';
        heroTimer = setTimeout(finishHero, reduce ? 100 : 900);
      }, reduce ? 100 : 1500);
    });
  }

  var liveBtn = $('[data-live-mic]');
  var liveLabel = $('[data-live-label]');
  var audioCtx = null, mediaStream = null, analyser = null, liveRAF = 0, timeData = null;

  function stopLive() {
    liveActive = false;
    cancelAnimationFrame(liveRAF);
    if (mediaStream) mediaStream.getTracks().forEach(function (t) { t.stop(); });
    if (audioCtx && audioCtx.state !== 'closed') audioCtx.close();
    mediaStream = null; audioCtx = null; analyser = null; timeData = null; liveLevel = 0;
    if (liveBtn) liveBtn.setAttribute('aria-pressed', 'false');
    if (liveLabel) liveLabel.textContent = 'ЖИВОЙ ВХОД';
    if (heroStatus && !heroBusy) heroStatus.textContent = 'READY';
    if (heroText && !heroBusy) heroText.textContent = 'Живой вход выключен.';
  }

  function liveLoop() {
    if (!analyser || !liveActive) return;
    analyser.getByteTimeDomainData(timeData);
    var sum = 0;
    for (var i = 0; i < timeData.length; i++) {
      var v = (timeData[i] - 128) / 128;
      sum += v * v;
    }
    liveLevel = Math.sqrt(sum / timeData.length);
    liveRAF = requestAnimationFrame(liveLoop);
  }

  if (liveBtn) {
    liveBtn.addEventListener('click', function () {
      if (liveActive) { stopLive(); return; }
      if (!navigator.mediaDevices || !navigator.mediaDevices.getUserMedia) {
        if (heroStatus) heroStatus.textContent = 'NO MIC';
        if (heroText) heroText.textContent = 'Браузер не даёт доступ к микрофону. Демо работает без него.';
        return;
      }
      if (heroStatus) heroStatus.textContent = 'REQUEST';
      if (heroText) heroText.textContent = 'Разрешите микрофон — это только визуализация.';
      navigator.mediaDevices.getUserMedia({ audio: true }).then(function (stream) {
        mediaStream = stream;
        audioCtx = new (window.AudioContext || window.webkitAudioContext)();
        var source = audioCtx.createMediaStreamSource(stream);
        analyser = audioCtx.createAnalyser();
        analyser.fftSize = 512;
        timeData = new Uint8Array(analyser.fftSize);
        source.connect(analyser);
        liveActive = true;
        liveBtn.setAttribute('aria-pressed', 'true');
        if (liveLabel) liveLabel.textContent = 'ВЫКЛЮЧИТЬ';
        if (heroStatus) heroStatus.textContent = 'LIVE';
        if (heroText) heroText.textContent = 'Живой вход: видна громкость. Аудио не записывается.';
        liveLoop();
      }).catch(function () {
        liveActive = false;
        if (heroStatus) heroStatus.textContent = 'NO MIC';
        if (heroText) heroText.textContent = 'Доступ не выдан. Демо работает без микрофона.';
      });
    });
  }
  window.addEventListener('pagehide', stopLive);

  var phrases = [
    { text: 'Привет! Скинь, пожалуйста, финальный макет до обеда — хочу успеть вычитать перед встречей.' },
    { text: 'Запушил фикс в Docker и создал pull request в GitHub.' },
    { text: 'Привет, как дела? Что нового?' }
  ];
  var demo = { index: 0, busy: false, run: 0, timer: null, typeTimer: null, started: 0 };
  var output = $('[data-output]');
  var outputMeta = $('[data-output-meta]');
  var outputStatus = $('[data-output-status]');
  var demoStatus = $('[data-demo-status]');
  var termLine = $('.term-line');
  var terminal = $('.terminal');
  var timeEl = $('[data-time]');
  var levelEl = $('[data-level]');
  var levelDb = $('[data-level-db]');
  var recordBtn = $('[data-record]');
  var recLabel = $('[data-rec-label]');
  var clearBtn = $('[data-clear]');
  var copyBtn = $('[data-copy]');

  function setRecord(on) {
    if (!recordBtn) return;
    recordBtn.setAttribute('aria-pressed', String(on));
    if (recLabel) recLabel.textContent = on ? 'STOP' : 'REC';
  }
  function setOutput(text, html) {
    if (!output) return;
    if (html) output.innerHTML = text; else output.textContent = text;
  }
  function setStatus(text, status) {
    if (demoStatus) demoStatus.textContent = text;
    if (outputStatus && status) outputStatus.textContent = status;
  }
  function finishDemo() {
    if (!demo.busy) return;
    demo.busy = false;
    demo.run++;
    clearTimeout(demo.timer);
    clearInterval(demo.typeTimer);
    var text = phrases[demo.index].text;
    setOutput(decorate(text), true);
    setRecord(false);
    if (terminal) terminal.classList.remove('is-typing');
    linearState.target = 0.08;
    if (timeEl) timeEl.textContent = '00:00.8';
    if (levelEl) levelEl.style.width = '38%';
    if (levelDb) levelDb.textContent = '−32 dB';
    if (outputMeta) outputMeta.textContent = 'DONE';
    setStatus('ГОТОВ · можно копировать', 'DONE · 0.8 s');
    if (termLine) termLine.textContent = '> done / local';
  }
  function typeOutput(text) {
    if (!output) return;
    var i = 0;
    setOutput('');
    if (terminal) terminal.classList.add('is-typing');
    demo.typeTimer = setInterval(function () {
      i = Math.min(text.length, i + 2);
      setOutput(text.slice(0, i));
      if (i >= text.length) {
        clearInterval(demo.typeTimer);
        finishDemo();
      }
    }, 16);
  }
  function startDemo() {
    if (!output) return;
    if (demo.busy) { finishDemo(); return; }
    demo.busy = true;
    demo.run++;
    var run = demo.run;
    var phrase = phrases[demo.index];
    setRecord(true);
    setOutput('');
    if (terminal) terminal.classList.add('is-typing');
    if (termLine) termLine.textContent = '> recording / chunk 01';
    if (outputMeta) outputMeta.textContent = 'REC';
    setStatus('ЗАПИСЬ · говорите', 'RECORDING');
    linearState.target = 1;
    if (levelEl) levelEl.style.width = '82%';
    if (levelDb) levelDb.textContent = '−18 dB';
    demo.started = Date.now();
    clearInterval(demo.timer);
    demo.timer = setInterval(function () {
      if (!demo.busy) return;
      var ms = Date.now() - demo.started;
      var s = Math.floor(ms / 1000);
      var tenth = Math.floor((ms % 1000) / 100);
      if (timeEl) timeEl.textContent = '00:0' + s + '.' + tenth;
    }, 100);
    setTimeout(function () {
      if (!demo.busy || demo.run !== run) return;
      clearInterval(demo.timer);
      if (termLine) termLine.textContent = '> decoding / gigaam v4';
      if (outputMeta) outputMeta.textContent = 'ASR';
      setStatus('РАСПОЗНАЮ · GigaAM', 'DECODING');
      typeOutput(phrase.text);
    }, reduce ? 100 : 1200);
  }

  if (recordBtn) recordBtn.addEventListener('click', startDemo);
  if (clearBtn) {
    clearBtn.addEventListener('click', function () {
      demo.busy = false;
      demo.run++;
      clearTimeout(demo.timer);
      clearInterval(demo.typeTimer);
      setRecord(false);
      setOutput('');
      if (terminal) terminal.classList.remove('is-typing');
      if (termLine) termLine.textContent = '> waiting for signal…';
      if (outputMeta) outputMeta.textContent = 'IDLE';
      if (timeEl) timeEl.textContent = '00:00.0';
      if (levelEl) levelEl.style.width = '0%';
      if (levelDb) levelDb.textContent = '−∞ dB';
      linearState.target = 0.08;
      setStatus('ОЧИЩЕНО · выберите канал', 'READY · 0.0 s');
    });
  }
  if (copyBtn) {
    copyBtn.addEventListener('click', function () {
      var text = output ? output.textContent.trim() : '';
      if (!text) { setStatus('СНАЧАЛА ЗАПИШИТЕ', 'EMPTY'); return; }
      copyText(text).then(function () {
        copyBtn.textContent = 'СКОПИРОВАНО';
        setStatus('СКОПИРОВАНО', 'COPIED');
        setTimeout(function () { copyBtn.textContent = 'КОПИРОВАТЬ'; }, 1400);
      }).catch(function () { setStatus('НЕ УДАЛОСЬ СКОПИРОВАТЬ', 'ERROR'); });
    });
  }
  $$('[data-phrase]').forEach(function (btn) {
    btn.addEventListener('click', function () {
      demo.index = Number(btn.getAttribute('data-phrase')) || 0;
      $$('[data-phrase]').forEach(function (b) {
        var active = b === btn;
        b.classList.toggle('is-active', active);
        b.setAttribute('aria-pressed', String(active));
      });
      if (demo.busy) {
        demo.busy = false;
        demo.run++;
        clearTimeout(demo.timer);
        clearInterval(demo.typeTimer);
        setRecord(false);
        linearState.target = 0.08;
        if (terminal) terminal.classList.remove('is-typing');
      }
      setOutput(decorate(phrases[demo.index].text), true);
      if (outputMeta) outputMeta.textContent = 'CH 0' + (demo.index + 1);
      if (timeEl) timeEl.textContent = '00:00.0';
      setStatus('КАНАЛ 0' + (demo.index + 1) + ' · готов', 'READY · 0.0 s');
    });
  });

  var moduleData = {
    rec: { no: '01', name: 'REC', title: 'Запись сразу в 16 кГц', text: 'Микрофон пишется без 48 кГц и фильтра-дециматора. Меньше мест, где звук может испортиться на конкретном телефоне.', spec: [['RATE', '16 000 Hz'], ['PATH', 'PCM · mono'], ['STATE', 'LOCAL']] },
    vad: { no: '02', name: 'VAD', title: 'Silero VAD ищет речь', text: 'Модель смотрит на паузы и отправляет дальше только участки речи. Тишина не тратит время распознавания.', spec: [['ENGINE', 'Silero VAD'], ['MODE', 'speech / pause'], ['STATE', 'LOCAL']] },
    asr: { no: '03', name: 'ASR', title: 'GigaAM считает текст', text: 'Модель GigaAM v4 работает через sherpa-onnx и ONNX Runtime на CPU телефона, сегмент за сегментом.', spec: [['MODEL', 'GigaAM v4'], ['RUNTIME', 'ONNX CPU'], ['STATE', 'LOCAL']] },
    post: { no: '04', name: 'POST', title: 'Пунктуация и словарь', text: 'Пунктуация, заглавные, пробелы и автокоррекция английских названий. Термины берутся из встроенного словаря и ваших настроек.', spec: [['PUNCT', 'ON'], ['TERMS', 'dictionary'], ['STATE', 'LOCAL']] },
    insert: { no: '05', name: 'INSERT', title: 'Вставка по курсору', text: 'В приложении текст попадает в поле результата, в клавиатуре — прямо в чужое поле ввода, где стоит курсор.', spec: [['TARGET', 'cursor'], ['MODE', 'app / IME'], ['STATE', 'LOCAL']] }
  };
  var detail = $('[data-detail]');
  function setModule(name) {
    var d = moduleData[name] || moduleData.rec;
    $$('.module').forEach(function (m) {
      var active = m.getAttribute('data-module') === name;
      m.classList.toggle('is-active', active);
      m.setAttribute('aria-expanded', String(active));
    });
    if (!detail) return;
    var idx = $('[data-md-index]', detail);
    var eyebrow = $('.md-body .eyebrow', detail);
    var title = $('[data-md-title]', detail);
    var text = $('[data-md-text]', detail);
    var spec = $('.md-spec', detail);
    if (idx) idx.textContent = d.no;
    if (eyebrow) eyebrow.textContent = 'MODULE / ' + d.name;
    if (title) title.textContent = d.title;
    if (text) text.textContent = d.text;
    if (spec) spec.innerHTML = d.spec.map(function (s, i) {
      return '<div><dt>' + s[0] + '</dt><dd' + (i === 2 ? ' class="ok"' : '') + '>' + s[1] + '</dd></div>';
    }).join('');
  }
  $$('.module').forEach(function (m) {
    m.addEventListener('click', function () { setModule(m.getAttribute('data-module')); });
  });

  function bars(el, n) {
    if (!el) return;
    var f = document.createDocumentFragment();
    for (var i = 0; i < n; i++) {
      var b = document.createElement('span');
      b.style.animationDelay = (-Math.random() * 2.4).toFixed(2) + 's';
      b.style.height = (20 + Math.random() * 76).toFixed(0) + '%';
      f.appendChild(b);
    }
    el.appendChild(f);
  }
  bars($('[data-kb-wave]'), 34);

  var kbInput = $('[data-chat-input]');
  var kbRecord = $('[data-kb-record]');
  var kbLabel = $('[data-kb-label]');
  var kbWave = $('[data-kb-wave]');
  var kbSend = $('[data-chat-send]');
  var kbDelete = $('[data-kb-delete]');
  var kbLayout = $('[data-kb-layout]');
  var kbBody = $('[data-chat-body]');
  var kbToast = $('[data-kb-toast]');
  var kbLast = $('[data-kb-last]');
  var kbText = 'Скину финальный макет до обеда, хорошо?';
  var kbBusy = false;
  function toast(message) {
    if (!kbToast) return;
    kbToast.textContent = message;
    kbToast.classList.add('show');
    clearTimeout(toast.t);
    toast.t = setTimeout(function () { kbToast.classList.remove('show'); }, 1800);
  }
  function setInput(text) {
    if (!kbInput) return;
    kbInput.textContent = text || 'Нажмите REC на панели ниже…';
    kbInput.classList.toggle('has-text', !!text);
    if (kbSend) kbSend.classList.toggle('is-ready', !!text);
  }
  function finishKb() {
    kbBusy = false;
    kbRecord.setAttribute('aria-pressed', 'false');
    if (kbLabel) kbLabel.textContent = 'REC';
    if (kbWave) kbWave.classList.remove('is-live');
    setInput(kbText);
    if (kbLast) kbLast.textContent = kbText;
    toast('Текст вставлен. Нажмите →');
  }
  if (kbRecord) {
    kbRecord.addEventListener('click', function () {
      if (kbBusy) { finishKb(); return; }
      kbBusy = true;
      kbRecord.setAttribute('aria-pressed', 'true');
      if (kbLabel) kbLabel.textContent = 'OFFLINE / SPEECH';
      if (kbWave) kbWave.classList.add('is-live');
      setInput('');
      var chunks = [kbText.slice(0, 12), kbText.slice(0, 26), kbText.slice(0, 40), kbText];
      chunks.forEach(function (chunk, i) {
        setTimeout(function () {
          if (!kbBusy) return;
          setInput(chunk);
          if (i === chunks.length - 1) finishKb();
        }, 450 + i * 360);
      });
    });
  }
  if (kbSend) {
    kbSend.addEventListener('click', function () {
      var text = kbInput && kbInput.classList.contains('has-text') ? kbInput.textContent.trim() : '';
      if (!text) { toast('Сначала надиктуйте текст.'); return; }
      var msg = document.createElement('div');
      msg.className = 'msg out';
      msg.textContent = text;
      if (kbBody) kbBody.appendChild(msg);
      setInput('');
      toast('Отправлено в чат.');
    });
  }
  if (kbDelete) {
    kbDelete.addEventListener('click', function () {
      if (!kbInput || !kbInput.classList.contains('has-text')) { toast('Поле уже пустое.'); return; }
      var words = kbInput.textContent.trim().split(/\s+/);
      words.pop();
      setInput(words.join(' '));
    });
  }
  if (kbLayout) {
    kbLayout.addEventListener('click', function () { toast('В приложении вернёт Gboard.'); });
  }
})();
