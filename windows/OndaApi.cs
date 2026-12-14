using System.Globalization;
using System.IO;
using System.Net;
using System.Net.Http;
using System.Net.Http.Json;
using System.Security.Cryptography;
using System.Text;
using System.Text.Json.Nodes;
using System.Windows.Media.Imaging;

namespace Onda;

internal static class Json
{
    internal static string Str(this JsonNode? n, string key) => n?[key]?.ToString() ?? "";
    internal static int Int(this JsonNode? n, string key) => int.TryParse(n.Str(key), out var i) ? i : 0;
    internal static double Number(this JsonNode? n, string key) =>
        double.TryParse(n.Str(key), NumberStyles.Float, CultureInfo.InvariantCulture, out var d) ? d : 0;
    internal static List<JsonObject> Rows(this JsonNode? n, string? key = null) =>
        ((key == null ? n : n?[key]) as JsonArray)?.OfType<JsonObject>().ToList() ?? [];
}

internal sealed class OndaApi : IDisposable
{
    private static readonly string Folder = Path.Combine(
        Environment.GetFolderPath(Environment.SpecialFolder.LocalApplicationData), "Onda");
    private static readonly string Cache = Path.Combine(Folder, "session.dat");
    private readonly CookieContainer cookies = new();
    public HttpClient Http { get; }
    public string Address { get; }

    public OndaApi(string address, string cookie = "", HttpMessageHandler? testHandler = null)
    {
        if (!address.Contains("://")) address = "https://" + address;
        if (!Uri.TryCreate(address, UriKind.Absolute, out var uri) ||
            uri.Scheme is not ("http" or "https") || uri.AbsolutePath != "/" ||
            uri.UserInfo != "" || uri.Query != "" || uri.Fragment != "")
            throw new ArgumentException("Indica el dominio o la IP del servidor, con el puerto si procede.");
        Address = uri.GetLeftPart(UriPartial.Authority);
        if (cookie.Length > 0) cookies.Add(uri, new Cookie("onda_session", cookie, "/"));
        Http = new HttpClient(testHandler ?? new HttpClientHandler
        {
            CookieContainer = cookies, AllowAutoRedirect = false,
            AutomaticDecompression = DecompressionMethods.None
        }) { BaseAddress = new Uri(Address + "/api/"), Timeout = TimeSpan.FromSeconds(40) };
    }

    public static (string Address, string Cookie) Restore()
    {
        try
        {
            var bytes = ProtectedData.Unprotect(File.ReadAllBytes(Cache), null, DataProtectionScope.CurrentUser);
            var pair = Encoding.UTF8.GetString(bytes).Split('\n', 2);
            return (pair[0], pair[1]);
        }
        catch { return ("https://onda.thelym.space", ""); }
    }

    public void Remember()
    {
        var value = cookies.GetCookies(Http.BaseAddress!)["onda_session"]?.Value ?? "";
        var bytes = Encoding.UTF8.GetBytes(Address + "\n" + value);
        Directory.CreateDirectory(Folder);
        File.WriteAllBytes(Cache, ProtectedData.Protect(bytes, null, DataProtectionScope.CurrentUser));
    }
    public static void Forget() => File.Delete(Cache);

    public async Task<JsonNode> Send(string path, string method = "GET", object? data = null,
        CancellationToken token = default)
    {
        using var request = new HttpRequestMessage(new HttpMethod(method), path);
        if (data != null) request.Content = JsonContent.Create(data);
        using var response = await Http.SendAsync(request, token).ConfigureAwait(false);
        var text = await response.Content.ReadAsStringAsync(token).ConfigureAwait(false);
        JsonNode? json;
        try { json = JsonNode.Parse(text); }
        catch (System.Text.Json.JsonException) { throw new IOException("El servidor no ha devuelto datos de Onda."); }
        if (!response.IsSuccessStatusCode)
        {
            var reason = json is JsonObject ? json.Str("detail") : "";
            throw new HttpRequestException(reason.Length > 0 ? reason : $"Error HTTP {(int)response.StatusCode}",
                null, response.StatusCode);
        }
        return json ?? throw new IOException("Respuesta vacía.");
    }

    // Los accesos a la caché se hacen desde el dispatcher de la vista.
    private readonly Dictionary<string,Task<BitmapImage?>> covers = new();
    private readonly SemaphoreSlim slots = new(6);
    public Task<BitmapImage?> Cover(string id, bool large)
    {
        if (string.IsNullOrEmpty(id) || !id.All(char.IsAsciiLetterOrDigit)) return Task.FromResult<BitmapImage?>(null);
        var path = "covers/" + id + (large ? "" : "?size=s");
        if (covers.TryGetValue(path, out var hit)) return hit;
        if (covers.Count >= 128) covers.Remove(covers.Keys.First());
        return covers[path] = ReadCover(path, large);
    }
    private async Task<BitmapImage?> ReadCover(string path, bool large)
    {
        await slots.WaitAsync().ConfigureAwait(false);
        try
        {
            var bytes = await Http.GetByteArrayAsync(path).ConfigureAwait(false);
            using var source = new MemoryStream(bytes);
            var bitmap = new BitmapImage();
            bitmap.BeginInit();
            bitmap.CacheOption = BitmapCacheOption.OnLoad;
            bitmap.DecodePixelWidth = large ? 720 : 192;
            bitmap.StreamSource = source;
            bitmap.EndInit();
            bitmap.Freeze();
            return bitmap;
        }
        catch { return null; }
        finally { slots.Release(); }
    }
    public void Dispose() => Http.Dispose();
}
