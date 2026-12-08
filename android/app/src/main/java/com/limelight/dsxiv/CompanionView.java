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
 * the player is logging in) it shows a waiting screen with a box for XIVLauncher's one-time password. A small button in the
 * corner swaps the screens.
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
    }

    private final Handler main = new Handler(Looper.getMainLooper());
    private final String url;
    private final FocusHost focusHost;
    private final Actions actions;
    private final WebView web;
    private final LinearLayout waiting;
    private final TextView status;
    private EditText otpField;
    private TextView otpResult;
    private boolean destroyed;
    private boolean pageLoaded;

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
                }
            }
        });
        web.addJavascriptInterface(new NativeApi(), "DuoNative");
        // Touching the page must not take key focus: controller buttons keep going to the stream.
        // Focus is taken only while typing (requestTextFocus below).
        web.setFocusableInTouchMode(false);
        web.setVisibility(View.INVISIBLE);
        addView(web, new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT));

        // ---- the waiting screen ----
        waiting = new LinearLayout(context);
        waiting.setOrientation(LinearLayout.VERTICAL);
        waiting.setGravity(Gravity.CENTER);
        int pad = (int) (24 * d);
        waiting.setPadding(pad, pad, pad, pad);
        status = new TextView(context);
        status.setTextColor(0xFFB8C4D6);
        status.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15);
        status.setGravity(Gravity.CENTER);
        waiting.addView(status);
        if (actions != null && actions.canSendOtp()) {
            addOtpRow(context, d);
        }
        addView(waiting, new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT));

        // ---- the End and Swap buttons, bottom right ----
        final Runnable swap = actions == null ? null : actions.swap();
        final Runnable end = actions == null ? null : actions.endStream();
        final Runnable monitor = actions == null ? null : actions.pickMonitor();
        if (swap != null || end != null || monitor != null) {
            LinearLayout row = new LinearLayout(context);
            row.setOrientation(LinearLayout.HORIZONTAL);
            if (end != null) {
                row.addView(smallButton(context, d, "\u2715 End", end));
            }
            if (monitor != null) {
                TextView mb = smallButton(context, d, "\u25A3 Monitor", monitor);
                LinearLayout.LayoutParams mlp = new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                mlp.leftMargin = (int) (6 * d);
                row.addView(mb, mlp);
            }
            if (swap != null) {
                TextView sb = smallButton(context, d, "\u21C5 Swap", swap);
                LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                slp.leftMargin = (int) (6 * d);
                row.addView(sb, slp);
            }
            LayoutParams lp = new LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT,
                    Gravity.BOTTOM | Gravity.END);
            lp.setMargins(0, 0, (int) (6 * d), (int) (6 * d));
            addView(row, lp);
        }

        if (url == null) {
            status.setText("DS-XIV companion\n\nNo PC address to connect to.\nSet one in Settings > DS-XIV companion.");
        } else {
            showWaiting();
        }
    }

    private static TextView smallButton(Context context, float d, String text, final Runnable action) {
        TextView b = new TextView(context);
        b.setText(text);
        b.setTextColor(Color.WHITE);
        b.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
        int ph = (int) (10 * d), pv = (int) (5 * d);
        b.setPadding(ph, pv, ph, pv);
        b.setBackground(pill(d));
        b.setAlpha(0.6f);
        b.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                action.run();
            }
        });
        return b;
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
        label.setTextColor(0xFF8D99AE);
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
                    startTyping(otpField);
                }
                return false;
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

    private void startTyping(View field) {
        focusHost.setTextInput(true);
        field.setFocusableInTouchMode(true);
        field.requestFocus();
        InputMethodManager imm = (InputMethodManager) getContext().getSystemService(Context.INPUT_METHOD_SERVICE);
        if (imm != null) {
            imm.showSoftInput(field, InputMethodManager.SHOW_IMPLICIT);
        }
    }

    private void stopTyping(View field) {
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
        web.setVisibility(View.INVISIBLE);
        waiting.setVisibility(View.VISIBLE);
        status.setText("DS-XIV companion\n\nWaiting for FFXIV and the XIV Duo plugin\n(" + url + ")."
                + "\n\nThis screen fills in by itself once you're in game.");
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
                            main.postDelayed(probe, RETRY_MS);
                        }
                    }
                });
            }
        }, "DSXIV-probe").start();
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
