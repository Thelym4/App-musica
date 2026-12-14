package space.thelym.onda;

import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.os.Handler;
import android.os.Looper;
import android.security.keystore.KeyGenParameterSpec;
import android.security.keystore.KeyProperties;
import android.util.Base64;
import android.util.LruCache;
import android.widget.ImageView;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;
import org.json.JSONTokener;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.security.KeyStore;
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;

import javax.crypto.Cipher;
import javax.crypto.KeyGenerator;
import javax.crypto.SecretKey;
import javax.crypto.spec.GCMParameterSpec;

import okhttp3.Call;
import okhttp3.Callback;
import okhttp3.Cookie;
import okhttp3.HttpUrl;
import okhttp3.MediaType;
import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.RequestBody;
import okhttp3.Response;

/** Una instancia por conexión. Ni la clave ni la cookie viajan en la URL. */
final class OndaApi {
    static final OkHttpClient HTTP = new OkHttpClient.Builder()
        .connectTimeout(10, TimeUnit.SECONDS).readTimeout(40, TimeUnit.SECONDS)
        .followRedirects(false).followSslRedirects(false).build();
    private static final Handler MAIN = new Handler(Looper.getMainLooper());
    private static final MediaType JSON = MediaType.get("application/json; charset=utf-8");
    final String base;
    final OkHttpClient client;
    private final SharedPreferences prefs;
    private volatile String session = "";
    private final LruCache<String,Bitmap> images = new LruCache<>(20 * 1024 * 1024) {
        @Override protected int sizeOf(String key, Bitmap value) { return value.getByteCount(); }
    };

    OndaApi(Context context, String input) {
        prefs = context.getSharedPreferences("onda", Context.MODE_PRIVATE);
        String value = input.trim();
        HttpUrl url = HttpUrl.get(value.contains("://") ? value : "https://" + value);
        if (!url.encodedPath().equals("/") || url.query()!=null || url.fragment()!=null ||
            !url.username().isEmpty() || !url.password().isEmpty())
            throw new IllegalArgumentException("Usa solo el dominio o la IP con el puerto");
        base = url.toString().replaceFirst("/$", "");
        if (base.equals(prefs.getString("server", ""))) {
            try { session = protect(prefs.getString("token", ""), false); }
            catch (Exception ignored) { prefs.edit().remove("token").apply(); }
        }
        client = HTTP.newBuilder().addInterceptor(chain -> {
            Request r = chain.request();
            if (!r.url().toString().startsWith(base + "/api/")) throw new IOException("Destino incorrecto");
            String token = session;
            if (!token.isEmpty()) r = r.newBuilder().header("Cookie", token).build();
            return chain.proceed(r);
        }).build();
    }

    private String protect(String value, boolean encrypt) throws Exception {
        if (value.isEmpty()) return "";
        String alias = "onda.session.v2";
        KeyStore store = KeyStore.getInstance("AndroidKeyStore");
        store.load(null);
        if (!store.containsAlias(alias)) {
            KeyGenerator gen = KeyGenerator.getInstance("AES", "AndroidKeyStore");
            gen.init(new KeyGenParameterSpec.Builder(alias,
                KeyProperties.PURPOSE_ENCRYPT | KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes("GCM").setEncryptionPaddings("NoPadding").build());
            gen.generateKey();
        }
        SecretKey key = (SecretKey) store.getKey(alias, null);
        Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
        if (encrypt) {
            cipher.init(Cipher.ENCRYPT_MODE, key);
            cipher.updateAAD(base.getBytes(StandardCharsets.UTF_8));
            return Base64.encodeToString(cipher.getIV(), Base64.NO_WRAP) + "." +
                Base64.encodeToString(cipher.doFinal(value.getBytes(StandardCharsets.UTF_8)), Base64.NO_WRAP);
        }
        String[] parts = value.split("\\.");
        cipher.init(Cipher.DECRYPT_MODE, key, new GCMParameterSpec(128, Base64.decode(parts[0], 0)));
        cipher.updateAAD(base.getBytes(StandardCharsets.UTF_8));
        return new String(cipher.doFinal(Base64.decode(parts[1], 0)), StandardCharsets.UTF_8);
    }

    void remember() {
        String encrypted = "";
        try { encrypted = protect(session, true); } catch (Exception ignored) { /* Sólo en memoria */ }
        prefs.edit().putString("server", base).putString("token", encrypted).apply();
    }

    void forget() {
        session = "";
        prefs.edit().remove("token").remove("server").apply();
        images.evictAll();
    }

    static JSONObject body(Object... fields) {
        JSONObject o = new JSONObject();
        try {
            for (int i=0; i<fields.length; i+=2) o.put((String)fields[i], fields[i+1]);
        } catch (JSONException e) { throw new IllegalArgumentException(e); }
        return o;
    }

    static String field(JSONObject row, String name) {
        return row == null || row.isNull(name) ? "" : row.optString(name);
    }

    interface Failure { void fail(int status, String reason); }

    Call request(String method, String path, JSONObject data, Consumer<Object> done, Failure failure) {
        RequestBody payload = ("GET".equals(method) || "DELETE".equals(method)) ? null :
            RequestBody.create(data == null ? "{}" : data.toString(), JSON);
        Request req = new Request.Builder().url(base + "/api/" + path).method(method, payload).build();
        Call call = client.newCall(req);
        call.enqueue(new Callback() {
            @Override public void onFailure(Call c, IOException ex) {
                if (!c.isCanceled()) MAIN.post(() -> failure.fail(0, "No se pudo conectar con Onda. Comprueba la red y la dirección."));
            }
            @Override public void onResponse(Call c, Response response) {
                try (Response r = response) {
                    Object result = new JSONTokener(r.body().string()).nextValue();
                    if (!r.isSuccessful()) {
                        String msg = result instanceof JSONObject ? field((JSONObject) result, "detail") : "";
                        MAIN.post(() -> failure.fail(r.code(), msg.isEmpty() ? "Error HTTP " + r.code() : msg));
                        return;
                    }
                    if (!(result instanceof JSONArray || result instanceof JSONObject)) throw new IOException();
                    if (path.equals("auth/login")) {
                        for (Cookie cookie : Cookie.parseAll(req.url(), r.headers())) {
                            if (cookie.name().equals("onda_session") && cookie.matches(req.url()))
                                session = "onda_session=" + cookie.value();
                        }
                    }
                    MAIN.post(() -> { if (!c.isCanceled()) done.accept(result); });
                } catch (Exception e) {
                    MAIN.post(() -> failure.fail(0, "Respuesta no válida. Comprueba que sea un servidor Onda."));
                }
            }
        });
        return call;
    }

    String cover(JSONObject row, boolean small) {
        String id = field(row, "cover");
        return id.matches("[a-zA-Z0-9]+") ? base+"/api/covers/"+id+(small?"?size=s":"") : "";
    }

    void image(ImageView target, JSONObject row, boolean small) {
        String url = cover(row, small);
        target.setTag(url);
        target.setImageResource(R.drawable.ic_logo);
        if (url.isEmpty()) return;
        Bitmap cached = images.get(url);
        if (cached != null) { target.setImageBitmap(cached); return; }
        client.newCall(new Request.Builder().url(url).build()).enqueue(new Callback() {
            @Override public void onFailure(Call call, IOException e) {}
            @Override public void onResponse(Call call, Response response) throws IOException {
                try (Response r = response) {
                    if (!r.isSuccessful()) return;
                    byte[] data = r.body().bytes();
                    BitmapFactory.Options opts = new BitmapFactory.Options();
                    opts.inJustDecodeBounds = true;
                    BitmapFactory.decodeByteArray(data, 0, data.length, opts);
                    opts.inJustDecodeBounds = false;
                    opts.inSampleSize = 1;
                    int limit = small ? 240 : 1080;
                    while (Math.max(opts.outHeight, opts.outWidth) / opts.inSampleSize > limit*1.5)
                        opts.inSampleSize *= 2;
                    Bitmap bmp = BitmapFactory.decodeByteArray(data, 0, data.length, opts);
                    if (bmp == null) return;
                    images.put(url, bmp);
                    MAIN.post(() -> { if (url.equals(target.getTag())) target.setImageBitmap(bmp); });
                }
            }
        });
    }
}
