using System.Windows;
using System.Windows.Media;

namespace Onda;

public sealed class Backdrop : FrameworkElement
{
    private int scene;
    public int SceneIndex
    {
        get => scene;
        set { scene = Math.Clamp(value, 0, 3); InvalidateVisual(); }
    }

    private static Color Hex(string hex) => (Color)ColorConverter.ConvertFromString("#"+hex);
    private static SolidColorBrush Ink(string hex) => new(Hex(hex));

    protected override void OnRender(DrawingContext dc)
    {
        double w = ActualWidth, h = ActualHeight, s = Math.Min(w,h);
        if (s < 1) return;
        var bounds = new Rect(0,0,w,h);
        if (scene == 3) { dc.DrawRectangle(Brushes.Black,null,bounds); return; }
        string glow = scene switch { 1 => "85B3426E", 2 => "884937A7", _ => "6328606B" };
        var halo = new RadialGradientBrush(Hex(glow), Colors.Transparent)
        {
            GradientOrigin = new Point(.80,.68), Center = new Point(.80,.68), RadiusX = .65, RadiusY = .86
        };
        dc.DrawRectangle(halo,null,bounds);
        dc.DrawRectangle(new LinearGradientBrush(Hex("49332966"),Colors.Transparent,46),null,bounds);
        if (scene == 0) return;
        dc.PushClip(new RectangleGeometry(bounds));
        var rng = new Random(71);
        var star = Ink("61D4E0FF");
        for (int i=0;i<230;i++)
        {
            double r = .3 + rng.NextDouble()*1.25;
            dc.DrawEllipse(star,null,new Point(rng.NextDouble()*w, rng.NextDouble()*h*.86), r,r);
        }
        var center = new Point(w*.8,h*.66);
        if (scene == 1)
        {
            double horizon = h*.80;
            dc.DrawEllipse(new LinearGradientBrush(Hex("BAFFB370"),Hex("46EE5385"),90),null,center,s*.163,s*.163);
            var stripes = new Pen(Ink("7814112C"),s*.006);
            for (double y=center.Y;y<horizon;y+=s*.019)
                dc.DrawLine(stripes,new Point(center.X-s*.165,y),new Point(w,y));
            string[] colors = ["FF402247","FF24172F","FF131122"];
            for (int layer=0;layer<3;layer++)
            {
                var outline = new StreamGeometry();
                using (var curve = outline.Open())
                {
                    curve.BeginFigure(new Point(0,horizon),true,true);
                    for (int i=0;i<=36;i++)
                        curve.LineTo(new Point(w*i/36,horizon-h*(.03+rng.NextDouble()*.10)*(1-layer*.29)),true,false);
                    curve.LineTo(new Point(w,horizon),true,false);
                }
                dc.DrawGeometry(Ink(colors[layer]),null,outline);
            }
            dc.DrawRectangle(Ink("FF110F20"),null,new Rect(0,horizon,w,h-horizon));
            var grid = new Pen(Ink("4BCD64C5"),1);
            for (int i=-27;i<=27;i++)
                dc.DrawLine(grid,new Point(w*(.5+i*.025),horizon),new Point(w*(.5+i*.16),h));
            for (double gap=0;gap<h-horizon;gap=gap*1.35+h*.005)
                dc.DrawLine(grid,new Point(0,horizon+gap),new Point(w,horizon+gap));
        }
        else
        {
            dc.PushTransform(new RotateTransform(-19,center.X,center.Y));
            for (int i=0;i<3;i++)
            {
                double radius=s*(.308+i*.047);
                dc.DrawEllipse(null,new Pen(Ink("67B1ABFF"),i==0?4:1),center,radius,radius*.31);
            }
            var globe = new RadialGradientBrush(Hex("FF967DE4"),Hex("FF171432"))
                { GradientOrigin=new Point(.24,.18), Center=new Point(.3,.3), RadiusX=.7, RadiusY=.7 };
            dc.DrawEllipse(globe,null,center,s*.17,s*.17);
            dc.Pop();
        }
        dc.DrawRectangle(Ink("5B070A19"),null,bounds);
        dc.Pop();
    }
}
