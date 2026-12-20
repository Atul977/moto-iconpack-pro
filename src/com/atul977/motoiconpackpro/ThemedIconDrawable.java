package com.atul977.motoiconpackpro;

import android.content.res.Resources;
import android.graphics.Bitmap;
import android.graphics.drawable.BitmapDrawable;

/**
 * Marker BitmapDrawable subclass so BaseIconFactory hooks can distinguish icon-pack drawables
 * from system icons and preserve transparent/shapeless packs without forced white boxes.
 */
final class ThemedIconDrawable extends BitmapDrawable {
    ThemedIconDrawable(Resources res, Bitmap bitmap) {
        super(res, bitmap);
    }
}
