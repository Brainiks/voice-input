(function () {
  'use strict';

  var $ = function (sel, root) { return (root || document).querySelector(sel); };
  var $$ = function (sel, root) { return Array.prototype.slice.call((root || document).querySelectorAll(sel)); };
  var reduceMotion = window.matchMedia('(prefers-reduced-motion: reduce)').matches;
  document.documentElement.classList.add('js');

  var head = $('.site-head');
  function onScroll() {
    if (head) head.classList.toggle('scrolled', window.scrollY > 10);
  }
  window.addEventListener('scroll', onScroll, { passive: true });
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
  if ('IntersectionObserver' in window && !reduceMotion) {
    var rio = new IntersectionObserver(function (entries) {
      entries.forEach(function (entry) {
        if (entry.isIntersecting) {
          entry.target.classList.add('in');
          rio.unobserve(entry.target);
        }
      });
    }, { threshold: 0.1, rootMargin: '0px 0px -30px' });
    reveals.forEach(function (el) { rio.observe(el); });
  } else {
    reveals.forEach(function (el) { el.classList.add('in'); });
  }

  function bars(el, count) {
    if (!el) return;
    var f = document.createDocumentFragment();
    for (var i = 0; i < count; i++) {
      var b = document.createElement('span');
      b.style.animationDelay = (-Math.random() * 2.6).toFixed(2) + 's';
      b.style.height = (20 + Math.random() * 76).toFixed(0) + '%';
      f.appendChild(b);
    }
    el.appendChild(f);
  }
  $$('[data-wave]').forEach(function (el) { bars(el, 26); });
  bars($('[data-kb-wave]'), 28);

  var vad = $('[data-vad]');
  if (vad) {
    var groups = [9, 5, 12, 7, 11, 6, 10, 5, 12];
    var gi = 0;
    var left = groups[gi];
    var on = true;
    for (var i = 0; i < 82; i++) {
      var el = document.createElement('i');
      el.style.height = (on ? 35 + Math.random() * 65 : 8 + Math.random() * 18).toFixed(0) + '%';
      if (on) el.className = 'on';
      vad.appendChild(el);
      left--;
      if (left <= 0) {
        gi = (gi + 1) % groups.length;
        left = groups[gi];
        on = !on;
      }
    }
  }

  var captions = {
    dictation: 'Экран 01 · диктовка',
    history: 'Экран 02 · история',
    dictionary: 'Экран 03 · словарь',
    settings: 'Экран 04 · настройки'
  };
  var steps = $$('.tour-step');
  var panes = $$('[data-pane]');
  var caption = $('[data-caption]');

  function setScreen(name) {
    panes.forEach(function (p) {
      p.classList.toggle('is-active', p.getAttribute('data-pane') === name);
    });
    steps.forEach(function (s) {
      s.classList.toggle('is-active', s.getAttribute('data-screen') === name);
    });
    $$('[data-tour-tab]').forEach(function (t) {
      t.setAttribute('aria-pressed', String(t.getAttribute('data-jump') === name));
    });
    if (caption) caption.textContent = captions[name] || '';
  }

  $$('[data-jump]').forEach(function (btn) {
    btn.addEventListener('click', function () {
      setScreen(btn.getAttribute('data-jump'));
    });
  });

  var desktop = window.matchMedia('(min-width: 921px)');
  var tourObserver = null;
  var visibleSteps = [];
  function pickTourStep() {
    if (!visibleSteps.length) return;
    var mid = window.innerHeight / 2;
    var best = visibleSteps[0];
    var bestDist = Infinity;
    visibleSteps.forEach(function (step) {
      var r = step.getBoundingClientRect();
      var dist = Math.abs((r.top + r.bottom) / 2 - mid);
      if (dist < bestDist) { best = step; bestDist = dist; }
    });
    setScreen(best.getAttribute('data-screen'));
  }
  function setupTourObserver() {
    if (tourObserver || !('IntersectionObserver' in window) || !desktop.matches || reduceMotion) return;
    tourObserver = new IntersectionObserver(function (entries) {
      entries.forEach(function (entry) {
        var i = visibleSteps.indexOf(entry.target);
        if (entry.isIntersecting) {
          if (i === -1) visibleSteps.push(entry.target);
        } else if (i !== -1) {
          visibleSteps.splice(i, 1);
        }
      });
      pickTourStep();
    }, { rootMargin: '-30% 0px -30% 0px', threshold: 0 });
    steps.forEach(function (s) { tourObserver.observe(s); });
  }
  function stopTourObserver() {
    if (tourObserver) { tourObserver.disconnect(); tourObserver = null; }
    visibleSteps = [];
  }
  if (desktop.addEventListener) {
    desktop.addEventListener('change', function (e) { e.matches ? setupTourObserver() : stopTourObserver(); });
  }
  setupTourObserver();

  var words = $$('[data-word]');
  var allWords = $('[data-words-all]');
  function syncWordsButton() {
    if (!allWords) return;
    var allOn = words.length && words.every(function (w) { return w.getAttribute('aria-pressed') === 'true'; });
    allWords.setAttribute('aria-pressed', String(allOn));
    allWords.textContent = allOn ? 'Скрыть исправления' : 'Показать все исправления';
  }
  words.forEach(function (word) {
    word.addEventListener('click', function () {
      var on = word.getAttribute('aria-pressed') === 'true';
      word.setAttribute('aria-pressed', String(!on));
      syncWordsButton();
    });
  });
  if (allWords) {
    allWords.addEventListener('click', function () {
      var on = allWords.getAttribute('aria-pressed') === 'true';
      words.forEach(function (w) { w.setAttribute('aria-pressed', String(!on)); });
      syncWordsButton();
    });
  }
  syncWordsButton();

  var checks = $$('[data-step]');
  var progressBar = $('[data-progress-bar]');
  var progressLabel = $('[data-progress-label]');
  var STORE = 'voice-input-install-v1';
  var stored = [];
  try {
    stored = JSON.parse(localStorage.getItem(STORE) || '[]');
    if (!Array.isArray(stored)) stored = [];
  } catch (err) { stored = []; }

  function updateProgress() {
    var done = checks.filter(function (c) { return c.checked; }).length;
    if (progressBar) progressBar.style.width = (checks.length ? (done / checks.length) * 100 : 0) + '%';
    if (progressLabel) progressLabel.textContent = done + ' / ' + checks.length;
  }
  checks.forEach(function (c, i) {
    c.checked = stored.indexOf(i) !== -1;
    c.addEventListener('change', function () {
      updateProgress();
      var vals = [];
      checks.forEach(function (x, j) { if (x.checked) vals.push(j); });
      try { localStorage.setItem(STORE, JSON.stringify(vals)); } catch (err) {}
    });
  });
  updateProgress();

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
    kbInput.textContent = text || 'Нажмите микрофон ниже…';
    kbInput.classList.toggle('has-text', !!text);
    if (kbSend) kbSend.classList.toggle('is-ready', !!text);
  }
  function finishKb() {
    kbBusy = false;
    kbRecord.setAttribute('aria-pressed', 'false');
    kbLabel.textContent = 'Начать запись';
    kbWave.classList.remove('is-listening');
    setInput(kbText);
    if (kbLast) kbLast.textContent = kbText;
    toast('Текст вставлен в поле. Нажмите →');
  }
  if (kbRecord) {
    kbRecord.addEventListener('click', function () {
      if (kbBusy) { finishKb(); return; }
      kbBusy = true;
      kbRecord.setAttribute('aria-pressed', 'true');
      kbLabel.textContent = 'Говорите…';
      kbWave.classList.add('is-listening');
      setInput('');
      var chunks = [kbText.slice(0, 12), kbText.slice(0, 26), kbText.slice(0, 40), kbText];
      chunks.forEach(function (chunk, idx) {
        setTimeout(function () {
          if (!kbBusy) return;
          setInput(chunk);
          if (idx === chunks.length - 1) finishKb();
        }, 500 + idx * 380);
      });
    });
  }
  if (kbSend) {
    kbSend.addEventListener('click', function () {
      var text = kbInput && kbInput.classList.contains('has-text') ? kbInput.textContent.trim() : '';
      if (!text) { toast('Сначала надиктуйте текст.'); return; }
      var bubble = document.createElement('div');
      bubble.className = 'bubble out';
      bubble.textContent = text;
      if (kbBody) kbBody.appendChild(bubble);
      setInput('');
      toast('Отправлено в чат.');
    });
  }
  if (kbDelete) {
    kbDelete.addEventListener('click', function () {
      if (!kbInput || !kbInput.classList.contains('has-text')) { toast('Поле уже пустое.'); return; }
      var wordsList = kbInput.textContent.trim().split(/\s+/);
      wordsList.pop();
      setInput(wordsList.join(' '));
    });
  }
  if (kbLayout) {
    kbLayout.addEventListener('click', function () { toast('В приложении вернёт обычную клавиатуру.'); });
  }
})();
