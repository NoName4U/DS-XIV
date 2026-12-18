package com.limelight.dsxiv;

import android.content.Context;
import android.content.SharedPreferences;
import android.os.Build;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.DatagramPacket;
import java.net.DatagramSocket;
import java.net.HttpURLConnection;
import java.net.InetAddress;
import java.net.SocketTimeoutException;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

/**
 * The link to DS-XIV Desktop on the PC (its API on port 11438): pairing with the 6-digit code, the Moonlight PIN, the
 * one-time password, and telling it when a stream starts and ends. Every call blocks: run them off the main thread.
 */
public final class DesktopLink {
    public static final int BRIDGE_PORT = 11438;
    public static final int DISCOVERY_PORT = 11439;
    private static final String PREFS = "dsxiv_desktop";
    /** every PC this device paired with: a copy of PREFS for each, by its simplified name */
    private static final String SAVED_PCS = "dsxiv_desktop_pcs";
    private static final int TIMEOUT_MS = 6000;

    private final SharedPreferences prefs;
    private final SharedPreferences saved;
    private final Context app;

    public DesktopLink(Context context) {
        app = context.getApplicationContext();
        prefs = app.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
        saved = app.getSharedPreferences(SAVED_PCS, Context.MODE_PRIVATE);
        // from before several PCs: keep the paired one
        if (isPaired() && !pcName().isEmpty() && !saved.contains(simple(pcName()))) {
            remember();
        }
    }

    // ---- several PCs: PREFS holds the one in use; SAVED_PCS a copy of each ----

    /** Copies the PC in use to the saved PCs. */
    private void remember() {
        String key = simple(pcName());
        if (!isPaired() || key.isEmpty()) {
            return;
        }
        JSONObject o = new JSONObject();
        try {
            for (java.util.Map.Entry<String, ?> en : prefs.getAll().entrySet()) {
                o.put(en.getKey(), en.getValue());
            }
        } catch (JSONException ignored) {
        }
        saved.edit().putString(key, o.toString()).apply();
    }

    /**
     * Before streaming a PC: makes it the PC in use if this device paired with it (by its name or address), so the
     * stream's companion, monitors and "start FFXIV" talk to it with its own pairing. Pairing with a second PC no longer
     * replaces the first (before 0.8.13, the Steam Deck's pairing replaced the Windows PC's, and FFXIV didn't start there).
     * True if the PC is paired.
     */
    public boolean useFor(String host, String name) {
        // by name first, then the home address, then the internet address (PCs at one home share that one)
        for (int how = 0; how < 3; how++) {
            if (isPaired() && matches(how, prefs.getString("pcName", ""), prefs.getString("lan", ""), prefs.getString("public", ""), host, name)) {
                return true;
            }
            for (java.util.Map.Entry<String, ?> en : saved.getAll().entrySet()) {
                try {
                    JSONObject o = new JSONObject(String.valueOf(en.getValue()));
                    if (o.optString("token", "").isEmpty()
                            || !matches(how, o.optString("pcName", ""), o.optString("lan", ""), o.optString("public", ""), host, name)) {
                        continue;
                    }
                    load(o);
                    return true;
                } catch (JSONException ignored) {
                }
            }
        }
        return false;
    }

    /** Makes a saved PC the PC in use. */
    private void load(JSONObject o) throws JSONException {
        SharedPreferences.Editor e = prefs.edit().clear();
        java.util.Iterator<String> keys = o.keys();
        while (keys.hasNext()) {
            String k = keys.next();
            Object v = o.get(k);
            if (v instanceof Boolean) {
                e.putBoolean(k, (Boolean) v);
            } else if (v instanceof Integer) {
                e.putInt(k, (Integer) v);
            } else if (v instanceof Long) {
                e.putLong(k, (Long) v);
            } else {
                e.putString(k, String.valueOf(v));
            }
        }
        e.apply();
    }

    /** A PC this device is paired with. */
    public static final class PairedPc {
        public final String key;
        public final String name;
        public final String lan;

        PairedPc(String key, String name, String lan) {
            this.key = key;
            this.name = name;
            this.lan = lan;
        }
    }

    /** Every PC this device is paired with, by name. */
    public List<PairedPc> pairedPcs() {
        remember(); // the PC in use, in case it was paired before it was saved
        List<PairedPc> out = new java.util.ArrayList<PairedPc>();
        for (java.util.Map.Entry<String, ?> en : saved.getAll().entrySet()) {
            try {
                JSONObject o = new JSONObject(String.valueOf(en.getValue()));
                if (!o.optString("token", "").isEmpty()) {
                    String name = o.optString("pcName", "");
                    out.add(new PairedPc(en.getKey(), name.isEmpty() ? en.getKey() : name, o.optString("lan", "")));
                }
            } catch (JSONException ignored) {
            }
        }
        java.util.Collections.sort(out, new java.util.Comparator<PairedPc>() {
            @Override
            public int compare(PairedPc a, PairedPc b) {
                return a.name.compareToIgnoreCase(b.name);
            }
        });
        return out;
    }

    /** Makes a PC from pairedPcs() the PC in use (to unpair it). True if it's still saved. */
    public boolean useSaved(String key) {
        try {
            String json = saved.getString(key, null);
            if (json == null) {
                return false;
            }
            load(new JSONObject(json));
            return isPaired();
        } catch (JSONException e) {
            return false;
        }
    }

    private static boolean matches(int how, String pcName, String lan, String pub, String host, String name) {
        if (how == 0) {
            return name != null && !simple(name).isEmpty() && simple(name).equals(simple(pcName));
        }
        if (host == null || host.isEmpty() || Anywhere.LOCAL.equals(host)) {
            return false;
        }
        return how == 1 ? host.equals(lan) : host.equals(pub);
    }

    // ---- what's saved after pairing ----

    public boolean isPaired() {
        return !token().isEmpty();
    }

    public String token() {
        return prefs.getString("token", "");
    }

    public String pcName() {
        return prefs.getString("pcName", "");
    }

    public String lanAddress() {
        return prefs.getString("lan", "");
    }

    /** The PC's internet address, as DS-XIV Desktop last reported it (for reaching it away from home). */
    public String publicAddress() {
        return prefs.getString("public", "");
    }

    /** The PC's addresses to try outside a stream: home network first, then the internet. */
    public List<String> knownHosts() {
        List<String> out = new java.util.ArrayList<String>();
        if (!lanAddress().isEmpty()) {
            out.add(lanAddress());
        }
        if (Anywhere.ready(app)) {
            out.add(Anywhere.LOCAL); // "Play anywhere": the PC's link through the tunnel
        }
        if (!publicAddress().isEmpty() && !out.contains(publicAddress())) {
            out.add(publicAddress());
        }
        return out;
    }

    /** DS-XIV Desktop asks for H.264 when the codec setting is Auto (Linux with AMD graphics, like the Steam Deck). */
    public boolean preferH264() {
        return prefs.getBoolean("preferH264", false);
    }

    public int sunshinePort() {
        return prefs.getInt("sunshinePort", 0);
    }

    /** Forgets the PC in use (other paired PCs stay). */
    public void forget() {
        String key = simple(pcName());
        if (!key.isEmpty()) {
            saved.edit().remove(key).apply();
        }
        prefs.edit().clear().apply();
    }

    /**
     * Unpairs: tells DS-XIV Desktop to forget this device (there and in its Sunshine), if the PC answers, then forgets the PC
     * here. Blocks for a few seconds at most: run it off the main thread. True if the PC heard it.
     */
    public boolean unpair() {
        boolean told = false;
        if (isPaired()) {
            for (String host : knownHosts()) {
                try {
                    call(host, "/api/unpair", new JSONObject(), true, 4000);
                    told = true;
                    break;
                } catch (Exception ignored) {
                }
            }
        }
        forget();
        return told;
    }

    /** If this device paired with this PC (from the app's PC list), makes it the PC in use and returns true. */
    public boolean isThisPc(com.limelight.nvstream.http.ComputerDetails pc) {
        if (pc == null) {
            return false;
        }
        if (useFor(null, pc.name)) {
            return true;
        }
        for (com.limelight.nvstream.http.ComputerDetails.AddressTuple a : new com.limelight.nvstream.http.ComputerDetails.AddressTuple[]{
                pc.localAddress, pc.remoteAddress, pc.manualAddress, pc.activeAddress}) {
            if (a != null && useFor(a.address, null)) {
                return true;
            }
        }
        return false;
    }

    static String simple(String name) {
        if (name == null) {
            return "";
        }
        return name.toLowerCase(java.util.Locale.ROOT).replaceAll("[^a-z0-9]", "");
    }

    void save(String token, JSONObject info, String reachedAt) {
        SharedPreferences.Editor e = prefs.edit();
        if (token != null) {
            // a new pairing: start this PC's details afresh (the PC before it stays in the saved PCs)
            e.clear();
            e.putString("token", token);
        }
        e.putString("pcName", info.optString("pcName", ""));
        saveDuo(e, info.optJSONObject("companion"));
        JSONObject video = info.optJSONObject("video");
        if (video != null) {
            e.putBoolean("preferH264", video.optBoolean("preferH264", false));
        }
        JSONObject sunshine = info.optJSONObject("sunshine");
        if (sunshine != null) {
            e.putInt("sunshinePort", sunshine.optInt("port", 0));
        }
        if (Anywhere.LOCAL.equals(reachedAt)) {
            // paired through Play anywhere: remember the PC's home address for when the handheld is on its network
            List<String> lan = lanAddresses(info, null);
            reachedAt = lan.isEmpty() ? null : lan.get(0);
        }
        if (reachedAt != null) {
            e.putString("lan", reachedAt);
        }
        String pub = publicAddress(info);
        if (!pub.isEmpty()) {
            e.putString("public", pub);
        }
        e.apply();
        remember();
    }

    public static String deviceName() {
        String model = Build.MODEL == null ? "Android" : Build.MODEL;
        return model.length() > 40 ? model.substring(0, 40) : model;
    }

    // ---- finding the PC on the home network ----

    public static final class Found {
        public final String address;
        public final String pcName;

        Found(String address, String pcName) {
            this.address = address;
            this.pcName = pcName;
        }
    }

    /** Broadcasts to the home network and collects every DS-XIV Desktop that answers within ~1.5 s. */
    public static List<Found> discover() {
        List<Found> found = new ArrayList<>();
        DatagramSocket socket = null;
        try {
            socket = new DatagramSocket();
            socket.setBroadcast(true);
            socket.setSoTimeout(300);
            byte[] ask = "DSXIV-DISCOVER".getBytes(StandardCharsets.US_ASCII);
            InetAddress broadcast = InetAddress.getByName("255.255.255.255");
            for (int i = 0; i < 2; i++) {
                socket.send(new DatagramPacket(ask, ask.length, broadcast, DISCOVERY_PORT));
            }
            long until = System.currentTimeMillis() + 1500;
            byte[] buf = new byte[2048];
            while (System.currentTimeMillis() < until) {
                DatagramPacket p = new DatagramPacket(buf, buf.length);
                try {
                    socket.receive(p);
                } catch (SocketTimeoutException e) {
                    continue;
                }
                String addr = p.getAddress().getHostAddress();
                boolean dup = false;
                for (Found f : found) {
                    dup |= f.address.equals(addr);
                }
                if (dup) {
                    continue;
                }
                try {
                    JSONObject o = new JSONObject(new String(p.getData(), 0, p.getLength(), StandardCharsets.UTF_8));
                    if ("dsxiv-desktop".equals(o.optString("app"))) {
                        found.add(new Found(addr, o.optString("pcName", addr)));
                    }
                } catch (JSONException ignored) {
                    // not ours
                }
            }
        } catch (IOException ignored) {
            // no network
        } finally {
            if (socket != null) {
                socket.close();
            }
        }
        return found;
    }

    // ---- the API ----

    public static class LinkException extends Exception {
        /** the HTTP status DS-XIV Desktop answered with, or 0 */
        public final int status;

        public LinkException(String message) {
            this(message, 0);
        }

        public LinkException(String message, int status) {
            super(message);
            this.status = status;
        }

        /** DS-XIV Desktop doesn't know this device: not paired with that PC, or forgotten there */
        public boolean notPaired() {
            return status == 401;
        }
    }

    /** Pairs with the code DS-XIV Desktop shows; saves the token and the PC's details. Returns the PC's info. */
    public JSONObject pair(String host, String code) throws LinkException {
        JSONObject body = new JSONObject();
        try {
            body.put("code", code);
            body.put("name", deviceName());
        } catch (JSONException ignored) {
        }
        JSONObject info = call(host, "/api/pair", body, false, TIMEOUT_MS);
        String token = info.optString("token", "");
        if (token.isEmpty()) {
            throw new LinkException("DS-XIV Desktop didn't send a token.");
        }
        save(token, info, host);
        return info;
    }

    public JSONObject info(String host) throws LinkException {
        JSONObject info = call(host, "/api/info", null, true, TIMEOUT_MS);
        save(null, info, null);
        return info;
    }

    /** Has DS-XIV Desktop type the Moonlight pairing PIN into Sunshine (waits up to ~35 s for the handshake). */
    public void moonlightPin(String host, String pin) throws LinkException {
        JSONObject body = new JSONObject();
        try {
            body.put("pin", pin);
            body.put("name", deviceName());
        } catch (JSONException ignored) {
        }
        call(host, "/api/moonlight-pin", body, true, 40000);
    }

    public void sendOtp(String host, String otp) throws LinkException {
        JSONObject body = new JSONObject();
        try {
            body.put("otp", otp);
        } catch (JSONException ignored) {
        }
        call(host, "/api/otp", body, true, 10000);
    }

    /** What the PC is doing: gameRunning, otpWaiting (XIVLauncher is asking for the one-time password), otpServer. */
    public JSONObject status(String host) throws LinkException {
        JSONObject st = call(host, "/api/status", null, true, 4000);
        JSONObject comp = st.optJSONObject("companion");
        if (comp != null && comp.has("key")) {
            SharedPreferences.Editor e = prefs.edit();
            saveDuo(e, comp);
            e.apply();
        }
        return st;
    }

    /**
     * XIV Duo's pairing key (and port), which DS-XIV Desktop reads from the plugin's settings on the PC: the companion page
     * opens with it, so there's no code to type. Kept private to the app; never logged. Older DS-XIV Desktops don't send it.
     */
    private static void saveDuo(SharedPreferences.Editor e, JSONObject comp) {
        if (comp == null || !comp.has("key")) {
            return;
        }
        e.putString("duoKey", comp.isNull("key") ? "" : comp.optString("key", ""));
        e.putInt("duoPort", comp.isNull("keyPort") ? 0 : comp.optInt("keyPort", 0));
    }

    /** XIV Duo's pairing key from DS-XIV Desktop ("" when there's none, or the plugin needs none) */
    public String duoKey() {
        return prefs.getString("duoKey", "");
    }

    /** the port XIV Duo's settings name (0: unknown) */
    public int duoPort() {
        return prefs.getInt("duoPort", 0);
    }

    /** Closes FFXIV on the PC now (answering its "exit the game?" question). Throws with the reason if it couldn't. */
    public void closeGame(String host) throws LinkException {
        call(host, "/api/close-game", new JSONObject(), true, 20000);
    }

    /** The PC's monitors: displays [{id, name, friendly, primary, game}], selected, streamed. */
    public JSONObject displays(String host) throws LinkException {
        return call(host, "/api/displays", null, true, 6000);
    }

    /** Streams another monitor ("" = the main one). The PC restarts its stream server and answers once it's back (up to ~30 s). */
    public JSONObject setDisplay(String host, String id) throws LinkException {
        JSONObject body = new JSONObject();
        try {
            body.put("id", id == null ? "" : id);
        } catch (JSONException ignored) {
        }
        return call(host, "/api/display", body, true, 60000);
    }

    /** The FFXIV app's name in DS-XIV Desktop's Sunshine: starting it also starts the game. */
    public static final String GAME_APP = "FINAL FANTASY XIV";

    /**
     * Tells DS-XIV Desktop about the stream: "start" when it connects (launch = start FFXIV too),
     * "beat" every minute while it runs, "end" when it stops. Sunshine can't do this itself (see DS-XIV Desktop's apps.json).
     */
    public JSONObject session(String host, String state, boolean launch) throws LinkException {
        JSONObject body = new JSONObject();
        try {
            body.put("state", state);
            body.put("launch", launch);
        } catch (JSONException ignored) {
        }
        return call(host, "/api/session", body, true, 6000);
    }

    /** DS-XIV Desktop's "Play anywhere" state; enable turns it on there too. */
    public JSONObject tunnel(String host, boolean enable) throws LinkException {
        JSONObject body = new JSONObject();
        try {
            body.put("enable", enable);
        } catch (JSONException ignored) {
        }
        return call(host, "/api/tunnel", body, true, 8000);
    }

    /** Opens this handheld's Tailscale sign-in page in the PC's browser. */
    public void openSignIn(String host, String url) throws LinkException {
        JSONObject body = new JSONObject();
        try {
            body.put("url", url);
        } catch (JSONException ignored) {
        }
        call(host, "/api/open-signin", body, true, 8000);
    }

    private JSONObject call(String host, String path, JSONObject body, boolean auth, int timeoutMs) throws LinkException {
        HttpURLConnection conn = null;
        try {
            URL url = new URL("http://" + CompanionConfig.formatHost(host) + ":" + BRIDGE_PORT + path);
            conn = (HttpURLConnection) url.openConnection();
            conn.setConnectTimeout(Math.min(timeoutMs, TIMEOUT_MS));
            conn.setReadTimeout(timeoutMs);
            conn.setUseCaches(false);
            if (auth) {
                conn.setRequestProperty("X-DSXIV-Token", token());
            }
            // so DS-XIV Desktop can name a device it doesn't know ("SM-S942U isn't paired with this PC")
            conn.setRequestProperty("X-DSXIV-Device", deviceName());
            if (body != null) {
                byte[] data = body.toString().getBytes(StandardCharsets.UTF_8);
                conn.setDoOutput(true);
                conn.setRequestMethod("POST");
                conn.setRequestProperty("Content-Type", "application/json");
                conn.setFixedLengthStreamingMode(data.length);
                OutputStream out = conn.getOutputStream();
                out.write(data);
                out.close();
            }
            int status = conn.getResponseCode();
            InputStream in = status >= 400 ? conn.getErrorStream() : conn.getInputStream();
            String text = in == null ? "" : readAll(in);
            JSONObject o;
            try {
                o = new JSONObject(text);
            } catch (JSONException e) {
                o = new JSONObject();
            }
            if (status >= 400 || !o.optBoolean("ok", false)) {
                String err = o.optString("error", "");
                throw new LinkException(err.isEmpty() ? "DS-XIV Desktop answered " + status + "." : err, status);
            }
            return o;
        } catch (java.net.ConnectException e) {
            // the PC answered, but nothing listens on DS-XIV's port (or a firewall turned it away)
            throw new LinkException("The PC at " + host + " answered, but DS-XIV Desktop didn't. Check it's running there "
                    + "(its Home page should say the link is listening on port " + BRIDGE_PORT + "), and that the address is right.");
        } catch (java.net.SocketTimeoutException | java.net.NoRouteToHostException e) {
            throw new LinkException("This device can't reach " + host + " at all. Check both are on the same Wi-Fi network "
                    + "(not a guest network). Some routers keep Wi-Fi devices from seeing each other (\"AP isolation\" or "
                    + "\"client isolation\" in the router's settings). A firewall on the PC can also block port " + BRIDGE_PORT + ".");
        } catch (java.net.UnknownHostException e) {
            throw new LinkException("\"" + host + "\" isn't an address. Type the numbers DS-XIV Desktop shows, like 192.168.1.20.");
        } catch (IOException e) {
            throw new LinkException("Couldn't reach DS-XIV Desktop at " + host + " (" + e.getClass().getSimpleName() + "). Is it running on the PC?");
        } finally {
            if (conn != null) {
                conn.disconnect();
            }
        }
    }

    private static String readAll(InputStream in) throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        byte[] buf = new byte[4096];
        int n;
        while ((n = in.read(buf)) > 0) {
            out.write(buf, 0, n);
        }
        in.close();
        return out.toString("UTF-8");
    }

    /** The LAN addresses in a pairing answer, first the one we reached it on. */
    static List<String> lanAddresses(JSONObject info, String reachedAt) {
        List<String> res = new ArrayList<>();
        if (reachedAt != null) {
            res.add(reachedAt);
        }
        JSONObject a = info.optJSONObject("addresses");
        JSONArray lan = a == null ? null : a.optJSONArray("lan");
        if (lan != null) {
            for (int i = 0; i < lan.length(); i++) {
                String s = lan.optString(i, "");
                if (!s.isEmpty() && !res.contains(s)) {
                    res.add(s);
                }
            }
        }
        return res;
    }

    static String publicAddress(JSONObject info) {
        JSONObject a = info.optJSONObject("addresses");
        String p = a == null ? "" : a.optString("public", "");
        return "null".equals(p) ? "" : p;
    }
}
