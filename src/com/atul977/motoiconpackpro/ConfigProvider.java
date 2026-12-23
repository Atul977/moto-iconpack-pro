package com.atul977.motoiconpackpro;

import android.content.ContentProvider;
import android.content.ContentValues;
import android.content.Context;
import android.database.Cursor;
import android.database.MatrixCursor;
import android.net.Uri;
import android.os.Bundle;

/**
 * Read-only exported ContentProvider delivering active icon pack settings and overrides
 * to com.motorola.launcher3 with zero SELinux/XSharedPreferences permission issues.
 */
public final class ConfigProvider extends ContentProvider {
    private static final String[] COLUMNS = new String[] {"ok"};

    @Override
    public boolean onCreate() {
        return true;
    }

    @Override
    public Cursor query(
            Uri uri,
            String[] projection,
            String selection,
            String[] selectionArgs,
            String sortOrder) {
        Context ctx = getContext();
        if (ctx == null) {
            return null;
        }
        IconPackConfig cfg = IconPackConfig.loadLocal(ctx);
        Bundle extras = new Bundle();
        extras.putString(IconPackConfig.KEY_PACK_PKG, cfg.packPkg);
        extras.putBoolean(IconPackConfig.KEY_MASK_UNTHEMED, cfg.maskUnthemed);
        extras.putBoolean(IconPackConfig.KEY_PRESERVE_SHAPE, cfg.preserveShape);
        extras.putBoolean(IconPackConfig.KEY_DYNAMIC_CALENDAR, cfg.dynamicCalendar);
        extras.putInt(IconPackConfig.KEY_ICON_SCALE_PCT, cfg.iconScalePct);
        extras.putInt(IconPackConfig.KEY_ICON_SIZE_DP, cfg.iconSizeDp);
        extras.putInt(IconPackConfig.KEY_ICON_SHAPE, cfg.iconShape);
        extras.putInt(IconPackConfig.KEY_SHAPE_ZOOM_PCT, cfg.shapeZoomPct);
        extras.putBoolean(IconPackConfig.KEY_TRIM_PADDING, cfg.trimPadding);
        extras.putLong(IconPackConfig.KEY_CONFIG_VERSION, cfg.configVersion);
        extras.putString(IconPackConfig.KEY_OVERRIDES, IconPackConfig.encodeOverrides(cfg.overrides));

        MatrixCursor cursor = new MatrixCursor(COLUMNS, 1) {
            @Override
            public Bundle getExtras() {
                return extras;
            }
        };
        cursor.addRow(new Object[] {1});
        return cursor;
    }

    @Override
    public String getType(Uri uri) {
        return "vnd.android.cursor.item/vnd." + IconPackConfig.AUTHORITY;
    }

    @Override
    public Uri insert(Uri uri, ContentValues values) {
        return null;
    }

    @Override
    public int delete(Uri uri, String selection, String[] selectionArgs) {
        return 0;
    }

    @Override
    public int update(Uri uri, ContentValues values, String selection, String[] selectionArgs) {
        return 0;
    }
}
