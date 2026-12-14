# Onda

Onda organiza y reproduce la música de tu servidor. Puedes usar el cliente nativo de **Android**, el de **Windows 11 x64** o el cliente web. Los tres se conectan a la misma API y comparten la biblioteca, las listas, las favoritas y el historial de escucha. La cola de reproducción es local en cada equipo.

## Instalar los clientes nativos

Abre [Clientes nativos en GitHub Actions](https://github.com/Thelym4/App-musica/actions/workflows/clientes.yml), entra en una ejecución correcta de la rama correspondiente y descarga el ZIP de tu plataforma desde **Artifacts**. GitHub pide iniciar sesión para descargarlo. Las capturas de las pruebas proceden de una biblioteca de ejemplo.

| Plataforma | Paquete | Instalación |
| --- | --- | --- |
| Android 7 o posterior | `Onda-Android-pruebas` | Extrae el ZIP y abre `app-debug.apk` en el móvil. Se instala junto a la versión firmada. |
| Windows 11 x64 | `Onda-Windows-11-x64` | Extrae **toda** la carpeta y ejecuta `Onda.exe`. Incluye .NET y el motor de audio. |

Escribe la URL de tu servidor y la contraseña de Onda si está configurada. Usa HTTPS fuera de casa. La sesión del navegador no se importa. La contraseña no se guarda. En Android la sesión se cifra con Android Keystore y en Windows se protege con la cuenta local mediante DPAPI.

La búsqueda de versiones y los efectos del reproductor nativo necesitan el servidor 2.1. Antes de actualizar guarda una copia de la música, los datos y la configuración. Actualiza el código, instala las dependencias de `server/requirements.txt` en el entorno virtual y recompila el cliente web. No se requiere migración de la base de datos. El escaneo de inicio conserva las entradas de archivos temporalmente inaccesibles.

### Funciones de los clientes nativos

- Inicio con la última escucha, novedades, álbumes, listas y canciones más reproducidas.
- Búsqueda en títulos, álbumes, artistas y letras. Favoritas, listas inteligentes, edición del título y gestión de listas.
- Reproducción en segundo plano, cola, aleatorio, repetición y temporizador con fundido. Pulsa una línea de la letra sincronizada para saltar a ese instante.
- Importación mediante enlace o búsqueda de texto, seguimiento de la descarga en el servidor, cancelación y reintento.
- En **Ajustes**, elige el fondo Aurora, Horizonte, Órbita u OLED y el acento menta, lavanda o rosa.
- En **Android**, comparte un enlace con Onda desde otra aplicación. Toca el minirreproductor para ampliarlo y desliza sobre la portada para cambiar de canción.
- En **Windows**, pulsa la portada inferior para ampliar el reproductor. Usa `Ctrl+F` para buscar, `Espacio` para pausar, las flechas para saltar 10 segundos y `Ctrl+←/→` para cambiar de pista.

### Elegir una versión

Escribe el artista y el título, pulsa **Buscar versiones en internet** y compara fuente, título, autor, duración y tipo de versión. Las etiquetas como «Directo» o «Remix» se deducen del texto. Filtra por fuente o avanza de página para ver más. La búsqueda consulta YouTube, YouTube Music, SoundCloud y Dailymotion, con hasta diez resultados por fuente y página, hasta 50 páginas. Cada proveedor determina qué resultados y qué audio están disponibles.

Solo se envía a la cola la versión elegida. Puedes conservar varias tomas con el mismo título. Si la fuente identifica la grabación como una que ya tienes, Onda reutiliza esa pista. Se mantiene la importación directa por enlace, incluidas las listas de Spotify. Las descargas se guardan en el servidor.

### Personalizar el reproductor

Abre el reproductor ampliado y pulsa **Visualizador**. Se recuerda la opción en cada dispositivo. Hay nueve estilos de barras (Prisma, Espejo, Órbita, Matriz LED, Cápsulas, Vúmetro, Túnel, Horizonte, Doble hélice) y cuatro efectos adicionales (Agujero negro, Nebulosa, Onda de luz y Supernova). También se pueden desactivar.

En Android y Windows el servidor analiza el audio bajo demanda en tramos de un minuto con FFmpeg y NumPy. Los clientes dibujan 48 bandas y un pulso de graves según la posición de reproducción. No se usa el micrófono. La web emplea su analizador de Web Audio y conserva los nueve temas y el editor de metadatos.

### Compilar y probar

**Android** usa JDK 17 y el SDK de Android 36. En Windows, usa `gradlew.bat` en los mismos comandos.

```bash
cd android
./gradlew :app:testDebugUnitTest :app:assembleDebug
# Con un emulador conectado
./gradlew :app:connectedDebugAndroidTest
# Para publicar una actualización con la firma original
./gradlew :app:assembleRelease
```

El APK de prueba usa `space.thelym.onda.preview`. La compilación de producción conserva `space.thelym.onda` y necesita la clave original en `android/keystore.properties` para actualizar una instalación anterior. Mantén el almacén de claves y las contraseñas fuera de Git. Cada ejecución de CI genera una firma de depuración temporal. Si una nueva prueba da conflicto de firma, desinstala solo la versión de prueba anterior.

**Windows** usa el SDK de .NET 8 o posterior. Ejecuta estos comandos desde la raíz en Windows x64.

```powershell
dotnet run --project windows/Tests/Onda.Tests.csproj -c Release
dotnet publish windows/Onda.csproj -c Release -r win-x64 --self-contained true -o windows/out
```

El ejecutable queda en `windows/out/Onda.exe`. Conserva las DLL y la carpeta de complementos de LibVLC a su lado.

## Cliente web y servidor

Las imágenes y la lista detallada de efectos de esta sección corresponden al cliente web.

![Escritorio](docs/escritorio.jpg)

## ✨ Qué incluye (versión 1)

**Descargas**
- Enlaces de YouTube / YouTube Music, SoundCloud, Bandcamp, Mixcloud, MP3/FLAC directos y +1000 webs (yt-dlp).
- **Spotify**: canciones, álbumes y playlists. Se leen los metadatos de Spotify y se busca el audio equivalente (Spotify usa DRM y no se puede descargar directamente).
- Escribe *«artista - canción»* para elegir una versión y su fuente antes de descargar.
- Las **playlists importadas se crean solas** en Onda.
- Cola en tiempo real con progreso, reintentos y cancelación. Varias descargas a la vez.
- Detección de **duplicados** y de «vistas previas de 30 s».
- **Compartir → Onda** en Android: compartes un vídeo o canción desde la app de YouTube/Spotify y se descarga.

**Biblioteca y reproductor**
- Etiquetado automático: carátula HD (Spotify/iTunes), álbum, año, género, nº de pista, letra.
- Letras **sincronizadas tipo karaoke** (LRCLIB): toca una línea para saltar a ese momento.
- Canciones, álbumes, artistas, playlists, búsqueda (también **dentro de las letras**).
- Listas inteligentes: favoritas, más escuchadas, recientes, sin escuchar, olvidadas…
- Cola, aleatorio, repetir, **temporizador para dormir** con fundido.
- Controles en la pantalla de bloqueo, auriculares Bluetooth y teclas multimedia de Windows.
- Estadísticas «Tu Onda»: minutos escuchados, top canciones y artistas, a qué horas escuchas.
- Atajos de teclado, gestos en el móvil (deslizar para cambiar de canción o cerrar).

**Temas y visualizadores** — todo reacciona al ritmo (análisis de graves + detección de beats):

| Tema | Escena animada |
|---|---|
| 🌌 Espacial | Viaje por las estrellas que acelera con los graves, nebulosas, estrellas fugaces en los golpes |
| 🌿 Naturaleza | Aurora boreal, bosque y luciérnagas que laten |
| 🌆 Cyberpunk | Ciudad de neón, lluvia digital, rejilla infinita y *glitch* en cada beat |
| 📼 Synthwave | Sol retro, montañas de neón y rejilla |
| 🌊 Océano | Rayos de luz, burbujas y algas |
| 🔥 Fuego | Llamas y brasas que saltan con el bajo |
| 🌸 Lo-fi Sakura | Atardecer con montaña y pétalos de cerezo |
| 🎨 Dinámico | Colores sacados de la carátula |
| 🖤 Minimal OLED | Negro puro, ahorro de batería |

El reproductor ofrece los trece visualizadores, un modo automático y la opción de desactivarlos. Opción de **tema automático según el género** (rock → Fuego, electrónica → Cyberpunk, lo-fi → Sakura…) y acento de color tomado de cada carátula.

![Temas](docs/temas.jpg)
![Móvil](docs/movil.jpg)

## 🚀 Instalación en Proxmox (CT o VM con Ubuntu Server)

Un **contenedor LXC funciona perfectamente** y es lo más ligero. Recomendado:

- Plantilla **Ubuntu 24.04**, contenedor *unprivileged*.
- 2 núcleos, 1 GB de RAM (2 GB si vas a descargar playlists grandes), 8 GB de disco para el sistema.
- La música, en un disco o *mount point* aparte (ver abajo).

Dentro del contenedor:

```bash
apt update && apt install -y git
git clone https://github.com/thelym4/app-musica.git
cd app-musica
sudo bash deploy/install.sh
```

El instalador pide una contraseña, instala todo (Python, ffmpeg, Deno para YouTube, compila la interfaz), crea el servicio `onda` y al final te dice la dirección: `http://IP-DEL-CT:8800`.

**Actualizar Onda:** `cd app-musica && git pull && sudo bash deploy/install.sh` (no toca tu música ni tu configuración).

**yt-dlp se actualiza solo cada noche** (YouTube cambia a menudo y una versión vieja deja de funcionar).

### Guardar la música en otro disco del host (opcional)

En el host de Proxmox (cambia `105` por el ID de tu CT y la ruta por la tuya):

```bash
pct set 105 -mp0 /tank/musica,mp=/srv/music
# En CT sin privilegios, da permisos al usuario del contenedor:
chown -R 100000:100000 /tank/musica
```

Después, dentro del CT: `chown onda:onda /srv/music` (el instalador ya lo hace).

¿Ya tienes música? Cópiala a `/srv/music` y pulsa **Temas y ajustes → Escanear carpeta de música**.

### Configuración

Edita `/etc/onda.env` y reinicia con `systemctl restart onda`:

| Variable | Para qué sirve |
|---|---|
| `ONDA_PASSWORD` | Contraseña de acceso |
| `ONDA_AUDIO_FORMAT` | `opus` (recomendado), `mp3`, `m4a` o `flac` |
| `ONDA_CONCURRENT_DOWNLOADS` | Descargas simultáneas |
| `ONDA_MUSIC_DIR` / `ONDA_DATA_DIR` | Carpetas de música y datos |
| `ONDA_YTDLP_COOKIES` | Fichero de cookies si YouTube pide «confirma que no eres un bot» |

Registros: `journalctl -u onda -f`

### Docker (alternativa)

```bash
docker compose up -d --build
```

En un CT de Proxmox, Docker necesita activar *nesting* y *keyctl* en las opciones del contenedor; por eso se recomienda la instalación directa.

## 🌍 Dominio propio: onda.thelym.space (HTTPS + IP dinámica)

Después de `install.sh`, dentro del CT:

```bash
sudo bash deploy/setup-domain.sh
```

El script:

1. **Configura el DNS dinámico**: cada vez que se enciende el servidor (y cada 5 minutos) comprueba tu IP pública y, si ha cambiado, actualiza `onda.thelym.space`. Proveedores:
   - **GoDaddy** (API key + secret de <https://developer.godaddy.com/keys>, tipo *Production*). ⚠️ GoDaddy solo deja usar su API a cuentas con 10+ dominios; si te da error 403, usa la opción siguiente.
   - **DuckDNS** (gratis, recomendado si GoDaddy falla): creas `algo.duckdns.org` y en el panel DNS de GoDaddy añades **una sola vez** un registro `CNAME  onda → algo.duckdns.org`. El servidor actualiza DuckDNS y GoDaddy no se vuelve a tocar.
   - **Cloudflare**, si mueves los DNS de `thelym.space` allí.
2. **Instala Caddy**, que consigue y renueva solo el certificado HTTPS de Let's Encrypt.

**En tu router** redirige los puertos TCP **80 y 443** a la IP del CT.

- Si tu operador usa **CGNAT** (la IP WAN del router no coincide con tu IP pública), no podrás abrir puertos: pide una IP pública a tu operador (suele ser gratis) o usa Cloudflare Tunnel.
- Si desde casa `https://onda.thelym.space` no carga pero desde los datos móviles sí, tu router no soporta *NAT loopback*: añade `onda.thelym.space` apuntando a la IP local del CT en el DNS de tu red (por ejemplo, en Pi-hole o en el router).

Comprobaciones: `journalctl -u onda-ddns` (DNS) · `journalctl -u caddy -f` (certificado).

**Alternativa sin abrir puertos — Tailscale:** `tailscale serve --bg 8800` dentro del CT te da una dirección `https://…ts.net` privada (necesitas Tailscale en cada dispositivo). En un CT sin privilegios, Tailscale necesita `/dev/net/tun`: añade al `/etc/pve/lxc/ID.conf` del host:
```
lxc.cgroup2.devices.allow: c 10:200 rwm
lxc.mount.entry: /dev/net/tun dev/net/tun none bind,create=file
```

## 🧱 Arquitectura

```
server/           Python + FastAPI (API, cola de descargas, streaming con saltos, SQLite)
  app/downloader.py   yt-dlp + búsqueda + Spotify + etiquetado
  app/metadata.py     iTunes (carátulas HD, álbum, género), LRCLIB (letras), Spotify
client/           Svelte 5 + Vite, PWA (~62 KB comprimido)
  src/lib/backgrounds/  Escenas animadas de cada tema (canvas)
  src/lib/visualizers.js Visualizadores
  src/lib/analysis.js    Análisis de audio y detección de beats (Web Audio API)
deploy/           Instalador, servicios systemd, DNS dinámico y HTTPS (Caddy)
android/          Java, vistas Android, Media3 y MediaSession
windows/          C#, WPF, integración multimedia de Windows y LibVLC
```

Desarrollo local: `cd server && python -m app.main` y en otra terminal `cd client && npm install && npm run dev` (la interfaz en http://localhost:5173 usa la API del puerto 8800).

API documentada en `http://IP:8800/api/docs`.

## 🗺️ Próximas versiones

- **v2**: ecualizador, crossfade y reproducción sin cortes, normalización de volumen, más visualizadores (partículas, 3D), editor de temas propio, canciones guardadas en el móvil para escuchar sin conexión, seguir artistas (descarga automática de novedades), «Wrapped» compartible, logros, modo coche.
- **v3**: modo DJ / automix, separación de voz con IA (karaoke real), reconocimiento de canciones, modo fiesta con QR, recomendaciones por BPM/tonalidad.

## ⚖️ Aviso

Descargar contenido de YouTube, Spotify o SoundCloud puede ir contra sus condiciones de uso. Onda está pensada para **uso personal y privado**; no la expongas públicamente ni la uses para redistribuir música.
