package com.limelight.dsxiv;

import android.content.Context;
import android.os.Build;

import java.io.File;
import java.io.FileOutputStream;
import java.io.PrintWriter;
import java.io.StringWriter;
import java.nio.charset.StandardCharsets;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

/**
 * DS-XIV's crash report: when the app closes on an error, what happened is kept in a small file, so Settings → App →
 * Last problem report can share it. Notes about things DS-XIV recovered from (the companion page crashing) go there too.
 * No addresses, keys or passwords are written: only the error and where in the code it happened.
 */
public final class CrashLog {
    private static final String FILE = "dsxiv-problems.txt";
    private static final long MAX = 64 * 1024;
    private static boolean installed;

    private CrashLog() {
    }

    /** Keeps a report of a crash (call once, from the first screen). */
    public static synchronized void install(Context context) {
        if (installed) {
            return;
        }
        installed = true;
        final Context app = context.getApplicationContext();
        final Thread.UncaughtExceptionHandler next = Thread.getDefaultUncaughtExceptionHandler();
        Thread.setDefaultUncaughtExceptionHandler(new Thread.UncaughtExceptionHandler() {
            @Override
            public void uncaughtException(Thread t, Throwable e) {
                try {
                    StringWriter w = new StringWriter();
                    e.printStackTrace(new PrintWriter(w));
                    write(app, "CRASH in thread " + t.getName() + "\n" + w);
                } catch (Throwable ignored) {
                }
                if (next != null) {
                    next.uncaughtException(t, e);
                }
            }
        });
    }

    /** a line about something that went wrong but didn't close the app */
    public static void note(Context context, String what) {
        try {
            write(context.getApplicationContext(), what);
        } catch (Throwable ignored) {
        }
    }

    private static synchronized void write(Context c, String text) throws java.io.IOException {
        File f = new File(c.getFilesDir(), FILE);
        boolean append = f.length() < MAX;
        String head = "---- " + new SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US).format(new Date())
                + " · DS-XIV " + version(c) + " · Android " + Build.VERSION.RELEASE + " · " + Build.MANUFACTURER + " " + Build.MODEL + "\n";
        try (FileOutputStream out = new FileOutputStream(f, append)) {
            out.write((head + text + "\n\n").getBytes(StandardCharsets.UTF_8));
        }
    }

    private static String version(Context c) {
        try {
            return c.getPackageManager().getPackageInfo(c.getPackageName(), 0).versionName;
        } catch (Exception e) {
            return "?";
        }
    }

    /** the report so far, or null when nothing went wrong */
    public static String read(Context context) {
        File f = new File(context.getFilesDir(), FILE);
        if (!f.exists() || f.length() == 0) {
            return null;
        }
        try {
            byte[] b = new byte[(int) Math.min(f.length(), MAX * 2)];
            try (java.io.FileInputStream in = new java.io.FileInputStream(f)) {
                int n = in.read(b);
                return n <= 0 ? null : new String(b, 0, n, StandardCharsets.UTF_8);
            }
        } catch (java.io.IOException e) {
            return null;
        }
    }

    public static void clear(Context context) {
        //noinspection ResultOfMethodCallIgnored
        new File(context.getFilesDir(), FILE).delete();
    }
}
