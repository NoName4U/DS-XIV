package com.limelight.dsxiv.ui;

import android.app.Activity;
import android.content.Context;
import android.content.res.Configuration;
import android.hardware.display.DisplayManager;
import android.view.Display;

/**
 * Which kind of device this is, for the layout: two built-in screens (Retroid Pocket Duo, AYN Thor), a tablet,
 * or a phone, held upright or sideways. Worked out each time a screen is built, so turning the device or
 * plugging in a screen picks the right one.
 */
public final class Screens {
    private Screens() {
    }

    public enum Kind {
        /** a second screen is there: the main content on this one, quick actions on the other */
        DUAL,
        /** phone held upright: content and a bar at the bottom */
        PHONE,
        /** phone sideways, or any tablet: a rail of buttons down the left */
        RAIL
    }

    /** The other screen (a dual-screen handheld's lower screen, or a connected display), or null. */
    @SuppressWarnings("deprecation")
    public static Display secondDisplay(Activity a) {
        DisplayManager dm = (DisplayManager) a.getSystemService(Context.DISPLAY_SERVICE);
        if (dm == null) {
            return null;
        }
        int mine = a.getWindowManager().getDefaultDisplay().getDisplayId();
        // Displays meant for presentations first (how the AYN Thor shows its lower screen), then any other.
        for (Display d : dm.getDisplays(DisplayManager.DISPLAY_CATEGORY_PRESENTATION)) {
            if (d.getDisplayId() != mine && d.isValid()) {
                return d;
            }
        }
        for (Display d : dm.getDisplays()) {
            if (d.getDisplayId() != mine && d.isValid()) {
                return d;
            }
        }
        return null;
    }

    public static boolean isTablet(Context c) {
        return c.getResources().getConfiguration().smallestScreenWidthDp >= 600;
    }

    public static boolean isLandscape(Context c) {
        Configuration cfg = c.getResources().getConfiguration();
        return cfg.screenWidthDp > cfg.screenHeightDp;
    }

    public static Kind kind(Activity a) {
        if (secondDisplay(a) != null && isLandscape(a)) {
            return Kind.DUAL;
        }
        if (isTablet(a) || isLandscape(a)) {
            return Kind.RAIL;
        }
        return Kind.PHONE;
    }
}
