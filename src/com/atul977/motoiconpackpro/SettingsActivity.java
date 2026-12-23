package com.atul977.motoiconpackpro;

import android.app.Activity;
import android.app.AlertDialog;
import android.app.PendingIntent;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.graphics.Insets;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.text.Editable;
import android.text.TextUtils;
import android.text.TextWatcher;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowInsets;
import android.view.WindowInsetsController;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.SeekBar;
import android.widget.Switch;
import android.widget.TextView;
import android.widget.Toast;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * ColorOS-inspired settings UI for Moto IconPack Pro.
 * Pure Android framework widgets, edge-to-edge WindowInsets safe on Android 15-17.
 */
public final class SettingsActivity extends Activity {
    private static final String LAUNCHER_PKG = "com.motorola.launcher3";

    private static final int COLOR_BG = Color.parseColor("#101216");
    private static final int COLOR_CARD = Color.parseColor("#1C1F26");
    private static final int COLOR_CARD_ALT = Color.parseColor("#252933");
    private static final int COLOR_ACCENT = Color.parseColor("#4F8BFF");
    private static final int COLOR_TEXT = Color.parseColor("#F1F3F6");
    private static final int COLOR_MUTED = Color.parseColor("#9AA1AE");
    private static final int COLOR_DIVIDER = Color.parseColor("#2A2E38");

    private final Handler mainHandler = new Handler(Looper.getMainLooper());
    private final ExecutorService bg = Executors.newSingleThreadExecutor(r -> {
        Thread t = new Thread(r, "MotoIconPackUI");
        t.setDaemon(true);
        return t;
    });

    private final List<IconPackEngine.PackSummary> packs = new ArrayList<>();
    private final List<AppEntry> apps = new ArrayList<>();
    private IconPackConfig config;
    private String appQuery = "";

    private TextView statusSubtitle;
    private TextView shapeValue;
    private TextView shapeZoomValue;
    private TextView scaleValue;
    private TextView iconSizeValue;
    private LinearLayout shapePreviewRow;
    private LinearLayout packsContainer;
    private LinearLayout appsContainer;

    private static final class AppEntry {
        final String pkg;
        final String label;
        final Drawable icon;

        AppEntry(String pkg, String label, Drawable icon) {
            this.pkg = pkg;
            this.label = label;
            this.icon = icon;
        }
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        config = IconPackConfig.loadLocal(this);
        buildUi();
        configureSystemBars();
        loadPacksAndApps();
    }

    @Override
    protected void onDestroy() {
        bg.shutdownNow();
        super.onDestroy();
    }

    private void configureSystemBars() {
        try {
            Window window = getWindow();
            if (window == null) {
                return;
            }
            window.setDecorFitsSystemWindows(false);
            window.getDecorView();
            WindowInsetsController c = window.getInsetsController();
            if (c != null) {
                c.setSystemBarsAppearance(
                        0,
                        WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS
                                | WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS);
            }
        } catch (Throwable ignored) {
        }
    }

    private void buildUi() {
        LinearLayout outer = new LinearLayout(this);
        outer.setOrientation(LinearLayout.VERTICAL);
        outer.setBackgroundColor(COLOR_BG);

        ScrollView scroll = new ScrollView(this);
        scroll.setBackgroundColor(COLOR_BG);
        scroll.setFillViewport(true);
        scroll.setClipToPadding(false);
        scroll.setVerticalScrollBarEnabled(false);

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(dp(16), dp(14), dp(16), dp(28));
        scroll.addView(root);

        outer.setOnApplyWindowInsetsListener((v, insets) -> {
            Insets bars = insets.getInsets(
                    WindowInsets.Type.systemBars() | WindowInsets.Type.displayCutout());
            v.setPadding(bars.left, bars.top, bars.right, 0);
            root.setPadding(dp(16), dp(14), dp(16), dp(28) + bars.bottom);
            return insets;
        });

        // Header
        LinearLayout header = new LinearLayout(this);
        header.setOrientation(LinearLayout.HORIZONTAL);
        header.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams hlp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        hlp.topMargin = dp(6);
        hlp.bottomMargin = dp(18);
        root.addView(header, hlp);

        LinearLayout titleCol = new LinearLayout(this);
        titleCol.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams tclp = new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        tclp.rightMargin = dp(12);
        header.addView(titleCol, tclp);

        TextView title = new TextView(this);
        title.setText("IconPack Pro");
        title.setTextColor(COLOR_TEXT);
        title.setTextSize(TypedValue.COMPLEX_UNIT_SP, 26);
        title.setTypeface(Typeface.create(Typeface.DEFAULT, Typeface.BOLD));
        titleCol.addView(title);

        statusSubtitle = new TextView(this);
        statusSubtitle.setText("Scanning installed icon packs...");
        statusSubtitle.setTextColor(COLOR_MUTED);
        statusSubtitle.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
        statusSubtitle.setPadding(0, dp(3), 0, 0);
        titleCol.addView(statusSubtitle);

        TextView applyBtn = new TextView(this);
        applyBtn.setText("Apply");
        applyBtn.setTextColor(Color.WHITE);
        applyBtn.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13.5f);
        applyBtn.setTypeface(Typeface.create(Typeface.DEFAULT, Typeface.BOLD));
        applyBtn.setPadding(dp(18), dp(10), dp(18), dp(10));
        applyBtn.setBackground(roundRect(COLOR_ACCENT, dp(22)));
        applyBtn.setOnClickListener(v -> applyAndPromptRestart());
        header.addView(applyBtn);

        // Icon Packs
        root.addView(sectionHeader("ICON PACKS"));
        packsContainer = cardContainer();
        root.addView(packsContainer);

        // Options
        root.addView(sectionHeader("ICON SHAPE & STYLE"));
        LinearLayout shapeCard = cardContainer();
        root.addView(shapeCard);

        shapePreviewRow = new LinearLayout(this);
        shapePreviewRow.setOrientation(LinearLayout.HORIZONTAL);
        shapePreviewRow.setGravity(Gravity.CENTER_VERTICAL);
        shapePreviewRow.setPadding(dp(16), dp(14), dp(16), dp(6));
        shapeCard.addView(shapePreviewRow);
        shapeCard.addView(divider());

        shapeValue = new TextView(this);
        shapeCard.addView(valueRow(
                "Icon shape",
                "Force square or squircle icon packs into Circle, Squircle, Teardrop, etc.",
                IconPackConfig.shapeLabel(config.iconShape),
                shapeValue,
                this::showShapeDialog));
        shapeCard.addView(divider());

        shapeZoomValue = new TextView(this);
        shapeCard.addView(valueRow(
                "Shape fill zoom",
                "Zoom slightly (>100%) so rounded corners bleed cleanly past a Circle edge",
                config.shapeZoomPct + "%",
                shapeZoomValue,
                this::showShapeZoomDialog));
        shapeCard.addView(divider());

        shapeCard.addView(switchRow(
                "Trim empty padding",
                "Auto-trim transparent margins before applying the Circle/shape mask",
                config.trimPadding,
                checked -> {
                    saveBoolean(IconPackConfig.KEY_TRIM_PADDING, checked);
                    updateShapePreview();
                }));

        root.addView(sectionHeader("OPTIONS"));
        LinearLayout optsCard = cardContainer();
        root.addView(optsCard);

        optsCard.addView(switchRow(
                "Mask unthemed icons",
                "Apply pack's iconback/iconmask/iconupon to apps missing from appfilter.xml",
                config.maskUnthemed,
                checked -> saveBoolean(IconPackConfig.KEY_MASK_UNTHEMED, checked)));
        optsCard.addView(divider());

        optsCard.addView(switchRow(
                "Preserve original shape",
                "Avoid white/black adaptive boxes behind shapeless or transparent icon packs",
                config.preserveShape,
                checked -> saveBoolean(IconPackConfig.KEY_PRESERVE_SHAPE, checked)));
        optsCard.addView(divider());

        optsCard.addView(switchRow(
                "Dynamic calendar icons",
                "Use day-of-month icons for calendar apps when supported by the pack",
                config.dynamicCalendar,
                checked -> saveBoolean(IconPackConfig.KEY_DYNAMIC_CALENDAR, checked)));
        optsCard.addView(divider());

        scaleValue = new TextView(this);
        optsCard.addView(valueRow(
                "Icon scale",
                "Resize icon-pack drawables inside launcher grid slots",
                config.iconScalePct + "%",
                scaleValue,
                this::showScaleDialog));

        optsCard.addView(divider());

        iconSizeValue = new TextView(this);
        optsCard.addView(valueRow(
                "Launcher icon size",
                "Manually shrink or enlarge icons (home, folders & drawer)",
                formatIconSizeLabel(config.iconSizeDp),
                iconSizeValue,
                this::showIconSizeDialog));

        // Per-App Override
        root.addView(sectionHeader("PER-APP ICON OVERRIDE"));
        EditText searchBox = new EditText(this);
        searchBox.setHint("Search apps to customize...");
        searchBox.setHintTextColor(COLOR_MUTED);
        searchBox.setTextColor(COLOR_TEXT);
        searchBox.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15);
        searchBox.setSingleLine(true);
        searchBox.setPadding(dp(16), dp(12), dp(16), dp(12));
        searchBox.setBackground(roundRect(COLOR_CARD, dp(16)));
        LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        slp.bottomMargin = dp(10);
        root.addView(searchBox, slp);
        searchBox.addTextChangedListener(new TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence s, int start, int count, int after) {}

            @Override
            public void onTextChanged(CharSequence s, int start, int before, int count) {
                appQuery = s != null ? s.toString().trim().toLowerCase(Locale.ROOT) : "";
                renderAppsList();
            }

            @Override
            public void afterTextChanged(Editable s) {}
        });

        appsContainer = cardContainer();
        root.addView(appsContainer);

        TextView foot = new TextView(this);
        foot.setText(
                "Zero system_server hooks • Scoped strictly to com.motorola.launcher3.\n"
                        + "Tapping Apply automatically restarts Moto Launcher to rebuild its icon cache.\n"
                        + "If icons don't update, verify scope in Vector and force-stop Moto Launcher once.");
        foot.setTextColor(COLOR_MUTED);
        foot.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
        foot.setLineSpacing(dp(2), 1.0f);
        foot.setPadding(dp(6), dp(14), dp(6), dp(4));
        root.addView(foot);

        TextView manualLink = new TextView(this);
        manualLink.setText("Open Moto Launcher App Info ›");
        manualLink.setTextColor(COLOR_ACCENT);
        manualLink.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f);
        manualLink.setPadding(dp(6), dp(4), dp(6), dp(8));
        manualLink.setOnClickListener(v -> {
            try {
                Intent i = new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS);
                i.setData(Uri.parse("package:" + LAUNCHER_PKG));
                i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                startActivity(i);
            } catch (Throwable ignored) {
            }
        });
        root.addView(manualLink);

        outer.addView(scroll, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
        setContentView(outer);
    }

    private void loadPacksAndApps() {
        bg.execute(() -> {
            List<IconPackEngine.PackSummary> foundPacks = IconPackEngine.discoverInstalledPacks(this);

            PackageManager pm = getPackageManager();
            Intent launch = new Intent(Intent.ACTION_MAIN);
            launch.addCategory(Intent.CATEGORY_LAUNCHER);
            List<ResolveInfo> resolved = pm.queryIntentActivities(launch, 0);
            Set<String> seen = new HashSet<>();
            List<AppEntry> foundApps = new ArrayList<>();
            for (ResolveInfo ri : resolved) {
                if (ri == null || ri.activityInfo == null || ri.activityInfo.applicationInfo == null) {
                    continue;
                }
                ApplicationInfo ai = ri.activityInfo.applicationInfo;
                if (ai.packageName == null || !seen.add(ai.packageName)) {
                    continue;
                }
                CharSequence cs = ai.loadLabel(pm);
                foundApps.add(new AppEntry(ai.packageName, cs != null ? cs.toString() : ai.packageName,
                        ai.loadIcon(pm)));
            }
            Collections.sort(foundApps, Comparator.comparing(a -> a.label.toLowerCase(Locale.ROOT)));

            mainHandler.post(() -> {
                packs.clear();
                packs.addAll(foundPacks);
                apps.clear();
                apps.addAll(foundApps);
                updateStatusHeader();
                updateShapePreview();
                renderPacksList();
                renderAppsList();
            });
        });
    }

    private void updateStatusHeader() {
        if (!config.isEnabled()) {
            statusSubtitle.setText("System Default • " + packs.size() + " pack"
                    + (packs.size() == 1 ? "" : "s") + " found");
            return;
        }
        String name = config.packPkg;
        for (IconPackEngine.PackSummary p : packs) {
            if (p.packageName.equals(config.packPkg)) {
                name = p.label;
                break;
            }
        }
        statusSubtitle.setText("Active: " + name + " (" + packs.size() + " found)");
    }

    private void renderPacksList() {
        packsContainer.removeAllViews();
        packsContainer.addView(packRow(
                "",
                "System Default",
                "Use original Motorola launcher icons",
                getDrawable(android.R.drawable.sym_def_app_icon),
                !config.isEnabled()));

        for (IconPackEngine.PackSummary p : packs) {
            packsContainer.addView(divider());
            packsContainer.addView(packRow(
                    p.packageName,
                    p.label,
                    p.mappedCount > 0 ? p.mappedCount + " app icons mapped" : p.packageName,
                    p.icon,
                    p.packageName.equals(config.packPkg)));
        }
        if (packs.isEmpty()) {
            packsContainer.addView(divider());
            TextView empty = new TextView(this);
            empty.setText("No third-party icon packs detected yet.\nInstall any Play Store icon pack and reopen this app.");
            empty.setTextColor(COLOR_MUTED);
            empty.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13.5f);
            empty.setGravity(Gravity.CENTER);
            empty.setPadding(dp(16), dp(20), dp(16), dp(20));
            packsContainer.addView(empty);
        }
    }

    private View packRow(String pkg, String label, String sub, Drawable icon, boolean selected) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(dp(14), dp(12), dp(14), dp(12));

        ImageView iv = new ImageView(this);
        iv.setImageDrawable(icon);
        LinearLayout.LayoutParams ilp = new LinearLayout.LayoutParams(dp(42), dp(42));
        ilp.rightMargin = dp(12);
        row.addView(iv, ilp);

        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        row.addView(col, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        TextView tv = new TextView(this);
        tv.setText(label);
        tv.setTextColor(COLOR_TEXT);
        tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15.5f);
        tv.setSingleLine(true);
        tv.setEllipsize(TextUtils.TruncateAt.END);
        col.addView(tv);

        TextView sv = new TextView(this);
        sv.setText(sub);
        sv.setTextColor(COLOR_MUTED);
        sv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
        sv.setSingleLine(true);
        sv.setEllipsize(TextUtils.TruncateAt.MIDDLE);
        sv.setPadding(0, dp(2), 0, 0);
        col.addView(sv);

        TextView badge = new TextView(this);
        badge.setText(selected ? "✓" : "");
        badge.setTextColor(Color.WHITE);
        badge.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
        badge.setTypeface(Typeface.create(Typeface.DEFAULT, Typeface.BOLD));
        badge.setGravity(Gravity.CENTER);
        badge.setBackground(roundRect(selected ? COLOR_ACCENT : COLOR_CARD_ALT, dp(12)));
        LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(dp(24), dp(24));
        blp.leftMargin = dp(8);
        row.addView(badge, blp);

        row.setOnClickListener(v -> {
            IconPackConfig.prefs(this).edit().putString(IconPackConfig.KEY_PACK_PKG, pkg).apply();
            config = IconPackConfig.loadLocal(this);
            IconPackConfig.bumpVersionAndNotify(this);
            broadcastChanged();
            updateStatusHeader();
            updateShapePreview();
            renderPacksList();
            renderAppsList();
            Toast.makeText(this, "Selected: " + label + " (tap Apply to refresh)", Toast.LENGTH_SHORT).show();
        });
        return row;
    }

    private void renderAppsList() {
        appsContainer.removeAllViews();
        int shown = 0;
        for (AppEntry app : apps) {
            if (!appQuery.isEmpty()
                    && !app.label.toLowerCase(Locale.ROOT).contains(appQuery)
                    && !app.pkg.toLowerCase(Locale.ROOT).contains(appQuery)) {
                continue;
            }
            if (shown > 0) {
                appsContainer.addView(divider());
            }
            appsContainer.addView(appOverrideRow(app));
            shown++;
        }
        if (shown == 0) {
            TextView empty = new TextView(this);
            empty.setText(apps.isEmpty() ? "Loading apps..." : "No matching apps");
            empty.setTextColor(COLOR_MUTED);
            empty.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
            empty.setGravity(Gravity.CENTER);
            empty.setPadding(dp(16), dp(20), dp(16), dp(20));
            appsContainer.addView(empty);
        }
    }

    private View appOverrideRow(AppEntry app) {
        String custom = config.overrides.get(app.pkg);
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(dp(14), dp(11), dp(14), dp(11));

        ImageView iv = new ImageView(this);
        iv.setImageDrawable(app.icon);
        LinearLayout.LayoutParams ilp = new LinearLayout.LayoutParams(dp(38), dp(38));
        ilp.rightMargin = dp(12);
        row.addView(iv, ilp);

        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        row.addView(col, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        TextView tv = new TextView(this);
        tv.setText(app.label);
        tv.setTextColor(COLOR_TEXT);
        tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15);
        tv.setSingleLine(true);
        tv.setEllipsize(TextUtils.TruncateAt.END);
        col.addView(tv);

        TextView sv = new TextView(this);
        String customDisplay = custom;
        if (IconPackEngine.OVERRIDE_ORIGINAL.equals(custom)) {
            customDisplay = "Original app icon";
        }
        sv.setText(customDisplay != null ? "Override: " + customDisplay : app.pkg);
        sv.setTextColor(custom != null ? COLOR_ACCENT : COLOR_MUTED);
        sv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f);
        sv.setSingleLine(true);
        sv.setEllipsize(TextUtils.TruncateAt.MIDDLE);
        col.addView(sv);

        TextView ch = new TextView(this);
        ch.setText("›");
        ch.setTextColor(COLOR_MUTED);
        ch.setTextSize(TypedValue.COMPLEX_UNIT_SP, 20);
        ch.setPadding(dp(8), 0, 0, 0);
        row.addView(ch);

        row.setOnClickListener(v -> showOverridePicker(app));
        return row;
    }

    private void showOverridePicker(AppEntry app) {
        if (!config.isEnabled()) {
            Toast.makeText(this, "Select an icon pack first", Toast.LENGTH_SHORT).show();
            return;
        }
        Set<String> installedPkgs = new HashSet<>();
        for (AppEntry a : apps) {
            installedPkgs.add(a.pkg);
        }
        bg.execute(() -> {
            List<IconPackEngine.IconChoice> suggested = IconPackEngine.getSuggestedChoicesForApp(
                    this, app.pkg, app.label, config.packPkg, packs, installedPkgs);
            List<String> validPackNames = IconPackEngine.getAllDrawableNames(this, config.packPkg);
            mainHandler.post(() -> showVisualIconPickerDialog(app, suggested, validPackNames));
        });
    }

    private void showVisualIconPickerDialog(
            AppEntry app,
            List<IconPackEngine.IconChoice> suggested,
            List<String> validPackNames) {
        LinearLayout wrap = new LinearLayout(this);
        wrap.setOrientation(LinearLayout.VERTICAL);
        wrap.setPadding(dp(16), dp(10), dp(16), dp(4));

        // Filter chips: Suggested (default — installed/matching icons only) vs Search pack
        LinearLayout tabs = new LinearLayout(this);
        tabs.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        tlp.bottomMargin = dp(8);
        wrap.addView(tabs, tlp);

        TextView tabSuggested = new TextView(this);
        tabSuggested.setText("Suggested (" + suggested.size() + ")");
        tabSuggested.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f);
        tabSuggested.setTypeface(Typeface.create(Typeface.DEFAULT, Typeface.BOLD));
        tabSuggested.setPadding(dp(12), dp(7), dp(12), dp(7));
        tabs.addView(tabSuggested);

        View sp = new View(this);
        tabs.addView(sp, new LinearLayout.LayoutParams(dp(8), 1));

        TextView tabSearch = new TextView(this);
        tabSearch.setText("Search pack");
        tabSearch.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f);
        tabSearch.setTypeface(Typeface.create(Typeface.DEFAULT, Typeface.BOLD));
        tabSearch.setPadding(dp(12), dp(7), dp(12), dp(7));
        tabs.addView(tabSearch);

        EditText filter = new EditText(this);
        filter.setHint("Type icon name (e.g. camera, phone)");
        filter.setTextColor(COLOR_TEXT);
        filter.setHintTextColor(COLOR_MUTED);
        filter.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
        filter.setSingleLine(true);
        filter.setVisibility(View.GONE);
        wrap.addView(filter);

        ScrollView sc = new ScrollView(this);
        LinearLayout gridRoot = new LinearLayout(this);
        gridRoot.setOrientation(LinearLayout.VERTICAL);
        sc.addView(gridRoot);
        LinearLayout.LayoutParams sclp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(340));
        sclp.topMargin = dp(8);
        wrap.addView(sc, sclp);

        AlertDialog dialog = new AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert)
                .setTitle("Pick icon: " + app.label)
                .setView(wrap)
                .setNeutralButton("Reset default", (d, w) -> {
                    saveOverride(app.pkg, null);
                    Toast.makeText(this, "Override cleared for " + app.label, Toast.LENGTH_SHORT).show();
                })
                .setNegativeButton("Cancel", null)
                .create();

        final boolean[] searchMode = new boolean[] {false};

        Runnable styleTabs = () -> {
            tabSuggested.setBackground(roundRect(!searchMode[0] ? COLOR_ACCENT : COLOR_CARD_ALT, dp(16)));
            tabSuggested.setTextColor(!searchMode[0] ? Color.WHITE : COLOR_MUTED);
            tabSearch.setBackground(roundRect(searchMode[0] ? COLOR_ACCENT : COLOR_CARD_ALT, dp(16)));
            tabSearch.setTextColor(searchMode[0] ? Color.WHITE : COLOR_MUTED);
            filter.setVisibility(searchMode[0] ? View.VISIBLE : View.GONE);
        };

        Runnable populate = () -> {
            gridRoot.removeAllViews();
            List<IconPackEngine.IconChoice> choices = new ArrayList<>();
            if (!searchMode[0]) {
                choices.addAll(suggested);
            } else {
                String q = filter.getText() != null
                        ? filter.getText().toString().trim().toLowerCase(Locale.ROOT) : "";
                if (q.length() < 2) {
                    TextView hint = new TextView(this);
                    hint.setText("Type at least 2 letters to search valid icons in this pack.");
                    hint.setTextColor(COLOR_MUTED);
                    hint.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
                    hint.setGravity(Gravity.CENTER);
                    hint.setPadding(dp(8), dp(24), dp(8), dp(24));
                    gridRoot.addView(hint);
                    return;
                }
                for (String name : validPackNames) {
                    if (name.toLowerCase(Locale.ROOT).contains(q)) {
                        choices.add(new IconPackEngine.IconChoice(config.packPkg, name, name, name));
                        if (choices.size() >= 60) {
                            break;
                        }
                    }
                }
            }

            if (choices.isEmpty()) {
                TextView empty = new TextView(this);
                empty.setText("No matching valid icons found");
                empty.setTextColor(COLOR_MUTED);
                empty.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
                empty.setGravity(Gravity.CENTER);
                empty.setPadding(dp(8), dp(24), dp(8), dp(24));
                gridRoot.addView(empty);
                return;
            }

            final int cols = 4;
            LinearLayout currentRow = null;
            int colIdx = 0;

            for (IconPackEngine.IconChoice ch : choices) {
                if (colIdx == 0) {
                    currentRow = new LinearLayout(this);
                    currentRow.setOrientation(LinearLayout.HORIZONTAL);
                    currentRow.setGravity(Gravity.CENTER_VERTICAL);
                    LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(
                            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                    rlp.bottomMargin = dp(8);
                    gridRoot.addView(currentRow, rlp);
                }

                LinearLayout tile = new LinearLayout(this);
                tile.setOrientation(LinearLayout.VERTICAL);
                tile.setGravity(Gravity.CENTER);
                tile.setPadding(dp(4), dp(8), dp(4), dp(6));
                tile.setBackground(roundRect(COLOR_CARD_ALT, dp(12)));
                LinearLayout.LayoutParams tLp = new LinearLayout.LayoutParams(
                        0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
                if (colIdx > 0) {
                    tLp.leftMargin = dp(6);
                }

                ImageView iv = new ImageView(this);
                iv.setScaleType(ImageView.ScaleType.FIT_CENTER);
                LinearLayout.LayoutParams ilp = new LinearLayout.LayoutParams(dp(44), dp(44));
                tile.addView(iv, ilp);

                TextView lbl = new TextView(this);
                lbl.setText(ch.label);
                lbl.setTextColor(COLOR_MUTED);
                lbl.setTextSize(TypedValue.COMPLEX_UNIT_SP, 9.5f);
                lbl.setSingleLine(true);
                lbl.setEllipsize(TextUtils.TruncateAt.END);
                lbl.setGravity(Gravity.CENTER);
                lbl.setPadding(dp(2), dp(3), dp(2), 0);
                tile.addView(lbl, new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

                if (IconPackEngine.OVERRIDE_ORIGINAL.equals(ch.drawableName)) {
                    iv.setImageDrawable(app.icon);
                } else {
                    final String pPkg = ch.packPkg;
                    final String dName = ch.drawableName;
                    final LinearLayout tileRef = tile;
                    bg.execute(() -> {
                        Bitmap raw = IconPackEngine.loadPreviewBitmap(this, pPkg, dName);
                        Bitmap shaped = (raw != null && config.iconShape != IconPackConfig.SHAPE_ORIGINAL)
                                ? IconPackEngine.applyShapeMask(
                                        raw, config.iconShape, config.getShapeZoomFactor(), config.trimPadding)
                                : raw;
                        mainHandler.post(() -> {
                            if (shaped != null) {
                                iv.setImageBitmap(shaped);
                            } else {
                                // Hide any tile whose bitmap could not be decoded — never show blank garbage
                                tileRef.setVisibility(View.INVISIBLE);
                                tileRef.setOnClickListener(null);
                            }
                        });
                    });
                }

                tile.setOnClickListener(v -> {
                    saveOverride(app.pkg, ch.overrideValue);
                    dialog.dismiss();
                    Toast.makeText(this, "Saved icon for " + app.label + " (tap Apply to refresh)",
                            Toast.LENGTH_SHORT).show();
                });

                currentRow.addView(tile, tLp);
                colIdx = (colIdx + 1) % cols;
            }

            // Pad last row so remaining tiles keep uniform width
            if (currentRow != null && colIdx != 0) {
                while (colIdx < cols) {
                    View pad = new View(this);
                    LinearLayout.LayoutParams plp = new LinearLayout.LayoutParams(0, 1, 1f);
                    plp.leftMargin = dp(6);
                    currentRow.addView(pad, plp);
                    colIdx++;
                }
            }
        };

        tabSuggested.setOnClickListener(v -> {
            searchMode[0] = false;
            styleTabs.run();
            populate.run();
        });
        tabSearch.setOnClickListener(v -> {
            searchMode[0] = true;
            styleTabs.run();
            populate.run();
        });
        filter.addTextChangedListener(new TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence s, int start, int count, int after) {}

            @Override
            public void onTextChanged(CharSequence s, int start, int before, int count) {
                if (searchMode[0]) {
                    populate.run();
                }
            }

            @Override
            public void afterTextChanged(Editable s) {}
        });

        styleTabs.run();
        populate.run();
        dialog.show();
    }

    private void saveOverride(String pkg, String drawableName) {
        Map<String, String> map = new HashMap<>(config.overrides);
        if (drawableName == null || drawableName.isEmpty()) {
            map.remove(pkg);
        } else {
            map.put(pkg, drawableName);
        }
        IconPackConfig.prefs(this).edit()
                .putString(IconPackConfig.KEY_OVERRIDES, IconPackConfig.encodeOverrides(map))
                .apply();
        config = IconPackConfig.loadLocal(this);
        IconPackConfig.bumpVersionAndNotify(this);
        broadcastChanged();
        renderAppsList();
    }

    private void showShapeDialog() {
        final String[] labels = new String[] {
                IconPackConfig.shapeLabel(IconPackConfig.SHAPE_ORIGINAL),
                IconPackConfig.shapeLabel(IconPackConfig.SHAPE_CIRCLE),
                IconPackConfig.shapeLabel(IconPackConfig.SHAPE_SQUIRCLE),
                IconPackConfig.shapeLabel(IconPackConfig.SHAPE_ROUNDED_SQUARE),
                IconPackConfig.shapeLabel(IconPackConfig.SHAPE_SQUARE),
                IconPackConfig.shapeLabel(IconPackConfig.SHAPE_TEARDROP)
        };
        new AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert)
                .setTitle("Icon shape")
                .setSingleChoiceItems(labels, config.iconShape, (d, which) -> {
                    IconPackConfig.prefs(this).edit()
                            .putInt(IconPackConfig.KEY_ICON_SHAPE, which)
                            .apply();
                    config = IconPackConfig.loadLocal(this);
                    IconPackConfig.bumpVersionAndNotify(this);
                    broadcastChanged();
                    shapeValue.setText(IconPackConfig.shapeLabel(which));
                    updateShapePreview();
                    d.dismiss();
                })
                .setNegativeButton("Cancel", null)
                .show();
    }

    private void showShapeZoomDialog() {
        final int[] vals = new int[] {95, 100, 106, 110, 116, 122, 130};
        final String[] labels = new String[] {
                "95%", "100% (No crop)", "106%", "110% (Best for Circle)", "116%", "122%", "130%"
        };
        int checked = 3;
        for (int i = 0; i < vals.length; i++) {
            if (vals[i] == config.shapeZoomPct) {
                checked = i;
                break;
            }
        }
        new AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert)
                .setTitle("Shape fill zoom")
                .setSingleChoiceItems(labels, checked, (d, which) -> {
                    IconPackConfig.prefs(this).edit()
                            .putInt(IconPackConfig.KEY_SHAPE_ZOOM_PCT, vals[which])
                            .apply();
                    config = IconPackConfig.loadLocal(this);
                    IconPackConfig.bumpVersionAndNotify(this);
                    broadcastChanged();
                    shapeZoomValue.setText(config.shapeZoomPct + "%");
                    updateShapePreview();
                    d.dismiss();
                })
                .setNegativeButton("Cancel", null)
                .show();
    }

    private void updateShapePreview() {
        if (shapePreviewRow == null) {
            return;
        }
        bg.execute(() -> {
            List<Bitmap> samples = new ArrayList<>();
            if (config.isEnabled()) {
                List<String> names = IconPackEngine.getAllDrawableNames(this, config.packPkg);
                int step = Math.max(1, names.size() / 5);
                for (int i = 0; i < names.size() && samples.size() < 5; i += step) {
                    Bitmap b = IconPackEngine.loadPreviewBitmap(this, config.packPkg, names.get(i));
                    if (b != null) {
                        samples.add(config.iconShape == IconPackConfig.SHAPE_ORIGINAL
                                ? b
                                : IconPackEngine.applyShapeMask(
                                        b, config.iconShape, config.getShapeZoomFactor(), config.trimPadding));
                    }
                }
            }
            if (samples.isEmpty()) {
                for (int i = 0; i < apps.size() && samples.size() < 5; i++) {
                    Drawable d = apps.get(i).icon;
                    if (d != null) {
                        Bitmap raw = Bitmap.createBitmap(128, 128, Bitmap.Config.ARGB_8888);
                        android.graphics.Canvas c = new android.graphics.Canvas(raw);
                        d.setBounds(0, 0, 128, 128);
                        d.draw(c);
                        samples.add(config.iconShape == IconPackConfig.SHAPE_ORIGINAL
                                ? raw
                                : IconPackEngine.applyShapeMask(
                                        raw, config.iconShape, config.getShapeZoomFactor(), config.trimPadding));
                    }
                }
            }
            mainHandler.post(() -> {
                shapePreviewRow.removeAllViews();
                for (int i = 0; i < samples.size(); i++) {
                    ImageView iv = new ImageView(this);
                    iv.setImageBitmap(samples.get(i));
                    iv.setScaleType(ImageView.ScaleType.FIT_CENTER);
                    LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(dp(44), dp(44));
                    if (i > 0) {
                        lp.leftMargin = dp(12);
                    }
                    shapePreviewRow.addView(iv, lp);
                }
            });
        });
    }

    private void showScaleDialog() {
        final int[] vals = new int[] {80, 90, 95, 100, 108, 115, 125};
        final String[] labels = new String[] {"80%", "90%", "95%", "100% (Default)", "108%", "115%", "125%"};
        int checked = 3;
        for (int i = 0; i < vals.length; i++) {
            if (vals[i] == config.iconScalePct) {
                checked = i;
                break;
            }
        }
        new AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert)
                .setTitle("Icon scale")
                .setSingleChoiceItems(labels, checked, (d, which) -> {
                    IconPackConfig.prefs(this).edit()
                            .putInt(IconPackConfig.KEY_ICON_SCALE_PCT, vals[which])
                            .apply();
                    config = IconPackConfig.loadLocal(this);
                    IconPackConfig.bumpVersionAndNotify(this);
                    broadcastChanged();
                    scaleValue.setText(config.iconScalePct + "%");
                    d.dismiss();
                })
                .setNegativeButton("Cancel", null)
                .show();
    }

    private String formatIconSizeLabel(int iconSizeDp) {
        return iconSizeDp <= 0 ? "Default" : (iconSizeDp + " dp");
    }

    private void showIconSizeDialog() {
        final int minDp = IconPackConfig.MIN_ICON_SIZE_DP;
        final int maxDp = IconPackConfig.MAX_ICON_SIZE_DP;
        final int[] selectedDp = new int[] { config.iconSizeDp };

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(dp(20), dp(14), dp(20), dp(6));

        TextView valueLabel = new TextView(this);
        valueLabel.setTextColor(COLOR_TEXT);
        valueLabel.setTextSize(TypedValue.COMPLEX_UNIT_SP, 22);
        valueLabel.setTypeface(Typeface.create(Typeface.DEFAULT, Typeface.BOLD));
        valueLabel.setGravity(Gravity.CENTER_HORIZONTAL);
        root.addView(valueLabel);

        TextView hintLabel = new TextView(this);
        hintLabel.setTextColor(COLOR_MUTED);
        hintLabel.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
        hintLabel.setGravity(Gravity.CENTER_HORIZONTAL);
        LinearLayout.LayoutParams hintLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        hintLp.topMargin = dp(4);
        hintLp.bottomMargin = dp(14);
        root.addView(hintLabel, hintLp);

        LinearLayout sliderRow = new LinearLayout(this);
        sliderRow.setOrientation(LinearLayout.HORIZONTAL);
        sliderRow.setGravity(Gravity.CENTER_VERTICAL);

        TextView minusBtn = new TextView(this);
        minusBtn.setText("−");
        minusBtn.setTextColor(COLOR_TEXT);
        minusBtn.setTextSize(TypedValue.COMPLEX_UNIT_SP, 18);
        minusBtn.setTypeface(Typeface.create(Typeface.DEFAULT, Typeface.BOLD));
        minusBtn.setGravity(Gravity.CENTER);
        minusBtn.setBackground(roundRect(COLOR_CARD_ALT, dp(10)));
        sliderRow.addView(minusBtn, new LinearLayout.LayoutParams(dp(38), dp(38)));

        SeekBar seekBar = new SeekBar(this);
        seekBar.setMax(maxDp - minDp);
        LinearLayout.LayoutParams seekLp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        seekLp.leftMargin = dp(8);
        seekLp.rightMargin = dp(8);
        sliderRow.addView(seekBar, seekLp);

        TextView plusBtn = new TextView(this);
        plusBtn.setText("+");
        plusBtn.setTextColor(COLOR_TEXT);
        plusBtn.setTextSize(TypedValue.COMPLEX_UNIT_SP, 18);
        plusBtn.setTypeface(Typeface.create(Typeface.DEFAULT, Typeface.BOLD));
        plusBtn.setGravity(Gravity.CENTER);
        plusBtn.setBackground(roundRect(COLOR_CARD_ALT, dp(10)));
        sliderRow.addView(plusBtn, new LinearLayout.LayoutParams(dp(38), dp(38)));

        root.addView(sliderRow);

        LinearLayout presetsRow = new LinearLayout(this);
        presetsRow.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams presetsLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        presetsLp.topMargin = dp(14);
        root.addView(presetsRow, presetsLp);

        final int[] presetValues = new int[] { 0, 36, 46, 56, 68 };
        final TextView[] presetChips = new TextView[presetValues.length];
        final boolean[] programmatic = new boolean[] { false };

        Runnable refreshUi = () -> {
            int cur = selectedDp[0];
            if (cur <= 0) {
                valueLabel.setText("Launcher default");
                hintLabel.setText("Uses Motorola Home settings (Small / Medium / Large)");
                programmatic[0] = true;
                seekBar.setProgress(59 - minDp);
                programmatic[0] = false;
            } else {
                valueLabel.setText(cur + " dp");
                hintLabel.setText("Custom grid size (" + minDp + "–" + maxDp + " dp) for home, folders & drawer");
                programmatic[0] = true;
                seekBar.setProgress(Math.max(0, Math.min(maxDp - minDp, cur - minDp)));
                programmatic[0] = false;
            }
            for (int i = 0; i < presetValues.length; i++) {
                boolean active = presetValues[i] == cur;
                presetChips[i].setBackground(roundRect(active ? COLOR_ACCENT : COLOR_CARD_ALT, dp(10)));
                presetChips[i].setTextColor(active ? Color.WHITE : COLOR_TEXT);
            }
        };

        for (int i = 0; i < presetValues.length; i++) {
            final int val = presetValues[i];
            TextView chip = new TextView(this);
            chip.setText(val == 0 ? "Default" : (val + "dp"));
            chip.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
            chip.setTypeface(Typeface.create(Typeface.DEFAULT, Typeface.BOLD));
            chip.setGravity(Gravity.CENTER);
            chip.setPadding(dp(4), dp(8), dp(4), dp(8));
            chip.setOnClickListener(v -> {
                selectedDp[0] = val;
                refreshUi.run();
            });
            LinearLayout.LayoutParams chipLp = new LinearLayout.LayoutParams(
                    0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
            if (i > 0) chipLp.leftMargin = dp(6);
            presetsRow.addView(chip, chipLp);
            presetChips[i] = chip;
        }

        seekBar.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override
            public void onProgressChanged(SeekBar sb, int progress, boolean fromUser) {
                if (!fromUser || programmatic[0]) return;
                selectedDp[0] = minDp + progress;
                refreshUi.run();
            }

            @Override
            public void onStartTrackingTouch(SeekBar sb) {
            }

            @Override
            public void onStopTrackingTouch(SeekBar sb) {
            }
        });

        minusBtn.setOnClickListener(v -> {
            int base = selectedDp[0] <= 0 ? 59 : selectedDp[0];
            selectedDp[0] = Math.max(minDp, base - 1);
            refreshUi.run();
        });

        plusBtn.setOnClickListener(v -> {
            int base = selectedDp[0] <= 0 ? 59 : selectedDp[0];
            selectedDp[0] = Math.min(maxDp, base + 1);
            refreshUi.run();
        });

        refreshUi.run();

        Runnable persistSelection = () -> {
            IconPackConfig.prefs(this).edit()
                    .putInt(IconPackConfig.KEY_ICON_SIZE_DP, selectedDp[0])
                    .apply();
            config = IconPackConfig.loadLocal(this);
            IconPackConfig.bumpVersionAndNotify(this);
            broadcastChanged();
            iconSizeValue.setText(formatIconSizeLabel(config.iconSizeDp));
        };

        new AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert)
                .setTitle("Launcher icon size")
                .setView(root)
                .setPositiveButton("Apply", (d, w) -> {
                    persistSelection.run();
                    applyAndPromptRestart();
                })
                .setNeutralButton("Save", (d, w) -> persistSelection.run())
                .setNegativeButton("Cancel", null)
                .show();
    }

    private void saveBoolean(String key, boolean value) {
        SharedPreferences.Editor ed = IconPackConfig.prefs(this).edit();
        ed.putBoolean(key, value);
        ed.apply();
        config = IconPackConfig.loadLocal(this);
        IconPackConfig.bumpVersionAndNotify(this);
        broadcastChanged();
    }

    private void broadcastChanged() {
        try {
            sendBroadcast(new Intent(IconPackConfig.ACTION_CONFIG_CHANGED));
        } catch (Throwable ignored) {
        }
    }

    private void applyAndPromptRestart() {
        IconPackConfig.bumpVersionAndNotify(this);
        config = IconPackConfig.loadLocal(this);
        broadcastChanged();
        try {
            PendingIntent creatorPi = PendingIntent.getBroadcast(
                    this,
                    0,
                    new Intent(IconPackConfig.MODULE_PKG + ".CREATOR_PROOF")
                            .setPackage(getPackageName()),
                    PendingIntent.FLAG_IMMUTABLE);
            Intent restart = new Intent(IconPackConfig.ACTION_RESTART_LAUNCHER);
            restart.putExtra(IconPackConfig.EXTRA_CREATOR_PI, creatorPi);
            sendBroadcast(restart);
            Toast.makeText(
                    this,
                    "Applying & restarting Moto Launcher...",
                    Toast.LENGTH_SHORT).show();
        } catch (Throwable t) {
            Toast.makeText(this, "Could not send restart signal", Toast.LENGTH_SHORT).show();
        }
    }

    private TextView sectionHeader(String text) {
        TextView tv = new TextView(this);
        tv.setText(text);
        tv.setTextColor(COLOR_ACCENT);
        tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
        tv.setTypeface(Typeface.create(Typeface.DEFAULT, Typeface.BOLD));
        tv.setLetterSpacing(0.06f);
        tv.setPadding(dp(6), dp(20), dp(6), dp(8));
        return tv;
    }

    private LinearLayout cardContainer() {
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setBackground(roundRect(COLOR_CARD, dp(18)));
        return card;
    }

    private View divider() {
        View v = new View(this);
        v.setBackgroundColor(COLOR_DIVIDER);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, Math.max(1, dp(0.7f)));
        lp.leftMargin = dp(16);
        lp.rightMargin = dp(16);
        v.setLayoutParams(lp);
        return v;
    }

    private View switchRow(String title, String subtitle, boolean initial, OnToggleListener listener) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(dp(16), dp(14), dp(16), dp(14));

        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams colLp = new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        colLp.rightMargin = dp(10);
        row.addView(col, colLp);

        TextView t = new TextView(this);
        t.setText(title);
        t.setTextColor(COLOR_TEXT);
        t.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15.5f);
        col.addView(t);

        TextView s = new TextView(this);
        s.setText(subtitle);
        s.setTextColor(COLOR_MUTED);
        s.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f);
        s.setPadding(0, dp(3), 0, 0);
        col.addView(s);

        Switch sw = new Switch(this);
        sw.setChecked(initial);
        sw.setOnCheckedChangeListener((b, c) -> listener.onToggle(c));
        row.addView(sw);

        row.setOnClickListener(v -> sw.setChecked(!sw.isChecked()));
        return row;
    }

    private View valueRow(
            String title,
            String subtitle,
            String initialValue,
            TextView valueTarget,
            Runnable onClick) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.VERTICAL);
        row.setPadding(dp(16), dp(14), dp(16), dp(14));

        LinearLayout top = new LinearLayout(this);
        top.setOrientation(LinearLayout.HORIZONTAL);
        top.setGravity(Gravity.CENTER_VERTICAL);
        row.addView(top, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        TextView t = new TextView(this);
        t.setText(title);
        t.setTextColor(COLOR_TEXT);
        t.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15.5f);
        top.addView(t, new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        TextView chevron = new TextView(this);
        chevron.setText("›");
        chevron.setTextColor(COLOR_MUTED);
        chevron.setTextSize(TypedValue.COMPLEX_UNIT_SP, 20);
        chevron.setPadding(dp(8), 0, 0, 0);
        top.addView(chevron);

        TextView s = new TextView(this);
        s.setText(subtitle);
        s.setTextColor(COLOR_MUTED);
        s.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f);
        s.setPadding(0, dp(3), 0, 0);
        row.addView(s);

        valueTarget.setText(initialValue);
        valueTarget.setTextColor(COLOR_ACCENT);
        valueTarget.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
        valueTarget.setTypeface(Typeface.create(Typeface.DEFAULT, Typeface.BOLD));
        valueTarget.setPadding(0, dp(6), 0, 0);
        row.addView(valueTarget);

        row.setOnClickListener(v -> onClick.run());
        return row;
    }

    private GradientDrawable roundRect(int color, float radiusPx) {
        GradientDrawable d = new GradientDrawable();
        d.setColor(color);
        d.setCornerRadius(radiusPx);
        return d;
    }

    private int dp(float v) {
        return Math.round(TypedValue.applyDimension(
                TypedValue.COMPLEX_UNIT_DIP, v, getResources().getDisplayMetrics()));
    }

    private interface OnToggleListener {
        void onToggle(boolean checked);
    }
}
