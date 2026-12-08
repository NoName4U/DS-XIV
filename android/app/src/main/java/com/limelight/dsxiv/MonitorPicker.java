package com.limelight.dsxiv;

import android.app.Activity;
import android.app.ActivityOptions;
import android.app.AlertDialog;
import android.content.Context;
import android.content.DialogInterface;
import android.content.Intent;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.widget.Toast;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;

/**
 * Picks which of the PC's monitors the stream shows, from the handheld. DS-XIV Desktop restarts its stream server
 * with the new monitor (it only reads that setting at start), so a stream in progress ends and is opened again
 * once the PC answers that it's ready.
 */
public final class MonitorPicker {
    private MonitorPicker() {
    }

    /** One monitor in the list. */
    static final class Monitor {
        String id, label, name;
    }

    /** During a stream: shows the list; picking another monitor ends this stream, switches, and reconnects. */
    public static void showInStream(final Activity game, final String host) {
        load(game, host, new Loaded() {
            @Override
            public void ready(List<Monitor> list, int current) {
                pick(game, list, current, new Picked() {
                    @Override
                    public void picked(Monitor m) {
                        switchInStream(game, host, m.id, m.name);
                    }
                });
            }
        });
    }

    /** Outside a stream (Settings): shows the list and switches. */
    public static void showFromSettings(final Activity a) {
        final DesktopLink link = new DesktopLink(a);
        if (!link.isPaired()) {
            Toast.makeText(a, "Pair with DS-XIV Desktop first.", Toast.LENGTH_LONG).show();
            return;
        }
        final List<String> hosts = link.knownHosts();
        if (hosts.isEmpty()) {
            Toast.makeText(a, "Pair with DS-XIV Desktop again so DS-XIV knows where the PC is.", Toast.LENGTH_LONG).show();
            return;
        }
        Toast.makeText(a, "Asking the PC for its monitors...", Toast.LENGTH_SHORT).show();
        new Thread(new Runnable() {
            @Override
            public void run() {
                String reached = null;
                for (String h : hosts) {
                    try {
                        link.displays(h);
                        reached = h;
                        break;
                    } catch (DesktopLink.LinkException ignored) {
                    }
                }
                final String host = reached;
                a.runOnUiThread(new Runnable() {
                    @Override
                    public void run() {
                        if (host == null) {
                            Toast.makeText(a, "Couldn't reach DS-XIV Desktop. Is the PC on and DS-XIV Desktop running?",
                                    Toast.LENGTH_LONG).show();
                            return;
                        }
                        load(a, host, new Loaded() {
                            @Override
                            public void ready(List<Monitor> list, int current) {
                                pick(a, list, current, new Picked() {
                                    @Override
                                    public void picked(final Monitor m) {
                                        final AlertDialog wait = new AlertDialog.Builder(a)
                                                .setMessage("Switching to " + m.name + "...")
                                                .setCancelable(false)
                                                .show();
                                        new Thread(new Runnable() {
                                            @Override
                                            public void run() {
                                                String err = null;
                                                try {
                                                    link.setDisplay(host, m.id);
                                                } catch (DesktopLink.LinkException e) {
                                                    err = e.getMessage();
                                                }
                                                final String error = err;
                                                a.runOnUiThread(new Runnable() {
                                                    @Override
                                                    public void run() {
                                                        try {
                                                            wait.dismiss();
                                                        } catch (RuntimeException ignored) {
                                                        }
                                                        Toast.makeText(a, error == null ? "The stream now shows " + m.name + "."
                                                                : "Couldn't switch: " + error, Toast.LENGTH_LONG).show();
                                                    }
                                                });
                                            }
                                        }, "DSXIV-monitor").start();
                                    }
                                });
                            }
                        });
                    }
                });
            }
        }, "DSXIV-monitors").start();
    }

    /**
     * Ends this stream, has the PC switch to [id], then opens the stream again on the same screen of the handheld.
     * Reconnects even if the switch failed, so the player is never left without a stream.
     */
    public static void switchInStream(final Activity game, final String host, final String id, final String name) {
        final Context app = game.getApplicationContext();
        final Intent intent = new Intent(game.getIntent());
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        final Bundle opts = launchOn(game);
        final DesktopLink link = new DesktopLink(game);
        final long since = android.os.SystemClock.elapsedRealtime();
        Toast.makeText(app, "Switching the stream to " + name + "...", Toast.LENGTH_LONG).show();
        game.finish();
        new Thread(new Runnable() {
            @Override
            public void run() {
                // 1. the old stream must be fully shut down before the PC restarts its stream server
                boolean stopped = com.limelight.Game.dsxivWaitForStreamStopped(since, 15000);
                String err = null;
                if (!stopped) {
                    err = "the old stream didn't finish closing";
                } else {
                    // 2. the PC switches and answers once its stream server is ready again
                    try {
                        link.setDisplay(host, id);
                    } catch (DesktopLink.LinkException e) {
                        err = e.getMessage();
                    }
                }
                final String error = err;
                final boolean reconnect = stopped;
                new Handler(Looper.getMainLooper()).postDelayed(new Runnable() {
                    @Override
                    public void run() {
                        if (!reconnect) {
                            Toast.makeText(app, "Couldn't switch: " + error + ". Close DS-XIV completely and open it again.",
                                    Toast.LENGTH_LONG).show();
                            return;
                        }
                        if (error != null) {
                            Toast.makeText(app, "Couldn't switch: " + error, Toast.LENGTH_LONG).show();
                        }
                        // 3. the stream again, on the same screen of the handheld
                        try {
                            app.startActivity(intent, opts);
                        } catch (RuntimeException e) {
                            app.startActivity(intent);
                        }
                    }
                }, 500);
            }
        }, "DSXIV-monitor").start();
    }

    private static Bundle launchOn(Activity game) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) {
            return null;
        }
        ActivityOptions o = ActivityOptions.makeBasic();
        o.setLaunchDisplayId(DisplaySwap.currentDisplay(game));
        return o.toBundle();
    }

    private interface Loaded {
        void ready(List<Monitor> list, int current);
    }

    private interface Picked {
        void picked(Monitor m);
    }

    /** Fetches the list in the background, then calls back on the UI thread (or says why it couldn't). */
    private static void load(final Activity a, final String host, final Loaded done) {
        final DesktopLink link = new DesktopLink(a);
        new Thread(new Runnable() {
            @Override
            public void run() {
                List<Monitor> list = new ArrayList<Monitor>();
                int current = -1;
                String err = null;
                try {
                    JSONObject o = link.displays(host);
                    String streamed = o.optString("streamed", "");
                    String selected = o.optString("selected", "");
                    JSONArray ds = o.optJSONArray("displays");
                    for (int i = 0; ds != null && i < ds.length(); i++) {
                        JSONObject d = ds.getJSONObject(i);
                        Monitor m = new Monitor();
                        m.id = d.optString("id");
                        m.name = d.optString("name", "Monitor");
                        String friendly = d.optString("friendly", "");
                        m.label = m.name + (friendly.isEmpty() ? "" : ": " + friendly)
                                + (d.optBoolean("primary") ? " (main)" : "")
                                + (d.optBoolean("game") ? "  ← FFXIV is here" : "");
                        if (m.id.equalsIgnoreCase(streamed.isEmpty() ? selected : streamed)) {
                            current = list.size();
                        }
                        list.add(m);
                    }
                } catch (Exception e) {
                    err = e.getMessage();
                }
                final List<Monitor> result = list;
                final int cur = current;
                final String error = err;
                a.runOnUiThread(new Runnable() {
                    @Override
                    public void run() {
                        if (a.isFinishing()) {
                            return;
                        }
                        if (error != null) {
                            Toast.makeText(a, "Couldn't get the PC's monitors: " + error, Toast.LENGTH_LONG).show();
                        } else if (result.isEmpty()) {
                            Toast.makeText(a, "DS-XIV Desktop hasn't listed the monitors yet. Try again in a few seconds.",
                                    Toast.LENGTH_LONG).show();
                        } else {
                            done.ready(result, cur);
                        }
                    }
                });
            }
        }, "DSXIV-monitors").start();
    }

    private static void pick(Activity a, final List<Monitor> list, final int current, final Picked picked) {
        String[] labels = new String[list.size()];
        for (int i = 0; i < labels.length; i++) {
            labels[i] = list.get(i).label;
        }
        new AlertDialog.Builder(a)
                .setTitle("Stream which PC monitor?")
                .setSingleChoiceItems(labels, current, new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface d, int which) {
                        d.dismiss();
                        if (which != current) {
                            picked.picked(list.get(which));
                        }
                    }
                })
                .setNegativeButton(android.R.string.cancel, null)
                .show();
    }
}
