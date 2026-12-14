package space.thelym.onda;

import android.content.Context;
import android.graphics.*;
import android.os.SystemClock;
import android.util.Base64;
import android.view.View;
import android.widget.Toast;
import androidx.media3.common.util.UnstableApi;
import org.json.JSONObject;
import java.util.Arrays;
import okhttp3.Call;

/** Una muestra de espectro cada 40 ms, interpolada según el reloj de Media3. */
@UnstableApi
final class RhythmView extends View {
    static final String[] STYLES={"Prisma", "Espejo", "Órbita", "Matriz LED", "Cápsulas", "Vúmetro", "Túnel", "Horizonte", "Doble hélice", "Agujero negro", "Nebulosa", "Onda de luz", "Supernova", "Desactivado"};
    static final int OFF=STYLES.length-1;
    final int style;
    private final PlaybackService music;
    private final int track;
    private final double[] levels=new double[49];
    private final Paint brush=new Paint(Paint.ANTI_ALIAS_FLAG);
    private final int[] palette=new int[49];
    private final byte[][] blocks=new byte[2][];
    private final int[] indexes={-1,-1};
    private Call pending;
    private long retryAt;
    private boolean warned;
    private Canvas target;
    private LinearGradient shade;

    RhythmView(Context context, PlaybackService music, int track, int style, int accent) {
        super(context);
        this.music=music;
        this.track=track;
        this.style=style;
        brush.setStrokeCap(Paint.Cap.ROUND);
        for (int i=0;i<49;i++) {
            float t=i/24f;
            int a=t<1?accent:0xFF9078FF, b=t<1?0xFF9078FF:0xFFFF83BB;
            if (t>=1) t-=1;
            palette[i]=Color.rgb((int)(Color.red(a)*(1-t)+Color.red(b)*t),
                (int)(Color.green(a)*(1-t)+Color.green(b)*t),(int)(Color.blue(a)*(1-t)+Color.blue(b)*t));
        }
        setContentDescription("Visualizador · "+STYLES[style]);
    }

    private void load(int part) {
        if (pending!=null || music.api==null || SystemClock.elapsedRealtime()<retryAt) return;
        pending=music.api.request("GET","tracks/"+track+"/spectrum?part="+part,null,value->{
            pending=null;
            if (!isAttachedToWindow()) return;
            try {
                JSONObject result=(JSONObject)value;
                if (result.getInt("stride")!=49 || result.getInt("fps")!=25 || result.getInt("part")!=part)
                    throw new IllegalArgumentException();
                byte[] data=Base64.decode(result.getString("frames"),Base64.DEFAULT);
                if (data.length%49!=0) throw new IllegalArgumentException();
                blocks[part%2]=data;
                indexes[part%2]=part;
                invalidate();
            } catch (Exception ex) { unavailable(); }
        },(code,msg)->{ pending=null; if (isAttachedToWindow()) unavailable(); });
    }

    private void unavailable() {
        retryAt=SystemClock.elapsedRealtime()+15000;
        if (!warned) Toast.makeText(getContext(),"Espectro no disponible. El audio continúa.",Toast.LENGTH_SHORT).show();
        warned=true;
    }

    @Override protected void onDetachedFromWindow() {
        if (pending!=null) pending.cancel();
        pending=null;
        super.onDetachedFromWindow();
    }

    @Override protected void onSizeChanged(int w,int h,int oldW,int oldH) {
        if (h>0) shade=new LinearGradient(0,h*.48f,0,h,0x00050916,0xEF050916,Shader.TileMode.CLAMP);
    }

    @Override protected void onDraw(Canvas canvas) {
        if (music.player==null || music.current()==null || music.current().optInt("id")!=track) return;
        long ms=Math.max(0,music.player.getCurrentPosition());
        int part=(int)(ms/60000), slot=part%2;
        if (indexes[slot]!=part) {
            Arrays.fill(levels,0);
            load(part);
        } else {
            byte[] data=blocks[slot];
            int frame=(int)(ms%60000/40)*49;
            double f=ms%40/40.0;
            for (int k=0;k<49;k++) {
                int i=frame+k;
                double a=i<data.length?(data[i]&255):0;
                double b=i+49<data.length?(data[i+49]&255):a;
                levels[k]=(a+(b-a)*f)/255;
            }
            if (ms%60000>54000 && music.player.getDuration()>(part+1)*60000L && indexes[1-slot]!=part+1)
                load(part+1);
        }
        target=canvas;
        int w=getWidth(), h=getHeight();
        boolean scene=style==2 || style==6 || style>=9 && style!=11;
        canvas.save();
        if (scene) canvas.drawColor(0xFF070815);
        else {
            brush.setAlpha(255);
            brush.setShader(shade);
            canvas.drawRect(0,0,w,h,brush);
            brush.setShader(null);
            canvas.translate(w*.04f,h*.62f);
        }
        drawScene(style,scene?w:w*.92,scene?h:h*.35,ms*.001,levels);
        canvas.restore();
        target=null;
        if (music.player.isPlaying() && isShown()) postInvalidateDelayed(32);
    }

    private void ink(double color,double opacity) {
        int base=color==-1?0xFFFF9E54:color==-2?0xFFFFF1D9:color==-3?0xFF010108:color==-4?0xFFFF5569:
            palette[(int)Math.round(Math.max(0,Math.min(1,color))*48)];
        brush.setColor(base);
        brush.setAlpha((int)(255*Math.min(1,Math.max(0,opacity))));
    }
    private void dot(double x,double y,double radius,double color,double opacity) {
        ink(color,opacity);
        target.drawCircle((float)x,(float)y,(float)radius,brush);
    }
    private void line(double x,double y,double x2,double y2,double width,double color,double opacity) {
        ink(color,opacity);
        brush.setStrokeWidth((float)Math.max(1,width));
        target.drawLine((float)x,(float)y,(float)x2,(float)y2,brush);
    }

    private void drawScene(int style, double w, double h, double time, double[] v) {
        double cx=w*.5, cy=h*.5, d=Math.min(w,h), tau=6.28318530718;
        double bass=0, energy=0, beat=v[48];
        for (int i=0;i<48;i++) {
            energy+=v[i]/48;
            if (i<15) bass=Math.max(bass,v[i]);
        }
        double kick=.57*beat+.43*bass;
        if (style==9) {
            // Disco de acreción inclinado. El borde interior y la luz responden a los graves.
            double r=d*(.124+.032*kick);
            for (int i=1;i<138;i++) {
                double a=i*2.39996, t=(i*.618+time*.032)%1;
                double dist=d*(.86-.67*t);
                double x=cx+Math.cos(a)*dist, y=cy+Math.sin(a)*dist;
                dot(x,y,d*(.0011+.002*v[i%48]),.33+.65*t,.22+.68*v[i%48]);
            }
            for (int i=16;i>0;i--)
                dot(cx,cy,r*(1+i*.11),-1,.014+kick*.008);
            for (int j=0;j<2;j++) {
                if (j==1) {
                    dot(cx,cy,r*1.065,-1,.86);
                    dot(cx,cy,r*1.032,-2,.93);
                    dot(cx,cy,r,-3,1);
                }
                for (int k=0;k<11;k++) {
                    double orbit=r*(1.17+k*.205+.18*v[4*k]);
                    double px=0,py=0;
                    for (int i=0;i<=70;i++) {
                        double a=(i/70.0+j+1)*tau*.5;
                        double x=Math.cos(a)*orbit;
                        double bend=j==0?Math.exp(-x*x/(r*r*1.6))*r*.93:0;
                        double y=Math.sin(a)*orbit*(.12+.03*energy)-bend-.18*x;
                        double shimmer=.5+.5*Math.cos(a*4+k-time*(4+kick));
                        if (i>0) line(px,py,cx+x,cy+y,d*(.0025+.004*shimmer),
                            k<2?-2:k<6?-1:-4,(.25+.74*shimmer)*(1-.057*k));
                        px=cx+x; py=cy+y;
                    }
                }
            }
            return;
        }
        if (style==10 || style==12) {
            // Nube orbital o partículas radiales que se expanden con cada ataque.
            for (int i=1;i<=360;i++) {
                double f=v[i%48], u=(i*.618034+time*(style==10?.014:.18))%1;
                double a=i*2.39996+time*.22+(style==10?u*5.2:0);
                double radius=d*(.025+u*.36+kick*.055+f*.044);
                double x=cx+Math.cos(a)*radius, y=cy+Math.sin(a)*radius;
                double color=.5+.5*Math.sin(i*.27+time*.36);
                if (style==10) {
                    dot(x,y,d*(.014+.052*f),color,.018+.08*f);
                    dot(x,y,d*(.0016+.004*f),color,.24+.7*f);
                } else {
                    double end=radius+d*(.006+beat*.062)*f;
                    line(x,y,cx+Math.cos(a)*end,cy+Math.sin(a)*end,d*.004,color,(1-u)*(.23+.77*f));
                }
            }
            dot(cx,cy,d*(.018+.046*kick),-2,.35+.55*beat);
            return;
        }
        if (style==11) {
            for (int k=0;k<6;k++) {
                double px=0,py=cy;
                for (int i=0;i<96;i++) {
                    double t=i/95.0;
                    double amp=v[i/2]*.32+energy*.10;
                    double y=cy+h*amp*Math.sin(t*tau*2.5-time*3+k*.68)*Math.sin(t*tau*.5);
                    line(px,py,t*w,y,d*(k==2?.019:.008),k*.2,k==2?1:.54);
                    px=t*w; py=y;
                }
            }
            return;
        }
        if (style==2 || style==6) {
            int rings=style==2?1:6;
            for (int j=0;j<rings;j++) {
                double r=d*(style==2?.22+kick*.037:.06+.062*j+kick*.02);
                for (int i=0;i<96;i++) {
                    double a=i*tau/96+time*.12+j*.077;
                    double level=v[i<48?i:95-i];
                    double len=d*(.006+level*(style==2?.19:.047));
                    double x=Math.cos(a),y=Math.sin(a);
                    line(cx+x*r,cy+y*r,cx+x*(r+len),cy+y*(r+len),d*(style==2?.009:.005),
                         .5+.5*Math.sin(a+j*.6),.42+.58*level);
                }
            }
            return;
        }
        double step=w/48;
        for (int i=0;i<48;i++) {
            double t=i/47.0, x=(i+.5)*step, level=v[i], top=h*(.94-.86*level);
            if (style==0) {
                line(x,h*.94,x,top,step*.68,t,.95);
                dot(x,top,step*.24,-2,.75);
            } else if (style==1) {
                double dy=h*(.018+.412*v[Math.abs(2*i-47)]);
                line(x,cy-dy,x,cy+dy,step*.64,t,1);
            } else if (style==3 || style==5) {
                int cells=style==3?15:10;
                for (int j=0;j<cells;j++) {
                    double y=h*(.92-.83*j/cells);
                    double hue=style==3?t:(j>=8?-4:j>=6?-1:0);
                    line(x-step*.24,y,x+step*.24,y,Math.min(step*.32,h*.60/cells),hue,
                         level*cells>j?1:.105);
                }
            } else if (style==4) {
                double span=level*h*.34;
                line(x,cy-span,x,cy+span,step*.74,1-t,.93);
                dot(x,cy-span-step*.65,step*.28,-2,.3+.66*level);
            } else if (style==7) {
                double y=h*(.68-.59*level);
                line(x,y,x,h*.68,step*.82,t,.93);
                line(x,h*.72,x,h*(.72+.24*level),step*.78,t,.27);
            } else if (style==8) {
                double dy=h*(.13+.28*level)*Math.sin(t*tau*1.7-time*2);
                line(x,cy-dy,x,cy+dy,step*.22,t,.55);
                dot(x,cy-dy,step*.35,t,1);
                dot(x,cy+dy,step*.35,1-t,1);
            }
        }
    }
}
