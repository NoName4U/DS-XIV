package com.limelight.dsxiv.ui;

import android.app.Activity;
import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Color;
import android.os.Build;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.InputDevice;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowInsets;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import com.limelight.R;
import com.limelight.dsxiv.Anywhere;
import com.limelight.dsxiv.CompanionConfig;
import com.limelight.dsxiv.DesktopLink;
import com.limelight.nvstream.http.ComputerDetails;
import com.limelight.nvstream.http.PairingManager;

import java.util.ArrayList;
import java.util.List;

/**
 * The home screen (built in code, laid out for the device: see {@link Screens}): your PC as one big card with the
 * Play button, quick tiles, and any other PCs. It only shows state; what's tapped goes to {@link Host} (PcView).
 */
public final class HomeScreen {
    /** What the home screen asks its activity to do. */
    public interface Host {
        /** the PC's main action: play (or resume), pair, or wake it, by its state */
        void play(ComputerDetails pc, View anchor);

        /** the PC's other actions (app list, wake, delete, details...) */
        void menu(ComputerDetails pc, View anchor);

        void addPc();

        void pairDesktop();

        void settings();

        void companion();

        void monitor();

        void anywhere();
    }

    private static final String PREFS = "dsxiv_ui";
    private static final String KEY_MAIN = "mainPc";

    private final Activity a;
    private final Host host;
    private final Screens.Kind kind;
    private final boolean tablet, landscape;
    private final View root;

    private TextView heroLabel, heroName, heroCaption, playButton;
    private LinearLayout heroChips;
    private View moreButton;
    private TextView othersLabel;
    private LinearLayout others;
    private Ui.Tile anywhereTile, monitorTile, companionTile, controllerTile;
    private ComputerDetails main;
    private String othersKey;

    public HomeScreen(Activity a, Host host) {
        this.a = a;
        this.host = host;
        this.kind = Screens.kind(a);
        this.tablet = Screens.isTablet(a);
        this.landscape = Screens.isLandscape(a);
        root = build();
        update(new ArrayList<ComputerDetails>());
    }

    public View view() {
        return root;
    }

    public Screens.Kind kind() {
        return kind;
    }

    /** the PC the big card shows, or null */
    public ComputerDetails mainPc() {
        return main;
    }

    /** Remembers the PC last played, so it stays the big card. */
    public static void rememberMain(Context c, String uuid) {
        c.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString(KEY_MAIN, uuid).apply();
    }

    /** the Play button, for a controller's A button */
    public View playButton() {
        return playButton;
    }

    // ------------------------------------------------------------------ layout

    private Context c() {
        return a;
    }

    private View build() {
        Context c = c();
        switch (kind) {
            case DUAL:
                return buildDual(c);
            case RAIL:
                return buildRail(c);
            default:
                return buildPhone(c);
        }
    }

    /** phone, upright: scrolling content and a navigation bar at the bottom */
    private View buildPhone(Context c) {
        LinearLayout rootView = Ui.column(c, 0);
        Ui.paintBackground(rootView);

        LinearLayout content = Ui.column(c, 0);
        content.setPadding(Ui.dp(c, 20), Ui.dp(c, 16), Ui.dp(c, 20), Ui.dp(c, 24));
        LinearLayout header = Ui.row(c, 0);
        header.addView(lockup(c, 26));
        header.addView(Ui.grow(c));
        header.addView(Ui.iconButton(c, R.drawable.dsx_ic_add, "Add a PC", new Runnable() {
            @Override
            public void run() {
                host.addPc();
            }
        }));
        content.addView(header, Ui.fillWidth());
        content.addView(hero(c, 28, 60, false), Ui.margins(Ui.fillWidth(), c, 0, 20, 0, 0));

        LinearLayout tiles = Ui.row(c, 10);
        tiles.setGravity(Gravity.TOP);
        anywhereTile = anywhereTile(c, false);
        monitorTile = monitorTile(c, false);
        tiles.addView(anywhereTile.view, Ui.weight(1));
        tiles.addView(monitorTile.view, Ui.weight(1));
        content.addView(tiles, Ui.margins(Ui.fillWidth(), c, 0, 14, 0, 0));
        addOthers(c, content, 22);

        rootView.addView(scroll(c, content, false), new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1));

        View line = new View(c);
        line.setBackgroundColor(Ui.GLASS_EDGE);
        rootView.addView(line, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, Math.max(1, Ui.dp(c, 1))));
        final LinearLayout nav = Ui.row(c, 0);
        nav.setBackgroundColor(Ui.GLASS);
        final int navPad = Ui.dp(c, 6);
        nav.setPadding(Ui.dp(c, 12), navPad, Ui.dp(c, 12), navPad);
        addNav(c, nav, false);
        bottomInset(nav, navPad);
        rootView.addView(nav, Ui.fillWidth());
        return rootView;
    }

    /** sideways phones and tablets: a rail down the left, content beside it */
    private View buildRail(Context c) {
        LinearLayout rootView = Ui.row(c, 0);
        rootView.setGravity(Gravity.NO_GRAVITY);
        Ui.paintBackground(rootView);

        LinearLayout rail = Ui.column(c, 6);
        rail.setGravity(Gravity.CENTER_HORIZONTAL);
        rail.setBackgroundColor(Ui.GLASS);
        int railW = tablet ? 92 : 76;
        rail.setPadding(Ui.dp(c, 6), Ui.dp(c, tablet ? 28 : 16), Ui.dp(c, 6), Ui.dp(c, 16));
        ImageView mark = new ImageView(c);
        mark.setImageResource(R.drawable.dsx_mark);
        mark.setContentDescription("DS-XIV");
        int markSize = tablet ? 44 : 36;
        rail.addView(mark, Ui.margins(new LinearLayout.LayoutParams(Ui.dp(c, markSize), Ui.dp(c, markSize)), c, 0, 0, 0, 14));
        addNav(c, rail, true);
        rail.addView(Ui.grow(c));
        rail.addView(Ui.iconButton(c, R.drawable.dsx_ic_add, "Add a PC", new Runnable() {
            @Override
            public void run() {
                host.addPc();
            }
        }));
        rootView.addView(rail, new LinearLayout.LayoutParams(Ui.dp(c, railW), ViewGroup.LayoutParams.MATCH_PARENT));
        View line = new View(c);
        line.setBackgroundColor(Ui.GLASS_EDGE);
        rootView.addView(line, new LinearLayout.LayoutParams(Math.max(1, Ui.dp(c, 1)), ViewGroup.LayoutParams.MATCH_PARENT));

        LinearLayout content = Ui.column(c, 0);
        int pad = tablet ? 36 : 18;
        content.setPadding(Ui.dp(c, pad), Ui.dp(c, tablet ? 36 : 18), Ui.dp(c, pad), Ui.dp(c, tablet ? 32 : 18));
        if (tablet) {
            LinearLayout header = Ui.row(c, 0);
            header.addView(lockup(c, 34));
            header.addView(Ui.grow(c));
            TextView pair = Ui.button(c, "+  Pair a PC", "", 44, new Runnable() {
                @Override
                public void run() {
                    host.addPc();
                }
            });
            header.addView(pair, Ui.wrap());
            content.addView(header, Ui.fillWidth());
        }

        if (landscape) {
            LinearLayout body = Ui.row(c, tablet ? 18 : 14);
            body.setGravity(Gravity.NO_GRAVITY);
            body.setBaselineAligned(false);
            View hero = hero(c, 28, tablet ? 64 : 58, true);
            body.addView(hero, Ui.weightFill(1));
            LinearLayout side = Ui.column(c, tablet ? 10 : 8);
            anywhereTile = anywhereTile(c, !tablet);
            monitorTile = monitorTile(c, !tablet);
            if (tablet) {
                companionTile = companionTile(c, false);
                controllerTile = controllerTile(c, false);
                side.addView(grid(c, anywhereTile.view, monitorTile.view, companionTile.view, controllerTile.view), Ui.fillWidth());
            } else {
                side.addView(anywhereTile.view, Ui.fillWidth());
                side.addView(monitorTile.view, Ui.fillWidth());
            }
            addOthers(c, side, 8);
            body.addView(side, new LinearLayout.LayoutParams(Ui.dp(c, tablet ? 470 : 262), ViewGroup.LayoutParams.WRAP_CONTENT));
            LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1);
            blp.topMargin = tablet ? Ui.dp(c, 24) : 0;
            content.addView(body, blp);
        } else {
            // a tablet held upright
            View hero = hero(c, 40, 72, false);
            hero.setMinimumHeight(Ui.dp(c, 360));
            content.addView(hero, Ui.margins(Ui.fillWidth(), c, 0, 30, 0, 0));
            anywhereTile = anywhereTile(c, false);
            monitorTile = monitorTile(c, false);
            companionTile = companionTile(c, false);
            controllerTile = controllerTile(c, false);
            content.addView(grid(c, anywhereTile.view, monitorTile.view, companionTile.view, controllerTile.view),
                    Ui.margins(Ui.fillWidth(), c, 0, 18, 0, 0));
            addOthers(c, content, 28);
        }
        LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1);
        rootView.addView(scroll(c, content, true), clp);
        return rootView;
    }

    /** a dual-screen handheld's main screen: the PC and other PCs here; the tiles go on the other screen */
    private View buildDual(Context c) {
        LinearLayout content = Ui.column(c, 0);
        content.setPadding(Ui.dp(c, 28), Ui.dp(c, 20), Ui.dp(c, 28), Ui.dp(c, 22));
        LinearLayout header = Ui.row(c, 8);
        header.addView(lockup(c, 30));
        header.addView(Ui.grow(c));
        header.addView(Ui.iconButton(c, R.drawable.dsx_ic_add, "Add a PC", new Runnable() {
            @Override
            public void run() {
                host.addPc();
            }
        }));
        header.addView(Ui.iconButton(c, R.drawable.dsx_ic_settings, "Settings", new Runnable() {
            @Override
            public void run() {
                host.settings();
            }
        }));
        content.addView(header, Ui.fillWidth());

        LinearLayout body = Ui.row(c, 20);
        body.setGravity(Gravity.NO_GRAVITY);
        body.setBaselineAligned(false);
        body.addView(hero(c, 32, 68, true), Ui.weightFill(1));
        LinearLayout side = Ui.column(c, 10);
        addOthers(c, side, 0);
        side.addView(Ui.grow(c));
        TextView pairAnother = Ui.button(c, "Pair another PC", "", 50, new Runnable() {
            @Override
            public void run() {
                host.addPc();
            }
        });
        side.addView(pairAnother, Ui.fillWidth());
        body.addView(side, new LinearLayout.LayoutParams(Ui.dp(c, 300), ViewGroup.LayoutParams.MATCH_PARENT));
        LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1);
        blp.topMargin = Ui.dp(c, 20);
        content.addView(body, blp);
        ScrollView s = scroll(c, content, true);
        Ui.paintBackground(s);
        return s;
    }

    private static ScrollView scroll(Context c, View content, boolean fill) {
        ScrollView s = new ScrollView(c);
        s.setFillViewport(fill);
        s.setBackground(null);
        s.addView(content, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        return s;
    }

    private static ImageView lockup(Context c, int heightDp) {
        ImageView i = new ImageView(c);
        i.setImageResource(R.drawable.dsx_lockup);
        i.setAdjustViewBounds(true);
        i.setContentDescription("DS XIV");
        // the lockup is 724 x 240
        i.setLayoutParams(new LinearLayout.LayoutParams(Ui.dp(c, heightDp * 724f / 240f), Ui.dp(c, heightDp)));
        return i;
    }

    /** two columns of tiles */
    private static View grid(Context c, View... tiles) {
        LinearLayout col = Ui.column(c, 12);
        for (int i = 0; i < tiles.length; i += 2) {
            LinearLayout r = Ui.row(c, 12);
            r.setGravity(Gravity.NO_GRAVITY);
            r.setBaselineAligned(false);
            r.addView(tiles[i], Ui.weightFill(1));
            if (i + 1 < tiles.length) {
                r.addView(tiles[i + 1], Ui.weightFill(1));
            } else {
                r.addView(new View(c), Ui.weight(1));
            }
            col.addView(r, Ui.fillWidth());
        }
        return col;
    }

    private void addNav(Context c, LinearLayout bar, boolean rail) {
        LinearLayout home = Ui.navItem(c, R.drawable.dsx_ic_home, "Home", true, rail, new Runnable() {
            @Override
            public void run() {
            }
        });
        LinearLayout companion = Ui.navItem(c, R.drawable.dsx_ic_companion, "Companion", false, rail, new Runnable() {
            @Override
            public void run() {
                host.companion();
            }
        });
        LinearLayout settings = Ui.navItem(c, R.drawable.dsx_ic_settings, "Settings", false, rail, new Runnable() {
            @Override
            public void run() {
                host.settings();
            }
        });
        for (LinearLayout item : new LinearLayout[]{home, companion, settings}) {
            if (rail) {
                bar.addView(item, new LinearLayout.LayoutParams(Ui.dp(c, tablet ? 76 : 64), ViewGroup.LayoutParams.WRAP_CONTENT));
            } else {
                bar.addView(item, Ui.weight(1));
            }
        }
    }

    /** keeps the bottom bar clear of the system's navigation bar or gesture area */
    private static void bottomInset(final View v, final int basePad) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) {
            return;
        }
        v.setOnApplyWindowInsetsListener(new View.OnApplyWindowInsetsListener() {
            @Override
            public WindowInsets onApplyWindowInsets(View view, WindowInsets insets) {
                view.setPadding(view.getPaddingLeft(), view.getPaddingTop(), view.getPaddingRight(),
                        basePad + insets.getTappableElementInsets().bottom);
                return insets;
            }
        });
    }

    // ------------------------------------------------------------------ the PC card

    private View hero(Context c, int nameSp, int buttonDp, boolean fill) {
        FrameLayout frame = new FrameLayout(c);
        frame.setBackground(Ui.glass(c, tablet || kind == Screens.Kind.DUAL ? 30 : 24));
        frame.setClipToOutline(true);
        if (!Ui.oled()) {
            // a soft blue light in the corner
            View glow = new View(c);
            glow.setBackground(Ui.rounded(c, 0xFF6FB7FF, 150, 0));
            glow.setAlpha(0.10f);
            int g = Ui.dp(c, tablet ? 300 : 220);
            FrameLayout.LayoutParams glp = new FrameLayout.LayoutParams(g, g, Gravity.TOP | Gravity.END);
            glp.topMargin = -g / 3;
            glp.rightMargin = -g / 3;
            frame.addView(glow, glp);
        }
        // big screens: the game's glossy tile beside the words; phones: a small one beside the name
        boolean big = fill && (kind == Screens.Kind.DUAL || tablet);
        int badgeDp = big ? (kind == Screens.Kind.DUAL ? 150 : 140) : 58;

        LinearLayout outer = Ui.row(c, big ? 26 : 0);
        outer.setGravity(big ? Gravity.CENTER_VERTICAL : Gravity.NO_GRAVITY);
        outer.setBaselineAligned(false);
        int pad = Ui.dp(c, tablet ? 30 : kind == Screens.Kind.DUAL ? 26 : 20);
        outer.setPadding(pad, pad, pad, pad);
        if (big) {
            outer.addView(bigBadge(c, badgeDp));
        }

        LinearLayout col = Ui.column(c, 0);
        LinearLayout top = Ui.row(c, 14);
        if (!big) {
            top.addView(Ui.badge(c, Ui.BLUE, R.drawable.dsx_ic_play, badgeDp));
        }
        LinearLayout words = Ui.column(c, 0);
        heroLabel = Ui.label(c, "Your PC");
        heroLabel.setTextColor(Ui.oled() ? Ui.FOCUS : 0xFFBFE6FB);
        words.addView(heroLabel);
        heroName = Ui.title(c, "", nameSp);
        heroName.setMaxLines(2);
        heroName.setEllipsize(TextUtils.TruncateAt.END);
        words.addView(heroName, Ui.margins(Ui.fillWidth(), c, 0, 4, 0, 0));
        top.addView(words, Ui.weight(1));
        moreButton = Ui.iconButton(c, R.drawable.dsx_ic_more, "More for this PC", new Runnable() {
            @Override
            public void run() {
                if (main != null) {
                    host.menu(main, moreButton);
                }
            }
        });
        LinearLayout.LayoutParams mlp = new LinearLayout.LayoutParams(Ui.dp(c, 40), Ui.dp(c, 40));
        mlp.gravity = Gravity.TOP;
        top.addView(moreButton, mlp);
        col.addView(top, Ui.fillWidth());
        heroChips = Ui.row(c, 8);
        col.addView(heroChips, Ui.margins(Ui.wrap(), c, 0, 12, 0, 0));
        View space = new View(c);
        if (fill) {
            col.addView(space, new LinearLayout.LayoutParams(1, Ui.dp(c, 18), 1));
        } else {
            col.addView(space, new LinearLayout.LayoutParams(1, Ui.dp(c, 20)));
        }
        playButton = Ui.button(c, "", "primary", buttonDp, new Runnable() {
            @Override
            public void run() {
                mainAction();
            }
        });
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            playButton.setFocusedByDefault(true);
        }
        col.addView(playButton, Ui.fillWidth());
        heroCaption = Ui.muted(c, "", 12);
        heroCaption.setGravity(Gravity.CENTER);
        col.addView(heroCaption, Ui.margins(Ui.fillWidth(), c, 0, 10, 0, 0));
        outer.addView(col, big ? Ui.weightFill(1) : Ui.weight(1));
        frame.addView(outer, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                fill ? ViewGroup.LayoutParams.MATCH_PARENT : ViewGroup.LayoutParams.WRAP_CONTENT));
        return frame;
    }

    /** the big glossy tile on the PC card, framed like a selected game */
    private static View bigBadge(Context c, int sizeDp) {
        FrameLayout ring = new FrameLayout(c);
        int p = Ui.dp(c, 5);
        ring.setPadding(p, p, p, p);
        ring.setBackground(Ui.rounded(c, Ui.oled() ? 0xFF2A2F36 : Ui.INK, sizeDp * 0.3f + 5, 0));
        ImageView mark = new ImageView(c);
        mark.setImageResource(R.drawable.dsx_mark);
        mark.setContentDescription(null);
        FrameLayout b = Ui.badge(c, Ui.BLUE, 0, sizeDp);
        int m = Ui.dp(c, sizeDp * 0.2f);
        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT);
        lp.setMargins(m, m, m, m);
        b.addView(mark, lp);
        ring.addView(b, new FrameLayout.LayoutParams(Ui.dp(c, sizeDp), Ui.dp(c, sizeDp)));
        LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        ring.setLayoutParams(rlp);
        return ring;
    }

    private void mainAction() {
        if (main != null) {
            host.play(main, playButton);
        } else if (!new DesktopLink(a).isPaired()) {
            host.pairDesktop();
        } else {
            host.addPc();
        }
    }

    // ------------------------------------------------------------------ tiles

    private Ui.Tile anywhereTile(Context c, boolean compact) {
        return new Ui.Tile(c, Ui.TEAL, R.drawable.dsx_ic_globe, "Play anywhere", compact, new Runnable() {
            @Override
            public void run() {
                host.anywhere();
            }
        });
    }

    private Ui.Tile monitorTile(Context c, boolean compact) {
        return new Ui.Tile(c, Ui.PINK, R.drawable.dsx_ic_monitor, "Monitor", compact, new Runnable() {
            @Override
            public void run() {
                host.monitor();
            }
        });
    }

    private Ui.Tile companionTile(Context c, boolean compact) {
        return new Ui.Tile(c, Ui.ORANGE, R.drawable.dsx_ic_companion, "Companion", compact, new Runnable() {
            @Override
            public void run() {
                host.companion();
            }
        });
    }

    private Ui.Tile controllerTile(Context c, boolean compact) {
        return new Ui.Tile(c, Ui.PURPLE, R.drawable.dsx_ic_controller, "Controller", compact, new Runnable() {
            @Override
            public void run() {
                host.settings();
            }
        });
    }

    /** the Play anywhere tile's status line and its color */
    public static String[] anywhereStatus(Context c) {
        if (!Anywhere.isEnabled(c)) {
            return new String[]{"Off · for mobile data", "muted"};
        }
        return Anywhere.ready(c) ? new String[]{"On · ready away from home", "good"} : new String[]{"On · finish setting up", "warn"};
    }

    public static String monitorStatus(Context c) {
        return new DesktopLink(c).isPaired() ? "Pick the PC monitor to stream" : "Pair DS-XIV Desktop first";
    }

    public static String companionStatus(Context c, boolean twoScreens) {
        if (!CompanionConfig.read(c).enabled) {
            return "Off";
        }
        return twoScreens ? "On the second screen" : "Side panel while playing";
    }

    /** the first game controller connected (built in or not), or null */
    public static String controllerName() {
        for (int id : InputDevice.getDeviceIds()) {
            InputDevice d = InputDevice.getDevice(id);
            if (d == null || d.isVirtual()) {
                continue;
            }
            int s = d.getSources();
            if ((s & InputDevice.SOURCE_GAMEPAD) == InputDevice.SOURCE_GAMEPAD
                    || (s & InputDevice.SOURCE_JOYSTICK) == InputDevice.SOURCE_JOYSTICK) {
                return d.getName();
            }
        }
        return null;
    }

    public static int color(String kind) {
        return "good".equals(kind) ? Ui.GOOD_TEXT : "warn".equals(kind) ? Ui.WARN : Ui.MUTED;
    }

    /** Refreshes the tiles' status lines (Play anywhere, controllers). */
    public void refreshTiles() {
        if (anywhereTile != null) {
            String[] s = anywhereStatus(a);
            anywhereTile.set(s[0], color(s[1]));
        }
        if (monitorTile != null) {
            monitorTile.set(monitorStatus(a), Ui.MUTED);
        }
        if (companionTile != null) {
            companionTile.set(companionStatus(a, false), Ui.MUTED);
        }
        if (controllerTile != null) {
            String name = controllerName();
            controllerTile.set(name != null ? name : "None connected · touch controls", name != null ? Ui.GOOD_TEXT : Ui.MUTED);
        }
    }

    // ------------------------------------------------------------------ other PCs

    private void addOthers(Context c, LinearLayout into, int topDp) {
        othersLabel = Ui.label(c, "Other PCs");
        into.addView(othersLabel, Ui.margins(Ui.fillWidth(), c, 4, topDp, 0, 0));
        others = Ui.column(c, 0);
        others.setBackground(Ui.glass(c, 22));
        int op = Ui.dp(c, 6);
        others.setPadding(op, op, op, op);
        into.addView(others, Ui.margins(Ui.fillWidth(), c, 0, 8, 0, 0));
    }

    private View otherRow(Context c, final ComputerDetails pc, boolean last) {
        final LinearLayout r = Ui.row(c, 12);
        r.setPadding(Ui.dp(c, 10), Ui.dp(c, 9), Ui.dp(c, 14), Ui.dp(c, 9));
        r.setBackground(Ui.pressable(c, Color.TRANSPARENT, 18, 0));
        String[] st = describe(pc);
        FrameLayout badge = Ui.badge(c, viaAnywhere(pc) ? Ui.TEAL : pc.state == ComputerDetails.State.ONLINE ? Ui.PURPLE : Ui.GRAY,
                R.drawable.dsx_ic_monitor, 38);
        View dot = Ui.dot(c, dotColor(pc), 10);
        FrameLayout.LayoutParams dlp = new FrameLayout.LayoutParams(Ui.dp(c, 10), Ui.dp(c, 10), Gravity.BOTTOM | Gravity.END);
        dlp.setMargins(0, 0, Ui.dp(c, 2), Ui.dp(c, 2));
        badge.addView(dot, dlp);
        r.addView(badge);
        LinearLayout words = Ui.column(c, 1);
        TextView name = Ui.text(c, pc.name, 15, Ui.INK, true);
        name.setSingleLine(true);
        name.setEllipsize(TextUtils.TruncateAt.END);
        words.addView(name);
        words.addView(Ui.muted(c, st[0], 12));
        r.addView(words, Ui.weight(1));
        if (st[1] != null) {
            r.addView(Ui.text(c, st[1], 13, Ui.FOCUS, true));
        }
        Ui.clickable(r, new Runnable() {
            @Override
            public void run() {
                host.play(pc, r);
            }
        });
        r.setOnLongClickListener(new View.OnLongClickListener() {
            @Override
            public boolean onLongClick(View v) {
                host.menu(pc, r);
                return true;
            }
        });
        if (!last) {
            LinearLayout wrap = Ui.column(c, 0);
            wrap.addView(r, Ui.fillWidth());
            View line = new View(c);
            line.setBackgroundColor(0x00000000);
            wrap.addView(line, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, Math.max(1, Ui.dp(c, 1))));
            return wrap;
        }
        return r;
    }

    private static boolean viaAnywhere(ComputerDetails pc) {
        return pc.activeAddress != null && Anywhere.LOCAL.equals(pc.activeAddress.address);
    }

    private static int dotColor(ComputerDetails pc) {
        if (pc.state != ComputerDetails.State.ONLINE) {
            return Ui.OFF;
        }
        return pc.pairState == PairingManager.PairState.PAIRED ? Ui.GOOD : Ui.WARN;
    }

    /** a PC's status line and its row's action word */
    private static String[] describe(ComputerDetails pc) {
        if (pc.state == ComputerDetails.State.OFFLINE) {
            return new String[]{"Asleep or off", pc.macAddress != null ? "Wake" : null};
        }
        if (pc.state != ComputerDetails.State.ONLINE) {
            return new String[]{"Checking...", null};
        }
        if (pc.pairState != PairingManager.PairState.PAIRED) {
            return new String[]{"Not paired yet", "Pair"};
        }
        if (pc.runningGameId != 0) {
            return new String[]{"Playing now", "Resume"};
        }
        return new String[]{viaAnywhere(pc) ? "Via Play anywhere" : "Online", "Play"};
    }

    // ------------------------------------------------------------------ state

    /** Shows the PCs (as PcView knows them). */
    public void update(List<ComputerDetails> pcs) {
        main = pickMain(pcs);
        renderHero();
        renderOthers(pcs);
        refreshTiles();
    }

    private ComputerDetails pickMain(List<ComputerDetails> pcs) {
        if (pcs.isEmpty()) {
            return null;
        }
        String saved = a.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(KEY_MAIN, null);
        if (saved != null) {
            for (ComputerDetails pc : pcs) {
                if (saved.equals(pc.uuid)) {
                    return pc;
                }
            }
        }
        ComputerDetails best = null;
        int bestScore = -1;
        for (ComputerDetails pc : pcs) {
            int score = (pc.pairState == PairingManager.PairState.PAIRED ? 2 : 0) + (pc.state == ComputerDetails.State.ONLINE ? 1 : 0);
            if (score > bestScore) {
                best = pc;
                bestScore = score;
            }
        }
        return best;
    }

    private void renderHero() {
        Context c = c();
        heroChips.removeAllViews();
        moreButton.setVisibility(main != null ? View.VISIBLE : View.GONE);
        boolean desktop = new DesktopLink(a).isPaired();
        if (main == null) {
            heroLabel.setText("GETTING STARTED");
            heroName.setText("Looking for your PC...");
            heroChips.addView(Ui.chip(c, "Searching your Wi-Fi", ""));
            playButton.setText(desktop ? "Add a PC by its address" : "Pair with DS-XIV Desktop");
            heroCaption.setText("Make sure DS-XIV Desktop is running on the PC, on the same Wi-Fi as this device.");
            return;
        }
        heroLabel.setText("YOUR PC");
        heroName.setText(main.name);
        String game = CompanionConfig.read(a).autoStartApp;
        boolean named = game != null && !game.trim().isEmpty();
        if (main.state == ComputerDetails.State.OFFLINE) {
            heroChips.addView(Ui.chip(c, "Asleep or off", ""));
            playButton.setText(main.macAddress != null ? "Wake the PC" : "PC options");
            heroCaption.setText(main.macAddress != null ? "Sends the PC a wake-up signal (Wake-on-LAN)."
                    : "Turn the PC on, with DS-XIV Desktop running.");
        } else if (main.state != ComputerDetails.State.ONLINE) {
            heroChips.addView(Ui.chip(c, "Checking...", ""));
            playButton.setText("Checking the PC...");
            heroCaption.setText(" ");
        } else if (main.pairState != PairingManager.PairState.PAIRED) {
            heroChips.addView(Ui.chip(c, "Not paired yet", "warn"));
            playButton.setText("Pair with this PC");
            heroCaption.setText("Pairs this device with the PC's stream server.");
        } else {
            heroChips.addView(Ui.chip(c, "Ready", "good"));
            heroChips.addView(Ui.chip(c, viaAnywhere(main) ? "Play anywhere" : "Same network", ""));
            if (main.runningGameId != 0) {
                heroChips.addView(Ui.chip(c, "Game running", ""));
                playButton.setText(named ? "Resume " + game : "Resume the game");
            } else {
                playButton.setText(named ? "Play " + game : "Choose a game");
            }
            heroCaption.setText(desktop ? "DS-XIV Desktop starts it on the PC, then the stream opens."
                    : "Opens the stream from the PC.");
        }
    }

    private void renderOthers(List<ComputerDetails> pcs) {
        Context c = c();
        List<ComputerDetails> rest = new ArrayList<>();
        StringBuilder key = new StringBuilder();
        for (ComputerDetails pc : pcs) {
            if (pc != main) {
                rest.add(pc);
                String[] st = describe(pc);
                key.append(pc.uuid).append(pc.name).append(st[0]).append(st[1]).append('|');
            }
        }
        boolean any = !rest.isEmpty();
        othersLabel.setVisibility(any ? View.VISIBLE : View.GONE);
        others.setVisibility(any ? View.VISIBLE : View.GONE);
        if (key.toString().equals(othersKey)) {
            return; // nothing changed: keep the rows (and any controller focus on them)
        }
        othersKey = key.toString();
        others.removeAllViews();
        for (int i = 0; i < rest.size(); i++) {
            others.addView(otherRow(c, rest.get(i), i == rest.size() - 1), Ui.fillWidth());
        }
    }
}
