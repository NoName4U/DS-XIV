package com.limelight.dsxiv.ui;

import android.content.Context;
import android.graphics.Typeface;
import android.os.Handler;
import android.os.Looper;
import android.view.Gravity;
import android.view.HapticFeedbackConstants;
import android.view.MotionEvent;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;

/**
 * DS-XIV's own on-screen keyboard, drawn on the second screen. On a two-screen device Android puts its keyboard on the
 * top screen and types into the game there, whatever was tapped; this one sits on the bottom screen and types where it's
 * told to (the companion page, the game, or the one-time password box). Its keys never take focus, so the controller
 * keeps playing the game while it's open.
 */
public class DsxKeyboard extends LinearLayout {
    /** where the keys go */
    public interface Keys {
        void text(String s);

        void backspace();

        void enter();

        /** the keyboard's Hide key (the keyboard hides itself after this) */
        void close();
    }

    public static final int TEXT = 0;
    public static final int NUMBER = 1;

    private static final String[][] LETTERS = {
            {"1", "2", "3", "4", "5", "6", "7", "8", "9", "0"},
            {"q", "w", "e", "r", "t", "y", "u", "i", "o", "p"},
            {"a", "s", "d", "f", "g", "h", "j", "k", "l"},
            {"z", "x", "c", "v", "b", "n", "m"},
    };
    private static final String[][] SYMBOLS = {
            {"1", "2", "3", "4", "5", "6", "7", "8", "9", "0"},
            {"@", "#", "$", "%", "&", "-", "+", "(", ")", "/"},
            {"*", "\"", "'", ":", ";", "!", "?", "_", "="},
            {",", ".", "<", ">", "[", "]", "~"},
    };

    private final Handler main = new Handler(Looper.getMainLooper());
    private final TextView title;
    private final LinearLayout keys;
    private Keys target;
    private int mode = TEXT;
    private boolean shift, symbols;
    private Runnable onHidden;
    private SizeListener sizeListener;
    private boolean allowFull;
    /** the size build() is laying the keys out for */
    private boolean builtFull;

    /** the keyboard switched between filling its screen and sitting along the bottom */
    public interface SizeListener {
        void onSize(boolean full);
    }

    private static final String PREFS = "dsxiv_ui", FULL = "keyboardFull";

    public DsxKeyboard(Context c) {
        super(c);
        setOrientation(VERTICAL);
        setBackgroundColor(Ui.SIDE);
        int p = Ui.dp(c, 4);
        setPadding(p, p, p, Ui.dp(c, 6));
        setClickable(true); // taps between keys don't reach the page under it
        title = Ui.text(c, "", 13, Ui.MUTED, true);
        title.setGravity(Gravity.CENTER);
        title.setPadding(0, Ui.dp(c, 4), 0, Ui.dp(c, 4));
        addView(title, new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT));
        keys = new LinearLayout(c);
        keys.setOrientation(VERTICAL);
        addView(keys, new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT));
        setVisibility(GONE);
    }

    /** Shows the keyboard (TEXT or NUMBER) typing into target, along the bottom; title is a line over it (null: none). */
    public void show(int mode, String titleText, Keys target) {
        show(mode, titleText, target, false);
    }

    /**
     * allowFull: the keyboard may fill its whole screen (when typing goes to the other screen, so nothing here needs to
     * stay in view). A key switches between full and half, and the choice is remembered.
     */
    public void show(int mode, String titleText, Keys target, boolean allowFull) {
        if (isShown(target) && this.mode == mode) {
            return; // already typing there: keep shift and the symbols page
        }
        this.allowFull = allowFull;
        this.mode = mode;
        this.target = target;
        shift = false;
        symbols = false;
        title.setText(titleText == null ? "" : titleText);
        title.setVisibility(titleText == null ? GONE : VISIBLE);
        build();
        setVisibility(VISIBLE);
        if (sizeListener != null) {
            sizeListener.onSize(isFull());
        }
    }

    /** true while the keyboard is to fill its screen */
    public boolean isFull() {
        return allowFull && getContext().getSharedPreferences(PREFS, Context.MODE_PRIVATE).getBoolean(FULL, true);
    }

    public void setSizeListener(SizeListener l) {
        sizeListener = l;
    }

    private void toggleSize() {
        getContext().getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putBoolean(FULL, !isFull()).apply();
        build();
        if (sizeListener != null) {
            sizeListener.onSize(isFull());
        }
    }

    public void hide() {
        if (getVisibility() == GONE) {
            return;
        }
        setVisibility(GONE);
        target = null;
        main.removeCallbacksAndMessages(null);
        if (sizeListener != null) {
            sizeListener.onSize(false);
        }
        if (onHidden != null) {
            onHidden.run();
        }
    }

    /** called each time it hides (by its Hide key or hide()) */
    public void setOnHidden(Runnable r) {
        onHidden = r;
    }

    public boolean isShown(Keys t) {
        return getVisibility() == VISIBLE && target == t;
    }

    public boolean isOpen() {
        return getVisibility() == VISIBLE;
    }

    private void build() {
        keys.removeAllViews();
        Context c = getContext();
        boolean full = isFull();
        builtFull = full;
        // full: the rows share the screen's height; half: each row is as tall as its keys
        keys.setLayoutParams(full ? new LayoutParams(LayoutParams.MATCH_PARENT, 0, 1)
                : new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT));
        float big = full ? 1.35f : 1f;
        if (mode == NUMBER) {
            String[][] pad = {{"1", "2", "3"}, {"4", "5", "6"}, {"7", "8", "9"}};
            for (String[] row : pad) {
                LinearLayout r = row(c);
                for (String k : row) {
                    r.addView(charKey(c, k, 22 * big), weight(1));
                }
                keys.addView(r, rowParams(full));
            }
            LinearLayout r = row(c);
            r.addView(backKey(c), weight(1));
            r.addView(charKey(c, "0", 22 * big), weight(1));
            r.addView(key(c, "Send", true, 16 * big, new Runnable() {
                @Override
                public void run() {
                    if (target != null) {
                        target.enter();
                    }
                }
            }), weight(1));
            keys.addView(r, rowParams(full));
            if (allowFull) {
                LinearLayout s = row(c);
                s.addView(sizeKey(c, full), weight(1));
                keys.addView(s, rowParams(false));
            }
            return;
        }
        String[][] rows = symbols ? SYMBOLS : LETTERS;
        for (int i = 0; i < rows.length; i++) {
            LinearLayout r = row(c);
            if (i == 3) {
                r.addView(key(c, symbols ? "" : shift ? "⇪" : "⇧", shift, 18, symbols ? null : new Runnable() {
                    @Override
                    public void run() {
                        shift = !shift;
                        build();
                    }
                }), weight(1.5f));
            } else if (i == 2) {
                r.addView(new View(c), spacer(0.5f));
            }
            for (String k : rows[i]) {
                r.addView(charKey(c, shift && !symbols ? k.toUpperCase() : k, 17 * big), weight(1));
            }
            if (i == 3) {
                r.addView(backKey(c), weight(1.5f));
            } else if (i == 2) {
                r.addView(new View(c), spacer(0.5f));
            }
            keys.addView(r, rowParams(full));
        }
        LinearLayout r = row(c);
        r.addView(key(c, symbols ? "ABC" : "?123", false, 14, new Runnable() {
            @Override
            public void run() {
                symbols = !symbols;
                shift = false;
                build();
            }
        }), weight(1.5f));
        if (allowFull) {
            r.addView(sizeKey(c, full), weight(1.5f));
        }
        r.addView(key(c, "space", false, 14, new Runnable() {
            @Override
            public void run() {
                type(" ");
            }
        }), weight(allowFull ? 3f : 4.5f));
        r.addView(key(c, "Enter", true, 14, new Runnable() {
            @Override
            public void run() {
                if (target != null) {
                    target.enter();
                }
            }
        }), weight(2f));
        r.addView(key(c, "Hide", false, 14, new Runnable() {
            @Override
            public void run() {
                Keys t = target;
                hide();
                if (t != null) {
                    t.close();
                }
            }
        }), weight(1.5f));
        keys.addView(r, rowParams(full));
    }

    /** switches between filling the screen and half of it */
    private TextView sizeKey(Context c, boolean full) {
        return key(c, full ? "Half" : "Full", false, 14, new Runnable() {
            @Override
            public void run() {
                toggleSize();
            }
        });
    }

    private LayoutParams rowParams(boolean share) {
        return share ? new LayoutParams(LayoutParams.MATCH_PARENT, 0, 1) : fill();
    }

    private void type(String s) {
        if (target == null) {
            return;
        }
        target.text(s);
        if (shift) {
            shift = false; // one capital, like a phone keyboard
            build();
        }
    }

    private TextView charKey(Context c, final String s, float sp) {
        return key(c, s, false, sp, new Runnable() {
            @Override
            public void run() {
                type(s);
            }
        });
    }

    /** Backspace, repeating while held */
    private TextView backKey(Context c) {
        final TextView k = key(c, "⌫", false, 18, null);
        final Runnable repeat = new Runnable() {
            @Override
            public void run() {
                if (target != null) {
                    target.backspace();
                }
                main.postDelayed(this, 70);
            }
        };
        k.setOnTouchListener(new OnTouchListener() {
            @Override
            public boolean onTouch(View v, MotionEvent e) {
                switch (e.getActionMasked()) {
                    case MotionEvent.ACTION_DOWN:
                        v.setPressed(true);
                        v.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP);
                        if (target != null) {
                            target.backspace();
                        }
                        main.postDelayed(repeat, 450);
                        return true;
                    case MotionEvent.ACTION_UP:
                    case MotionEvent.ACTION_CANCEL:
                        v.setPressed(false);
                        main.removeCallbacks(repeat);
                        return true;
                    default:
                        return true;
                }
            }
        });
        return k;
    }

    private TextView key(Context c, String label, boolean accent, float sp, final Runnable action) {
        TextView k = Ui.text(c, label, sp, accent ? Ui.ACCENT_INK : Ui.INK, false);
        k.setGravity(Gravity.CENTER);
        k.setSingleLine(true);
        k.setTypeface(Typeface.create("sans-serif", Typeface.NORMAL));
        k.setMinHeight(Ui.dp(c, mode == NUMBER ? 50 : 42));
        k.setBackground(Ui.pressable(c, accent ? Ui.ACCENT : Ui.CARD, 8, accent ? 0 : Ui.EDGE));
        // never takes focus: the controller keeps playing the game, and the page keeps its text field
        k.setFocusable(false);
        if (action != null) {
            k.setOnClickListener(new OnClickListener() {
                @Override
                public void onClick(View v) {
                    v.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP);
                    action.run();
                }
            });
        }
        return k;
    }

    private LinearLayout row(Context c) {
        LinearLayout r = new LinearLayout(c);
        r.setOrientation(HORIZONTAL);
        return r;
    }

    private LayoutParams weight(float w) {
        // Full: each row's height is set, and the keys fill it. Half: the keys take their own height and the row fits them.
        // (A key matching its row's height next to a fixed-height gap made Android size the row from the gap alone: 0.)
        LayoutParams lp = new LayoutParams(0, builtFull ? LayoutParams.MATCH_PARENT : LayoutParams.WRAP_CONTENT, w);
        int m = Ui.dp(getContext(), 2);
        lp.setMargins(m, m, m, m);
        return lp;
    }

    /**
     * An empty gap in a row. Height 0: a plain View told to match its parent takes all the height it's offered, which
     * stretched its row down the whole screen.
     */
    private LayoutParams spacer(float w) {
        return new LayoutParams(0, 0, w);
    }

    private static LayoutParams fill() {
        return new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT);
    }
}
