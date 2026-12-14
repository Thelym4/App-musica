package space.thelym.onda;

import android.content.Context;
import android.graphics.*;
import android.view.View;

/** Ilustración de fondo. Solo se vuelve a dibujar al cambiar de tema o de tamaño. */
final class Backdrop extends View {
    private final Paint brush = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path ridge = new Path();
    private int scene;
    private static final int[] GLOW={0x763B8C92,0x88BC436E,0x844934AC};

    Backdrop(Context context,int scene) {
        super(context);
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
        setScene(scene);
    }

    void setScene(int index) {
        scene=index;
        setBackgroundColor(scene==3?Color.BLACK:Design.BG);
        invalidate();
    }

    @Override protected void onDraw(Canvas c) {
        if (scene==3) return;
        float w=getWidth(), h=getHeight(), s=Math.min(w,h);
        float x=w*.78f, y=h*.68f;
        brush.setShader(new RadialGradient(x,y,s*.96f,GLOW[scene],0x00232358,Shader.TileMode.CLAMP));
        c.drawRect(0,0,w,h,brush);
        brush.setShader(new RadialGradient(w*.08f,h*.18f,w*.93f,0x633C307D,0x00272355,Shader.TileMode.CLAMP));
        c.drawRect(0,0,w,h,brush);
        brush.setShader(null);
        if (scene==0) return;
        java.util.Random stars=new java.util.Random(71);
        for (int i=0;i<148;i++) {
            brush.setColor(Color.argb(26+stars.nextInt(76),212,224,255));
            c.drawCircle(stars.nextFloat()*w,stars.nextFloat()*h*.8f,stars.nextFloat()*s*.0029f,brush);
        }
        if (scene==1) {
            float horizon=h*.78f;
            brush.setShader(new LinearGradient(0,y-s*.21f,0,y+s*.12f,0x8EFFAB6A,0x42FF568F,Shader.TileMode.CLAMP));
            c.drawCircle(x,y,s*.207f,brush);
            brush.setShader(null);
            brush.setColor(0x7214112C);
            for (float dy=0;dy<s*.21f;dy+=s*.025f)
                c.drawRect(x-s*.211f,y+dy,w,y+dy+s*.008f,brush);
            for (int layer=0;layer<3;layer++) {
                ridge.reset();
                ridge.moveTo(0,horizon);
                for (int i=0;i<=24;i++) {
                    float high=(.028f+stars.nextFloat()*.081f)*(1f-layer*.28f);
                    ridge.lineTo(i*w/24,horizon-h*high);
                }
                ridge.lineTo(w,horizon);
                ridge.close();
                brush.setColor(new int[]{0xFF3B2148,0xFF24182F,0xFF120F23}[layer]);
                c.drawPath(ridge,brush);
            }
            brush.setColor(0xFF110F20);
            c.drawRect(0,horizon,w,h,brush);
            brush.setStrokeWidth(s*.0014f);
            brush.setColor(0x4BCD64C5);
            for (int i=-20;i<=20;i++) c.drawLine(w*.5f+i*w*.044f,horizon,w*.5f+i*w*.32f,h,brush);
            for (float gap=0;gap<h-horizon;gap=gap*1.35f+h*.005f)
                c.drawLine(0,horizon+gap,w,horizon+gap,brush);
        } else {
            c.save();
            c.rotate(-19,x,y);
            brush.setStyle(Paint.Style.STROKE);
            for (int i=0;i<3;i++) {
                float radius=s*(.38f+i*.052f);
                brush.setStrokeWidth(s*(i==0?.009f:.002f));
                brush.setColor(0x50B1ABFF);
                c.drawOval(x-radius,y-radius*.31f,x+radius,y+radius*.31f,brush);
            }
            brush.setStyle(Paint.Style.FILL);
            brush.setShader(new RadialGradient(x-s*.116f,y-s*.15f,s*.36f,
                new int[]{0xFF8A78D0,0xFF394083,0xFF14132D},null,Shader.TileMode.CLAMP));
            c.drawCircle(x,y,s*.216f,brush);
            brush.setShader(null);
            c.restore();
        }
        brush.setColor(0x55070A19);
        c.drawRect(0,0,w,h,brush);
    }
}
