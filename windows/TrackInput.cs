using System.IO;
using System.Net;
using System.Net.Http;
using System.Net.Http.Headers;
using System.Runtime.InteropServices;
using LibVLCSharp.Shared;

namespace Onda;

/// <summary>LibVLC lee desde el cliente autenticado. Cada salto solicita el rango necesario.</summary>
internal sealed class TrackInput(HttpClient http, int id) : MediaInput
{
    private readonly CancellationTokenSource stop = new();
    private readonly byte[] buffer = new byte[65536];
    private HttpResponseMessage? response;
    private Stream? stream;
    private ulong length, position;

    public void Cancel() => stop.Cancel();

    private bool Start(ulong offset)
    {
        Close();
        try
        {
            using var request = new HttpRequestMessage(HttpMethod.Get, $"tracks/{id}/stream");
            if (offset > 0) request.Headers.Range = new RangeHeaderValue(checked((long)offset), null);
            using var timeout = CancellationTokenSource.CreateLinkedTokenSource(stop.Token);
            timeout.CancelAfter(TimeSpan.FromSeconds(20));
            response = http.SendAsync(request, HttpCompletionOption.ResponseHeadersRead, timeout.Token)
                .ConfigureAwait(false).GetAwaiter().GetResult();
            if (!response.IsSuccessStatusCode || (offset > 0 && (response.StatusCode != HttpStatusCode.PartialContent ||
                response.Content.Headers.ContentRange?.From != (long)offset))) { Close(); return false; }
            if (offset == 0) length = (ulong)(response.Content.Headers.ContentLength ?? -1L);
            stream = response.Content.ReadAsStream(timeout.Token);
            position = offset;
            return true;
        }
        catch { Close(); return false; }
    }

    public override bool Open(out ulong size)
    {
        bool ok = Start(0);
        size = length;
        return ok;
    }

    public override int Read(IntPtr buf, uint len)
    {
        if (position == length) return 0;
        if (stream == null) return -1;
        try
        {
            using var timeout = CancellationTokenSource.CreateLinkedTokenSource(stop.Token);
            timeout.CancelAfter(TimeSpan.FromSeconds(25));
            int n = stream.ReadAsync(buffer.AsMemory(0, (int)Math.Min(len, (uint)buffer.Length)), timeout.Token)
                .AsTask().ConfigureAwait(false).GetAwaiter().GetResult();
            Marshal.Copy(buffer, 0, buf, n);
            position += (uint)n;
            return n;
        }
        catch { return -1; }
    }

    public override bool Seek(ulong offset)
    {
        if (offset > length || stop.IsCancellationRequested) return false;
        if (offset == position) return true;
        if (offset == length) { position = offset; Close(); return true; }
        return Start(offset);
    }
    public override void Close()
    {
        stream?.Dispose();
        response?.Dispose();
        stream = null;
        response = null;
    }
    protected override void Dispose(bool disposing)
    {
        if (disposing) { Close(); stop.Dispose(); }
        base.Dispose(disposing);
    }
}
