package com.limelight.dsxiv;

import android.app.Activity;
import android.app.AlertDialog;
import android.app.PendingIntent;
import android.content.Context;
import android.content.DialogInterface;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageInstaller;
import android.net.Uri;
import android.os.Build;
import android.provider.Settings;
import android.widget.Toast;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.security.MessageDigest;
import java.util.Locale;

/**
 * Updates DS-XIV from the newest GitHub release of DS-XIV, without uninstalling:
 * every release is signed with the same key, so Android installs the new APK over the old one and keeps all settings.
 *
 * Checks at most twice a day when the PC list opens, and on demand from Settings. Downloads the APK,
 * checks its size and SHA-256 against what GitHub reports, then hands it to Android's installer,
 * which asks the user to confirm.
 */
public final class AppUpdater {
    private static final String LATEST_API = "https://api.github.com/repos/NoName4U/DS-XIV/releases/latest";
    public static final String RELEASES_PAGE = "https://github.com/NoName4U/DS-XIV/releases";
    private static final String PREFS = "dsxiv_ui";
    private static final String KEY_LAST_CHECK = "updateLastCheck";
    private static final long AUTO_INTERVAL_MS = 12L * 60 * 60 * 1000;

    /** A newer release. */
    public static final class Release {
        public String version;
        public String pageUrl;
        public String apkUrl;
        public long apkSize;
        /** lowercase hex, or null if GitHub gave none */
        public String sha256;
    }

    private AppUpdater() {
    }

    public static String installedVersion(Context c) {
        try {
            return c.getPackageManager().getPackageInfo(c.getPackageName(), 0).versionName;
        } catch (Exception e) {
            return "0";
        }
    }

    /** Called when the PC list opens: checks quietly, at most every 12 hours, and offers the update if there is one. */
    public static void autoCheck(final Activity a) {
        SharedPreferences p = a.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
        long now = System.currentTimeMillis();
        if (now - p.getLong(KEY_LAST_CHECK, 0) < AUTO_INTERVAL_MS) {
            return;
        }
        p.edit().putLong(KEY_LAST_CHECK, now).apply();
        check(a, false);
    }

    /** Checks GitHub in the background. manual = also say so when it's up to date or the check fails. */
    public static void check(final Activity a, final boolean manual) {
        if (manual) {
            Toast.makeText(a, "Checking for updates...", Toast.LENGTH_SHORT).show();
        }
        new Thread(new Runnable() {
            @Override
            public void run() {
                Release r = null;
                String error = null;
                try {
                    r = latest(installedVersion(a));
                } catch (Exception e) {
                    error = e.getMessage();
                }
                final Release found = r;
                final String err = error;
                a.runOnUiThread(new Runnable() {
                    @Override
                    public void run() {
                        if (a.isFinishing()) {
                            return;
                        }
                        if (found != null) {
                            offer(a, found);
                        } else if (manual) {
                            Toast.makeText(a, err != null ? "Couldn't check for updates: " + err
                                    : "DS-XIV " + installedVersion(a) + " is the newest version.", Toast.LENGTH_LONG).show();
                        }
                    }
                });
            }
        }, "dsxiv-update-check").start();
    }

    /** The newest release if it is newer than the given version, else null. Network: call off the UI thread. */
    static Release latest(String current) throws Exception {
        HttpURLConnection c = (HttpURLConnection) new URL(LATEST_API).openConnection();
        c.setConnectTimeout(15000);
        c.setReadTimeout(20000);
        c.setRequestProperty("Accept", "application/vnd.github+json");
        c.setRequestProperty("User-Agent", "DS-XIV-Android");
        try {
            int code = c.getResponseCode();
            if (code == 404) {
                return null;
            }
            if (code != 200) {
                throw new Exception("GitHub answered " + code);
            }
            JSONObject rel = new JSONObject(readAll(c.getInputStream()));
            String version = rel.optString("tag_name", "").replaceFirst("^[vV]", "");
            if (!isNewer(version, current)) {
                return null;
            }
            JSONArray assets = rel.optJSONArray("assets");
            for (int i = 0; assets != null && i < assets.length(); i++) {
                JSONObject as = assets.getJSONObject(i);
                String name = as.optString("name", "");
                if (name.startsWith("DS-XIV-") && !name.startsWith("DS-XIV-Desktop") && name.endsWith(".apk")) {
                    Release r = new Release();
                    r.version = version;
                    r.pageUrl = rel.optString("html_url", RELEASES_PAGE);
                    r.apkUrl = as.optString("browser_download_url");
                    r.apkSize = as.optLong("size", 0);
                    String d = as.optString("digest", "");
                    r.sha256 = d.startsWith("sha256:") ? d.substring(7).toLowerCase(Locale.ROOT) : null;
                    return r;
                }
            }
            return null;
        } finally {
            c.disconnect();
        }
    }

    /** "0.3.0" newer than "0.2.0"? Compares number by number; anything after - or + is ignored. */
    static boolean isNewer(String a, String b) {
        int[] x = parts(a), y = parts(b);
        for (int i = 0; i < Math.max(x.length, y.length); i++) {
            int p = i < x.length ? x[i] : 0, q = i < y.length ? y[i] : 0;
            if (p != q) {
                return p > q;
            }
        }
        return false;
    }

    private static int[] parts(String v) {
        String[] s = (v == null ? "" : v.split("[-+]")[0]).split("\\.");
        int[] out = new int[s.length];
        for (int i = 0; i < s.length; i++) {
            try {
                out[i] = Integer.parseInt(s[i].trim());
            } catch (NumberFormatException e) {
                out[i] = 0;
            }
        }
        return out;
    }

    private static void offer(final Activity a, final Release r) {
        new AlertDialog.Builder(a)
                .setTitle("DS-XIV " + r.version + " is available")
                .setMessage("You have version " + installedVersion(a) + ". Updating keeps your settings and paired PC.\n\n"
                        + "Update DS-XIV Desktop on the PC too: it has its own Update button.")
                .setPositiveButton("Update now", new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface d, int w) {
                        startUpdate(a, r);
                    }
                })
                .setNeutralButton("What's new", new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface d, int w) {
                        try {
                            a.startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(r.pageUrl)));
                        } catch (Exception ignored) {
                        }
                    }
                })
                .setNegativeButton("Later", null)
                .show();
    }

    private static void startUpdate(final Activity a, final Release r) {
        // Android 8+: the user allows this app to install apps once
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && !a.getPackageManager().canRequestPackageInstalls()) {
            new AlertDialog.Builder(a)
                    .setTitle("Allow DS-XIV to install its update")
                    .setMessage("Android asks once: turn on \"Allow from this source\" for DS-XIV, then come back and tap Update now again.")
                    .setPositiveButton("Open the setting", new DialogInterface.OnClickListener() {
                        @Override
                        public void onClick(DialogInterface d, int w) {
                            try {
                                a.startActivity(new Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                                        Uri.parse("package:" + a.getPackageName())));
                            } catch (Exception e) {
                                Toast.makeText(a, "Open Settings > Apps > DS-XIV > Install unknown apps.", Toast.LENGTH_LONG).show();
                            }
                        }
                    })
                    .setNegativeButton("Cancel", null)
                    .show();
            // the next time the PC list opens, offer it again
            a.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putLong(KEY_LAST_CHECK, 0).apply();
            return;
        }

        final AlertDialog progress = new AlertDialog.Builder(a)
                .setTitle("Updating DS-XIV")
                .setMessage("Downloading version " + r.version + "...")
                .setCancelable(false)
                .show();
        new Thread(new Runnable() {
            @Override
            public void run() {
                String error = null;
                try {
                    File apk = download(r, new Progress() {
                        @Override
                        public void at(final int percent) {
                            a.runOnUiThread(new Runnable() {
                                @Override
                                public void run() {
                                    progress.setMessage("Downloading version " + r.version + "... " + percent + "%");
                                }
                            });
                        }
                    }, a.getCacheDir());
                    install(a, apk);
                } catch (Exception e) {
                    error = e.getMessage();
                }
                final String err = error;
                a.runOnUiThread(new Runnable() {
                    @Override
                    public void run() {
                        try {
                            progress.dismiss();
                        } catch (Exception ignored) {
                        }
                        if (err != null) {
                            new AlertDialog.Builder(a)
                                    .setTitle("The update didn't download")
                                    .setMessage(err)
                                    .setPositiveButton(android.R.string.ok, null)
                                    .show();
                        }
                    }
                });
            }
        }, "dsxiv-update").start();
    }

    interface Progress {
        void at(int percent);
    }

    static File download(Release r, Progress progress, File dir) throws Exception {
        File out = new File(dir, "dsxiv-update.apk");
        HttpURLConnection c = (HttpURLConnection) new URL(r.apkUrl).openConnection();
        c.setConnectTimeout(15000);
        c.setReadTimeout(30000);
        c.setRequestProperty("User-Agent", "DS-XIV-Android");
        c.setInstanceFollowRedirects(true);
        MessageDigest sha = MessageDigest.getInstance("SHA-256");
        long done = 0;
        try {
            if (c.getResponseCode() != 200) {
                throw new Exception("GitHub answered " + c.getResponseCode() + ".");
            }
            long total = c.getContentLength() > 0 ? c.getContentLength() : r.apkSize;
            InputStream in = c.getInputStream();
            OutputStream os = new FileOutputStream(out);
            try {
                byte[] buf = new byte[65536];
                int n, last = -1;
                while ((n = in.read(buf)) > 0) {
                    os.write(buf, 0, n);
                    sha.update(buf, 0, n);
                    done += n;
                    if (total > 0) {
                        int p = (int) (done * 100 / total);
                        if (p != last) {
                            last = p;
                            progress.at(p);
                        }
                    }
                }
            } finally {
                os.close();
                in.close();
            }
        } finally {
            c.disconnect();
        }
        if (r.apkSize > 0 && done != r.apkSize) {
            throw new Exception("The download is incomplete. Try again.");
        }
        if (r.sha256 != null && !r.sha256.equals(hex(sha.digest()))) {
            throw new Exception("The download doesn't match the release (its checksum differs). Try again.");
        }
        return out;
    }

    /** Hands the APK to Android's installer; UpdateReceiver shows the confirmation Android asks for. */
    static void install(Context ctx, File apk) throws Exception {
        PackageInstaller pi = ctx.getPackageManager().getPackageInstaller();
        PackageInstaller.SessionParams params = new PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL);
        params.setAppPackageName(ctx.getPackageName());
        params.setSize(apk.length());
        int id = pi.createSession(params);
        PackageInstaller.Session s = pi.openSession(id);
        try {
            OutputStream os = s.openWrite("dsxiv.apk", 0, apk.length());
            InputStream in = new FileInputStream(apk);
            try {
                byte[] buf = new byte[65536];
                int n;
                while ((n = in.read(buf)) > 0) {
                    os.write(buf, 0, n);
                }
                s.fsync(os);
            } finally {
                in.close();
                os.close();
            }
            int flags = PendingIntent.FLAG_UPDATE_CURRENT;
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                flags |= PendingIntent.FLAG_MUTABLE; // the installer adds its status to this intent
            }
            Intent done = new Intent(ctx, UpdateReceiver.class);
            PendingIntent pending = PendingIntent.getBroadcast(ctx, id, done, flags);
            s.commit(pending.getIntentSender());
        } catch (Exception e) {
            s.abandon();
            throw e;
        } finally {
            s.close();
        }
    }

    private static String readAll(InputStream in) throws Exception {
        try {
            ByteArrayOutputStream b = new ByteArrayOutputStream();
            byte[] buf = new byte[16384];
            int n;
            while ((n = in.read(buf)) > 0) {
                b.write(buf, 0, n);
            }
            return b.toString("UTF-8");
        } finally {
            in.close();
        }
    }

    private static String hex(byte[] b) {
        StringBuilder sb = new StringBuilder(b.length * 2);
        for (byte x : b) {
            sb.append(String.format(Locale.ROOT, "%02x", x));
        }
        return sb.toString();
    }
}
