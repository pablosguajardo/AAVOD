# Netflix en AA Video on Demand: investigación DRM

Estado (2026-12-16): **Netflix no reproduce ningún título.** Al reproducir da `M7702-1003` y la sesión se mantiene.
Telefono: Samsung S25 Ultra SM-S938B. WebView: `com.google.android.webview` 159.0.8154.58.
Lo marcado como HIPOTESIS no está verificado. El resto se midió con los logs `AAVOD*`, la página "DRM Diag" y la demo de Shaka.

## Por qué existe el bloqueo en Offline.kt
Unos 5 s después de cargar `/browse`, la página pide sola `licensedmanifest`, `pbo_tokens` y `pbo_licenses`.
Sin el bloqueo aparece `M7121-1957-205064` y la siguiente navegación redirige a `/login`: se cierra la sesión.
Con el bloqueo (solo fuera de `/watch`) la sesión se mantiene. No arregla la reproducción.

## Qué se midió
- Sistema (`MediaDrm`): L1, HDCP máx 2.3, `hdcpLevel=Disconnected`, 30 sesiones máx. El log del HAL "Level 3 Build Info" engaña.
- WebView de la app: video solo `SW_SECURE_CRYPTO` (HW_SECURE_* y SW_SECURE_DECODE = NO con H264, HEVC, VP9 y AV1), audio `SW_SECURE_CRYPTO`,
  `minHdcpVersions=[]`, `getStatusForPolicy` = `output-restricted` de HDCP 1.0 a 2.3 (también con pantalla externa real).
- Chrome de Android (mismo teléfono): ofrece `HW_SECURE_*` para video.
- Chrome de escritorio: solo `SW_SECURE_CRYPTO`/`SW_SECURE_DECODE`, `minHdcpVersions ["1.0"]`, y Netflix **funciona**.
- La demo de Shaka **reproduce Widevine** dentro del WebView de la app.
- Conclusión: el nivel de robustez solo-software no explica el fallo, y el DRM del WebView funciona.
- Fallo de Netflix en el WebView: `OEMCrypto_Open failed: status = 31, session_count_ = 17` (`ERROR_DRM_RESOURCE_BUSY`,
  "Cannot create MediaCrypto Session"), antes de pedir licencia. `session_count_` siempre es 17, incluso con el proceso recién abierto.
  Con la app recién abierta `/browse` no da el error; aparece al reproducir. Sin cerrar la app aparecía ya en la 2.ª visita a `/browse`.
  No se sabe quién ocupa esas sesiones.

## Qué se probó y no funcionó (todo revertido)
- Client hints de escritorio, quitar `X-Requested-With`, cookies de terceros, bloquear autoplay por JS, navegar con `loadUrl` sin referer,
  alinear señales JS de escritorio, desactivar autoplay de avances en el perfil de Netflix.
- Conceder `PROTECTED_MEDIA_ID`: ya se concedía. Un host fuera de `DRM_HOSTS` recibe `widevine=null` (así se confundió una prueba con Shaka).
- Dejar libre `/watch`: sigue `M7702-1003`.
- Medir sesiones con `MediaDrm` propio: siempre 0 (solo mide la instancia propia). `dumpsys media.drm` no existe en este teléfono.
- Cambiar el proveedor de WebView: no es viable. `dumpsys webviewupdate` muestra un único proveedor válido y la app no puede elegir motor
  ni forzar niveles de robustez.
- GeckoView 152 (rama `feature/test-gecko`, no está en master): los previews se ven y se oyen y no hubo fallos de sesión DRM,
  pero al reproducir da `F7111-1957-205064` y luego `F7121-1957-205064`. El sufijo `1957-205064` es el mismo que en `M7121` del WebView.
  HIPOTESIS: el rechazo viene del servidor de Netflix y no del motor. Pendiente en esa rama: la consola de las páginas no llegó a logcat,
  así que no se leyó "Gecko: DRM Diag". GeckoView pesa ~250 MB, las versiones 156+ exigen compileSdk 37.1+, y Gradle no confía en el
  certificado de `maven.mozilla.org` en esa red (el AAR se bajó con curl a `~/.m2`).

## Herramientas de diagnóstico (solo con modo desarrollador: Ajustes > Version x7)
Mosaicos de `home.html`: "DRM Test" (soporte de Shaka), "Shaka Player" (reproducción Widevine) y "DRM Diag" (`assets/drm_diag.html`).
Sus hosts están en `DRM_HOSTS` (`PlayerScreen.kt`). Los logs `AAVODreq`, `AAVODnav`, `AAVODcookies` y `AAVODdrm` se dejaron a propósito.

## Aprendido con GeckoView y con la sonda (2026-12-16, rama develop)
- GeckoView 152 (rama aparte `feature/test-gecko`, no está en este código): ofrece SW_SECURE_DECODE y no tuvo fallos de sesión DRM, pero Netflix tampoco
  reproduce (F7111/F7121 con UA de Linux; 1044 con UA de Windows). Con un UA forzado de Windows la sesión se perdía al reabrir; con el UA propio persiste.
  Conclusión: SW_SECURE_DECODE y el motor no son la causa.
- Señales: el UA dice escritorio x86 pero el navegador reporta teléfono ARM táctil (`platform=Linux armv81`, `maxTouchPoints=5`, `pointerCoarse`);
  en el WebView además `userAgentData` dice `mobile=true`, `platform=Android`. HIPOTESIS (NO verificada): Netflix cruza esas señales con el UA.
- Sonda de solo lectura `assets/net_probe.js` (se inyecta solo con modo desarrollador, solo netflix.com, WebView del teléfono; logs `AAVOD net`):
  * Netflix prueba varias configuraciones EME por página; solo acepta `SW_SECURE_CRYPTO` (HW_SECURE_* y SW_SECURE_DECODE = NotSupportedError).
  * En /browse crea ~8 sesiones EME (`createSession`); 18 en total en la corrida.
  * En /watch el servidor respondió 200 a `licensedmanifest`, `pbo_tokens` y dos `pbo_licenses` (cuerpo MSL cifrado, no legible).
  * Esa corrida tuvo 0 fallos `OEMCrypto_Open`/`ResourceBusy` (antes fallaban con session_count_=17) y el reproductor mostró
    "prueba otro título" (1044 / E100) con la sesión intacta. Antes era M7702-1003. Se desconoce por qué ya no fallan las sesiones
    (HIPOTESIS: estaban ocupadas por otro proceso; o influye la sonda). 1044 también aparece cuando un título concreto no está disponible.

## Experimento CLOSE_IDLE (2026-12-16): hipótesis refutada
- Se probó cerrar desde `net_probe.js` las sesiones EME que Netflix crea y no usa (sin `generateRequest` a los 3 s), suponiendo que agotaban el tope.
- Resultado (una corrida con 2 títulos): 20 `createSession`, 18 con `generateRequest` (Netflix SÍ las usa), solo 2 auto-cierres, 7 fallos `OEMCrypto_Open`
  (`status=31`, `session_count_=17`) y el mismo `M7703-1003-0010c8e5` con cierre de sesión. No cambió nada.
- Patrón observado: las sesiones #1-#8 se crean en /browse y quedan abiertas; las #9 y #10, al reproducir en /watch, son las que fallan.
  No se sabe por qué el tope efectivo es 17 con ~8 sesiones de la página (HIPOTESIS sin verificar: otro proceso retiene sesiones, o cada sesión cuenta doble).
- La intermitencia sigue sin explicarse: una corrida (16:40, sonda sin CLOSE_IDLE) no tuvo fallos y dio 1044/E100 con la sesión intacta; las demás dieron M7703 y cierre de sesión.
- `CLOSE_IDLE` queda en `net_probe.js` activado por defecto solo con modo desarrollador; no aporta, se puede poner en false.

## Pendiente / sin probar
- Cerrar las sesiones de /browse después de su `generateRequest` (antes de reproducir) para ver si liberan cupo; riesgo: Netflix las espera abiertas.
- Repetir con otros títulos y con el modo desarrollador apagado (sin sonda) para ver si 1044/E100 depende del título o de la sonda.
- Netflix en otro teléfono y en Android Auto.
- Al loguearse en el WebView, Netflix pide "descargar la app" (parece vista móvil). No se investigó.
