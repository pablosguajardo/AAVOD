(() => {
  if (window.__ytaStart) return
  window.__ytaStart = 1
  const AD_FIELDS = ['adPlacements', 'adSlots', 'playerAds', 'adBreakHeartbeatParams']
  const clean = o => {
    if (o && typeof o === 'object' && !Array.isArray(o) && AD_FIELDS.some(k => k in o)) {
      for (const k of AD_FIELDS) delete o[k]
    }
  }
  const strip = o => {
    if (Array.isArray(o)) o.forEach(i => i && clean(i.playerResponse))
    else if (o && typeof o === 'object') { clean(o); clean(o.playerResponse) }
    return o
  }
  // Media Session (API estandar): guarda los handlers que el sitio registra (nexttrack/previoustrack) para que los botones
  // del volante los llamen, sin depender del DOM de YouTube. Si no hay handler (no hay lista), la app usa su comportamiento de siempre.
  console.log('AAVOD start loaded MediaSession=' + !!window.MediaSession + ' setActionHandler=' + !!(window.MediaSession && MediaSession.prototype.setActionHandler) + ' ' + location.href.slice(0, 60))
  if (window.MediaSession && MediaSession.prototype.setActionHandler) {
    window.__ytaMS = {}
    const setHandler = MediaSession.prototype.setActionHandler
    MediaSession.prototype.setActionHandler = function (action, handler) {
      window.__ytaMS[action] = handler
      console.log('AAVOD ms setActionHandler ' + action + ' ' + (typeof handler) + ' ' + location.pathname)
      return setHandler.apply(this, arguments)
    }
  }
  const parse = JSON.parse
  JSON.parse = function () { return strip(parse.apply(this, arguments)) }
  const json = Response.prototype.json
  Response.prototype.json = function () { return json.apply(this, arguments).then(strip) }
  let initial
  Object.defineProperty(window, 'ytInitialPlayerResponse', {
    configurable: true, get: () => initial, set: v => { initial = strip(v) },
  })
})()
