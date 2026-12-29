package ar.com.psg.video

private const val MAIN_VIDEO_JS =
    "(()=>{const a=[...document.querySelectorAll('video')];" +
        "if(/(^|\\.)redbull\\.(tv|com)\$/.test(location.hostname)){const w=r=>{for(const e of r.querySelectorAll('*')){" +
        "if(e.shadowRoot){a.push(...e.shadowRoot.querySelectorAll('video'));w(e.shadowRoot)}}};w(document)}" +
        "const vis=v=>{const r=v.getBoundingClientRect();" +
        "return Math.max(0,Math.min(r.right,innerWidth)-Math.max(r.left,0))*Math.max(0,Math.min(r.bottom,innerHeight)-Math.max(r.top,0))};" +
        "const best=a.map(v=>({v,k:vis(v)})).sort((x,y)=>y.k-x.k)[0];" +
        "return a.find(v=>!v.paused&&!v.ended&&vis(v)>0)||(best&&best.k>0?best.v:null)||" +
        "a.sort((x,y)=>y.clientWidth*y.clientHeight-x.clientWidth*x.clientHeight)[0]||null})()"

private const val QUALITY_JS =
    "(()=>{const p=document.getElementById('movie_player');if(!p||!p.setPlaybackQualityRange)return;const q=yta.quality();" +
        "if(q==='auto')p.setPlaybackQualityRange('tiny','highres');else p.setPlaybackQualityRange(q,q)})()"
internal const val JS_APPLY_QUALITY = "if(/(^|\\.)youtube\\.com\$/.test(location.hostname))$QUALITY_JS"

internal const val PAGE_JS =
    "(()=>{if(window.__yta)return;window.__yta=1;" +
        "const P=Document.prototype,H=Object.getOwnPropertyDescriptor(P,'hidden').get," +
        "V=Object.getOwnPropertyDescriptor(P,'visibilityState').get;" +
        "Object.defineProperty(document,'hidden',{get(){return yta.flag('background')?false:H.call(this)}});" +
        "Object.defineProperty(document,'visibilityState',{get(){return yta.flag('background')?'visible':V.call(this)}});" +
        "window.addEventListener('visibilitychange',e=>{if(yta.flag('background'))e.stopImmediatePropagation()},true);" +
        "const mv=()=>${MAIN_VIDEO_JS};" +
        "const meta=()=>{const m=navigator.mediaSession&&navigator.mediaSession.metadata;" +
        "const og=document.querySelector('meta[property=\"og:image\"]');" +
        "const t=(m&&m.title)||document.title||'';" +
        "const art=m&&m.artwork&&m.artwork.length?m.artwork[m.artwork.length-1].src:(og?og.content:'');" +
        "yta.meta(t,(m&&m.artist)||location.hostname.replace(/^www\\./,''),art)};" +
        "const yt=/(^|\\.)youtube\\.com\$/.test(location.hostname);" +
        "if(yt){const s=document.createElement('style');" +
        "s.textContent='ad-slot-renderer,ytm-promoted-sparkles-web-renderer,ytm-companion-ad-renderer," +
        "ytm-rich-item-renderer:has(ad-slot-renderer,ytm-promoted-sparkles-web-renderer){display:none!important}';" +
        "document.head.appendChild(s)}" +
        "if(/(^|\\.)pluto\\.tv\$/.test(location.hostname))document.addEventListener('click',e=>{" +
        "const r=e.target&&e.target.closest&&e.target.closest('[class*=epg_epgRow][data-index]');if(r)window.__plIdx=+r.dataset.index},true);" +
        "let pl=null,qid=null;setInterval(()=>{" +
        "const v=mv(),on=!!v&&!v.paused&&!v.ended;" +
        "if(v&&v.__ys!==v.currentSrc){v.__ys=v.currentSrc;v.__yu=0;v.__fl=0}" +
        "const fb=/(^|\\.)facebook\\.com\$/.test(location.hostname);" +
        "if(fb&&on&&!v.__fl){v.__fl=1;console.log('AAVOD fb state muted='+v.muted+' vol='+v.volume+' src='+(v.currentSrc||'').slice(0,30))}" +
        "const rb=/(^|\\.)redbull\\.(tv|com)\$/.test(location.hostname);" +
        "if(rb&&on&&!v.__fl){v.__fl=1;console.log('AAVOD rb state muted='+v.muted+' vol='+v.volume+' iframes='+document.querySelectorAll('iframe').length+' url='+location.pathname.slice(0,40))}" +
        "if(rb&&!window.__rbc){window.__rbc=1;document.addEventListener('click',e=>{const t=e.target;" +
        "console.log('AAVOD rb click '+(t&&t.tagName)+' sr='+!!(t&&t.shadowRoot)+' path='+JSON.stringify(e.composedPath().slice(0,5).map(n=>(n.tagName||'')+'.'+((n.className)+'').slice(0,30)))+' trusted='+e.isTrusted+' fs='+!!document.fullscreenElement);" +
        "if(!document.fullscreenElement&&e.composedPath().some(n=>/FULLSCREEN/i.test(n.tagName||''))){setTimeout(()=>{if(document.fullscreenElement)return;" +
        "const f=t.requestFullscreen||t.webkitRequestFullscreen;console.log('AAVOD rb fs fallback has='+!!f);" +
        "if(f){try{const r=f.call(t);if(r&&r.then)r.then(()=>console.log('AAVOD rb fs ok'),x=>console.log('AAVOD rb fs fail '+x))}" +
        "catch(x){console.log('AAVOD rb fs throw '+x)}}},400)}" +
        "},true)}" +
        "if(on&&/(^|\\.)tiktok\\.com\$/.test(location.hostname)){" +
        "if(!v.__tl){v.__tl=1;v.addEventListener('volumechange',()=>{if(v.muted||v.volume===0){v.muted=false;v.volume=1}})}" +
        "if(v.muted||v.volume===0){v.muted=false;v.volume=1}}" +
        "if(on&&(v.muted||v.volume===0)&&!v.__yu&&/(^|\\.)(pluto\\.tv|instagram\\.com|facebook\\.com|youtube\\.com|redbull\\.tv|redbull\\.com)\$/.test(location.hostname)){" +
        "v.__yu=1;v.muted=false;v.volume=1;" +
        "if(yt){const yp=document.getElementById('movie_player');if(yp&&yp.unMute)yp.unMute()}" +
        "if(fb)setTimeout(()=>console.log('AAVOD fb after muted='+v.muted+' vol='+v.volume),1500);" +
        "if(rb)setTimeout(()=>console.log('AAVOD rb after muted='+v.muted+' vol='+v.volume),1500)}" +
        "if(/(^|\\.)tiktok\\.com\$/.test(location.hostname)){const c=[...document.querySelectorAll('[class*=captcha i],[id*=captcha i]')]" +
        ".find(e=>e.getBoundingClientRect().width>100&&e.getBoundingClientRect().height>60);yta.captcha(!!c)}" +
        "if(on!==pl&&!location.pathname.endsWith('/assets/radio.html')){pl=on;yta.playing(on)}" +
        "if(yt){const p=document.getElementById('movie_player');" +
        "const vid=p&&p.getVideoData&&p.getVideoData().video_id;if(vid&&vid!==qid){qid=vid;$QUALITY_JS}" +
        "if(p&&p.classList.contains('ad-showing')){" +
        "if(v&&v.duration>0&&isFinite(v.duration)&&v.currentTime<v.duration-0.1)v.currentTime=v.duration;" +
        "document.querySelector('.ytp-skip-ad-button,.ytp-ad-skip-button,.ytp-ad-skip-button-modern')?.click()}}" +
        "if(v&&v.duration>0){if(on)meta();" +
        "yta.time(location.hostname,Math.floor(v.currentTime||0),isFinite(v.duration)?Math.floor(v.duration):0,v.playbackRate||1)}},500)})()"

internal const val JS_PLAY = "(v=>{if(v){v.__hold=false;v.play()}})(${MAIN_VIDEO_JS})"
internal const val JS_PAUSE =
    "(v=>{if(!v)return;if(/(^|\\.)pluto\\.tv\$/.test(location.hostname)){v.__hold=true;" +
        "if(!v.__hl){v.__hl=1;v.addEventListener('play',()=>{if(v.__hold)v.pause()})}}v.pause()})(${MAIN_VIDEO_JS})"
internal const val JS_TOGGLE =
    "(v=>{if(!v)return;" +
        "if(/(^|\\.)pluto\\.tv\$/.test(location.hostname)){" +
        "console.log('AAVOD pluto paused='+v.paused+' buttons='+JSON.stringify([...document.querySelectorAll('button,[role=button],a')]" +
        ".map(b=>(b.getAttribute('aria-label')||b.title||b.textContent||'').trim().slice(0,30)).filter(Boolean).slice(0,40)));" +
        "if(v.paused){v.__hold=false;v.play()}else{v.__hold=true;" +
        "if(!v.__hl){v.__hl=1;v.addEventListener('play',()=>{if(v.__hold)v.pause()})}v.pause()}" +
        "setTimeout(()=>console.log('AAVOD pluto after 800ms paused='+v.paused),800);return}" +
        "v.paused?v.play():v.pause()})(${MAIN_VIDEO_JS})"
internal fun jsPageScroll(dx: Int, dy: Int) =
    "(()=>{const fs=document.fullscreenElement||document.webkitFullscreenElement;" +
        "if(fs)(document.exitFullscreen||document.webkitExitFullscreen).call(document);" +
        "const s=document.scrollingElement,y0=s.scrollTop;window.scrollBy($dx,$dy);s.scrollTop=y0+($dy);" +
        "requestAnimationFrame(()=>{const y1=s.scrollTop;" +
        "if(y1===y0&&Math.abs($dy)>0){document.documentElement.style.setProperty('overflow-y','auto','important');" +
        "document.body.style.setProperty('overflow-y','auto','important');s.scrollTop=y0+($dy)}" +
        "const dk=document.querySelector('[class*=PersistentAlwaysOnPlayer_dock]');" +
        "if(dk){dk.style.transformOrigin='top right';dk.style.transition='transform .2s';dk.style.transform=s.scrollTop>20?'scale(0.35)':''}" +
        "console.log('AAVOD pscroll dy=$dy y0='+y0+' y1='+y1+' y2='+s.scrollTop+' mini='+!!dk)})})()"
// Arrastre vertical para apps web con contenedor de scroll propio: elige el elemento desplazable mas grande (dentro de Shadow DOM tambien)
// y lo mueve; si no hay ninguno, mueve la ventana. Deja traza "AAVOD innerscroll" solo cuando cambia de contenedor.
internal fun jsInnerScroll(dx: Int, dy: Int) =
    "(()=>{const de=document.documentElement,bd=document.body,se=document.scrollingElement||de;" +
        "const hid=e=>!e||getComputedStyle(e).overflowY==='hidden';" +
        "if(se.scrollHeight>innerHeight+4&&!hid(de)&&!hid(bd)){window.scrollBy($dx,$dy);return}" +
        "const sc=e=>{const s=getComputedStyle(e),o=s.overflowY;return(o==='auto'||o==='scroll'||o==='overlay')&&e.scrollHeight>e.clientHeight+4};" +
        "const all=[];const w=r=>{for(const e of r.querySelectorAll('*')){if(sc(e))all.push(e);if(e.shadowRoot)w(e.shadowRoot)}};w(document);" +
        "let t=window.__innerEl&&window.__innerEl.isConnected&&sc(window.__innerEl)&&window.__innerEl.getClientRects().length>0?window.__innerEl:null;" +
        "if(!t){t=all.sort((a,b)=>b.clientWidth*b.clientHeight-a.clientWidth*a.clientHeight)[0]||document.scrollingElement;window.__innerEl=t;" +
        "console.log('AAVOD innerscroll cands='+all.length+' pick='+(t&&t.tagName)+'.'+((t&&t.className)+'').slice(0,40)+' sh='+(t&&t.scrollHeight)+' ch='+(t&&t.clientHeight))}" +
        "if(t===document.scrollingElement)window.scrollBy($dx,$dy);else{t.scrollTop+=($dy);t.scrollLeft+=($dx)}})()"
internal fun jsClickAt(x: Int, y: Int) =
    "(()=>{const a=[...document.querySelectorAll('a[class*=ChannelRow_tileLink]')];" +
        "const r=a.map(e=>({e,b:e.getBoundingClientRect()}));" +
        "let hit=r.find(o=>$x>=o.b.left&&$x<=o.b.right&&$y>=o.b.top&&$y<=o.b.bottom);let t=hit&&hit.e;" +
        "if(!t){const row=document.elementsFromPoint($x,$y).map(e=>e.closest('[data-row-index]')).find(Boolean);" +
        "t=row&&(row.matches('a[class*=ChannelRow_tileLink]')?row:row.querySelector('a[class*=ChannelRow_tileLink]'))}" +
        "console.log('AAVOD click $x,$y tiles='+a.length+' hit='+!!t+' win='+innerWidth+'x'+innerHeight+" +
        "' first='+JSON.stringify(r.slice(0,3).map(o=>[o.b.left|0,o.b.top|0,o.b.width|0,o.b.height|0])));" +
        "if(t){t.click();return true}return false})()"
internal const val JS_CAPTCHA =
    "(()=>{const vis=e=>{const q=e.getBoundingClientRect();return q.width>10&&q.width<140&&q.height>10&&q.height<140&&q.bottom>0&&q.top<innerHeight};" +
        "const cand=[...document.querySelectorAll('[class*=captcha i] *,[id*=captcha i] *')]" +
        ".filter(e=>/drag|slider|slide|handle|knob|thumb/i.test(e.className+'')).filter(vis);" +
        "const h=cand.find(e=>/drag-icon|slider-?(btn|button|handle)|knob|thumb/i.test(e.className+''))||cand[0];" +
        "console.log('AAVOD captcha cands='+JSON.stringify(cand.slice(0,6).map(e=>e.tagName+'.'+(e.className+'').slice(0,40)))+' pick='+!!h);" +
        "if(!h)return null;const q=h.getBoundingClientRect();return[q.left+q.width/2,q.top+q.height/2]})()"
// Home de la app (home.html): siguiente/anterior marcan el mosaico siguiente/anterior (con vuelta al inicio/final) y "play" abre el marcado.
private const val HOME_TILES_JS = "[...document.querySelectorAll('a.tile')].filter(e=>e.offsetParent!==null)"
internal const val JS_HOME_OPEN =
    "(()=>{if(!location.pathname.endsWith('/assets/home.html'))return false;" +
        "const t=$HOME_TILES_JS;const s=t.find(e=>e.classList.contains('sel'));" +
        "console.log('AAVOD home open tiles='+t.length+' sel='+(s?s.href:'none'));" +
        "if(s){s.click();return true}if(t[0]){t[0].classList.add('sel');t[0].scrollIntoView({block:'nearest'})}return true})()"

private fun shortStepJs(d: Int, other: String) =
    "(()=>{if(location.pathname.endsWith('/assets/home.html')){" +
        "const t=$HOME_TILES_JS;" +
        "if(t.length){let i=t.findIndex(e=>e.classList.contains('sel'));t.forEach(e=>e.classList.remove('sel'));" +
        "i=i<0?(($d)>0?0:t.length-1):(i+($d)+t.length)%t.length;t[i].classList.add('sel');t[i].scrollIntoView({block:'nearest'});" +
        "console.log('AAVOD home sel '+i+' '+t[i].href)}return}" +
        "if(/(^|\\.)youtube\\.com\$/.test(location.hostname)){" +
        "const h=window.__ytaMS&&window.__ytaMS['${if (d > 0) "nexttrack" else "previoustrack"}'];" +
        "if(typeof h==='function'){console.log('AAVOD yt mediasession ${if (d > 0) "next" else "prev"}');" +
        "h({action:'${if (d > 0) "nexttrack" else "previoustrack"}'});return}" +
        "const yp=document.getElementById('movie_player'),fn=yp&&yp['${if (d > 0) "nextVideo" else "previousVideo"}'];" +
        "let pl=null,pi=-1;try{pl=yp&&yp.getPlaylist&&yp.getPlaylist();pi=yp&&yp.getPlaylistIndex?yp.getPlaylistIndex():-1}catch(e){}" +
        "const inList=/[?&]list=/.test(location.search)&&(!Array.isArray(pl)||pl.length===0||(${if (d > 0) "pi<pl.length-1" else "pi>0"}));" +
        "const nb=document.querySelector('${if (d > 0) ".ytp-next-button" else ".ytp-prev-button"}');" +
        "const nbOk=!!nb&&nb.getAttribute('aria-disabled')!=='true'&&${if (d > 0) "/list=/.test(nb.href||'')" else "!/volver|replay|again/i.test(nb.getAttribute('aria-label')||'')"};" +
        "console.log('AAVOD yt btn found='+!!nb+' ok='+nbOk+' href='+((nb&&nb.href)||'').slice(0,80)+' label='+((nb&&nb.getAttribute('aria-label'))||'').slice(0,30)+' before='+location.search.slice(0,60));" +
        "if(nbOk){nb.click();setTimeout(()=>console.log('AAVOD yt after='+location.pathname+location.search.slice(0,60)),1500);return}" +
        "if(typeof fn==='function'&&(inList||${d > 0})){console.log('AAVOD yt playerapi d=$d pi='+pi+' len='+(Array.isArray(pl)?pl.length:'-'));fn.call(yp);return}" +
        "console.log('AAVOD yt nolist d=$d player='+!!yp+' fn='+typeof fn+' pi='+pi+' len='+(Array.isArray(pl)?pl.length:'-')+' search='+location.search.slice(0,40))}" +
        "if(/(^|\\.)pluto\\.tv\$/.test(location.hostname)){" +
        "const rows=[...document.querySelectorAll('[class*=epg_epgRow][data-index]')].map(r=>({r,k:+r.dataset.index})).sort((a,b)=>a.k-b.k);" +
        "let cur=window.__plIdx;" +
        "if(cur==null){const m=rows.find(o=>o.r.querySelector('[aria-current],[aria-selected=true],[class*=active i],[class*=selected i],[class*=current i],[class*=playing i]'));cur=m?m.k:null}" +
        "const want=cur==null?null:cur+($d);" +
        "const n=want==null?null:(rows.find(o=>o.k===want)||(($d>0?rows.find(o=>o.k>cur):[...rows].reverse().find(o=>o.k<cur))||null));" +
        "console.log('AAVOD plutostep rows='+rows.length+' cur='+cur+' next='+(n?n.k:'none')+' first='+(rows[0]?rows[0].k:'-')+' last='+(rows.length?rows[rows.length-1].k:'-'));" +
        "const a=n&&(n.r.querySelector('a[class*=ChannelRow_tileLink][data-col-index=\"0\"]')||n.r.querySelector('a[class*=ChannelRow_tileLink]'));" +
        "if(!a){$other;return}window.__plIdx=n.k;a.click();return}" +
        "if(/(^|\\.)twitch\\.tv\$/.test(location.hostname)){" +
        "const bad=/^\\/(directory|videos|settings|downloads|search|p|turbo|jobs|friends|subscriptions|wallet|inventory|drops|u|login|signup|store|prime|messages|moderator|dashboard|team|clip|about|legal)\$/i;" +
        "const ok=p=>/^\\/[A-Za-z0-9_]+\$/.test(p)&&!bad.test(p);" +
        "const side=[...document.querySelectorAll('nav a[href],aside a[href],[class*=side-nav] a[href],[data-a-target*=side-nav] a[href]')].map(a=>a.pathname).filter(ok);" +
        "const all=[...document.querySelectorAll('a[href]')].map(a=>a.pathname).filter(ok);" +
        "const h=[...new Set(side.length?side:all)];" +
        "console.log('AAVOD twitch channels='+h.length+' side='+side.length+' all='+all.length+' sample='+JSON.stringify(h.slice(0,5))+' now='+location.pathname);if(!h.length){$other;return}" +
        "const i=h.indexOf(location.pathname);location.assign(h[((i<0?${if (d > 0) -1 else 0}:i)+($d)+h.length)%h.length]);return}" +
        "if(!/(tiktok|instagram|facebook)\\.com/.test(location.hostname)){$other;return}" +
        "const k=${if (d > 0) "'ArrowDown'" else "'ArrowUp'"},c=${if (d > 0) 40 else 38};" +
        "const v0=$MAIN_VIDEO_JS,s0=v0&&v0.currentSrc;" +
        "['keydown','keyup'].forEach(t=>{const e=new KeyboardEvent(t,{key:k,code:k,keyCode:c,which:c,bubbles:true,cancelable:true});" +
        "(document.activeElement||document.body).dispatchEvent(e)});" +
        "setTimeout(()=>{const v1=$MAIN_VIDEO_JS;const moved=v1!==v0||(v1&&v1.currentSrc!==s0);" +
        "console.log('AAVOD step d=$d moved='+moved);if(moved||!v1)return;" +
        "let e=v1.parentElement;while(e&&e!==document.body){const o=getComputedStyle(e).overflowY;" +
        "if((o==='auto'||o==='scroll')&&e.scrollHeight>e.clientHeight+5)break;e=e.parentElement}" +
        "const t=e&&e!==document.body?e:document.scrollingElement;" +
        "t.scrollBy({top:$d*Math.max(t.clientHeight,innerHeight*0.9),behavior:'smooth'})},600)})()"
// "Anterior" sin logica propia del sitio = boton atras de la pantalla (history.back). Pluto, Twitch, TikTok, Instagram y Facebook
// conservan su fallback de siempre: reiniciar el video.
internal val JS_RESTART = shortStepJs(
    -1,
    "(()=>{if(/(pluto\\.tv|twitch\\.tv|tiktok\\.com|instagram\\.com|facebook\\.com)\$/.test(location.hostname)){" +
        "(v=>v&&(v.currentTime=0))($MAIN_VIDEO_JS)}" +
        "else if(/(^|\\.)youtube\\.com\$/.test(location.hostname)&&history.length<=1){location.assign('https://m.youtube.com/')}" +
        "else{history.back()}})()",
)
internal fun jsSeekBy(seconds: Int) =
    "(v=>v&&(v.currentTime=Math.max(0,Math.min(v.duration||1e9,v.currentTime+($seconds)))))(${MAIN_VIDEO_JS})"
internal fun jsSeekTo(seconds: Double) =
    "(v=>{if(!v)return;if(!/(^|\\.)redbull\\.(tv|com)\$/.test(location.hostname)){v.currentTime=$seconds;return}" +
        "const o=[];let n=v;while(n&&o.length<6){n=n.getRootNode&&n.getRootNode().host;if(n)o.push(n)}" +
        "console.log('AAVOD rb seek skipped to=$seconds hosts='+JSON.stringify(o.map(h=>h.tagName)));" +
        "const h=o[0];if(h){const ks=[];for(const k in h){if(typeof h[k]==='function'&&/seek|time|position|scrub/i.test(k))ks.push(k)}" +
        "console.log('AAVOD rb host methods='+JSON.stringify(ks.slice(0,20))+' props='+JSON.stringify(Object.keys(h).filter(k=>/time|position|seek/i.test(k)).slice(0,20)))}})(${MAIN_VIDEO_JS})"
// Pide pantalla completa sobre el contenedor del video (genérico: no depende de botones de YouTube). Debe ejecutarse justo
// después de un toque real (gesto del usuario). Si el toque pausó el video, lo reanuda. Deja trazas "AAVOD fs ...".
internal val JS_FULLSCREEN =
    "(v=>{if(!v||document.fullscreenElement||document.webkitFullscreenElement)return;" +
        "const t=(v.closest&&v.closest('#movie_player,.html5-video-player'))||v.parentElement||v;" +
        "const f=t.requestFullscreen||t.webkitRequestFullscreen;" +
        "console.log('AAVOD fs request tag='+t.tagName+' has='+!!f);" +
        "if(f){try{const r=f.call(t);if(r&&r.then)r.then(()=>console.log('AAVOD fs ok'),e=>console.log('AAVOD fs fail '+e))}" +
        "catch(e){console.log('AAVOD fs throw '+e)}}" +
        "setTimeout(()=>{if(v.paused)v.play()},400)})(${MAIN_VIDEO_JS})"
internal const val JS_PREVIOUS = "0"
internal val JS_NEXT = shortStepJs(1, "0")
internal const val JS_GEOMETRY =
    "(()=>{const v=${MAIN_VIDEO_JS};if(!v)return{p:null,b:null,d:0,t:0};const b=v.getBoundingClientRect();" +
        "const r=e=>{const q=e.getBoundingClientRect();return[q.left,q.top,q.right,q.bottom]};" +
        "const vis=e=>{const q=e.getBoundingClientRect(),s=getComputedStyle(e);" +
        "return s.visibility==='visible'&&s.display!=='none'&&q.width>120&&q.height>0&&q.height<80&&q.width>q.height*6&&q.bottom>0&&q.top<innerHeight};" +
        "const yb=document.querySelector('.ytPlayerProgressBarDragContainer');" +
        "const sh=[];if(/(^|\\.)redbull\\.(tv|com)\$/.test(location.hostname)){const w=r=>{for(const e of r.querySelectorAll('*')){" +
        "if(e.shadowRoot){sh.push(...e.shadowRoot.querySelectorAll('input[type=range],[role=slider],progress,[class*=\"progress\" i],[class*=\"seek\" i],[class*=\"scrub\" i],[class*=\"slider\" i]'));w(e.shadowRoot)}}};w(document);" +
        "console.log('AAVOD rb bar cands='+JSON.stringify(sh.slice(0,8).map(e=>{const q=e.getBoundingClientRect();return e.tagName+'.'+(e.className+'').slice(0,30)+':'+Math.round(q.width)+'x'+Math.round(q.height)})))}" +
        "const cand=[...document.querySelectorAll('input[type=range],[role=slider],progress,[class*=\"progress\" i],[class*=\"seek\" i],[class*=\"scrub\" i]'),...sh]" +
        ".filter(vis).sort((x,y)=>y.getBoundingClientRect().width-x.getBoundingClientRect().width)[0];" +
        "const rbBar=(()=>{if(!/(^|\\.)redbull\\.(tv|com)\$/.test(location.hostname))return null;" +
        "const f=(r,s)=>{const x=r.querySelector(s);if(x)return x;for(const e of r.querySelectorAll('*')){if(e.shadowRoot){const y=f(e.shadowRoot,s);if(y)return y}}return null};" +
        "const sb=f(document,'[data-rbup-seek-bar]'),kn=f(document,'.seek-bar-handle__knob');if(!sb)return null;" +
        "const a=sb.getBoundingClientRect(),k=kn&&kn.getBoundingClientRect();" +
        "console.log('AAVOD rb seekbar '+Math.round(a.left)+','+Math.round(a.top)+' '+Math.round(a.width)+'x'+Math.round(a.height)+' knob='+(k?Math.round(k.left)+','+Math.round(k.top)+' '+Math.round(k.width)+'x'+Math.round(k.height):'-'));" +
        "if(a.width<100)return null;const cy=k&&k.width>0?k.top+k.height/2:a.top+a.height/2;return[a.left,cy-12,a.right,cy+12]})();" +
        "const bar=yb&&vis(yb)?yb:cand;" +
        "return{p:[b.left,b.top,b.right,b.bottom],b:rbBar||(bar?r(bar):null),d:isFinite(v.duration)?v.duration:0,t:v.currentTime}})()"
internal const val JS_ROWS =
    "(()=>{const s=document.scrollingElement;return{p:location.pathname,y:scrollY,m:s.scrollHeight-innerHeight,r:[]}})()"
