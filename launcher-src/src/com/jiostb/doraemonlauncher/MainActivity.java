package com.jiostb.doraemonlauncher;

import android.app.Activity;
import android.content.BroadcastReceiver;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Outline;
import android.graphics.Paint;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.net.ConnectivityManager;
import android.net.Network;
import android.net.NetworkCapabilities;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewOutlineProvider;
import android.view.animation.DecelerateInterpolator;
import android.view.animation.OvershootInterpolator;
import android.widget.FrameLayout;
import android.widget.GridLayout;
import android.widget.HorizontalScrollView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextClock;
import android.widget.TextView;
import android.widget.Toast;

import java.io.File;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Doraemon Minimal TV Launcher - Lightweight native Android TV Home UI.
 * Built for 1920x1080 2GB RAM Android TV STBs with zero paywall dependencies.
 */
public class MainActivity extends Activity {
    private static final String PREFS = "doraemon_ui_prefs";
    private static final String KEY_WALLPAPER = "wallpaper_key";
    private static final String KEY_PINNED = "pinned_pkgs";
    private static final String KEY_PARTICLES = "particles_enabled";
    private static final String CUSTOM_WALL_DIR = "/sdcard/Pictures/doraemon";

    private static final List<String> DEFAULT_DOCK_ORDER = Arrays.asList(
            "in.startv.hotstar",
            "io.gh.reisxd.tizentube.cobalt",
            "com.netflix.ninja",
            "com.amazon.amazonvideo.livingroom",
            "com.jiotv.sonyliv",
            "com.zee5.aosp",
            "org.videolan.vlc",
            "org.courville.nova",
            "com.jio.media.jiotvplus",
            "com.limelight"
    );

    private static final class AppEntry {
        final String pkg;
        final String label;
        final Intent launchIntent;
        final Drawable displayDrawable;
        final boolean isWideBanner;

        AppEntry(String pkg, String label, Intent launchIntent, Drawable displayDrawable, boolean isWideBanner) {
            this.pkg = pkg;
            this.label = label;
            this.launchIntent = launchIntent;
            this.displayDrawable = displayDrawable;
            this.isWideBanner = isWideBanner;
        }
    }

    private SharedPreferences prefs;
    private final Handler uiHandler = new Handler(Looper.getMainLooper());
    private final Map<String, AppEntry> allAppsMap = new LinkedHashMap<>();
    private final List<String> pinnedPackages = new ArrayList<>();
    private final List<View> dockTiles = new ArrayList<>();

    private View headerBar;
    private View dockShell;
    private ImageView wallpaperView;
    private Bitmap activeWallpaperBitmap;
    private AmbientParticlesView particlesView;
    private TextView netStatusText;
    private View netDotView;
    private HorizontalScrollView dockScroll;
    private LinearLayout dockRow;
    private FrameLayout drawerOverlay;
    private GridLayout drawerGrid;
    private ScrollView drawerScroll;
    private FrameLayout quickMenuOverlay;
    private LinearLayout quickMenuList;
    private TextView quickMenuSubtitle;

    private String focusedDockPkg = null;
    private String contextTargetPkg = null;
    private boolean drawerVisible = false;
    private boolean quickMenuVisible = false;
    private float density = 2.0f;

    private final BroadcastReceiver pkgReceiver = new BroadcastReceiver() {
        @Override
        public void onReceive(Context context, Intent intent) {
            reloadAppsAndRender();
        }
    };

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        density = getResources().getDisplayMetrics().density;
        prefs = getSharedPreferences(PREFS, MODE_PRIVATE);

        buildRootLayout();
        applyWallpaperSelection(prefs.getString(KEY_WALLPAPER, "preset:midnight"));
        particlesView.setParticlesEnabled(prefs.getBoolean(KEY_PARTICLES, true));
        reloadAppsAndRender();
        updateNetworkBadge();

        IntentFilter pkgFilter = new IntentFilter();
        pkgFilter.addAction(Intent.ACTION_PACKAGE_ADDED);
        pkgFilter.addAction(Intent.ACTION_PACKAGE_REMOVED);
        pkgFilter.addAction(Intent.ACTION_PACKAGE_CHANGED);
        pkgFilter.addDataScheme("package");
        registerReceiver(pkgReceiver, pkgFilter);
    }

    @Override
    protected void onResume() {
        super.onResume();
        updateNetworkBadge();
        if (particlesView != null && prefs.getBoolean(KEY_PARTICLES, true) && !drawerVisible && !quickMenuVisible) {
            particlesView.setParticlesEnabled(true);
        }
    }

    @Override
    protected void onPause() {
        if (particlesView != null) {
            particlesView.setParticlesEnabled(false);
        }
        super.onPause();
    }

    @Override
    protected void onDestroy() {
        try {
            unregisterReceiver(pkgReceiver);
        } catch (IllegalArgumentException ignored) {
        }
        if (activeWallpaperBitmap != null && !activeWallpaperBitmap.isRecycled()) {
            activeWallpaperBitmap.recycle();
            activeWallpaperBitmap = null;
        }
        super.onDestroy();
    }

    private int dp(int value) {
        return Math.round(value * density);
    }

    private void buildRootLayout() {
        FrameLayout root = new FrameLayout(this);
        root.setBackgroundColor(0xFF060B18);

        // 1. Full-bleed Wallpaper Layer
        wallpaperView = new ImageView(this);
        wallpaperView.setScaleType(ImageView.ScaleType.CENTER_CROP);
        root.addView(wallpaperView, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        // 2. Subtle Edge Scrims (top-right clock clarity + clean bottom dock contrast)
        View scrim = new View(this) {
            private final Paint p = new Paint();
            private LinearGradient bottomGrad;
            private LinearGradient topGrad;

            @Override
            protected void onSizeChanged(int w, int h, int oldw, int oldh) {
                super.onSizeChanged(w, h, oldw, oldh);
                bottomGrad = new LinearGradient(0, h * 0.60f, 0, h,
                        new int[]{0x00050A16, 0x80050A16, 0xDF040812},
                        new float[]{0f, 0.5f, 1f}, Shader.TileMode.CLAMP);
                topGrad = new LinearGradient(0, 0, 0, h * 0.22f,
                        new int[]{0x75040812, 0x00040812},
                        new float[]{0f, 1f}, Shader.TileMode.CLAMP);
            }

            @Override
            protected void onDraw(Canvas canvas) {
                if (bottomGrad != null) {
                    p.setShader(bottomGrad);
                    canvas.drawRect(0, getHeight() * 0.60f, getWidth(), getHeight(), p);
                }
                if (topGrad != null) {
                    p.setShader(topGrad);
                    canvas.drawRect(0, 0, getWidth(), getHeight() * 0.22f, p);
                }
            }
        };
        root.addView(scrim, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        // 3. Ambient Starlight Motes
        particlesView = new AmbientParticlesView(this);
        root.addView(particlesView, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        // 4. Top Status Header (Left pill + Right digital clock)
        buildTopBar(root);

        // 5. Bottom Floating Frosted Dock
        buildBottomDock(root);

        // 6. All-Apps Slide-Up Glass Drawer
        buildDrawerOverlay(root);

        // 7. Quick Theme & App Action Menu
        buildQuickMenuOverlay(root);

        setContentView(root);
    }

    private void buildTopBar(FrameLayout root) {
        FrameLayout header = new FrameLayout(this);
        headerBar = header;
        FrameLayout.LayoutParams headerLp = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.TOP);
        headerLp.setMargins(dp(42), dp(20), dp(42), 0);

        // Left pill: mini Doraemon bell dot + DORA TV + Wi-Fi indicator
        LinearLayout leftPill = new LinearLayout(this);
        leftPill.setOrientation(LinearLayout.HORIZONTAL);
        leftPill.setGravity(Gravity.CENTER_VERTICAL);
        leftPill.setPadding(dp(14), dp(7), dp(14), dp(7));
        GradientDrawable leftBg = new GradientDrawable();
        leftBg.setColor(0x73091224);
        leftBg.setCornerRadius(dp(18));
        leftBg.setStroke(dp(1), 0x29FFFFFF);
        leftPill.setBackground(leftBg);

        View bellAccent = new View(this);
        GradientDrawable bellDot = new GradientDrawable();
        bellDot.setShape(GradientDrawable.OVAL);
        bellDot.setColor(0xFF00B4FF);
        bellAccent.setBackground(bellDot);
        LinearLayout.LayoutParams bellLp = new LinearLayout.LayoutParams(dp(8), dp(8));
        bellLp.rightMargin = dp(8);
        leftPill.addView(bellAccent, bellLp);

        TextView brand = new TextView(this);
        brand.setText("DORA TV");
        brand.setTextSize(11f);
        brand.setSingleLine(true);
        brand.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        brand.setLetterSpacing(0.14f);
        brand.setTextColor(0xFFEAF6FF);
        leftPill.addView(brand);

        View sep = new View(this);
        sep.setBackgroundColor(0x33FFFFFF);
        LinearLayout.LayoutParams sepLp = new LinearLayout.LayoutParams(dp(1), dp(11));
        sepLp.leftMargin = dp(10);
        sepLp.rightMargin = dp(10);
        leftPill.addView(sep, sepLp);

        netDotView = new View(this);
        GradientDrawable netBg = new GradientDrawable();
        netBg.setShape(GradientDrawable.OVAL);
        netBg.setColor(0xFF2ED573);
        netDotView.setBackground(netBg);
        LinearLayout.LayoutParams dotLp = new LinearLayout.LayoutParams(dp(6), dp(6));
        dotLp.rightMargin = dp(6);
        leftPill.addView(netDotView, dotLp);

        netStatusText = new TextView(this);
        netStatusText.setText("Online");
        netStatusText.setTextSize(10.5f);
        netStatusText.setSingleLine(true);
        netStatusText.setTextColor(0xCCBFD7F0);
        leftPill.addView(netStatusText);

        header.addView(leftPill, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.START | Gravity.TOP));

        // Right pill: crisp single-line digital clock + subtle remote hint
        LinearLayout rightBox = new LinearLayout(this);
        rightBox.setOrientation(LinearLayout.VERTICAL);
        rightBox.setGravity(Gravity.END);

        LinearLayout clockPill = new LinearLayout(this);
        clockPill.setOrientation(LinearLayout.HORIZONTAL);
        clockPill.setGravity(Gravity.CENTER_VERTICAL);
        clockPill.setPadding(dp(16), dp(9), dp(16), dp(9));
        GradientDrawable clockBg = new GradientDrawable();
        clockBg.setColor(0x73091224);
        clockBg.setCornerRadius(dp(18));
        clockBg.setStroke(dp(1), 0x26FFFFFF);
        clockPill.setBackground(clockBg);

        TextClock clock = new TextClock(this);
        clock.setFormat12Hour("hh:mm");
        clock.setFormat24Hour("HH:mm");
        clock.setTextSize(17f);
        clock.setSingleLine(true);
        clock.setMinHeight(dp(24));
        clock.setGravity(Gravity.CENTER_VERTICAL);
        clock.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        clock.setTextColor(0xFFF4FAFF);
        clockPill.addView(clock, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        TextClock dateInfo = new TextClock(this);
        dateInfo.setFormat12Hour("  a  •  EEE, d MMM");
        dateInfo.setFormat24Hour("  EEE, d MMM");
        dateInfo.setTextSize(10.5f);
        dateInfo.setSingleLine(true);
        dateInfo.setMinHeight(dp(24));
        dateInfo.setGravity(Gravity.CENTER_VERTICAL);
        dateInfo.setTypeface(Typeface.create("sans-serif", Typeface.NORMAL));
        dateInfo.setTextColor(0xCCB4D2F4);
        LinearLayout.LayoutParams dateLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        clockPill.addView(dateInfo, dateLp);

        rightBox.addView(clockPill, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        TextView hint = new TextView(this);
        hint.setText("▲ Theme   ▼ All Apps   ≡ Hold OK");
        hint.setTextSize(9.5f);
        hint.setSingleLine(true);
        hint.setLetterSpacing(0.05f);
        hint.setTextColor(0x99CBE2FA);
        LinearLayout.LayoutParams hintLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        hintLp.topMargin = dp(5);
        hintLp.rightMargin = dp(6);
        rightBox.addView(hint, hintLp);

        header.addView(rightBox, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.END | Gravity.TOP));

        root.addView(header, headerLp);
    }

    private void buildBottomDock(FrameLayout root) {
        LinearLayout shell = new LinearLayout(this);
        dockShell = shell;
        shell.setOrientation(LinearLayout.VERTICAL);
        shell.setGravity(Gravity.CENTER_HORIZONTAL);
        GradientDrawable shellBg = new GradientDrawable();
        shellBg.setColor(0x9E091122);
        shellBg.setCornerRadius(dp(22));
        shellBg.setStroke(dp(1), 0x2EFFFFFF);
        shell.setBackground(shellBg);
        shell.setPadding(dp(14), dp(12), dp(14), dp(10));

        dockScroll = new HorizontalScrollView(this);
        dockScroll.setHorizontalScrollBarEnabled(false);
        dockScroll.setClipToPadding(false);
        dockScroll.setClipChildren(false);
        dockScroll.setFocusable(false);

        dockRow = new LinearLayout(this);
        dockRow.setOrientation(LinearLayout.HORIZONTAL);
        dockRow.setGravity(Gravity.CENTER_VERTICAL);
        dockRow.setClipToPadding(false);
        dockRow.setClipChildren(false);
        dockRow.setPadding(dp(6), dp(6), dp(6), dp(4));

        dockScroll.addView(dockRow, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        shell.addView(dockScroll, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        FrameLayout.LayoutParams dockLp = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT,
                Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL);
        dockLp.leftMargin = dp(32);
        dockLp.rightMargin = dp(32);
        dockLp.bottomMargin = dp(22);
        root.addView(shell, dockLp);
    }

    private void buildDrawerOverlay(FrameLayout root) {
        drawerOverlay = new FrameLayout(this);
        drawerOverlay.setBackgroundColor(0xF5050A17);
        drawerOverlay.setVisibility(View.GONE);
        drawerOverlay.setClickable(true);

        LinearLayout container = new LinearLayout(this);
        container.setOrientation(LinearLayout.VERTICAL);
        container.setPadding(dp(56), dp(36), dp(56), dp(28));

        LinearLayout titleBar = new LinearLayout(this);
        titleBar.setOrientation(LinearLayout.HORIZONTAL);
        titleBar.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams tbLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        tbLp.bottomMargin = dp(18);

        TextView drawerTitle = new TextView(this);
        drawerTitle.setText("All Applications");
        drawerTitle.setTextSize(20f);
        drawerTitle.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        drawerTitle.setTextColor(0xFFF2F8FF);
        titleBar.addView(drawerTitle, new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        TextView drawerHint = new TextView(this);
        drawerHint.setText("Hold OK to Pin/Manage  •  BACK to Close");
        drawerHint.setTextSize(11f);
        drawerHint.setTextColor(0x998EB8E5);
        titleBar.addView(drawerHint);

        container.addView(titleBar, tbLp);

        drawerScroll = new ScrollView(this);
        drawerScroll.setVerticalScrollBarEnabled(false);
        drawerScroll.setClipToPadding(false);
        drawerGrid = new GridLayout(this);
        drawerGrid.setColumnCount(5);
        drawerGrid.setUseDefaultMargins(false);
        drawerGrid.setClipChildren(false);
        drawerGrid.setClipToPadding(false);
        drawerGrid.setPadding(dp(8), dp(8), dp(8), dp(24));

        drawerScroll.addView(drawerGrid, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        container.addView(drawerScroll, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        drawerOverlay.addView(container, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        root.addView(drawerOverlay, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
    }

    private void buildQuickMenuOverlay(FrameLayout root) {
        quickMenuOverlay = new FrameLayout(this);
        quickMenuOverlay.setBackgroundColor(0xB8040814);
        quickMenuOverlay.setVisibility(View.GONE);
        quickMenuOverlay.setClickable(true);

        LinearLayout modal = new LinearLayout(this);
        modal.setOrientation(LinearLayout.VERTICAL);
        modal.setPadding(dp(26), dp(22), dp(26), dp(22));
        GradientDrawable modalBg = new GradientDrawable();
        modalBg.setColor(0xF50B1428);
        modalBg.setCornerRadius(dp(20));
        modalBg.setStroke(dp(1), 0x5500B4FF);
        modal.setBackground(modalBg);

        TextView title = new TextView(this);
        title.setText("Doraemon TV Control");
        title.setTextSize(17f);
        title.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        title.setTextColor(0xFFF4FAFF);
        modal.addView(title);

        quickMenuSubtitle = new TextView(this);
        quickMenuSubtitle.setText("Theme, Wallpaper & Dock Manager");
        quickMenuSubtitle.setTextSize(11f);
        quickMenuSubtitle.setTextColor(0xAA88B8E8);
        LinearLayout.LayoutParams subLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        subLp.topMargin = dp(2);
        subLp.bottomMargin = dp(14);
        modal.addView(quickMenuSubtitle, subLp);

        ScrollView scroll = new ScrollView(this);
        scroll.setVerticalScrollBarEnabled(false);
        quickMenuList = new LinearLayout(this);
        quickMenuList.setOrientation(LinearLayout.VERTICAL);
        scroll.addView(quickMenuList);
        modal.addView(scroll, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        FrameLayout.LayoutParams modalLp = new FrameLayout.LayoutParams(
                dp(390), ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.CENTER);
        modalLp.topMargin = dp(28);
        modalLp.bottomMargin = dp(28);
        quickMenuOverlay.addView(modal, modalLp);
        root.addView(quickMenuOverlay, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
    }

    private void reloadAppsAndRender() {
        PackageManager pm = getPackageManager();
        allAppsMap.clear();
        Map<String, Intent> candidateIntents = new HashMap<>();

        Intent tvIntent = new Intent(Intent.ACTION_MAIN);
        tvIntent.addCategory(Intent.CATEGORY_LEANBACK_LAUNCHER);
        for (ResolveInfo ri : pm.queryIntentActivities(tvIntent, 0)) {
            if (ri.activityInfo != null) {
                String pkg = ri.activityInfo.packageName;
                if (!pkg.equals(getPackageName())) {
                    Intent launch = pm.getLeanbackLaunchIntentForPackage(pkg);
                    if (launch != null) {
                        candidateIntents.put(pkg, launch);
                    }
                }
            }
        }

        Intent mobileIntent = new Intent(Intent.ACTION_MAIN);
        mobileIntent.addCategory(Intent.CATEGORY_LAUNCHER);
        for (ResolveInfo ri : pm.queryIntentActivities(mobileIntent, 0)) {
            if (ri.activityInfo != null) {
                String pkg = ri.activityInfo.packageName;
                if (!pkg.equals(getPackageName()) && !candidateIntents.containsKey(pkg)) {
                    Intent launch = pm.getLaunchIntentForPackage(pkg);
                    if (launch != null) {
                        candidateIntents.put(pkg, launch);
                    }
                }
            }
        }

        // Ensure Android Settings is always reachable even if OEM hides category
        if (!candidateIntents.containsKey("com.android.tv.settings")) {
            Intent settingsIntent = new Intent(Settings.ACTION_SETTINGS);
            settingsIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            candidateIntents.put("com.android.tv.settings", settingsIntent);
        }

        List<AppEntry> entries = new ArrayList<>();
        for (Map.Entry<String, Intent> item : candidateIntents.entrySet()) {
            String pkg = item.getKey();
            try {
                CharSequence lblSeq = pm.getApplicationLabel(pm.getApplicationInfo(pkg, 0));
                String label = cleanAppLabel(pkg, lblSeq != null ? lblSeq.toString() : pkg);
                Drawable banner = pm.getApplicationBanner(pkg);
                boolean wide = (banner != null);
                Drawable drawable = wide ? banner : pm.getApplicationIcon(pkg);
                entries.add(new AppEntry(pkg, label, item.getValue(), drawable, wide));
            } catch (PackageManager.NameNotFoundException ignored) {
            }
        }

        Collections.sort(entries, new Comparator<AppEntry>() {
            @Override
            public int compare(AppEntry a, AppEntry b) {
                return a.label.compareToIgnoreCase(b.label);
            }
        });
        for (AppEntry e : entries) {
            allAppsMap.put(e.pkg, e);
        }

        loadPinnedOrder();
        renderDock();
        renderDrawer();
    }

    private String cleanAppLabel(String pkg, String raw) {
        if ("io.gh.reisxd.tizentube.cobalt".equals(pkg)) return "YouTube";
        if ("com.limelight".equals(pkg)) return "Moonlight";
        if ("org.courville.nova".equals(pkg)) return "Nova Player";
        if ("org.videolan.vlc".equals(pkg)) return "VLC";
        if ("com.lonelycatgames.Xplore".equals(pkg)) return "X-plore";
        if ("com.android.tv.settings".equals(pkg)) return "Settings";
        return raw;
    }

    private void loadPinnedOrder() {
        pinnedPackages.clear();
        String saved = prefs.getString(KEY_PINNED, null);
        if (!TextUtils.isEmpty(saved)) {
            for (String s : saved.split(",")) {
                String trimmed = s.trim();
                if (!trimmed.isEmpty() && allAppsMap.containsKey(trimmed) && !pinnedPackages.contains(trimmed)) {
                    pinnedPackages.add(trimmed);
                }
            }
        }
        if (pinnedPackages.isEmpty()) {
            for (String defPkg : DEFAULT_DOCK_ORDER) {
                if (allAppsMap.containsKey(defPkg) && pinnedPackages.size() < 7) {
                    pinnedPackages.add(defPkg);
                }
            }
            if (pinnedPackages.isEmpty()) {
                for (String pkg : allAppsMap.keySet()) {
                    pinnedPackages.add(pkg);
                    if (pinnedPackages.size() >= 7) break;
                }
            }
            savePinnedOrder();
        }
    }

    private void savePinnedOrder() {
        prefs.edit().putString(KEY_PINNED, TextUtils.join(",", pinnedPackages)).apply();
    }

    private void renderDock() {
        dockRow.removeAllViews();
        dockTiles.clear();

        for (int i = 0; i < pinnedPackages.size(); i++) {
            final String pkg = pinnedPackages.get(i);
            final AppEntry entry = allAppsMap.get(pkg);
            if (entry == null) continue;
            View tile = createTileView(entry, false, false);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            lp.leftMargin = dp(5);
            lp.rightMargin = dp(5);
            dockRow.addView(tile, lp);
            dockTiles.add(tile);
        }

        // Fixed "All Apps" tile at end of dock
        View allAppsTile = createTileView(
                new AppEntry("__ALL_APPS__", "All Apps", null, getDrawable(R.drawable.ic_all_apps), false),
                true, false);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.leftMargin = dp(5);
        lp.rightMargin = dp(5);
        dockRow.addView(allAppsTile, lp);
        dockTiles.add(allAppsTile);

        if (!dockTiles.isEmpty()) {
            dockTiles.get(0).post(new Runnable() {
                @Override
                public void run() {
                    if (!dockTiles.isEmpty() && !drawerVisible && !quickMenuVisible) {
                        dockTiles.get(0).requestFocus();
                    }
                }
            });
        }
    }

    private void renderDrawer() {
        drawerGrid.removeAllViews();
        for (final AppEntry entry : allAppsMap.values()) {
            View tile = createTileView(entry, false, true);
            GridLayout.LayoutParams gp = new GridLayout.LayoutParams();
            gp.width = 0;
            gp.columnSpec = GridLayout.spec(GridLayout.UNDEFINED, 1f);
            gp.setMargins(dp(8), dp(8), dp(8), dp(10));
            drawerGrid.addView(tile, gp);
        }
    }

    private View createTileView(final AppEntry entry, final boolean isAllAppsTile, final boolean inDrawer) {
        final int cardW = inDrawer ? dp(138) : dp(88);
        final int cardH = inDrawer ? dp(78) : dp(51);

        final LinearLayout wrapper = new LinearLayout(this);
        wrapper.setOrientation(LinearLayout.VERTICAL);
        wrapper.setGravity(Gravity.CENTER_HORIZONTAL);
        wrapper.setFocusable(true);
        wrapper.setFocusableInTouchMode(false);
        wrapper.setClickable(true);
        wrapper.setClipChildren(false);
        wrapper.setClipToPadding(false);
        wrapper.setTag(entry.pkg);

        final FrameLayout cardBox = new FrameLayout(this);
        final GradientDrawable cardBg = new GradientDrawable();
        cardBg.setCornerRadius(dp(12));
        cardBg.setColor(isAllAppsTile ? 0xCC12203A : 0xD90E162B);
        cardBg.setStroke(dp(1), 0x2EFFFFFF);
        cardBox.setBackground(cardBg);

        cardBox.setOutlineProvider(new ViewOutlineProvider() {
            @Override
            public void getOutline(View view, Outline outline) {
                outline.setRoundRect(0, 0, view.getWidth(), view.getHeight(), dp(12));
            }
        });
        cardBox.setClipToOutline(true);

        ImageView iconView = new ImageView(this);
        iconView.setImageDrawable(entry.displayDrawable);
        if (entry.isWideBanner && !isAllAppsTile) {
            iconView.setScaleType(ImageView.ScaleType.CENTER_CROP);
            cardBox.addView(iconView, new FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        } else {
            iconView.setScaleType(ImageView.ScaleType.FIT_CENTER);
            int pad = isAllAppsTile ? dp(14) : dp(10);
            FrameLayout.LayoutParams icLp = new FrameLayout.LayoutParams(
                    cardH - pad, cardH - pad, Gravity.CENTER);
            cardBox.addView(iconView, icLp);
        }

        // Subtle inner rim overlay for unified sleek look across bright banners
        final View focusRim = new View(this);
        final GradientDrawable rimBg = new GradientDrawable();
        rimBg.setCornerRadius(dp(12));
        rimBg.setColor(Color.TRANSPARENT);
        rimBg.setStroke(dp(2), 0x0000A8FF);
        focusRim.setBackground(rimBg);
        cardBox.addView(focusRim, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        LinearLayout.LayoutParams boxLp = new LinearLayout.LayoutParams(cardW, cardH);
        wrapper.addView(cardBox, boxLp);

        final TextView labelView = new TextView(this);
        labelView.setText(entry.label);
        labelView.setTextSize(inDrawer ? 11.5f : 10f);
        labelView.setSingleLine(true);
        labelView.setEllipsize(TextUtils.TruncateAt.END);
        labelView.setGravity(Gravity.CENTER);
        labelView.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        labelView.setTextColor(0x99C8DCF2);
        LinearLayout.LayoutParams lblLp = new LinearLayout.LayoutParams(cardW + dp(10), ViewGroup.LayoutParams.WRAP_CONTENT);
        lblLp.topMargin = dp(5);
        wrapper.addView(labelView, lblLp);

        wrapper.setAlpha(inDrawer ? 0.90f : 0.86f);

        wrapper.setOnFocusChangeListener(new View.OnFocusChangeListener() {
            @Override
            public void onFocusChange(View v, boolean hasFocus) {
                if (hasFocus) {
                    if (!inDrawer) focusedDockPkg = entry.pkg;
                    v.animate().scaleX(1.13f).scaleY(1.13f).setDuration(170L)
                            .setInterpolator(new OvershootInterpolator(1.25f)).start();
                    v.setAlpha(1.0f);
                    rimBg.setStroke(dp(3), 0xFF00B4FF);
                    cardBg.setStroke(dp(2), 0xFF7CE0FF);
                    labelView.setTextColor(0xFFFFFFFF);
                    v.setElevation(dp(10));
                    if (!inDrawer) ensureDockVisible(v);
                } else {
                    v.animate().scaleX(1.0f).scaleY(1.0f).setDuration(140L)
                            .setInterpolator(new DecelerateInterpolator()).start();
                    v.setAlpha(inDrawer ? 0.90f : 0.86f);
                    rimBg.setStroke(dp(2), 0x0000A8FF);
                    cardBg.setStroke(dp(1), 0x2EFFFFFF);
                    labelView.setTextColor(0x99C8DCF2);
                    v.setElevation(0f);
                }
            }
        });

        wrapper.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                if (isAllAppsTile) {
                    openDrawer();
                } else {
                    launchApp(entry);
                }
            }
        });

        wrapper.setOnLongClickListener(new View.OnLongClickListener() {
            @Override
            public boolean onLongClick(View v) {
                if (!isAllAppsTile) {
                    openQuickMenu(entry.pkg);
                    return true;
                }
                return false;
            }
        });

        return wrapper;
    }

    private void ensureDockVisible(final View tile) {
        dockScroll.post(new Runnable() {
            @Override
            public void run() {
                int targetX = tile.getLeft() - (dockScroll.getWidth() - tile.getWidth()) / 2;
                dockScroll.smoothScrollTo(Math.max(0, targetX), 0);
            }
        });
    }

    private void launchApp(AppEntry entry) {
        try {
            Intent i = new Intent(entry.launchIntent);
            i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            startActivity(i);
            if (drawerVisible) closeDrawer(false);
        } catch (Exception ex) {
            Toast.makeText(this, "Cannot open " + entry.label, Toast.LENGTH_SHORT).show();
        }
    }

    private void openDrawer() {
        drawerVisible = true;
        particlesView.setParticlesEnabled(false);
        if (headerBar != null) headerBar.animate().alpha(0f).setDuration(140L).start();
        if (dockShell != null) dockShell.animate().alpha(0f).setDuration(140L).start();
        drawerOverlay.setAlpha(0f);
        drawerOverlay.setVisibility(View.VISIBLE);
        drawerOverlay.animate().alpha(1f).setDuration(180L).start();
        if (drawerGrid.getChildCount() > 0) {
            drawerGrid.getChildAt(0).post(new Runnable() {
                @Override
                public void run() {
                    drawerGrid.getChildAt(0).requestFocus();
                }
            });
        }
    }

    private void closeDrawer(boolean restoreDockFocus) {
        drawerVisible = false;
        if (headerBar != null) headerBar.animate().alpha(1f).setDuration(180L).start();
        if (dockShell != null) dockShell.animate().alpha(1f).setDuration(180L).start();
        drawerOverlay.animate().alpha(0f).setDuration(150L).withEndAction(new Runnable() {
            @Override
            public void run() {
                drawerOverlay.setVisibility(View.GONE);
            }
        }).start();
        if (prefs.getBoolean(KEY_PARTICLES, true)) {
            particlesView.setParticlesEnabled(true);
        }
        if (restoreDockFocus) focusDock();
    }

    private void openQuickMenu(String targetPkg) {
        contextTargetPkg = targetPkg;
        quickMenuVisible = true;
        quickMenuList.removeAllViews();

        AppEntry target = (targetPkg != null && !"__ALL_APPS__".equals(targetPkg))
                ? allAppsMap.get(targetPkg) : null;
        if (target != null) {
            quickMenuSubtitle.setText("App: " + target.label + "  •  Theme & Wallpaper");
        } else {
            quickMenuSubtitle.setText("Doraemon Theme, Wallpaper & Settings");
        }

        // Wallpaper options
        addMenuButton("Wallpaper: Midnight Rooftop", new Runnable() {
            @Override public void run() { selectWallpaper("preset:midnight"); }
        });
        addMenuButton("Wallpaper: Sakura Anywhere Door", new Runnable() {
            @Override public void run() { selectWallpaper("preset:sakura"); }
        });
        addMenuButton("Wallpaper: Neon Blueprint", new Runnable() {
            @Override public void run() { selectWallpaper("preset:blueprint"); }
        });

        // Extra user images from /sdcard/Pictures/doraemon/ (skip bundled defaults)
        File customDir = new File(CUSTOM_WALL_DIR);
        File[] files = customDir.isDirectory() ? customDir.listFiles() : null;
        if (files != null) {
            Arrays.sort(files);
            for (final File f : files) {
                String n = f.getName().toLowerCase();
                if ("wall_midnight.jpg".equals(n) || "wall_sakura.jpg".equals(n) || "wall_blueprint.jpg".equals(n)) {
                    continue;
                }
                if (f.isFile() && (n.endsWith(".jpg") || n.endsWith(".jpeg") || n.endsWith(".png") || n.endsWith(".webp"))) {
                    addMenuButton("Custom: " + f.getName(), new Runnable() {
                        @Override public void run() { selectWallpaper("file:" + f.getAbsolutePath()); }
                    });
                }
            }
        }

        boolean pOn = prefs.getBoolean(KEY_PARTICLES, true);
        addMenuButton("Starlight Particles: " + (pOn ? "ON" : "OFF"), new Runnable() {
            @Override
            public void run() {
                boolean next = !prefs.getBoolean(KEY_PARTICLES, true);
                prefs.edit().putBoolean(KEY_PARTICLES, next).apply();
                particlesView.setParticlesEnabled(next);
                closeQuickMenu();
            }
        });

        if (target != null) {
            final String pkg = target.pkg;
            final int idx = pinnedPackages.indexOf(pkg);
            if (idx >= 0) {
                if (idx > 0) {
                    addMenuButton("Move Left on Dock", new Runnable() {
                        @Override
                        public void run() {
                            Collections.swap(pinnedPackages, idx, idx - 1);
                            savePinnedOrder();
                            renderDock();
                            closeQuickMenu();
                        }
                    });
                }
                if (idx < pinnedPackages.size() - 1) {
                    addMenuButton("Move Right on Dock", new Runnable() {
                        @Override
                        public void run() {
                            Collections.swap(pinnedPackages, idx, idx + 1);
                            savePinnedOrder();
                            renderDock();
                            closeQuickMenu();
                        }
                    });
                }
                addMenuButton("Remove from Main Dock", new Runnable() {
                    @Override
                    public void run() {
                        pinnedPackages.remove(pkg);
                        savePinnedOrder();
                        renderDock();
                        closeQuickMenu();
                    }
                });
            } else {
                addMenuButton("Pin to Main Dock", new Runnable() {
                    @Override
                    public void run() {
                        pinnedPackages.add(pkg);
                        savePinnedOrder();
                        renderDock();
                        closeQuickMenu();
                    }
                });
            }

            addMenuButton("App Info / Force Stop", new Runnable() {
                @Override
                public void run() {
                    closeQuickMenu();
                    try {
                        Intent info = new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                                Uri.parse("package:" + pkg));
                        info.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                        startActivity(info);
                    } catch (Exception ignored) {
                    }
                }
            });
        }

        addMenuButton("Start Ambient Screensaver", new Runnable() {
            @Override
            public void run() {
                closeQuickMenu();
                try {
                    startActivity(new Intent("android.settings.DREAM_SETTINGS")
                            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
                } catch (Exception e) {
                    try {
                        Intent somn = new Intent(Intent.ACTION_MAIN);
                        somn.setClassName("com.android.systemui", "com.android.systemui.Somnambulator");
                        somn.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                        startActivity(somn);
                    } catch (Exception ignored) {
                    }
                }
            }
        });

        addMenuButton("Android TV Settings", new Runnable() {
            @Override
            public void run() {
                closeQuickMenu();
                try {
                    startActivity(new Intent(Settings.ACTION_SETTINGS)
                            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
                } catch (Exception ignored) {
                }
            }
        });

        quickMenuOverlay.setAlpha(0f);
        quickMenuOverlay.setVisibility(View.VISIBLE);
        quickMenuOverlay.animate().alpha(1f).setDuration(150L).start();
        if (quickMenuList.getChildCount() > 0) {
            quickMenuList.getChildAt(0).post(new Runnable() {
                @Override
                public void run() {
                    quickMenuList.getChildAt(0).requestFocus();
                }
            });
        }
    }

    private void addMenuButton(String label, final Runnable action) {
        final TextView btn = new TextView(this);
        btn.setText(label);
        btn.setTextSize(13f);
        btn.setTextColor(0xFFD8EAFF);
        btn.setPadding(dp(14), dp(8), dp(14), dp(8));
        btn.setFocusable(true);
        btn.setClickable(true);

        final GradientDrawable bg = new GradientDrawable();
        bg.setCornerRadius(dp(10));
        bg.setColor(0x33192948);
        bg.setStroke(dp(1), 0x1AFFFFFF);
        btn.setBackground(bg);

        btn.setOnFocusChangeListener(new View.OnFocusChangeListener() {
            @Override
            public void onFocusChange(View v, boolean hasFocus) {
                if (hasFocus) {
                    bg.setColor(0xCC0088CC);
                    bg.setStroke(dp(2), 0xFF7CE0FF);
                    btn.setTextColor(0xFFFFFFFF);
                } else {
                    bg.setColor(0x33192948);
                    bg.setStroke(dp(1), 0x1AFFFFFF);
                    btn.setTextColor(0xFFD8EAFF);
                }
            }
        });

        btn.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                action.run();
            }
        });

        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.bottomMargin = dp(6);
        quickMenuList.addView(btn, lp);
    }

    private void closeQuickMenu() {
        quickMenuVisible = false;
        quickMenuOverlay.animate().alpha(0f).setDuration(120L).withEndAction(new Runnable() {
            @Override
            public void run() {
                quickMenuOverlay.setVisibility(View.GONE);
            }
        }).start();
        if (drawerVisible) {
            if (drawerGrid.getChildCount() > 0) drawerGrid.getChildAt(0).requestFocus();
        } else {
            focusDock();
        }
    }

    private void focusDock() {
        for (View tile : dockTiles) {
            if (focusedDockPkg != null && focusedDockPkg.equals(tile.getTag())) {
                tile.requestFocus();
                return;
            }
        }
        if (!dockTiles.isEmpty()) {
            dockTiles.get(0).requestFocus();
        }
    }

    private void selectWallpaper(String key) {
        prefs.edit().putString(KEY_WALLPAPER, key).apply();
        applyWallpaperSelection(key);
        closeQuickMenu();
    }

    private void applyWallpaperSelection(String key) {
        Bitmap nextBmp = null;
        try {
            if (key != null && key.startsWith("file:")) {
                String path = key.substring(5);
                if (new File(path).isFile()) {
                    nextBmp = decodeSampledFile(path, 1920, 1080);
                }
            }
            if (nextBmp == null) {
                int resId = R.drawable.wall_midnight;
                if ("preset:sakura".equals(key)) resId = R.drawable.wall_sakura;
                else if ("preset:blueprint".equals(key)) resId = R.drawable.wall_blueprint;
                nextBmp = decodeSampledRes(resId, 1920, 1080);
            }
        } catch (Throwable ignored) {
        }

        if (nextBmp != null) {
            wallpaperView.setImageBitmap(nextBmp);
            if (activeWallpaperBitmap != null && activeWallpaperBitmap != nextBmp && !activeWallpaperBitmap.isRecycled()) {
                activeWallpaperBitmap.recycle();
            }
            activeWallpaperBitmap = nextBmp;
        }
    }

    private Bitmap decodeSampledRes(int resId, int reqW, int reqH) {
        BitmapFactory.Options opts = new BitmapFactory.Options();
        opts.inJustDecodeBounds = true;
        BitmapFactory.decodeResource(getResources(), resId, opts);
        opts.inSampleSize = calcSampleSize(opts.outWidth, opts.outHeight, reqW, reqH);
        opts.inJustDecodeBounds = false;
        opts.inPreferredConfig = Bitmap.Config.ARGB_8888;
        return BitmapFactory.decodeResource(getResources(), resId, opts);
    }

    private Bitmap decodeSampledFile(String path, int reqW, int reqH) {
        BitmapFactory.Options opts = new BitmapFactory.Options();
        opts.inJustDecodeBounds = true;
        BitmapFactory.decodeFile(path, opts);
        opts.inSampleSize = calcSampleSize(opts.outWidth, opts.outHeight, reqW, reqH);
        opts.inJustDecodeBounds = false;
        opts.inPreferredConfig = Bitmap.Config.ARGB_8888;
        return BitmapFactory.decodeFile(path, opts);
    }

    private int calcSampleSize(int w, int h, int reqW, int reqH) {
        int inSample = 1;
        if (h > reqH || w > reqW) {
            int halfH = h / 2;
            int halfW = w / 2;
            while ((halfH / inSample) >= reqH && (halfW / inSample) >= reqW) {
                inSample *= 2;
            }
        }
        return Math.max(1, inSample);
    }

    private void updateNetworkBadge() {
        try {
            ConnectivityManager cm = (ConnectivityManager) getSystemService(Context.CONNECTIVITY_SERVICE);
            boolean online = false;
            boolean wifi = false;
            if (cm != null) {
                Network active = cm.getActiveNetwork();
                NetworkCapabilities nc = active != null ? cm.getNetworkCapabilities(active) : null;
                if (nc != null && nc.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)) {
                    online = true;
                    wifi = nc.hasTransport(NetworkCapabilities.TRANSPORT_WIFI);
                }
            }
            GradientDrawable dot = (GradientDrawable) netDotView.getBackground();
            if (online) {
                dot.setColor(0xFF2ED573);
                netStatusText.setText(wifi ? "Wi-Fi • Ready" : "Ethernet • Ready");
            } else {
                dot.setColor(0xFFFF6B6B);
                netStatusText.setText("Offline");
            }
        } catch (Exception ignored) {
        }
    }

    @Override
    public boolean dispatchKeyEvent(KeyEvent event) {
        int code = event.getKeyCode();
        int scan = event.getScanCode();
        if (VoiceKeyService.isGlobalMicKey(event) || code == KeyEvent.KEYCODE_SEARCH) {
            if (event.getAction() == KeyEvent.ACTION_DOWN) {
                return true;
            }
            if (event.getAction() == KeyEvent.ACTION_UP) {
                VoiceKeyService.launchVoiceAssist(this, scan, code);
                return true;
            }
        }
        if (event.getAction() == KeyEvent.ACTION_DOWN) {
            if (code == KeyEvent.KEYCODE_MENU) {
                if (quickMenuVisible) closeQuickMenu();
                else openQuickMenu(focusedDockPkg);
                return true;
            }
            if (!drawerVisible && !quickMenuVisible) {
                if (code == KeyEvent.KEYCODE_DPAD_DOWN) {
                    openDrawer();
                    return true;
                }
                if (code == KeyEvent.KEYCODE_DPAD_UP) {
                    openQuickMenu(focusedDockPkg);
                    return true;
                }
            }
            if (drawerVisible && code == KeyEvent.KEYCODE_DPAD_UP && drawerScroll.getScrollY() == 0) {
                View cur = getCurrentFocus();
                if (cur != null && drawerGrid.indexOfChild(cur) < 5) {
                    closeDrawer(true);
                    return true;
                }
            }
        }
        return super.dispatchKeyEvent(event);
    }

    @Override
    public void onBackPressed() {
        if (quickMenuVisible) {
            closeQuickMenu();
            return;
        }
        if (drawerVisible) {
            closeDrawer(true);
            return;
        }
        // Keep home launcher active on BACK at root level
    }
}
