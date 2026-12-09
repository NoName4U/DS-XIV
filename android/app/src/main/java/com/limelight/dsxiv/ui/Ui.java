package com.limelight.dsxiv.ui;

import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.graphics.drawable.StateListDrawable;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

/**
 * DS-XIV's look, shared by every screen built in code: the colors of the logo kit (the same as DS-XIV Desktop's),
 * rounded cards, chips, tiles and buttons. Every clickable piece shows a clear outline when a controller focuses it.
 */
public final class Ui {
    private Ui() {
    }

    public static final int BG = 0xFF07090C;
    public static final int SIDE = 0xFF000000;
    public static final int CARD = 0xFF0D141B;
    public static final int EDGE = 0xFF1B2733;
    public static final int INK = 0xFFE6EBF2;
    public static final int MUTED = 0xFF8C99AA;
    public static final int ACCENT = 0xFF5BB8EC;
    public static final int ACCENT_INK = 0xFF04121C;
    public static final int FOCUS = 0xFFBFE6FB;
    public static final int GOOD = 0xFF4CC38A;
    public static final int GOOD_TEXT = 0xFF7EDCB0;
    public static final int GOOD_BG = 0xFF0F2A1E;
    public static final int WARN = 0xFFE8B04B;
    public static final int WARN_BG = 0xFF2A2010;
    public static final int CHIP_BG = 0xFF121C26;
    public static final int CHIP_TEXT = 0xFFB5C1CF;
    public static final int DANGER_BG = 0xFF3A1518;
    public static final int DANGER_TEXT = 0xFFFFB4B6;
    public static final int OFF = 0xFF3A4654;
    public static final int NAV_ON = 0xFF0F2433;

    public static int dp(Context c, float v) {
        return Math.round(v * c.getResources().getDisplayMetrics().density);
    }

    public static GradientDrawable rounded(Context c, int color, float radiusDp, int stroke) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(color);
        g.setCornerRadius(dp(c, radiusDp));
        if (stroke != 0) {
            g.setStroke(Math.max(1, dp(c, 1)), stroke);
        }
        return g;
    }

    /** A background that ripples when touched and gets a bright outline when a controller focuses it. */
    public static Drawable pressable(Context c, int color, float radiusDp, int stroke) {
        StateListDrawable states = new StateListDrawable();
        GradientDrawable focused = rounded(c, color, radiusDp, 0);
        focused.setStroke(dp(c, 2), FOCUS);
        states.addState(new int[]{android.R.attr.state_focused}, focused);
        states.addState(new int[]{}, rounded(c, color, radiusDp, stroke));
        return new RippleDrawable(ColorStateList.valueOf(0x33FFFFFF), states, rounded(c, Color.WHITE, radiusDp, 0));
    }

    public static TextView text(Context c, CharSequence s, float sp, int color, boolean bold) {
        TextView t = new TextView(c);
        t.setText(s);
        t.setTextSize(TypedValue.COMPLEX_UNIT_SP, sp);
        t.setTextColor(color);
        t.setIncludeFontPadding(true);
        if (bold) {
            t.setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD));
        }
        return t;
    }

    public static TextView title(Context c, CharSequence s, float sp) {
        TextView t = text(c, s, sp, INK, true);
        t.setTypeface(Typeface.create("sans-serif", Typeface.BOLD));
        t.setLetterSpacing(-0.01f);
        return t;
    }

    /** a small spaced-out caption over a section, like "YOUR PC" */
    public static TextView label(Context c, String s) {
        TextView t = text(c, s.toUpperCase(), 11, MUTED, true);
        t.setLetterSpacing(0.14f);
        return t;
    }

    public static TextView muted(Context c, CharSequence s, float sp) {
        return text(c, s, sp, MUTED, false);
    }

    /** a pill with a status ("Ready", "Monitor 1"); kind: "good", "warn" or anything else for a neutral one */
    public static TextView chip(Context c, String s, String kind) {
        TextView t = text(c, s, 12, "good".equals(kind) ? GOOD_TEXT : "warn".equals(kind) ? WARN : CHIP_TEXT, false);
        t.setBackground(rounded(c, "good".equals(kind) ? GOOD_BG : "warn".equals(kind) ? WARN_BG : CHIP_BG, 999, 0));
        t.setPadding(dp(c, 10), dp(c, 5), dp(c, 10), dp(c, 5));
        return t;
    }

    public static View dot(Context c, int color, int sizeDp) {
        View v = new View(c);
        v.setBackground(rounded(c, color, sizeDp / 2f, 0));
        v.setLayoutParams(new LinearLayout.LayoutParams(dp(c, sizeDp), dp(c, sizeDp)));
        return v;
    }

    public static ImageView icon(Context c, int res, int color, int sizeDp) {
        ImageView i = new ImageView(c);
        Drawable d = c.getDrawable(res);
        if (d != null) {
            d = d.mutate();
            d.setTint(color);
        }
        i.setImageDrawable(d);
        i.setLayoutParams(new LinearLayout.LayoutParams(dp(c, sizeDp), dp(c, sizeDp)));
        return i;
    }

    public static void setIconColor(ImageView i, int color) {
        Drawable d = i.getDrawable();
        if (d != null) {
            d.setTint(color);
        }
    }

    public static void clickable(View v, final Runnable action) {
        v.setFocusable(true);
        v.setClickable(true);
        v.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View view) {
                action.run();
            }
        });
    }

    /** kind: "primary" (the sky-blue one), "danger", or anything else for a dark one */
    public static TextView button(Context c, String s, String kind, float heightDp, final Runnable action) {
        boolean primary = "primary".equals(kind), danger = "danger".equals(kind);
        TextView b = text(c, s, primary && heightDp >= 56 ? 18 : 14,
                primary ? ACCENT_INK : danger ? DANGER_TEXT : INK, true);
        b.setGravity(Gravity.CENTER);
        b.setSingleLine(true);
        b.setEllipsize(TextUtils.TruncateAt.END);
        b.setMinHeight(dp(c, heightDp));
        b.setPadding(dp(c, 14), 0, dp(c, 14), 0);
        b.setBackground(pressable(c, primary ? ACCENT : danger ? DANGER_BG : CARD, heightDp >= 56 ? 16 : 11,
                primary || danger ? 0 : EDGE));
        clickable(b, action);
        return b;
    }

    /** a square button with just an icon (Add, Settings, More) */
    public static FrameLayout iconButton(Context c, int iconRes, String description, final Runnable action) {
        FrameLayout f = new FrameLayout(c);
        f.setBackground(pressable(c, CARD, 12, EDGE));
        f.setContentDescription(description);
        ImageView i = icon(c, iconRes, INK, 20);
        f.addView(i, new FrameLayout.LayoutParams(dp(c, 20), dp(c, 20), Gravity.CENTER));
        f.setLayoutParams(new LinearLayout.LayoutParams(dp(c, 44), dp(c, 44)));
        clickable(f, action);
        return f;
    }

    public static LinearLayout card(Context c, int padDp) {
        LinearLayout l = new LinearLayout(c);
        l.setOrientation(LinearLayout.VERTICAL);
        l.setBackground(rounded(c, CARD, 20, EDGE));
        l.setPadding(dp(c, padDp), dp(c, padDp), dp(c, padDp), dp(c, padDp));
        return l;
    }

    public static LinearLayout row(Context c, int gapDp) {
        LinearLayout l = new LinearLayout(c);
        l.setOrientation(LinearLayout.HORIZONTAL);
        l.setGravity(Gravity.CENTER_VERTICAL);
        if (gapDp > 0) {
            l.setDividerDrawable(spacer(c, gapDp, 0));
            l.setShowDividers(LinearLayout.SHOW_DIVIDER_MIDDLE);
        }
        return l;
    }

    public static LinearLayout column(Context c, int gapDp) {
        LinearLayout l = new LinearLayout(c);
        l.setOrientation(LinearLayout.VERTICAL);
        if (gapDp > 0) {
            l.setDividerDrawable(spacer(c, 0, gapDp));
            l.setShowDividers(LinearLayout.SHOW_DIVIDER_MIDDLE);
        }
        return l;
    }

    /** an invisible divider: LinearLayout's way of spacing its children evenly */
    private static Drawable spacer(Context c, int wDp, int hDp) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(Color.TRANSPARENT);
        g.setSize(dp(c, wDp), dp(c, hDp));
        return g;
    }

    public static LinearLayout.LayoutParams wrap() {
        return new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
    }

    public static LinearLayout.LayoutParams fillWidth() {
        return new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
    }

    public static LinearLayout.LayoutParams weight(float w) {
        return new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, w);
    }

    public static LinearLayout.LayoutParams weightFill(float w) {
        return new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, w);
    }

    public static LinearLayout.LayoutParams margins(LinearLayout.LayoutParams lp, Context c, int l, int t, int r, int b) {
        lp.setMargins(dp(c, l), dp(c, t), dp(c, r), dp(c, b));
        return lp;
    }

    public static View grow(Context c) {
        View v = new View(c);
        v.setLayoutParams(new LinearLayout.LayoutParams(0, 0, 1));
        return v;
    }

    /** A tappable tile: an icon, a title and a status line that can change. */
    public static final class Tile {
        public final LinearLayout view;
        public final TextView sub;

        public Tile(Context c, int iconRes, String title, boolean compact, Runnable action) {
            view = new LinearLayout(c);
            view.setBackground(pressable(c, CARD, compact ? 14 : 16, EDGE));
            TextView t = text(c, title, compact ? 14 : 16, INK, true);
            sub = text(c, "", compact ? 12 : 13, MUTED, false);
            if (compact) {
                // icon beside the words (one line each)
                view.setOrientation(LinearLayout.HORIZONTAL);
                view.setGravity(Gravity.CENTER_VERTICAL);
                view.setPadding(dp(c, 14), dp(c, 11), dp(c, 14), dp(c, 11));
                view.addView(icon(c, iconRes, ACCENT, 22));
                LinearLayout words = column(c, 1);
                words.addView(t);
                words.addView(sub);
                view.addView(words, margins(weight(1), c, 12, 0, 0, 0));
            } else {
                view.setOrientation(LinearLayout.VERTICAL);
                view.setPadding(dp(c, 16), dp(c, 16), dp(c, 16), dp(c, 16));
                view.addView(icon(c, iconRes, ACCENT, 24));
                view.addView(t, margins(fillWidth(), c, 0, 10, 0, 2));
                view.addView(sub);
            }
            sub.setSingleLine(true);
            sub.setEllipsize(TextUtils.TruncateAt.END);
            clickable(view, action);
        }

        public void set(String status, int color) {
            sub.setText(status);
            sub.setTextColor(color);
        }
    }

    /** A button in the navigation bar (phones) or rail (tablets, landscape). */
    public static LinearLayout navItem(Context c, int iconRes, String text, boolean on, boolean rail, final Runnable action) {
        LinearLayout v = new LinearLayout(c);
        v.setOrientation(LinearLayout.VERTICAL);
        v.setGravity(Gravity.CENTER);
        v.setPadding(0, dp(c, 7), 0, dp(c, 7));
        v.setBackground(pressable(c, on && rail ? NAV_ON : Color.TRANSPARENT, 14, 0));
        int color = on ? ACCENT : MUTED;
        v.addView(icon(c, iconRes, color, 22));
        TextView t = text(c, text, 11, color, true);
        v.addView(t, margins(wrap(), c, 0, 3, 0, 0));
        v.setContentDescription(text);
        clickable(v, action);
        return v;
    }
}
