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
    private Ui.GlossTile anywhere, monitor, companion, settings;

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
        Ui.paintBackground(root);
        int pad = Ui.dp(c, 20);
        root.setPadding(pad, Ui.dp(c, 16), pad, Ui.dp(c, 14));

        LinearLayout top = Ui.row(c, 0);
        TextView title = Ui.text(c, "Quick actions", 14, Ui.INK, true);
        title.setBackground(Ui.glass(c, 14));
        title.setPadding(Ui.dp(c, 14), Ui.dp(c, 8), Ui.dp(c, 14), Ui.dp(c, 8));
        top.addView(title);
        top.addView(Ui.grow(c));
        top.addView(Ui.muted(c, "Tap, or use the buttons below", 13));
        root.addView(top, Ui.fillWidth());

        anywhere = new Ui.GlossTile(c, Ui.TEAL, R.drawable.dsx_ic_globe, "Play anywhere", 92, true, new Runnable() {
            @Override
            public void run() {
                host.anywhere();
            }
        });
        monitor = new Ui.GlossTile(c, Ui.PINK, R.drawable.dsx_ic_monitor, "Monitor", 92, true, new Runnable() {
            @Override
            public void run() {
                host.monitor();
            }
        });
        companion = new Ui.GlossTile(c, Ui.ORANGE, R.drawable.dsx_ic_companion, "Companion", 92, true, new Runnable() {
            @Override
            public void run() {
                host.companion();
            }
        });
        settings = new Ui.GlossTile(c, Ui.GRAY, R.drawable.dsx_ic_settings, "Settings", 92, true, new Runnable() {
            @Override
            public void run() {
                host.settings();
            }
        });
        LinearLayout card = Ui.column(c, 0);
        card.setBackground(Ui.glass(c, 26));
        card.setGravity(Gravity.CENTER);
        card.setPadding(Ui.dp(c, 10), Ui.dp(c, 14), Ui.dp(c, 10), Ui.dp(c, 14));
        LinearLayout grid = Ui.row(c, 6);
        grid.setGravity(Gravity.TOP);
        grid.setBaselineAligned(false);
        for (Ui.GlossTile t : new Ui.GlossTile[]{anywhere, monitor, companion, settings}) {
            grid.addView(t.view, Ui.weight(1));
        }
        card.addView(grid, Ui.fillWidth());
        root.addView(card, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1));

        LinearLayout hints = Ui.row(c, 18);
        hints.setGravity(Gravity.CENTER);
        hints.addView(hint(c, "A", "Play"));
        hints.addView(hint(c, "X", "Monitor"));
        hints.addView(hint(c, "Y", "Settings"));
        hints.addView(hint(c, "B", "Back"));
        LinearLayout dock = Ui.row(c, 0);
        dock.setGravity(Gravity.CENTER);
        hints.setBackground(Ui.glass(c, 18));
        hints.setPadding(Ui.dp(c, 16), Ui.dp(c, 9), Ui.dp(c, 16), Ui.dp(c, 9));
        dock.addView(hints, Ui.wrap());
        root.addView(dock, Ui.fillWidth());

        setContentView(root);
        refresh();
        hideSystemBars();
    }

    private static View hint(Context c, String button, String what) {
        LinearLayout h = Ui.row(c, 7);
        TextView b = Ui.text(c, button, 11, Ui.oled() ? Ui.INK : Ui.PRIMARY_INK, true);
        b.setGravity(Gravity.CENTER);
        b.setBackground(Ui.oled() ? Ui.rounded(c, 0xFF000000, 11, Ui.EDGE) : Ui.rounded(c, Ui.PRIMARY, 11, 0));
        h.addView(b, new LinearLayout.LayoutParams(Ui.dp(c, 22), Ui.dp(c, 22)));
        h.addView(Ui.text(c, what, 13, Ui.MUTED, true));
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
