package com.atul977.motoiconpackpro;

import de.robv.android.xposed.IXposedHookLoadPackage;
import de.robv.android.xposed.XposedBridge;
import de.robv.android.xposed.callbacks.XC_LoadPackage;

/**
 * Xposed entry point for Moto IconPack Pro.
 * Scoped strictly to com.motorola.launcher3 — zero system_server hooks, zero reboot required.
 */
public final class MainHook implements IXposedHookLoadPackage {
    static final String TAG = "MotoIconPackPro";

    @Override
    public void handleLoadPackage(XC_LoadPackage.LoadPackageParam lpparam) {
        if (lpparam == null || lpparam.packageName == null) {
            return;
        }
        try {
            if ("com.motorola.launcher3".equals(lpparam.packageName)) {
                Launcher3IconHook.init(lpparam);
            }
        } catch (Throwable t) {
            XposedBridge.log(TAG + ": error initializing hooks for " + lpparam.packageName);
            XposedBridge.log(t);
        }
    }
}
