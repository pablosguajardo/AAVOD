# Netflix con GeckoView (rama feature/test-gecko)

Complementa `docs/NETFLIX-DRM.md` de master. Fecha: 2026-12-16. GeckoView 152.0.20260706120035, solo teléfono, solo modo desarrollador.
Lo marcado HIPOTESIS no está verificado.

## Configuración de la prueba
- UA enviado (confirmado en el log AAVODgecko): `Mozilla/5.0 (Windows NT 10.0; Win64; x64; rv:152.0) Gecko/20100101 Firefox/152.0`.
  Coincide con la versión del motor (release normal, no ESR ni beta). Sin override, el modo escritorio de Gecko manda un UA de Linux.
- Permisos concedidos: acceso a claves (EME) y autoplay. Logs en tag `AAVODgecko`: permisos, navegación, errores de carga, caídas.
- La consola de las páginas no llega a logcat. `drm_diag.html` llama a `alert()` solo si el UA contiene `Firefox/`, y `GeckoActivity`
  lo vuelca línea a línea al log (el diálogo no se muestra: el delegate lo descarta).

## Resultado de DRM Diag en Gecko (página servida como `resource://`, `origin=null`)
- Robustez: HW_SECURE_* = NO. **SW_SECURE_DECODE = OK** con H264, VP9 y AV1 (en el WebView era NO). SW_SECURE_CRYPTO = OK.
  HEVC: NO en todos los niveles (en el WebView andaba sin robustez).
- `persistentState=required` OK; **`distinctiveIdentifier=required` = NotSupportedError** (en el WebView era OK);
  **`persistent-license` = OK** (en el WebView era NotSupportedError); keyids/webm y cbcs OK.
- HDCP: `getStatusForPolicy` da NotSupportedError para 1.0 a 2.3 (Gecko no lo soporta). No sirve para comparar con el WebView.

## Netflix en Gecko
- Los previews se ven y se oyen (con el WebView no). Sin fallos `OEMCrypto_Open` (session_count_).
- Errores al reproducir, según la corrida: `F7111-1957-205064`, `F7121-1957-205064` (UA de Linux) y, con el UA de Firefox para Windows,
  "este título no se encuentra disponible para ver al instante" (1044).
- Con el UA de Windows forzado la sesión no persistía: cada apertura redirigía `/browse` -> `/login`, incluso tras haber entrado antes.
  Causa: el UA forzado (ver "Sesión y señales del navegador"). Con el UA propio de Gecko la sesión persiste. (Mi hipótesis inicial de cookies no guardadas quedó descartada.)
- Sin `loadError` ni caída del proceso en el log.

## Sesión y señales del navegador (2026-12-16)
- Con el UA de Firefox para Windows forzado (`USE_UA_OVERRIDE=true`), la sesión de Netflix se perdía al reabrir, aun sin reproducir.
  Con el UA propio de Gecko (`USE_UA_OVERRIDE=false`, valor actual), la sesión persiste al navegar, pero Netflix la cierra al reproducir (vuelve a /login).
- Señales medidas con `drm_diag.html` (misma corrida en ambos motores):
  - Gecko (UA propio): UA `X11; Linux x86_64; rv:152.0`, pero `platform=Linux armv81`, `maxTouchPoints=5`, `pointerCoarse=true`, `hoverNone=true`,
    pantalla 378x819, viewport 980x1750 (escritorio), `userAgentData` no existe.
  - WebView: UA Chrome/159 `X11; Linux x86_64`, pero `userAgentData` = `mobile=true`, `platform=Android`, marca "Android WebView";
    `platform=Linux armv81`, `vendor=Google Inc.`, táctil, pantalla 384x832.
- HIPOTESIS (NO verificada): Netflix cruza el UA con otras señales (arquitectura, táctil, `userAgentData`) y cierra la sesión cuando no coinciden;
  con Windows el choque es mayor y la cierra antes. En el WebView ya se probó alinear platform/touch/userAgentData sin efecto, pero no de forma exhaustiva.

## Conclusión provisoria
Que Gecko ofrezca SW_SECURE_DECODE no resolvió Netflix, así que esa diferencia con Chrome de escritorio no parece ser la causa.
La sesión SÍ persiste con el UA propio de Gecko (las cookies se guardan; lo que la rompía era el UA forzado), pero Netflix la cierra al reproducir.
Siguiente prueba posible: UA coherente con la plataforma real (Linux ARM / Android) en vez de uno inventado, y/o revisar qué señales más se
pueden alinear en Gecko (prefs del runtime). Sin verificar que Netflix cruce esas señales.
GeckoView pesa ~250 MB; 156+ exige compileSdk 37.1+; el AAR se bajó con curl a `~/.m2` (Gradle no confía en el certificado de maven.mozilla.org).
