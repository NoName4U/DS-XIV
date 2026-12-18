package com.limelight.dsxiv;

import android.content.Context;
import android.content.SharedPreferences;
import android.preference.PreferenceManager;

/**
 * DS-XIV's own settings, stored next to Moonlight's in the default shared preferences
 * (so they show up in the regular Settings screen, see res/xml/preferences.xml).
 */
public final class CompanionConfig {
    public static final String KEY_ENABLED = "dsxiv_companion_enabled";
    public static final String KEY_HOST = "dsxiv_companion_host";
    public static final String KEY_PORT = "dsxiv_companion_port";
    public static final String KEY_PANEL_BUTTON = "dsxiv_panel_button";
    public static final String KEY_AUTOSTART_APP = "dsxiv_autostart_app";

    /** The XIV Duo plugin's default HTTP/WebSocket port. */
    public static final int DEFAULT_PORT = 11436;
    /** The app DS-XIV Desktop adds to its Sunshine. */
    public static final String DEFAULT_AUTOSTART_APP = "FINAL FANTASY XIV";

    /** Show the companion at all (second screen, or the side panel on a single screen). */
    public final boolean enabled;
    /** Where the companion lives. Empty = the same PC the stream comes from. */
    public final String hostOverride;
    public final int port;
    /** On a single-screen device, show the small button that opens the side panel. */
    public final boolean panelButton;
    /** App to start by itself when a PC's app list opens. Empty = off. */
    public final String autoStartApp;

    private CompanionConfig(boolean enabled, String hostOverride, int port, boolean panelButton, String autoStartApp) {
        this.enabled = enabled;
        this.hostOverride = hostOverride;
        this.port = port;
        this.panelButton = panelButton;
        this.autoStartApp = autoStartApp;
    }

    public static CompanionConfig read(Context context) {
        SharedPreferences p = PreferenceManager.getDefaultSharedPreferences(context);
        int port = DEFAULT_PORT;
        int pluginPort = new DesktopLink(context).duoPort();
        if (pluginPort > 0 && pluginPort < 65536) {
            port = pluginPort; // XIV Duo's own setting, from DS-XIV Desktop; the port setting here wins
        }
        try {
            int parsed = Integer.parseInt(p.getString(KEY_PORT, "").trim());
            if (parsed > 0 && parsed < 65536) {
                port = parsed;
            }
        } catch (NumberFormatException ignored) {
            // keep the default
        }
        return new CompanionConfig(
                p.getBoolean(KEY_ENABLED, true),
                p.getString(KEY_HOST, "").trim(),
                port,
                p.getBoolean(KEY_PANEL_BUTTON, true),
                p.getString(KEY_AUTOSTART_APP, DEFAULT_AUTOSTART_APP).trim());
    }

    /** XIV Duo's pairing key for the companion page's address (null: none). Never log it. */
    public static String pairingKey(Context context) {
        String k = new DesktopLink(context).duoKey();
        return k == null || k.isEmpty() ? null : k;
    }

    /**
     * The companion page for a stream from {@code streamHost}: the same address Moonlight
     * reached the PC on, so it works wherever the stream works (home Wi-Fi, or a VPN such as
     * Tailscale). The address setting replaces the host, or the whole URL if it starts with http.
     */
    public String urlFor(String streamHost) {
        String host = hostOverride.isEmpty() ? streamHost : hostOverride;
        if (host == null || host.isEmpty()) {
            return null;
        }
        if (host.startsWith("http://") || host.startsWith("https://")) {
            return host;
        }
        return "http://" + formatHost(host) + ":" + port + "/";
    }

    static String formatHost(String host) {
        if (host.indexOf(':') >= 0 && !host.startsWith("[")) {
            // IPv6 literal; a link-local scope ("%wlan0") must be escaped in a URL
            return "[" + host.replace("%", "%25") + "]";
        }
        return host;
    }
}
