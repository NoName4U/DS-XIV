using System;
using System.Collections.Generic;
using System.IO;
using System.Net;
using System.Net.Sockets;
using System.Text;
using System.Threading;
using System.Threading.Tasks;

namespace DsxivDesktop
{
    public sealed class BridgeRequest
    {
        public string Method;
        public string Path;
        public Dictionary<string, string> Headers = new Dictionary<string, string>(StringComparer.OrdinalIgnoreCase);
        public string Body = "";
        public IPAddress Remote;

        public string Header(string name) => Headers.TryGetValue(name, out var v) ? v : null;
        public Dictionary<string, object> JsonBody => Json.Obj(Body) ?? new Dictionary<string, object>();
    }

    public sealed class BridgeResponse
    {
        public int Status = 200;
        public object Body;

        public static BridgeResponse Ok(object body) => new BridgeResponse { Body = body };
        public static BridgeResponse Error(int status, string message) =>
            new BridgeResponse { Status = status, Body = new Dictionary<string, object> { ["ok"] = false, ["error"] = message } };
    }

    /// <summary>
    /// The HTTP API the DS-XIV app talks to (port 11438). A tiny HTTP/1.1 server on a plain TcpListener: no URL reservation or admin
    /// rights needed. One JSON request per connection.
    /// </summary>
    public sealed class BridgeServer : IDisposable
    {
        public const int Port = 11438;
        const int MaxBody = 64 * 1024;

        readonly Func<BridgeRequest, Task<BridgeResponse>> handler;
        TcpListener listener;
        CancellationTokenSource cts;

        public BridgeServer(Func<BridgeRequest, Task<BridgeResponse>> handler) { this.handler = handler; }

        public void Start()
        {
            cts = new CancellationTokenSource();
            listener = new TcpListener(IPAddress.Any, Port);
            listener.Start();
            Log.I("bridge: listening on " + Port);
            Task.Run(() => AcceptLoop(cts.Token));
        }

        async Task AcceptLoop(CancellationToken ct)
        {
            while (!ct.IsCancellationRequested)
            {
                TcpClient c;
                try { c = await listener.AcceptTcpClientAsync().ConfigureAwait(false); }
                catch (Exception) { if (ct.IsCancellationRequested) return; continue; }
                _ = Task.Run(() => Handle(c));
            }
        }

        async Task Handle(TcpClient client)
        {
            using (client)
            {
                try
                {
                    client.ReceiveTimeout = 10000;
                    client.SendTimeout = 10000;
                    var stream = client.GetStream();
                    var req = await Read(stream).ConfigureAwait(false);
                    if (req == null) return;
                    req.Remote = ((IPEndPoint)client.Client.RemoteEndPoint).Address;
                    if (req.Remote.IsIPv4MappedToIPv6) req.Remote = req.Remote.MapToIPv4();
                    BridgeResponse res;
                    try { res = await handler(req).ConfigureAwait(false) ?? BridgeResponse.Error(404, "not found"); }
                    catch (Exception e) { Log.W("bridge " + req.Path + ": " + e); res = BridgeResponse.Error(500, e.Message); }
                    await Write(stream, res).ConfigureAwait(false);
                }
                catch (Exception) { /* the device went away */ }
            }
        }

        static async Task<BridgeRequest> Read(NetworkStream stream)
        {
            var buf = new List<byte>();
            var chunk = new byte[4096];
            int headerEnd = -1;
            while (headerEnd < 0)
            {
                int n = await stream.ReadAsync(chunk, 0, chunk.Length).ConfigureAwait(false);
                if (n <= 0) return null;
                for (int i = 0; i < n; i++) buf.Add(chunk[i]);
                if (buf.Count > 32 * 1024) return null;
                headerEnd = FindHeaderEnd(buf);
            }
            var head = Encoding.ASCII.GetString(buf.GetRange(0, headerEnd).ToArray());
            var lines = head.Split(new[] { "\r\n" }, StringSplitOptions.None);
            var first = lines[0].Split(' ');
            if (first.Length < 2) return null;
            var req = new BridgeRequest { Method = first[0].ToUpperInvariant(), Path = first[1].Split('?')[0] };
            for (int i = 1; i < lines.Length; i++)
            {
                int c = lines[i].IndexOf(':');
                if (c > 0) req.Headers[lines[i].Substring(0, c).Trim()] = lines[i].Substring(c + 1).Trim();
            }
            int len = 0;
            if (int.TryParse(req.Header("Content-Length"), out var l)) len = Math.Min(l, MaxBody);
            var body = new List<byte>(buf.GetRange(headerEnd + 4, buf.Count - headerEnd - 4));
            while (body.Count < len)
            {
                int n = await stream.ReadAsync(chunk, 0, Math.Min(chunk.Length, len - body.Count)).ConfigureAwait(false);
                if (n <= 0) break;
                for (int i = 0; i < n; i++) body.Add(chunk[i]);
            }
            req.Body = Encoding.UTF8.GetString(body.ToArray(), 0, Math.Min(body.Count, len));
            return req;
        }

        static int FindHeaderEnd(List<byte> b)
        {
            for (int i = 3; i < b.Count; i++)
                if (b[i - 3] == '\r' && b[i - 2] == '\n' && b[i - 1] == '\r' && b[i] == '\n') return i - 3;
            return -1;
        }

        static async Task Write(NetworkStream stream, BridgeResponse res)
        {
            var body = Encoding.UTF8.GetBytes(Json.Write(res.Body ?? new Dictionary<string, object>()));
            var head = "HTTP/1.1 " + res.Status + " " + (res.Status == 200 ? "OK" : "Error") + "\r\n"
                     + "Content-Type: application/json; charset=utf-8\r\n"
                     + "Content-Length: " + body.Length + "\r\n"
                     + "Cache-Control: no-store\r\n"
                     + "Connection: close\r\n\r\n";
            var h = Encoding.ASCII.GetBytes(head);
            await stream.WriteAsync(h, 0, h.Length).ConfigureAwait(false);
            await stream.WriteAsync(body, 0, body.Length).ConfigureAwait(false);
            await stream.FlushAsync().ConfigureAwait(false);
        }

        public void Dispose()
        {
            try { cts?.Cancel(); } catch (Exception) { }
            try { listener?.Stop(); } catch (Exception) { }
        }
    }

    /// <summary>
    /// Lets the app find this PC on the home network: it broadcasts "DSXIV-DISCOVER" to UDP port 11439 and this answers with a
    /// small JSON (the PC's name and the bridge port). Nothing secret: pairing still needs the code shown on this PC.
    /// </summary>
    public sealed class DiscoveryResponder : IDisposable
    {
        public const int Port = 11439;
        public static Func<int> SunshinePort;
        public static Func<bool> Upnp;
        UdpClient udp;
        volatile bool stopped;

        public void Start()
        {
            try
            {
                udp = new UdpClient(new IPEndPoint(IPAddress.Any, Port)) { EnableBroadcast = true };
                Task.Run(Loop);
                Log.I("discovery: listening on " + Port);
            }
            catch (Exception e) { Log.W("discovery: " + e.Message); }
        }

        async Task Loop()
        {
            while (!stopped)
            {
                try
                {
                    var r = await udp.ReceiveAsync().ConfigureAwait(false);
                    var text = Encoding.ASCII.GetString(r.Buffer);
                    if (!text.StartsWith("DSXIV-DISCOVER", StringComparison.Ordinal)) continue;
                    if (!NetInfo.IsPrivate(r.RemoteEndPoint.Address)) continue;
                    var reply = Encoding.UTF8.GetBytes(Json.Write(new Dictionary<string, object>
                    {
                        ["app"] = "dsxiv-desktop",
                        ["pcName"] = Environment.MachineName,
                        ["port"] = BridgeServer.Port,
                        // for other DS-XIV PCs on this network (LanPeers): their stream ports, and whether UPnP is on
                        ["sunshinePort"] = SunshinePort?.Invoke() ?? 0,
                        ["upnp"] = Upnp?.Invoke() ?? false,
                    }));
                    await udp.SendAsync(reply, reply.Length, r.RemoteEndPoint).ConfigureAwait(false);
                }
                catch (ObjectDisposedException) { return; }
                catch (Exception) { if (stopped) return; }
            }
        }

        public void Dispose()
        {
            stopped = true;
            try { udp?.Close(); } catch (Exception) { }
        }
    }

    /// <summary>Other DS-XIV PCs on the home network, found with the same broadcast the app uses.</summary>
    public static class LanPeers
    {
        public sealed class Peer
        {
            public string Name, Address;
            public int SunshinePort;
            public bool Upnp;
        }

        public static async Task<List<Peer>> Find(int waitMs)
        {
            var found = new Dictionary<string, Peer>();
            try
            {
                using (var udp = new UdpClient(new IPEndPoint(IPAddress.Any, 0)) { EnableBroadcast = true })
                {
                    var ask = Encoding.ASCII.GetBytes("DSXIV-DISCOVER");
                    var targets = new List<IPAddress> { IPAddress.Broadcast };
                    foreach (var a in NetInfo.LanAddresses())
                    {
                        var parts = a.Split('.');
                        if (parts.Length == 4 && IPAddress.TryParse(parts[0] + "." + parts[1] + "." + parts[2] + ".255", out var b)) targets.Add(b);
                    }
                    foreach (var t in targets)
                        try { await udp.SendAsync(ask, ask.Length, new IPEndPoint(t, DiscoveryResponder.Port)).ConfigureAwait(false); } catch (Exception) { }
                    var until = DateTime.UtcNow.AddMilliseconds(waitMs);
                    while (true)
                    {
                        var left = until - DateTime.UtcNow;
                        if (left <= TimeSpan.Zero) break;
                        var recv = udp.ReceiveAsync();
                        if (await Task.WhenAny(recv, Task.Delay(left)).ConfigureAwait(false) != recv) break;
                        var r = recv.Result;
                        try
                        {
                            var o = Json.Parse(Encoding.UTF8.GetString(r.Buffer)) as Dictionary<string, object>;
                            if (o == null || !"dsxiv-desktop".Equals(o.GetValueOrDefault("app") as string)) continue;
                            var name = o.GetValueOrDefault("pcName") as string ?? "";
                            if (string.Equals(name, Environment.MachineName, StringComparison.OrdinalIgnoreCase)) continue; // this PC
                            found[name] = new Peer
                            {
                                Name = name,
                                Address = r.RemoteEndPoint.Address.ToString(),
                                SunshinePort = Convert.ToInt32(o.GetValueOrDefault("sunshinePort") ?? 0),
                                Upnp = o.GetValueOrDefault("upnp") is bool u && u,
                            };
                        }
                        catch (Exception) { }
                    }
                }
            }
            catch (Exception e) { Log.W("lan peers: " + e.Message); }
            return new List<Peer>(found.Values);
        }
    }
}
