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
    protected override Task<HttpResponseMessage> SendAsync(HttpRequestMessage req, CancellationToken token)
    {
        var path = req.RequestUri!.PathAndQuery;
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
        using var api = new OndaApi("https://onda.invalid",testHandler:new Fixture());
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
        Application.ResourceAssembly=typeof(MainWindow).Assembly;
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
        window.Close();
        app.Shutdown();
    }
}
