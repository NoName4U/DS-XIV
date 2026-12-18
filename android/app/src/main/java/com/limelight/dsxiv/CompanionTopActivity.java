package com.limelight.dsxiv;

import android.app.Activity;
import android.os.Bundle;
import android.view.InputDevice;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.View;
import android.view.Window;
import android.view.WindowManager;

/**
 * The companion on the main (top) screen, while the game plays on the second screen ("Game on the second screen", or Swap).
 * Android shows a Presentation only on a second screen, so on the main screen the companion is this activity instead. Its
 * window never takes input focus, so the controller keeps playing the game; typing here uses DS-XIV's own keyboard.
 */
public class CompanionTopActivity extends Activity {
    /** the stream it belongs to, set by CompanionScreens just before it opens this */
    static CompanionScreens owner;

    private CompanionView view;
    private CompanionScreens myOwner;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        myOwner = owner;
        if (myOwner == null || !myOwner.isStarted()) {
            finish(); // the stream is gone (or Android brought this back on its own)
            return;
        }
        Window w = getWindow();
        w.addFlags(WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                | WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON
                | WindowManager.LayoutParams.FLAG_FULLSCREEN);
        view = new CompanionView(this, myOwner.companionUrl(), new CompanionView.FocusHost() {
            @Override
            public void setTextInput(boolean on) {
                // nothing: this window never takes focus (see the class comment)
            }
        }, myOwner.secondScreenActions());
        view.setOwnKeyboard(true);
        setContentView(view);
        hideSystemBars();
        myOwner.onTopShown(this);
    }

    /** The keyboard along the bottom of this screen (null once closed) */
    public com.limelight.dsxiv.ui.DsxKeyboard keyboard() {
        return view != null ? view.keyboard() : null;
    }

    public void setStats(String text, boolean good) {
        if (view != null) {
            view.setStats(text, good);
        }
    }

    /** the companion view on this screen (null once closed) */
    public CompanionView companionView() {
        return view;
    }

    @SuppressWarnings("deprecation")
    private void hideSystemBars() {
        getWindow().getDecorView().setSystemUiVisibility(
                View.SYSTEM_UI_FLAG_LAYOUT_STABLE
                        | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION
                        | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN
                        | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION
                        | View.SYSTEM_UI_FLAG_FULLSCREEN
                        | View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY);
    }

    @Override
    public void onWindowFocusChanged(boolean hasFocus) {
        super.onWindowFocusChanged(hasFocus);
        hideSystemBars();
    }

    @Override
    public boolean dispatchKeyEvent(KeyEvent event) {
        // any key that still lands here belongs to the game
        Activity game = myOwner != null ? myOwner.gameActivity() : null;
        if (game != null && !game.isFinishing()) {
            return game.dispatchKeyEvent(event);
        }
        return super.dispatchKeyEvent(event);
    }

    @Override
    public boolean dispatchGenericMotionEvent(MotionEvent event) {
        Activity game = myOwner != null ? myOwner.gameActivity() : null;
        if (game != null && !game.isFinishing() && (event.getSource() & InputDevice.SOURCE_CLASS_JOYSTICK) != 0) {
            return game.dispatchGenericMotionEvent(event);
        }
        return super.dispatchGenericMotionEvent(event);
    }

    @Override
    public void onBackPressed() {
        // Back must not close the companion while the game plays: close the keyboard if it's open, else nothing
        if (view != null && view.isStreamMenuOpen()) {
            view.closeStreamMenu();
            return;
        }
        com.limelight.dsxiv.ui.DsxKeyboard k = keyboard();
        if (k != null && k.isOpen()) {
            k.hide();
        }
    }

    @Override
    protected void onDestroy() {
        if (view != null) {
            view.destroy();
            view = null;
        }
        if (myOwner != null) {
            myOwner.onTopGone(this);
        }
        super.onDestroy();
    }
}
