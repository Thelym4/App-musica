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

## 📱 Instalar la app en Android y Windows 11 (y acceso desde fuera de casa)

Para instalar Onda como app (icono propio, pantalla completa, **Compartir → Onda**) el navegador exige **HTTPS**. Lo más sencillo es **Tailscale**, que además te da acceso desde fuera de casa sin abrir puertos:

```bash
# Dentro del CT
curl -fsSL https://tailscale.com/install.sh | sh
tailscale up
tailscale serve --bg 8800
```

Te dará una dirección tipo `https://onda.tu-red.ts.net`. Instala Tailscale en el móvil y en el PC con la misma cuenta y abre esa dirección:

- **Android (Chrome)**: menú ⋮ → **Instalar aplicación**.
- **Windows 11 (Edge o Chrome)**: icono de instalar en la barra de direcciones. Aparecerá en el menú Inicio y funcionan las teclas multimedia.

> En un CT sin privilegios, Tailscale necesita acceso a `/dev/net/tun`. Si `tailscale up` falla, añade esto a `/etc/pve/lxc/105.conf` en el host y reinicia el CT:
> ```
> lxc.cgroup2.devices.allow: c 10:200 rwm
> lxc.mount.entry: /dev/net/tun dev/net/tun none bind,create=file
> ```

Alternativa: un proxy inverso con certificado (Caddy, Nginx Proxy Manager…) apuntando a `http://IP-DEL-CT:8800`.

## 🧱 Arquitectura

```
server/           Python + FastAPI (API, cola de descargas, streaming con saltos, SQLite)
  app/downloader.py   yt-dlp + búsqueda + Spotify + etiquetado
  app/metadata.py     iTunes (carátulas HD, álbum, género), LRCLIB (letras), Spotify
client/           Svelte 5 + Vite, PWA (~62 KB comprimido)
  src/lib/backgrounds/  Escenas animadas de cada tema (canvas)
  src/lib/visualizers.js Visualizadores
  src/lib/analysis.js    Análisis de audio y detección de beats (Web Audio API)
deploy/           Instalador, servicios systemd
```

Desarrollo local: `cd server && python -m app.main` y en otra terminal `cd client && npm install && npm run dev` (la interfaz en http://localhost:5173 usa la API del puerto 8800).

API documentada en `http://IP:8800/api/docs`.

## 🗺️ Próximas versiones

- **v2**: ecualizador, crossfade y reproducción sin cortes, normalización de volumen, más visualizadores (partículas, 3D), editor de temas propio, canciones guardadas en el móvil para escuchar sin conexión, seguir artistas (descarga automática de novedades), «Wrapped» compartible, logros, modo coche.
- **v3**: modo DJ / automix, separación de voz con IA (karaoke real), reconocimiento de canciones, modo fiesta con QR, recomendaciones por BPM/tonalidad.

## ⚖️ Aviso

Descargar contenido de YouTube, Spotify o SoundCloud puede ir contra sus condiciones de uso. Onda está pensada para **uso personal y privado**; no la expongas públicamente ni la uses para redistribuir música.
