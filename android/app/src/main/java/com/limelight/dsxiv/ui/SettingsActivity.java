package com.limelight.dsxiv.ui;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.preference.PreferenceManager;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowInsets;
import android.widget.CompoundButton;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.Switch;
import android.widget.TextView;

import com.limelight.R;
import com.limelight.dsxiv.AnywhereActivity;
import com.limelight.dsxiv.AppUpdater;
import com.limelight.dsxiv.CompanionConfig;
import com.limelight.dsxiv.DesktopLink;
import com.limelight.dsxiv.DesktopPairActivity;
import com.limelight.dsxiv.DisplaySwap;
import com.limelight.dsxiv.MonitorPicker;
import com.limelight.preferences.PreferenceConfiguration;
import com.limelight.preferences.StreamSettings;

/**
 * DS-XIV's own settings, grouped in cards: DS-XIV, the companion and the stream. Moonlight's full list of settings
 * is still one tap away ("Controls and advanced").
 */
public class SettingsActivity extends Activity {
    private LinearLayout list;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP) {
            getWindow().setStatusBarColor(Ui.BG);
        }
    }

    @Override
    protected void onResume() {
        super.onResume();
        build(); // statuses may have changed in the screens it opens
    }

    private void build() {
        Context c = this;
        ScrollView scroll = new ScrollView(c);
        scroll.setBackgroundColor(Ui.BG);
        scroll.setFitsSystemWindows(true);
        list = Ui.column(c, 0);
        boolean wide = Screens.isTablet(c) || Screens.isLandscape(c);
        int side = Ui.dp(c, wide ? 36 : 20);
        list.setPadding(side, Ui.dp(c, 16), side, Ui.dp(c, 28));

        LinearLayout header = Ui.row(c, 10);
        header.addView(Ui.iconButton(c, R.drawable.dsx_ic_chevron_left, "Back", new Runnable() {
            @Override
            public void run() {
                finish();
            }
        }));
        header.addView(Ui.title(c, "Settings", 28));
        list.addView(header, Ui.fillWidth());

        // ---- DS-XIV
        final DesktopLink link = new DesktopLink(c);
        LinearLayout ds = section(c, "DS-XIV");
        java.util.List<DesktopLink.PairedPc> paired = link.pairedPcs();
        StringBuilder names = new StringBuilder();
        for (DesktopLink.PairedPc p : paired) {
            names.append(names.length() == 0 ? "" : ", ").append(p.name);
        }
        item(c, ds, "DS-XIV Desktop", paired.isEmpty() ? "Not paired · pair with the 6-digit code"
                        : "Paired with " + names + " · pair another PC or unpair",
                paired.isEmpty() ? Ui.WARN : Ui.GOOD_TEXT, "Manage", new Runnable() {
                    @Override
                    public void run() {
                        startActivity(new Intent(SettingsActivity.this, DesktopPairActivity.class));
                    }
                });
        String[] any = HomeScreen.anywhereStatus(c);
        item(c, ds, "Play anywhere", any[0], HomeScreen.color(any[1]), "Open", new Runnable() {
            @Override
            public void run() {
                startActivity(new Intent(SettingsActivity.this, AnywhereActivity.class));
            }
        });
        item(c, ds, "PC monitor", "Which of the PC's monitors to stream", Ui.MUTED, "Pick", new Runnable() {
            @Override
            public void run() {
                MonitorPicker.showFromSettings(SettingsActivity.this);
            }
        });
        final SharedPreferences prefs = PreferenceManager.getDefaultSharedPreferences(c);
        String auto = CompanionConfig.read(c).autoStartApp;
        toggle(c, ds, "Start FFXIV by itself", "When you open the PC, " + CompanionConfig.DEFAULT_AUTOSTART_APP + " starts",
                !TextUtils.isEmpty(auto), new CompoundButton.OnCheckedChangeListener() {
                    @Override
                    public void onCheckedChanged(CompoundButton b, boolean on) {
                        prefs.edit().putString(CompanionConfig.KEY_AUTOSTART_APP, on ? CompanionConfig.DEFAULT_AUTOSTART_APP : "").apply();
                    }
                });
        end(ds);

        // ---- the companion
        LinearLayout comp = section(c, "Companion");
        toggle(c, comp, "Show the companion", "On the second screen, or a side panel on one screen",
                CompanionConfig.read(c).enabled, new CompoundButton.OnCheckedChangeListener() {
                    @Override
                    public void onCheckedChanged(CompoundButton b, boolean on) {
                        prefs.edit().putBoolean(CompanionConfig.KEY_ENABLED, on).apply();
                    }
                });
        if (Screens.secondDisplay(this) != null) {
            toggle(c, comp, "Game on the second screen", "Same as the Swap button while playing",
                    DisplaySwap.gameOnSecondary(c), new CompoundButton.OnCheckedChangeListener() {
                        @Override
                        public void onCheckedChanged(CompoundButton b, boolean on) {
                            prefs.edit().putBoolean(DisplaySwap.KEY_GAME_ON_SECONDARY, on).apply();
                        }
                    });
        }
        end(comp);

        // ---- the stream
        LinearLayout stream = section(c, "Stream");
        PreferenceConfiguration pc = PreferenceConfiguration.readPreferences(c);
        Runnable moonlight = new Runnable() {
            @Override
            public void run() {
                startActivity(new Intent(SettingsActivity.this, StreamSettings.class));
            }
        };
        item(c, stream, "Quality", pc.height + "p · " + pc.fps + " fps · " + Math.round(pc.bitrate / 1000f) + " Mbps",
                Ui.MUTED, "Change", moonlight);
        item(c, stream, "Controls and advanced", "Every stream setting: controller, touch, audio, video", Ui.MUTED, "Open", moonlight);
        end(stream);

        // ---- about
        LinearLayout about = section(c, "About");
        item(c, about, "DS-XIV " + AppUpdater.installedVersion(c), "Check for a newer version on GitHub", Ui.MUTED, "Check",
                new Runnable() {
                    @Override
                    public void run() {
                        AppUpdater.check(SettingsActivity.this, true);
                    }
                });
        item(c, about, "Setup guide", "How to set up the PC and this device", Ui.MUTED, "Open", new Runnable() {
            @Override
            public void run() {
                try {
                    startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse("https://github.com/NoName4U/DS-XIV#readme")));
                } catch (RuntimeException ignored) {
                }
            }
        });
        end(about);

        scroll.addView(list, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        if (wide) {
            // keep lines readable on a wide screen
            FrameLayout center = new FrameLayout(c);
            center.setBackgroundColor(Ui.BG);
            FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(Math.min(Ui.dp(c, 720), getResources().getDisplayMetrics().widthPixels),
                    ViewGroup.LayoutParams.MATCH_PARENT, Gravity.CENTER_HORIZONTAL);
            center.addView(scroll, lp);
            setContentView(center);
        } else {
            setContentView(scroll);
        }
    }

    private LinearLayout section(Context c, String name) {
        list.addView(Ui.label(c, name), Ui.margins(Ui.fillWidth(), c, 4, 22, 0, 8));
        LinearLayout card = Ui.column(c, 0);
        card.setBackground(Ui.rounded(c, Ui.CARD, 16, Ui.EDGE));
        list.addView(card, Ui.fillWidth());
        return card;
    }

    /** removes the divider after a card's last row */
    private static void end(LinearLayout card) {
        int n = card.getChildCount();
        if (n > 0) {
            card.removeViewAt(n - 1);
        }
    }

    private static void divider(Context c, LinearLayout card) {
        View line = new View(c);
        line.setBackgroundColor(Ui.EDGE);
        card.addView(line, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, Math.max(1, Ui.dp(c, 1))));
    }

    private static LinearLayout rowShell(Context c, String title, String sub, int subColor) {
        LinearLayout r = Ui.row(c, 12);
        r.setPadding(Ui.dp(c, 16), Ui.dp(c, 13), Ui.dp(c, 16), Ui.dp(c, 13));
        r.setMinimumHeight(Ui.dp(c, 56));
        LinearLayout words = Ui.column(c, 2);
        words.addView(Ui.text(c, title, 15, Ui.INK, true));
        if (sub != null) {
            words.addView(Ui.text(c, sub, 12, subColor, false));
        }
        r.addView(words, Ui.weight(1));
        return r;
    }

    private static void item(Context c, LinearLayout card, String title, String sub, int subColor, String action, Runnable click) {
        LinearLayout r = rowShell(c, title, sub, subColor);
        r.addView(Ui.text(c, action, 13, Ui.MUTED, false));
        r.addView(Ui.icon(c, R.drawable.dsx_ic_chevron, Ui.MUTED, 16));
        r.setBackground(Ui.pressable(c, android.graphics.Color.TRANSPARENT, 16, 0));
        Ui.clickable(r, click);
        card.addView(r, Ui.fillWidth());
        divider(c, card);
    }

    private static void toggle(Context c, LinearLayout card, String title, String sub, boolean on,
                               CompoundButton.OnCheckedChangeListener changed) {
        LinearLayout r = rowShell(c, title, sub, Ui.MUTED);
        final Switch sw = new Switch(c);
        sw.setChecked(on);
        sw.setOnCheckedChangeListener(changed);
        sw.setContentDescription(title);
        r.addView(sw, Ui.wrap());
        r.setBackground(Ui.pressable(c, android.graphics.Color.TRANSPARENT, 16, 0));
        Ui.clickable(r, new Runnable() {
            @Override
            public void run() {
                sw.toggle();
            }
        });
        sw.setFocusable(false); // the row takes the controller's focus and toggles it
        card.addView(r, Ui.fillWidth());
        divider(c, card);
    }
}
