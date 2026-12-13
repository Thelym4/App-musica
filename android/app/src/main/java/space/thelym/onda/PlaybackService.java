package space.thelym.onda;

import android.annotation.SuppressLint;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.pm.ServiceInfo;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.media.AudioManager;
import android.net.wifi.WifiManager;
import android.os.Binder;
import android.os.Build;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.os.PowerManager;
import android.os.SystemClock;
import android.support.v4.media.MediaMetadataCompat;
import android.support.v4.media.session.MediaSessionCompat;
import android.support.v4.media.session.PlaybackStateCompat;
import android.webkit.CookieManager;

import androidx.core.app.NotificationCompat;
import androidx.core.app.NotificationManagerCompat;
import androidx.core.app.ServiceCompat;
import androidx.core.content.ContextCompat;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Reproductor del sistema: MediaSession + notificación con carátula y controles. El audio lo
 * reproduce la interfaz web; este servicio la mantiene viva en segundo plano (servicio en primer
 * plano de tipo mediaPlayback) y le reenvía las órdenes de la notificación, la pantalla de
 * bloqueo, el reloj o los auriculares Bluetooth.
 */
public class PlaybackService extends Service {

    static final String CHANNEL = "playback";
    static final int NOTIFICATION_ID = 1;

    static final String ACTION_TOGGLE = "space.thelym.onda.TOGGLE";
    static final String ACTION_NEXT = "space.thelym.onda.NEXT";
    static final String ACTION_PREV = "space.thelym.onda.PREV";
    static final String ACTION_CLOSE = "space.thelym.onda.CLOSE";

    /** Pausado más de este tiempo, la notificación deja de ser fija y se puede descartar. */
    private static final long RELEASE_AFTER_PAUSE_MS = 10 * 60 * 1000;

    private static PlaybackService instance;

    static PlaybackService get() {
        return instance;
    }

    private final Handler main = new Handler(Looper.getMainLooper());
    private final ExecutorService artLoader = Executors.newSingleThreadExecutor();
    private final Runnable releaseForeground = this::leaveForeground;

    private MediaSessionCompat session;
    private NotificationManagerCompat notifications;
    private PowerManager.WakeLock wakeLock;
    private WifiManager.WifiLock wifiLock;

    private String title = "", artist = "", album = "", artUrl = "";
    private long durationMs, positionMs;
    private boolean playing, hasTrack, foreground, noisyRegistered, dismissed;
    private Bitmap art;

    // Pausar si se desconectan los auriculares (como cualquier reproductor de Android)
    private final BroadcastReceiver noisy = new BroadcastReceiver() {
        @Override public void onReceive(Context context, Intent intent) {
            if (AudioManager.ACTION_AUDIO_BECOMING_NOISY.equals(intent.getAction()) && playing) {
                MainActivity.command("pause", 0);
            }
        }
    };

    @Override
    public void onCreate() {
        super.onCreate();
        instance = this;
        notifications = NotificationManagerCompat.from(this);
        createChannel();

        session = new MediaSessionCompat(this, "Onda");
        session.setCallback(new MediaSessionCompat.Callback() {
            @Override public void onPlay() { MainActivity.command("play", 0); }
            @Override public void onPause() { MainActivity.command("pause", 0); }
            @Override public void onStop() { MainActivity.command("pause", 0); }
            @Override public void onSkipToNext() { MainActivity.command("next", 0); }
            @Override public void onSkipToPrevious() { MainActivity.command("prev", 0); }
            @Override public void onSeekTo(long pos) { MainActivity.command("seek", pos); }
        });
        Intent open = new Intent(this, MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP);
        session.setSessionActivity(PendingIntent.getActivity(this, 0, open, PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT));

        PowerManager pm = (PowerManager) getSystemService(POWER_SERVICE);
        wakeLock = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "onda:playback");
        wakeLock.setReferenceCounted(false);
        WifiManager wm = (WifiManager) getApplicationContext().getSystemService(WIFI_SERVICE);
        if (wm != null) {
            wifiLock = wm.createWifiLock(wifiMode(), "onda:playback");
            wifiLock.setReferenceCounted(false);
        }
    }

    @SuppressWarnings("deprecation")
    private static int wifiMode() {
        return WifiManager.WIFI_MODE_FULL_HIGH_PERF;
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        return START_NOT_STICKY;
    }

    @Override
    public IBinder onBind(Intent intent) {
        return new Binder();
    }

    @Override
    public void onTaskRemoved(Intent rootIntent) {
        // Al quitar Onda de recientes se cierra todo, como hace cualquier app al cerrarla.
        shutdown();
        stopSelf();
        super.onTaskRemoved(rootIntent);
    }

    @Override
    public void onDestroy() {
        shutdown();
        session.release();
        artLoader.shutdownNow();
        if (instance == this) instance = null;
        super.onDestroy();
    }

    // ------------------------------------------------------------ desde la interfaz web

    void setMetadata(String title, String artist, String album, String artworkUrl, long durationMs) {
        this.title = title == null ? "" : title;
        this.artist = artist == null ? "" : artist;
        this.album = album == null ? "" : album;
        this.durationMs = Math.max(0, durationMs);
        this.hasTrack = true;
        String url = artworkUrl == null ? "" : artworkUrl;
        if (!url.equals(artUrl)) {
            artUrl = url;
            art = null;
            loadArtwork(url);
        }
        publishMetadata();
        updateNotification();
    }

    void setState(boolean playing, long positionMs, long durationMs) {
        boolean changed = this.playing != playing;
        this.playing = playing;
        this.positionMs = Math.max(0, positionMs);
        if (durationMs > 0 && durationMs != this.durationMs) {
            this.durationMs = durationMs;
            publishMetadata();
        }
        if (!hasTrack) return;

        session.setPlaybackState(new PlaybackStateCompat.Builder()
            .setActions(PlaybackStateCompat.ACTION_PLAY | PlaybackStateCompat.ACTION_PAUSE
                | PlaybackStateCompat.ACTION_PLAY_PAUSE | PlaybackStateCompat.ACTION_SKIP_TO_NEXT
                | PlaybackStateCompat.ACTION_SKIP_TO_PREVIOUS | PlaybackStateCompat.ACTION_SEEK_TO
                | PlaybackStateCompat.ACTION_STOP)
            .setState(playing ? PlaybackStateCompat.STATE_PLAYING : PlaybackStateCompat.STATE_PAUSED,
                this.positionMs, playing ? 1f : 0f, SystemClock.elapsedRealtime())
            .build());

        if (playing) {
            dismissed = false;
            session.setActive(true);
            acquireLocks();
            main.removeCallbacks(releaseForeground);
            enterForeground();
        } else {
            releaseLocks();
            if (changed) {
                main.removeCallbacks(releaseForeground);
                main.postDelayed(releaseForeground, RELEASE_AFTER_PAUSE_MS);
            }
            updateNotification();
        }
    }

    /** Quita la notificación y suelta todo (al cerrar la app o pulsar ✕). */
    void shutdown() {
        main.removeCallbacks(releaseForeground);
        releaseLocks();
        if (session != null) session.setActive(false);
        if (foreground) {
            ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE);
            foreground = false;
        }
        notifications.cancel(NOTIFICATION_ID);
        playing = false;
    }

    // ------------------------------------------------------------ acciones de la notificación

    void handleAction(String action) {
        if (ACTION_TOGGLE.equals(action)) MainActivity.command(playing ? "pause" : "play", 0);
        else if (ACTION_NEXT.equals(action)) MainActivity.command("next", 0);
        else if (ACTION_PREV.equals(action)) MainActivity.command("prev", 0);
        else if (ACTION_CLOSE.equals(action)) {
            MainActivity.command("pause", 0);
            dismissed = true;
            shutdown();
        }
    }

    // ------------------------------------------------------------ interno

    private void publishMetadata() {
        MediaMetadataCompat.Builder m = new MediaMetadataCompat.Builder()
            .putString(MediaMetadataCompat.METADATA_KEY_TITLE, title)
            .putString(MediaMetadataCompat.METADATA_KEY_ARTIST, artist)
            .putString(MediaMetadataCompat.METADATA_KEY_ALBUM, album)
            .putString(MediaMetadataCompat.METADATA_KEY_DISPLAY_TITLE, title)
            .putString(MediaMetadataCompat.METADATA_KEY_DISPLAY_SUBTITLE, artist)
            .putLong(MediaMetadataCompat.METADATA_KEY_DURATION, durationMs > 0 ? durationMs : -1);
        if (art != null) {
            m.putBitmap(MediaMetadataCompat.METADATA_KEY_ALBUM_ART, art);
            m.putBitmap(MediaMetadataCompat.METADATA_KEY_DISPLAY_ICON, art);
        }
        session.setMetadata(m.build());
    }

    private void enterForeground() {
        Notification n = buildNotification();
        if (foreground) {
            safeNotify(n);
            return;
        }
        try {
            ServiceCompat.startForeground(this, NOTIFICATION_ID, n,
                Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q ? ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK : 0);
            foreground = true;
        } catch (Exception e) {
            // Android 12+ puede negarlo si la orden llegó con la app en segundo plano: la
            // notificación se muestra igualmente y la reproducción continúa.
            safeNotify(n);
        }
    }

    private void leaveForeground() {
        if (playing || !foreground) return;
        ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_DETACH);
        foreground = false;
        updateNotification();
    }

    private void updateNotification() {
        if (!hasTrack || dismissed) return;
        if (foreground) safeNotify(buildNotification());
        else if (playing) enterForeground();
        else safeNotify(buildNotification());
    }

    @SuppressLint("MissingPermission")
    private void safeNotify(Notification n) {
        try { notifications.notify(NOTIFICATION_ID, n); } catch (SecurityException ignored) { }
    }

    private Notification buildNotification() {
        Intent open = new Intent(this, MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP);
        PendingIntent content = PendingIntent.getActivity(this, 0, open, PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);

        NotificationCompat.Builder b = new NotificationCompat.Builder(this, CHANNEL)
            .setSmallIcon(R.drawable.ic_stat_onda)
            .setContentTitle(title)
            .setContentText(artist)
            .setSubText(album.isEmpty() ? null : album)
            .setLargeIcon(art)
            .setContentIntent(content)
            .setDeleteIntent(action(ACTION_CLOSE))
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setCategory(NotificationCompat.CATEGORY_TRANSPORT)
            .setColor(0xFF8B5CF6)
            .setOnlyAlertOnce(true)
            .setShowWhen(false)
            .setSilent(true)
            .setOngoing(playing)
            .addAction(R.drawable.ic_prev, getString(R.string.action_prev), action(ACTION_PREV))
            .addAction(playing ? R.drawable.ic_pause : R.drawable.ic_play,
                getString(playing ? R.string.action_pause : R.string.action_play), action(ACTION_TOGGLE))
            .addAction(R.drawable.ic_next, getString(R.string.action_next), action(ACTION_NEXT))
            .addAction(R.drawable.ic_close, getString(R.string.action_close), action(ACTION_CLOSE))
            .setStyle(new androidx.media.app.NotificationCompat.MediaStyle()
                .setMediaSession(session.getSessionToken())
                .setShowActionsInCompactView(0, 1, 2));
        return b.build();
    }

    private PendingIntent action(String action) {
        Intent i = new Intent(this, ActionReceiver.class).setAction(action);
        return PendingIntent.getBroadcast(this, action.hashCode(), i, PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
    }

    private void createChannel() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return;
        NotificationChannel ch = new NotificationChannel(CHANNEL, getString(R.string.channel_playback), NotificationManager.IMPORTANCE_LOW);
        ch.setDescription(getString(R.string.channel_playback_desc));
        ch.setShowBadge(false);
        ch.setSound(null, null);
        ch.enableVibration(false);
        ((NotificationManager) getSystemService(NOTIFICATION_SERVICE)).createNotificationChannel(ch);
    }

    private void acquireLocks() {
        if (!wakeLock.isHeld()) wakeLock.acquire(6 * 60 * 60 * 1000L);
        if (wifiLock != null && !wifiLock.isHeld()) wifiLock.acquire();
        if (!noisyRegistered) {
            ContextCompat.registerReceiver(this, noisy, new IntentFilter(AudioManager.ACTION_AUDIO_BECOMING_NOISY),
                ContextCompat.RECEIVER_NOT_EXPORTED);
            noisyRegistered = true;
        }
    }

    private void releaseLocks() {
        if (wakeLock != null && wakeLock.isHeld()) wakeLock.release();
        if (wifiLock != null && wifiLock.isHeld()) wifiLock.release();
        if (noisyRegistered) {
            try { unregisterReceiver(noisy); } catch (Exception ignored) { }
            noisyRegistered = false;
        }
    }

    /** Descarga la carátula con la cookie de sesión de la app (el servidor puede pedir contraseña). */
    private void loadArtwork(String url) {
        if (url.isEmpty()) return;
        String cookie = CookieManager.getInstance().getCookie(url);
        artLoader.execute(() -> {
            Bitmap bmp = download(url, cookie);
            main.post(() -> {
                if (!url.equals(artUrl) || bmp == null) return;
                art = bmp;
                publishMetadata();
                updateNotification();
            });
        });
    }

    private static Bitmap download(String url, String cookie) {
        HttpURLConnection c = null;
        try {
            c = (HttpURLConnection) new URL(url).openConnection();
            c.setConnectTimeout(10000);
            c.setReadTimeout(15000);
            if (cookie != null) c.setRequestProperty("Cookie", cookie);
            if (c.getResponseCode() != 200) return null;
            ByteArrayOutputStream buf = new ByteArrayOutputStream();
            try (InputStream in = c.getInputStream()) {
                byte[] chunk = new byte[16384];
                int n;
                while ((n = in.read(chunk)) > 0) buf.write(chunk, 0, n);
            }
            byte[] data = buf.toByteArray();
            BitmapFactory.Options o = new BitmapFactory.Options();
            o.inJustDecodeBounds = true;
            BitmapFactory.decodeByteArray(data, 0, data.length, o);
            int sample = 1;
            while (Math.max(o.outWidth, o.outHeight) / (sample * 2) >= 512) sample *= 2;
            o = new BitmapFactory.Options();
            o.inSampleSize = sample;
            return BitmapFactory.decodeByteArray(data, 0, data.length, o);
        } catch (Exception e) {
            return null;
        } finally {
            if (c != null) c.disconnect();
        }
    }
}
