using System.Text.Json.Nodes;
using System.Windows;
using System.Windows.Media;
using System.Windows.Threading;

namespace Onda;

/// <summary>El tiempo de LibVLC marca el frame tanto al reproducir como al saltar.</summary>
internal sealed class RhythmView : FrameworkElement
{
    internal static readonly string[] Styles = ["Prisma", "Espejo", "Órbita", "Matriz LED", "Cápsulas", "Vúmetro", "Túnel", "Horizonte", "Doble hélice", "Agujero negro", "Nebulosa", "Onda de luz", "Supernova", "Desactivado"];
    internal static int Off => Styles.Length - 1;
    private readonly OndaApi api;
    private readonly Playback audio;
    private readonly int id, mode;
    private readonly Action<string> warn;
    private readonly DispatcherTimer timer = new() { Interval=TimeSpan.FromMilliseconds(33) };
    private readonly int[] indexes = [-1,-1];
    private readonly byte[][] blocks = [[],[]];
    private readonly double[] bands = new double[49];
    private readonly Brush[,] palette = new Brush[53,33];
    private readonly Dictionary<(Brush,int),Pen> pens = new();
    private readonly Brush shade = new LinearGradientBrush(Colors.Transparent,Color.FromArgb(239,5,9,22),90);
    private DrawingContext target = null!;
    private long retryAt, anchor, lastPosition=-1;
    private bool pending, warned;
    private CancellationTokenSource? lifetime;

    internal RhythmView(OndaApi api, Playback audio, int id, int mode, Color accent, Action<string> warn)
    {
        this.api=api;
        this.audio=audio;
        this.id=id;
        this.mode=mode;
        this.warn=warn;
        ClipToBounds=true;
        var colors = new[] { Color.FromRgb(255,158,84), Color.FromRgb(255,241,217),
            Color.FromRgb(1,1,8), Color.FromRgb(255,85,105) };
        for (int i=0;i<53;i++)
        {
            double t = i<=24?i/24d:(i-24)/24d;
            var middle=Color.FromRgb(144,120,255);
            Color a=i<=24?accent:middle, b=i<=24?middle:Color.FromRgb(255,131,187);
            Color c=i>48?colors[i-49]:Color.FromRgb((byte)(a.R+(b.R-a.R)*t),
                (byte)(a.G+(b.G-a.G)*t),(byte)(a.B+(b.B-a.B)*t));
            for (int k=0;k<=32;k++)
            {
                var brush=new SolidColorBrush(Color.FromArgb((byte)(255*k/32),c.R,c.G,c.B));
                brush.Freeze();
                palette[i,k]=brush;
            }
        }
        timer.Tick+=(_,_)=>{
            if (IsVisible && audio.Current.Int("id")==id && (audio.Active || lastPosition!=audio.Position))
                InvalidateVisual();
        };
        Loaded+=(_,_)=>{ lifetime=new CancellationTokenSource(); timer.Start(); InvalidateVisual(); };
        Unloaded+=(_,_)=>{ timer.Stop(); lifetime?.Cancel(); lifetime?.Dispose(); lifetime=null; };
    }

    private async void Fetch(int part)
    {
        if (pending || lifetime==null || Environment.TickCount64<retryAt) return;
        var token=lifetime.Token;
        pending=true;
        try
        {
            var json=await api.Send($"tracks/{id}/spectrum?part={part}",token:token);
            if (token.IsCancellationRequested) return;
            if (json.Int("part")!=part || json.Int("stride")!=49 || json.Int("fps")!=25)
                throw new FormatException();
            byte[] data=Convert.FromBase64String(json.Str("frames"));
            if (data.Length%49!=0) throw new FormatException();
            blocks[part%2]=data;
            indexes[part%2]=part;
            InvalidateVisual();
        }
        catch (Exception) when (token.IsCancellationRequested) { }
        catch (Exception)
        {
            retryAt=Environment.TickCount64+15000;
            if (!warned) warn("Espectro no disponible. El audio continúa.");
            warned=true;
        }
        finally { pending=false; }
    }

    protected override void OnRender(DrawingContext dc)
    {
        if (audio.Current.Int("id")!=id) return;
        long ms=audio.Position, now=Environment.TickCount64;
        if (ms!=lastPosition || !audio.Active) { lastPosition=ms; anchor=now; }
        else ms+=Math.Min(290,now-anchor);
        int part=(int)(ms/60000), slot=part%2;
        if (indexes[slot]!=part)
        {
            Array.Clear(bands);
            Fetch(part);
        }
        else
        {
            var data=blocks[slot];
            int frame=(int)(ms%60000/40)*49;
            double f=ms%40/40d;
            for (int k=0;k<49;k++)
            {
                int i=frame+k;
                double a=i<data.Length?data[i]:0, b=i+49<data.Length?data[i+49]:a;
                bands[k]=(a+(b-a)*f)/255;
            }
            if (ms%60000>54000 && audio.Duration>(part+1)*60000L && indexes[1-slot]!=part+1)
                Fetch(part+1);
        }
        Draw(dc,ms,bands);
    }

    internal void Draw(DrawingContext dc,long ms,double[] levels)
    {
        target=dc;
        double w=ActualWidth, h=ActualHeight;
        bool scene=mode is 2 or 6 or 9 or 10 or 12;
        if (scene) dc.DrawRectangle(ink(-3,1),null,new Rect(0,0,w,h));
        else
        {
            dc.DrawRectangle(shade,null,new Rect(0,h*.48,w,h*.52));
            dc.PushTransform(new TranslateTransform(w*.04,h*.62));
        }
        drawScene(mode,scene?w:w*.92,scene?h:h*.35,ms*.001,levels);
        if (!scene) dc.Pop();
        target=null!;
    }

    private Brush ink(double c,double alpha) =>
        palette[c<0?48-(int)c:(int)Math.Round(Math.Clamp(c,0,1)*48),(int)Math.Round(Math.Clamp(alpha,0,1)*32)];
    private void dot(double x,double y,double r,double c,double alpha) =>
        target.DrawEllipse(ink(c,alpha),null,new Point(x,y),r,r);
    private void line(double x,double y,double x2,double y2,double width,double c,double alpha)
    {
        var key=(ink(c,alpha),Math.Max(2,(int)Math.Round(width*4)));
        if (!pens.TryGetValue(key,out Pen? pen))
        {
            pen=new Pen(key.Item1,key.Item2/4d) { StartLineCap=PenLineCap.Round, EndLineCap=PenLineCap.Round };
            pen.Freeze();
            if (pens.Count>4096) pens.Clear();
            pens[key]=pen;
        }
        target.DrawLine(pen,new Point(x,y),new Point(x2,y2));
    }

    private void drawScene(int style, double w, double h, double time, double[] v) {
        double cx=w*.5, cy=h*.5, d=Math.Min(w,h), tau=6.28318530718;
        double bass=0, energy=0, beat=v[48];
        for (int i=0;i<48;i++) {
            energy+=v[i]/48;
            if (i<15) bass=Math.Max(bass,v[i]);
        }
        double kick=.57*beat+.43*bass;
        if (style==9) {
            // Disco de acreción inclinado. El borde interior y la luz responden a los graves.
            double r=d*(.124+.032*kick);
            for (int i=1;i<138;i++) {
                double a=i*2.39996, t=(i*.618+time*.032)%1;
                double dist=d*(.86-.67*t);
                double x=cx+Math.Cos(a)*dist, y=cy+Math.Sin(a)*dist;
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
                        double x=Math.Cos(a)*orbit;
                        double bend=j==0?Math.Exp(-x*x/(r*r*1.6))*r*.93:0;
                        double y=Math.Sin(a)*orbit*(.12+.03*energy)-bend-.18*x;
                        double shimmer=.5+.5*Math.Cos(a*4+k-time*(4+kick));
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
                double x=cx+Math.Cos(a)*radius, y=cy+Math.Sin(a)*radius;
                double color=.5+.5*Math.Sin(i*.27+time*.36);
                if (style==10) {
                    dot(x,y,d*(.014+.052*f),color,.018+.08*f);
                    dot(x,y,d*(.0016+.004*f),color,.24+.7*f);
                } else {
                    double end=radius+d*(.006+beat*.062)*f;
                    line(x,y,cx+Math.Cos(a)*end,cy+Math.Sin(a)*end,d*.004,color,(1-u)*(.23+.77*f));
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
                    double y=cy+h*amp*Math.Sin(t*tau*2.5-time*3+k*.68)*Math.Sin(t*tau*.5);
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
                    double x=Math.Cos(a),y=Math.Sin(a);
                    line(cx+x*r,cy+y*r,cx+x*(r+len),cy+y*(r+len),d*(style==2?.009:.005),
                         .5+.5*Math.Sin(a+j*.6),.42+.58*level);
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
                double dy=h*(.018+.412*v[Math.Abs(2*i-47)]);
                line(x,cy-dy,x,cy+dy,step*.64,t,1);
            } else if (style==3 || style==5) {
                int cells=style==3?15:10;
                for (int j=0;j<cells;j++) {
                    double y=h*(.92-.83*j/cells);
                    double hue=style==3?t:(j>=8?-4:j>=6?-1:0);
                    line(x-step*.24,y,x+step*.24,y,Math.Min(step*.32,h*.60/cells),hue,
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
                double dy=h*(.13+.28*level)*Math.Sin(t*tau*1.7-time*2);
                line(x,cy-dy,x,cy+dy,step*.22,t,.55);
                dot(x,cy-dy,step*.35,t,1);
                dot(x,cy+dy,step*.35,1-t,1);
            }
        }
    }
}
