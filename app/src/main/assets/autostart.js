// Se ejecuta cada pocos segundos (lo dispara MainActivity). Es idempotente y devuelve
// "x,y,anchoViewport" cuando hay que tocar el botón de pantalla completa, o null.
// 1) Expande "All Devices" en el árbol de la izquierda.
// 2) Selecciona las primeras WANTED cámaras (un clic por ejecución).
// 3) Cuando hay video, silencia y pide tocar el botón de pantalla completa de la página.
//    (requestFullscreen exige un toque real; lo hace MainActivity con un MotionEvent).
(function () {
  var WANTED = 2;                                  // >>> AJUSTAR: cuántas cámaras abrir
  var CAM_RE = /c[aá]mara|camera|\bcam\b/i;        // nombres que cuentan como cámara
  var ALL_RE = /all devices|todos los dispositivos/i;

  var rows = Array.prototype.slice.call(
    document.querySelectorAll('.ant-tree-list-holder-inner .ant-tree-treenode'));
  if (!rows.length) return null;

  function isRoom(r) { return !!r.querySelector('[class*="roomTitle"]'); }
  function name(r) { return (r.innerText || '').trim(); }

  var headIdx = 0;
  for (var i = 0; i < rows.length; i++) {
    if (isRoom(rows[i]) && ALL_RE.test(name(rows[i]))) { headIdx = i; break; }
  }
  var head = rows[headIdx];
  var picked = window.__camPicked = window.__camPicked || {};
  var pickedCount = Object.keys(picked).length;

  if (pickedCount < WANTED) {
    if (head.className.indexOf('switcher-close') !== -1) {
      var sw = head.querySelector('.ant-tree-switcher');
      if (sw) { console.log('[camaras] expandiendo ' + name(head)); sw.click(); }
      return null;
    }
    var kids = [];
    for (var k = headIdx + 1; k < rows.length && !isRoom(rows[k]); k++) kids.push(rows[k]);
    if (!kids.length) return null;
    var cams = kids.filter(function (r) { return CAM_RE.test(name(r)); });
    if (cams.length < WANTED) cams = kids;
    cams = cams.slice(0, WANTED);
    for (var c = 0; c < cams.length; c++) {
      var n = name(cams[c]);
      if (picked[n]) continue;
      var w = cams[c].querySelector('.ant-tree-node-content-wrapper');
      if (w) { console.log('[camaras] abriendo ' + n); w.click(); picked[n] = 1; }
      return null;
    }
    return null;
  }

  var videos = Array.prototype.slice.call(document.querySelectorAll('video'));
  videos.forEach(function (v) {
    v.muted = true; // sin audio de cámaras: no le roba el foco de audio a Spotify
    if (v.paused && v.srcObject) v.play().catch(function () {});
  });

  if (document.fullscreenElement) return null;

  // Esperar a que conecten los videos (con tope por si alguna cámara no responde).
  window.__camWait = (window.__camWait || 0) + 1;
  var playing = videos.filter(function (v) { return v.videoWidth > 0; }).length;
  if (playing < WANTED && window.__camWait < 8) return null;

  var btn = document.querySelector('[class*="gridFulScreen_gridFulScreen-box"]');
  if (!btn) return null;
  var r = btn.getBoundingClientRect();
  if (!r.width || !r.height) return null;
  return (r.left + r.width / 2) + ',' + (r.top + r.height / 2) + ',' + window.innerWidth;
})()
