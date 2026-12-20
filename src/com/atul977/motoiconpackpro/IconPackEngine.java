package com.atul977.motoiconpackpro;

import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.content.res.AssetManager;
import android.content.res.Resources;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.BitmapShader;
import android.graphics.Canvas;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PorterDuff;
import android.graphics.PorterDuffXfermode;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.drawable.AdaptiveIconDrawable;
import android.graphics.drawable.BitmapDrawable;
import android.graphics.drawable.Drawable;
import android.os.Build;

import org.xmlpull.v1.XmlPullParser;
import org.xmlpull.v1.XmlPullParserFactory;

import java.io.InputStream;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Universal appfilter.xml icon pack loader compatible with ADW, Nova, Apex, GO,
 * Lawnchair, Niagara, OnePlus, Next, and virtually every Play Store icon pack.
 */
final class IconPackEngine {
    private static final int MAX_ICON_PX = 256;

    private static final String[] ICON_PACK_ACTIONS = new String[] {
            "org.adw.launcher.THEMES",
            "org.adw.launcher.icons.ACTION_PICK_ICON",
            "com.novalauncher.THEME",
            "com.gau.go.launcherex.theme",
            "com.anddoes.launcher.THEME",
            "com.teslacoilsw.launcher.THEME",
            "com.fede.launcher.THEME_ICONPACK",
            "ch.deletescape.lawnchair.ICONPACK",
            "app.lawnchair.icons.THEMED_ICON",
            "com.oneplus.iconpack",
            "net.oneplus.launcher.icons.ACTION_PICK_ICON",
            "com.lge.launcher2.THEME",
            "com.sonyericsson.home.ICON_PACK",
            "com.gtp.nextlauncher.theme",
            "com.asus.launcher.THEME",
            "com.motorola.personalize.THEME"
    };

    private static final ConcurrentHashMap<String, LoadedPack> CACHE = new ConcurrentHashMap<>();

    static final String OVERRIDE_ORIGINAL = "__original__";

    static final class IconChoice {
        final String packPkg;       // "" for original app icon
        final String drawableName;  // OVERRIDE_ORIGINAL or resource name
        final String label;
        final String overrideValue; // encoded value stored in IconPackConfig.overrides

        IconChoice(String packPkg, String drawableName, String label, String overrideValue) {
            this.packPkg = packPkg;
            this.drawableName = drawableName;
            this.label = label;
            this.overrideValue = overrideValue;
        }
    }

    static final class PackSummary {
        final String packageName;
        final String label;
        final Drawable icon;
        final int mappedCount;

        PackSummary(String packageName, String label, Drawable icon, int mappedCount) {
            this.packageName = packageName;
            this.label = label;
            this.icon = icon;
            this.mappedCount = mappedCount;
        }
    }

    static final class LoadedPack {
        final String packageName;
        final Resources resources;
        final Map<String, String> exactComponents = new HashMap<>();
        final Map<String, String> packageFallbacks = new HashMap<>();
        final Map<String, String> calendarPrefixes = new HashMap<>();
        final List<Bitmap> iconBacks = new ArrayList<>();
        final List<String> allDrawables = new ArrayList<>();
        Bitmap iconMask;
        Bitmap iconUpon;
        float fallbackScale = 1.0f;

        LoadedPack(String packageName, Resources resources) {
            this.packageName = packageName;
            this.resources = resources;
        }

        boolean hasFallbackMask() {
            return !iconBacks.isEmpty() || iconMask != null || iconUpon != null;
        }
    }

    private IconPackEngine() {}

    static void invalidateCache() {
        CACHE.clear();
    }

    static List<PackSummary> discoverInstalledPacks(Context ctx) {
        PackageManager pm = ctx.getPackageManager();
        Set<String> candidatePkgs = new LinkedHashSet<>();

        for (String action : ICON_PACK_ACTIONS) {
            try {
                List<ResolveInfo> list = pm.queryIntentActivities(new Intent(action), 0);
                if (list != null) {
                    for (ResolveInfo ri : list) {
                        if (ri != null && ri.activityInfo != null && ri.activityInfo.packageName != null) {
                            candidatePkgs.add(ri.activityInfo.packageName);
                        }
                    }
                }
            } catch (Throwable ignored) {
            }
        }

        // Fallback scan: catch non-standard packs that expose appfilter.xml without ADW/Nova intent filters
        try {
            List<ApplicationInfo> apps = pm.getInstalledApplications(0);
            for (ApplicationInfo ai : apps) {
                if (ai == null || ai.packageName == null || candidatePkgs.contains(ai.packageName)) {
                    continue;
                }
                if ((ai.flags & ApplicationInfo.FLAG_SYSTEM) != 0) {
                    continue;
                }
                if (hasAppFilter(pm, ai.packageName)) {
                    candidatePkgs.add(ai.packageName);
                }
            }
        } catch (Throwable ignored) {
        }

        List<PackSummary> result = new ArrayList<>();
        for (String pkg : candidatePkgs) {
            if (IconPackConfig.MODULE_PKG.equals(pkg)) {
                continue;
            }
            try {
                ApplicationInfo ai = pm.getApplicationInfo(pkg, 0);
                CharSequence cs = ai.loadLabel(pm);
                String label = cs != null ? cs.toString() : pkg;
                Drawable icon = ai.loadIcon(pm);
                int count = countAppFilterItems(pm, pkg);
                result.add(new PackSummary(pkg, label, icon, count));
            } catch (Throwable ignored) {
            }
        }
        Collections.sort(result, Comparator.comparing(p -> p.label.toLowerCase(Locale.ROOT)));
        return result;
    }

    private static boolean hasAppFilter(PackageManager pm, String pkg) {
        try {
            Resources res = pm.getResourcesForApplication(pkg);
            if (res.getIdentifier("appfilter", "xml", pkg) != 0) {
                return true;
            }
            AssetManager am = res.getAssets();
            String[] files = am.list("");
            if (files != null) {
                for (String f : files) {
                    if ("appfilter.xml".equalsIgnoreCase(f)) {
                        return true;
                    }
                }
            }
        } catch (Throwable ignored) {
        }
        return false;
    }

    private static int countAppFilterItems(PackageManager pm, String pkg) {
        LoadedPack lp = loadPackInternal(pm, pkg, false);
        return lp != null ? lp.exactComponents.size() : 0;
    }

    static LoadedPack getLoadedPack(Context ctx, String packPkg) {
        if (ctx == null || packPkg == null || packPkg.isEmpty()) {
            return null;
        }
        LoadedPack cached = CACHE.get(packPkg);
        if (cached != null) {
            return cached;
        }
        LoadedPack loaded = loadPackInternal(ctx.getPackageManager(), packPkg, true);
        if (loaded != null) {
            CACHE.put(packPkg, loaded);
        }
        return loaded;
    }

    static Drawable getIconForComponent(
            Context ctx,
            ComponentName component,
            Drawable fallbackOriginal,
            IconPackConfig cfg) {
        if (ctx == null || component == null || cfg == null || !cfg.isEnabled()) {
            return null;
        }
        LoadedPack pack = getLoadedPack(ctx, cfg.packPkg);
        if (pack == null) {
            return null;
        }
        Resources hostRes = ctx.getResources();
        String pkg = component.getPackageName();
        String cls = component.getClassName();

        // 1. User per-app override (supports "drawableName", "otherPackPkg:drawableName", or "__original__")
        String overrideVal = cfg.overrides.get(pkg);
        if (overrideVal != null && !overrideVal.isEmpty()) {
            if (OVERRIDE_ORIGINAL.equals(overrideVal)) {
                return null; // Keep the app's original system icon
            }
            int colon = overrideVal.indexOf(':');
            if (colon > 0 && colon < overrideVal.length() - 1) {
                String ovPackPkg = overrideVal.substring(0, colon);
                String ovDraw = overrideVal.substring(colon + 1);
                LoadedPack ovPack = getLoadedPack(ctx, ovPackPkg);
                if (ovPack != null) {
                    Bitmap ov = loadPackBitmap(ovPack.resources, ovPack.packageName, ovDraw);
                    if (ov != null) {
                        return wrapFinal(hostRes, ov, cfg);
                    }
                }
            } else {
                Bitmap ov = loadPackBitmap(pack.resources, pack.packageName, overrideVal);
                if (ov != null) {
                    return wrapFinal(hostRes, ov, cfg);
                }
            }
        }

        // 2. Dynamic Calendar icon
        if (cfg.dynamicCalendar) {
            String calPrefix = findCalendarPrefix(pack, pkg, cls);
            if (calPrefix != null) {
                int day = Calendar.getInstance().get(Calendar.DAY_OF_MONTH);
                Bitmap calBmp = loadPackBitmap(pack.resources, pack.packageName, calPrefix + day);
                if (calBmp != null) {
                    return wrapFinal(hostRes, calBmp, cfg);
                }
            }
        }

        // 3. Exact ComponentInfo{pkg/cls}, short class, or package fallback
        String drawableName = findDrawableName(pack, pkg, cls);
        if (drawableName != null) {
            Bitmap bmp = loadPackBitmap(pack.resources, pack.packageName, drawableName);
            if (bmp != null) {
                return wrapFinal(hostRes, bmp, cfg);
            }
        }

        // 4. Unthemed app handling: render AdaptiveIconDrawable layers directly into the chosen
        //    shape with proper 108dp/72dp safe-zone inset so banking/text logos never clip!
        if (fallbackOriginal != null) {
            if (fallbackOriginal instanceof AdaptiveIconDrawable
                    && cfg.iconShape != IconPackConfig.SHAPE_ORIGINAL) {
                Bitmap adaptiveShaped = renderAdaptiveToShape(
                        (AdaptiveIconDrawable) fallbackOriginal,
                        cfg.iconShape,
                        ADAPTIVE_FG_INSET_SCALE);
                if (adaptiveShaped != null) {
                    return wrapScaled(hostRes, adaptiveShaped, cfg.getScaleFactor());
                }
            }

            // Fallback masking (iconback + iconmask + iconupon + scale) for non-adaptive unthemed apps
            if (cfg.maskUnthemed && pack.hasFallbackMask()) {
                Bitmap masked = composeFallbackIcon(pack, pkg, fallbackOriginal);
                if (masked != null) {
                    // Do NOT apply extra shapeZoom on fallback-masked icons (prevents cropping logos)
                    Bitmap shaped = cfg.iconShape != IconPackConfig.SHAPE_ORIGINAL
                            ? applyShapeMask(masked, cfg.iconShape, 1.0f, false)
                            : masked;
                    return wrapScaled(hostRes, shaped, cfg.getScaleFactor());
                }
            }

            // Non-adaptive unthemed app with custom shape selected: fit safely without cropping
            if (cfg.iconShape != IconPackConfig.SHAPE_ORIGINAL) {
                Bitmap raw = drawableToBitmap(fallbackOriginal, 192);
                if (raw != null) {
                    Bitmap shaped = applyShapeMask(raw, cfg.iconShape, 1.0f, false);
                    return wrapScaled(hostRes, shaped, cfg.getScaleFactor());
                }
            }
        }

        return null;
    }

    /**
     * Returns only verified, non-junk drawable resource names that actually exist in the pack APK.
     */
    static List<String> getAllDrawableNames(Context ctx, String packPkg) {
        LoadedPack pack = getLoadedPack(ctx, packPkg);
        if (pack == null) {
            return Collections.emptyList();
        }
        List<String> valid = new ArrayList<>();
        for (String name : pack.allDrawables) {
            if (isJunkResourceName(name)) {
                continue;
            }
            if (hasDrawableResource(pack.resources, pack.packageName, name)) {
                valid.add(name);
            }
        }
        return valid;
    }

    /**
     * Builds a clean, curated list of ONLY valid, real icon choices for one app:
     * 1. Original app icon
     * 2. Matches for this app across ALL installed icon packs (cross-pack choice!)
     * 3. Keyword variants inside the active pack (e.g., whatsapp / whatsapp_alt)
     * 4. Valid icons mapped to your currently installed apps inside the active pack
     */
    static List<IconChoice> getSuggestedChoicesForApp(
            Context ctx,
            String targetPkg,
            String targetLabel,
            String activePackPkg,
            List<PackSummary> allPacks,
            Set<String> installedPkgs) {
        List<IconChoice> result = new ArrayList<>();
        Set<String> seenKeys = new HashSet<>();

        // Always offer original app icon first
        result.add(new IconChoice("", OVERRIDE_ORIGINAL, "Original", OVERRIDE_ORIGINAL));

        // 1. Matches for this app across every installed icon pack
        for (PackSummary ps : allPacks) {
            LoadedPack lp = getLoadedPack(ctx, ps.packageName);
            if (lp == null) {
                continue;
            }
            String matched = lp.packageFallbacks.get(targetPkg.toLowerCase(Locale.ROOT));
            if (matched != null && !isJunkResourceName(matched)
                    && hasDrawableResource(lp.resources, lp.packageName, matched)) {
                String encoded = ps.packageName.equals(activePackPkg)
                        ? matched : (ps.packageName + ":" + matched);
                String dedupe = ps.packageName + ":" + matched;
                if (seenKeys.add(dedupe)) {
                    result.add(new IconChoice(ps.packageName, matched, ps.label, encoded));
                }
            }
        }

        LoadedPack active = getLoadedPack(ctx, activePackPkg);
        if (active == null) {
            return result;
        }

        // 2. Variant drawables in active pack matching app label/package keywords
        Set<String> keywords = buildSearchKeywords(targetPkg, targetLabel);
        if (!keywords.isEmpty()) {
            int variantAdded = 0;
            for (String name : active.allDrawables) {
                if (variantAdded >= 30 || isJunkResourceName(name)) {
                    continue;
                }
                String lower = name.toLowerCase(Locale.ROOT);
                boolean hit = false;
                for (String kw : keywords) {
                    if (lower.contains(kw)) {
                        hit = true;
                        break;
                    }
                }
                if (hit && hasDrawableResource(active.resources, active.packageName, name)) {
                    String dedupe = active.packageName + ":" + name;
                    if (seenKeys.add(dedupe)) {
                        result.add(new IconChoice(active.packageName, name, name, name));
                        variantAdded++;
                    }
                }
            }
        }

        // 3. Valid icons mapped to your other installed apps in the active pack (capped for speed)
        int installedAdded = 0;
        List<String> sortedInstalled = new ArrayList<>(installedPkgs);
        Collections.sort(sortedInstalled);
        for (String instPkg : sortedInstalled) {
            if (installedAdded >= 120) {
                break;
            }
            String d = active.packageFallbacks.get(instPkg.toLowerCase(Locale.ROOT));
            if (d == null || isJunkResourceName(d)) {
                continue;
            }
            String dedupe = active.packageName + ":" + d;
            if (seenKeys.contains(dedupe)) {
                continue;
            }
            if (hasDrawableResource(active.resources, active.packageName, d)) {
                seenKeys.add(dedupe);
                result.add(new IconChoice(active.packageName, d, d, d));
                installedAdded++;
            }
        }

        return result;
    }

    private static Set<String> buildSearchKeywords(String pkg, String label) {
        Set<String> out = new HashSet<>();
        if (label != null) {
            for (String tok : label.toLowerCase(Locale.ROOT).split("[^a-z0-9]+")) {
                if (tok.length() >= 3) {
                    out.add(tok);
                }
            }
        }
        if (pkg != null) {
            String[] parts = pkg.toLowerCase(Locale.ROOT).split("\\.");
            for (String p : parts) {
                if (p.length() >= 4
                        && !"com".equals(p) && !"org".equals(p) && !"net".equals(p)
                        && !"android".equals(p) && !"app".equals(p) && !"apps".equals(p)
                        && !"google".equals(p) && !"motorola".equals(p) && !"mobile".equals(p)
                        && !"free".equals(p) && !"pro".equals(p) && !"plus".equals(p)) {
                    out.add(p);
                }
            }
        }
        return out;
    }

    private static boolean isJunkResourceName(String name) {
        if (name == null || name.isEmpty()) {
            return true;
        }
        String l = name.toLowerCase(Locale.ROOT);
        return l.startsWith("iconback")
                || l.startsWith("iconmask")
                || l.startsWith("iconupon")
                || l.startsWith("ic_launcher")
                || l.startsWith("ic_action")
                || l.startsWith("ic_menu")
                || l.startsWith("ic_stat")
                || l.startsWith("bg_")
                || l.startsWith("mask_")
                || l.startsWith("folder_")
                || l.startsWith("drawer_")
                || l.startsWith("banner_")
                || l.startsWith("preview_")
                || l.startsWith("wall_")
                || l.startsWith("widget_")
                || l.startsWith("theme_")
                || l.startsWith("app_icon_back")
                || l.startsWith("shader_")
                || l.endsWith("_back")
                || l.endsWith("_mask")
                || l.endsWith("_upon")
                || l.equals("nodrawable")
                || l.equals("icon_blank")
                || l.equals("transparent");
    }

    private static boolean hasDrawableResource(Resources res, String pkg, String name) {
        if (res == null || pkg == null || name == null || name.isEmpty()) {
            return false;
        }
        if (res.getIdentifier(name, "drawable", pkg) != 0) {
            return true;
        }
        return res.getIdentifier(name, "mipmap", pkg) != 0;
    }

    static Bitmap loadPreviewBitmap(Context ctx, String packPkg, String drawableName) {
        LoadedPack pack = getLoadedPack(ctx, packPkg);
        if (pack == null || drawableName == null || drawableName.isEmpty()) {
            return null;
        }
        return loadPackBitmap(pack.resources, pack.packageName, drawableName);
    }

    private static String findCalendarPrefix(LoadedPack pack, String pkg, String cls) {
        String key1 = normalizeComponent(pkg, cls);
        String p = pack.calendarPrefixes.get(key1);
        if (p != null) {
            return p;
        }
        return pack.calendarPrefixes.get(pkg);
    }

    private static String findDrawableName(LoadedPack pack, String pkg, String cls) {
        String full = normalizeComponent(pkg, cls);
        String d = pack.exactComponents.get(full);
        if (d != null) {
            return d;
        }
        if (cls != null && cls.startsWith(pkg + ".")) {
            String shortKey = normalizeComponent(pkg, cls.substring(pkg.length()));
            d = pack.exactComponents.get(shortKey);
            if (d != null) {
                return d;
            }
        }
        return pack.packageFallbacks.get(pkg);
    }

    private static String normalizeComponent(String pkg, String cls) {
        if (cls == null) {
            return pkg + "/";
        }
        return (pkg + "/" + cls).toLowerCase(Locale.ROOT);
    }

    private static LoadedPack loadPackInternal(PackageManager pm, String pkg, boolean loadBitmaps) {
        Resources res;
        try {
            res = pm.getResourcesForApplication(pkg);
        } catch (Throwable t) {
            return null;
        }
        LoadedPack pack = new LoadedPack(pkg, res);
        Set<String> drawablesSet = new HashSet<>();
        List<String> backNames = new ArrayList<>();
        String maskName = null;
        String uponName = null;

        // Parse res/xml/appfilter.xml or assets/appfilter.xml
        int xmlId = res.getIdentifier("appfilter", "xml", pkg);
        if (xmlId != 0) {
            try {
                XmlPullParser xpp = res.getXml(xmlId);
                parseAppFilter(xpp, pack, backNames, drawablesSet, new String[2]);
                maskName = LAST_MASK;
                uponName = LAST_UPON;
            } catch (Throwable ignored) {
            }
        } else {
            parseAssetXml(res, "appfilter.xml", pack, backNames, drawablesSet);
            maskName = LAST_MASK;
            uponName = LAST_UPON;
        }

        // Parse drawable.xml (for per-app icon picker browsing)
        if (loadBitmaps) {
            parseDrawableList(res, pkg, drawablesSet);
            List<String> sorted = new ArrayList<>(drawablesSet);
            Collections.sort(sorted);
            pack.allDrawables.addAll(sorted);

            for (String bName : backNames) {
                Bitmap b = loadPackBitmap(res, pkg, bName);
                if (b != null) {
                    pack.iconBacks.add(b);
                }
            }
            if (maskName != null) {
                pack.iconMask = loadPackBitmap(res, pkg, maskName);
            }
            if (uponName != null) {
                pack.iconUpon = loadPackBitmap(res, pkg, uponName);
            }
        }
        return pack;
    }

    private static volatile String LAST_MASK;
    private static volatile String LAST_UPON;

    private static void parseAssetXml(
            Resources res,
            String assetName,
            LoadedPack pack,
            List<String> backNames,
            Set<String> drawablesSet) {
        LAST_MASK = null;
        LAST_UPON = null;
        InputStream is = null;
        try {
            AssetManager am = res.getAssets();
            is = am.open(assetName);
            XmlPullParserFactory factory = XmlPullParserFactory.newInstance();
            XmlPullParser xpp = factory.newPullParser();
            xpp.setInput(is, "UTF-8");
            parseAppFilter(xpp, pack, backNames, drawablesSet, new String[2]);
        } catch (Throwable ignored) {
        } finally {
            if (is != null) {
                try {
                    is.close();
                } catch (Throwable ignored) {
                }
            }
        }
    }

    private static void parseAppFilter(
            XmlPullParser xpp,
            LoadedPack pack,
            List<String> backNames,
            Set<String> drawablesSet,
            String[] unused) throws Exception {
        LAST_MASK = null;
        LAST_UPON = null;
        int eventType = xpp.getEventType();
        while (eventType != XmlPullParser.END_DOCUMENT) {
            if (eventType == XmlPullParser.START_TAG) {
                String tag = xpp.getName();
                if ("item".equalsIgnoreCase(tag)) {
                    String comp = attr(xpp, "component");
                    String draw = attr(xpp, "drawable");
                    if (comp != null && draw != null && !draw.isEmpty()) {
                        String parsed = extractComponentInner(comp);
                        if (parsed != null) {
                            String lower = parsed.toLowerCase(Locale.ROOT);
                            pack.exactComponents.put(lower, draw);
                            int slash = lower.indexOf('/');
                            if (slash > 0) {
                                String p = lower.substring(0, slash);
                                if (!pack.packageFallbacks.containsKey(p)) {
                                    pack.packageFallbacks.put(p, draw);
                                }
                            }
                        }
                        drawablesSet.add(draw);
                    }
                } else if ("calendar".equalsIgnoreCase(tag)) {
                    String comp = attr(xpp, "component");
                    String prefix = attr(xpp, "prefix");
                    if (comp != null && prefix != null && !prefix.isEmpty()) {
                        String parsed = extractComponentInner(comp);
                        if (parsed != null) {
                            String lower = parsed.toLowerCase(Locale.ROOT);
                            pack.calendarPrefixes.put(lower, prefix);
                            int slash = lower.indexOf('/');
                            if (slash > 0) {
                                String p = lower.substring(0, slash);
                                pack.calendarPrefixes.put(p, prefix);
                            }
                        }
                    }
                } else if ("iconback".equalsIgnoreCase(tag)) {
                    for (int i = 0; i < xpp.getAttributeCount(); i++) {
                        String v = xpp.getAttributeValue(i);
                        if (v != null && !v.isEmpty()) {
                            backNames.add(v);
                        }
                    }
                } else if ("iconmask".equalsIgnoreCase(tag)) {
                    String v = xpp.getAttributeCount() > 0 ? xpp.getAttributeValue(0) : null;
                    if (v != null && !v.isEmpty()) {
                        LAST_MASK = v;
                    }
                } else if ("iconupon".equalsIgnoreCase(tag)) {
                    String v = xpp.getAttributeCount() > 0 ? xpp.getAttributeValue(0) : null;
                    if (v != null && !v.isEmpty()) {
                        LAST_UPON = v;
                    }
                } else if ("scale".equalsIgnoreCase(tag)) {
                    String factor = attr(xpp, "factor");
                    if (factor != null) {
                        try {
                            float f = Float.parseFloat(factor.trim());
                            if (f >= 0.4f && f <= 1.5f) {
                                pack.fallbackScale = f;
                            }
                        } catch (Throwable ignored) {
                        }
                    }
                }
            }
            eventType = xpp.next();
        }
    }

    private static void parseDrawableList(Resources res, String pkg, Set<String> drawablesSet) {
        int xmlId = res.getIdentifier("drawable", "xml", pkg);
        XmlPullParser xpp = null;
        InputStream is = null;
        try {
            if (xmlId != 0) {
                xpp = res.getXml(xmlId);
            } else {
                is = res.getAssets().open("drawable.xml");
                XmlPullParserFactory f = XmlPullParserFactory.newInstance();
                xpp = f.newPullParser();
                xpp.setInput(is, "UTF-8");
            }
            int event = xpp.getEventType();
            while (event != XmlPullParser.END_DOCUMENT) {
                if (event == XmlPullParser.START_TAG && "item".equalsIgnoreCase(xpp.getName())) {
                    String d = attr(xpp, "drawable");
                    if (d != null && !d.isEmpty()) {
                        drawablesSet.add(d);
                    }
                }
                event = xpp.next();
            }
        } catch (Throwable ignored) {
        } finally {
            if (is != null) {
                try {
                    is.close();
                } catch (Throwable ignored) {
                }
            }
        }
    }

    private static String attr(XmlPullParser xpp, String name) {
        for (int i = 0; i < xpp.getAttributeCount(); i++) {
            if (name.equalsIgnoreCase(xpp.getAttributeName(i))) {
                return xpp.getAttributeValue(i);
            }
        }
        return null;
    }

    private static String extractComponentInner(String raw) {
        int open = raw.indexOf('{');
        int close = raw.lastIndexOf('}');
        if (open >= 0 && close > open) {
            return raw.substring(open + 1, close).trim();
        }
        return raw.contains("/") ? raw.trim() : null;
    }

    @SuppressWarnings("deprecation")
    private static Bitmap loadPackBitmap(Resources res, String pkg, String name) {
        int id = res.getIdentifier(name, "drawable", pkg);
        if (id == 0) {
            id = res.getIdentifier(name, "mipmap", pkg);
        }
        if (id == 0) {
            return null;
        }
        try {
            BitmapFactory.Options bounds = new BitmapFactory.Options();
            bounds.inJustDecodeBounds = true;
            BitmapFactory.decodeResource(res, id, bounds);
            if (bounds.outWidth > 0 && bounds.outHeight > 0) {
                BitmapFactory.Options opts = new BitmapFactory.Options();
                int sample = 1;
                while ((bounds.outWidth / sample) > MAX_ICON_PX
                        || (bounds.outHeight / sample) > MAX_ICON_PX) {
                    sample *= 2;
                }
                opts.inSampleSize = sample;
                Bitmap b = BitmapFactory.decodeResource(res, id, opts);
                if (b != null) {
                    return b;
                }
            }
        } catch (Throwable ignored) {
        }
        try {
            Drawable d = res.getDrawable(id, null);
            return drawableToBitmap(d, 192);
        } catch (Throwable ignored) {
            return null;
        }
    }

    private static Bitmap composeFallbackIcon(LoadedPack pack, String pkg, Drawable orig) {
        try {
            final int size = 192;
            Bitmap origBmp = drawableToBitmap(orig, size);
            if (origBmp == null) {
                return null;
            }
            Bitmap out = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888);
            Canvas canvas = new Canvas(out);
            Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);

            // Deterministic iconback selection per package
            if (!pack.iconBacks.isEmpty()) {
                int idx = Math.abs(pkg.hashCode()) % pack.iconBacks.size();
                Bitmap back = pack.iconBacks.get(idx);
                if (back != null) {
                    canvas.drawBitmap(back, null, new Rect(0, 0, size, size), paint);
                }
            }

            // Draw scaled original icon onto temporary layer so mask only clips the app icon
            Bitmap fgLayer = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888);
            Canvas fgCanvas = new Canvas(fgLayer);
            float scale = pack.fallbackScale > 0f ? pack.fallbackScale : 1.0f;
            int scaled = Math.round(size * scale);
            int off = (size - scaled) / 2;
            fgCanvas.drawBitmap(origBmp, null, new Rect(off, off, off + scaled, off + scaled), paint);

            if (pack.iconMask != null) {
                Paint maskPaint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
                maskPaint.setXfermode(new PorterDuffXfermode(PorterDuff.Mode.DST_OUT));
                fgCanvas.drawBitmap(pack.iconMask, null, new Rect(0, 0, size, size), maskPaint);
            }

            canvas.drawBitmap(fgLayer, 0f, 0f, paint);

            if (pack.iconUpon != null) {
                canvas.drawBitmap(pack.iconUpon, null, new Rect(0, 0, size, size), paint);
            }

            fgLayer.recycle();
            return out;
        } catch (Throwable ignored) {
            return null;
        }
    }

    private static Bitmap drawableToBitmap(Drawable d, int targetSize) {
        if (d == null) {
            return null;
        }
        if (d instanceof BitmapDrawable) {
            Bitmap b = ((BitmapDrawable) d).getBitmap();
            if (b != null && !b.isRecycled()) {
                if (b.getWidth() <= MAX_ICON_PX && b.getHeight() <= MAX_ICON_PX) {
                    return b;
                }
                return Bitmap.createScaledBitmap(b, targetSize, targetSize, true);
            }
        }
        int w = d.getIntrinsicWidth() > 0 ? Math.min(d.getIntrinsicWidth(), targetSize) : targetSize;
        int h = d.getIntrinsicHeight() > 0 ? Math.min(d.getIntrinsicHeight(), targetSize) : targetSize;
        Bitmap bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(bmp);
        d.setBounds(0, 0, w, h);
        d.draw(c);
        return bmp;
    }

    // Slightly inset AdaptiveIconDrawable foreground inside the 72dp safe aperture so
    // wide text-based banking/UPI logos (Yono SBI, Kotak 811, Novio, Union ease, PhonePe) never clip.
    private static final float ADAPTIVE_FG_INSET_SCALE = 0.86f;

    /**
     * Renders an AdaptiveIconDrawable's background full-bleed inside the chosen shape path
     * and centers its foreground layer inside the 108dp->72dp safe zone (never double-zoomed!).
     */
    private static Bitmap renderAdaptiveToShape(
            AdaptiveIconDrawable adaptive,
            int shape,
            float fgInsetScale) {
        try {
            final int size = 192;
            // Official Android mapping: 108dp layer canvas mapped over 72dp visible mask = 1.5x
            final int pad = size / 4; // 48px on each side -> [-48, -48, 240, 240]
            Bitmap composed = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888);
            Canvas canvas = new Canvas(composed);

            Drawable bg = adaptive.getBackground();
            if (bg != null) {
                Drawable bgCopy = bg.getConstantState() != null
                        ? bg.getConstantState().newDrawable().mutate()
                        : bg;
                bgCopy.setBounds(-pad, -pad, size + pad, size + pad);
                bgCopy.draw(canvas);
            }

            Drawable fg = adaptive.getForeground();
            if (fg != null) {
                Drawable fgCopy = fg.getConstantState() != null
                        ? fg.getConstantState().newDrawable().mutate()
                        : fg;
                canvas.save();
                canvas.scale(fgInsetScale, fgInsetScale, size * 0.5f, size * 0.5f);
                fgCopy.setBounds(-pad, -pad, size + pad, size + pad);
                fgCopy.draw(canvas);
                canvas.restore();
            }

            // Mask with anti-aliased BitmapShader path so Circle edges are razor-smooth
            Bitmap masked = applyShapeMask(composed, shape, 1.0f, false);
            if (masked != null && masked != composed) {
                composed.recycle();
                return masked;
            }
            return composed;
        } catch (Throwable ignored) {
            return null;
        }
    }

    private static Drawable wrapFinal(Resources hostRes, Bitmap src, IconPackConfig cfg) {
        if (src == null) {
            return null;
        }
        Bitmap shaped = src;
        if (cfg.iconShape != IconPackConfig.SHAPE_ORIGINAL) {
            Bitmap masked = applyShapeMask(
                    src, cfg.iconShape, cfg.getShapeZoomFactor(), cfg.trimPadding);
            if (masked != null) {
                shaped = masked;
            }
        }
        return wrapScaled(hostRes, shaped, cfg.getScaleFactor());
    }

    /**
     * Clips any square, squircle, or padded icon bitmap into the chosen geometric shape
     * with anti-aliased BitmapShader rendering and optional transparent-padding trim + fill zoom.
     */
    static Bitmap applyShapeMask(Bitmap src, int shape, float zoomFactor, boolean trimPadding) {
        if (src == null || src.isRecycled() || shape == IconPackConfig.SHAPE_ORIGINAL) {
            return src;
        }
        try {
            final int size = 192;
            Rect srcRect = trimPadding
                    ? findOpaqueBounds(src)
                    : new Rect(0, 0, src.getWidth(), src.getHeight());
            int cropW = Math.max(1, srcRect.width());
            int cropH = Math.max(1, srcRect.height());

            // Center-crop to a square based on the larger opaque dimension so aspect ratio never distorts
            int side = Math.max(cropW, cropH);
            float cx = (srcRect.left + srcRect.right) * 0.5f;
            float cy = (srcRect.top + srcRect.bottom) * 0.5f;

            // Apply zoomFactor (>1 zooms in so rounded/squircle corners bleed cleanly past a Circle edge)
            float zoom = Math.max(0.75f, Math.min(zoomFactor, 1.6f));
            float drawScale = (size / (float) side) * zoom;

            Bitmap out = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888);
            Canvas canvas = new Canvas(out);

            BitmapShader shader = new BitmapShader(src, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP);
            Matrix matrix = new Matrix();
            matrix.postTranslate(-cx, -cy);
            matrix.postScale(drawScale, drawScale);
            matrix.postTranslate(size * 0.5f, size * 0.5f);
            shader.setLocalMatrix(matrix);

            Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
            paint.setShader(shader);

            Path path = buildShapePath(size, shape);
            canvas.drawPath(path, paint);
            return out;
        } catch (Throwable ignored) {
            return src;
        }
    }

    private static Rect findOpaqueBounds(Bitmap bmp) {
        int w = bmp.getWidth();
        int h = bmp.getHeight();
        if (w <= 0 || h <= 0) {
            return new Rect(0, 0, w, h);
        }
        int step = Math.max(1, Math.min(w, h) / 64);
        int minX = w, minY = h, maxX = -1, maxY = -1;
        for (int y = 0; y < h; y += step) {
            for (int x = 0; x < w; x += step) {
                int alpha = (bmp.getPixel(x, y) >>> 24) & 0xFF;
                if (alpha > 20) {
                    if (x < minX) minX = x;
                    if (y < minY) minY = y;
                    if (x > maxX) maxX = x;
                    if (y > maxY) maxY = y;
                }
            }
        }
        if (maxX < minX || maxY < minY) {
            return new Rect(0, 0, w, h);
        }
        int right = Math.min(w, maxX + step);
        int bottom = Math.min(h, maxY + step);
        // Only trim if there is actually meaningful empty padding (>4%)
        if ((right - minX) > w * 0.96f && (bottom - minY) > h * 0.96f) {
            return new Rect(0, 0, w, h);
        }
        return new Rect(minX, minY, right, bottom);
    }

    private static Path buildShapePath(int size, int shape) {
        Path p = new Path();
        float s = (float) size;
        float r = s * 0.5f;
        switch (shape) {
            case IconPackConfig.SHAPE_CIRCLE:
                p.addCircle(r, r, r, Path.Direction.CW);
                break;
            case IconPackConfig.SHAPE_SQUIRCLE: {
                // Smooth OneUI / ColorOS super-ellipse approximation
                float k = s * 0.08f;
                p.moveTo(r, 0f);
                p.cubicTo(s - k, 0f, s, k, s, r);
                p.cubicTo(s, s - k, s - k, s, r, s);
                p.cubicTo(k, s, 0f, s - k, 0f, r);
                p.cubicTo(0f, k, k, 0f, r, 0f);
                p.close();
                break;
            }
            case IconPackConfig.SHAPE_ROUNDED_SQUARE: {
                float cr = s * 0.28f;
                p.addRoundRect(new RectF(0f, 0f, s, s), cr, cr, Path.Direction.CW);
                break;
            }
            case IconPackConfig.SHAPE_SQUARE: {
                float cr = s * 0.10f;
                p.addRoundRect(new RectF(0f, 0f, s, s), cr, cr, Path.Direction.CW);
                break;
            }
            case IconPackConfig.SHAPE_TEARDROP: {
                float big = s * 0.50f;
                float small = s * 0.14f;
                float[] radii = new float[] {
                        big, big,
                        big, big,
                        small, small,
                        big, big
                };
                p.addRoundRect(new RectF(0f, 0f, s, s), radii, Path.Direction.CW);
                break;
            }
            default:
                p.addRect(0f, 0f, s, s, Path.Direction.CW);
                break;
        }
        return p;
    }

    private static Drawable wrapScaled(Resources hostRes, Bitmap src, float scaleFactor) {
        if (src == null) {
            return null;
        }
        if (Math.abs(scaleFactor - 1.0f) < 0.01f) {
            return new ThemedIconDrawable(hostRes, src);
        }
        int size = 192;
        Bitmap out = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888);
        Canvas canvas = new Canvas(out);
        Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
        int scaled = Math.max(16, Math.round(size * Math.min(scaleFactor, 1.25f)));
        int off = (size - scaled) / 2;
        canvas.drawBitmap(src, null, new Rect(off, off, off + scaled, off + scaled), paint);
        return new ThemedIconDrawable(hostRes, out);
    }
}
