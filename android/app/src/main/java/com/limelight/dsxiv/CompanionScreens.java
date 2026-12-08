package com.limelight.dsxiv;

import android.app.Activity;
import android.content.Context;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.hardware.display.DisplayManager;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;
import android.util.TypedValue;
import android.view.Display;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.widget.FrameLayout;
import android.widget.TextView;

/**
 * Puts the companion next to the stream.
 *
 * Two screens (Retroid Pocket Duo, AYN Thor, or Android's "Simulate secondary displays"): the
 * companion fills the other screen. One screen (a phone): a small "XIV" button on the stream
 * opens the companion as a side panel over the right part of the stream.
 */
public class CompanionScreens implements DisplayManager.DisplayListener {
    private static final String TAG = "DSXIV";
    private static final float PANEL_WIDTH = 0.45f;

    private final Activity game;
    private final View streamView;
    private final ViewGroup content;
    private final DisplayManager displayManager;
    private final CompanionConfig config;
    private final String url;
    private final String streamHost;

    private CompanionPresentation presentation;
    private TextView panelButton;
    private android.widget.LinearLayout endButton;
    private final Runnable endStream;
    private final Runnable pickMonitor;
    private FrameLayout panel;
    private CompanionView panelView;
    private boolean started;

    /** endStream: asks whether to end the stream (the End buttons); pickMonitor: the PC monitor picker (null = none) */
    public CompanionScreens(Activity game, View streamView, String streamHost, Runnable endStream, Runnable pickMonitor) {
        this.game = game;
        this.endStream = endStream;
        this.pickMonitor = pickMonitor;
        this.streamView = streamView;
        this.content = game.findViewById(android.R.id.content);
        this.displayManager = (DisplayManager) game.getSystemService(Context.DISPLAY_SERVICE);
        this.config = CompanionConfig.read(game);
        this.url = config.urlFor(streamHost);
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
            displayManager.registerDisplayListener(this, new Handler(Looper.getMainLooper()));
        }
        update();
    }

    public void stop() {
        if (!started) {
            return;
        }
        started = false;
        if (displayManager != null) {
            displayManager.unregisterDisplayListener(this);
        }
        dismissPresentation();
        removePanel();
        removeEndButton();
    }

    private void update() {
        if (!started) {
            return;
        }
        Display second = config.enabled ? findSecondDisplay() : null;
        if (second != null) {
            // the companion has its own End button
            removePanel();
            removeEndButton();
            showPresentation(second);
        } else {
            dismissPresentation();
            if (config.enabled && config.panelButton) {
                addPanelButton();
            }
            addEndButton();
        }
    }

    /** One screen (or no companion): small Monitor and End buttons in the stream's top right corner. */
    private void addEndButton() {
        if (endButton != null || content == null || endStream == null) {
            return;
        }
        float density = game.getResources().getDisplayMetrics().density;
        endButton = new android.widget.LinearLayout(game);
        endButton.setOrientation(android.widget.LinearLayout.HORIZONTAL);
        if (pickMonitor != null) {
            endButton.addView(cornerButton("\u25A3", "Pick the PC monitor to stream", pickMonitor, density));
        }
        TextView x = cornerButton("\u2715", "End the stream", endStream, density);
        android.widget.LinearLayout.LayoutParams xlp = new android.widget.LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        xlp.leftMargin = (int) (6 * density);
        endButton.addView(x, xlp);
        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.TOP | Gravity.END);
        lp.topMargin = (int) (8 * density);
        lp.rightMargin = (int) (8 * density);
        content.addView(endButton, lp);
    }

    private TextView cornerButton(String text, String description, final Runnable action, float density) {
        TextView b = new TextView(game);
        b.setText(text);
        b.setTextColor(Color.WHITE);
        b.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
        b.setGravity(Gravity.CENTER);
        int pad = (int) (8 * density);
        b.setPadding((int) (12 * density), pad / 2 + 2, (int) (12 * density), pad / 2 + 2);
        b.setBackground(CompanionView.pill(density));
        b.setAlpha(0.6f);
        b.setContentDescription(description);
        b.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                action.run();
            }
        });
        return b;
    }

    private void removeEndButton() {
        if (endButton != null) {
            content.removeView(endButton);
            endButton = null;
        }
    }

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

    private void showPresentation(Display display) {
        if (presentation != null && presentation.getDisplay().getDisplayId() == display.getDisplayId()) {
            return;
        }
        dismissPresentation();
        try {
            presentation = new CompanionPresentation(game, display, url, actions(true));
            presentation.show();
            Log.i(TAG, "Companion on display " + display.getDisplayId() + " (" + display.getName() + ")");
        } catch (WindowManager.BadTokenException e) { // includes InvalidDisplayException
            Log.w(TAG, "Couldn't show the companion on display " + display.getDisplayId(), e);
            presentation = null;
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

    // ---- single screen: button + side panel ----

    private void addPanelButton() {
        if (panelButton != null || content == null) {
            return;
        }
        float density = game.getResources().getDisplayMetrics().density;
        panelButton = new TextView(game);
        panelButton.setText("XIV");
        panelButton.setTextColor(Color.WHITE);
        panelButton.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
        panelButton.setGravity(Gravity.CENTER);
        int padH = (int) (14 * density);
        int padV = (int) (6 * density);
        panelButton.setPadding(padH, padV, padH, padV);
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(0x99000000);
        bg.setStroke((int) Math.max(1, density), 0x66FFFFFF);
        bg.setCornerRadius(16 * density);
        panelButton.setBackground(bg);
        panelButton.setAlpha(0.7f);
        panelButton.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                togglePanel();
            }
        });
        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT,
                Gravity.TOP | Gravity.CENTER_HORIZONTAL);
        lp.topMargin = (int) (8 * density);
        content.addView(panelButton, lp);
    }

    private void togglePanel() {
        if (panel == null) {
            panel = new FrameLayout(game);
            panel.setBackgroundColor(Color.BLACK);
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
            FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(
                    width > 0 ? width : ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.MATCH_PARENT, Gravity.END);
            // under the button, so the button can close it again
            content.addView(panel, content.indexOfChild(panelButton), lp);
            return;
        }
        boolean show = panel.getVisibility() != View.VISIBLE;
        panel.setVisibility(show ? View.VISIBLE : View.GONE);
        if (!show) {
            streamView.requestFocus();
        }
    }

    private void removePanel() {
        if (panelView != null) {
            panelView.destroy();
            panelView = null;
        }
        if (panel != null) {
            content.removeView(panel);
            panel = null;
        }
        if (panelButton != null) {
            content.removeView(panelButton);
            panelButton = null;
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
