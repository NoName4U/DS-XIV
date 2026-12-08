package com.limelight.dsxiv;

import android.annotation.SuppressLint;
import android.content.Context;
import android.graphics.Color;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.inputmethod.InputMethodManager;
import android.webkit.JavascriptInterface;
import android.webkit.WebResourceError;
import android.webkit.WebResourceRequest;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.FrameLayout;
import android.widget.TextView;

import java.net.HttpURLConnection;
import java.net.URL;

/**
 * The companion screen: the XIV Duo plugin's web app in a WebView, plus a "waiting" message
 * while the plugin can't be reached. Used on the second screen and in the single-screen side panel.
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

    private final Handler main = new Handler(Looper.getMainLooper());
    private final String url;
    private final FocusHost focusHost;
    private final WebView web;
    private final TextView status;
    private boolean destroyed;
    private boolean pageLoaded;

    private final Runnable probe = new Runnable() {
        @Override
        public void run() {
            startProbe();
        }
    };

    @SuppressLint({"SetJavaScriptEnabled", "AddJavascriptInterface"})
    public CompanionView(Context context, String url, FocusHost focusHost) {
        super(context);
        this.url = url;
        this.focusHost = focusHost;
        setBackgroundColor(Color.BLACK);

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
                return !target.startsWith(CompanionView.this.url);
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
                    status.setVisibility(View.GONE);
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

        status = new TextView(context);
        status.setTextColor(0xFFB8C4D6);
        status.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15);
        status.setGravity(Gravity.CENTER);
        int pad = (int) (24 * getResources().getDisplayMetrics().density);
        status.setPadding(pad, pad, pad, pad);
        addView(status, new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT));

        if (url == null) {
            status.setText("DS-XIV companion\n\nNo PC address to connect to.\nSet one in Settings > DS-XIV companion.");
        } else {
            showWaiting();
        }
    }

    private void showWaiting() {
        if (destroyed) {
            return;
        }
        pageLoaded = false;
        web.setVisibility(View.INVISIBLE);
        status.setVisibility(View.VISIBLE);
        status.setText("DS-XIV companion\n\nWaiting for the XIV Duo plugin at\n" + url
                + "\n\nStart FFXIV with the plugin enabled. This screen connects by itself.");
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

    public WebView getWebView() {
        return web;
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
                    if (destroyed) {
                        return;
                    }
                    focusHost.setTextInput(true);
                    web.setFocusableInTouchMode(true);
                    web.requestFocus();
                    InputMethodManager imm = (InputMethodManager) getContext().getSystemService(Context.INPUT_METHOD_SERVICE);
                    if (imm != null) {
                        imm.showSoftInput(web, InputMethodManager.SHOW_IMPLICIT);
                    }
                }
            });
        }

        @JavascriptInterface
        public void releaseTextFocus() {
            main.post(new Runnable() {
                @Override
                public void run() {
                    if (destroyed) {
                        return;
                    }
                    InputMethodManager imm = (InputMethodManager) getContext().getSystemService(Context.INPUT_METHOD_SERVICE);
                    if (imm != null) {
                        imm.hideSoftInputFromWindow(web.getWindowToken(), 0);
                    }
                    web.setFocusableInTouchMode(false);
                    focusHost.setTextInput(false);
                }
            });
        }
    }
}
