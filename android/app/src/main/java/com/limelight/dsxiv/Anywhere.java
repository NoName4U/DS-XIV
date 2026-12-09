package com.limelight.dsxiv;

import android.content.Context;
import android.content.SharedPreferences;
import android.net.ConnectivityManager;
import android.net.Network;
import android.os.Build;
import android.preference.PreferenceManager;

import com.limelight.LimeLog;
import com.limelight.dsxiv.dsxivnet.Dsxivnet;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.File;
import java.util.Locale;

/**
 * "Play anywhere": an embedded Tailscale device (the Go library in dsxivnet.aar, built from the repository's net/ folder) that
 * opens the PC's ports on this handheld's 127.0.0.1. Moonlight polls 127.0.0.1 after the home addresses (see
 * ComputerManagerService), so away from home the stream, the DS-XIV link and the companion all go through it by themselves.
 * The player signs in once with the same free Tailscale account as DS-XIV Desktop; no VPN app, no router settings.
 */
public final class Anywhere {
    /** where the PC's ports open on this device */
    public static final String LOCAL = "127.0.0.1";
    private static final String PREFS = "dsxiv_anywhere";

    private static final Object LOCK = new Object();
    private static Boolean libraryOk;
    private static volatile boolean started;
    private static ConnectivityManager.NetworkCallback networkCallback;

    private Anywhere() {
    }

    private static SharedPreferences prefs(Context c) {
        return c.getApplicationContext().getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    public static boolean isEnabled(Context c) {
        return prefs(c).getBoolean("enabled", false);
    }

    /** the PC's tailnet address (from DS-XIV Desktop), "" until known */
    public static String pcIp(Context c) {
        return prefs(c).getString("pcIp", "");
    }

    /** the PC's name on the tailnet ("dsxiv-..."), to find it again if its address changes */
    public static String pcName(Context c) {
        return prefs(c).getString("pcName", "");
    }

    /** the account the PC is signed in with, to tell the player which one to use here */
    public static String pcAccount(Context c) {
        return prefs(c).getString("pcAccount", "");
    }

    /** the tunnel is set up and knows the PC: 127.0.0.1 leads to it */
    public static boolean ready(Context c) {
        return started && isEnabled(c) && !pcIp(c).isEmpty();
    }

    /** The Go library loads on this device (it's built for ARM handhelds and phones). */
    public static boolean libraryAvailable() {
        synchronized (LOCK) {
            if (libraryOk == null) {
                try {
                    Class.forName("com.limelight.dsxiv.dsxivnet.Dsxivnet", true, Anywhere.class.getClassLoader());
                    libraryOk = true;
                } catch (Throwable t) {
                    LimeLog.warning("Play anywhere isn't available on this device: " + t);
                    libraryOk = false;
                }
            }
            return libraryOk;
        }
    }

    public static void setEnabled(Context c, boolean on) {
        prefs(c).edit().putBoolean("enabled", on).apply();
        if (on) {
            startIfEnabled(c);
        } else {
            stop(c);
        }
    }

    /** Remembers the PC's tailnet address and name, and points the forwarded ports at it. */
    public static void setPc(Context c, String ip, String name, String account) {
        SharedPreferences.Editor e = prefs(c).edit();
        if (ip != null && !ip.isEmpty() && !"null".equals(ip)) {
            e.putString("pcIp", ip);
        }
        if (name != null && !name.isEmpty() && !"null".equals(name)) {
            e.putString("pcName", name);
        }
        if (account != null && !account.isEmpty() && !"null".equals(account)) {
            e.putString("pcAccount", account);
        }
        e.apply();
        forward(c);
    }

    /** Starts the tunnel in the background if it's turned on (at app start, and when Moonlight starts polling). */
    public static void startIfEnabled(final Context context) {
        final Context c = context.getApplicationContext();
        if (!isEnabled(c) || started || !libraryAvailable()) {
            return;
        }
        new Thread(new Runnable() {
            @Override
            public void run() {
                synchronized (LOCK) {
                    if (started) {
                        return;
                    }
                    try {
                        go.Seq.setContext(c);
                        File dir = new File(c.getFilesDir(), "tailscale");
                        dir.mkdirs();
                        Dsxivnet.start(dir.getAbsolutePath(), hostname());
                        started = true;
                    } catch (Exception e) {
                        LimeLog.warning("Play anywhere: couldn't start: " + e.getMessage());
                        return;
                    }
                }
                forward(c);
                watchNetwork(c);
            }
        }, "DSXIV-anywhere").start();
    }

    /** Opens the PC's ports on 127.0.0.1 (the stream server's, the DS-XIV link and the companion). */
    static void forward(Context context) {
        Context c = context.getApplicationContext();
        String ip = pcIp(c);
        if (!started || ip.isEmpty()) {
            return;
        }
        int b = new DesktopLink(c).sunshinePort();
        if (b <= 0) {
            b = 47989;
        }
        int companion = CompanionConfig.DEFAULT_PORT;
        try {
            companion = Integer.parseInt(PreferenceManager.getDefaultSharedPreferences(c)
                    .getString(CompanionConfig.KEY_PORT, String.valueOf(CompanionConfig.DEFAULT_PORT)).trim());
        } catch (Exception ignored) {
        }
        String tcp = (b - 5) + "," + b + "," + (b + 21) + "," + DesktopLink.BRIDGE_PORT + "," + companion;
        String udp = (b + 9) + "," + (b + 10) + "," + (b + 11);
        try {
            Dsxivnet.forward(ip, tcp, udp);
        } catch (Exception e) {
            LimeLog.warning("Play anywhere: " + e.getMessage());
        }
    }

    /** The tunnel's state: state, authURL, ip, name, account, peers (see net/tunnel). Never null. */
    public static JSONObject status() {
        try {
            if (started) {
                return new JSONObject(Dsxivnet.status());
            }
        } catch (Throwable ignored) {
        }
        JSONObject o = new JSONObject();
        try {
            o.put("state", started ? "Starting" : "Stopped");
        } catch (Exception ignored) {
        }
        return o;
    }

    /** The PC among the tailnet's devices (by its saved name, else by its saved address), or null. */
    public static JSONObject findPc(Context c, JSONObject status) {
        JSONArray peers = status.optJSONArray("peers");
        if (peers == null) {
            return null;
        }
        String name = pcName(c), ip = pcIp(c);
        JSONObject byIp = null;
        for (int i = 0; i < peers.length(); i++) {
            JSONObject p = peers.optJSONObject(i);
            if (p == null) {
                continue;
            }
            if (!name.isEmpty() && name.equalsIgnoreCase(p.optString("name"))) {
                return p;
            }
            if (!ip.isEmpty() && ip.equals(p.optString("ip"))) {
                byIp = p;
            }
        }
        return byIp;
    }

    /** Away from home, the PC's tailnet address can change (a new sign-in): follow it by name. */
    public static void refreshPc(Context c) {
        JSONObject pc = findPc(c, status());
        if (pc != null && !pc.optString("ip").isEmpty() && !pc.optString("ip").equals(pcIp(c))) {
            setPc(c, pc.optString("ip"), null, null);
        }
    }

    /** The tunnel reaches the PC only through a Tailscale relay (no direct path between the devices). */
    public static boolean pcRelayed(Context c) {
        if (!ready(c)) {
            return false;
        }
        JSONObject pc = findPc(c, status());
        return pc != null && pc.optBoolean("online", true) && !pc.optBoolean("direct", true);
    }

    public static void signOut(Context c) {
        try {
            if (started) {
                Dsxivnet.logout();
            }
        } catch (Exception e) {
            LimeLog.warning("Play anywhere: sign-out: " + e.getMessage());
        }
    }

    private static void stop(Context c) {
        synchronized (LOCK) {
            if (started) {
                try {
                    Dsxivnet.stop();
                } catch (Throwable ignored) {
                }
                started = false;
            }
        }
    }

    /** Android hides network changes from the library: tell it, so it moves to mobile data (or Wi-Fi) at once. */
    private static void watchNetwork(Context c) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.N || networkCallback != null) {
            return;
        }
        ConnectivityManager cm = (ConnectivityManager) c.getSystemService(Context.CONNECTIVITY_SERVICE);
        if (cm == null) {
            return;
        }
        networkCallback = new ConnectivityManager.NetworkCallback() {
            @Override
            public void onAvailable(Network network) {
                changed();
            }

            @Override
            public void onLost(Network network) {
                changed();
            }

            private void changed() {
                try {
                    if (started) {
                        Dsxivnet.networkChanged();
                    }
                } catch (Throwable ignored) {
                }
            }
        };
        try {
            cm.registerDefaultNetworkCallback(networkCallback);
        } catch (Exception e) {
            networkCallback = null;
        }
    }

    /** this device's name on the tailnet: "dsxiv-" and the model */
    static String hostname() {
        String m = Build.MODEL == null ? "handheld" : Build.MODEL.toLowerCase(Locale.ROOT);
        StringBuilder sb = new StringBuilder();
        for (char ch : m.toCharArray()) {
            sb.append((ch >= 'a' && ch <= 'z') || (ch >= '0' && ch <= '9') ? ch : '-');
        }
        String s = sb.toString().replaceAll("-+", "-").replaceAll("^-|-$", "");
        if (s.length() > 40) {
            s = s.substring(0, 40);
        }
        return "dsxiv-" + (s.isEmpty() ? "handheld" : s);
    }
}
