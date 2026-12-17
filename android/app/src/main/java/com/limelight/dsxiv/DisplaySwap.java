package com.limelight.dsxiv;

import android.app.Activity;
import android.app.ActivityOptions;
import android.content.Context;
import android.content.Intent;
import android.hardware.display.DisplayManager;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.preference.PreferenceManager;
import android.util.Log;
import android.view.Display;

/**
 * Which screen the stream goes on. By default the game uses the main screen (the one Android calls display 0, the top screen on
 * the Duo and Thor) and the companion the other one; "Game on the second screen" swaps them. Moving the stream restarts it on the
 * other screen, which takes a second or two (the game keeps running on the PC).
 */
public final class DisplaySwap {
    public static final String KEY_GAME_ON_SECONDARY = "dsxiv_game_on_secondary";
    /** set while a stream is being opened on the second screen, cleared once it has played for a while */
    private static final String KEY_PENDING = "dsxiv_secondary_pending";
    /** how long a stream on the second screen has to play before that screen counts as working */
    public static final long WORKS_AFTER_MS = 15000;
    private static final String TAG = "DSXIV";

    private DisplaySwap() {
    }

    public static boolean gameOnSecondary(Context c) {
        return PreferenceManager.getDefaultSharedPreferences(c).getBoolean(KEY_GAME_ON_SECONDARY, false);
    }

    @SuppressWarnings("deprecation")
    static int currentDisplay(Activity a) {
        return a.getWindowManager().getDefaultDisplay().getDisplayId();
    }

    /** A display other than [exclude]: presentation displays first (the Thor's lower screen), then any other. */
    static Display otherDisplay(Context c, int exclude) {
        DisplayManager dm = (DisplayManager) c.getSystemService(Context.DISPLAY_SERVICE);
        if (dm == null) {
            return null;
        }
        for (Display d : dm.getDisplays(DisplayManager.DISPLAY_CATEGORY_PRESENTATION)) {
            if (d.getDisplayId() != exclude && d.isValid()) {
                return d;
            }
        }
        for (Display d : dm.getDisplays()) {
            if (d.getDisplayId() != exclude && d.isValid()) {
                return d;
            }
        }
        return null;
    }

    /** The display the stream should move to, or -1 if it's already where it belongs (or there's nowhere to move). */
    public static int targetDisplay(Activity game) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) {
            return -1; // launching on a chosen display needs Android 8
        }
        int current = currentDisplay(game);
        boolean onMain = current == Display.DEFAULT_DISPLAY;
        if (gameOnSecondary(game)) {
            if (!onMain) {
                return -1;
            }
            Display other = otherDisplay(game, current);
            return other == null ? -1 : other.getDisplayId();
        }
        return onMain ? -1 : Display.DEFAULT_DISPLAY;
    }

    /** About to open the stream on another screen than the main one (see recoverIfStuck). */
    public static void markOpening(Context c, int displayId) {
        if (displayId != Display.DEFAULT_DISPLAY) {
            PreferenceManager.getDefaultSharedPreferences(c).edit().putBoolean(KEY_PENDING, true).commit();
        }
    }

    /** The stream has played for a while on whatever screen it's on: that screen works. */
    public static void markWorking(Context c) {
        PreferenceManager.getDefaultSharedPreferences(c).edit().remove(KEY_PENDING).apply();
    }

    /**
     * Before opening a stream: if the last one opened on the second screen never got going (it closed or the app crashed
     * first), put the game back on the main screen, so one bad screen can't stop every stream. True when it did that.
     */
    public static boolean recoverIfStuck(Context c) {
        android.content.SharedPreferences p = PreferenceManager.getDefaultSharedPreferences(c);
        if (!p.getBoolean(KEY_PENDING, false)) {
            return false;
        }
        p.edit().remove(KEY_PENDING).putBoolean(KEY_GAME_ON_SECONDARY, false).commit();
        Log.w(TAG, "The last stream on the second screen didn't start: the game is back on the main screen");
        return true;
    }

    /** Ends this stream screen and opens it again on [displayId] after [delayMs] (time for the old stream to close). */
    public static void moveTo(Activity game, int displayId, long delayMs) {
        final Context app = game.getApplicationContext();
        final Intent intent = new Intent(game.getIntent());
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        final ActivityOptions options = ActivityOptions.makeBasic();
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            options.setLaunchDisplayId(displayId);
        }
        Log.i(TAG, "Moving the stream to display " + displayId);
        markOpening(app, displayId);
        game.finish();
        new Handler(Looper.getMainLooper()).postDelayed(new Runnable() {
            @Override
            public void run() {
                try {
                    app.startActivity(intent, options.toBundle());
                } catch (RuntimeException e) {
                    // that display won't take it: open it where Android likes
                    Log.w(TAG, "Couldn't open the stream on display", e);
                    app.startActivity(intent);
                }
            }
        }, delayMs);
    }

    /** The swap button: flips the setting and moves the stream. */
    public static void swap(Activity game) {
        boolean now = !gameOnSecondary(game);
        PreferenceManager.getDefaultSharedPreferences(game).edit().putBoolean(KEY_GAME_ON_SECONDARY, now).apply();
        int target = targetDisplay(game);
        if (target >= 0) {
            moveTo(game, target, 1500);
        }
    }
}
