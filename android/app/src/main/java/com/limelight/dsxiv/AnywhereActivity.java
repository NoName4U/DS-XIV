package com.limelight.dsxiv;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.ActivityNotFoundException;
import android.content.DialogInterface;
import android.content.Intent;
import android.graphics.Typeface;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.util.TypedValue;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import org.json.JSONArray;
import org.json.JSONObject;

/**
 * Sets up "Play anywhere" (the built-in Tailscale connection), at home, with DS-XIV Desktop paired:
 * 1. turns it on here and in DS-XIV Desktop, 2. the player signs in (on the PC's browser, or here) with the same free Tailscale
 * account on both, 3. the app learns the PC's tailnet address. After that, away from home, streams connect through it by
 * themselves.
 */
public class AnywhereActivity extends Activity {
    private final Handler ui = new Handler(Looper.getMainLooper());
    private TextView state, pcLine, hint;
    private Button main, signHere, signOut, turnOff;
    private boolean visible;
    private boolean polling;
    private long pcAskedAt;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setTitle("Play anywhere");
        float d = getResources().getDisplayMetrics().density;
        int pad = (int) (18 * d);

        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setPadding(pad, pad, pad, pad);
        col.addView(text("Play anywhere", 22, true));
        col.addView(text("Stream from the PC on mobile data or any other Wi-Fi, with no router settings and no VPN app. "
                + "DS-XIV has Tailscale built in: sign in once here and once on the PC, with the same free Tailscale account "
                + "(a Google, Microsoft, Apple or GitHub login works). Set it up at home, with DS-XIV Desktop paired.", 15, false));

        state = text("", 16, true);
        col.addView(state);
        pcLine = text("", 15, false);
        col.addView(pcLine);
        hint = text("", 14, false);
        col.addView(hint);

        main = button("Set up", new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                onMain();
            }
        });
        col.addView(main);
        signHere = button("Sign in on this device instead", new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                openHere(Anywhere.status().optString("authURL", ""));
            }
        });
        col.addView(signHere);
        signOut = button("Sign out of Tailscale", new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                confirm("Sign this device out of Tailscale? Away from home it won't reach the PC until you sign in again.", new Runnable() {
                    @Override
                    public void run() {
                        background(new Runnable() {
                            @Override
                            public void run() {
                                Anywhere.signOut(AnywhereActivity.this);
                            }
                        });
                    }
                });
            }
        });
        col.addView(signOut);
        turnOff = button("Turn off", new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                Anywhere.setEnabled(AnywhereActivity.this, false);
                refresh();
            }
        });
        col.addView(turnOff);

        ScrollView scroll = new ScrollView(this);
        scroll.addView(col);
        setContentView(scroll);
    }

    @Override
    protected void onResume() {
        super.onResume();
        visible = true;
        refresh();
        poll();
    }

    @Override
    protected void onPause() {
        visible = false;
        super.onPause();
    }

    private void poll() {
        if (polling) {
            return;
        }
        polling = true;
        ui.postDelayed(new Runnable() {
            @Override
            public void run() {
                polling = false;
                if (visible) {
                    refresh();
                    poll();
                }
            }
        }, 1500);
    }

    /** Ask DS-XIV Desktop (at home) for the PC's tailnet address, now and then while setting up. */
    private void askPc(final boolean enable) {
        final DesktopLink link = new DesktopLink(this);
        if (!link.isPaired()) {
            return;
        }
        pcAskedAt = System.currentTimeMillis();
        background(new Runnable() {
            @Override
            public void run() {
                for (String host : link.knownHosts()) {
                    if (Anywhere.LOCAL.equals(host) && enable) {
                        continue; // turning it on happens at home
                    }
                    try {
                        JSONObject t = link.tunnel(host, enable);
                        if ("Running".equals(t.optString("state"))) {
                            JSONObject info = link.info(host);
                            JSONObject tn = info.optJSONObject("tunnel");
                            Anywhere.setPc(AnywhereActivity.this, t.optString("ip"), tn == null ? "" : tn.optString("name"),
                                    t.optString("account"));
                        } else if (!t.optString("account").isEmpty()) {
                            Anywhere.setPc(AnywhereActivity.this, null, null, t.optString("account"));
                        }
                        pcState = t;
                        return;
                    } catch (DesktopLink.LinkException ignored) {
                    }
                }
                pcState = null;
            }
        });
    }

    private volatile JSONObject pcState;

    private void onMain() {
        DesktopLink link = new DesktopLink(this);
        if (!Anywhere.libraryAvailable()) {
            Toast.makeText(this, "Play anywhere isn't available on this device.", Toast.LENGTH_LONG).show();
            return;
        }
        if (!Anywhere.isEnabled(this)) {
            if (!link.isPaired()) {
                Toast.makeText(this, "Pair with DS-XIV Desktop first (Settings > DS-XIV companion).", Toast.LENGTH_LONG).show();
                return;
            }
            Anywhere.setEnabled(this, true);
            askPc(true);
            refresh();
            return;
        }
        final String url = Anywhere.status().optString("authURL", "");
        if (url.isEmpty()) {
            askPc(true);
            return;
        }
        // sign in on the PC's browser: easier than typing a password on a handheld
        background(new Runnable() {
            @Override
            public void run() {
                DesktopLink l = new DesktopLink(AnywhereActivity.this);
                String err = "DS-XIV Desktop isn't reachable.";
                for (String host : l.knownHosts()) {
                    if (Anywhere.LOCAL.equals(host)) {
                        continue;
                    }
                    try {
                        l.openSignIn(host, url);
                        err = null;
                        break;
                    } catch (DesktopLink.LinkException e) {
                        err = e.getMessage();
                    }
                }
                final String error = err;
                ui.post(new Runnable() {
                    @Override
                    public void run() {
                        if (error == null) {
                            Toast.makeText(AnywhereActivity.this, "The sign-in page opened on the PC.", Toast.LENGTH_LONG).show();
                        } else {
                            Toast.makeText(AnywhereActivity.this, error + " Signing in here instead.", Toast.LENGTH_LONG).show();
                            openHere(url);
                        }
                    }
                });
            }
        });
    }

    private void openHere(String url) {
        if (url == null || url.isEmpty()) {
            return;
        }
        try {
            startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(url)));
        } catch (ActivityNotFoundException e) {
            Toast.makeText(this, "No browser found. Sign in on the PC instead.", Toast.LENGTH_LONG).show();
        }
    }

    private void refresh() {
        boolean on = Anywhere.isEnabled(this);
        boolean lib = Anywhere.libraryAvailable();
        JSONObject st = on ? Anywhere.status() : new JSONObject();
        String s = st.optString("state", "Stopped");
        String auth = st.optString("authURL", "");

        signHere.setVisibility(View.GONE);
        signOut.setVisibility(View.GONE);
        turnOff.setVisibility(on ? View.VISIBLE : View.GONE);
        main.setVisibility(View.VISIBLE);
        hint.setText("");
        pcLine.setText("");

        if (!lib) {
            state.setText("Not available on this device.");
            main.setVisibility(View.GONE);
            return;
        }
        if (!on) {
            state.setText("Off");
            main.setText("Set up");
            return;
        }
        if (on && System.currentTimeMillis() - pcAskedAt > 5000) {
            askPc(false);
        }
        JSONObject pcSt = pcState;
        String pcAccount = Anywhere.pcAccount(this);

        switch (s) {
            case "NeedsLogin":
                if (auth.isEmpty()) {
                    state.setText("Connecting to Tailscale...");
                    main.setVisibility(View.GONE);
                } else {
                    state.setText("Sign in to Tailscale");
                    main.setText("Sign in on the PC");
                    signHere.setVisibility(View.VISIBLE);
                    hint.setText(pcAccount.isEmpty() ? "Use the same account on the PC and here."
                            : "Use the account the PC is signed in with: " + pcAccount);
                }
                break;
            case "NeedsMachineAuth":
                state.setText("Waiting for this device to be approved in the Tailscale admin console.");
                main.setVisibility(View.GONE);
                break;
            case "Running":
                main.setVisibility(View.GONE);
                signOut.setVisibility(View.VISIBLE);
                String me = st.optString("account", "");
                JSONObject pc = Anywhere.findPc(this, st);
                if (pc == null) {
                    pc = findByPcState(st, pcSt);
                }
                if (pc != null) {
                    Anywhere.setPc(this, pc.optString("ip"), pc.optString("name"), null);
                    boolean online = pc.optBoolean("online");
                    state.setText(online ? "Ready" : "Set up (the PC is offline right now)");
                    pcLine.setText("PC: " + pc.optString("name") + " (" + pc.optString("ip") + ")"
                            + (online ? (pc.optBoolean("direct") ? ", direct connection" : ", through a Tailscale relay") : ""));
                    hint.setText("Away from home, DS-XIV connects through this by itself. Signed in as " + me + ".");
                } else {
                    state.setText("Signed in as " + me + ". Waiting for the PC...");
                    if (pcSt == null) {
                        hint.setText("Turn on Play anywhere in DS-XIV Desktop (or open this screen at home, where it turns on by itself).");
                    } else if (!"Running".equals(pcSt.optString("state"))) {
                        hint.setText("DS-XIV Desktop's Play anywhere: " + pcSt.optString("state")
                                + ". Sign in there (its window has a Sign in button) with the same account.");
                    } else if (!pcSt.optString("account").isEmpty() && !pcSt.optString("account").equalsIgnoreCase(me)) {
                        hint.setText("The PC is signed in as " + pcSt.optString("account") + ", and this device as " + me
                                + ". Sign out here and sign in with the PC's account.");
                    } else {
                        hint.setText("The PC is signed in; it should show up in a moment.");
                    }
                }
                break;
            default:
                String err = st.optString("error", "");
                state.setText("Connecting to Tailscale..." + (err.isEmpty() ? "" : " (" + err + ")"));
                main.setVisibility(View.GONE);
        }
    }

    /** the PC by the address DS-XIV Desktop reported, before it's saved */
    private static JSONObject findByPcState(JSONObject st, JSONObject pcSt) {
        if (pcSt == null || pcSt.optString("ip").isEmpty()) {
            return null;
        }
        JSONArray peers = st.optJSONArray("peers");
        if (peers == null) {
            return null;
        }
        for (int i = 0; i < peers.length(); i++) {
            JSONObject p = peers.optJSONObject(i);
            if (p != null && pcSt.optString("ip").equals(p.optString("ip"))) {
                return p;
            }
        }
        return null;
    }

    private void background(Runnable r) {
        new Thread(r, "DSXIV-anywhere-ui").start();
    }

    private void confirm(String message, final Runnable yes) {
        new AlertDialog.Builder(this)
                .setMessage(message)
                .setPositiveButton(android.R.string.ok, new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface dialog, int which) {
                        yes.run();
                    }
                })
                .setNegativeButton(android.R.string.cancel, null)
                .show();
    }

    private TextView text(String s, int sp, boolean bold) {
        TextView t = new TextView(this);
        t.setText(s);
        t.setTextSize(TypedValue.COMPLEX_UNIT_SP, sp);
        if (bold) {
            t.setTypeface(Typeface.DEFAULT_BOLD);
        }
        int m = (int) (8 * getResources().getDisplayMetrics().density);
        t.setPadding(0, m, 0, m / 2);
        return t;
    }

    private Button button(String label, View.OnClickListener click) {
        Button b = new Button(this);
        b.setText(label);
        b.setOnClickListener(click);
        b.setLayoutParams(new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        return b;
    }
}
