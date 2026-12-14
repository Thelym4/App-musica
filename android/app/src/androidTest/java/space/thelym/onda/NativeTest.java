package space.thelym.onda;

import android.app.Instrumentation;
import android.content.Context;
import android.content.Intent;
import android.graphics.Bitmap;
import android.os.SystemClock;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;

import androidx.media3.common.Player;
import androidx.media3.common.util.UnstableApi;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;

import org.junit.Test;
import org.junit.runner.RunWith;

import java.io.File;
import java.io.FileOutputStream;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.BooleanSupplier;

import okhttp3.mockwebserver.Dispatcher;
import okhttp3.mockwebserver.MockResponse;
import okhttp3.mockwebserver.MockWebServer;
import okhttp3.mockwebserver.RecordedRequest;
import okio.Buffer;
import static org.junit.Assert.*;

@UnstableApi
@RunWith(AndroidJUnit4.class)
public class NativeTest {
    private final Instrumentation test=InstrumentationRegistry.getInstrumentation();

    private static View find(View view, String name) {
        if (view instanceof TextView && name.contentEquals(((TextView)view).getText())) return view;
        if (name.contentEquals(String.valueOf(view.getContentDescription()))) return view;
        if (view instanceof ViewGroup) {
            ViewGroup group=(ViewGroup)view;
            for (int i=0;i<group.getChildCount();i++) {
                View found=find(group.getChildAt(i),name);
                if (found!=null) return found;
            }
        }
        return null;
    }

    private void await(String name, BooleanSupplier condition) {
        long end=SystemClock.elapsedRealtime()+20000;
        AtomicBoolean ok=new AtomicBoolean();
        while (SystemClock.elapsedRealtime()<end) {
            test.runOnMainSync(()->ok.set(condition.getAsBoolean()));
            if (ok.get()) return;
            SystemClock.sleep(120);
        }
        fail(name);
    }

    // WAV PCM mono de 30 segundos, generado en la propia prueba.
    private static byte[] audio() {
        int count=30*16000;
        ByteBuffer b=ByteBuffer.allocate(count+44).order(ByteOrder.LITTLE_ENDIAN);
        b.putInt(0x46464952).putInt(count+36).putInt(0x45564157).putInt(0x20746d66);
        b.putInt(16).putShort((short)1).putShort((short)1).putInt(8000).putInt(16000);
        b.putShort((short)2).putShort((short)16).putInt(0x61746164).putInt(count);
        return b.array();
    }

    private void capture(String name) throws Exception {
        File dir=test.getTargetContext().getExternalFilesDir(null);
        Bitmap bmp=test.getUiAutomation().takeScreenshot();
        try (FileOutputStream stream=new FileOutputStream(new File(dir,name+".png"))) {
            bmp.compress(Bitmap.CompressFormat.PNG,100,stream);
        }
    }

    @Test public void opensHomePlaysAndSeeks() throws Exception {
        Context ctx=test.getTargetContext();
        try (MockWebServer mock=new MockWebServer()) {
            String song="{\"id\":7,\"title\":\"Mar abierto\",\"artist\":\"Brisa\",\"album\":\"Pleamar\",\"duration\":30}";
            AtomicBoolean download=new AtomicBoolean(), analysed=new AtomicBoolean();
            mock.setDispatcher(new Dispatcher() {
                @Override public MockResponse dispatch(RecordedRequest req) {
                    switch (req.getRequestUrl().encodedPath()) {
                        case "/api/auth/me": return new MockResponse().setBody("{\"authenticated\":true}");
                        case "/api/tracks/7/spectrum":
                            byte[] frames=new byte[49*750];
                            for (int i=0;i<frames.length;i++) frames[i]=(byte)(i%225);
                            analysed.set(true);
                            return new MockResponse().setBody("{\"part\":0,\"fps\":25,\"stride\":49,\"frames\":\""+
                                android.util.Base64.encodeToString(frames,android.util.Base64.NO_WRAP)+"\"}");
                        case "/api/versions":
                            return new MockResponse().setBody("{\"page\":1,\"sources\":[\"YouTube\",\"SoundCloud\"],\"items\":["+
                                "{\"source\":\"YouTube\",\"kind\":\"En directo\",\"title\":\"Mar abierto en directo\",\"artist\":\"Brisa\",\"duration\":202,\"url\":\"https://www.youtube.com/watch?v=abcdefghijk\"},"+
                                "{\"source\":\"SoundCloud\",\"kind\":\"Remix\",\"title\":\"Mar abierto Remix\",\"duration\":252,\"artist\":\"Costa\",\"url\":\"https://soundcloud.com/brisa/mar\"}]}");
                        case "/api/downloads":
                            if ("POST".equals(req.getMethod())) download.set(true);
                            return new MockResponse().setBody("[]");
                        case "/api/home": return new MockResponse().setBody("{\"recent_added\":["+song+"],\"albums\":[{\"name\":\"Pleamar\",\"artist\":\"Brisa\"},{\"name\":\"Luz\",\"artist\":\"Costa\"}]}");
                        case "/api/tracks/7/stream":
                            byte[] bytes=audio();
                            String range=req.getHeader("Range");
                            int start=range==null ? 0 : Integer.parseInt(range.substring(6).split("-")[0]);
                            MockResponse audio=new MockResponse().addHeader("Content-Type","audio/wav")
                                .addHeader("Accept-Ranges","bytes").setBody(new Buffer().write(bytes,start,bytes.length-start));
                            if (range!=null) audio.setResponseCode(206).addHeader("Content-Range","bytes "+start+"-"+(bytes.length-1)+"/"+bytes.length);
                            return audio;
                        case "/api/tracks/7/lyrics": return new MockResponse().setBody("{\"synced\":\"[00:00.0]Mar\\n[00:18.00]Horizonte\"}");
                        default: return new MockResponse().setBody("{\"ok\":true}");
                    }
                }
            });
            mock.start();
            ctx.getSharedPreferences("onda",0).edit().clear().putString("server",mock.url("/").toString()).commit();
            MainActivity a=(MainActivity)test.startActivitySync(new Intent(ctx,MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
            try {
                View root=a.getWindow().getDecorView();
                await("Inicio",()->find(root,"Mar abierto")!=null && find(root,"Reproducir")!=null);
                test.waitForIdleSync();
                capture("Inicio");
                test.runOnMainSync(()->find(root,"Reproducir").performClick());
                await("Audio Media3",()->PlaybackService.get().player.getPlaybackState()==Player.STATE_READY);
                test.runOnMainSync(()->{
                    ctx.getSharedPreferences("onda",0).edit().putInt("visual",9).apply();
                    View title=find(root,"Pausar");
                    assertNotNull(title);
                    ((View)title.getParent()).performClick();
                });
                await("Reproduciendo",()->find(root,"Letra")!=null);
                await("Análisis del audio",analysed::get);
                SystemClock.sleep(450);
                capture("Reproductor");
                test.runOnMainSync(()->{
                    assertNotNull(find(root,"Visualizador · Agujero negro"));
                    android.graphics.Canvas c=new android.graphics.Canvas(Bitmap.createBitmap(320,320,Bitmap.Config.ARGB_8888));
                    for (int i=0;i<RhythmView.OFF;i++) {
                        RhythmView v=new RhythmView(a,PlaybackService.get(),7,i,Design.MINT);
                        v.layout(0,0,320,320);
                        v.draw(c);
                    }
                });
                test.runOnMainSync(()->find(root,"Letra").performClick());
                await("Letra",()->find(root,"Horizonte")!=null);
                test.runOnMainSync(()->find(root,"Horizonte").performClick());
                await("Salto",()->PlaybackService.get().player.getCurrentPosition()>=18000);
                test.runOnMainSync(()->a.onNewIntent(new Intent(Intent.ACTION_SEND).putExtra(Intent.EXTRA_TEXT,"Brisa Mar abierto")));
                await("Selector de versiones",()->find(root,"Mar abierto Remix")!=null);
                assertFalse(download.get());
                test.waitForIdleSync();
                capture("Versiones");
            } finally {
                test.runOnMainSync(()->{ PlaybackService.get().reset(); a.finish(); });
                ctx.stopService(new Intent(ctx,PlaybackService.class));
                ctx.getSharedPreferences("onda",0).edit().clear().commit();
            }
        }
    }
}
