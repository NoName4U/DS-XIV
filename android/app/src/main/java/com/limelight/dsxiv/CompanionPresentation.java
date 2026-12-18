package com.limelight.dsxiv;

import android.app.Activity;
import android.app.Presentation;
import android.os.Bundle;
import android.view.Display;
import android.view.InputDevice;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.View;
import android.view.Window;
import android.view.WindowManager;

/**
 * The companion on the second screen (the Retroid Pocket Duo's or AYN Thor's lower screen).
 *
 * The window doesn't take input focus, so the controller and keyboard keep going to the stream on
 * the other screen while touch still works here. Typing here uses DS-XIV's own keyboard along the bottom of this
 * screen. Any controller input that still lands here is handed to the stream.
 */
public class CompanionPresentation extends Presentation {
    private final Activity game;
    private final String url;
    private final CompanionView.Actions actions;
    private CompanionView view;
    private boolean textInput;

    public CompanionPresentation(Activity game, Display display, String url, CompanionView.Actions actions) {
        super(game, display);
        this.game = game;
        this.url = url;
        this.actions = actions;
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setCancelable(false); // Back must not close the second screen

        Window w = getWindow();
        if (w != null) {
            w.addFlags(WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                    | WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        }

        view = new CompanionView(getContext(), url, new CompanionView.FocusHost() {
            @Override
            public void setTextInput(boolean on) {
                // nothing: the window never takes focus. Typing here uses DS-XIV's own keyboard on this screen, since
                // Android's keyboard opens on the top screen and types into the game there.
            }
        }, actions);
        view.setOwnKeyboard(true);
        setContentView(view);
        hideSystemBars();
    }

    /** The connection line in the bar (see CompanionView.setStats) */
    public void setStats(String text, boolean good) {
        if (view != null) {
            view.setStats(text, good);
        }
    }

    /** the companion view on this screen (null once closed) */
    public CompanionView companionView() {
        return view;
    }

    /** The keyboard along the bottom of this screen (null once closed) */
    public com.limelight.dsxiv.ui.DsxKeyboard keyboard() {
        return view != null ? view.keyboard() : null;
    }

    private void setFocusable(boolean on) {
        textInput = on;
        Window w = getWindow();
        if (w == null) {
            return;
        }
        if (on) {
            w.clearFlags(WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE);
        } else {
            w.addFlags(WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE);
        }
    }

    @SuppressWarnings("deprecation")
    private void hideSystemBars() {
        Window w = getWindow();
        if (w == null) {
            return;
        }
        w.getDecorView().setSystemUiVisibility(
                View.SYSTEM_UI_FLAG_LAYOUT_STABLE
                        | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION
                        | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN
                        | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION
                        | View.SYSTEM_UI_FLAG_FULLSCREEN
                        | View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY);
    }

    static boolean isControllerKey(KeyEvent event) {
        int source = event.getSource();
        boolean fromController = (source & InputDevice.SOURCE_GAMEPAD) == InputDevice.SOURCE_GAMEPAD
                || (source & InputDevice.SOURCE_JOYSTICK) == InputDevice.SOURCE_JOYSTICK;
        return fromController || KeyEvent.isGamepadButton(event.getKeyCode());
    }

    @Override
    public boolean dispatchKeyEvent(KeyEvent event) {
        // While typing, keyboard keys (and Back, to close the keyboard) stay here; controller
        // buttons still go to the game. Otherwise everything goes to the game.
        if (!textInput || (isControllerKey(event) && event.getKeyCode() != KeyEvent.KEYCODE_BACK)) {
            return game.dispatchKeyEvent(event);
        }
        return super.dispatchKeyEvent(event);
    }

    @Override
    public boolean dispatchGenericMotionEvent(MotionEvent event) {
        if ((event.getSource() & InputDevice.SOURCE_CLASS_JOYSTICK) != 0) {
            return game.dispatchGenericMotionEvent(event);
        }
        return super.dispatchGenericMotionEvent(event);
    }

    @Override
    public void onDisplayChanged() {
        super.onDisplayChanged();
        hideSystemBars();
    }

    @Override
    protected void onStop() {
        if (view != null) {
            view.destroy();
            view = null;
        }
        super.onStop();
    }
}
