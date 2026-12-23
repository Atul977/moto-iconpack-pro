package com.atul977.motoiconpackpro;

import android.content.ContentResolver;
import android.content.Context;
import android.content.SharedPreferences;
import android.database.Cursor;
import android.net.Uri;
import android.os.Bundle;

import java.util.Collections;
import java.util.HashMap;
import java.util.Map;

/**
 * Shared preference contract between SettingsActivity and com.motorola.launcher3 hooks.
 */
final class IconPackConfig {
    static final String MODULE_PKG = "com.atul977.motoiconpackpro";
    static final String AUTHORITY = MODULE_PKG + ".config";
    static final Uri CONFIG_URI = Uri.parse("content://" + AUTHORITY + "/prefs");
    static final String PREFS_NAME = "moto_iconpack_pro_prefs";
    static final String ACTION_CONFIG_CHANGED = MODULE_PKG + ".ACTION_CONFIG_CHANGED";
    static final String ACTION_RESTART_LAUNCHER = MODULE_PKG + ".ACTION_RESTART_LAUNCHER";
    static final String EXTRA_CREATOR_PI = "creator_pi";

    static final String KEY_PACK_PKG = "pack_pkg";
    static final String KEY_MASK_UNTHEMED = "mask_unthemed";
    static final String KEY_PRESERVE_SHAPE = "preserve_shape";
    static final String KEY_DYNAMIC_CALENDAR = "dynamic_calendar";
    static final String KEY_ICON_SCALE_PCT = "icon_scale_pct";
    static final String KEY_ICON_SIZE_DP = "icon_size_dp";
    static final String KEY_ICON_SHAPE = "icon_shape";
    static final String KEY_SHAPE_ZOOM_PCT = "shape_zoom_pct";
    static final String KEY_TRIM_PADDING = "trim_padding";
    static final String KEY_CONFIG_VERSION = "config_version";
    static final String KEY_OVERRIDES = "overrides_map";

    // Shape mask options
    static final int SHAPE_ORIGINAL = 0;
    static final int SHAPE_CIRCLE = 1;
    static final int SHAPE_SQUIRCLE = 2;
    static final int SHAPE_ROUNDED_SQUARE = 3;
    static final int SHAPE_SQUARE = 4;
    static final int SHAPE_TEARDROP = 5;

    static final int MIN_ICON_SIZE_DP = 24;
    static final int MAX_ICON_SIZE_DP = 90;

    final String packPkg;
    final boolean maskUnthemed;
    final boolean preserveShape;
    final boolean dynamicCalendar;
    final int iconScalePct;
    final int iconSizeDp;
    final int iconShape;
    final int shapeZoomPct;
    final boolean trimPadding;
    final long configVersion;
    final Map<String, String> overrides;

    private IconPackConfig(
            String packPkg,
            boolean maskUnthemed,
            boolean preserveShape,
            boolean dynamicCalendar,
            int iconScalePct,
            int iconSizeDp,
            int iconShape,
            int shapeZoomPct,
            boolean trimPadding,
            long configVersion,
            Map<String, String> overrides) {
        this.packPkg = packPkg == null ? "" : packPkg.trim();
        this.maskUnthemed = maskUnthemed;
        this.preserveShape = preserveShape;
        this.dynamicCalendar = dynamicCalendar;
        this.iconScalePct = clamp(iconScalePct, 70, 140);
        this.iconSizeDp = iconSizeDp <= 0 ? 0 : clamp(iconSizeDp, MIN_ICON_SIZE_DP, MAX_ICON_SIZE_DP);
        this.iconShape = iconShape;
        this.shapeZoomPct = clamp(shapeZoomPct, 85, 145);
        this.trimPadding = trimPadding;
        this.configVersion = configVersion;
        this.overrides = overrides == null
                ? Collections.emptyMap()
                : Collections.unmodifiableMap(new HashMap<>(overrides));
    }

    static IconPackConfig defaults() {
        return new IconPackConfig(
                "", true, true, true, 100, 0, SHAPE_ORIGINAL, 110, true, 1L, Collections.emptyMap());
    }

    boolean isEnabled() {
        return !packPkg.isEmpty();
    }

    float getScaleFactor() {
        return iconScalePct / 100f;
    }

    float getShapeZoomFactor() {
        return shapeZoomPct / 100f;
    }

    private static int clamp(int v, int min, int max) {
        if (v < min) {
            return min;
        }
        if (v > max) {
            return max;
        }
        return v;
    }

    static String shapeLabel(int shape) {
        switch (shape) {
            case SHAPE_CIRCLE:
                return "Circle";
            case SHAPE_SQUIRCLE:
                return "Squircle";
            case SHAPE_ROUNDED_SQUARE:
                return "Rounded square";
            case SHAPE_SQUARE:
                return "Square";
            case SHAPE_TEARDROP:
                return "Teardrop";
            case SHAPE_ORIGINAL:
            default:
                return "Original (pack default)";
        }
    }

    static SharedPreferences prefs(Context ctx) {
        return ctx.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
    }

    static IconPackConfig loadLocal(Context ctx) {
        SharedPreferences sp = prefs(ctx);
        return new IconPackConfig(
                sp.getString(KEY_PACK_PKG, ""),
                sp.getBoolean(KEY_MASK_UNTHEMED, true),
                sp.getBoolean(KEY_PRESERVE_SHAPE, true),
                sp.getBoolean(KEY_DYNAMIC_CALENDAR, true),
                sp.getInt(KEY_ICON_SCALE_PCT, 100),
                sp.getInt(KEY_ICON_SIZE_DP, 0),
                sp.getInt(KEY_ICON_SHAPE, SHAPE_ORIGINAL),
                sp.getInt(KEY_SHAPE_ZOOM_PCT, 110),
                sp.getBoolean(KEY_TRIM_PADDING, true),
                sp.getLong(KEY_CONFIG_VERSION, 1L),
                decodeOverrides(sp.getString(KEY_OVERRIDES, "")));
    }

    static void bumpVersionAndNotify(Context ctx) {
        SharedPreferences sp = prefs(ctx);
        long next = sp.getLong(KEY_CONFIG_VERSION, 1L) + 1L;
        sp.edit().putLong(KEY_CONFIG_VERSION, next).apply();
        try {
            ctx.getContentResolver().notifyChange(CONFIG_URI, null);
        } catch (Throwable ignored) {
        }
    }

    static IconPackConfig loadRemote(Context ctx) {
        if (ctx == null) {
            return defaults();
        }
        ContentResolver cr = ctx.getContentResolver();
        Cursor c = null;
        try {
            c = cr.query(CONFIG_URI, null, null, null, null);
            if (c != null && c.moveToFirst()) {
                Bundle e = c.getExtras();
                if (e != null) {
                    return new IconPackConfig(
                            e.getString(KEY_PACK_PKG, ""),
                            e.getBoolean(KEY_MASK_UNTHEMED, true),
                            e.getBoolean(KEY_PRESERVE_SHAPE, true),
                            e.getBoolean(KEY_DYNAMIC_CALENDAR, true),
                            e.getInt(KEY_ICON_SCALE_PCT, 100),
                            e.getInt(KEY_ICON_SIZE_DP, 0),
                            e.getInt(KEY_ICON_SHAPE, SHAPE_ORIGINAL),
                            e.getInt(KEY_SHAPE_ZOOM_PCT, 110),
                            e.getBoolean(KEY_TRIM_PADDING, true),
                            e.getLong(KEY_CONFIG_VERSION, 1L),
                            decodeOverrides(e.getString(KEY_OVERRIDES, "")));
                }
            }
        } catch (Throwable ignored) {
        } finally {
            if (c != null) {
                try {
                    c.close();
                } catch (Throwable ignored) {
                }
            }
        }
        return defaults();
    }

    static String encodeOverrides(Map<String, String> map) {
        if (map == null || map.isEmpty()) {
            return "";
        }
        StringBuilder sb = new StringBuilder();
        for (Map.Entry<String, String> entry : map.entrySet()) {
            if (entry.getKey() == null || entry.getValue() == null) {
                continue;
            }
            if (sb.length() > 0) {
                sb.append('\n');
            }
            sb.append(entry.getKey()).append('=').append(entry.getValue());
        }
        return sb.toString();
    }

    static Map<String, String> decodeOverrides(String raw) {
        if (raw == null || raw.isEmpty()) {
            return Collections.emptyMap();
        }
        Map<String, String> map = new HashMap<>();
        String[] lines = raw.split("\n");
        for (String line : lines) {
            int eq = line.indexOf('=');
            if (eq > 0 && eq < line.length() - 1) {
                map.put(line.substring(0, eq).trim(), line.substring(eq + 1).trim());
            }
        }
        return map;
    }
}
