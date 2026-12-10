package com.limelight.dsxiv.ui;

import android.app.Activity;
import android.content.Context;
import android.os.Bundle;
import android.text.TextUtils;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.limelight.R;
import com.limelight.dsxiv.CompanionConfig;
import com.limelight.dsxiv.CompanionView;

/**
 * The companion (the XIV Duo plugin's page) on its own, without a stream: the Companion button on the home screen.
 * Handy to check it works, or to use the companion while playing on the PC itself.
 */
public class CompanionActivity extends Activity {
    public static final String EXTRA_HOST = "host";
    private CompanionView view;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        Context c = this;
        String host = getIntent().getStringExtra(EXTRA_HOST);
        if (TextUtils.isEmpty(host)) {
            // no PC picked on the home screen yet: the paired PC's home address
            com.limelight.dsxiv.DesktopLink link = new com.limelight.dsxiv.DesktopLink(c);
            if (link.isPaired() && !link.lanAddress().isEmpty()) {
                host = link.lanAddress();
            }
        }
        String url = CompanionConfig.read(c).urlFor(host);

        LinearLayout root = Ui.column(c, 0);
        root.setBackgroundColor(Ui.BG);
        root.setFitsSystemWindows(true);
        LinearLayout bar = Ui.row(c, 10);
        bar.setBackgroundColor(Ui.SIDE);
        bar.setPadding(Ui.dp(c, 10), Ui.dp(c, 8), Ui.dp(c, 14), Ui.dp(c, 8));
        bar.addView(Ui.iconButton(c, R.drawable.dsx_ic_chevron_left, "Back", new Runnable() {
            @Override
            public void run() {
                finish();
            }
        }));
        LinearLayout words = Ui.column(c, 0);
        words.addView(Ui.title(c, "Companion", 17));
        // the PC's name, not the plugin's address (that only matters when something's wrong, and the waiting screen says so)
        com.limelight.dsxiv.DesktopLink pcLink = new com.limelight.dsxiv.DesktopLink(c);
        String pcName = host != null && pcLink.useFor(host, null) ? pcLink.pcName() : "";
        TextView where = Ui.muted(c, url == null ? "No PC yet" : pcName.isEmpty() ? "Your PC" : pcName, 12);
        where.setSingleLine(true);
        where.setEllipsize(TextUtils.TruncateAt.MIDDLE);
        words.addView(where);
        bar.addView(words, Ui.weight(1));
        root.addView(bar, Ui.fillWidth());

        view = new CompanionView(c, url, new CompanionView.FocusHost() {
            @Override
            public void setTextInput(boolean on) {
                // this screen has nothing else that takes keys
            }
        }, null);
        root.addView(view, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1));
        setContentView(root);
    }

    @Override
    protected void onDestroy() {
        if (view != null) {
            view.destroy();
            view = null;
        }
        super.onDestroy();
    }
}
