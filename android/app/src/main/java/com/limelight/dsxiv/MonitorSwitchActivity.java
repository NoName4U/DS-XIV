package com.limelight.dsxiv;

import android.app.Activity;
import android.app.ActivityOptions;
import android.content.Intent;
import android.graphics.Color;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.WindowManager;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.TextView;

import org.json.JSONObject;

/**
 * The screen shown while the stream switches to another PC monitor, on the screen the stream was on:
 * 1. waits for the old stream to close; 2. asks DS-XIV Desktop to switch (it restarts its stream server);
 * 3. waits until the PC says the stream server is ready; 4. opens the stream again.
 * Shows each step and the time so far; Cancel goes back to the app list.
 */
public class MonitorSwitchActivity extends Activity {
    public static final String EXTRA_STREAM = "dsxiv.stream";
    public static final String EXTRA_HOST = "dsxiv.host";
    public static final String EXTRA_ID = "dsxiv.id";
    public static final String EXTRA_NAME = "dsxiv.name";
    public static final String EXTRA_SINCE = "dsxiv.since";

    /** how long to wait for the PC's stream server, all told */
    private static final long READY_TIMEOUT_MS = 150000;

    private final Handler main = new Handler(Looper.getMainLooper());
    private TextView step, timer;
    private Button retry;
    private long started;
    private volatile boolean cancelled;
    private Intent stream;
    private String host, id, name;
    private long since;

    private static final String PREFS = "dsxiv_ui";
    private static final String KEY_LAST = "monitorSwitchSeconds";
    private String usual;

    private final Runnable tick = new Runnable() {
        @Override
        public void run() {
            timer.setText(((SystemClock.elapsedRealtime() - started) / 1000) + " s" + usual);
            main.postDelayed(this, 1000);
        }
    };

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        stream = getIntent().getParcelableExtra(EXTRA_STREAM);
        host = getIntent().getStringExtra(EXTRA_HOST);
        id = getIntent().getStringExtra(EXTRA_ID);
        name = getIntent().getStringExtra(EXTRA_NAME);
        since = getIntent().getLongExtra(EXTRA_SINCE, SystemClock.elapsedRealtime());
        // how long it takes: the last switch on this device, else what it took in testing (about 20 s)
        int last = getSharedPreferences(PREFS, MODE_PRIVATE).getInt(KEY_LAST, 0);
        usual = last > 0 ? "   (last time: " + last + " s)" : "   (usually about 20 s)";
        buildUi();
        started = SystemClock.elapsedRealtime();
        main.post(tick);
        run();
    }

    private void buildUi() {
        float d = getResources().getDisplayMetrics().density;
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setGravity(Gravity.CENTER);
        box.setBackgroundColor(Color.BLACK);
        int pad = (int) (24 * d);
        box.setPadding(pad, pad, pad, pad);

        TextView title = new TextView(this);
        title.setText("Switching the stream to " + (name == null ? "another monitor" : name));
        title.setTextColor(Color.WHITE);
        title.setTextSize(TypedValue.COMPLEX_UNIT_SP, 20);
        title.setGravity(Gravity.CENTER);
        box.addView(title);

        ProgressBar spin = new ProgressBar(this);
        LinearLayout.LayoutParams sp = new LinearLayout.LayoutParams((int) (48 * d), (int) (48 * d));
        sp.topMargin = (int) (20 * d);
        sp.bottomMargin = (int) (16 * d);
        box.addView(spin, sp);

        step = new TextView(this);
        step.setTextColor(0xFFB8C4D6);
        step.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15);
        step.setGravity(Gravity.CENTER);
        box.addView(step);

        timer = new TextView(this);
        timer.setTextColor(0xFF8D99AE);
        timer.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
        timer.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams tp = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        tp.topMargin = (int) (6 * d);
        box.addView(timer, tp);

        LinearLayout buttons = new LinearLayout(this);
        buttons.setOrientation(LinearLayout.HORIZONTAL);
        buttons.setGravity(Gravity.CENTER);
        retry = new Button(this);
        retry.setText("Connect now");
        retry.setVisibility(View.GONE);
        retry.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                openStream();
            }
        });
        Button cancel = new Button(this);
        cancel.setText(android.R.string.cancel);
        cancel.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                cancelled = true;
                finish();
            }
        });
        buttons.addView(retry);
        buttons.addView(cancel);
        LinearLayout.LayoutParams bp = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        bp.topMargin = (int) (24 * d);
        box.addView(buttons, bp);
        setContentView(box);
    }

    private void say(final String s) {
        main.post(new Runnable() {
            @Override
            public void run() {
                step.setText(s);
            }
        });
    }

    private void run() {
        final DesktopLink link = new DesktopLink(this);
        new Thread(new Runnable() {
            @Override
            public void run() {
                // 1. the old stream has to be fully closed before the PC restarts its stream server
                say("Closing the stream...");
                if (!com.limelight.Game.dsxivWaitForStreamStopped(since, 15000)) {
                    fail("The old stream didn't finish closing. Close DS-XIV completely and open it again.", false);
                    return;
                }
                if (cancelled) {
                    return;
                }
                // 2. the PC switches; it answers once its stream server is back (or after its own wait)
                say("The PC is switching monitors and restarting its stream server...");
                try {
                    link.setDisplay(host, id);
                } catch (DesktopLink.LinkException e) {
                    // keep waiting below: the switch may still finish
                    say("The PC is still restarting its stream server... (" + e.getMessage() + ")");
                }
                // 3. until the PC says the stream server takes connections
                long end = SystemClock.elapsedRealtime() + READY_TIMEOUT_MS;
                boolean ready = false;
                while (!cancelled && SystemClock.elapsedRealtime() < end) {
                    try {
                        JSONObject st = link.status(host);
                        if (st.optBoolean("streamReady", false)) {
                            ready = true;
                            break;
                        }
                        say("Waiting for the PC's stream server to be ready...");
                    } catch (DesktopLink.LinkException e) {
                        say("Waiting for DS-XIV Desktop... (" + e.getMessage() + ")");
                    }
                    SystemClock.sleep(1000);
                }
                if (cancelled) {
                    return;
                }
                if (!ready) {
                    fail("The PC's stream server isn't ready yet. Try Connect now in a moment.", true);
                    return;
                }
                // 4. a moment for it to settle, then the stream again
                say("Reconnecting...");
                SystemClock.sleep(1000);
                main.post(new Runnable() {
                    @Override
                    public void run() {
                        if (!cancelled) {
                            openStream();
                        }
                    }
                });
            }
        }, "DSXIV-monitor-switch").start();
    }

    private void fail(final String msg, final boolean canRetry) {
        main.post(new Runnable() {
            @Override
            public void run() {
                step.setText(msg);
                retry.setVisibility(canRetry ? View.VISIBLE : View.GONE);
            }
        });
    }

    private void openStream() {
        int took = (int) ((SystemClock.elapsedRealtime() - started) / 1000);
        if (took > 3) {
            getSharedPreferences(PREFS, MODE_PRIVATE).edit().putInt(KEY_LAST, took).apply();
        }
        if (stream == null || isFinishing()) {
            finish();
            return;
        }
        Intent i = new Intent(stream);
        i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                ActivityOptions o = ActivityOptions.makeBasic();
                o.setLaunchDisplayId(DisplaySwap.currentDisplay(this));
                startActivity(i, o.toBundle());
            } else {
                startActivity(i);
            }
        } catch (RuntimeException e) {
            startActivity(i);
        }
        finish();
    }

    @Override
    protected void onDestroy() {
        main.removeCallbacks(tick);
        super.onDestroy();
    }
}
