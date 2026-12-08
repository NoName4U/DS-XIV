using System;
using System.Collections.Generic;
using System.Linq;
using System.Net;
using System.Net.Http;
using System.Net.Sockets;
using System.Text;
using System.Text.RegularExpressions;
using System.Threading.Tasks;
using System.Xml.Linq;

namespace DsxivDesktop
{
    /// <summary>
    /// A small UPnP Internet Gateway Device client: finds the router, asks it to forward ports to this PC, and reads the public
    /// address. Sunshine forwards its own streaming ports (its "upnp" setting); this forwards DS-XIV Desktop's port and the XIV Duo
    /// plugin's port, so pairing info, the one-time password and the companion work from outside too.
    /// </summary>
    public sealed class Upnp
    {
        string controlUrl;
        string serviceType;
        string localIp;

        public string Status { get; private set; } = "not checked yet";
        public string PublicAddress { get; private set; }

        static readonly string[] Services =
        {
            "urn:schemas-upnp-org:service:WANIPConnection:2",
            "urn:schemas-upnp-org:service:WANIPConnection:1",
            "urn:schemas-upnp-org:service:WANPPPConnection:1",
        };

        public async Task<bool> Refresh(IEnumerable<KeyValuePair<int, string>> ports)
        {
            try
            {
                if (controlUrl == null && !await Discover().ConfigureAwait(false))
                {
                    Status = "no router answered (UPnP is off on the router, or not supported)";
                    PublicAddress = null;
                    return false;
                }
                var ext = await Soap("GetExternalIPAddress", "").ConfigureAwait(false);
                PublicAddress = Tag(ext, "NewExternalIPAddress");
                if (PublicAddress != null && IPAddress.TryParse(PublicAddress, out var pub) && NetInfo.IsPrivate(pub))
                {
                    Status = "the router's own address is private (" + PublicAddress
                           + "): the internet provider shares one address between homes (CGNAT), so the router can't be reached from outside";
                    PublicAddress = null;
                    return false;
                }
                int ok = 0, total = 0;
                foreach (var p in ports)
                {
                    total++;
                    var args = "<NewRemoteHost></NewRemoteHost>"
                             + "<NewExternalPort>" + p.Key + "</NewExternalPort>"
                             + "<NewProtocol>" + p.Value + "</NewProtocol>"
                             + "<NewInternalPort>" + p.Key + "</NewInternalPort>"
                             + "<NewInternalClient>" + localIp + "</NewInternalClient>"
                             + "<NewEnabled>1</NewEnabled>"
                             + "<NewPortMappingDescription>DS-XIV " + p.Key + "</NewPortMappingDescription>"
                             + "<NewLeaseDuration>0</NewLeaseDuration>";
                    try { await Soap("AddPortMapping", args).ConfigureAwait(false); ok++; }
                    catch (Exception e) { Log.W("upnp map " + p.Key + "/" + p.Value + ": " + e.Message); }
                }
                Status = ok == total
                    ? "router ports open, public address " + (PublicAddress ?? "unknown")
                    : "the router opened " + ok + " of " + total + " ports";
                return ok == total;
            }
            catch (Exception e)
            {
                controlUrl = null; // find the router again next time
                Status = "router error: " + e.Message;
                Log.W("upnp: " + e.Message);
                return false;
            }
        }

        public async Task Remove(IEnumerable<KeyValuePair<int, string>> ports)
        {
            if (controlUrl == null) return;
            foreach (var p in ports)
            {
                try
                {
                    await Soap("DeletePortMapping", "<NewRemoteHost></NewRemoteHost><NewExternalPort>" + p.Key
                        + "</NewExternalPort><NewProtocol>" + p.Value + "</NewProtocol>").ConfigureAwait(false);
                }
                catch (Exception) { }
            }
            Status = "off";
        }

        async Task<bool> Discover()
        {
            const string req = "M-SEARCH * HTTP/1.1\r\nHOST: 239.255.255.250:1900\r\nMAN: \"ssdp:discover\"\r\nMX: 2\r\n"
                             + "ST: urn:schemas-upnp-org:device:InternetGatewayDevice:1\r\n\r\n";
            var locations = new List<string>();
            using (var udp = new UdpClient(new IPEndPoint(IPAddress.Any, 0)))
            {
                var data = Encoding.ASCII.GetBytes(req);
                var ep = new IPEndPoint(IPAddress.Parse("239.255.255.250"), 1900);
                await udp.SendAsync(data, data.Length, ep).ConfigureAwait(false);
                await udp.SendAsync(data, data.Length, ep).ConfigureAwait(false);
                var until = DateTime.UtcNow.AddSeconds(3);
                while (DateTime.UtcNow < until)
                {
                    var t = udp.ReceiveAsync();
                    if (await Task.WhenAny(t, Task.Delay(until - DateTime.UtcNow)).ConfigureAwait(false) != t) break;
                    var text = Encoding.ASCII.GetString(t.Result.Buffer);
                    var m = Regex.Match(text, @"^LOCATION:\s*(\S+)", RegexOptions.IgnoreCase | RegexOptions.Multiline);
                    if (m.Success && !locations.Contains(m.Groups[1].Value)) locations.Add(m.Groups[1].Value);
                }
            }
            using (var http = new HttpClient { Timeout = TimeSpan.FromSeconds(5) })
            {
                foreach (var loc in locations)
                {
                    try
                    {
                        var xml = XDocument.Parse(await http.GetStringAsync(loc).ConfigureAwait(false));
                        foreach (var svc in xml.Descendants().Where(e => e.Name.LocalName == "service"))
                        {
                            var type = svc.Elements().FirstOrDefault(e => e.Name.LocalName == "serviceType")?.Value?.Trim();
                            var ctl = svc.Elements().FirstOrDefault(e => e.Name.LocalName == "controlURL")?.Value?.Trim();
                            if (type == null || ctl == null || !Services.Contains(type)) continue;
                            var baseUri = new Uri(loc);
                            controlUrl = new Uri(baseUri, ctl).ToString();
                            serviceType = type;
                            localIp = LocalAddressFor(baseUri.Host);
                            Log.I("upnp: router " + baseUri.Host + " (" + type + "), this PC " + localIp);
                            return localIp != null;
                        }
                    }
                    catch (Exception e) { Log.W("upnp device " + loc + ": " + e.Message); }
                }
            }
            return false;
        }

        /// <summary>the address this PC uses to reach the router</summary>
        static string LocalAddressFor(string routerHost)
        {
            try
            {
                using (var s = new Socket(AddressFamily.InterNetwork, SocketType.Dgram, ProtocolType.Udp))
                {
                    s.Connect(routerHost, 1900); // no packet is sent; it only picks the interface
                    return ((IPEndPoint)s.LocalEndPoint).Address.ToString();
                }
            }
            catch (Exception) { return NetInfo.LanAddresses().FirstOrDefault(); }
        }

        async Task<string> Soap(string action, string args)
        {
            var body = "<?xml version=\"1.0\"?>"
                     + "<s:Envelope xmlns:s=\"http://schemas.xmlsoap.org/soap/envelope/\" s:encodingStyle=\"http://schemas.xmlsoap.org/soap/encoding/\">"
                     + "<s:Body><u:" + action + " xmlns:u=\"" + serviceType + "\">" + args + "</u:" + action + "></s:Body></s:Envelope>";
            using (var http = new HttpClient { Timeout = TimeSpan.FromSeconds(6) })
            {
                var req = new HttpRequestMessage(HttpMethod.Post, controlUrl)
                {
                    Content = new StringContent(body, Encoding.UTF8, "text/xml"),
                };
                req.Headers.TryAddWithoutValidation("SOAPACTION", "\"" + serviceType + "#" + action + "\"");
                using (var r = await http.SendAsync(req).ConfigureAwait(false))
                {
                    var text = await r.Content.ReadAsStringAsync().ConfigureAwait(false);
                    if (!r.IsSuccessStatusCode)
                        throw new Exception(action + " refused (" + (int)r.StatusCode + " " + (Tag(text, "errorDescription") ?? "") + ")");
                    return text;
                }
            }
        }

        static string Tag(string xml, string name)
        {
            var m = Regex.Match(xml ?? "", "<(?:\\w+:)?" + name + ">([^<]*)</");
            return m.Success ? m.Groups[1].Value.Trim() : null;
        }
    }
}
