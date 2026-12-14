using System.Net.Http;
using System.Text.Json.Nodes;
using System.Windows.Threading;
using LibVLCSharp.Shared;
using Windows.Media;
using Player = LibVLCSharp.Shared.MediaPlayer;

namespace Onda;

internal sealed class Playback : IDisposable
{
    private readonly Dispatcher dispatcher = Dispatcher.CurrentDispatcher;
    private readonly LibVLC engine;
    private readonly Player player;
    private readonly Windows.Media.Playback.MediaPlayer? system;
    private readonly SystemMediaTransportControls? controls;
    private readonly Stack<int> previous = new();
    private TrackInput? input;
    private Media? media;
    private HttpClient? http;
    private int index = -1;
    private int volume = 85;
    private bool closed;
    private bool ended;
    private long started, heard;
    private bool reported;
    private long deadline;

    public event Action? Changed;
    public event Action<string>? Failure;
    public event Action<int, double>? Listened;
    public List<JsonObject> Queue { get; private set; } = [];
    public JsonObject? Current => index >= 0 && index < Queue.Count ? Queue[index] : null;
    public int Index => index;
    public bool Shuffle { get; set; }
    public int Repeat { get; set; }
    public bool Active { get; private set; }
    public long Position => Math.Max(0, player.Time);
    public long Duration => player.Length > 0 ? player.Length : (long)(Current.Number("duration") * 1000);
    public int Volume { set { volume = value; player.Volume = value; } }
    public void Seek(long position) { if (Current != null) player.Time = Math.Clamp(position, 0, Duration); }

    public Playback()
    {
        Core.Initialize();
        engine = new LibVLC("--no-video", "--quiet");
        player = new Player(engine);
        player.EndReached += (_, _) => Post(() => Next(true));
        player.EncounteredError += (_, _) => Post(() =>
        {
            ended = true;
            SetState(false);
            Failure?.Invoke("No se pudo reproducir la canción. Comprueba la red y la sesión.");
        });
        player.Playing += (_, _) => Post(() => { player.Volume = volume; SetState(true); });
        player.Paused += (_, _) => Post(() => SetState(false));
        try
        {
            system = new Windows.Media.Playback.MediaPlayer();
            system.CommandManager.IsEnabled = false;
            controls = system.SystemMediaTransportControls;
            controls.IsPlayEnabled = controls.IsPauseEnabled = true;
            controls.IsNextEnabled = controls.IsPreviousEnabled = true;
            controls.ButtonPressed += SystemButton;
        }
        catch (Exception) { controls = null; } // Windows N sin el paquete multimedia.
    }

    private void SystemButton(SystemMediaTransportControls sender, SystemMediaTransportControlsButtonPressedEventArgs args)
    {
        Post(() =>
        {
            switch (args.Button)
            {
                case SystemMediaTransportControlsButton.Next: Next(); break;
                case SystemMediaTransportControlsButton.Previous: Previous(); break;
                case SystemMediaTransportControlsButton.Play: if (!Active) Toggle(); break;
                case SystemMediaTransportControlsButton.Pause: if (Active) Toggle(); break;
            }
        });
    }

    // Jamás detener o reemplazar una pista desde el hilo de eventos de libVLC.
    private void Post(Action apply)
    {
        var current = input;
        if (closed || current == null) return;
        dispatcher.InvokeAsync(() => { if (!closed && current == input) apply(); });
    }

    private void SetState(bool playing)
    {
        Active = playing;
        if (controls != null)
            controls.PlaybackStatus = playing ? MediaPlaybackStatus.Playing : MediaPlaybackStatus.Paused;
        Changed?.Invoke();
    }

    public void Play(HttpClient connection, IEnumerable<JsonObject> tracks, int selected)
    {
        var copy = tracks.ToList();
        if (selected < 0 || selected >= copy.Count) return;
        previous.Clear();
        Queue = copy;
        http = connection;
        Start(selected);
    }

    public void Start(int selected)
    {
        if (http == null || selected < 0 || selected >= Queue.Count) return;
        StopInput();
        index = selected;
        ended = reported = false;
        heard = 0;
        started = Environment.TickCount64;
        input = new TrackInput(http, Current.Int("id"));
        media = new Media(engine, input);
        if (controls != null)
        {
            controls.IsEnabled = true;
            var updater = controls.DisplayUpdater;
            updater.Type = MediaPlaybackType.Music;
            updater.MusicProperties.Title = Current.Str("title");
            updater.MusicProperties.Artist = Current.Str("artist");
            updater.MusicProperties.AlbumTitle = Current.Str("album");
            updater.Update();
        }
        if (!player.Play(media)) { ended = true; Failure?.Invoke("No se pudo iniciar el audio."); }
        SetState(!ended);
    }

    public void Toggle()
    {
        if (Current == null) return;
        if (ended) Start(index);
        else player.SetPause(Active);
    }
    public void Next(bool automatic = false)
    {
        if (Current == null) return;
        if (automatic && Repeat == 2) { Start(index); return; }
        if (Shuffle && Queue.Count > 1)
        {
            previous.Push(index);
            Start((index + Random.Shared.Next(1, Queue.Count)) % Queue.Count);
        }
        else if (index + 1 < Queue.Count) Start(index + 1);
        else if (!automatic || Repeat == 1) Start(0);
        else { ended = true; SetState(false); }
    }

    public void Previous()
    {
        if (Current == null) return;
        if (Position > 4000) Seek(0);
        else Start(Shuffle && previous.Count > 0 ? previous.Pop() : Math.Max(0, index - 1));
    }

    public void Enqueue(HttpClient connection, JsonObject track, bool next)
    {
        if (Current == null) { Play(connection, [track], 0); return; }
        previous.Clear();
        Queue.Insert(next ? index + 1 : Queue.Count, track);
    }

    public void Remove(int i)
    {
        if (i < 0 || i >= Queue.Count) return;
        Queue.RemoveAt(i);
        previous.Clear();
        if (Queue.Count == 0) Clear();
        else if (i == index) Start(Math.Min(index, Queue.Count - 1));
        else if (i < index) index--;
    }

    public void Sleep(int minutes)
    {
        deadline = minutes <= 0 ? 0 : Environment.TickCount64 + 60000L * minutes;
        player.Volume = volume;
    }

    public void Tick()
    {
        long now = Environment.TickCount64;
        if (deadline > 0 && deadline - now < 10000)
        {
            player.Volume = (int)(volume * Math.Clamp((deadline - now) / 10000.0, 0, 1));
            if (deadline <= now) { if (Active) player.SetPause(true); Sleep(0); }
        }
        if (Current != null && player.IsPlaying && !reported)
        {
            heard += Math.Clamp(now - started, 0, 1000);
            if (heard >= 30000 || (Duration > 0 && heard >= Duration / 2))
            {
                reported = true;
                Listened?.Invoke(Current.Int("id"), heard / 1000d);
            }
        }
        started = now;
    }

    private void StopInput()
    {
        var old = input;
        input = null;
        old?.Cancel();
        player.Stop();
        player.Media = null;
        media?.Dispose();
        media = null;
        old?.Dispose();
    }

    public void Clear()
    {
        StopInput();
        previous.Clear();
        Queue.Clear();
        index = -1;
        deadline = 0;
        http = null;
        SetState(false);
        if (controls != null) controls.IsEnabled = false;
    }

    public void Dispose()
    {
        closed = true;
        if (controls != null) controls.ButtonPressed -= SystemButton;
        StopInput();
        system?.Dispose();
        player.Dispose();
        engine.Dispose();
    }
}
