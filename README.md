# 🎧 Onda

Tu propio Spotify, en tu servidor. Pega enlaces de **YouTube, Spotify, SoundCloud, Bandcamp** o de cualquier web con música; Onda descarga las canciones, les pone carátula, álbum, año, género y **letra sincronizada**, y te las sirve en una app moderna para **Android y Windows 11** con fondos animados que bailan con la música.

![Escritorio](docs/escritorio.jpg)

## ✨ Qué incluye (versión 1)

**Descargas**
- Enlaces de YouTube / YouTube Music, SoundCloud, Bandcamp, Mixcloud, MP3/FLAC directos y +1000 webs (yt-dlp).
- **Spotify**: canciones, álbumes y playlists. Se leen los metadatos de Spotify y se busca el audio equivalente (Spotify usa DRM y no se puede descargar directamente).
- Escribe solo *«artista - canción»* y Onda la busca y la descarga.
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

Visualizadores: **barras, espejo, circular** (alrededor de la carátula, que gira) y **onda**. Opción de **tema automático según el género** (rock → Fuego, electrónica → Cyberpunk, lo-fi → Sakura…) y acento de color tomado de cada carátula.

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

## 📱 App de Android

La app (`Onda-x.y.z.apk`) es una **app nativa de Android**: no abre Chrome ni tiene barra de direcciones. Lleva la interfaz de Onda dentro y la conecta con el sistema:

- **Reproductor de Android**: notificación con carátula, controles en la pantalla de bloqueo, en los ajustes rápidos, en relojes y en auriculares Bluetooth. La música sigue sonando con la pantalla apagada o usando otras apps, y se pausa si desconectas los auriculares.
- **Compartir → Onda** dentro de YouTube, Spotify, SoundCloud o el navegador: el servidor descarga la canción.
- **Botón atrás**: cierra menús, la cola y la pantalla *Reproduciendo*; en el inicio, la app pasa a segundo plano sin cortar la música.
- Las barras del sistema toman el **color del tema** activo.
- **Primer arranque**: te pide el servidor (`https://onda.thelym.space` por defecto). Puedes poner la IP de casa (`http://192.168.1.50:8800`). Se cambia después en *Ajustes → Aplicación → Servidor*.

**Instalar:** copia el APK al móvil y ábrelo (Android pedirá permitir «instalar apps desconocidas»). Si tenías la versión 1.0, se actualiza encima, porque usa la misma firma. Tendrás que iniciar sesión una vez.

**Compilar la app** (necesita JDK 17+ y el SDK de Android):

```bash
cd android
# keystore.properties y el .jks NO se suben a GitHub (repositorio público)
./gradlew assembleRelease            # o: ./gradlew assembleRelease -PondaHost=otro.dominio.com
# → app/build/outputs/apk/release/app-release.apk
```

Código: `MainActivity.java` (WebView, pantalla de servidor, atrás, compartir) y `PlaybackService.java` (MediaSession y notificación). La interfaz web detecta la app por `window.OndaNative` (`client/src/lib/native.js`).

## 💻 Windows 11

Abre `https://onda.thelym.space` en **Edge o Chrome** y pulsa el icono de **Instalar** en la barra de direcciones. Onda aparecerá en el menú Inicio como una app más y funcionan las teclas multimedia.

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
android/          App nativa de Android (WebView + MediaSession)
```

Desarrollo local: `cd server && python -m app.main` y en otra terminal `cd client && npm install && npm run dev` (la interfaz en http://localhost:5173 usa la API del puerto 8800).

API documentada en `http://IP:8800/api/docs`.

## 🗺️ Próximas versiones

- **v2**: ecualizador, crossfade y reproducción sin cortes, normalización de volumen, más visualizadores (partículas, 3D), editor de temas propio, canciones guardadas en el móvil para escuchar sin conexión, seguir artistas (descarga automática de novedades), «Wrapped» compartible, logros, modo coche.
- **v3**: modo DJ / automix, separación de voz con IA (karaoke real), reconocimiento de canciones, modo fiesta con QR, recomendaciones por BPM/tonalidad.

## ⚖️ Aviso

Descargar contenido de YouTube, Spotify o SoundCloud puede ir contra sus condiciones de uso. Onda está pensada para **uso personal y privado**; no la expongas públicamente ni la uses para redistribuir música.
