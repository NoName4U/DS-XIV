package com.limelight.dsxiv.ui;

import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Outline;
import android.graphics.Paint;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.graphics.drawable.BitmapDrawable;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.LayerDrawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.graphics.drawable.StateListDrawable;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewOutlineProvider;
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

    // The colors follow the look picked in Settings (dark, or OLED: true black). They are set once, before the
    // first screen is built (see ensure), and again when the look changes.
    public static int BG = 0xFF0E1624;
    public static int SIDE = 0xFF0B0F1A;
    public static int CARD = 0xFF161C2C;
    public static int EDGE = 0xFF2A3147;
    public static int INK = 0xFFEEF2F7;
    public static int MUTED = 0xFFAAB5C3;
    public static int ACCENT = 0xFF5BB8EC;
    public static int ACCENT_INK = 0xFF04121C;
    public static int FOCUS = 0xFF3AD6B0;
    public static int GOOD = 0xFF2FBF7F;
    public static int GOOD_TEXT = 0xFF7EDCB0;
    public static int GOOD_BG = 0xFF0F2A1E;
    public static int WARN = 0xFFE8B04B;
    public static int WARN_BG = 0xFF2A2010;
    public static int CHIP_BG = 0x24FFFFFF;
    public static int CHIP_TEXT = 0xFFC3CCD8;
    public static int DANGER_BG = 0xFF3A1518;
    public static int DANGER_TEXT = 0xFFFFB4B6;
    public static int OFF = 0xFF4A5566;
    public static int NAV_ON = 0x26FFFFFF;
    /** a glass card's fill and edge: see-through on the dark look, near black on OLED */
    public static int GLASS = 0x14FFFFFF;
    public static int GLASS_EDGE = 0x24FFFFFF;
    /** the main button: light, with dark words */
    public static int PRIMARY = 0xFFEEF2F7;
    public static int PRIMARY_INK = 0xFF0B0D14;

    /** the glossy tiles' colors: blue, purple, teal, orange, pink, yellow, gray, red */
    public static final int BLUE = 0, PURPLE = 1, TEAL = 2, ORANGE = 3, PINK = 4, YELLOW = 5, GRAY = 6, RED = 7;
    private static final int[][] PALETTE = {
            {0xFF7CC8F2, 0xFF3E8FD6}, {0xFFB18CFF, 0xFF7A55E6}, {0xFF5EE0BF, 0xFF1FAE8C}, {0xFFFFB36B, 0xFFF07C2A},
            {0xFFFF8FB8, 0xFFE0517F}, {0xFFFFD76A, 0xFFF0B020}, {0xFFC3CCD8, 0xFF8C99AA}, {0xFFFF8A7A, 0xFFD8463A}};

    public static final String THEME_DARK = "dark", THEME_OLED = "oled";
    private static final String PREFS = "dsxiv_ui", KEY_THEME = "theme";
    private static String loaded;

    /** "dark" or "oled" */
    public static String theme(Context c) {
        return c.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(KEY_THEME, THEME_DARK);
    }

    public static boolean oled() {
        return THEME_OLED.equals(loaded);
    }

    /** Saves the look; screens built after this use it. */
    public static void setTheme(Context c, String theme) {
        c.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString(KEY_THEME, theme).apply();
        apply(theme);
    }

    /** Loads the look the first time a screen is built. */
    public static void ensure(Context c) {
        if (loaded == null) {
            apply(theme(c));
        }
    }

    private static void apply(String theme) {
        loaded = THEME_OLED.equals(theme) ? THEME_OLED : THEME_DARK;
        if (oled()) {
            BG = 0xFF000000;
            SIDE = 0xFF000000;
            CARD = 0xFF07080A;
            EDGE = 0xFF1F2329;
            CHIP_BG = 0xFF101317;
            NAV_ON = 0xFF0E1A17;
            GLASS = 0xFF07080A;
            GLASS_EDGE = 0xFF1F2329;
        } else {
            BG = 0xFF0E1624;
            SIDE = 0xFF0B0F1A;
            CARD = 0xFF161C2C;
            EDGE = 0xFF2A3147;
            CHIP_BG = 0x24FFFFFF;
            NAV_ON = 0x26FFFFFF;
            GLASS = 0x14FFFFFF;
            GLASS_EDGE = 0x24FFFFFF;
        }
    }

    /**
     * The screen background: on the dark look a navy-to-plum gradient with soft colored glows and a faint
     * checker pattern; on OLED plain black.
     */
    public static Drawable background(Context c) {
        ensure(c);
        if (oled()) {
            return new ColorDrawable(0xFF000000);
        }
        GradientDrawable base = new GradientDrawable(GradientDrawable.Orientation.TL_BR,
                new int[]{0xFF0E1624, 0xFF1A1430, 0xFF0B0D14});
        GradientDrawable blue = glow(c, 0x993D6FA8, 0.82f, 0.16f);
        GradientDrawable plum = glow(c, 0x997A4FA0, 0.12f, 0.9f);
        GradientDrawable amber = glow(c, 0x33C98B4A, 0.55f, 0.62f);
        Drawable checker = checker(c);
        return new LayerDrawable(new Drawable[]{base, blue, plum, amber, checker});
    }

    private static GradientDrawable glow(Context c, int color, float x, float y) {
        GradientDrawable g = new GradientDrawable();
        g.setGradientType(GradientDrawable.RADIAL_GRADIENT);
        g.setColors(new int[]{color, color & 0x00FFFFFF});
        g.setGradientCenter(x, y);
        g.setGradientRadius(dp(c, 420));
        return g;
    }

    private static Drawable checker(Context c) {
        int s = Math.max(2, dp(c, 32));
        Bitmap b = Bitmap.createBitmap(s * 2, s * 2, Bitmap.Config.ARGB_8888);
        Canvas cv = new Canvas(b);
        Paint p = new Paint();
        p.setColor(0x05FFFFFF);
        cv.drawRect(0, 0, s, s, p);
        cv.drawRect(s, s, s * 2, s * 2, p);
        BitmapDrawable d = new BitmapDrawable(c.getResources(), b);
        d.setTileModeXY(Shader.TileMode.REPEAT, Shader.TileMode.REPEAT);
        return d;
    }

    /** Puts the screen background on a view. */
    public static void paintBackground(View v) {
        v.setBackground(background(v.getContext()));
    }

    /** a glass card: frosted on the dark look, near black with a thin outline on OLED */
    public static GradientDrawable glass(Context c, float radiusDp) {
        ensure(c);
        return rounded(c, GLASS, radiusDp, GLASS_EDGE);
    }

    /** the top-left-to-bottom-right gradient of one of the glossy colors */
    public static int[] paletteColors(int palette) {
        return PALETTE[Math.max(0, Math.min(PALETTE.length - 1, palette))];
    }

    /**
     * A glossy squircle (corners about 30% round) in one of the palette colors, with a shine across its top,
     * as a drawable: for tiles and the small icon badges.
     */
    public static Drawable squircle(Context c, int palette, float sizeDp) {
        int[] colors = paletteColors(palette);
        float r = dp(c, sizeDp * 0.3f);
        GradientDrawable body = new GradientDrawable(GradientDrawable.Orientation.TL_BR, colors);
        body.setCornerRadius(r);
        GradientDrawable shine = new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,
                new int[]{0x55FFFFFF, 0x00FFFFFF});
        shine.setCornerRadii(new float[]{r, r, r, r, 0, 0, 0, 0});
        LayerDrawable l = new LayerDrawable(new Drawable[]{body, shine});
        l.setLayerInset(1, 0, 0, 0, dp(c, sizeDp * 0.5f));
        return l;
    }

    /** a glossy squircle with a white icon in it (not clickable on its own) */
    public static FrameLayout badge(Context c, int palette, int iconRes, int sizeDp) {
        ensure(c);
        FrameLayout f = new FrameLayout(c);
        f.setBackground(squircle(c, palette, sizeDp));
        if (!oled()) {
            f.setElevation(dp(c, Math.min(8, sizeDp / 10f)));
            f.setOutlineProvider(new RoundOutline(dp(c, sizeDp * 0.3f)));
        }
        int iconDp = Math.round(sizeDp * 0.46f);
        if (iconRes != 0) {
            f.addView(icon(c, iconRes, 0xFFFFFFFF, iconDp), new FrameLayout.LayoutParams(dp(c, iconDp), dp(c, iconDp), Gravity.CENTER));
        }
        f.setLayoutParams(new LinearLayout.LayoutParams(dp(c, sizeDp), dp(c, sizeDp)));
        return f;
    }

    private static final class RoundOutline extends ViewOutlineProvider {
        private final float radius;

        RoundOutline(float radius) {
            this.radius = radius;
        }

        @Override
        public void getOutline(View view, Outline outline) {
            outline.setRoundRect(0, 0, view.getWidth(), view.getHeight(), radius);
        }
    }

    /**
     * The selection ring a focused tile wears: white, then teal (on OLED black, then teal). Transparent when not
     * focused, so it can sit behind a tile that has some padding.
     */
    public static Drawable ring(Context c, float radiusDp) {
        ensure(c);
        StateListDrawable states = new StateListDrawable();
        states.addState(new int[]{android.R.attr.state_focused}, ringAlways(c, radiusDp));
        states.addState(new int[]{}, new ColorDrawable(Color.TRANSPARENT));
        return states;
    }

    /** the selection ring, shown all the time (for a view marked selected by hand) */
    public static Drawable ringAlways(Context c, float radiusDp) {
        ensure(c);
        GradientDrawable outer = rounded(c, Color.TRANSPARENT, radiusDp, 0);
        outer.setStroke(dp(c, 3), FOCUS);
        GradientDrawable inner = rounded(c, Color.TRANSPARENT, Math.max(0, radiusDp - 3), 0);
        inner.setStroke(dp(c, 3), oled() ? 0xFF000000 : INK);
        LayerDrawable both = new LayerDrawable(new Drawable[]{outer, inner});
        both.setLayerInset(1, dp(c, 3), dp(c, 3), dp(c, 3), dp(c, 3));
        return both;
    }

    /** a list's selection: the teal ring around the selected item (none while touching) */
    public static Drawable selectionRing(Context c, float radiusDp) {
        ensure(c);
        StateListDrawable states = new StateListDrawable();
        states.addState(new int[]{android.R.attr.state_pressed}, new ColorDrawable(Color.TRANSPARENT));
        GradientDrawable ring = rounded(c, Color.TRANSPARENT, radiusDp, 0);
        ring.setStroke(dp(c, 3), FOCUS);
        states.addState(new int[]{}, ring);
        return states;
    }

    /** clips a view (box art) to rounded corners */
    public static void roundCorners(View v, float radiusDp) {
        v.setOutlineProvider(new RoundOutline(dp(v.getContext(), radiusDp)));
        v.setClipToOutline(true);
    }

    /**
     * A big glossy tile with its name under it (and an optional status line): the home screens' and the stream
     * screen's actions. The whole thing is one focusable button.
     */
    public static final class GlossTile {
        public final LinearLayout view;
        public final TextView name, sub;

        public GlossTile(Context c, int palette, int iconRes, String title, int sizeDp, boolean withStatus, Runnable action) {
            view = new LinearLayout(c);
            view.setOrientation(LinearLayout.VERTICAL);
            view.setGravity(Gravity.CENTER_HORIZONTAL);
            FrameLayout holder = new FrameLayout(c);
            int pad = dp(c, 6);
            holder.setPadding(pad, pad, pad, pad);
            holder.setBackground(ring(c, sizeDp * 0.3f + 6));
            holder.setDuplicateParentStateEnabled(true);
            holder.addView(badge(c, palette, iconRes, sizeDp), new FrameLayout.LayoutParams(dp(c, sizeDp), dp(c, sizeDp)));
            view.addView(holder, wrap());
            name = text(c, title, sizeDp >= 80 ? 14 : 13, INK, true);
            name.setGravity(Gravity.CENTER);
            name.setSingleLine(true);
            name.setEllipsize(TextUtils.TruncateAt.END);
            view.addView(name, margins(fillWidth(), c, 0, 2, 0, 0));
            sub = text(c, "", 12, MUTED, false);
            sub.setGravity(Gravity.CENTER);
            sub.setMaxLines(2);
            sub.setEllipsize(TextUtils.TruncateAt.END);
            sub.setVisibility(withStatus ? View.VISIBLE : View.GONE);
            view.addView(sub, margins(fillWidth(), c, 0, 1, 0, 0));
            view.setContentDescription(title);
            view.setBackground(new RippleDrawable(ColorStateList.valueOf(0x22FFFFFF), null,
                    rounded(c, Color.WHITE, sizeDp * 0.3f, 0)));
            clickable(view, action);
        }

        public void set(String status, int color) {
            sub.setText(status);
            sub.setTextColor(color);
        }
    }

    public static int dp(Context c, float v) {
        ensure(c);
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
        focused.setStroke(dp(c, 3), FOCUS);
        states.addState(new int[]{android.R.attr.state_focused}, focused);
        states.addState(new int[]{}, rounded(c, color, radiusDp, stroke));
        return new RippleDrawable(ColorStateList.valueOf(0x33FFFFFF), states, rounded(c, Color.WHITE, radiusDp, 0));
    }

    public static TextView text(Context c, CharSequence s, float sp, int color, boolean bold) {
        ensure(c);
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
        ensure(c);
        TextView b = text(c, s, primary && heightDp >= 56 ? 18 : 14,
                primary ? PRIMARY_INK : danger ? DANGER_TEXT : INK, true);
        b.setGravity(Gravity.CENTER);
        b.setSingleLine(true);
        b.setEllipsize(TextUtils.TruncateAt.END);
        b.setMinHeight(dp(c, heightDp));
        b.setPadding(dp(c, 18), 0, dp(c, 18), 0);
        b.setBackground(pressable(c, primary ? PRIMARY : danger ? DANGER_BG : GLASS, heightDp / 2f,
                primary || danger ? 0 : GLASS_EDGE));
        clickable(b, action);
        return b;
    }

    /** a square button with just an icon (Add, Settings, More) */
    public static FrameLayout iconButton(Context c, int iconRes, String description, final Runnable action) {
        FrameLayout f = new FrameLayout(c);
        f.setBackground(pressable(c, GLASS, 14, GLASS_EDGE));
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
        l.setBackground(glass(c, 22));
        l.setPadding(dp(c, padDp), dp(c, padDp), dp(c, padDp), dp(c, padDp));
        return l;
    }

    public static LinearLayout row(Context c, int gapDp) {
        ensure(c);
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
        ensure(c);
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
            this(c, BLUE, iconRes, title, compact, action);
        }

        public Tile(Context c, int palette, int iconRes, String title, boolean compact, Runnable action) {
            view = new LinearLayout(c);
            view.setBackground(pressable(c, GLASS, compact ? 18 : 22, GLASS_EDGE));
            TextView t = text(c, title, compact ? 14 : 16, INK, true);
            sub = text(c, "", compact ? 12 : 13, MUTED, false);
            if (compact) {
                // icon beside the words (one line each)
                view.setOrientation(LinearLayout.HORIZONTAL);
                view.setGravity(Gravity.CENTER_VERTICAL);
                view.setPadding(dp(c, 14), dp(c, 11), dp(c, 14), dp(c, 11));
                view.addView(badge(c, palette, iconRes, 34));
                LinearLayout words = column(c, 1);
                words.addView(t);
                words.addView(sub);
                view.addView(words, margins(weight(1), c, 12, 0, 0, 0));
            } else {
                view.setOrientation(LinearLayout.VERTICAL);
                view.setPadding(dp(c, 16), dp(c, 16), dp(c, 16), dp(c, 16));
                view.addView(badge(c, palette, iconRes, 44));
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
        int color = on ? FOCUS : MUTED;
        v.addView(icon(c, iconRes, color, 22));
        TextView t = text(c, text, 11, color, true);
        v.addView(t, margins(wrap(), c, 0, 3, 0, 0));
        v.setContentDescription(text);
        clickable(v, action);
        return v;
    }
}
