// Lo ejecuta MainActivity cada pocos segundos. Es idempotente y devuelve un texto de estado (para el panel de diagnóstico).
// 1) Expande "All Devices" en el árbol de la izquierda.
// 2) Selecciona las primeras WANTED cámaras (un clic por ejecución).
// 3) Silencia los videos y deja la grilla ocupando toda la pantalla.
//    No usa requestFullscreen (exige un gesto real y el WebView del TV lo rechaza): oculta el resto de la página
//    y escala la grilla con CSS al tamaño del viewport.
(function () {
  var WANTED = 2;                                  // >>> AJUSTAR: cuántas cámaras abrir
  var CAM_RE = /c[aá]mara|camera|\bcam\b/i;        // nombres que cuentan como cámara
  var ALL_RE = /all devices|todos los dispositivos/i;
  var STYLE_ID = 'camfs-style';

  function setFull(on) {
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
    // La grilla es de 2 columnas; solo se muestran las filas con cámaras, centradas y sin deformar el video.
    var gridRows = Math.ceil(Math.min(WANTED, 4) / 2);
    var visH = h * gridRows / 2;
    var s = Math.min(window.innerWidth / w, window.innerHeight / visH);
    var tx = (window.innerWidth - w * s) / 2, ty = (window.innerHeight - visH * s) / 2;
    box.style.setProperty('transform', 'translate(' + tx + 'px,' + ty + 'px) scale(' + s + ')', 'important');
    box.style.setProperty('clip-path', 'inset(0 0 ' + (100 - 100 * gridRows / 2) + '% 0)', 'important');
    return true;
  }

  window.__camToggleFs = function () {
    window.__camFsOff = !window.__camFsOff;
    setFull(!window.__camFsOff);
  };

  var rows = Array.prototype.slice.call(
    document.querySelectorAll('.ant-tree-list-holder-inner .ant-tree-treenode'));
  if (!rows.length) {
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

  if (Object.keys(picked).length < WANTED) {
    if (head.className.indexOf('switcher-close') !== -1) {
      var sw = head.querySelector('.ant-tree-switcher');
      if (sw) sw.click();
      return 'expandiendo ' + name(head);
    }
    var kids = [];
    for (var k = headIdx + 1; k < rows.length && !isRoom(rows[k]); k++) kids.push(rows[k]);
    if (!kids.length) return 'All Devices sin hijos';
    var cams = kids.filter(function (r) { return CAM_RE.test(name(r)); });
    if (cams.length < WANTED) cams = kids;
    cams = cams.slice(0, WANTED);
    for (var c = 0; c < cams.length; c++) {
      var n = name(cams[c]);
      if (picked[n]) continue;
      // El alta del video está en el onClick del hijo de .ant-tree-title, no en el wrapper.
      var w = cams[c].querySelector('.ant-tree-title > *') || cams[c].querySelector('.ant-tree-node-content-wrapper');
      if (w) { w.click(); picked[n] = 1; }
      return 'abriendo ' + n;
    }
    return 'sin camaras';
  }

  var videos = Array.prototype.slice.call(document.querySelectorAll('video'));
  videos.forEach(function (v) {
    v.muted = true; // sin audio de cámaras: no le roba el foco de audio a Spotify
    if (v.paused && v.srcObject) v.play().catch(function () {});
  });
  var playing = videos.filter(function (v) { return v.videoWidth > 0; }).length;
  var status = 'videos ' + playing + '/' + videos.length;

  // Esperar a que conecten (con tope por si alguna cámara no responde).
  window.__camWait = (window.__camWait || 0) + 1;
  if (!window.__camFsOff && (playing >= WANTED || window.__camWait >= 8)) {
    status += setFull(true) ? ' fs' : ' fs-fallo';
  }
  return status;
})()
