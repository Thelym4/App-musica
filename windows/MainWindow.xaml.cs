using System.Net;
using System.Net.Http;
using System.Text.Json.Nodes;
using System.Windows;
using System.Windows.Controls;
using System.Windows.Controls.Primitives;
using System.Windows.Input;
using System.Windows.Media;
using System.Windows.Threading;
using System.Text.RegularExpressions;
using System.Runtime.InteropServices;
using System.Windows.Interop;

namespace Onda;

public sealed record Entry(JsonObject Data, int Index, string Kind, string Title, string Subtitle,
    string Detail, string Time, Brush Color, Visibility Options);

public partial class MainWindow : Window
{
    private readonly Playback audio = new();
    private readonly DispatcherTimer timer = new() { Interval = TimeSpan.FromMilliseconds(320) };
    private readonly DispatcherTimer debounce = new() { Interval = TimeSpan.FromMilliseconds(300) };
    private readonly DispatcherTimer jobs = new() { Interval = TimeSpan.FromSeconds(3) };
    private readonly Stack<(string Route, string Title)> history = new();
    private readonly List<(long Ms, Button Button)> lines = [];
    private CancellationTokenSource? loading;
    private List<JsonObject> tracks = [];
    private OndaApi? api;
    private JsonObject? shown;
    private string route = "home", title = "Inicio";
    private int lineIndex = -1, visualStyle;
    private long hideAt;
    private double oldVolume = 85;
    private bool dragging, ignoreSearch, closing;
    private Brush Accent => (Brush)Resources["Mint"];
    private Brush Muted => (Brush)Resources["Muted"];
    private static readonly Brush White = Brushes.White;
    private static readonly Brush Clear = Brushes.Transparent;
    private static string Time(long ms) => $"{Math.Max(ms,0)/60000}:{Math.Max(ms,0)/1000%60:00}";
    private static string Encode(string s) => Uri.EscapeDataString(s);

    private readonly bool restore;
    public MainWindow() : this(true) { }
    internal MainWindow(bool restore)
    {
        this.restore = restore;
        InitializeComponent();
        audio.Changed += Refresh;
        audio.Failure += Notify;
        audio.Listened += (id, seconds) => Run(async () => { if (api != null) await api.Send($"tracks/{id}/played", "POST", new { seconds }); });
        debounce.Tick += (_, _) =>
        {
            debounce.Stop();
            var value = Query.Text.Trim();
            Go(value == "" ? "home" : "search?q=" + Encode(value), value == "" ? "Inicio" : "Resultados");
        };
        jobs.Tick += (_, _) => { jobs.Stop(); if (route == "downloads") LoadPage(); };
        timer.Tick += (_, _) => Tick();
        timer.Start();
    }

    [DllImport("dwmapi.dll")]
    private static extern int DwmSetWindowAttribute(IntPtr hwnd, int attribute, ref int value, int size);

    private void Ready(object sender, RoutedEventArgs e)
    {
        int dark = 1;
        DwmSetWindowAttribute(new WindowInteropHelper(this).Handle, 20, ref dark, 4);
        if (!restore) return;
        RestoreTheme();
        var saved = OndaApi.Restore();
        Address.Text = saved.Address;
        if (saved.Cookie.Length != 0) Login(saved.Cookie);
    }

    private void Connect(object sender, RoutedEventArgs e) => Login("");
    private async void Login(string cookie)
    {
        ConnectButton.IsEnabled = false;
        ConnectionInfo.Text = "Conectando…";
        OndaApi? connection = null;
        try
        {
            connection = new OndaApi(Address.Text.Trim(), cookie);
            if (Password.Password.Length > 0)
                await connection.Send("auth/login", "POST", new { password = Password.Password });
            Password.Clear();
            if ((await connection.Send("auth/me"))["authenticated"]?.GetValue<bool>() != true)
            {
                ConnectionInfo.Text = "Introduce tu contraseña de Onda.";
                Password.Focus();
                return;
            }
            if (closing) return;
            connection.Remember();
            ShowConnection(connection);
            connection = null;
        }
        catch (Exception ex) { ConnectionInfo.Text = ex.Message; }
        finally { connection?.Dispose(); ConnectButton.IsEnabled = true; }
    }

    internal void ShowConnection(OndaApi connection)
    {
        api = connection;
        Shell.Visibility = Visibility.Visible;
        SignIn.Visibility = Visibility.Collapsed;
        ConnectionInfo.Text = "";
        Go("home", "Inicio");
    }

    private void Disconnect()
    {
        loading?.Cancel();
        jobs.Stop();
        debounce.Stop();
        history.Clear();
        route = "home";
        api?.Dispose();
        api = null;
        audio.Clear();
        Feed.ItemsSource = null;
        tracks.Clear();
        lines.Clear();
        ignoreSearch = true;
        Query.Clear();
        ignoreSearch = false;
        Password.Clear();
        SignIn.Visibility = Visibility.Visible;
        Shell.Visibility = Visibility.Collapsed;
        try { OndaApi.Forget(); } catch (Exception ex) { ConnectionInfo.Text = ex.Message; }
    }

    private async void Run(Func<Task> action)
    {
        var source = api;
        try { await action(); }
        catch (OperationCanceledException) when (closing || source != api) { }
        catch (HttpRequestException ex) when (ex.StatusCode == HttpStatusCode.Unauthorized && source == api)
        {
            Disconnect();
            ConnectionInfo.Text = "La sesión ha caducado. Vuelve a conectar.";
        }
        catch (Exception ex) { if (source == api && !closing) Notify(ex.Message); }
    }

    private void Notify(string msg)
    {
        Message.Text = msg;
        Notice.Visibility = Visibility.Visible;
        hideAt = Environment.TickCount64 + 4600;
    }

    private void SearchChanged(object sender, TextChangedEventArgs e)
    {
        Hint.Visibility = Query.Text.Length > 0 ? Visibility.Collapsed : Visibility.Visible;
        if (ignoreSearch || api == null) return;
        debounce.Stop();
        debounce.Start();
    }

    private void Navigate(object sender, RoutedEventArgs e)
    {
        string path = (string)((Button)sender).Tag;
        string heading = path switch
        {
            "home" => "Inicio", "tracks" => "Canciones", "smart/liked" => "Favoritas", "artists" => "Artistas",
            "albums" => "Álbumes", "playlists" => "Mis listas", "downloads" => "Descargas", "queue" => "Cola",
            "stats" => "Tu Onda", "smart/history" => "Historial", _ => "Ajustes"
        };
        Go(path, heading);
    }

    private void Go(string path, string heading, bool push = true)
    {
        if (api == null) return;
        if (push && route != path && !(route.StartsWith("search?") && path.StartsWith("search?")))
            history.Push((route, title));
        debounce.Stop();
        ignoreSearch = true;
        string term = path.StartsWith("search?q=") ? Uri.UnescapeDataString(path[9..]) : "";
        if (Query.Text != term) Query.Text = term;
        ignoreSearch = false;
        route = path;
        title = heading;
        foreach (var b in Side.Children.OfType<Button>())
        {
            bool current = path.Split('?')[0] == (string)b.Tag;
            b.Foreground = current ? Accent : Muted;
            b.Background = current ? new SolidColorBrush(Color.FromArgb(30, 111, 230, 207)) : Clear;
        }
        LoadPage();
    }

    private void Back(object? sender, RoutedEventArgs? e)
    {
        if (history.TryPop(out var previous)) Go(previous.Route, previous.Title, false);
        else Go("home", "Inicio", false);
    }

    private void LoadPage()
    {
        if (api == null) return;
        loading?.Cancel();
        loading?.Dispose();
        jobs.Stop();
        loading = new CancellationTokenSource();
        var token = loading.Token;
        string path = route;
        if (path is "now" or "lyrics" && audio.Current == null) { Go("home", "Inicio", false); return; }
        Busy.Visibility = Visibility.Visible;
        Run(async () =>
        {
            try
            {
                JsonNode? data = null;
                if (path == "lyrics") data = await api.Send($"tracks/{audio.Current.Int("id")}/lyrics",token:token);
                else if (path is not ("queue" or "now" or "settings")) data = await api.Send(path,token:token);
                if (token.IsCancellationRequested) return;
                ShowPage(data);
            }
            catch (Exception) when (token.IsCancellationRequested) { }
            catch (HttpRequestException ex) when (ex.StatusCode == HttpStatusCode.Unauthorized) { throw; }
            catch (Exception ex)
            {
                Feed.ItemsSource = new object[] { Heading("Sin conexión"), Text(ex.Message, 15, Muted),
                    Actions(ActionButton("Reintentar", LoadPage, true), ActionButton("Cambiar servidor", Disconnect)) };
            }
            finally { if (!token.IsCancellationRequested) Busy.Visibility = Visibility.Hidden; }
        });
    }

    private static TextBlock Text(string content, double size, Brush? color = null, bool bold = false) => new()
    {
        Text = content, FontSize = size, Foreground = color ?? White,
        FontWeight = bold ? FontWeights.SemiBold : FontWeights.Normal, TextTrimming = TextTrimming.CharacterEllipsis
    };
    private static TextBlock Heading(string title, int size = 23)
    {
        var text = Text(title, size, White, true);
        text.Margin = new Thickness(0, 20, 0, 14);
        return text;
    }
    private Button ActionButton(string caption, Action action, bool primary = false)
    {
        var b = new Button { Content = caption, Margin = new Thickness(0,0,9,7) };
        if (primary) b.Style = (Style)Resources["Primary"];
        b.Click += (_, _) => action();
        return b;
    }
    private static WrapPanel Actions(params Button[] buttons)
    {
        var wrap = new WrapPanel { Margin = new Thickness(0,12,0,8) };
        foreach (var button in buttons) wrap.Children.Add(button);
        return wrap;
    }

    private async void PaintCover(Border target, JsonObject? track, bool large)
    {
        var source = api;
        target.Tag = track;
        target.Background = null;
        if (source == null || track == null) return;
        var bitmap = await source.Cover(track.Str("cover"), large);
        if (source != api || target.Tag != track || bitmap == null) return;
        target.Background = new ImageBrush(bitmap) { Stretch = Stretch.UniformToFill };
    }
    private Border Cover(JsonObject track, int size, bool circle = false)
    {
        var radius = new CornerRadius(circle ? size/2d : 16);
        var art = new Border { CornerRadius = radius };
        var grid = new Grid();
        grid.Children.Add(new Wave { Height = size*.4, Opacity = .8 });
        grid.Children.Add(art);
        PaintCover(art, track, size > 160);
        return new Border { Width = size, Height = size, Background = (Brush)Resources["Aurora"], CornerRadius = radius, Child = grid };
    }

    private void RowLoaded(object sender, RoutedEventArgs e) => UpdateRow((Grid)sender);
    private void RowChanged(object sender, DependencyPropertyChangedEventArgs e) => UpdateRow((Grid)sender);
    private void UpdateRow(Grid grid)
    {
        if (grid.DataContext is Entry row && grid.FindName("Artwork") is Border target && target.Tag != row.Data)
            PaintCover(target, row.Data, false);
    }

    private Border Hero(string eyebrow, string heading, string subtitle, JsonObject? track, Action action, bool expanded = false)
    {
        int size = expanded ? 274 : 158;
        var layers = new Grid();
        var wave = new Wave { Height = expanded ? 154 : 94, Opacity = .74, VerticalAlignment = VerticalAlignment.Bottom,
            Margin = new Thickness(0,0,0,9) };
        if (SystemParameters.ClientAreaAnimation)
        {
            var motion = new TranslateTransform();
            wave.RenderTransform = motion;
            motion.BeginAnimation(TranslateTransform.YProperty,
                new System.Windows.Media.Animation.DoubleAnimation(-5,5,TimeSpan.FromSeconds(3.2))
                { AutoReverse = true, RepeatBehavior = System.Windows.Media.Animation.RepeatBehavior.Forever });
        }
        layers.Children.Add(wave);
        var content = new DockPanel { Margin = new Thickness(30,24,27,24) };
        if (track != null)
        {
            var art = Cover(track, size);
            if (expanded && visualStyle!=RhythmView.Off && art.Child is Grid image)
            {
                art.Clip = new RectangleGeometry(new Rect(0,0,size,size),16,16);
                image.Children.Add(new RhythmView(api!,audio,track.Int("id"),visualStyle,
                    ((SolidColorBrush)Accent).Color,Notify));
            }
            DockPanel.SetDock(art, Dock.Right);
            content.Children.Add(art);
        }
        var copy = new StackPanel { VerticalAlignment = VerticalAlignment.Center, Margin = new Thickness(0,0,16,0) };
        copy.Children.Add(Text(eyebrow, 12, Accent, true));
        var headingText = Text(heading, expanded ? 31 : 34, White, true);
        headingText.Margin = new Thickness(0,8,0,4);
        copy.Children.Add(headingText);
        copy.Children.Add(Text(subtitle, 16, Brushes.Lavender));
        var cta = ActionButton(track == null ? "+  Añadir música" : expanded ? "Letra" : "▶   Reproducir", action, true);
        cta.HorizontalAlignment = HorizontalAlignment.Left;
        cta.Margin = new Thickness(0,20,0,0);
        copy.Children.Add(cta);
        content.Children.Add(copy);
        layers.Children.Add(content);
        return new Border { Background = (Brush)Resources["Aurora"], CornerRadius = new CornerRadius(22), Child = layers,
            Margin = new Thickness(0,13,0,5) };
    }

    private void Shelf(List<object> feed, string heading, List<JsonObject> items, string kind)
    {
        if (items.Count == 0) return;
        feed.Add(Heading(heading, 21));
        var cards = new StackPanel { Orientation = Orientation.Horizontal };
        foreach (var (data, i) in items.Take(16).Select((v,i) => (v,i)))
        {
            var stack = new StackPanel { Width = 136 };
            stack.Children.Add(Cover(data,136,kind=="artists"));
            var caption = Text(data.Str(kind == "track" ? "title" : "name"),14,White,true);
            caption.Margin = new Thickness(0,9,0,2);
            stack.Children.Add(caption);
            if (data.Str("artist") != "") stack.Children.Add(Text(data.Str("artist"),13,Muted));
            var card = new Button { Padding = new Thickness(5), Margin = new Thickness(0,0,9,0), Content = stack, Background = Clear };
            card.Click += (_,_) => { if (kind == "track") audio.Play(api!.Http,items,i); else Open(kind,data); };
            cards.Children.Add(card);
        }
        feed.Add(new ScrollViewer { HorizontalScrollBarVisibility = ScrollBarVisibility.Auto,
            VerticalScrollBarVisibility = ScrollBarVisibility.Disabled, Content = cards });
    }

    private Button Link(string caption, string path) => ActionButton(caption, () => Go(path, caption));
    private void ShowPage(JsonNode? data)
    {
        var feed = new List<object>();
        lines.Clear();
        lineIndex = -1;
        string kind = "track";
        tracks = data is JsonArray ? data.Rows() : data.Rows("tracks");
        if (route != "home") feed.Add(Heading(title, 30));
        switch (route)
        {
            case "home":
                tracks = data.Rows("recent_added");
                var recent = data.Rows("recent_played");
                var feature = recent.Count > 0 ? recent : tracks;
                if (feature.Count == 0)
                    feed.Add(Hero("TU BIBLIOTECA", "Todo empieza aquí", "Añade tu primera canción", null, AddMusic));
                else
                    feed.Add(Hero(recent.Count > 0 ? "VUELVE A ESCUCHAR" : "RECIÉN AÑADIDA",
                        feature[0].Str("title"), feature[0].Str("artist"), feature[0], () => audio.Play(api!.Http, feature, 0)));
                Shelf(feed, "Tus álbumes", data.Rows("albums"), "albums");
                Shelf(feed, "En bucle", data.Rows("top"), "track");
                Shelf(feed, "Tus listas", data.Rows("playlists"), "playlists");
                if (tracks.Count > 0) feed.Add(Heading("Últimas incorporaciones", 21));
                break;
            case "albums": case "artists": case "playlists":
                kind = route;
                if (route == "playlists") feed.Add(Actions(ActionButton("+ Nueva lista", () => NewList(null), true)));
                break;
            case "stats":
                feed.Add(Text($"{(int)data.Number("listened_seconds")/60} minutos   ·   {data.Int("plays")} reproducciones en 30 días", 20, Accent));
                Shelf(feed, "Tus artistas", data.Rows("top_artists"), "artists");
                feed.Add(Heading("Más escuchadas"));
                tracks = data.Rows("top_tracks");
                break;
            case "queue": tracks = audio.Queue.ToList(); break;
            case "now":
                feed.Add(Hero("REPRODUCIENDO", audio.Current.Str("title"), audio.Current.Str("artist"),
                    audio.Current, () => Go("lyrics","Letra"), true));
                feed.Add(Actions(VisualButton(),Link("Cola", "queue"), ActionButton("Añadir a lista", () => ChooseList(audio.Current!)),
                    ActionButton("Temporizador", SleepMenu)));
                break;
            case "lyrics": Lyrics(feed, data); break;
            case "downloads":
                kind = "downloads";
                feed.Add(Actions(ActionButton("Añadir música", AddMusic, true),
                    ActionButton("Limpiar finalizadas", () => Change("downloads/finished","DELETE"))));
                if (tracks.Any(t => t.Str("status") is "running" or "queued")) jobs.Start();
                break;
            case "settings":
                feed.Add(Text("Ambiente", 17, Muted));
                feed.Add(Actions(SceneButton("Aurora", 0), SceneButton("Horizonte", 1),
                    SceneButton("Órbita", 2), SceneButton("OLED", 3)));
                feed.Add(Text("Color de los controles", 17, Muted));
                feed.Add(Actions(Theme("Menta", 111,230,207), Theme("Lavanda",186,165,255), Theme("Rosa",255,147,180)));
                feed.Add(Heading("Reproducción"));
                feed.Add(Actions(VisualButton(),ActionButton("Temporizador", SleepMenu)));
                feed.Add(Heading("Servidor"));
                feed.Add(Text(api!.Address, 17, Muted));
                feed.Add(Actions(ActionButton("Escanear música", () => Change("library/scan", "POST")),
                    ActionButton("Cambiar servidor o salir", Disconnect)));
                break;
            default:
                if (route.StartsWith("versions?"))
                {
                    VersionResults(feed,data!);
                    break;
                }
                if (route.StartsWith("search?"))
                {
                    string term = Uri.UnescapeDataString(route[9..]);
                    feed.Add(Actions(ActionButton(Direct(term)?"Añadir enlace":"Buscar versiones en internet",()=>FindMusic(term),true)));
                    Shelf(feed,"Artistas",data.Rows("artists"),"artists");
                    Shelf(feed,"Álbumes",data.Rows("albums"),"albums");
                    Shelf(feed,"Listas",data.Rows("playlists"),"playlists");
                    Shelf(feed,"En la letra",data.Rows("lyrics"),"track");
                }
                if (route.StartsWith("artist?")) Shelf(feed,"Discografía",data.Rows("albums"),"albums");
                if (route.StartsWith("tracks"))
                    feed.Add(Actions(Link("Recientes", "tracks"), Link("Título", "tracks?sort=title"),
                        Link("Artista", "tracks?sort=artist"), Link("Más escuchadas","smart/most-played"),
                        Link("Sin escuchar","smart/unplayed"), Link("Olvidadas","smart/forgotten")));
                if (route.StartsWith("playlists/"))
                    feed.Add(Actions(ActionButton("Renombrar", Rename),ActionButton("Eliminar lista", DeleteList)));
                if (tracks.Count > 0) feed.Add(Actions(
                    ActionButton("▶   Reproducir", () => audio.Play(api!.Http, tracks, 0), true),
                    ActionButton("Aleatorio", () => { audio.Shuffle = true; audio.Play(api!.Http, tracks, Random.Shared.Next(tracks.Count)); })));
                break;
        }
        if (tracks.Count == 0 && !route.StartsWith("versions?") && route is not ("home" or "settings" or "lyrics" or "now" or "stats") &&
            (!route.StartsWith("search?") || feed.Count <= 2)) feed.Add(Text("No hay resultados en esta sección.", 16, Muted));
        for (int i=0; i<tracks.Count; i++) feed.Add(Row(tracks[i], i, kind));
        Feed.ItemsSource = feed;
        if (feed.Count > 0) Feed.ScrollIntoView(feed[0]);
    }

    private Entry Row(JsonObject item, int i, string kind)
    {
        if (kind == "downloads")
        {
            var state = item.Str("status") switch
            {
                "queued" => "En cola", "running" => $"Descargando   {item.Number("progress"):P0}",
                "error" => "Error", "skipped" => "Ya en la biblioteca", _ => "Completada"
            };
            return new(item,i,kind,item.Str("title")=="" ? item.Str("input") : item.Str("title"),
                item.Str("message"),state,"",White,Visibility.Visible);
        }
        if (kind != "track") return new(item,i,kind,item.Str("name"),item.Str("artist"),
            $"{item.Int("tracks")} canciones","",White,Visibility.Collapsed);
        bool current = route == "queue" ? audio.Index == i : item.Int("id") == audio.Current.Int("id");
        return new(item,i,kind,item.Str("title"),item.Str("artist"),item.Str("album"),
            Time((long)(item.Number("duration")*1000)),current ? Accent : White,Visibility.Visible);
    }

    private void Open(string kind, JsonObject item)
    {
        string name = item.Str("name");
        string path = kind switch
        {
            "artists" => "artist?name=" + Encode(name),
            "albums" => $"album?name={Encode(name)}&artist={Encode(item.Str("artist"))}",
            _ => $"playlists/{item.Int("id")}"
        };
        Go(path,name);
    }
    private void RowPlay(object sender,RoutedEventArgs e)
    {
        if (((Button)sender).DataContext is not Entry row || api == null) return;
        if (row.Kind == "downloads") { Options(sender,e); return; }
        if (row.Kind != "track") { Open(row.Kind,row.Data); return; }
        if (route == "queue") audio.Start(row.Index);
        else audio.Play(api.Http,tracks,row.Index);
    }

    private static ContextMenu Menu() => new()
    {
        Placement = PlacementMode.MousePoint, Background = new SolidColorBrush(Color.FromRgb(37,39,58)),
        Foreground = White, BorderBrush = new SolidColorBrush(Color.FromRgb(61,62,86)), Padding = new Thickness(5)
    };
    private static void Option(ContextMenu menu, string caption, Action task)
    {
        var option = new MenuItem { Header = caption, Padding = new Thickness(12,7,12,7) };
        option.Click += (_,_) => task();
        menu.Items.Add(option);
    }

    private void Options(object sender, RoutedEventArgs e)
    {
        if (((Button)sender).DataContext is not Entry row || api == null) return;
        var item = row.Data;
        int id = item.Int("id");
        var menu = Menu();
        if (row.Kind == "downloads")
        {
            if (item.Str("status") is "queued" or "running")
                Option(menu,"Cancelar descarga", () => Change($"downloads/{id}", "DELETE"));
            if (item.Str("status") == "error")
                Option(menu,"Reintentar", () => Change($"downloads/{id}/retry", "POST"));
            if (item.Int("track_id") > 0) Option(menu, "Reproducir", () => Run(async () =>
            {
                var source = api!;
                var song = await source.Send($"tracks/{item.Int("track_id")}");
                if (api == source) audio.Play(source.Http,[song.AsObject()],0);
            }));
            Option(menu,"Detalles", () => MessageBox.Show(this,item.Str("input")+"\n"+item.Str("message"),"Descarga"));
        }
        else
        {
            Option(menu,item.Int("liked") == 1 ? "Quitar de favoritas" : "Guardar en favoritas", () => Like(item));
            Option(menu,"Añadir a lista", () => ChooseList(item));
            if (route == "queue")
                Option(menu,"Quitar de la cola", () => { audio.Remove(row.Index); LoadPage(); });
            else
            {
                Option(menu,"Reproducir después", () => audio.Enqueue(api!.Http,item,true));
                Option(menu,"Añadir a la cola", () => audio.Enqueue(api!.Http,item,false));
            }
            if (route.StartsWith("playlists/"))
            {
                Option(menu,"Quitar de la lista", () => Change($"{route}/tracks/{id}", "DELETE"));
                if (row.Index > 0) Option(menu,"Subir", () => Reorder(row.Index,-1));
                if (row.Index + 1 < tracks.Count) Option(menu,"Bajar", () => Reorder(row.Index,1));
            }
            Option(menu,"Ver artista", () => Go("artist?name="+Encode(item.Str("artist")),item.Str("artist")));
            if (item.Str("album") != "") Option(menu,"Ver álbum", () => Go(
                $"album?name={Encode(item.Str("album"))}&artist={Encode(item.Str("album_artist"))}",item.Str("album")));
            Option(menu,"Editar título", () =>
            {
                if (Prompt("Título de la canción",item.Str("title")) is string name) Change($"tracks/{id}","PATCH",new { title=name });
            });
            Option(menu,"Eliminar canción…", () =>
            {
                if (Confirm($"¿Borrar «{item.Str("title")}» y su archivo del servidor?"))
                    Run(async () =>
                    {
                        var source = api!;
                        await source.Send($"tracks/{id}","DELETE");
                        if (api != source) return;
                        for (int i=audio.Queue.Count-1;i>=0;i--) if (audio.Queue[i].Int("id")==id) audio.Remove(i);
                        LoadPage();
                    });
            });
        }
        menu.IsOpen = true;
    }

    private void Change(string path,string method,object? data = null)
    {
        Run(async () =>
        {
            var source = api!;
            await source.Send(path,method,data);
            if (source != api) return;
            Notify("Cambios guardados");
            LoadPage();
        });
    }
    private void Reorder(int index,int delta)
    {
        var ids = tracks.Select(t=>t.Int("id")).ToArray();
        (ids[index],ids[index+delta])=(ids[index+delta],ids[index]);
        Change(route+"/order","PUT",new { track_ids=ids });
    }

    private void Like(JsonObject track)
    {
        bool liked = track.Int("liked") != 1;
        Run(async () =>
        {
            var source = api!;
            await source.Send($"tracks/{track.Int("id")}","PATCH",new { liked });
            if (api != source) return;
            foreach (var t in tracks.Concat(audio.Queue).Append(track).Where(t=>t.Int("id")==track.Int("id")))
                t["liked"] = liked ? 1 : 0;
            Refresh();
            Notify(liked ? "Guardada en favoritas" : "Quitada de favoritas");
            if (route=="smart/liked") LoadPage();
        });
    }
    private bool Confirm(string message) => MessageBox.Show(this,message,"Onda",MessageBoxButton.YesNo,
        MessageBoxImage.Warning,MessageBoxResult.No)==MessageBoxResult.Yes;

    private string? Prompt(string heading,string value = "")
    {
        var dialog = new Window
        {
            Owner=this, Title="Onda", WindowStartupLocation=WindowStartupLocation.CenterOwner, Width=470,
            SizeToContent=SizeToContent.Height, ResizeMode=ResizeMode.NoResize, Background=Background, Foreground=White
        };
        var stack = new StackPanel { Margin = new Thickness(24,7,24,16) };
        stack.Children.Add(Heading(heading,19));
        var input = new TextBox { Text=value, Foreground=White, CaretBrush=White, Background=(Brush)Resources["Panel"],
            BorderThickness=new Thickness(0), FontSize=15, Padding=new Thickness(12), Margin=new Thickness(0,0,0,9) };
        stack.Children.Add(input);
        var ok=ActionButton("Aceptar",()=>dialog.DialogResult=true,true);
        ok.IsDefault=true;
        var cancel=ActionButton("Cancelar",()=>dialog.DialogResult=false);
        cancel.IsCancel=true;
        cancel.Style=(Style)Resources[typeof(Button)];
        stack.Children.Add(Actions(ok,cancel));
        dialog.Content=stack;
        dialog.Loaded+=(_,_)=>{ input.Focus(); input.SelectAll(); };
        if (dialog.ShowDialog()==true && input.Text.Trim().Length>0) return input.Text.Trim();
        return null;
    }

    private void Download(object sender,RoutedEventArgs e) => AddMusic();
    private void AddMusic()
    {
        if (Prompt("Enlace o artista y canción") is string input) FindMusic(input);
    }

    private static bool Direct(string input) => Regex.IsMatch(input, @"^(https?://|spotify:)", RegexOptions.IgnoreCase);

    internal void FindMusic(string term)
    {
        if (Direct(term)) QueueDownload(term,false);
        else Versions(term,"",1);
    }
    private void Versions(string term, string source, int page)
    {
        Go($"versions?q={Encode(term)}&source={Encode(source)}&page={page}", "Elegir versión",
           !route.StartsWith("versions?"));
    }

    private void VersionResults(List<object> feed, JsonNode data)
    {
        var parameters=route[(route.IndexOf('?')+1)..].Split('&')
            .Select(pair=>pair.Split('=',2)).ToDictionary(p=>p[0],p=>Uri.UnescapeDataString(p[1]));
        string term=parameters["q"], filter=parameters["source"];
        int page=data.Int("page");
        feed.Add(Text(term,20,Accent,true));
        var sources=Actions(ActionButton("Todas",()=>Versions(term,"",1),filter==""));
        foreach (var item in data["sources"]!.AsArray())
        {
            string name=item!.ToString();
            sources.Children.Add(ActionButton(name,()=>Versions(term,name,1),filter==name));
        }
        feed.Add(sources);
        var errors=data["errors"]!.AsArray().Select(e=>e!.ToString()).ToArray();
        if (errors.Length>0) feed.Add(Text("Sin respuesta de "+string.Join(", ",errors),14,Brushes.LightSalmon));
        var items=data.Rows("items");
        if (items.Count==0) feed.Add(Text("Sin resultados en esta página.",15,Muted));
        else feed.Add(Text($"Página {page}   ·   {items.Count} resultados",14,Muted));
        foreach (var t in items)
        {
            var line=new DockPanel { Margin=new Thickness(0,10,0,8) };
            var action=ActionButton(t.Int("track_id")>0?"Reproducir":"Descargar",()=>SelectVersion(t),true);
            action.VerticalAlignment=VerticalAlignment.Center;
            DockPanel.SetDock(action,Dock.Right);
            line.Children.Add(action);
            var view=ActionButton("Abrir fuente",()=>OpenSource(t.Str("url")));
            view.VerticalAlignment=VerticalAlignment.Center;
            DockPanel.SetDock(view,Dock.Right);
            line.Children.Add(view);
            var copy=new StackPanel { Margin=new Thickness(0,0,14,0) };
            string length=t.Int("duration")>0?"   ·   "+Time(t.Int("duration")*1000L):"";
            copy.Children.Add(Text(t.Str("source")+length+"   ·   "+t.Str("kind"),13,Accent,true));
            var name=Text(t.Str("title"),16,White,true);
            name.ToolTip=t.Str("title");
            name.Margin=new Thickness(0,4,0,3);
            copy.Children.Add(name);
            copy.Children.Add(Text(t.Str("artist")+(t.Int("track_id")>0?"   ·   En tu biblioteca":""),13,Muted));
            line.Children.Add(copy);
            feed.Add(line);
        }
        var buttons=Actions();
        if (page>1) buttons.Children.Add(ActionButton("Anterior",()=>Versions(term,filter,page-1)));
        if (data["more"]?.GetValue<bool>()==true) buttons.Children.Add(ActionButton("Más versiones",()=>Versions(term,filter,page+1),true));
        buttons.Children.Add(ActionButton("Nueva búsqueda",AddMusic));
        feed.Add(buttons);
    }

    private void OpenSource(string url)
    {
        if (!Uri.TryCreate(url,UriKind.Absolute,out var link) || link.Scheme!="https") return;
        try { System.Diagnostics.Process.Start(new System.Diagnostics.ProcessStartInfo(link.AbsoluteUri) { UseShellExecute=true }); }
        catch (Exception ex) { Notify(ex.Message); }
    }

    private void SelectVersion(JsonObject row)
    {
        if (row.Int("track_id")>0)
        {
            Run(async () =>
            {
                var source=api!;
                var song=await source.Send($"tracks/{row.Int("track_id")}");
                if (source==api) audio.Play(source.Http,[song.AsObject()],0);
            });
        }
        else QueueDownload(row.Str("url"),true);
    }

    private bool submitting;
    private void QueueDownload(string input,bool selected)
    {
        if (submitting) return;
        submitting=true;
        Run(async () =>
        {
            var source = api!;
            try { await source.Send("downloads","POST",new { input,selected }); }
            finally { submitting=false; }
            if (source==api) Go("downloads","Descargas");
        });
    }
    private void NewList(JsonObject? track)
    {
        if (Prompt("Nombre de la lista") is not string name) return;
        Run(async () =>
        {
            var source = api!;
            var list=await source.Send("playlists","POST",new { name });
            if (source != api) return;
            if (track==null) Go("playlists","Mis listas");
            else AddTo(list.Int("id"),track);
        });
    }
    private void ChooseList(JsonObject track)
    {
        Run(async () =>
        {
            var source = api!;
            var lists=(await source.Send("playlists")).Rows();
            if (api != source) return;
            var menu=Menu();
            Option(menu,"+ Nueva lista",()=>NewList(track));
            foreach (var p in lists) Option(menu,p.Str("name"),()=>AddTo(p.Int("id"),track));
            menu.IsOpen=true;
        });
    }
    private void AddTo(int id, JsonObject track) =>
        Change($"playlists/{id}/tracks","POST",new { track_ids=new[]{track.Int("id")} });
    private void Rename()
    {
        if (Prompt("Nombre de la lista",title) is not string name) return;
        var path = route;
        Run(async () => { await api!.Send(path,"PATCH",new { name }); if (route == path) Go(path,name); });
    }
    private void DeleteList()
    {
        if (!Confirm($"¿Eliminar «{title}» sin borrar sus canciones?")) return;
        var path = route;
        Run(async () => { await api!.Send(path,"DELETE"); if (route == path) { history.Clear(); Go("playlists","Mis listas",false); } });
    }
    private Button VisualButton() => ActionButton("Visualizador · "+RhythmView.Styles[visualStyle],()=>
    {
        var menu=Menu();
        for (int i=0;i<RhythmView.Styles.Length;i++)
        {
            int value=i;
            string group=i<9?"Barras  ·  ":i==RhythmView.Off?"":"Efectos  ·  ";
            if (i==9 || i==RhythmView.Off) menu.Items.Add(new Separator());
            Option(menu,(i==visualStyle?"✓  ":"")+group+RhythmView.Styles[i],()=>
            {
                visualStyle=value;
                SaveTheme();
                LoadPage();
            });
        }
        menu.IsOpen=true;
    },true);

    private void SleepMenu()
    {
        var menu = Menu();
        foreach (int min in new[]{15,30,45,60,90})
            Option(menu,$"{min} minutos",()=>{ audio.Sleep(min); Notify($"Se pausará en {min} minutos"); });
        Option(menu,"Desactivar",()=>audio.Sleep(0));
        menu.IsOpen=true;
    }
    private static string ThemeFile => System.IO.Path.Combine(Environment.GetFolderPath(
        Environment.SpecialFolder.LocalApplicationData),"Onda","appearance.txt");
    private void SaveTheme()
    {
        if (!restore) return;
        try { System.IO.File.WriteAllText(ThemeFile, Scene.SceneIndex+"|"+Accent+"|"+visualStyle); }
        catch (Exception ex) { Notify(ex.Message); }
    }
    private void RestoreTheme()
    {
        try
        {
            var values=System.IO.File.ReadAllText(ThemeFile).Split('|');
            Scene.SceneIndex=int.Parse(values[0]);
            if (values.Length>2 && int.TryParse(values[2],out int style))
                visualStyle=Math.Clamp(style,0,RhythmView.Off);
            Resources["Mint"]=new SolidColorBrush((Color)ColorConverter.ConvertFromString(values[1]));
        }
        catch { /* Primera ejecución o preferencias dañadas. */ }
    }
    private Button SceneButton(string caption,int index) =>
        ActionButton(caption,()=>{ Scene.SceneIndex=index; SaveTheme(); LoadPage(); },index==Scene.SceneIndex);
    private Button Theme(string name,byte r,byte g,byte b)
    {
        var brush = new SolidColorBrush(Color.FromRgb(r,g,b));
        var button = ActionButton(name,()=>{ Resources["Mint"]=brush; SaveTheme(); Refresh(); LoadPage(); });
        button.Foreground = brush;
        return button;
    }

    internal static IEnumerable<(long Ms,string Words)> Parse(string text)
    {
        var re = new Regex(@"\[(\d{1,4}):(\d\d)(?:[.:](\d{1,3}))?\]");
        var result = new List<(long Ms,string Words)>();
        foreach (string line in text.Split('\n'))
        {
            string words = re.Replace(line,"").Trim();
            if (words=="") continue;
            foreach (Match m in re.Matches(line))
            {
                long ms=long.Parse(m.Groups[1].Value)*60000 + long.Parse(m.Groups[2].Value)*1000 +
                    int.Parse(m.Groups[3].Value.PadRight(3,'0'));
                result.Add((ms,words));
            }
        }
        return result.OrderBy(p=>p.Ms);
    }
    private void Lyrics(List<object> feed, JsonNode? data)
    {
        feed.Add(Text(audio.Current.Str("title")+"  ·  "+audio.Current.Str("artist"),18,Accent,true));
        feed.Add(Actions(ActionButton("Actualizar letra",()=>Change($"tracks/{audio.Current.Int("id")}/lyrics/refresh","POST"))));
        foreach (var (ms,words) in Parse(data.Str("synced")))
        {
            var b=ActionButton(words,()=>audio.Seek(ms));
            b.HorizontalContentAlignment=HorizontalAlignment.Left;
            b.Background=Clear;
            b.FontSize=22;
            b.Foreground=Muted;
            lines.Add((ms,b));
            feed.Add(b);
        }
        if (lines.Count==0)
        {
            var plain=Text(data.Str("plain")==""?"Sin letra disponible.":data.Str("plain"),20,Muted);
            plain.TextWrapping=TextWrapping.Wrap;
            feed.Add(plain);
        }
    }

    private void Refresh()
    {
        Toggle.Content=audio.Active?"\uE769":"\uE768";
        Heart.Foreground=audio.Current.Int("liked")==1?Brushes.LightPink:Muted;
        Heart.Content=audio.Current.Int("liked")==1?"\uEB52":"\uEB51";
        Shuffle.Foreground=audio.Shuffle?Accent:White;
        Repeat.Foreground=audio.Repeat==0?White:Accent;
        Repeat.Content=audio.Repeat==2?"\uE8ED":"\uE8EE";
        if (shown == audio.Current) return;
        shown=audio.Current;
        Song.Text=shown==null?"Onda":shown.Str("title");
        Singer.Text=shown==null?"Elige una canción":shown.Str("artist");
        PaintCover(SmallCover,shown,false);
        if (route is "lyrics" or "now" or "queue") LoadPage();
        else if (Feed.ItemsSource is List<object> items)
        {
            for (int i=0;i<items.Count;i++) if (items[i] is Entry { Kind:"track" } entry)
                items[i]=Row(entry.Data,entry.Index,entry.Kind);
            Feed.Items.Refresh();
        }
    }
    private void Tick()
    {
        if (hideAt > 0 && Environment.TickCount64 >= hideAt) { hideAt=0; Notice.Visibility=Visibility.Collapsed; }
        audio.Tick();
        if (dragging) return;
        long pos=audio.Position,duration=audio.Duration;
        Position.Text=Time(pos);
        Length.Text=Time(duration);
        Seek.Value=duration>0?(double)pos/duration:0;
        int index=lines.FindLastIndex(l=>l.Ms<=pos);
        if (index==lineIndex) return;
        if (lineIndex>=0 && lineIndex<lines.Count) lines[lineIndex].Button.Foreground=Muted;
        lineIndex=index;
        if (index>=0)
        {
            lines[index].Button.Foreground=Accent;
            Feed.ScrollIntoView(lines[Math.Min(index+2,lines.Count-1)].Button);
        }
    }
    private void StartSeek(object sender,MouseButtonEventArgs e) => dragging=true;
    private void EndSeek(object sender,MouseButtonEventArgs e) { audio.Seek((long)(Seek.Value*audio.Duration)); dragging=false; }
    private void VolumeChanged(object sender,RoutedPropertyChangedEventArgs<double> e) => audio.Volume=(int)e.NewValue;
    private void Mute(object sender,RoutedEventArgs e)
    {
        if (Volume.Value==0) Volume.Value=oldVolume;
        else { oldVolume=Volume.Value; Volume.Value=0; }
    }
    private void ToggleClick(object sender,RoutedEventArgs e) => audio.Toggle();
    private void Previous(object sender,RoutedEventArgs e) => audio.Previous();
    private void Next(object sender,RoutedEventArgs e) => audio.Next();
    private void ShuffleClick(object sender,RoutedEventArgs e) { audio.Shuffle=!audio.Shuffle; Refresh(); }
    private void RepeatClick(object sender,RoutedEventArgs e) { audio.Repeat=(audio.Repeat+1)%3; Refresh(); }
    private void LikeCurrent(object sender,RoutedEventArgs e) { if (shown!=null) Like(shown); }
    private void Expand(object sender,RoutedEventArgs e) { if (shown!=null) Go("now","Reproduciendo"); }
    private void ShowLyrics(object sender,RoutedEventArgs e) { if (shown!=null) Go("lyrics","Letra"); }
    private void KeyPressed(object sender,KeyEventArgs e)
    {
        if (api==null) return;
        if (e.Key==Key.F && Keyboard.Modifiers==ModifierKeys.Control) { Query.Focus(); Query.SelectAll(); e.Handled=true; return; }
        if (e.Key==Key.Escape) { Back(null,null); e.Handled=true; return; }
        if (e.Key==Key.Enter && Query.IsKeyboardFocusWithin && Query.Text.Trim().Length>0)
        {
            FindMusic(Query.Text.Trim());
            e.Handled=true;
            return;
        }
        if (Keyboard.FocusedElement is TextBoxBase or PasswordBox) return;
        switch (e.Key)
        {
            case Key.Space: audio.Toggle(); break;
            case Key.Right when Keyboard.Modifiers==ModifierKeys.Control: audio.Next(); break;
            case Key.Left when Keyboard.Modifiers==ModifierKeys.Control: audio.Previous(); break;
            case Key.Right: audio.Seek(audio.Position+10000); break;
            case Key.Left: audio.Seek(audio.Position-10000); break;
            default: return;
        }
        e.Handled=true;
    }
    protected override void OnClosed(EventArgs e)
    {
        closing=true;
        timer.Stop();
        jobs.Stop();
        debounce.Stop();
        loading?.Cancel();
        audio.Dispose();
        api?.Dispose();
        base.OnClosed(e);
    }
}
