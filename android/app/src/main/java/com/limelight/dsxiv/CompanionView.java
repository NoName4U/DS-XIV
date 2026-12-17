package com.limelight.dsxiv;

import android.annotation.SuppressLint;
import android.content.Context;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.os.Handler;
import android.os.Looper;
import android.text.InputFilter;
import android.text.InputType;
import android.util.Log;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputMethodManager;
import android.webkit.JavascriptInterface;
import android.webkit.WebResourceError;
import android.webkit.WebResourceRequest;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.Button;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.net.HttpURLConnection;
import java.net.URL;

/**
 * The companion screen: the XIV Duo plugin's web app in a WebView. While the plugin can't be reached (the game is starting or
 * the player is logging in) it shows a waiting screen with a box for XIVLauncher's one-time password. A bar along its top
 * holds the stream's buttons (Swap, Monitor, Keyboard, End) and how the connection is doing, so nothing sits on the game.
 */
@SuppressLint("ViewConstructor")
public class CompanionView extends FrameLayout {
    private static final String TAG = "DSXIV";
    private static final int RETRY_MS = 3000;
    private static final int PROBE_TIMEOUT_MS = 2500;

    /** Lets the page ask for (and give back) keyboard focus, see XIV Duo's app.js. */
    public interface FocusHost {
        void setTextInput(boolean on);
    }

    /** What the companion can do besides showing the page. Any of them may be unavailable. */
    public interface Actions {
        /** null = no swap button (one screen) */
        Runnable swap();

        /** true when DS-XIV Desktop is paired, so the one-time password can go through it */
        boolean canSendOtp();

        /** Sends the one-time password; blocks. Returns null when it went through, otherwise the message to show. */
        String sendOtp(String otp);

        /** Asks whether to end the stream (null = no End button) */
        Runnable endStream();

        /** Picks the PC monitor to stream (null = no Monitor button) */
        Runnable pickMonitor();

        /** Shows or hides the on-screen keyboard for the game (null = no Keyboard button) */
        Runnable keyboard();

        /** Closes the side panel this view is in (null on a second screen) */
        Runnable closePanel();
    }

    private final Handler main = new Handler(Looper.getMainLooper());
    private final String url;
    private final FocusHost focusHost;
    private final Actions actions;
    private final WebView web;
    private final LinearLayout waiting;
    private final TextView status;
    private final TextView guide;
    private EditText otpField;
    private TextView otpResult;
    private boolean destroyed;
    private boolean pageLoaded;
    private TextView statsText;
    private View statsDot;
    /** DS-XIV's own keyboard along the bottom (used on a second screen, where Android's keyboard would type into the game) */
    private final com.limelight.dsxiv.ui.DsxKeyboard keyboard;
    private boolean ownKeyboard;

    /**
     * Tells DS-XIV when a text box in the page is tapped or let go, and lets it type into that box. XIV Duo's companion
     * page doesn't call DuoNative itself, so this is added once the page has loaded.
     */
    private static final String PAGE_SCRIPT = "(function(){if(window.__dsx)return;window.__dsx=1;"
            + "function isText(e){if(!e)return false;if(e.tagName==='TEXTAREA')return !e.readOnly&&!e.disabled;"
            + "if(e.tagName!=='INPUT'||e.readOnly||e.disabled)return false;"
            + "var t=(e.getAttribute('type')||'text').toLowerCase();"
            + "return ['text','search','password','email','number','tel','url'].indexOf(t)>=0;}"
            + "window.__dsxIsText=isText;"
            + "var last=null;"
            + "document.addEventListener('focusin',function(e){if(isText(e.target)){last=e.target;DuoNative.requestTextFocus();}});"
            + "document.addEventListener('click',function(e){if(isText(e.target)){last=e.target;DuoNative.requestTextFocus();}},true);"
            + "document.addEventListener('focusout',function(e){if(!isText(e.target))return;"
            + "setTimeout(function(){if(!isText(document.activeElement)){last=null;DuoNative.releaseTextFocus();}},60);});"
            + "function el(){var e=document.activeElement;if(isText(e))return e;"
            + "return last&&document.contains(last)&&isText(last)?last:null;}"
            + "function changed(e){e.dispatchEvent(new Event('input',{bubbles:true}));}"
            + "window.__dsxType=function(s){var e=el();if(!e)return;if(document.activeElement!==e)e.focus();"
            + "if(document.execCommand&&document.execCommand('insertText',false,s))return;"
            + "var a=e.selectionStart,b=e.selectionEnd;if(a==null){e.value+=s;changed(e);return;}"
            + "e.value=e.value.slice(0,a)+s+e.value.slice(b);e.selectionStart=e.selectionEnd=a+s.length;changed(e);};"
            + "window.__dsxBack=function(){var e=el();if(!e)return;"
            + "if(document.execCommand&&document.execCommand('delete',false))return;"
            + "var a=e.selectionStart,b=e.selectionEnd;if(a==null){e.value=e.value.slice(0,-1);changed(e);return;}"
            + "if(a===b&&a>0)a--;e.value=e.value.slice(0,a)+e.value.slice(b);e.selectionStart=e.selectionEnd=a;changed(e);};"
            + "window.__dsxEnter=function(){var e=el();if(!e)return;"
            + "var o={key:'Enter',code:'Enter',keyCode:13,which:13,bubbles:true,cancelable:true};"
            + "var go=e.dispatchEvent(new KeyboardEvent('keydown',o));e.dispatchEvent(new KeyboardEvent('keyup',o));"
            + "if(go&&e.tagName==='TEXTAREA'){window.__dsxType('\\n');}};"
            + "window.__dsxBlur=function(){var e=el();last=null;if(e)e.blur();};"
            + "window.__dsxShow=function(){var e=el();if(e&&e.scrollIntoView)e.scrollIntoView({block:'center'});};"
            + "var a=el();if(a)DuoNative.requestTextFocus();})();";

    private final Runnable probe = new Runnable() {
        @Override
        public void run() {
            startProbe();
        }
    };

    @SuppressLint({"SetJavaScriptEnabled", "AddJavascriptInterface"})
    public CompanionView(Context context, String url, FocusHost focusHost, Actions actions) {
        super(context);
        this.url = url;
        this.focusHost = focusHost;
        this.actions = actions;
        setBackgroundColor(Color.BLACK);
        float d = getResources().getDisplayMetrics().density;

        // the bar on top, the page under it
        LinearLayout column = new LinearLayout(context);
        column.setOrientation(LinearLayout.VERTICAL);
        addView(column, new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT));
        View bar = actions != null ? buildBar(context) : null;
        if (bar != null) {
            column.addView(bar, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        }
        FrameLayout body = new FrameLayout(context);
        column.addView(body, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1));
        keyboard = new com.limelight.dsxiv.ui.DsxKeyboard(context);
        column.addView(keyboard, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        final FrameLayout page = body;
        keyboard.setSizeListener(new com.limelight.dsxiv.ui.DsxKeyboard.SizeListener() {
            @Override
            public void onSize(boolean full) {
                // full: the keyboard takes the page's room (the bar stays, for Keyboard and End)
                page.setVisibility(full ? View.GONE : View.VISIBLE);
                keyboard.setLayoutParams(full
                        ? new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1)
                        : new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
            }
        });

        web = new WebView(context);
        web.setBackgroundColor(Color.BLACK);
        WebSettings s = web.getSettings();
        s.setJavaScriptEnabled(true);
        s.setDomStorageEnabled(true);
        s.setTextZoom(100);
        s.setSupportZoom(false);
        s.setMediaPlaybackRequiresUserGesture(false);
        web.setWebViewClient(new WebViewClient() {
            @Override
            public boolean shouldOverrideUrlLoading(WebView view, WebResourceRequest request) {
                // Stay on the companion; ignore links that would leave it.
                String target = request.getUrl().toString();
                return CompanionView.this.url == null || !target.startsWith(CompanionView.this.url);
            }

            @Override
            public void onReceivedError(WebView view, WebResourceRequest request, WebResourceError error) {
                if (request.isForMainFrame()) {
                    Log.w(TAG, "Companion page failed: " + error.getDescription());
                    showWaiting();
                }
            }

            @Override
            public void onPageFinished(WebView view, String loadedUrl) {
                if (!destroyed && pageLoaded) {
                    waiting.setVisibility(View.GONE);
                    web.setVisibility(View.VISIBLE);
                    if (ownKeyboard) {
                        web.evaluateJavascript(PAGE_SCRIPT, null);
                    }
                }
            }
        });
        web.addJavascriptInterface(new NativeApi(), "DuoNative");
        // Touching the page must not take key focus: controller buttons keep going to the stream.
        // Focus is taken only while typing (requestTextFocus below).
        web.setFocusableInTouchMode(false);
        web.setVisibility(View.INVISIBLE);
        body.addView(web, new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT));

        // ---- the waiting screen ----
        waiting = new LinearLayout(context);
        waiting.setOrientation(LinearLayout.VERTICAL);
        waiting.setGravity(Gravity.CENTER);
        int pad = (int) (24 * d);
        waiting.setPadding(pad, pad, pad, pad);
        status = new TextView(context);
        status.setTextColor(com.limelight.dsxiv.ui.Ui.CHIP_TEXT);
        status.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15);
        status.setGravity(Gravity.CENTER);
        waiting.addView(status);
        guide = com.limelight.dsxiv.ui.Ui.button(context, "XIV Duo setup guide", null, 44, new Runnable() {
            @Override
            public void run() {
                try {
                    getContext().startActivity(new android.content.Intent(android.content.Intent.ACTION_VIEW,
                            android.net.Uri.parse(GUIDE_URL)).addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK));
                } catch (RuntimeException ignored) {
                }
            }
        });
        guide.setVisibility(View.GONE);
        LinearLayout.LayoutParams glp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        glp.topMargin = (int) (16 * d);
        glp.gravity = Gravity.CENTER_HORIZONTAL;
        waiting.addView(guide, glp);
        if (actions != null && actions.canSendOtp()) {
            addOtpRow(context, d);
        }
        body.addView(waiting, new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT));

        if (url == null) {
            DesktopLink link = new DesktopLink(context);
            if (!CompanionConfig.read(context).enabled) {
                status.setText("DS-XIV companion\n\nThe companion is off.\nSettings → Companion → Show the companion turns it on.");
            } else if (!link.isPaired()) {
                status.setText("DS-XIV companion\n\n" + ABOUT + "\n\nPair with DS-XIV Desktop first: Settings → PCs → Paired PCs.");
                guide.setVisibility(View.VISIBLE);
            } else {
                status.setText("DS-XIV companion\n\nNo address for the PC yet. Open the PC once from the home screen, or set one in "
                        + "Settings → Companion → Connection.");
            }
        } else {
            showWaiting();
        }
    }

    /**
     * The stream's bar. On a second screen: the logo, the connection, Swap, Monitor, Keyboard and End.
     * In the side panel (one screen): Monitor, Keyboard, End and a button that closes the panel, with the connection under them.
     */
    private View buildBar(Context c) {
        final Runnable swap = actions.swap(), end = actions.endStream(), monitor = actions.pickMonitor(),
                keyboard = actions.keyboard(), close = actions.closePanel();
        if (swap == null && end == null && monitor == null && keyboard == null && close == null) {
            return null;
        }
        LinearLayout outer = com.limelight.dsxiv.ui.Ui.column(c, 0);
        outer.setBackgroundColor(Color.BLACK);
        LinearLayout row = com.limelight.dsxiv.ui.Ui.row(c, 6);
        int p = com.limelight.dsxiv.ui.Ui.dp(c, 8);
        row.setPadding(p, p, p, p);
        statsDot = com.limelight.dsxiv.ui.Ui.dot(c, com.limelight.dsxiv.ui.Ui.OFF, 8);
        statsText = com.limelight.dsxiv.ui.Ui.text(c, "Connecting...", 12, com.limelight.dsxiv.ui.Ui.CHIP_TEXT, false);
        statsText.setSingleLine(true);
        statsText.setEllipsize(android.text.TextUtils.TruncateAt.END);
        boolean panel = close != null;
        if (!panel) {
            android.widget.ImageView mark = new android.widget.ImageView(c);
            mark.setImageResource(com.limelight.R.drawable.dsx_mark);
            int m = com.limelight.dsxiv.ui.Ui.dp(c, 26);
            row.addView(mark, new LinearLayout.LayoutParams(m, m));
            LinearLayout stats = com.limelight.dsxiv.ui.Ui.row(c, 6);
            stats.addView(statsDot);
            stats.addView(statsText, com.limelight.dsxiv.ui.Ui.weight(1));
            row.addView(stats, com.limelight.dsxiv.ui.Ui.margins(com.limelight.dsxiv.ui.Ui.weight(1), c, 4, 0, 0, 0));
        }
        float h = 40;
        if (swap != null) {
            row.addView(barButton(c, "Swap", "", h, swap, panel));
        }
        if (monitor != null) {
            row.addView(barButton(c, "Monitor", "", h, monitor, panel), panel ? com.limelight.dsxiv.ui.Ui.weight(1) : com.limelight.dsxiv.ui.Ui.wrap());
        }
        if (keyboard != null) {
            row.addView(barButton(c, "Keyboard", "", h, keyboard, panel), panel ? com.limelight.dsxiv.ui.Ui.weight(1) : com.limelight.dsxiv.ui.Ui.wrap());
        }
        if (end != null) {
            row.addView(barButton(c, "End", "danger", h, end, panel), panel ? com.limelight.dsxiv.ui.Ui.weight(1) : com.limelight.dsxiv.ui.Ui.wrap());
        }
        if (close != null) {
            android.widget.FrameLayout x = com.limelight.dsxiv.ui.Ui.iconButton(c, com.limelight.R.drawable.dsx_ic_chevron, "Close the panel", close);
            int s40 = com.limelight.dsxiv.ui.Ui.dp(c, 40);
            row.addView(x, new LinearLayout.LayoutParams(s40, s40));
        }
        outer.addView(row, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        if (panel) {
            LinearLayout stats = com.limelight.dsxiv.ui.Ui.row(c, 6);
            stats.setPadding(com.limelight.dsxiv.ui.Ui.dp(c, 12), 0, com.limelight.dsxiv.ui.Ui.dp(c, 12), com.limelight.dsxiv.ui.Ui.dp(c, 8));
            stats.addView(statsDot);
            stats.addView(statsText, com.limelight.dsxiv.ui.Ui.weight(1));
            outer.addView(stats, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        }
        View line = new View(c);
        line.setBackgroundColor(com.limelight.dsxiv.ui.Ui.EDGE);
        outer.addView(line, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, Math.max(1, com.limelight.dsxiv.ui.Ui.dp(c, 1))));
        return outer;
    }

    private static TextView barButton(Context c, String text, String kind, float h, Runnable action, boolean small) {
        TextView b = com.limelight.dsxiv.ui.Ui.button(c, text, kind, h, action);
        b.setTextSize(TypedValue.COMPLEX_UNIT_SP, small ? 12 : 13);
        int pad = com.limelight.dsxiv.ui.Ui.dp(c, small ? 8 : 12);
        b.setPadding(pad, 0, pad, 0);
        // the stream keeps the controller: these are for touch only
        b.setFocusable(false);
        return b;
    }

    /** The connection line: e.g. "Play anywhere · 38 ms · 60 fps", with a green or amber dot. */
    public void setStats(String text, boolean good) {
        if (statsText == null || destroyed) {
            return;
        }
        statsText.setText(text);
        statsDot.setBackground(com.limelight.dsxiv.ui.Ui.rounded(getContext(),
                good ? com.limelight.dsxiv.ui.Ui.GOOD : com.limelight.dsxiv.ui.Ui.WARN, 4, 0));
    }

    static GradientDrawable pill(float d) {
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(0x99000000);
        bg.setStroke((int) Math.max(1, d), 0x66FFFFFF);
        bg.setCornerRadius(14 * d);
        return bg;
    }

    @SuppressLint("ClickableViewAccessibility")
    private void addOtpRow(Context context, float d) {
        TextView label = new TextView(context);
        label.setText("Logging in with a one-time password? Type it here and DS-XIV Desktop passes it to XIVLauncher.");
        label.setTextColor(com.limelight.dsxiv.ui.Ui.MUTED);
        label.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
        label.setGravity(Gravity.CENTER);
        label.setPadding(0, (int) (20 * d), 0, (int) (8 * d));
        waiting.addView(label);

        LinearLayout row = new LinearLayout(context);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER);
        otpField = new EditText(context);
        otpField.setHint("123456");
        otpField.setHintTextColor(0xFF555F70);
        otpField.setTextColor(Color.WHITE);
        otpField.setTextSize(TypedValue.COMPLEX_UNIT_SP, 22);
        otpField.setInputType(InputType.TYPE_CLASS_NUMBER);
        otpField.setFilters(new InputFilter[]{new InputFilter.LengthFilter(6)});
        otpField.setGravity(Gravity.CENTER);
        otpField.setMinEms(5);
        otpField.setImeOptions(EditorInfo.IME_ACTION_SEND);
        otpField.setFocusableInTouchMode(false);
        otpField.setOnTouchListener(new OnTouchListener() {
            @Override
            public boolean onTouch(View v, MotionEvent event) {
                if (event.getAction() == MotionEvent.ACTION_UP) {
                    if (ownKeyboard) {
                        showOtpPad();
                        return true;
                    }
                    startTyping(otpField);
                }
                return ownKeyboard;
            }
        });
        otpField.setOnEditorActionListener(new TextView.OnEditorActionListener() {
            @Override
            public boolean onEditorAction(TextView v, int actionId, KeyEvent event) {
                sendOtp();
                return true;
            }
        });
        row.addView(otpField);
        Button send = new Button(context);
        send.setText("Send");
        send.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                sendOtp();
            }
        });
        row.addView(send);
        waiting.addView(row);

        otpResult = new TextView(context);
        otpResult.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
        otpResult.setGravity(Gravity.CENTER);
        waiting.addView(otpResult);
    }

    /**
     * On a second screen: type with DS-XIV's own keyboard along the bottom of this screen, so typing here never lands in
     * the game (Android's keyboard opens on the top screen and types into whatever has focus there).
     */
    public void setOwnKeyboard(boolean on) {
        ownKeyboard = on;
        if (on && otpField != null) {
            otpField.setShowSoftInputOnFocus(false);
        }
    }

    /** The keyboard along the bottom of this view (only used with setOwnKeyboard) */
    public com.limelight.dsxiv.ui.DsxKeyboard keyboard() {
        return keyboard;
    }

    private final com.limelight.dsxiv.ui.DsxKeyboard.Keys pageKeys = new com.limelight.dsxiv.ui.DsxKeyboard.Keys() {
        @Override
        public void text(String s) {
            web.evaluateJavascript("window.__dsxType&&__dsxType(" + org.json.JSONObject.quote(s) + ")", null);
        }

        @Override
        public void backspace() {
            web.evaluateJavascript("window.__dsxBack&&__dsxBack()", null);
        }

        @Override
        public void enter() {
            web.evaluateJavascript("window.__dsxEnter&&__dsxEnter()", null);
        }

        @Override
        public void close() {
            web.evaluateJavascript("window.__dsxBlur&&__dsxBlur()", null);
        }
    };

    private final com.limelight.dsxiv.ui.DsxKeyboard.Keys otpKeys = new com.limelight.dsxiv.ui.DsxKeyboard.Keys() {
        @Override
        public void text(String s) {
            if (otpField.length() < 6) {
                otpField.append(s);
            }
        }

        @Override
        public void backspace() {
            int n = otpField.length();
            if (n > 0) {
                otpField.getText().delete(n - 1, n);
            }
        }

        @Override
        public void enter() {
            sendOtp();
        }

        @Override
        public void close() {
        }
    };

    private void showOtpPad() {
        keyboard.show(com.limelight.dsxiv.ui.DsxKeyboard.NUMBER, "One-time password", otpKeys);
    }

    private void startTyping(View field) {
        if (ownKeyboard) {
            if (field == web) {
                keyboard.show(com.limelight.dsxiv.ui.DsxKeyboard.TEXT, "Typing into the companion", pageKeys);
                // once the keyboard has taken its room, bring the text box into view
                main.postDelayed(new Runnable() {
                    @Override
                    public void run() {
                        if (!destroyed) {
                            web.evaluateJavascript("window.__dsxShow&&__dsxShow()", null);
                        }
                    }
                }, 120);
            } else if (field == otpField) {
                showOtpPad();
            }
            return;
        }
        focusHost.setTextInput(true);
        field.setFocusableInTouchMode(true);
        field.requestFocus();
        InputMethodManager imm = (InputMethodManager) getContext().getSystemService(Context.INPUT_METHOD_SERVICE);
        if (imm != null) {
            imm.showSoftInput(field, InputMethodManager.SHOW_IMPLICIT);
        }
    }

    private void stopTyping(View field) {
        if (ownKeyboard) {
            if ((field == web && keyboard.isShown(pageKeys)) || (field == otpField && keyboard.isShown(otpKeys))) {
                keyboard.hide();
            }
            return;
        }
        InputMethodManager imm = (InputMethodManager) getContext().getSystemService(Context.INPUT_METHOD_SERVICE);
        if (imm != null) {
            imm.hideSoftInputFromWindow(field.getWindowToken(), 0);
        }
        field.clearFocus();
        field.setFocusableInTouchMode(false);
        focusHost.setTextInput(false);
    }

    private void sendOtp() {
        final String otp = otpField.getText().toString().trim();
        stopTyping(otpField);
        if (otp.length() != 6) {
            otpResult.setTextColor(0xFFE07A6A);
            otpResult.setText("The one-time password is 6 digits.");
            return;
        }
        otpResult.setTextColor(0xFFB8C4D6);
        otpResult.setText("Sending...");
        new Thread(new Runnable() {
            @Override
            public void run() {
                final String err = actions.sendOtp(otp);
                main.post(new Runnable() {
                    @Override
                    public void run() {
                        if (destroyed) {
                            return;
                        }
                        if (err == null) {
                            otpField.setText("");
                            otpResult.setTextColor(0xFF7CC48A);
                            otpResult.setText("Sent. XIVLauncher is logging you in.");
                        } else {
                            otpResult.setTextColor(0xFFE07A6A);
                            otpResult.setText(err);
                        }
                    }
                });
            }
        }, "DSXIV-otp").start();
    }

    private void showWaiting() {
        if (destroyed) {
            return;
        }
        pageLoaded = false;
        if (keyboard.isShown(pageKeys)) {
            keyboard.hide();
        }
        web.setVisibility(View.INVISIBLE);
        waiting.setVisibility(View.VISIBLE);
        showHelp();
        askPc();
        main.removeCallbacks(probe);
        main.postDelayed(probe, RETRY_MS);
    }

    /** Checks the plugin answers before loading the page, so no browser error page ever shows. */
    private void startProbe() {
        if (destroyed) {
            return;
        }
        new Thread(new Runnable() {
            @Override
            public void run() {
                final boolean up = isReachable(url);
                main.post(new Runnable() {
                    @Override
                    public void run() {
                        if (destroyed) {
                            return;
                        }
                        if (up) {
                            pageLoaded = true;
                            web.loadUrl(url);
                        } else {
                            askPc();
                            main.postDelayed(probe, RETRY_MS);
                        }
                    }
                });
            }
        }, "DSXIV-probe").start();
    }

    // ---- why the companion isn't there yet: DS-XIV Desktop checks the PC for the XIV Duo plugin ----

    static final String GUIDE_URL = "https://github.com/NoName4U/XIV-Duo#install";
    private static final String ABOUT = "The companion shows your hotbars, map, chat and party here. It comes from XIV Duo, "
            + "a free FFXIV plugin for XIVLauncher, on your PC.";
    private static final long ASK_EVERY_MS = 15000;
    private long askedAt;
    /** the plugin's state on the PC, from DS-XIV Desktop ("running", "installed", "missing"...; null: not known) */
    private String pluginState;
    private boolean repoAdded;
    private String pcText;
    private String pcName;

    private void showHelp() {
        if (destroyed || pageLoaded) {
            return;
        }
        String pc = pcName == null || pcName.isEmpty() ? "the PC" : pcName;
        String msg;
        boolean showGuide = false;
        if ("installed".equals(pluginState)) {
            msg = "XIV Duo is installed on " + pc + ". It starts with FFXIV: this screen fills in by itself once you're in game."
                    + "\n\nThe first time, type the pairing key that /xivduo shows in game.";
        } else if ("running".equals(pluginState)) {
            msg = "XIV Duo is running on " + pc + ", but this device can't reach it.\n\nIs it on the same Wi-Fi "
                    + "(or Play anywhere)? If the PC's firewall asked about FFXIV, allow it on private networks.";
        } else if ("not-loaded".equals(pluginState)) {
            msg = "FFXIV is running on " + pc + ", but XIV Duo doesn't answer. In game, open /xlplugins and check that "
                    + "XIV Duo Bridge is installed and on.";
        } else if ("missing".equals(pluginState)) {
            msg = ABOUT + "\n\nIt isn't installed on " + pc + " yet. In game:"
                    + (repoAdded ? "" : "\n1. /xlsettings → Experimental → Custom Plugin Repositories: add the XIV Duo link from the guide, tick Enabled, Save and Close.")
                    + "\n" + (repoAdded ? "" : "2. ") + "/xlplugins → search XIV Duo → Install."
                    + "\n\nThen this screen fills in by itself.";
            showGuide = true;
        } else if ("no-xivlauncher".equals(pluginState) || "official".equals(pluginState)) {
            msg = ABOUT + "\n\n" + (pcText != null ? pcText : "XIVLauncher wasn't found on " + pc + ".");
            showGuide = true;
        } else {
            msg = "Waiting for FFXIV and the XIV Duo plugin.\n\nThis screen fills in by itself once you're in game."
                    + "\nNot set up yet? The companion needs the XIV Duo plugin on the PC.";
            showGuide = true;
        }
        status.setText("DS-XIV companion\n\n" + msg);
        guide.setVisibility(showGuide ? View.VISIBLE : View.GONE);
    }

    /** Asks DS-XIV Desktop (if this device is paired) whether the plugin is set up there; every 15 s at most. */
    private void askPc() {
        if (destroyed || System.currentTimeMillis() - askedAt < ASK_EVERY_MS) {
            return;
        }
        askedAt = System.currentTimeMillis();
        final Context app = getContext().getApplicationContext();
        new Thread(new Runnable() {
            @Override
            public void run() {
                DesktopLink link = new DesktopLink(app);
                if (!link.isPaired()) {
                    return;
                }
                java.util.List<String> hosts = new java.util.ArrayList<String>();
                try {
                    String h = android.net.Uri.parse(url).getHost();
                    if (h != null && !h.isEmpty()) {
                        hosts.add(h);
                    }
                } catch (RuntimeException ignored) {
                }
                for (String h : link.knownHosts()) {
                    if (!hosts.contains(h)) {
                        hosts.add(h);
                    }
                }
                for (String h : hosts) {
                    try {
                        org.json.JSONObject comp = link.status(h).optJSONObject("companion");
                        if (comp == null) {
                            return; // an older DS-XIV Desktop
                        }
                        final String state = comp.optString("plugin", "");
                        final boolean repo = comp.optBoolean("repoAdded", false);
                        final String text = comp.optString("text", null);
                        final String name = link.pcName();
                        main.post(new Runnable() {
                            @Override
                            public void run() {
                                pluginState = state;
                                repoAdded = repo;
                                pcText = text;
                                pcName = name;
                                showHelp();
                            }
                        });
                        return;
                    } catch (Exception ignored) {
                    }
                }
            }
        }, "DSXIV-companion-help").start();
    }

    private static boolean isReachable(String address) {
        HttpURLConnection conn = null;
        try {
            conn = (HttpURLConnection) new URL(address).openConnection();
            conn.setConnectTimeout(PROBE_TIMEOUT_MS);
            conn.setReadTimeout(PROBE_TIMEOUT_MS);
            conn.setUseCaches(false);
            conn.getResponseCode(); // any HTTP answer means the plugin is there
            return true;
        } catch (Exception e) {
            return false;
        } finally {
            if (conn != null) {
                conn.disconnect();
            }
        }
    }

    public void destroy() {
        destroyed = true;
        main.removeCallbacksAndMessages(null);
        removeView(web);
        web.destroy();
    }

    /** The part of XIV Duo's Android bridge its web app uses here (every call is optional there). */
    private class NativeApi {
        @JavascriptInterface
        public void log(String msg) {
            Log.i(TAG, "companion: " + msg);
        }

        @JavascriptInterface
        public void requestTextFocus() {
            main.post(new Runnable() {
                @Override
                public void run() {
                    if (!destroyed) {
                        startTyping(web);
                    }
                }
            });
        }

        @JavascriptInterface
        public void releaseTextFocus() {
            main.post(new Runnable() {
                @Override
                public void run() {
                    if (!destroyed) {
                        stopTyping(web);
                    }
                }
            });
        }
    }
}
