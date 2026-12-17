package com.limelight.dsxiv;

import android.app.Activity;
import android.app.Service;
import android.content.ComponentName;
import android.content.Intent;
import android.content.ServiceConnection;
import android.graphics.Color;
import android.os.Bundle;
import android.os.IBinder;
import android.text.InputFilter;
import android.text.InputType;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.RadioButton;
import android.widget.RadioGroup;
import android.widget.ScrollView;
import android.widget.TextView;

import com.limelight.binding.PlatformBinding;
import com.limelight.computers.ComputerManagerService;
import com.limelight.nvstream.http.ComputerDetails;
import com.limelight.nvstream.http.NvHTTP;
import com.limelight.nvstream.http.PairingManager;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.List;

/**
 * Pairs with DS-XIV Desktop in one go: finds the PC on the home network, sends the 6-digit code DS-XIV Desktop shows, adds the
 * PC's streaming server to the app, and runs the stream pairing (DS-XIV Desktop types its PIN into Sunshine, so nobody has to).
 */
public class DesktopPairActivity extends Activity {
    private ComputerManagerService.ComputerManagerBinder managerBinder;
    private RadioGroup foundGroup;
    private TextView searchStatus;
    private EditText addressField;
    private EditText codeField;
    private Button pairButton;
    private TextView status;
    private boolean busy;

    /** "Pair through Play anywhere": for networks that keep devices apart (hotels, work, school) or different networks */
    private static final String TAILNET = "tailnet:";
    private TextView anywhereStatus;
    private Button anywhereButton, anywhereSignIn;
    private boolean anywhereMode, anywherePolling, destroyed;
    private String anywhereKey = "", anywhereAuthUrl = "";
    private final android.os.Handler ui = new android.os.Handler(android.os.Looper.getMainLooper());

    private final ServiceConnection serviceConnection = new ServiceConnection() {
        @Override
        public void onServiceConnected(ComponentName name, IBinder binder) {
            managerBinder = (ComputerManagerService.ComputerManagerBinder) binder;
        }

        @Override
        public void onServiceDisconnected(ComponentName name) {
            managerBinder = null;
        }
    };

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setTitle("Pair with DS-XIV Desktop");
        float d = getResources().getDisplayMetrics().density;
        int pad = (int) (18 * d);

        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setPadding(pad, pad, pad, pad);

        col.addView(text("Pair with DS-XIV Desktop", 22, true));
        col.addView(text("On the PC, open DS-XIV Desktop (it runs in the tray). It shows a 6-digit code. "
                + "Pair while the handheld is on the same Wi-Fi as the PC (or through Play anywhere, below); after that it also "
                + "works away from home.", 15, false));

        col.addView(text("Your PC", 17, true));
        searchStatus = text("Looking for DS-XIV Desktop on this network...", 14, false);
        col.addView(searchStatus);
        foundGroup = new RadioGroup(this);
        col.addView(foundGroup);
        Button search = new Button(this);
        search.setText("Search again");
        search.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                search();
            }
        });
        col.addView(search, wrap());
        addressField = new EditText(this);
        addressField.setHint("Or type the PC's address (shown in DS-XIV Desktop)");
        addressField.setSingleLine(true);
        addressField.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_URI);
        col.addView(addressField);

        col.addView(text("Not on the same network?", 17, true));
        col.addView(text("Hotel, work and school Wi-Fi often keep devices from seeing each other. Pair through Play anywhere "
                + "instead: on the PC, open DS-XIV Desktop's Play anywhere page and sign in to Tailscale there, then sign in here "
                + "with the same account. The PC shows up below.", 14, false));
        anywhereButton = new Button(this);
        anywhereButton.setText("Pair through Play anywhere");
        anywhereButton.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                startAnywhere();
            }
        });
        col.addView(anywhereButton, wrap());
        anywhereStatus = text("", 14, false);
        anywhereStatus.setVisibility(View.GONE);
        col.addView(anywhereStatus);
        anywhereSignIn = new Button(this);
        anywhereSignIn.setText("Sign in to Tailscale");
        anywhereSignIn.setVisibility(View.GONE);
        anywhereSignIn.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                if (!anywhereAuthUrl.isEmpty()) {
                    try {
                        startActivity(new Intent(Intent.ACTION_VIEW, android.net.Uri.parse(anywhereAuthUrl)));
                    } catch (android.content.ActivityNotFoundException e) {
                        anywhereStatus.setText("No browser found to sign in with.");
                    }
                }
            }
        });
        col.addView(anywhereSignIn, wrap());

        col.addView(text("Code", 17, true));
        codeField = new EditText(this);
        codeField.setHint("123456");
        codeField.setInputType(InputType.TYPE_CLASS_NUMBER);
        codeField.setFilters(new InputFilter[]{new InputFilter.LengthFilter(7)});
        codeField.setTextSize(TypedValue.COMPLEX_UNIT_SP, 26);
        codeField.setGravity(Gravity.CENTER_HORIZONTAL);
        col.addView(codeField);

        pairButton = new Button(this);
        pairButton.setText("Pair");
        pairButton.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                pair();
            }
        });
        col.addView(pairButton);

        status = text("", 15, false);
        col.addView(status);

        pairedList = new LinearLayout(this);
        pairedList.setOrientation(LinearLayout.VERTICAL);
        col.addView(pairedList);
        showPaired();

        ScrollView scroll = new ScrollView(this);
        scroll.addView(col);
        setContentView(scroll);

        bindService(new Intent(this, ComputerManagerService.class), serviceConnection, Service.BIND_AUTO_CREATE);
        search();
        if (Anywhere.isEnabled(this) && Anywhere.libraryAvailable()) {
            // already set up: look for the PC through it too
            startAnywhere();
        }
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (anywhereMode) {
            pollAnywhere(); // back from signing in in the browser
        }
    }

    // ---- pairing through Play anywhere ----

    private void startAnywhere() {
        if (!Anywhere.libraryAvailable()) {
            anywhereStatus.setVisibility(View.VISIBLE);
            anywhereStatus.setText("Play anywhere isn't available on this device.");
            return;
        }
        anywhereMode = true;
        anywhereButton.setVisibility(View.GONE);
        anywhereStatus.setVisibility(View.VISIBLE);
        anywhereStatus.setText("Connecting to Tailscale...");
        Anywhere.setEnabled(this, true);
        pollAnywhere();
    }

    private void pollAnywhere() {
        if (anywherePolling || destroyed) {
            return;
        }
        anywherePolling = true;
        new Thread(new Runnable() {
            @Override
            public void run() {
                final JSONObject st = Anywhere.status();
                ui.post(new Runnable() {
                    @Override
                    public void run() {
                        anywherePolling = false;
                        if (destroyed) {
                            return;
                        }
                        showAnywhere(st);
                        ui.postDelayed(new Runnable() {
                            @Override
                            public void run() {
                                pollAnywhere();
                            }
                        }, 1500);
                    }
                });
            }
        }, "DSXIV-pair-anywhere").start();
    }

    private void showAnywhere(JSONObject st) {
        String state = st.optString("state", "");
        anywhereAuthUrl = st.optString("authURL", "");
        anywhereSignIn.setVisibility(View.GONE);
        switch (state) {
            case "NeedsLogin":
                if (anywhereAuthUrl.isEmpty()) {
                    anywhereStatus.setText("Connecting to Tailscale...");
                } else {
                    anywhereStatus.setText("Sign in to Tailscale with the same account DS-XIV Desktop uses on the PC.");
                    anywhereSignIn.setVisibility(View.VISIBLE);
                }
                return;
            case "NeedsMachineAuth":
                anywhereStatus.setText("Waiting for this device to be approved in your Tailscale admin console.");
                return;
            case "Running":
                break;
            default:
                anywhereStatus.setText("Connecting to Tailscale...");
                return;
        }
        String me = st.optString("account", "");
        List<JSONObject> pcs = tailnetPcs(st);
        StringBuilder key = new StringBuilder();
        for (JSONObject p : pcs) {
            key.append(p.optString("ip")).append(p.optBoolean("online")).append(';');
        }
        if (!key.toString().equals(anywhereKey)) {
            anywhereKey = key.toString();
            for (int i = foundGroup.getChildCount() - 1; i >= 0; i--) {
                Object tag = foundGroup.getChildAt(i).getTag();
                if (tag instanceof String && ((String) tag).startsWith(TAILNET)) {
                    foundGroup.removeViewAt(i);
                }
            }
            for (JSONObject p : pcs) {
                RadioButton r = new RadioButton(this);
                String name = p.optString("name");
                r.setText(pcLabel(name) + "  (Play anywhere" + (p.optBoolean("online") ? "" : ", offline") + ")");
                r.setTag(TAILNET + p.optString("ip") + "|" + name);
                r.setEnabled(p.optBoolean("online"));
                r.setOnClickListener(pickedByHand);
                foundGroup.addView(r);
                if (pcs.size() == 1 && p.optBoolean("online") && foundGroup.getCheckedRadioButtonId() == -1) {
                    r.setChecked(true);
                }
            }
        }
        anywhereStatus.setText(pcs.isEmpty()
                ? "Signed in as " + me + ". No DS-XIV Desktop on this account yet: on the PC, open DS-XIV Desktop's Play anywhere "
                + "page, click Set up and sign in with " + (me.isEmpty() ? "the same account" : me) + "."
                : "Signed in as " + me + ". Your PC is listed under Your PC: enter the code and tap Pair.");
    }

    /** the tailnet's DS-XIV Desktop PCs: named "dsxiv-...", and not a phone or handheld */
    private static List<JSONObject> tailnetPcs(JSONObject st) {
        List<JSONObject> out = new java.util.ArrayList<>();
        JSONArray peers = st.optJSONArray("peers");
        if (peers == null) {
            return out;
        }
        for (int i = 0; i < peers.length(); i++) {
            JSONObject p = peers.optJSONObject(i);
            if (p == null || p.optString("ip").isEmpty()) {
                continue;
            }
            String os = p.optString("os", "").toLowerCase(java.util.Locale.ROOT);
            if (!p.optString("name").toLowerCase(java.util.Locale.ROOT).startsWith("dsxiv-")
                    || os.equals("android") || os.equals("ios")) {
                continue;
            }
            out.add(p);
        }
        return out;
    }

    /** "dsxiv-steamdeck" shows as "steamdeck" */
    private static String pcLabel(String tailnetName) {
        return tailnetName.toLowerCase(java.util.Locale.ROOT).startsWith("dsxiv-") ? tailnetName.substring(6) : tailnetName;
    }

    @Override
    protected void onDestroy() {
        destroyed = true;
        ui.removeCallbacksAndMessages(null);
        super.onDestroy();
        unbindService(serviceConnection);
    }

    private LinearLayout pairedList;

    /** The PCs this device is paired with, each with Unpair. */
    private void showPaired() {
        pairedList.removeAllViews();
        List<DesktopLink.PairedPc> pcs = new DesktopLink(this).pairedPcs();
        if (pcs.isEmpty()) {
            return;
        }
        pairedList.addView(text(pcs.size() == 1 ? "Paired PC" : "Paired PCs", 17, true));
        pairedList.addView(text("Pairing with another PC adds it here. Pairing again with one of these replaces its pairing.", 14, false));
        for (final DesktopLink.PairedPc pc : pcs) {
            LinearLayout row = new LinearLayout(this);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setGravity(android.view.Gravity.CENTER_VERTICAL);
            TextView label = text(pc.name + (pc.lan.isEmpty() ? "" : "  ·  " + pc.lan), 15, false);
            row.addView(label, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
            Button unpair = new Button(this);
            unpair.setText("Unpair");
            unpair.setContentDescription("Unpair " + pc.name);
            unpair.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    v.setEnabled(false);
                    status.setText("Unpairing " + pc.name + "...");
                    new Thread(new Runnable() {
                        @Override
                        public void run() {
                            DesktopLink link = new DesktopLink(DesktopPairActivity.this);
                            final boolean told = link.useSaved(pc.key) && link.unpair();
                            runOnUiThread(new Runnable() {
                                @Override
                                public void run() {
                                    status.setText(told
                                            ? "Unpaired " + pc.name + ". DS-XIV Desktop forgot this device too. The PC stays in the app's list; long-press it there to remove it."
                                            : "Unpaired " + pc.name + " here. The PC didn't answer: to remove this device there, use Forget in DS-XIV Desktop. The PC stays in the app's list; long-press it there to remove it.");
                                    showPaired();
                                }
                            });
                        }
                    }).start();
                }
            });
            row.addView(unpair, wrap());
            pairedList.addView(row, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        }
    }

    private TextView text(String s, int sp, boolean bold) {
        TextView t = new TextView(this);
        t.setText(s);
        t.setTextSize(TypedValue.COMPLEX_UNIT_SP, sp);
        if (bold) {
            t.setTypeface(t.getTypeface(), android.graphics.Typeface.BOLD);
            t.setPadding(0, (int) (14 * getResources().getDisplayMetrics().density), 0, 0);
        }
        return t;
    }

    private static LinearLayout.LayoutParams wrap() {
        return new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
    }

    private void search() {
        searchStatus.setText("Looking for DS-XIV Desktop on this network...");
        new Thread(new Runnable() {
            @Override
            public void run() {
                final List<DesktopLink.Found> found = DesktopLink.discover();
                runOnUiThread(new Runnable() {
                    @Override
                    public void run() {
                        if (isFinishing()) {
                            return;
                        }
                        foundGroup.removeAllViews();
                        anywhereKey = ""; // the Play anywhere PCs are added again at the next check
                        lanFound = found;
                        userPicked = false;
                        for (DesktopLink.Found f : found) {
                            RadioButton r = new RadioButton(DesktopPairActivity.this);
                            r.setText(f.pcName + "  (" + f.address + ")");
                            r.setTag(f.address);
                            r.setOnClickListener(pickedByHand);
                            foundGroup.addView(r);
                        }
                        if (found.size() == 1) {
                            ((RadioButton) foundGroup.getChildAt(0)).setChecked(true);
                        }
                        searchStatus.setText(found.isEmpty() && anywhereMode
                                ? "Not found on this Wi-Fi. If Play anywhere finds it, it's listed here too."
                                : found.isEmpty()
                                ? "Didn't find it. Check DS-XIV Desktop is running and this device is on the same Wi-Fi (not a guest network), or type the address DS-XIV Desktop shows below. Pair tells you more if it can't reach it."
                                : "Found:");
                    }
                });
            }
        }, "DSXIV-discover").start();
    }

    private String chosenHost() {
        String typed = addressField.getText().toString().trim();
        if (!typed.isEmpty()) {
            return typed;
        }
        int id = foundGroup.getCheckedRadioButtonId();
        View v = id == -1 ? null : foundGroup.findViewById(id);
        return v == null ? null : (String) v.getTag();
    }

    private void say(final String s) {
        runOnUiThread(new Runnable() {
            @Override
            public void run() {
                status.setText(s);
            }
        });
    }

    private void pair() {
        if (busy) {
            return;
        }
        final String chosen = chosenHost();
        final String code = codeField.getText().toString().replaceAll("[^0-9]", "");
        // the home network when the PC is found on it, unless Play anywhere was picked by hand; Play anywhere is then
        // the fallback (Wi-Fi like a hotel's hides the PC from the search, so Play anywhere is used there as before)
        String first = chosen, second = null;
        boolean typed = !addressField.getText().toString().trim().isEmpty();
        if (chosen != null && !typed) {
            if (chosen.startsWith(TAILNET)) {
                String lan = lanAddressFor(tailnetName(chosen));
                if (lan != null && !userPicked) {
                    first = lan;
                    second = chosen;
                }
            } else {
                second = tailnetFor(chosen);
            }
        }
        final String host = first;
        final String fallback = second;
        if (host == null) {
            status.setText("Pick your PC above, or type its address.");
            return;
        }
        if (code.length() != 6) {
            status.setText("The code is the 6 digits DS-XIV Desktop shows.");
            return;
        }
        if (managerBinder == null) {
            status.setText("Still starting, try again in a second.");
            return;
        }
        busy = true;
        pairButton.setEnabled(false);
        status.setText("Pairing...");
        new Thread(new Runnable() {
            @Override
            public void run() {
                String result;
                boolean ok = false;
                final String tokenBefore = new DesktopLink(DesktopPairActivity.this).token();
                try {
                    result = pairVia(host, code, null);
                    ok = true;
                } catch (Exception e) {
                    result = e.getMessage() == null ? e.toString() : e.getMessage();
                    if (fallback != null) {
                        com.limelight.LimeLog.warning("DS-XIV: pairing over the home network failed (" + result + "); trying Play anywhere");
                        say("Couldn't pair over this Wi-Fi. Trying through Play anywhere...");
                        try {
                            // the first try may have used the code up (a new pairing, then a failure after it)
                            boolean pairedJustNow = !new DesktopLink(DesktopPairActivity.this).token().equals(tokenBefore);
                            result = pairVia(fallback, code, pairedJustNow ? pcNameOf(host) : null);
                            ok = true;
                        } catch (Exception e2) {
                            result = result + "\n\nThrough Play anywhere: "
                                    + (e2.getMessage() == null ? e2.toString() : e2.getMessage());
                        }
                    }
                }
                final String message = result;
                final boolean success = ok;
                runOnUiThread(new Runnable() {
                    @Override
                    public void run() {
                        busy = false;
                        pairButton.setEnabled(true);
                        status.setTextColor(success ? Color.rgb(40, 150, 70) : Color.rgb(200, 60, 50));
                        status.setText(message);
                        if (success) {
                            showPaired();
                            pairButton.setText("Done");
                            pairButton.setOnClickListener(new View.OnClickListener() {
                                @Override
                                public void onClick(View v) {
                                    finish();
                                }
                            });
                        }
                    }
                });
            }
        }, "DSXIV-pair").start();
    }

    private List<DesktopLink.Found> lanFound = new java.util.ArrayList<DesktopLink.Found>();
    /** the user tapped one of the PCs (then that's the one used, even Play anywhere) */
    private boolean userPicked;
    private final View.OnClickListener pickedByHand = new View.OnClickListener() {
        @Override
        public void onClick(View v) {
            userPicked = true;
        }
    };

    /** "tailnet:ip|dsxiv-name" → "dsxiv-name" */
    private static String tailnetName(String tag) {
        String[] ipName = tag.substring(TAILNET.length()).split("\\|", 2);
        return ipName.length > 1 ? ipName[1] : "";
    }

    /** the home-network address of the PC with this Play anywhere name, if the search found it (or found only one PC) */
    private String lanAddressFor(String tailnetName) {
        String want = DesktopLink.simple(pcLabel(tailnetName));
        for (DesktopLink.Found f : lanFound) {
            if (!want.isEmpty() && want.equals(DesktopLink.simple(f.pcName))) {
                return f.address;
            }
        }
        return lanFound.size() == 1 ? lanFound.get(0).address : null;
    }

    /** the Play anywhere entry (online) of the PC found at this home-network address, if there is one */
    private String tailnetFor(String lanAddress) {
        String name = pcNameOf(lanAddress);
        for (int i = 0; i < foundGroup.getChildCount(); i++) {
            View v = foundGroup.getChildAt(i);
            Object tag = v.getTag();
            if (v.isEnabled() && tag instanceof String && ((String) tag).startsWith(TAILNET) && name != null
                    && DesktopLink.simple(pcLabel(tailnetName((String) tag))).equals(DesktopLink.simple(name))) {
                return (String) tag;
            }
        }
        return null;
    }

    private String pcNameOf(String lanAddress) {
        for (DesktopLink.Found f : lanFound) {
            if (f.address.equals(lanAddress)) {
                return f.pcName;
            }
        }
        return null;
    }

    /** Pairs with the PC at this choice: a home-network address, or a Play anywhere entry (through the tunnel). */
    private String pairVia(String host, String code, String alreadyPairedPc) throws Exception {
        String target = host;
        if (host.startsWith(TAILNET)) {
            // open the PC's ports on this device through the tunnel, then pair with it there
            String[] ipName = host.substring(TAILNET.length()).split("\\|", 2);
            say("Connecting to the PC through Play anywhere...");
            Anywhere.setPc(DesktopPairActivity.this, ipName[0], ipName.length > 1 ? ipName[1] : "", null);
            target = Anywhere.LOCAL;
        }
        return doPair(target, code, alreadyPairedPc);
    }

    /**
     * The whole pairing, off the main thread. Returns the success message; throws with a readable message.
     * alreadyPairedPc: a first try (over the home network) may have used the code up before it failed; if this device
     * is now paired with that PC, carry on with that pairing instead of the code.
     */
    private String doPair(final String host, String code, String alreadyPairedPc) throws Exception {
        final DesktopLink link = new DesktopLink(this);

        JSONObject info;
        if (alreadyPairedPc != null && link.isPaired()
                && DesktopLink.simple(link.pcName()).equals(DesktopLink.simple(alreadyPairedPc))) {
            say("Reaching DS-XIV Desktop...");
            info = link.info(host);
        } else {
            say("Pairing with DS-XIV Desktop...");
            info = link.pair(host, code);
        }
        JSONObject sunshine = info.optJSONObject("sunshine");
        int port = sunshine == null ? 0 : sunshine.optInt("port", 0);
        if (port <= 0 || sunshine == null || !sunshine.optBoolean("running", false)) {
            throw new Exception("Paired with DS-XIV Desktop, but its streaming server isn't running. "
                    + "Check the Status section in DS-XIV Desktop, then pair again.");
        }

        if (Anywhere.LOCAL.equals(host)) {
            // the stream server's ports are known now: open those through the tunnel too
            Anywhere.forward(this);
            Thread.sleep(500);
        }

        say("Adding the PC...");
        ComputerDetails details = new ComputerDetails();
        details.manualAddress = new ComputerDetails.AddressTuple(host, port);
        String pub = DesktopLink.publicAddress(info);
        if (!pub.isEmpty()) {
            details.remoteAddress = new ComputerDetails.AddressTuple(pub, port);
        }
        if (!managerBinder.addComputerBlocking(details)) {
            throw new Exception("DS-XIV Desktop answered, but the PC's streaming server (port " + port + ") didn't. "
                    + "If Windows asked about the firewall for sunshine.exe, allow it on private networks, then pair again.");
        }

        if (details.pairState != PairingManager.PairState.PAIRED) {
            say("Pairing the stream (DS-XIV Desktop types the PIN for you)...");
            NvHTTP http = new NvHTTP(new ComputerDetails.AddressTuple(host, port), details.httpsPort,
                    managerBinder.getUniqueId(), details.serverCert, PlatformBinding.getCryptoProvider(this));
            final String pin = PairingManager.generatePinString();
            final String[] pinError = new String[1];
            Thread pinThread = new Thread(new Runnable() {
                @Override
                public void run() {
                    try {
                        link.moonlightPin(host, pin);
                    } catch (DesktopLink.LinkException e) {
                        pinError[0] = e.getMessage();
                    }
                }
            }, "DSXIV-pin");
            pinThread.start();
            PairingManager pm = http.getPairingManager();
            PairingManager.PairState state = pm.pair(http.getServerInfo(true), pin);
            pinThread.join(45000);
            if (state != PairingManager.PairState.PAIRED) {
                throw new Exception("The stream pairing didn't finish (" + state + ")"
                        + (pinError[0] != null ? ": " + pinError[0] : ".") + " Try again.");
            }
            ComputerDetails saved = managerBinder.getComputer(details.uuid);
            if (saved != null) {
                saved.serverCert = pm.getPairedCert();
            }
            managerBinder.invalidateStateForComputer(details.uuid);
        }

        String pc = link.pcName().isEmpty() ? "your PC" : link.pcName();
        String driver = info.optString("padDriver", "");
        return "Paired with " + pc + ". Go back and tap it to play."
                + ("missing".equals(driver)
                ? "\n\nNote: the PC is missing the ViGEmBus driver, so the controller won't work in game yet. DS-XIV Desktop has a link to it."
                : "");
    }
}
