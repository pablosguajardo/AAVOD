// Sonda de diagnostico (solo modo desarrollador, solo WebView del telefono). Registra; UNICA modificacion: el experimento CLOSE_IDLE
// (mas abajo) cierra sesiones EME que Netflix creo y no uso, para ver si asi no se agota el tope de sesiones DRM del sistema.
// Salida: console.log "AAVOD net ..." -> logcat (tag chromium). Se inyecta al inicio del documento en netflix.com.
(function () {
  if (window.__aavodNet) return;
  window.__aavodNet = true;
  var L = function (m) { console.log('AAVOD net ' + m); };
  var cut = function (s, n) { s = String(s); return s.length > n ? s.slice(0, n) + '...' : s; };

  // 1) Configuraciones EME que pide Netflix y si se aceptan.
  var rmksa = navigator.requestMediaKeySystemAccess;
  if (rmksa) {
    navigator.requestMediaKeySystemAccess = function (ks, cfgs) {
      var desc = '';
      try {
        desc = JSON.stringify((cfgs || []).map(function (c) {
          return {
            v: (c.videoCapabilities || []).map(function (x) { return (x.robustness || '-') + '|' + String(x.contentType).split('"')[1]; }).slice(0, 3),
            a: (c.audioCapabilities || []).map(function (x) { return x.robustness || '-'; }).slice(0, 2),
            pst: c.persistentState, did: c.distinctiveIdentifier, st: c.sessionTypes,
          };
        }));
      } catch (e) { desc = 'no-json'; }
      var p = rmksa.apply(this, arguments);
      p.then(function () { L('rmksa OK ' + ks + ' ' + cut(desc, 300)); }, function (e) { L('rmksa NO ' + ks + ' ' + (e && e.name) + ' ' + cut(desc, 300)); });
      return p;
    };
  }

  // 2) Sesiones EME creadas (la ráfaga que agota el DRM del sistema).
  // EXPERIMENTO CLOSE_IDLE: HIPOTESIS (no verificada) = Netflix deja ~17 sesiones abiertas hasta descargar la pagina y agota el tope.
  // Si true, una sesion sin generateRequest a los IDLE_MS se cierra. Poner false para solo registrar.
  var CLOSE_IDLE = true, IDLE_MS = 3000;
  var count = 0, open = [];
  if (window.MediaKeys && MediaKeys.prototype.createSession) {
    var cs = MediaKeys.prototype.createSession;
    MediaKeys.prototype.createSession = function () {
      var s = cs.apply(this, arguments);
      var rec = { n: ++count, used: false };
      open.push(rec);
      L('createSession #' + rec.n + ' type=' + (arguments[0] || 'temporary') + ' abiertas=' + open.length);
      var gr = s.generateRequest;
      s.generateRequest = function () { rec.used = true; L('generateRequest #' + rec.n); return gr.apply(this, arguments); };
      var cl = s.close;
      s.close = function () {
        open = open.filter(function (r) { return r !== rec; });
        L('close #' + rec.n + ' abiertas=' + open.length);
        return cl.apply(this, arguments);
      };
      if (CLOSE_IDLE) {
        setTimeout(function () {
          if (!rec.used && open.indexOf(rec) >= 0) { L('auto-close idle #' + rec.n); s.close().catch(function () {}); }
        }, IDLE_MS);
      }
      return s;
    };
  }
  if (window.MediaKeySystemAccess && MediaKeySystemAccess.prototype.createMediaKeys) {
    var cmk = MediaKeySystemAccess.prototype.createMediaKeys;
    MediaKeySystemAccess.prototype.createMediaKeys = function () {
      var p = cmk.apply(this, arguments);
      p.then(function () { L('createMediaKeys OK'); }, function (e) { L('createMediaKeys NO ' + (e && e.name) + ' ' + cut(e && e.message, 120)); });
      return p;
    };
  }

  // 3) Respuestas de las rutas de reproduccion, solo en /watch (en /browse el bloqueo responde un 403 falso).
  var isPlay = function (u) { return /\/(msl\/playapi|nq\/msl_v1)/.test(u) && location.pathname.indexOf('/watch') === 0; };
  var of = window.fetch;
  if (of) {
    window.fetch = function (input) {
      var u = (typeof input === 'string' ? input : input && input.url) || '';
      var p = of.apply(this, arguments);
      if (isPlay(u)) {
        p.then(function (r) {
          r.clone().text().then(function (t) { L('fetch ' + r.status + ' ' + cut(u, 90) + ' len=' + t.length + ' body=' + cut(t, 160)); }, function () {});
        }, function (e) { L('fetch ERR ' + cut(u, 90) + ' ' + e); });
      }
      return p;
    };
  }
  var xo = XMLHttpRequest.prototype.open;
  XMLHttpRequest.prototype.open = function (m, u) {
    this.__aavodUrl = String(u);
    return xo.apply(this, arguments);
  };
  var xs = XMLHttpRequest.prototype.send;
  XMLHttpRequest.prototype.send = function () {
    var x = this;
    if (isPlay(x.__aavodUrl || '')) {
      x.addEventListener('loadend', function () {
        var body = '';
        try { body = typeof x.response === 'string' ? x.response : '[' + (x.response && x.response.byteLength) + ' bytes]'; } catch (e) { body = '?'; }
        L('xhr ' + x.status + ' ' + cut(x.__aavodUrl, 90) + ' body=' + cut(body, 160));
      });
    }
    return xs.apply(this, arguments);
  };
  L('probe activa en ' + location.pathname);
})();
