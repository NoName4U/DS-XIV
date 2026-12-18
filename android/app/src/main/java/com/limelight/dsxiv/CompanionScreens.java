package com.limelight.dsxiv;

import android.app.Activity;
import android.app.ActivityOptions;
import android.content.Intent;
import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Color;
import android.graphics.Rect;
import android.hardware.display.DisplayManager;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;
import android.view.Display;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.widget.FrameLayout;
import android.widget.TextView;

import com.limelight.dsxiv.ui.Ui;

import java.util.Collections;
import java.util.Locale;

/**
 * Puts the companion and the stream's buttons next to the stream, never on it.
 *
 * Two screens (Retroid Pocket Duo, AYN Thor, a phone with a TV): the companion fills the other screen, with a bar on top
 * for Swap, Monitor, Keyboard and End and how the connection is doing. One screen (a phone or tablet): a side panel with
 * the same buttons and the companion slides in from the right edge (swipe in, or hold Select on a controller).
 */
public class CompanionScreens implements DisplayManager.DisplayListener {
    private static final String TAG = "DSXIV";
    private static final float PANEL_WIDTH = 0.36f;
    private static final int PANEL_MIN_DP = 280, PANEL_MAX_DP = 480;
    private static final long SELECT_HOLD_MS = 700;
    private static final String PREFS = "dsxiv_ui", HINT_COUNT = "panelHintCount2";

    private final Activity game;
    private final View streamView;
    private final ViewGroup content;
    private final DisplayManager displayManager;
    private final CompanionConfig config;
    private final String url;
    private final String streamHost;
    private final Runnable endStream;
    private final Runnable pickMonitor;
    private final Runnable keyboard;
    private final Handler handler = new Handler(Looper.getMainLooper());

    private CompanionPresentation presentation;
    /** the companion on the main screen while the game is on the second one (see CompanionTopActivity) */
    private CompanionTopActivity top;
    private boolean topLaunching;
    private View edge;
    private TextView hint;
    private FrameLayout panel;
    private CompanionView panelView;
    private boolean started;
    private boolean hintShown;

    /**
     * endStream: asks whether to end the stream; pickMonitor: the PC monitor picker; keyboard: shows or hides the
     * on-screen keyboard (null = no such button)
     */
    public CompanionScreens(Activity game, View streamView, String streamHost, Runnable endStream, Runnable pickMonitor,
                            Runnable keyboard) {
        this.game = game;
        this.endStream = endStream;
        this.pickMonitor = pickMonitor;
        this.keyboard = keyboard;
        this.streamView = streamView;
        this.content = game.findViewById(android.R.id.content);
        this.displayManager = (DisplayManager) game.getSystemService(Context.DISPLAY_SERVICE);
        this.config = CompanionConfig.read(game);
        this.url = config.enabled ? config.urlFor(streamHost) : null;
        this.streamHost = streamHost;
    }

    private CompanionView.Actions actions(final boolean twoScreens) {
        return new CompanionView.Actions() {
            @Override
            public Runnable swap() {
                if (!twoScreens || Build.VERSION.SDK_INT < Build.VERSION_CODES.O) {
                    return null;
                }
                return new Runnable() {
                    @Override
                    public void run() {
                        DisplaySwap.swap(game);
                    }
                };
            }

            @Override
            public Runnable endStream() {
                return endStream;
            }

            @Override
            public Runnable pickMonitor() {
                return pickMonitor;
            }

            @Override
            public Runnable keyboard() {
                if (keyboard == null) {
                    return null;
                }
                return new Runnable() {
                    @Override
                    public void run() {
                        if (!twoScreens) {
                            hidePanel(); // the keyboard needs the room
                        }
                        keyboard.run();
                    }
                };
            }

            @Override
            public String nowPlaying() {
                String app = game.getIntent().getStringExtra(com.limelight.Game.EXTRA_APP_NAME);
                String pc = game.getIntent().getStringExtra(com.limelight.Game.EXTRA_PC_NAME);
                if (app == null || app.isEmpty()) {
                    return pc;
                }
                return pc == null || pc.isEmpty() ? app : app + " \u00B7 " + pc;
            }

            @Override
            public Runnable closePanel() {
                if (twoScreens) {
                    return null;
                }
                return new Runnable() {
                    @Override
                    public void run() {
                        hidePanel();
                    }
                };
            }

            @Override
            public boolean canSendOtp() {
                return new DesktopLink(game).isPaired();
            }

            @Override
            public String sendOtp(String otp) {
                try {
                    new DesktopLink(game).sendOtp(streamHost, otp);
                    return null;
                } catch (DesktopLink.LinkException e) {
                    return e.getMessage();
                }
            }
        };
    }

    public void start() {
        if (started) {
            return;
        }
        started = true;
        if (displayManager != null) {
            displayManager.registerDisplayListener(this, handler);
        }
        update();
        handler.post(ticker);
    }

    public void stop() {
        if (!started) {
            return;
        }
        started = false;
        handler.removeCallbacksAndMessages(null);
        if (displayManager != null) {
            displayManager.unregisterDisplayListener(this);
        }
        dismissPresentation();
        finishTop();
        removePanel();
        removeEdge();
        removeHint();
    }

    private void update() {
        if (!started) {
            return;
        }
        Display second = config.enabled ? findSecondDisplay() : null;
        boolean shown = false;
        if (second != null) {
            if (second.getDisplayId() == Display.DEFAULT_DISPLAY) {
                // the game is on the second screen: Android shows Presentations only on second screens, so the companion
                // goes on the main screen as an activity
                dismissPresentation();
                shown = showOnMain();
            } else {
                finishTop();
                shown = showPresentation(second);
            }
        } else {
            dismissPresentation();
            finishTop();
        }
        if (shown) {
            // the other screen has the buttons
            removePanel();
            removeEdge();
            removeHint();
        } else {
            // one screen, or the other screen wouldn't take the companion: the side panel has the buttons
            addEdge();
            showHintOnce();
        }
    }

    /**
     * Watches the controller's keys without taking any: holding Select opens or closes the side panel (one screen).
     * Call from the activity's onKeyDown and onKeyUp.
     */
    public void observeKey(KeyEvent event) {
        if (!started || event.getKeyCode() != KeyEvent.KEYCODE_BUTTON_SELECT) {
            return;
        }
        if (event.getAction() == KeyEvent.ACTION_DOWN && event.getRepeatCount() == 0) {
            handler.removeCallbacks(selectHeld);
            if (edge != null) {
                handler.postDelayed(selectHeld, SELECT_HOLD_MS);
            }
        } else if (event.getAction() == KeyEvent.ACTION_UP) {
            handler.removeCallbacks(selectHeld);
        }
    }

    private final Runnable selectHeld = new Runnable() {
        @Override
        public void run() {
            if (started && edge != null) {
                togglePanel();
            }
        }
    };

    /** Every second: the connection line on the second screen's bar or the panel. */
    private final Runnable ticker = new Runnable() {
        @Override
        public void run() {
            if (!started) {
                return;
            }
            String where = Anywhere.LOCAL.equals(streamHost) ? "Play anywhere" : "Home network";
            String text;
            boolean good = true;
            if (StreamStats.fresh()) {
                int rtt = StreamStats.rttMs();
                text = where + (rtt >= 0 ? " \u00B7 " + rtt + " ms" : "")
                        + " \u00B7 " + String.format(Locale.US, "%.0f", StreamStats.fps()) + " fps";
                if (StreamStats.lossPercent() > 5) {
                    text += " \u00B7 " + String.format(Locale.US, "%.0f", StreamStats.lossPercent()) + "% lost";
                    good = false;
                } else if (rtt > 80) {
                    good = false;
                }
            } else {
                text = where;
            }
            String network = Anywhere.LOCAL.equals(streamHost) ? "anywhere" : "home";
            for (CompanionView v : companionViews()) {
                v.setStats(text, good, network);
            }
            handler.postDelayed(this, 1000);
        }
    };

    @SuppressWarnings("deprecation")
    private Display findSecondDisplay() {
        if (displayManager == null) {
            return null;
        }
        int gameDisplay = game.getWindowManager().getDefaultDisplay().getDisplayId();
        // Displays meant for presentations first (how the AYN Thor shows its lower screen), then any other.
        for (Display d : displayManager.getDisplays(DisplayManager.DISPLAY_CATEGORY_PRESENTATION)) {
            if (d.getDisplayId() != gameDisplay && d.isValid()) {
                return d;
            }
        }
        for (Display d : displayManager.getDisplays()) {
            if (d.getDisplayId() != gameDisplay && d.isValid()) {
                return d;
            }
        }
        return null;
    }

    // ---- second screen ----

    /** True when the companion is on that screen. */
    private boolean showPresentation(Display display) {
        if (presentation != null && presentation.getDisplay().getDisplayId() == display.getDisplayId()) {
            return true;
        }
        dismissPresentation();
        try {
            presentation = new CompanionPresentation(game, display, url, actions(true));
            presentation.show();
            Log.i(TAG, "Companion on display " + display.getDisplayId() + " (" + display.getName() + ")");
            return true;
        } catch (RuntimeException e) { // BadTokenException, InvalidDisplayException, or a screen that won't take it
            Log.w(TAG, "Couldn't show the companion on display " + display.getDisplayId(), e);
            presentation = null;
            return false;
        }
    }

    // ---- the companion on the main screen (the game is on the second one) ----

    /** Opens the companion on the main screen; true when it's there or on its way. */
    private boolean showOnMain() {
        if (top != null || topLaunching) {
            return true;
        }
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) {
            return false;
        }
        CompanionTopActivity.owner = this;
        Intent i = new Intent(game, CompanionTopActivity.class);
        i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_NO_ANIMATION);
        ActivityOptions o = ActivityOptions.makeBasic();
        o.setLaunchDisplayId(Display.DEFAULT_DISPLAY);
        try {
            game.startActivity(i, o.toBundle());
            topLaunching = true;
            Log.i(TAG, "Companion on the main screen");
            handler.postDelayed(topNeverCame, 6000);
            return true;
        } catch (RuntimeException e) {
            Log.w(TAG, "Couldn't open the companion on the main screen", e);
            CompanionTopActivity.owner = null;
            return false;
        }
    }

    /** Android didn't open it after all: put the buttons in the side panel on the game's screen. */
    private final Runnable topNeverCame = new Runnable() {
        @Override
        public void run() {
            if (started && topLaunching && top == null) {
                Log.w(TAG, "The companion didn't open on the main screen");
                topLaunching = false;
                addEdge();
            }
        }
    };

    private void finishTop() {
        handler.removeCallbacks(topNeverCame);
        topLaunching = false;
        if (CompanionTopActivity.owner == this) {
            CompanionTopActivity.owner = null;
        }
        if (top != null) {
            CompanionTopActivity t = top;
            top = null;
            t.finish();
        }
    }

    boolean isStarted() {
        return started;
    }

    String companionUrl() {
        return url;
    }

    CompanionView.Actions secondScreenActions() {
        return actions(true);
    }

    Activity gameActivity() {
        return game;
    }

    void onTopShown(CompanionTopActivity a) {
        topLaunching = false;
        handler.removeCallbacks(topNeverCame);
        if (!started) {
            a.finish();
            return;
        }
        top = a;
        removePanel();
        removeEdge();
        removeHint();
    }

    /** The main-screen companion closed (the stream ended, or something else took that screen). */
    void onTopGone(CompanionTopActivity a) {
        if (top != a) {
            return;
        }
        top = null;
        if (started) {
            // keep End and Swap within reach: the side panel on the game's screen
            addEdge();
        }
    }

    private void dismissPresentation() {
        if (presentation != null) {
            try {
                presentation.dismiss();
            } catch (RuntimeException ignored) {
                // the display may already be gone
            }
            presentation = null;
        }
    }

    // ---- one screen: the right edge and the side panel ----

    /** A thin strip on the right edge: a swipe in from it opens the panel. */
    private void addEdge() {
        if (edge != null || content == null) {
            return;
        }
        edge = new View(game);
        final int swipe = Ui.dp(game, 24);
        edge.setOnTouchListener(new View.OnTouchListener() {
            float downX;
            boolean opened;

            @Override
            public boolean onTouch(View v, MotionEvent e) {
                switch (e.getActionMasked()) {
                    case MotionEvent.ACTION_DOWN:
                        downX = e.getRawX();
                        opened = false;
                        return true;
                    case MotionEvent.ACTION_MOVE:
                        if (!opened && downX - e.getRawX() > swipe) {
                            opened = true;
                            showPanel();
                        }
                        return true;
                    default:
                        return true;
                }
            }
        });
        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(Ui.dp(game, 24), Ui.dp(game, 200),
                Gravity.END | Gravity.CENTER_VERTICAL);
        content.addView(edge, lp);
        if (Build.VERSION.SDK_INT >= 29) {
            // the system's back swipe would win otherwise
            edge.addOnLayoutChangeListener(new View.OnLayoutChangeListener() {
                @Override
                public void onLayoutChange(View v, int l, int t, int r, int b, int ol, int ot, int or, int ob) {
                    v.setSystemGestureExclusionRects(Collections.singletonList(new Rect(0, 0, r - l, b - t)));
                }
            });
        }
    }

    private void removeEdge() {
        if (edge != null) {
            content.removeView(edge);
            edge = null;
        }
    }

    /** The first few streams: how to open the panel, for a few seconds. */
    private void showHintOnce() {
        if (hintShown || content == null) {
            return;
        }
        hintShown = true;
        final SharedPreferences prefs = game.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
        int count = prefs.getInt(HINT_COUNT, 0);
        if (count >= 3) {
            return;
        }
        prefs.edit().putInt(HINT_COUNT, count + 1).apply();
        hint = Ui.text(game, "Swipe back (or hold Select) for the companion, Monitor and End",
                13, Ui.INK, false);
        hint.setGravity(Gravity.CENTER);
        int p = Ui.dp(game, 10);
        hint.setPadding(Ui.dp(game, 16), p, Ui.dp(game, 16), p);
        hint.setBackground(Ui.rounded(game, 0xE60D141B, 20, Ui.EDGE));
        hint.setMaxWidth(Ui.dp(game, 420));
        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.END | Gravity.CENTER_VERTICAL);
        lp.rightMargin = Ui.dp(game, 32);
        content.addView(hint, lp);
        handler.postDelayed(new Runnable() {
            @Override
            public void run() {
                if (hint != null) {
                    hint.animate().alpha(0).setDuration(400).withEndAction(new Runnable() {
                        @Override
                        public void run() {
                            removeHint();
                        }
                    });
                }
            }
        }, 4000);
    }

    private void removeHint() {
        if (hint != null) {
            hint.animate().cancel();
            content.removeView(hint);
            hint = null;
        }
    }

    /**
     * The phone's Back (button or swipe) during a stream on one screen: opens the side panel (End, Monitor, the companion),
     * or closes it. True when handled; false with two screens, where Back works as before.
     */
    /** the companion views showing now: second screen, main screen, side panel */
    private java.util.List<CompanionView> companionViews() {
        java.util.List<CompanionView> out = new java.util.ArrayList<>();
        if (presentation != null && presentation.companionView() != null) {
            out.add(presentation.companionView());
        }
        if (top != null && top.companionView() != null) {
            out.add(top.companionView());
        }
        if (panelView != null) {
            out.add(panelView);
        }
        return out;
    }

    public boolean onBack() {
        for (CompanionView v : companionViews()) {
            if (v.isStreamMenuOpen()) {
                v.closeStreamMenu(); // Back closes XIV Duo's stream menu first
                return true;
            }
        }
        com.limelight.dsxiv.ui.DsxKeyboard k = secondScreenKeyboard();
        if (k != null && k.isOpen()) {
            k.hide(); // Back closes the keyboard on the second screen first
            return true;
        }
        if (!started || edge == null) {
            return false;
        }
        togglePanel();
        return true;
    }

    /** The keyboard along the bottom of the second screen (null with one screen) */
    private com.limelight.dsxiv.ui.DsxKeyboard secondScreenKeyboard() {
        if (presentation != null && presentation.isShowing()) {
            return presentation.keyboard();
        }
        return top != null ? top.keyboard() : null;
    }

    public boolean hasSecondScreen() {
        return secondScreenKeyboard() != null;
    }

    private final com.limelight.dsxiv.ui.DsxKeyboard.Keys gameKeys = new com.limelight.dsxiv.ui.DsxKeyboard.Keys() {
        @Override
        public void text(String s) {
            if (game instanceof com.limelight.Game) {
                ((com.limelight.Game) game).typeFromCompanion(s);
            }
        }

        @Override
        public void backspace() {
            if (game instanceof com.limelight.Game) {
                ((com.limelight.Game) game).pressFromCompanion(KeyEvent.KEYCODE_DEL);
            }
        }

        @Override
        public void enter() {
            if (game instanceof com.limelight.Game) {
                ((com.limelight.Game) game).pressFromCompanion(KeyEvent.KEYCODE_ENTER);
            }
        }

        @Override
        public void close() {
        }
    };

    /**
     * The stream's Keyboard button with a second screen: opens a keyboard along the bottom of the second screen that
     * types into the game, so the game stays in view. False with one screen (Android's keyboard is used then).
     */
    public boolean toggleGameKeyboard() {
        com.limelight.dsxiv.ui.DsxKeyboard k = secondScreenKeyboard();
        if (k == null) {
            return false;
        }
        if (k.isShown(gameKeys)) {
            k.hide();
        } else {
            k.show(com.limelight.dsxiv.ui.DsxKeyboard.TEXT, "Typing into the game", gameKeys, true);
        }
        return true;
    }

    /** A number pad on the second screen typing into keys (the one-time password box on the top screen). False with one screen. */
    public boolean showNumberPad(String title, com.limelight.dsxiv.ui.DsxKeyboard.Keys keys) {
        com.limelight.dsxiv.ui.DsxKeyboard k = secondScreenKeyboard();
        if (k == null) {
            return false;
        }
        k.show(com.limelight.dsxiv.ui.DsxKeyboard.NUMBER, title, keys, true);
        return true;
    }

    public void hideNumberPad(com.limelight.dsxiv.ui.DsxKeyboard.Keys keys) {
        com.limelight.dsxiv.ui.DsxKeyboard k = secondScreenKeyboard();
        if (k != null && k.isShown(keys)) {
            k.hide();
        }
    }

    private void togglePanel() {
        if (panel != null && panel.getVisibility() == View.VISIBLE) {
            hidePanel();
        } else {
            showPanel();
        }
    }

    private void showPanel() {
        if (content == null) {
            return;
        }
        removeHint();
        if (panel == null) {
            panel = new FrameLayout(game);
            panel.setBackgroundColor(Color.BLACK);
            panel.setClickable(true); // touches on the panel don't reach the stream
            panelView = new CompanionView(game, url, new CompanionView.FocusHost() {
                @Override
                public void setTextInput(boolean on) {
                    if (!on) {
                        streamView.requestFocus(); // keys go back to the stream
                    }
                }
            }, actions(false));
            panel.addView(panelView, new FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
            int width = (int) (content.getWidth() * PANEL_WIDTH);
            width = Math.max(Ui.dp(game, PANEL_MIN_DP), Math.min(Ui.dp(game, PANEL_MAX_DP), width));
            width = Math.min(width, content.getWidth() > 0 ? content.getWidth() : width);
            content.addView(panel, new FrameLayout.LayoutParams(width, ViewGroup.LayoutParams.MATCH_PARENT, Gravity.END));
        }
        panel.setVisibility(View.VISIBLE);
        panel.setTranslationX(panel.getWidth() > 0 ? panel.getWidth() : Ui.dp(game, PANEL_MIN_DP));
        panel.animate().translationX(0).setDuration(180).start();
        handler.removeCallbacks(ticker);
        handler.post(ticker);
    }

    private void hidePanel() {
        if (panel == null || panel.getVisibility() != View.VISIBLE) {
            return;
        }
        final FrameLayout p = panel;
        p.animate().translationX(p.getWidth()).setDuration(160).withEndAction(new Runnable() {
            @Override
            public void run() {
                p.setVisibility(View.GONE);
                p.setTranslationX(0);
            }
        }).start();
        streamView.requestFocus();
    }

    private void removePanel() {
        if (panelView != null) {
            panelView.destroy();
            panelView = null;
        }
        if (panel != null) {
            panel.animate().cancel();
            content.removeView(panel);
            panel = null;
        }
        streamView.requestFocus();
    }

    // ---- DisplayManager.DisplayListener ----

    @Override
    public void onDisplayAdded(int displayId) {
        update();
    }

    @Override
    public void onDisplayRemoved(int displayId) {
        if (presentation != null && presentation.getDisplay().getDisplayId() == displayId) {
            dismissPresentation();
        }
        update();
    }

    @Override
    public void onDisplayChanged(int displayId) {
        // nothing: the presentation follows its display's size by itself
    }
}
