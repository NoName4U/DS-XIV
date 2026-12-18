package com.limelight.grid;

import android.content.Context;
import android.graphics.BitmapFactory;
import android.view.View;
import android.widget.ImageView;
import android.widget.ProgressBar;
import android.widget.TextView;

import com.limelight.AppView;
import com.limelight.LimeLog;
import com.limelight.R;
import com.limelight.grid.assets.CachedAppAssetLoader;
import com.limelight.grid.assets.DiskAssetLoader;
import com.limelight.grid.assets.MemoryAssetLoader;
import com.limelight.grid.assets.NetworkAssetLoader;
import com.limelight.nvstream.http.ComputerDetails;
import com.limelight.preferences.PreferenceConfiguration;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

@SuppressWarnings("unchecked")
public class AppGridAdapter extends GenericGridAdapter<AppView.AppObject> {
    private static final int ART_WIDTH_PX = 300;
    private static final int SMALL_WIDTH_DP = 100;
    private static final int LARGE_WIDTH_DP = 150;

    private final ComputerDetails computer;
    private final String uniqueId;
    private final boolean showHiddenApps;

    private CachedAppAssetLoader loader;
    private Set<Integer> hiddenAppIds = new HashSet<>();
    private ArrayList<AppView.AppObject> allApps = new ArrayList<>();

    public AppGridAdapter(Context context, PreferenceConfiguration prefs, ComputerDetails computer, String uniqueId, boolean showHiddenApps) {
        super(context, getLayoutIdForPreferences(prefs));

        this.computer = computer;
        this.uniqueId = uniqueId;
        this.showHiddenApps = showHiddenApps;

        updateLayoutWithPreferences(context, prefs);
    }

    public void updateHiddenApps(Set<Integer> newHiddenAppIds, boolean hideImmediately) {
        this.hiddenAppIds.clear();
        this.hiddenAppIds.addAll(newHiddenAppIds);

        if (hideImmediately) {
            // Reconstruct the itemList with the new hidden app set
            itemList.clear();
            for (AppView.AppObject app : allApps) {
                app.isHidden = hiddenAppIds.contains(app.app.getAppId());

                if (!app.isHidden || showHiddenApps) {
                    itemList.add(app);
                }
            }
        }
        else {
            // Just update the isHidden state to show the correct UI indication
            for (AppView.AppObject app : allApps) {
                app.isHidden = hiddenAppIds.contains(app.app.getAppId());
            }
        }

        notifyDataSetChanged();
    }

    private static int getLayoutIdForPreferences(PreferenceConfiguration prefs) {
        if (true) {
            return R.layout.dsx_app_item; // DS-XIV: glossy game tiles (see populateView)
        }
        if (prefs.smallIconMode) {
            return R.layout.app_grid_item_small;
        }
        else {
            return R.layout.app_grid_item;
        }
    }

    public void updateLayoutWithPreferences(Context context, PreferenceConfiguration prefs) {
        int dpi = context.getResources().getDisplayMetrics().densityDpi;
        int dp;

        if (prefs.smallIconMode) {
            dp = SMALL_WIDTH_DP;
        }
        else {
            dp = LARGE_WIDTH_DP;
        }

        double scalingDivisor = ART_WIDTH_PX / (dp * (dpi / 160.0));
        if (scalingDivisor < 1.0) {
            // We don't want to make them bigger before draw-time
            scalingDivisor = 1.0;
        }
        LimeLog.info("Art scaling divisor: " + scalingDivisor);

        if (loader != null) {
            // Cancel operations on the old loader
            cancelQueuedOperations();
        }

        this.loader = new CachedAppAssetLoader(computer, scalingDivisor,
                new NetworkAssetLoader(context, uniqueId),
                new MemoryAssetLoader(),
                new DiskAssetLoader(context),
                BitmapFactory.decodeResource(context.getResources(), R.drawable.no_app_image));

        // This will trigger the view to reload with the new layout
        setLayoutId(getLayoutIdForPreferences(prefs));
    }

    public void cancelQueuedOperations() {
        loader.cancelForegroundLoads();
        loader.cancelBackgroundLoads();
        loader.freeCacheMemory();
    }

    private static void sortList(List<AppView.AppObject> list) {
        Collections.sort(list, new Comparator<AppView.AppObject>() {
            @Override
            public int compare(AppView.AppObject lhs, AppView.AppObject rhs) {
                return lhs.app.getAppName().toLowerCase().compareTo(rhs.app.getAppName().toLowerCase());
            }
        });
    }

    public void addApp(AppView.AppObject app) {
        // Update hidden state
        app.isHidden = hiddenAppIds.contains(app.app.getAppId());

        // Always add the app to the all apps list
        allApps.add(app);
        sortList(allApps);

        // Add the app to the adapter data if it's not hidden
        if (showHiddenApps || !app.isHidden) {
            // Queue a request to fetch this bitmap into cache
            loader.queueCacheLoad(app.app);

            // Add the app to our sorted list
            itemList.add(app);
            sortList(itemList);
        }
    }

    public void removeApp(AppView.AppObject app) {
        itemList.remove(app);
        allApps.remove(app);
    }

    @Override
    public void clear() {
        super.clear();
        allApps.clear();
    }

    @Override
    public void populateView(View parentView, ImageView imgView, ProgressBar prgView, TextView txtView, ImageView overlayView, AppView.AppObject obj) {
        // DS-XIV: a glossy tile for each game instead of the PC's box art (Desktop: a monitor; FFXIV: the DS-XIV crystal)
        Context c = parentView.getContext();
        String name = obj.app.getAppName() == null ? "" : obj.app.getAppName();
        styleTile(c, imgView, name);
        txtView.setText(name);
        txtView.setTextColor(com.limelight.dsxiv.ui.Ui.INK);
        if (prgView != null) {
            prgView.setVisibility(View.GONE);
        }
        overlayView.setVisibility(View.GONE);
        TextView running = parentView.findViewById(R.id.dsx_running);
        if (running != null) {
            running.setBackground(com.limelight.dsxiv.ui.Ui.rounded(c, com.limelight.dsxiv.ui.Ui.GOOD, 9, 0));
            running.setVisibility(obj.isRunning ? View.VISIBLE : View.GONE);
        }
        parentView.setAlpha(obj.isHidden ? 0.40f : 1.0f);
    }

    /** the tile's color and picture for a game, by its name */
    public static void styleTile(Context c, ImageView img, String name) {
        String n = name.toLowerCase(java.util.Locale.ROOT);
        int palette;
        int icon;
        boolean mark = false;
        if (n.contains("final fantasy") || n.contains("ffxiv")) {
            palette = com.limelight.dsxiv.ui.Ui.BLUE;
            icon = R.drawable.dsx_mark;
            mark = true;
        } else if (n.contains("desktop")) {
            palette = com.limelight.dsxiv.ui.Ui.GRAY;
            icon = R.drawable.dsx_ic_monitor;
        } else if (n.contains("steam")) {
            palette = com.limelight.dsxiv.ui.Ui.PURPLE;
            icon = R.drawable.dsx_ic_controller;
        } else {
            int[] others = {com.limelight.dsxiv.ui.Ui.TEAL, com.limelight.dsxiv.ui.Ui.ORANGE, com.limelight.dsxiv.ui.Ui.PINK,
                    com.limelight.dsxiv.ui.Ui.YELLOW, com.limelight.dsxiv.ui.Ui.PURPLE};
            palette = others[Math.abs(n.hashCode() % others.length)];
            icon = R.drawable.dsx_ic_play;
        }
        img.setImageResource(icon);
        img.setImageTintList(mark ? null : android.content.res.ColorStateList.valueOf(0xFFFFFFFF));
        img.setScaleType(ImageView.ScaleType.FIT_CENTER);
        img.setBackground(com.limelight.dsxiv.ui.Ui.squircle(c, palette, 142));
        int pad = com.limelight.dsxiv.ui.Ui.dp(c, mark ? 26 : 38);
        img.setPadding(pad, pad, pad, pad);
        if (!com.limelight.dsxiv.ui.Ui.oled()) {
            com.limelight.dsxiv.ui.Ui.roundCorners(img, 142 * 0.3f);
            img.setClipToOutline(false);
            img.setElevation(com.limelight.dsxiv.ui.Ui.dp(c, 8));
        }
    }
}
