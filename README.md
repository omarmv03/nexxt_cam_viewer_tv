# Cámaras TV

Cliente Android / Google TV que abre el panel web de cámaras (Tuya "IPC Terminal") y lo deja a pantalla completa, sin tocar nada. Arranca solo: expande los dispositivos, abre las cámaras y acomoda la grilla.

## Cómo se usa

Al abrir la app aparece la **pantalla de bienvenida** (logo + menú). Se maneja con el control remoto:

| Elemento | Qué hace |
|---|---|
| **− / +** | Cantidad de cámaras a mostrar (1 a 16). Se recuerda para la próxima vez. |
| **Iniciar** | Arranca ya. Si no tocás nada, arranca solo a los 6 s. |
| **Cambiar URL** | Cambia la dirección del panel. |

Controles durante la visualización:

| Botón | Acción |
|---|---|
| **OK (centro) / MENU / SETTINGS** | Vuelve al menú (cambiar cantidad de cámaras o URL). El control del Chromecast no tiene MENU: usá **OK**. |
| **▲ (flecha arriba) / INFO / rojo** | Panel de diagnóstico. |
| **PLAY/PAUSA** | Entra / sale de la pantalla completa. |
| **BACK** | Cierra la app (si el menú o el panel de diagnóstico están abiertos, los cierra primero). |

Arriba a la izquierda se ve el estado del arranque (`AUTO: ...`) mientras las cámaras se abren; desaparece solo a los 8 s de estar todas reproduciendo.

### Ejemplos

- **Primer uso:** abrís la app, esperás 6 s (o apretás *Iniciar*) y escaneás el QR con la app Smart Life / Tuya la primera vez. Después abre las cámaras sola.
- **Ver solo 1 cámara a pantalla completa:** OK (menú) → **−** hasta `1` → *Iniciar*.
- **Ver las 2 cámaras lado a lado:** valor `2` (el predeterminado).
- **Mañana agregás más cámaras (p. ej. 6):** OK (menú) → **+** hasta `6` → *Iniciar*. La app usa la grilla de 3x3 y muestra solo las filas con cámaras.
- **Cambió la dirección del panel:** OK (menú) → *Cambiar URL* → pegá la nueva → *Guardar*.
- **Pantalla en blanco o no abre las cámaras:** mirá el estado `AUTO:` arriba a la izquierda, o apretá ▲ para el panel completo (ver más abajo).

### Cómo se reparten las cámaras

La grilla de la página tiene layouts de 1, 4, 9 y 16 celdas. La app elige el más chico que alcance y muestra solo las filas ocupadas, sin deformar el video:

| Cámaras | Layout | Se ve |
|---|---|---|
| 1 | 1x1 | una cámara a pantalla completa |
| 2 | 2x2 | una fila de 2 |
| 3–4 | 2x2 | 2 filas |
| 5–9 | 3x3 | 2 o 3 filas |
| 10–16 | 4x4 | 3 o 4 filas |

Se abren las primeras N dispositivos de **All Devices** cuyo nombre incluye "cámara" / "camera" (si ninguno lo incluye, los primeros N). Si pedís más cámaras de las que existen, abre las que hay.

## Compilar el APK (sin instalar nada)
1. (Opcional) Settings > Secrets and variables > Actions > Variables > `DASHBOARD_URL` = https://tu-dominio/panel
2. Pestaña Actions > "Build APK" > Run workflow. También corre solo en cada push a `main`.
3. Bajá el artefacto `camaras-tv-apk` (contiene `app-debug.apk`). Además el workflow deja una copia en el repo: `camaras-tv.apk`.

## Instalar en el TV
- Con **Downloader** (app de la Play Store): pegá la URL directa `https://raw.githubusercontent.com/omarmv03/nexxt_cam_viewer_tv/main/camaras-tv.apk`
- Con adb: `adb connect IP_DEL_TV:5555 && adb install camaras-tv.apk`
- Habilitá "Instalar apps desconocidas" para la app que uses.

## Diagnóstico

El panel de diagnóstico (▲ / INFO / rojo) muestra la versión del WebView y los errores. Las líneas `AUTO:` indican en qué paso está el arranque automático:

| Línea | Significado |
|---|---|
| `AUTO: sin arbol (login?) /login` | Falta iniciar sesión: escaneá el QR. |
| `AUTO: expandiendo All Devices` | Abriendo la lista de dispositivos. |
| `AUTO: layout 4` | Eligiendo el layout de la grilla. |
| `AUTO: abriendo Cámara Frente (1/2)` | Abriendo cada cámara. |
| `AUTO: videos 2/2 fs` | Todo listo: 2 de 2 videos reproduciendo y en pantalla completa. |

Si la pantalla queda en blanco (la página es una SPA que se renderiza con JavaScript):
- `SSL error`: fecha/hora del TV incorrecta o certificados viejos.
- `JS: ...`: WebView desactualizado (actualizá "Android System WebView" desde la Play Store).
- `NET: ...`: sin salida a `static1.tuyaus.com` (CDN de los scripts).

## Detalles técnicos
- `app/src/main/assets/autostart.js`: se ejecuta cada 3 s con `window.__camWanted` = cantidad elegida en el menú. Es idempotente. No usa `requestFullscreen` (el WebView lo rechaza sin un gesto real): oculta el resto de la página y escala la grilla con CSS.
- Los videos se silencian para no quitarle el audio a Spotify (u otra app de música) que esté sonando en el TV.
- La sesión (cookies / localStorage) se guarda entre aperturas. Si el servidor no responde, reintenta cada 10 s.
- Si la sesión vence (el panel vuelve al login), la app suelta la pantalla completa para que se vea el QR; al volver a loguear abre las cámaras sola. La duración de cada sesión se anota y se ve en el menú ("Última sesión duró …") y en el panel de diagnóstico.
- Depurar el DOM: `adb connect IP:5555` y abrir `chrome://inspect` en la PC (WebView con debugging habilitado).
