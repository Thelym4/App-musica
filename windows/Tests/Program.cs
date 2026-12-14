using System.IO;
using System.Net;
using System.Net.Http;
using System.Net.Http.Headers;
using System.Runtime.InteropServices;
using System.Windows;
using System.Windows.Controls;
using System.Windows.Media;
using System.Windows.Media.Imaging;
using System.Windows.Threading;

namespace Onda.Tests;

// Sin acceso a una instancia real, ni siquiera en la prueba de salto de audio.
internal sealed class Fixture : HttpMessageHandler
{
    internal string? Download;
    protected override Task<HttpResponseMessage> SendAsync(HttpRequestMessage req, CancellationToken token)
    {
        var path = req.RequestUri!.PathAndQuery;
        if (path=="/api/downloads" && req.Method==HttpMethod.Post)
        {
            Download=req.Content!.ReadAsStringAsync(token).GetAwaiter().GetResult();
            return Task.FromResult(new HttpResponseMessage(HttpStatusCode.OK){Content=new StringContent("{}")});
        }
        if (path == "/api/tracks/7/stream")
        {
            int from = (int)(req.Headers.Range?.Ranges.Single().From ?? 0);
            var bytes = Enumerable.Range(from, 256-from).Select(i=>(byte)i).ToArray();
            var content = new ByteArrayContent(bytes);
            if (from != 0) content.Headers.ContentRange = new ContentRangeHeaderValue(from,255,256);
            return Task.FromResult(new HttpResponseMessage(from==0?HttpStatusCode.OK:HttpStatusCode.PartialContent){ Content=content });
        }
        string json = path switch
        {
            "/api/versions?q=Mar%20abierto&source=&page=1" => """
                {"page":1,"more":false,"errors":[],"sources":["YouTube","SoundCloud"],"items":[
                {"title":"Mar abierto en directo","artist":"Brisa","duration":202,"source":"YouTube","kind":"En directo","url":"https://www.youtube.com/watch?v=abcdefghijk"},
                {"title":"Mar abierto Remix","artist":"Costa","duration":252,"source":"SoundCloud","kind":"Remix","url":"https://soundcloud.com/brisa/mar"}]}
                """,
            "/api/downloads" => "[]",
            "/api/home" => """
                {"recent_played":[],"recent_added":[{"title":"Mar abierto","artist":"Brisa","album":"Pleamar","id":7,"duration":211}],
                 "albums":[{"name":"Pleamar","artist":"Brisa"},{"name":"Cobalto","artist":"Norte"},{"name":"Luz","artist":"Costa"}]}
                """,
            "/api/tracks" => """[{"title":"Mar abierto","artist":"Brisa","id":7,"duration":211}]""",
            _ => throw new InvalidOperationException(path)
        };
        return Task.FromResult(new HttpResponseMessage(HttpStatusCode.OK){Content=new StringContent(json)});
    }
}

internal static class Program
{
    private static void Check(bool ok,string message)
    {
        if (!ok) throw new Exception(message);
    }

    [STAThread]
    public static void Main()
    {
        var lines=MainWindow.Parse("[ar:Onda]\n[00:04.25][00:01.5]Hola\n[01:10.123]Fin").ToList();
        Check(lines.Count==3 && lines[0].Ms==1500 && lines[1].Ms==4250 && lines[2].Ms==70123,"Tiempos LRC");
        var fixture=new Fixture();
        using var api = new OndaApi("https://onda.invalid",testHandler:fixture);
        using (var input = new TrackInput(api.Http,7))
        {
            var ptr=Marshal.AllocHGlobal(16);
            try
            {
                Check(input.Open(out var size) && size==256,"Longitud");
                Check(input.Read(ptr,16)==16 && Marshal.ReadByte(ptr)==0,"Primer bloque");
                Check(input.Seek(125) && input.Read(ptr,1)==1 && Marshal.ReadByte(ptr)==125,"Salto hacia delante");
                Check(input.Seek(4) && input.Read(ptr,1)==1 && Marshal.ReadByte(ptr)==4,"Retroceso");
                Check(!input.Seek(257) && input.Seek(256) && input.Read(ptr,1)==0,"Fin");
                input.Cancel();
                Check(!input.Seek(10),"Cancelación");
            }
            finally { Marshal.FreeHGlobal(ptr); }
        }
        Console.WriteLine("OK: letras y audio con rangos");
        var app=new Application();
        var window=new MainWindow(false) { Width=1080, Height=760 };
        window.Show();
        window.ShowConnection(api);
        var feed=(ListBox)window.FindName("Feed");
        window.Dispatcher.Invoke(() => { }, DispatcherPriority.ApplicationIdle);
        window.UpdateLayout();
        Check(feed.Items.OfType<Entry>().Single().Title=="Mar abierto","Biblioteca");
        Check(((FrameworkElement)window.FindName("Shell")).IsVisible,"Inicio");
        var shot=new RenderTargetBitmap(1080,760,96,96,PixelFormats.Pbgra32);
        shot.Render(window);
        using (var stream=File.Create("Onda-Windows.png"))
        {
            var encoder=new PngBitmapEncoder();
            encoder.Frames.Add(BitmapFrame.Create(shot));
            encoder.Save(stream);
        }
        var side=(StackPanel)window.FindName("Side");
        var songs=side.Children.OfType<Button>().Single(b=>(string)b.Tag=="tracks");
        songs.RaiseEvent(new RoutedEventArgs(Button.ClickEvent));
        window.Dispatcher.Invoke(() => { }, DispatcherPriority.ApplicationIdle);
        window.UpdateLayout();
        Check(feed.Items.OfType<Entry>().Single().Time=="3:31","Duración");
        Console.WriteLine("OK: vista nativa, inicio y biblioteca");
        window.FindMusic("Mar abierto");
        window.Dispatcher.Invoke(() => { },DispatcherPriority.ApplicationIdle);
        window.UpdateLayout();
        var rows=feed.Items.OfType<DockPanel>().ToArray();
        Check(rows.Length==2 && fixture.Download==null,"Buscar sin descargar");
        ((Button)rows[1].Children[0]).RaiseEvent(new RoutedEventArgs(Button.ClickEvent));
        window.Dispatcher.Invoke(() => { },DispatcherPriority.ApplicationIdle);
        Check(fixture.Download?.Contains("https://soundcloud.com/brisa/mar")==true &&
            fixture.Download.Contains("\"selected\":true"),"Versión elegida");
        using var music=new Playback();
        var art=new DrawingVisual();
        double[] spectrum=Enumerable.Range(0,49).Select(i=>.45+.32*Math.Sin(i*.53)).ToArray();
        using (var context=art.RenderOpen())
        {
            context.DrawRectangle(Brushes.MidnightBlue,null,new Rect(0,0,1200,1200));
            for (int i=0;i<RhythmView.Off;i++)
            {
                var stage=new RhythmView(api,music,7,i,Colors.Turquoise,_=>{});
                stage.Measure(new Size(280,280));
                stage.Arrange(new Rect(0,0,280,280));
                context.PushTransform(new TranslateTransform(i%4*300+10,i/4*300+10));
                stage.Draw(context,1420,spectrum);
                context.Pop();
            }
        }
        var preview=new RenderTargetBitmap(1200,1200,96,96,PixelFormats.Pbgra32);
        preview.Render(art);
        using (var file=File.Create("Onda-Visualizadores.png"))
        {
            var encoder=new PngBitmapEncoder();
            encoder.Frames.Add(BitmapFrame.Create(preview));
            encoder.Save(file);
        }
        Console.WriteLine("OK: selección de fuente y 13 visualizadores");
        window.Close();
        app.Shutdown();
    }
}
