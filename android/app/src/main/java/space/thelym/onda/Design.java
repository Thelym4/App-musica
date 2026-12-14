package space.thelym.onda;

import android.app.Activity;
import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.*;
import android.graphics.drawable.*;
import android.text.TextUtils;
import android.view.*;
import android.widget.*;
import androidx.core.graphics.PathParser;

abstract class Design extends Activity {
    static final int PAPER=0xFFF7F7FF, SOFT=0xFFB2B4C9, BG=0xFF0C0D16, PANEL=0xFF1B1D2D,
        MINT=0xFF6FE6CF, LILAC=0xFFBAA5FF, PINK=0xFFFF93B4, CLEAR=0x00000000;
    static final int FILL=-1, WRAP=-2;
    int accent = MINT;

    int dp(float x) { return Math.round(x*getResources().getDisplayMetrics().density); }
    LinearLayout.LayoutParams lp(int w,int h) { return new LinearLayout.LayoutParams(w,h); }
    LinearLayout.LayoutParams grow() { return new LinearLayout.LayoutParams(0,WRAP,1); }
    void pad(View v,int x,int y) { v.setPadding(dp(x),dp(y),dp(x),dp(y)); }

    LinearLayout box(boolean horizontal) {
        LinearLayout l=new LinearLayout(this);
        l.setOrientation(horizontal ? LinearLayout.HORIZONTAL : LinearLayout.VERTICAL);
        l.setGravity(horizontal ? Gravity.CENTER_VERTICAL : Gravity.START);
        return l;
    }

    GradientDrawable shape(int color,int radius) {
        GradientDrawable g=new GradientDrawable();
        g.setColor(color);
        g.setCornerRadius(dp(radius));
        return g;
    }

    void surface(View v,int background,int radius,Runnable onTap) {
        v.setBackground(new RippleDrawable(ColorStateList.valueOf(0x33FFFFFF),
            shape(background,radius),shape(PAPER,radius)));
        v.setOnClickListener(clicked -> onTap.run());
    }

    TextView label(String value,int sp,int color,boolean bold) {
        TextView t=new TextView(this);
        t.setText(value);
        t.setTextColor(color);
        t.setTextSize(sp);
        t.setTypeface(Typeface.create("sans-serif"+(bold?"-medium":""),Typeface.NORMAL));
        t.setIncludeFontPadding(false);
        t.setGravity(Gravity.CENTER_VERTICAL);
        t.setSingleLine(true);
        t.setEllipsize(TextUtils.TruncateAt.END);
        return t;
    }

    TextView heading(String text) {
        TextView v=label(text,20,PAPER,true);
        v.setPadding(dp(20),dp(22),dp(20),dp(12));
        return v;
    }

    TextView pill(String value,boolean primary,Runnable onTap) {
        TextView b=label(value,14,primary?BG:PAPER,true);
        b.setGravity(Gravity.CENTER);
        pad(b,17,0);
        b.setMinHeight(dp(44));
        surface(b,primary?accent:PANEL,24,onTap);
        return b;
    }

    EditText input(String hint,String value) {
        EditText e=new EditText(this);
        e.setSingleLine();
        e.setHint(hint);
        e.setText(value);
        e.setTextColor(PAPER);
        e.setTextSize(16);
        e.setHintTextColor(SOFT);
        e.setBackground(shape(PANEL,16));
        pad(e,16,15);
        return e;
    }

    View space(int size) {
        View v=new Space(this);
        v.setLayoutParams(lp(dp(size),dp(size)));
        return v;
    }

    ImageView cover(OndaApi api, org.json.JSONObject data,int size,boolean small) {
        ImageView v=new ImageView(this);
        v.setScaleType(ImageView.ScaleType.CENTER_CROP);
        v.setBackground(shape(PANEL,size>90?18:10));
        v.setClipToOutline(true);
        v.setLayoutParams(lp(dp(size),dp(size)));
        api.image(v,data,small);
        return v;
    }

    static final String HOME="M3 10 L12 3 21 10 V21 H15 V14 H9 V21 H3 Z",
        SEARCH="M17 10 A7 7 0 1 1 3 10 A7 7 0 1 1 17 10 M15 15 L21 21",
        LIBRARY="M4 4 V20 M9 4 V20 M14 5 L19 20",
        DOWN="M12 3 V15 M7 10 L12 15 17 10 M4 17 V21 H20 V17",
        PREFS="M3 7 H8 M12 7 H21 M3 17 H13 M17 17 H21 M8 5 H12 V9 H8 Z M13 15 H17 V19 H13 Z",
        BACK="M15 5 L8 12 15 19", QUEUE="M4 5 H20 M4 12 H20 M4 19 H13 M17 16 L21 19 17 22 Z",
        HEART="M12 21 L3.7 12 C-2 5 7 0 12 7 C17 0 26 5 20.3 12 Z",
        PLAY="M6 4 L20 12 6 20 Z", PAUSE="M6 4 H10 V20 H6 Z M14 4 H18 V20 H14 Z",
        PREV="M5 5 V19 M19 5 L8 12 19 19 Z", NEXT="M19 5 V19 M5 5 L16 12 5 19 Z",
        SHUFFLE="M3 6 H6 C11 6 13 18 18 18 H21 M3 18 H6 C11 18 13 6 18 6 H21 M18 3 L21 6 18 9 M18 15 L21 18 18 21",
        REPEAT="M4 11 V9 Q4 6 7 6 H20 L17 3 M20 6 L17 9 M20 13 V15 Q20 18 17 18 H4 L7 21 M4 18 L7 15",
        MOON="M21 14 A9 9 0 1 1 10 3 A9 9 0 0 0 21 14",
        MORE="M5 12 h0.1 M12 12 h0.1 M19 12 h0.1";

    Icon icon(String glyph,String title,int tint,Runnable action) {
        Icon b=new Icon(this);
        b.symbol(glyph,tint,false);
        b.setContentDescription(title);
        b.setLayoutParams(lp(dp(48),dp(48)));
        surface(b,CLEAR,30,action);
        return b;
    }

    static final class Icon extends View {
        private final Paint p=new Paint(Paint.ANTI_ALIAS_FLAG);
        private Path path;
        Icon(Context c) { super(c); }
        void symbol(String glyph,int color,boolean fill) {
            path=PathParser.createPathFromPathData(glyph);
            p.setStyle(fill||glyph.equals(PLAY)||glyph.equals(PAUSE)?Paint.Style.FILL:Paint.Style.STROKE);
            p.setStrokeWidth(glyph.equals(MORE)?3.6f:1.9f);
            p.setStrokeCap(Paint.Cap.ROUND);
            p.setStrokeJoin(Paint.Join.ROUND);
            p.setColor(color);
            invalidate();
        }
        @Override protected void onDraw(Canvas c) {
            float s=Math.min(getWidth(),getHeight())/48f;
            c.translate(getWidth()/2f-12*s,getHeight()/2f-12*s);
            c.scale(s,s);
            c.drawPath(path,p);
        }
    }

    /** Ondas trazadas en el lienzo nativo, con velocidad uniforme y sin capturar audio. */
    static final class Waves extends View {
        final Paint ink=new Paint(Paint.ANTI_ALIAS_FLAG);
        final Path path=new Path();
        boolean running;
        Waves(Context c,int accent) {
            super(c);
            ink.setColor(accent);
            ink.setStyle(Paint.Style.STROKE);
            ink.setStrokeWidth(c.getResources().getDisplayMetrics().density*1.35f);
        }
        @Override protected void onDraw(Canvas c) {
            float w=getWidth(), h=getHeight();
            double phase=running ? android.os.SystemClock.uptimeMillis()*.0014 : 0;
            for (int i=0;i<13;i++) {
                ink.setAlpha(42+i*9);
                path.reset();
                for (int n=0;n<=96;n++) {
                    float t=n/96f;
                    float y=h*(.55f+.30f*(float)Math.sin(t*7.7+phase+i*.11)+.13f*(float)Math.cos(t*10-i*.16));
                    if (n==0) path.moveTo(0,y); else path.lineTo(t*w,y);
                }
                c.drawPath(path,ink);
            }
            if (running) postInvalidateDelayed(40);
        }
    }

    FrameLayout banner(int height) {
        FrameLayout f=new FrameLayout(this);
        GradientDrawable g=new GradientDrawable(GradientDrawable.Orientation.TL_BR,
            new int[]{0xFF44307C,0xFF292655,0xFF124851});
        g.setCornerRadius(dp(24));
        f.setBackground(g);
        f.setClipToOutline(true);
        FrameLayout.LayoutParams waves=new FrameLayout.LayoutParams(FILL,dp(72),Gravity.BOTTOM);
        f.addView(new Waves(this,accent),waves);
        LinearLayout.LayoutParams p=lp(FILL,dp(height));
        p.setMargins(dp(18),dp(8),dp(18),dp(6));
        f.setLayoutParams(p);
        return f;
    }
}
