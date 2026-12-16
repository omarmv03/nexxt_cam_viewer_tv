// Se ejecuta cada 2 s (hasta 30 s) tras cargar cada página. Es idempotente.
// 1) Si no hay video, busca y toca el botón/enlace para abrir las cámaras (por texto visible).
// 2) Cuando hay videos, los acomoda a pantalla completa (1 = full, 2+ = en cuadrícula).
// Botón PLAY/PAUSA del control: alterna entre cuadrícula y "una cámara a la vez" (siguiente).
(function () {
  // >>> AJUSTAR: textos posibles del botón que abre las cámaras (minúsculas, parcial)
  var OPEN_TEXTS = ['abrir cámaras', 'abrir camaras', 'open cameras', 'ver cámaras',
                    'ver camaras', 'en vivo', 'live', 'cámaras', 'cameras'];

  function visible(el) {
    var r = el.getBoundingClientRect();
    var cs = getComputedStyle(el);
    return r.width > 0 && r.height > 0 && cs.visibility !== 'hidden' && cs.display !== 'none';
  }

  var videos = Array.prototype.filter.call(document.querySelectorAll('video'), function (v) {
    return v.readyState > 0 || v.srcObject || v.src;
  });

  // Paso 1: abrir cámaras
  if (videos.length === 0) {
    if (window.__camOpened && Date.now() - window.__camOpened < 8000) return; // dar tiempo a conectar
    var cands = document.querySelectorAll('button, a, [role="button"], li, div, span');
    for (var i = 0; i < cands.length; i++) {
      var el = cands[i];
      if (el.children.length > 3) continue;
      var t = (el.innerText || '').trim().toLowerCase();
      if (!t || t.length > 40 || !visible(el)) continue;
      for (var j = 0; j < OPEN_TEXTS.length; j++) {
        if (t.indexOf(OPEN_TEXTS[j]) !== -1) {
          console.log('[camaras] click en: ' + t);
          el.click();
          window.__camOpened = Date.now();
          return;
        }
      }
    }
    return;
  }

  // Paso 2: pantalla completa
  var mode = window.__camMode || 'grid';
  window.__camToggle = function () {
    window.__camMode = (window.__camMode === 'grid') ? 'single' : 'grid';
    window.__camIdx = ((window.__camIdx || 0) + 1) % videos.length;
    layout();
  };

  function layout() {
    var m = window.__camMode || 'grid', idx = window.__camIdx || 0, n = videos.length;
    document.body.style.background = '#000';
    videos.forEach(function (v, k) {
      var s = v.style;
      s.position = 'fixed'; s.zIndex = 2147483000; s.background = '#000';
      s.objectFit = 'contain'; s.top = '0'; s.height = '100vh';
      if (m === 'single' || n === 1) {
        s.display = (k === idx || n === 1) ? 'block' : 'none';
        s.left = '0'; s.width = '100vw';
      } else {
        s.display = 'block';
        s.width = (100 / n) + 'vw'; s.left = (k * 100 / n) + 'vw';
      }
      v.muted = true; // sin audio de cámaras: no le roba el foco de audio a Spotify
      if (v.paused) v.play().catch(function () {});
    });
  }
  window.__camMode = mode;
  layout();
})();
