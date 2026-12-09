package com.limelight.dsxiv.ui;

import android.app.Activity;
import android.app.Presentation;
import android.content.Context;
import android.os.Bundle;
import android.view.Display;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.view.Window;
import android.view.WindowManager;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.limelight.R;

/**
 * The home screen's quick actions on a dual-screen handheld's other screen: Play anywhere, Monitor, Companion and
 * Settings, plus which controller button does what. It never takes the controller: keys stay with the main screen.
 */
public class HomePresentation extends Presentation {
    private final Activity owner;
    private final HomeScreen.Host host;
    private Ui.Tile anywhere, monitor, companion, settings;

    public HomePresentation(Activity owner, Display display, HomeScreen.Host host) {
        super(owner, display);
        this.owner = owner;
        this.host = host;
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setCancelable(false);
        Window w = getWindow();
        if (w != null) {
            w.addFlags(WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE);
        }
        Context c = getContext();
        LinearLayout root = Ui.column(c, 14);
        root.setBackgroundColor(Ui.BG);
        int pad = Ui.dp(c, 22);
        root.setPadding(pad, pad, pad, Ui.dp(c, 18));

        LinearLayout top = Ui.row(c, 0);
        top.addView(Ui.title(c, "Quick actions", 20));
        top.addView(Ui.grow(c));
        top.addView(Ui.muted(c, "Tap, or use the buttons below", 13));
        root.addView(top, Ui.fillWidth());

        anywhere = new Ui.Tile(c, R.drawable.dsx_ic_globe, "Play anywhere", false, new Runnable() {
            @Override
            public void run() {
                host.anywhere();
            }
        });
        monitor = new Ui.Tile(c, R.drawable.dsx_ic_monitor, "Monitor", false, new Runnable() {
            @Override
            public void run() {
                host.monitor();
            }
        });
        companion = new Ui.Tile(c, R.drawable.dsx_ic_companion, "Companion", false, new Runnable() {
            @Override
            public void run() {
                host.companion();
            }
        });
        settings = new Ui.Tile(c, R.drawable.dsx_ic_settings, "Settings", false, new Runnable() {
            @Override
            public void run() {
                host.settings();
            }
        });
        LinearLayout grid = Ui.column(c, 12);
        grid.addView(pair(c, anywhere.view, monitor.view), new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1));
        grid.addView(pair(c, companion.view, settings.view), new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1));
        root.addView(grid, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1));

        LinearLayout hints = Ui.row(c, 18);
        hints.setGravity(Gravity.CENTER);
        hints.addView(hint(c, "A", "Play"));
        hints.addView(hint(c, "X", "Monitor"));
        hints.addView(hint(c, "Y", "Settings"));
        hints.addView(hint(c, "B", "Back"));
        root.addView(hints, Ui.fillWidth());

        setContentView(root);
        refresh();
        hideSystemBars();
    }

    private static View pair(Context c, View a, View b) {
        LinearLayout r = Ui.row(c, 12);
        r.setBaselineAligned(false);
        r.addView(a, Ui.weightFill(1));
        r.addView(b, Ui.weightFill(1));
        return r;
    }

    private static View hint(Context c, String button, String what) {
        LinearLayout h = Ui.row(c, 6);
        TextView b = Ui.text(c, button, 11, Ui.INK, true);
        b.setGravity(Gravity.CENTER);
        b.setBackground(Ui.rounded(c, Ui.EDGE, 11, 0));
        h.addView(b, new LinearLayout.LayoutParams(Ui.dp(c, 22), Ui.dp(c, 22)));
        h.addView(Ui.muted(c, what, 13));
        return h;
    }

    public void refresh() {
        if (anywhere == null) {
            return;
        }
        String[] s = HomeScreen.anywhereStatus(owner);
        anywhere.set(s[0], HomeScreen.color(s[1]));
        monitor.set(HomeScreen.monitorStatus(owner), Ui.MUTED);
        companion.set(HomeScreen.companionStatus(owner, true), Ui.MUTED);
        settings.set("Stream quality, controls, pairing", Ui.MUTED);
    }

    @SuppressWarnings("deprecation")
    private void hideSystemBars() {
        Window w = getWindow();
        if (w != null) {
            w.getDecorView().setSystemUiVisibility(View.SYSTEM_UI_FLAG_LAYOUT_STABLE
                    | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN
                    | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION | View.SYSTEM_UI_FLAG_FULLSCREEN | View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY);
        }
    }

    @Override
    public boolean dispatchKeyEvent(KeyEvent event) {
        // keys belong to the main screen
        return owner.dispatchKeyEvent(event);
    }
}
