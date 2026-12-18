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
 * DS-XIV's settings, grouped in cards: PCs, video and audio, controls, the companion and the app. Each "Change" opens
 * only its part of Moonlight's settings (StreamSettings pages); "Every setting" opens all of them.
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
        Ui.paintBackground(scroll);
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

        // ---- PCs: pairing, away from home, which monitor, starting FFXIV
        final DesktopLink link = new DesktopLink(c);
        LinearLayout pcs = section(c, "PCs");
        java.util.List<DesktopLink.PairedPc> paired = link.pairedPcs();
        StringBuilder names = new StringBuilder();
        for (DesktopLink.PairedPc p : paired) {
            names.append(names.length() == 0 ? "" : ", ").append(p.name);
        }
        item(c, pcs, "Paired PCs", paired.isEmpty() ? "Not paired · pair with the 6-digit code DS-XIV Desktop shows"
                        : names + " · pair another PC or unpair",
                paired.isEmpty() ? Ui.WARN : Ui.GOOD_TEXT, "Manage", new Runnable() {
                    @Override
                    public void run() {
                        startActivity(new Intent(SettingsActivity.this, DesktopPairActivity.class));
                    }
                });
        String[] any = HomeScreen.anywhereStatus(c);
        item(c, pcs, "Play anywhere", any[0], HomeScreen.color(any[1]), "Open", new Runnable() {
            @Override
            public void run() {
                startActivity(new Intent(SettingsActivity.this, AnywhereActivity.class));
            }
        });
        item(c, pcs, "PC monitor", "Which of the PC's monitors to stream", Ui.MUTED, "Pick", new Runnable() {
            @Override
            public void run() {
                MonitorPicker.showFromSettings(SettingsActivity.this);
            }
        });
        final SharedPreferences prefs = PreferenceManager.getDefaultSharedPreferences(c);
        String auto = CompanionConfig.read(c).autoStartApp;
        toggle(c, pcs, "Start FFXIV by itself", "When you open the PC, " + CompanionConfig.DEFAULT_AUTOSTART_APP + " starts",
                !TextUtils.isEmpty(auto), new CompoundButton.OnCheckedChangeListener() {
                    @Override
                    public void onCheckedChanged(CompoundButton b, boolean on) {
                        prefs.edit().putString(CompanionConfig.KEY_AUTOSTART_APP, on ? CompanionConfig.DEFAULT_AUTOSTART_APP : "").apply();
                    }
                });
        end(pcs);

        // ---- video and audio
        LinearLayout av = section(c, "Video and audio");
        PreferenceConfiguration pc = PreferenceConfiguration.readPreferences(c);
        String codec = pc.videoFormat == PreferenceConfiguration.FormatOption.FORCE_H264 ? "H.264"
                : pc.videoFormat == PreferenceConfiguration.FormatOption.FORCE_HEVC ? "HEVC"
                : pc.videoFormat == PreferenceConfiguration.FormatOption.FORCE_AV1 ? "AV1" : "codec auto";
        item(c, av, "Video", pc.height + "p · " + pc.fps + " fps · " + Math.round(pc.bitrate / 1000f) + " Mbps · " + codec,
                Ui.MUTED, "Change", page(StreamSettings.PAGE_VIDEO));
        item(c, av, "Audio", "Speakers, and whether the PC plays sound too", Ui.MUTED, "Change", page(StreamSettings.PAGE_AUDIO));
        end(av);

        // ---- controls
        LinearLayout controls = section(c, "Controls");
        item(c, controls, "Controller", "Deadzone, button layout, rumble, motion", Ui.MUTED, "Change", page(StreamSettings.PAGE_CONTROLLER));
        item(c, controls, "Touch and mouse", "Touchscreen as a trackpad, on-screen controls", Ui.MUTED, "Change", page(StreamSettings.PAGE_TOUCH));
        end(controls);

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
        item(c, comp, "Connection", "The XIV Duo plugin's address and port (empty: the PC you stream from)", Ui.MUTED, "Change",
                page(StreamSettings.PAGE_COMPANION));
        end(comp);

        // ---- the app itself
        LinearLayout app = section(c, "App");
        item(c, app, "Updates", "This is DS-XIV " + AppUpdater.installedVersion(c) + " · check GitHub for a newer one", Ui.MUTED, "Check",
                new Runnable() {
                    @Override
                    public void run() {
                        AppUpdater.check(SettingsActivity.this, true);
                    }
                });
        toggle(c, app, "OLED black", "True black screens and cards: saves power on OLED screens",
                Ui.THEME_OLED.equals(Ui.theme(c)), new CompoundButton.OnCheckedChangeListener() {
                    @Override
                    public void onCheckedChanged(CompoundButton b, boolean on) {
                        Ui.setTheme(SettingsActivity.this, on ? Ui.THEME_OLED : Ui.THEME_DARK);
                        list.post(new Runnable() {
                            @Override
                            public void run() {
                                build();
                            }
                        });
                    }
                });
        item(c, app, "Language and display", "Language, picture-in-picture, warnings", Ui.MUTED, "Change", page(StreamSettings.PAGE_APP));
        item(c, app, "Setup guide", "How to set up the PC and this device", Ui.MUTED, "Open", new Runnable() {
            @Override
            public void run() {
                try {
                    startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse("https://github.com/NoName4U/DS-XIV#readme")));
                } catch (RuntimeException ignored) {
                }
            }
        });
        item(c, app, "Every setting", "All of the above in one list", Ui.MUTED, "Open", page(null));
        final String problems = com.limelight.dsxiv.CrashLog.read(c);
        if (problems != null) {
            item(c, app, "Last problem report", "DS-XIV closed on an error, or the companion page crashed. Send this to help fix it",
                    Ui.WARN, "Share", new Runnable() {
                        @Override
                        public void run() {
                            Intent send = new Intent(Intent.ACTION_SEND);
                            send.setType("text/plain");
                            send.putExtra(Intent.EXTRA_SUBJECT, "DS-XIV problem report");
                            send.putExtra(Intent.EXTRA_TEXT, problems);
                            try {
                                startActivity(Intent.createChooser(send, "Share the problem report"));
                            } catch (RuntimeException ignored) {
                            }
                        }
                    });
            item(c, app, "Clear the problem report", "Once it's been sent", Ui.MUTED, "Clear", new Runnable() {
                @Override
                public void run() {
                    com.limelight.dsxiv.CrashLog.clear(SettingsActivity.this);
                    build();
                }
            });
        }
        end(app);

        scroll.addView(list, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        if (wide) {
            // keep lines readable on a wide screen
            FrameLayout center = new FrameLayout(c);
            Ui.paintBackground(center);
            scroll.setBackground(null);
            FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(Math.min(Ui.dp(c, 720), getResources().getDisplayMetrics().widthPixels),
                    ViewGroup.LayoutParams.MATCH_PARENT, Gravity.CENTER_HORIZONTAL);
            center.addView(scroll, lp);
            setContentView(center);
        } else {
            setContentView(scroll);
        }
    }

    /** opens one page of the stream settings (null: all of them) */
    private Runnable page(final String which) {
        return new Runnable() {
            @Override
            public void run() {
                Intent i = new Intent(SettingsActivity.this, StreamSettings.class);
                if (which != null) {
                    i.putExtra(StreamSettings.EXTRA_PAGE, which);
                }
                startActivity(i);
            }
        };
    }

    private LinearLayout section(Context c, String name) {
        list.addView(Ui.label(c, name), Ui.margins(Ui.fillWidth(), c, 4, 22, 0, 8));
        LinearLayout card = Ui.column(c, 0);
        card.setBackground(Ui.glass(c, 20));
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
        line.setBackgroundColor(Ui.GLASS_EDGE);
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
