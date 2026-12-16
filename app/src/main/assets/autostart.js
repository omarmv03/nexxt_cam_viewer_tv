// Lo ejecuta MainActivity cada pocos segundos (con window.__camWanted = cantidad elegida en el menú).
// Es idempotente y devuelve un texto de estado (se ve en el panel de diagnóstico).
// 1) Expande "All Devices" en el árbol de la izquierda.
// 2) Elige el layout de la página (1, 4, 9 o 16 celdas) según la cantidad de cámaras.
// 3) Abre las cámaras (un clic por ejecución).
// 4) Silencia los videos y deja la grilla ocupando toda la pantalla.
//    No usa requestFullscreen (exige un gesto real y el WebView del TV lo rechaza): oculta el resto de la página
//    y escala la grilla con CSS al tamaño del viewport.
(function () {
  var WANTED = Math.max(1, Math.min(16, window.__camWanted || 2));
  var CAM_RE = /c[aá]mara|camera|\bcam\b/i;        // nombres que cuentan como cámara
  var ALL_RE = /all devices|todos los dispositivos/i;
  var STYLE_ID = 'camfs-style';

  // Layouts cuadrados de la página: 1x1, 2x2, 3x3 y 4x4.
  function layoutFor(n) { return n <= 1 ? 1 : n <= 4 ? 4 : n <= 9 ? 9 : 16; }

  function fire(el, types) {
    var r = el.getBoundingClientRect();
    types.forEach(function (t) {
      el.dispatchEvent(new MouseEvent(t, { bubbles: true, cancelable: true, view: window,
        clientX: r.left + r.width / 2, clientY: r.top + r.height / 2 }));
    });
  }

  // El selector de layout es un popover que aparece al pasar el mouse por el botón del pie.
  function ensureLayout(layout) {
    var st = window.__camLay = window.__camLay || { done: false, tries: 0 };
    if (st.done) return true;
    var items = Array.prototype.slice.call(
      document.querySelectorAll('.ant-popover-inner-content [class*="gridSwitch_grid-item"]'));
    var item = items.filter(function (e) { return e.innerText.trim() === String(layout); })[0];
    if (item) { item.click(); st.done = true; window.__camLayout = layout; return false; }
    if (++st.tries > 10) { st.done = true; window.__camLayout = 4; return true; }
    var btn = document.querySelector('[class*="footer_right"] > div');
    if (btn) {
      var r = btn.getBoundingClientRect();
      var t = document.elementFromPoint(r.left + r.width / 2, r.top + r.height / 2) || btn;
      fire(t, ['mouseover', 'mouseenter', 'mousemove']);
    }
    return false;
  }

  function setFull(on, count) {
    var box = document.querySelector('[class*="coreGrid_video-box"]');
    var st = document.getElementById(STYLE_ID);
    if (!on) {
      if (st) st.remove();
      if (box) { box.classList.remove('camfs-box'); box.style.cssText = ''; }
      return;
    }
    if (!box) return false;
    if (!st) {
      st = document.createElement('style');
      st.id = STYLE_ID;
      st.textContent =
        'html,body{background:#000!important;overflow:hidden!important}' +
        'body *{visibility:hidden!important}' +
        'body .camfs-box,body .camfs-box *{visibility:visible!important}' +
        '.camfs-box{position:fixed!important;left:0!important;top:0!important;margin:0!important;' +
        'transform-origin:0 0!important;z-index:2147483000!important;background:#000!important}';
      document.head.appendChild(st);
    }
    box.classList.add('camfs-box');
    var w = box.offsetWidth, h = box.offsetHeight;
    if (!w || !h) return false;
    // Solo se muestran las filas con cámaras, centradas y sin deformar el video.
    var d = Math.round(Math.sqrt(window.__camLayout || 4));
    var gridRows = Math.max(1, Math.min(d, Math.ceil(count / d)));
    var visH = h * gridRows / d;
    var s = Math.min(window.innerWidth / w, window.innerHeight / visH);
    var tx = (window.innerWidth - w * s) / 2, ty = (window.innerHeight - visH * s) / 2;
    box.style.setProperty('transform', 'translate(' + tx + 'px,' + ty + 'px) scale(' + s + ')', 'important');
    box.style.setProperty('clip-path', 'inset(0 0 ' + (100 - 100 * gridRows / d) + '% 0)', 'important');
    return true;
  }

  window.__camToggleFs = function () {
    window.__camFsOff = !window.__camFsOff;
    setFull(!window.__camFsOff, window.__camCount || WANTED);
  };

  var rows = Array.prototype.slice.call(
    document.querySelectorAll('.ant-tree-list-holder-inner .ant-tree-treenode'));
  if (!rows.length) {
    // Sesión vencida: la página volvió al login sin recargar. Soltar la pantalla completa para que se vea el QR
    // y reiniciar el estado para que, al volver a loguear, se abran las cámaras otra vez.
    if (/login/i.test(location.pathname)) {
      if (document.getElementById(STYLE_ID)) setFull(false);
      window.__camPicked = {}; window.__camLay = null; window.__camWait = 0; window.__camFsOff = false;
    }
    return document.getElementById(STYLE_ID) ? 'fs' : 'sin arbol (login?) ' + location.pathname;
  }

  function isRoom(r) { return !!r.querySelector('[class*="roomTitle"]'); }
  function name(r) { return (r.innerText || '').trim(); }

  var headIdx = 0;
  for (var i = 0; i < rows.length; i++) {
    if (isRoom(rows[i]) && ALL_RE.test(name(rows[i]))) { headIdx = i; break; }
  }
  var head = rows[headIdx];
  var picked = window.__camPicked = window.__camPicked || {};

  if (head.className.indexOf('switcher-close') !== -1 && !Object.keys(picked).length) {
    var sw = head.querySelector('.ant-tree-switcher');
    if (sw) sw.click();
    return 'expandiendo ' + name(head);
  }

  // Cámaras disponibles (primero las que parecen cámaras; si no hay ninguna, todos los dispositivos).
  var kids = [];
  for (var k = headIdx + 1; k < rows.length && !isRoom(rows[k]); k++) kids.push(rows[k]);
  if (!kids.length) return 'All Devices sin hijos';
  var cams = kids.filter(function (r) { return CAM_RE.test(name(r)); });
  if (!cams.length) cams = kids;
  cams = cams.slice(0, WANTED);
  var count = window.__camCount = cams.length;

  if (!ensureLayout(layoutFor(count))) return 'layout ' + layoutFor(count);

  if (Object.keys(picked).length < count) {
    for (var c = 0; c < cams.length; c++) {
      var n = name(cams[c]);
      if (picked[n]) continue;
      // El alta del video está en el onClick del hijo de .ant-tree-title, no en el wrapper.
      var w = cams[c].querySelector('.ant-tree-title > *') || cams[c].querySelector('.ant-tree-node-content-wrapper');
      if (w) { w.click(); picked[n] = 1; }
      return 'abriendo ' + n + ' (' + Object.keys(picked).length + '/' + count + ')';
    }
  }

  var videos = Array.prototype.slice.call(document.querySelectorAll('video'));
  videos.forEach(function (v) {
    v.muted = true; // sin audio de cámaras: no le roba el foco de audio a Spotify
    if (v.paused && v.srcObject) v.play().catch(function () {});
  });
  var playing = videos.filter(function (v) { return v.videoWidth > 0; }).length;
  var status = 'videos ' + playing + '/' + count;

  // Esperar a que conecten (con tope por si alguna cámara no responde).
  window.__camWait = (window.__camWait || 0) + 1;
  if (!window.__camFsOff && (playing >= count || window.__camWait >= 8)) {
    status += setFull(true, count) ? ' fs' : ' fs-fallo';
  }
  return status;
})()
