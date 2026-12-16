# Cámaras TV

Cliente Android / Google TV que muestra a pantalla completa el panel web de cámaras (ej. /tv.html del dashboard Tuya).

## Compilar el APK (sin instalar nada)
1. Creá un repo en GitHub y subí esta carpeta.
2. (Opcional) Settings > Secrets and variables > Actions > Variables > `DASHBOARD_URL` = https://tu-dominio/tv.html
3. Pestaña Actions > "Build APK" > Run workflow.
4. Bajá el artefacto `camaras-tv-apk` (contiene app-debug.apk). Además el workflow deja una copia en el repo: `camaras-tv.apk`.

## Instalar en el TV
- Con "Downloader" (app de la Play Store): pegá la URL directa https://raw.githubusercontent.com/omarmv03/nexxt_cam_viewer_tv/main/camaras-tv.apk, o
- Con adb: `adb connect IP_DEL_TV:5555 && adb install app-debug.apk`
- Habilitá "Instalar apps desconocidas" para la app que uses.

## Uso
- MENU / SETTINGS del control: cambiar la URL del panel.
- BACK: salir de la app. PLAY/PAUSA: entra / sale de la pantalla completa.
- Reintenta cada 10 s si el servidor no responde.
- La sesión (cookies/localStorage) se guarda entre aperturas.
- `app/src/main/assets/autostart.js`: script que reintenta cada 3 s: expande "All Devices", abre las primeras 2 cámaras (`WANTED`) y deja la grilla a pantalla completa con CSS (no usa requestFullscreen, que el WebView rechaza sin un gesto real).
- Depurar el DOM: `adb connect IP:5555`, abrir chrome://inspect en la PC (WebView con debugging habilitado).
- Panel de diagnóstico (versión de WebView, errores JS/red/SSL): botón INFO / rojo del control. Se abre solo si la página queda en blanco.

## Pantalla en blanco
El panel es una SPA (Next.js) que se renderiza con JavaScript. Si queda en blanco, abrí el panel de diagnóstico y revisá:
- `SSL error`: fecha/hora del TV incorrecta o certificados viejos.
- `JS: ...`: WebView desactualizado (actualizá "Android System WebView" desde la Play Store).
- `NET: ...`: sin salida a `static1.tuyaus.com` (CDN de los scripts).
