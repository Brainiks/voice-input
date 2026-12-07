(function () {
  'use strict';

  var $ = function (sel, root) { return (root || document).querySelector(sel); };
  var $$ = function (sel, root) { return Array.prototype.slice.call((root || document).querySelectorAll(sel)); };
  var reduceMotion = window.matchMedia('(prefers-reduced-motion: reduce)').matches;

  document.documentElement.classList.add('js');

  var header = $('.site-head');
  var onScroll = function () {
    if (!header) return;
    header.classList.toggle('scrolled', window.scrollY > 18);
  };
  window.addEventListener('scroll', onScroll, { passive: true });
  onScroll();

  var menuBtn = $('.menu-toggle');
  var nav = $('#site-nav');
  if (menuBtn && nav) {
    menuBtn.addEventListener('click', function () {
      var open = menuBtn.getAttribute('aria-expanded') === 'true';
      menuBtn.setAttribute('aria-expanded', String(!open));
      menuBtn.setAttribute('aria-label', open ? 'Открыть меню' : 'Закрыть меню');
      nav.classList.toggle('open', !open);
    });
    $$('a', nav).forEach(function (link) {
      link.addEventListener('click', function () {
        menuBtn.setAttribute('aria-expanded', 'false');
        nav.classList.remove('open');
      });
    });
  }

  var reveals = $$('.reveal');
  if ('IntersectionObserver' in window && !reduceMotion) {
    var io = new IntersectionObserver(function (entries) {
      entries.forEach(function (entry) {
        if (entry.isIntersecting) {
          entry.target.classList.add('in');
          io.unobserve(entry.target);
        }
      });
    }, { threshold: 0.12, rootMargin: '0px 0px -40px' });
    reveals.forEach(function (el) { io.observe(el); });
  } else {
    reveals.forEach(function (el) { el.classList.add('in'); });
  }

  var tilt = $('[data-tilt]');
  var heroPhone = $('.hero-phone');
  if (tilt && heroPhone && !reduceMotion && window.matchMedia('(pointer:fine)').matches) {
    tilt.addEventListener('pointermove', function (e) {
      var r = tilt.getBoundingClientRect();
      var x = (e.clientX - r.left) / r.width - 0.5;
      var y = (e.clientY - r.top) / r.height - 0.5;
      heroPhone.style.transform = 'rotateY(' + (-9 + x * 7).toFixed(2) + 'deg) rotateX(' + (4 - y * 6).toFixed(2) + 'deg) rotateZ(1.5deg)';
    });
    tilt.addEventListener('pointerleave', function () {
      heroPhone.style.transform = '';
    });
  }

  function wave(el, count) {
    if (!el) return;
    var frag = document.createDocumentFragment();
    for (var i = 0; i < count; i++) {
      var bar = document.createElement('span');
      bar.style.animationDelay = (-Math.random() * 2.8).toFixed(2) + 's';
      bar.style.height = (18 + Math.random() * 78).toFixed(0) + '%';
      frag.appendChild(bar);
    }
    el.appendChild(frag);
  }
  wave($('.p-wave:not(.p-wave-live):not(.kb-wave)'), 27);
  wave($('[data-demo-wave]'), 34);
  wave($('[data-kb-wave]'), 30);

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

  var phrases = [
    {
      short: '«Привет! Скинь, пожалуйста, финальный макет до обеда — хочу успеть вычитать перед встречей.»',
      text: 'Привет! Скинь, пожалуйста, финальный макет до обеда — хочу успеть вычитать перед встречей.'
    },
    {
      short: '«Запушил фикс в Docker и создал pull request в GitHub.»',
      text: 'Запушил фикс в Docker и создал pull request в GitHub.'
    },
    {
      short: '«Привет, как дела? Что нового?»',
      text: 'Привет, как дела? Что нового?'
    }
  ];

  var demoPhone = $('[data-demo-phone]');
  var demoText = $('[data-demo-text]');
  var demoStamp = $('[data-demo-stamp]');
  var demoStatus = $('[data-demo-status]');
  var demoState = $('[data-demo-state]');
  var demoWave = $('[data-demo-wave]');
  var demoRecord = $('[data-demo-record]');
  var demoRecordLabel = $('[data-demo-record-label]');
  var demoTime = $('[data-demo-time]');
  var demoToast = $('[data-demo-toast]');
  var demoHistory = $('[data-demo-history]');
  var history = [];
  var demo = { index: 0, busy: false, run: 0, timer: null, typeTimer: null, started: 0 };

  function showDemoToast(message) {
    if (!demoToast) return;
    demoToast.textContent = message;
    clearTimeout(showDemoToast.t);
    showDemoToast.t = setTimeout(function () { demoToast.textContent = ''; }, 2400);
    var phoneToast = demoPhone && $('.chat-toast', demoPhone);
    if (phoneToast) {
      phoneToast.textContent = message;
      phoneToast.classList.add('show');
      clearTimeout(showDemoToast.p);
      showDemoToast.p = setTimeout(function () { phoneToast.classList.remove('show'); }, 1800);
    }
  }

  function setDemoState(label, busy) {
    if (demoStatus) demoStatus.textContent = label;
    if (demoState) demoState.classList.toggle('is-busy', !!busy);
  }

  function setRecordPressed(pressed) {
    if (!demoRecord) return;
    demoRecord.setAttribute('aria-pressed', String(pressed));
    demoRecordLabel.textContent = pressed ? 'Остановить' : 'Начать запись';
  }

  function setText(html) {
    if (!demoText) return;
    demoText.innerHTML = html;
  }

  function currentPlain() {
    return demoText ? demoText.textContent.replace(/\s+/g, ' ').trim() : '';
  }

  function renderHistory() {
    if (!demoHistory) return;
    if (!history.length) {
      demoHistory.innerHTML = '<div class="p-empty">Пока пусто. Надиктуйте что-нибудь — расшифровки появятся здесь.</div>';
      return;
    }
    demoHistory.innerHTML = history.map(function (item) {
      return '<div class="p-history-item"><time>' + item.time + ' · GIGAAM V4</time><p>' + escapeHtml(item.text) + '</p></div>';
    }).join('');
  }

  function finishDemo(text) {
    if (!demo.busy) return;
    demo.busy = false;
    demo.run++;
    clearTimeout(demo.timer);
    clearInterval(demo.typeTimer);
    if (demoText) demoText.setAttribute('contenteditable', 'true');
    setText(decorate(text));
    setRecordPressed(false);
    demoWave && demoWave.classList.remove('is-recording');
    setDemoState('Готово · можно править', false);
    if (demoStamp) demoStamp.textContent = 'РАСПОЗНАНО · 0,8 С · МОЖНО ПРАВИТЬ';
    if (demoTime) { demoTime.hidden = true; demoTime.textContent = '0:00'; }
    history.unshift({ time: '11:24', text: text });
    history = history.slice(0, 6);
    renderHistory();
    showDemoToast('Готово. Фраза добавлена в историю.');
  }

  function typeDemo(text) {
    if (!demoText) return;
    demoText.setAttribute('contenteditable', 'false');
    demoText.textContent = '';
    var i = 0;
    var step = 2;
    demo.typeTimer = setInterval(function () {
      i = Math.min(text.length, i + step);
      demoText.textContent = text.slice(0, i);
      if (i >= text.length) {
        clearInterval(demo.typeTimer);
        finishDemo(text);
      }
    }, 17);
  }

  function startDemo() {
    if (!demoText) return;
    if (demo.busy) {
      var full = phrases[demo.index].text;
      finishDemo(full);
      return;
    }
    demo.busy = true;
    demo.run++;
    var run = demo.run;
    demo.index = demo.index || 0;
    var phrase = phrases[demo.index];
    setText('');
    setRecordPressed(true);
    demoWave && demoWave.classList.add('is-recording');
    setDemoState('Слушаю…', true);
    if (demoStamp) demoStamp.textContent = 'СЛУШАЮ · ГОВОРИТЕ';
    if (demoTime) { demoTime.hidden = false; demoTime.textContent = '0:00'; }
    demo.started = Date.now();
    clearInterval(demo.timer);
    demo.timer = setInterval(function () {
      if (!demo.busy) return;
      var s = Math.floor((Date.now() - demo.started) / 1000);
      if (demoTime) demoTime.textContent = '0:' + String(s).padStart(2, '0');
    }, 250);
    setTimeout(function () {
      if (!demo.busy || demo.run !== run) return;
      clearInterval(demo.timer);
      setDemoState('Распознаю…', true);
      if (demoStamp) demoStamp.textContent = 'РАСПОЗНАЮ · GIGAAM';
      typeDemo(phrase.text);
    }, reduceMotion ? 200 : 1200);
  }

  if (demoRecord) {
    demoRecord.addEventListener('click', startDemo);
    demoRecord.addEventListener('keydown', function (e) {
      if (e.key === 'Enter' || e.key === ' ') { e.preventDefault(); startDemo(); }
    });
  }

  $$('[data-demo-copy]').forEach(function (btn) {
    btn.addEventListener('click', function () {
      var text = currentPlain();
      if (!text) { showDemoToast('Сначала надиктуйте текст.'); return; }
      copyText(text).then(function () {
        showDemoToast('Скопировано.');
        btn.textContent = 'Готово';
        setTimeout(function () { btn.textContent = 'Скопировать'; }, 1400);
      }).catch(function () { showDemoToast('Не удалось скопировать — выделите текст вручную.'); });
    });
  });

  var demoClear = $('[data-demo-clear]');
  if (demoClear) {
    demoClear.addEventListener('click', function () {
      demo.busy = false;
      demo.run++;
      clearTimeout(demo.timer);
      clearInterval(demo.typeTimer);
      setText('');
      demoWave && demoWave.classList.remove('is-recording');
      setRecordPressed(false);
      setDemoState('Очищено · можно диктовать', false);
      if (demoStamp) demoStamp.textContent = 'НАЖМИТЕ МИКРОФОН · И ГОВОРИТЕ';
      if (demoTime) { demoTime.hidden = true; demoTime.textContent = '0:00'; }
      if (demoText) demoText.setAttribute('contenteditable', 'true');
      showDemoToast('Поле очищено.');
    });
  }

  $$('[data-demo-tab]').forEach(function (tab) {
    tab.addEventListener('click', function () {
      var name = tab.getAttribute('data-demo-tab');
      $$('[data-demo-tab]').forEach(function (t) {
        t.setAttribute('aria-selected', String(t === tab));
      });
      $$('[data-demo-panel]').forEach(function (panel) {
        panel.hidden = panel.getAttribute('data-demo-panel') !== name;
      });
    });
  });

  $$('[data-phrase]').forEach(function (btn) {
    btn.addEventListener('click', function () {
      demo.index = Number(btn.getAttribute('data-phrase')) || 0;
      $$('[data-phrase]').forEach(function (b) {
        var active = b === btn;
        b.classList.toggle('is-active', active);
        b.setAttribute('aria-pressed', String(active));
      });
      var preview = $('[data-phrase-preview]');
      if (preview) preview.textContent = phrases[demo.index].short;
      if (demo.busy) {
        demo.busy = false;
        demo.run++;
        clearTimeout(demo.timer);
        clearInterval(demo.typeTimer);
        setRecordPressed(false);
        demoWave && demoWave.classList.remove('is-recording');
        if (demoText) demoText.setAttribute('contenteditable', 'true');
        setDemoState('Выбрана новая фраза', false);
        if (demoStamp) demoStamp.textContent = 'НАЖМИТЕ МИКРОФОН · И ГОВОРИТЕ';
      }
    });
  });

  var phoneTheme = $('[data-phone-theme]');
  if (phoneTheme && demoPhone) {
    phoneTheme.addEventListener('click', function () {
      var light = demoPhone.classList.toggle('is-light');
      phoneTheme.setAttribute('aria-pressed', String(light));
      showDemoToast(light ? 'Светлая тема — как в настройках.' : 'Тёмная тема — как в настройках.');
    });
  }

  var kbPhone = $('.chat-phone');
  var kbInput = $('[data-chat-input]');
  var kbRecord = $('[data-kb-record]');
  var kbLabel = $('[data-kb-label]');
  var kbWave = $('[data-kb-wave]');
  var kbSend = $('[data-chat-send]');
  var kbDelete = $('[data-kb-delete]');
  var kbBody = $('[data-chat-body]');
  var kbToast = $('[data-kb-toast]');
  var kbLast = $('[data-kb-last]');
  var kbText = 'Скину финальный макет до обеда, хорошо?';
  var kbBusy = false;
  var kbTypeTimer = null;

  function showKbToast(message) {
    if (!kbToast) return;
    kbToast.textContent = message;
    kbToast.classList.add('show');
    clearTimeout(showKbToast.t);
    showKbToast.t = setTimeout(function () { kbToast.classList.remove('show'); }, 1800);
  }

  function setKbInput(text) {
    if (!kbInput) return;
    kbInput.textContent = text || 'Нажмите микрофон ниже…';
    kbInput.classList.toggle('has-text', !!text);
    if (kbSend) kbSend.classList.toggle('is-ready', !!text);
  }

  function finishKb() {
    if (!kbRecord) return;
    kbBusy = false;
    clearInterval(kbTypeTimer);
    kbRecord.setAttribute('aria-pressed', 'false');
    if (kbLabel) kbLabel.textContent = 'Начать запись';
    kbWave && kbWave.classList.remove('is-recording');
    setKbInput(kbText);
    if (kbLast) kbLast.textContent = kbText;
    showKbToast('Текст вставлен в поле. Нажмите ➤.');
  }

  if (kbRecord) {
    kbRecord.addEventListener('click', function () {
      if (kbBusy) { finishKb(); return; }
      kbBusy = true;
      kbRecord.setAttribute('aria-pressed', 'true');
      if (kbLabel) kbLabel.textContent = 'Говорите…';
      kbWave && kbWave.classList.add('is-recording');
      setKbInput('');
      var i = 0;
      kbTypeTimer = setInterval(function () {
        i = Math.min(kbText.length, i + 2);
        setKbInput(kbText.slice(0, i));
        if (i >= kbText.length) finishKb();
      }, 18);
    });
  }

  if (kbSend) {
    kbSend.addEventListener('click', function () {
      var text = kbInput && kbInput.classList.contains('has-text') ? kbInput.textContent.trim() : '';
      if (!text) { showKbToast('Сначала надиктуйте текст.'); return; }
      var bubble = document.createElement('div');
      bubble.className = 'bubble out';
      bubble.textContent = text;
      if (kbBody) kbBody.appendChild(bubble);
      setKbInput('');
      showKbToast('Отправлено в чат.');
    });
  }

  if (kbDelete) {
    kbDelete.addEventListener('click', function () {
      if (!kbInput || !kbInput.classList.contains('has-text')) { showKbToast('Поле уже пустое.'); return; }
      var words = kbInput.textContent.trim().split(/\s+/);
      words.pop();
      setKbInput(words.join(' '));
    });
  }

  var kbLayout = $('[data-kb-layout]');
  if (kbLayout) {
    kbLayout.addEventListener('click', function () {
      showKbToast('В приложении вернёт обычную клавиатуру.');
    });
  }

  var correctToggle = $('[data-correct-toggle]');
  var correctRoot = $('[data-correct-root]');
  if (correctToggle && correctRoot) {
    correctToggle.addEventListener('click', function () {
      var on = correctToggle.getAttribute('aria-pressed') === 'true';
      correctToggle.setAttribute('aria-pressed', String(!on));
      var label = $('[data-correct-label]');
      if (label) label.textContent = !on ? 'Оформление включено' : 'Показать, как слышит модель';
      $$('.ex-card', correctRoot).forEach(function (card) {
        card.classList.toggle('is-raw', on);
      });
    });
  }

  var diag = $('[data-diag]');
  if (diag) {
    var diagBtn = $('[data-diag-run]', diag);
    var diagLevel = $('[data-diag-level]', diag);
    var diagDb = $('[data-diag-db]', diag);
    var diagResult = $('[data-diag-result]', diag);
    diagBtn.addEventListener('click', function () {
      if (diagBtn.classList.contains('is-running')) return;
      diagBtn.classList.add('is-running');
      diagBtn.innerHTML = '<span class="live-dot"></span>Слушаю 3 секунды…';
      diagLevel.classList.add('is-on');
      diagResult.hidden = true;
      var started = Date.now();
      var tick = setInterval(function () {
        var db = -18 - Math.round(Math.random() * 22);
        if (diagDb) diagDb.textContent = db + ' дБ';
        if (Date.now() - started > 3000) {
          clearInterval(tick);
          diagLevel.classList.remove('is-on');
          if (diagDb) diagDb.textContent = '−32 дБ';
          diagResult.hidden = false;
          diagBtn.classList.remove('is-running');
          diagBtn.innerHTML = '<span class="live-dot"></span>Проверить ещё раз';
        }
      }, 120);
    });
  }

  var historyClear = $('[data-demo-history-clear]');
  if (historyClear) {
    historyClear.addEventListener('click', function () {
      history = [];
      renderHistory();
      showDemoToast('История очищена.');
    });
  }
})();
