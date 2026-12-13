package space.thelym.onda;

import android.annotation.SuppressLint;
import android.app.Activity;
import android.content.ActivityNotFoundException;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.ServiceConnection;
import android.content.SharedPreferences;
import android.graphics.Color;
import android.net.Uri;
import android.net.http.SslError;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.view.View;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputMethodManager;
import android.webkit.CookieManager;
import android.webkit.JavascriptInterface;
import android.webkit.SslErrorHandler;
import android.webkit.WebChromeClient;
import android.webkit.WebResourceError;
import android.webkit.WebResourceRequest;
import android.webkit.WebResourceResponse;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.Button;
import android.widget.EditText;
import android.widget.TextView;

import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowCompat;
import androidx.core.view.WindowInsetsCompat;
import androidx.core.view.WindowInsetsControllerCompat;

import org.json.JSONObject;

import java.io.InputStream;
import java.lang.ref.WeakReference;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.Scanner;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Pantalla principal de Onda. Muestra la interfaz del servidor en un WebView sin nada de navegador
 * (ni barra de direcciones ni pestañas) y la conecta con Android: reproductor del sistema,
 * botón atrás, compartir enlaces y color de las barras del sistema.
 */
public class MainActivity extends Activity {

    private static final String PREFS = "onda";
    private static final String KEY_SERVER = "server";

    private static WeakReference<MainActivity> current = new WeakReference<>(null);

    private final Handler main = new Handler(Looper.getMainLooper());
    private final ExecutorService io = Executors.newSingleThreadExecutor();

    private SharedPreferences prefs;
    private View root, loading, setup, error;
    private WebView web;
    private EditText serverUrl;
    private TextView setupMsg, errorMsg;
    private Button connect;

    private String base; // p. ej. https://onda.thelym.space (sin barra final)
    private boolean pageReady;
    private boolean mainFrameFailed;
    private String pendingShare;
    private int themeColor = 0xFF0B0B14;
    private boolean bound;

    private final ServiceConnection connection = new ServiceConnection() {
        @Override public void onServiceConnected(ComponentName name, IBinder service) { }
        @Override public void onServiceDisconnected(ComponentName name) { }
    };

    // ------------------------------------------------------------------ ciclo de vida

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        current = new WeakReference<>(this);
        prefs = getSharedPreferences(PREFS, MODE_PRIVATE);

        // De borde a borde: la app pinta detrás de las barras y se separa de ellas con relleno.
        WindowCompat.setDecorFitsSystemWindows(getWindow(), false);
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            getWindow().setNavigationBarContrastEnforced(false);
            getWindow().setStatusBarContrastEnforced(false);
        }
        setContentView(R.layout.activity_main);

        root = findViewById(R.id.root);
        loading = findViewById(R.id.loading);
        setup = findViewById(R.id.setup);
        error = findViewById(R.id.error);
        web = findViewById(R.id.web);
        serverUrl = findViewById(R.id.server_url);
        setupMsg = findViewById(R.id.setup_msg);
        errorMsg = findViewById(R.id.error_msg);
        connect = findViewById(R.id.connect);

        ViewCompat.setOnApplyWindowInsetsListener(root, (v, insets) -> {
            Insets bars = insets.getInsets(WindowInsetsCompat.Type.systemBars() | WindowInsetsCompat.Type.displayCutout());
            Insets ime = insets.getInsets(WindowInsetsCompat.Type.ime());
            v.setPadding(bars.left, bars.top, bars.right, Math.max(bars.bottom, ime.bottom));
            return WindowInsetsCompat.CONSUMED;
        });
        applyThemeColor(themeColor);

        connect.setOnClickListener(v -> tryConnect());
        serverUrl.setOnEditorActionListener((v, actionId, event) -> {
            if (actionId == EditorInfo.IME_ACTION_GO) { tryConnect(); return true; }
            return false;
        });
        findViewById(R.id.retry).setOnClickListener(v -> loadApp());
        findViewById(R.id.change_server).setOnClickListener(v -> showSetup(base));

        setupWebView();

        // El servicio de reproducción vive mientras exista la app (notificación y controles del sistema).
        Intent svc = new Intent(this, PlaybackService.class);
        try { startService(svc); } catch (Exception ignored) { }
        bound = bindService(svc, connection, Context.BIND_AUTO_CREATE);

        pendingShare = sharedText(getIntent());
        base = prefs.getString(KEY_SERVER, null);
        if (base == null) showSetup(BuildConfig.DEFAULT_SERVER);
        else loadApp();
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        setIntent(intent);
        String text = sharedText(intent);
        if (text == null) return;
        if (pageReady) deliverShare(text);
        else pendingShare = text;
    }

    @Override
    protected void onPause() {
        super.onPause();
        // Importante: NO se llama a web.onPause() para que la música siga sonando en segundo plano.
        CookieManager.getInstance().flush();
    }

    @Override
    protected void onDestroy() {
        if (current.get() == this) current = new WeakReference<>(null);
        PlaybackService svc = PlaybackService.get();
        if (svc != null) svc.shutdown();
        if (bound) {
            try { unbindService(connection); } catch (Exception ignored) { }
            bound = false;
        }
        stopService(new Intent(this, PlaybackService.class));
        web.removeJavascriptInterface("OndaNative");
        web.destroy();
        io.shutdownNow();
        super.onDestroy();
    }

    @SuppressWarnings("deprecation")
    @Override
    public void onBackPressed() {
        if (setup.getVisibility() == View.VISIBLE && base != null && !mainFrameFailed) {
            showApp(); // cancelar "Cambiar servidor"
            return;
        }
        if (!pageReady || web.getVisibility() != View.VISIBLE) {
            moveTaskToBack(true);
            return;
        }
        // La interfaz cierra primero menús, diálogos y "Reproduciendo ahora"; si no queda nada, la app
        // pasa a segundo plano (la música sigue sonando, como en cualquier reproductor).
        web.evaluateJavascript("(window.__ondaBack && window.__ondaBack()) ? 1 : 0", value -> {
            if (!"1".equals(value)) moveTaskToBack(true);
        });
    }

    // ------------------------------------------------------------------ WebView

    @SuppressLint({"SetJavaScriptEnabled", "JavascriptInterface"})
    private void setupWebView() {
        WebView.setWebContentsDebuggingEnabled(BuildConfig.DEBUG);
        WebSettings s = web.getSettings();
        s.setJavaScriptEnabled(true);
        s.setDomStorageEnabled(true);
        s.setDatabaseEnabled(true);
        s.setMediaPlaybackRequiresUserGesture(false);
        s.setSupportZoom(false);
        s.setBuiltInZoomControls(false);
        s.setDisplayZoomControls(false);
        s.setTextZoom(100);
        s.setUserAgentString(s.getUserAgentString() + " OndaApp/" + BuildConfig.VERSION_NAME);

        CookieManager cm = CookieManager.getInstance();
        cm.setAcceptCookie(true);
        cm.setAcceptThirdPartyCookies(web, true);

        web.setBackgroundColor(themeColor);
        web.setOverScrollMode(View.OVER_SCROLL_NEVER);
        web.setVerticalScrollBarEnabled(false);
        web.setHorizontalScrollBarEnabled(false);
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            // Mantener el proceso de la interfaz con prioridad alta aunque la app no se vea (audio).
            web.setRendererPriorityPolicy(WebView.RENDERER_PRIORITY_IMPORTANT, false);
        }
        web.addJavascriptInterface(new Bridge(), "OndaNative");
        web.setWebChromeClient(new WebChromeClient());
        web.setWebViewClient(new WebViewClient() {
            @Override
            public boolean shouldOverrideUrlLoading(WebView view, WebResourceRequest request) {
                Uri uri = request.getUrl();
                if (isOwnServer(uri)) return false;
                openExternal(uri);
                return true;
            }

            @Override
            public void onPageFinished(WebView view, String url) {
                if (mainFrameFailed || !isOwnServer(Uri.parse(url))) return;
                pageReady = true;
                showApp();
                if (pendingShare != null) {
                    String text = pendingShare;
                    pendingShare = null;
                    main.postDelayed(() -> deliverShare(text), 600);
                }
            }

            @Override
            public void onReceivedError(WebView view, WebResourceRequest request, WebResourceError err) {
                if (request.isForMainFrame()) showError(describe(err.getErrorCode(), String.valueOf(err.getDescription())));
            }

            @Override
            public void onReceivedHttpError(WebView view, WebResourceRequest request, WebResourceResponse response) {
                if (request.isForMainFrame() && response.getStatusCode() >= 500) {
                    showError("El servidor respondió con un error " + response.getStatusCode()
                        + ". ¿Está encendido el servicio Onda?");
                }
            }

            @SuppressLint("WebViewClientOnReceivedSslError")
            @Override
            public void onReceivedSslError(WebView view, SslErrorHandler handler, SslError err) {
                handler.cancel();
                showError("El certificado HTTPS del servidor no es válido. Revisa Caddy o usa http:// con la IP de casa.");
            }
        });
    }

    private boolean isOwnServer(Uri uri) {
        if (base == null || uri == null) return false;
        Uri b = Uri.parse(base);
        return b.getHost() != null && b.getHost().equalsIgnoreCase(uri.getHost()) && b.getPort() == uri.getPort();
    }

    private void openExternal(Uri uri) {
        try {
            Intent i = "intent".equals(uri.getScheme())
                ? Intent.parseUri(uri.toString(), Intent.URI_INTENT_SCHEME)
                : new Intent(Intent.ACTION_VIEW, uri);
            i.addCategory(Intent.CATEGORY_BROWSABLE);
            startActivity(i);
        } catch (ActivityNotFoundException | java.net.URISyntaxException ignored) {
        }
    }

    private void loadApp() {
        if (base == null) { showSetup(BuildConfig.DEFAULT_SERVER); return; }
        pageReady = false;
        mainFrameFailed = false;
        error.setVisibility(View.GONE);
        setup.setVisibility(View.GONE);
        loading.setVisibility(View.VISIBLE);
        String url = base + "/";
        if (pendingShare != null) {
            url = base + "/share?text=" + Uri.encode(pendingShare);
            pendingShare = null;
        }
        web.loadUrl(url);
    }

    private void deliverShare(String text) {
        web.evaluateJavascript("window.__ondaShare && window.__ondaShare(" + JSONObject.quote(text) + ")", null);
    }

    private static String sharedText(Intent intent) {
        if (intent == null || !Intent.ACTION_SEND.equals(intent.getAction())) return null;
        String text = intent.getStringExtra(Intent.EXTRA_TEXT);
        if (text == null) text = intent.getStringExtra(Intent.EXTRA_SUBJECT);
        if (text == null || text.trim().isEmpty()) return null;
        // Que no se vuelva a procesar al girar la pantalla o reabrir desde recientes.
        intent.setAction(Intent.ACTION_MAIN);
        return text.trim();
    }

    // ------------------------------------------------------------------ pantallas nativas

    private void showApp() {
        loading.setVisibility(View.GONE);
        setup.setVisibility(View.GONE);
        error.setVisibility(View.GONE);
        web.setVisibility(View.VISIBLE);
        hideKeyboard();
    }

    private void showSetup(String prefill) {
        setup.setVisibility(View.VISIBLE);
        loading.setVisibility(View.GONE);
        error.setVisibility(View.GONE);
        setupMsg.setVisibility(View.GONE);
        connect.setEnabled(true);
        connect.setText(R.string.connect);
        serverUrl.setText(prefill != null ? prefill : BuildConfig.DEFAULT_SERVER);
        serverUrl.setSelection(serverUrl.getText().length());
    }

    private void showError(String message) {
        mainFrameFailed = true;
        pageReady = false;
        errorMsg.setText(message);
        error.setVisibility(View.VISIBLE);
        loading.setVisibility(View.GONE);
        setup.setVisibility(View.GONE);
        web.setVisibility(View.INVISIBLE);
    }

    private static String describe(int code, String fallback) {
        switch (code) {
            case WebViewClient.ERROR_HOST_LOOKUP:
                return "No se encuentra el dominio. Revisa tu conexión a Internet o el DNS del servidor.";
            case WebViewClient.ERROR_CONNECT:
                return "El servidor no responde. Comprueba que está encendido y que el router reenvía los puertos.";
            case WebViewClient.ERROR_TIMEOUT:
                return "El servidor tarda demasiado en responder.";
            case WebViewClient.ERROR_FAILED_SSL_HANDSHAKE:
                return "No se pudo establecer la conexión segura (HTTPS).";
            default:
                return fallback;
        }
    }

    private void hideKeyboard() {
        InputMethodManager imm = (InputMethodManager) getSystemService(INPUT_METHOD_SERVICE);
        if (imm != null) imm.hideSoftInputFromWindow(root.getWindowToken(), 0);
    }

    /** Normaliza lo que escribe el usuario: añade el esquema y quita la barra final. */
    static String normalize(String raw) {
        String u = raw.trim();
        while (u.endsWith("/")) u = u.substring(0, u.length() - 1);
        if (u.isEmpty()) return null;
        if (!u.matches("(?i)^https?://.*")) {
            // IP o nombre local con puerto → http; dominio → https
            boolean local = u.matches("^[0-9.]+(:\\d+)?$") || u.matches("^[^.]+(:\\d+)?$") || u.matches(".*:\\d+$");
            u = (local ? "http://" : "https://") + u;
        }
        Uri p = Uri.parse(u);
        if (p.getHost() == null || p.getHost().isEmpty()) return null;
        return u;
    }

    private void tryConnect() {
        String url = normalize(serverUrl.getText().toString());
        if (url == null) {
            setupMsg.setText("Escribe la dirección del servidor");
            setupMsg.setVisibility(View.VISIBLE);
            return;
        }
        hideKeyboard();
        connect.setEnabled(false);
        connect.setText(R.string.connecting);
        setupMsg.setVisibility(View.GONE);
        io.execute(() -> {
            String problem = checkServer(url);
            main.post(() -> {
                if (isFinishing() || isDestroyed()) return;
                connect.setEnabled(true);
                connect.setText(R.string.connect);
                if (problem != null) {
                    setupMsg.setText(problem);
                    setupMsg.setVisibility(View.VISIBLE);
                    return;
                }
                boolean changed = !url.equals(base);
                base = url;
                prefs.edit().putString(KEY_SERVER, url).apply();
                if (changed) web.clearHistory();
                loadApp();
            });
        });
    }

    /** Comprueba /api/health. Devuelve null si es un servidor Onda o el motivo del fallo. */
    private static String checkServer(String url) {
        HttpURLConnection c = null;
        try {
            c = (HttpURLConnection) new URL(url + "/api/health").openConnection();
            c.setConnectTimeout(8000);
            c.setReadTimeout(8000);
            int code = c.getResponseCode();
            if (code != 200) return "El servidor respondió con el código " + code + ". ¿Es la dirección de Onda?";
            try (InputStream in = c.getInputStream(); Scanner sc = new Scanner(in, "UTF-8").useDelimiter("\\A")) {
                String body = sc.hasNext() ? sc.next() : "";
                if (!body.contains("\"ok\"")) return "Ahí responde algo, pero no parece un servidor Onda.";
            }
            return null;
        } catch (java.net.UnknownHostException e) {
            return "No se encuentra ese dominio.";
        } catch (javax.net.ssl.SSLException e) {
            return "Fallo de HTTPS: " + e.getMessage();
        } catch (java.net.SocketTimeoutException e) {
            return "El servidor no responde (tiempo agotado).";
        } catch (Exception e) {
            return "No se puede conectar: " + e.getMessage();
        } finally {
            if (c != null) c.disconnect();
        }
    }

    // ------------------------------------------------------------------ color del tema

    private void applyThemeColor(int color) {
        themeColor = color;
        root.setBackgroundColor(color);
        if (web != null) web.setBackgroundColor(color);
        getWindow().getDecorView().setBackgroundColor(color);
        boolean light = (0.299 * Color.red(color) + 0.587 * Color.green(color) + 0.114 * Color.blue(color)) > 160;
        WindowInsetsControllerCompat ctl = WindowCompat.getInsetsController(getWindow(), getWindow().getDecorView());
        ctl.setAppearanceLightStatusBars(light);
        ctl.setAppearanceLightNavigationBars(light);
    }

    // ------------------------------------------------------------------ órdenes desde Android

    /** Envía una orden al reproductor web (desde la notificación, pantalla de bloqueo o auriculares). */
    static void command(String cmd, long arg) {
        MainActivity a = current.get();
        if (a == null) return;
        a.main.post(() -> {
            if (a.web == null || !a.pageReady) return;
            a.web.evaluateJavascript("window.__ondaNative && window.__ondaNative.command('" + cmd + "'," + arg + ")", null);
        });
    }

    /** Lo que la interfaz web puede pedir a Android (window.OndaNative). Se llama desde otro hilo. */
    private class Bridge {
        @JavascriptInterface
        public void updateMetadata(String title, String artist, String album, String artworkUrl, long durationMs) {
            main.post(() -> {
                PlaybackService s = PlaybackService.get();
                if (s != null) s.setMetadata(title, artist, album, artworkUrl, durationMs);
            });
        }

        @JavascriptInterface
        public void updateState(boolean playing, long positionMs, long durationMs) {
            main.post(() -> {
                PlaybackService s = PlaybackService.get();
                if (s == null && playing) {
                    try { startService(new Intent(MainActivity.this, PlaybackService.class)); } catch (Exception ignored) { }
                    main.postDelayed(() -> {
                        PlaybackService later = PlaybackService.get();
                        if (later != null) later.setState(playing, positionMs, durationMs);
                    }, 300);
                } else if (s != null) {
                    s.setState(playing, positionMs, durationMs);
                }
            });
        }

        @JavascriptInterface
        public void setThemeColor(String css) {
            main.post(() -> {
                try { applyThemeColor(Color.parseColor(css.trim())); } catch (Exception ignored) { }
            });
        }

        @JavascriptInterface
        public void openServerSettings() {
            main.post(() -> showSetup(base));
        }

        @JavascriptInterface
        public String version() {
            return BuildConfig.VERSION_NAME;
        }
    }
}
