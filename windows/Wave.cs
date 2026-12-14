using System.Windows;
using System.Windows.Media;

namespace Onda;

public sealed class Wave : FrameworkElement
{
    protected override void OnRender(DrawingContext dc)
    {
        for (int line = 0; line < 18; line++)
        {
            var curve = new StreamGeometry();
            using (var context = curve.Open())
            {
                for (int i = 0; i <= 144; i++)
                {
                    double t = i / 144d;
                    double y = .49 + .26 * Math.Sin(t * 7.7 + line * .093) + .17 * Math.Cos(t * 10 - line * .14);
                    var p = new Point(t * ActualWidth, y * ActualHeight);
                    if (i == 0) context.BeginFigure(p, false, false);
                    else context.LineTo(p, true, true);
                }
            }
            var brush = new LinearGradientBrush(Color.FromArgb(78, 195, 151, 255),
                Color.FromArgb((byte)(70 + line * 8), 105, 242, 217), 0);
            dc.DrawGeometry(null, new Pen(brush, 1.4), curve);
        }
    }
}
