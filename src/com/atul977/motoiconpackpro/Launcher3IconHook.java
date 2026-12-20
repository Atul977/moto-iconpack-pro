package com.atul977.motoiconpackpro;

import android.app.PendingIntent;
import android.content.BroadcastReceiver;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.pm.ActivityInfo;
import android.content.pm.LauncherActivityInfo;
import android.database.ContentObserver;
import android.graphics.drawable.Drawable;
import android.os.Handler;
import android.os.Looper;
import android.os.Process;

import de.robv.android.xposed.XC_MethodHook;
import de.robv.android.xposed.XposedBridge;
import de.robv.android.xposed.XposedHelpers;
import de.robv.android.xposed.callbacks.XC_LoadPackage;

/**
 * Hooks Motorola Hello UI Launcher3's IconProvider & BaseIconFactory so every standard
 * appfilter.xml icon pack works cleanly on Home Screen, App Drawer, Folders, and Recents.
 */
final class Launcher3IconHook {
    private static final String ICON_PROVIDER_CLASS = "com.android.launcher3.icons.IconProvider";
    private static final String BASE_ICON_FACTORY_CLASS = "com.android.launcher3.icons.BaseIconFactory";

    private static volatile IconPackConfig config = IconPackConfig.defaults();
    private static volatile boolean observerInstalled;
    private static volatile Context hostContext;

    private Launcher3IconHook() {}

    static void init(XC_LoadPackage.LoadPackageParam lpparam) {
        ClassLoader cl = lpparam.classLoader;
        hookIconProvider(cl);
        hookBaseIconFactory(cl);
        XposedBridge.log(MainHook.TAG + ": Launcher3 icon hooks installed");
    }

    private static void hookIconProvider(ClassLoader cl) {
        Class<?> cls = XposedHelpers.findClassIfExists(ICON_PROVIDER_CLASS, cl);
        if (cls == null) {
            XposedBridge.log(MainHook.TAG + ": " + ICON_PROVIDER_CLASS + " not found");
            return;
        }

        XposedBridge.hookAllConstructors(cls, new XC_MethodHook() {
            @Override
            protected void afterHookedMethod(MethodHookParam param) {
                if (param.args != null && param.args.length > 0 && param.args[0] instanceof Context) {
                    ensureInitialized((Context) param.args[0]);
                }
            }
        });

        XposedBridge.hookAllMethods(cls, "getSystemIconState", new XC_MethodHook() {
            @Override
            protected void beforeHookedMethod(MethodHookParam param) {
                Context ctx = extractProviderContext(param);
                if (ctx != null) {
                    ensureInitialized(ctx);
                }
            }

            @Override
            protected void afterHookedMethod(MethodHookParam param) {
                IconPackConfig cfg = config;
                if (cfg == null) {
                    return;
                }
                Object res = param.getResult();
                String base = res instanceof String ? (String) res : "";
                String suffix = "|mip:" + (cfg.isEnabled() ? cfg.packPkg : "off")
                        + ":" + cfg.configVersion;
                if (!base.contains("|mip:")) {
                    param.setResult(base + suffix);
                }
            }
        });

        XposedBridge.hookAllMethods(cls, "getIcon", new XC_MethodHook() {
            @Override
            protected void afterHookedMethod(MethodHookParam param) {
                IconPackConfig cfg = config;
                if (cfg == null || !cfg.isEnabled()) {
                    return;
                }
                Context ctx = extractProviderContext(param);
                if (ctx == null) {
                    ctx = hostContext;
                }
                if (ctx == null) {
                    return;
                }
                ensureInitialized(ctx);
                ComponentName comp = extractComponent(param.args);
                if (comp == null) {
                    return;
                }
                Drawable orig = param.getResult() instanceof Drawable
                        ? (Drawable) param.getResult() : null;
                Drawable themed = IconPackEngine.getIconForComponent(ctx, comp, orig, cfg);
                if (themed != null) {
                    param.setResult(themed);
                }
            }
        });
    }

    private static void hookBaseIconFactory(ClassLoader cl) {
        Class<?> cls = XposedHelpers.findClassIfExists(BASE_ICON_FACTORY_CLASS, cl);
        if (cls == null) {
            return;
        }

        // Prevent Moto Launcher3 from wrapping transparent/shapeless pack icons inside a white box
        XposedBridge.hookAllMethods(cls, "normalizeAndWrapToAdaptiveIcon", new XC_MethodHook() {
            @Override
            protected void beforeHookedMethod(MethodHookParam param) {
                IconPackConfig cfg = config;
                if (cfg == null || !cfg.isEnabled()) {
                    return;
                }
                if (!cfg.preserveShape && cfg.iconShape == IconPackConfig.SHAPE_ORIGINAL) {
                    return;
                }
                if (param.args == null || param.args.length == 0
                        || !(param.args[0] instanceof ThemedIconDrawable)) {
                    return;
                }
                // Write scale=1.0 into outScale[] if present (IconPackEngine already applied scale)
                for (Object arg : param.args) {
                    if (arg instanceof float[]) {
                        float[] arr = (float[]) arg;
                        if (arr.length > 0) {
                            arr[0] = 1.0f;
                        }
                    }
                }
                param.setResult(param.args[0]);
            }
        });
    }

    private static void ensureInitialized(Context ctx) {
        if (ctx == null) {
            return;
        }
        Context appCtx = ctx.getApplicationContext() != null ? ctx.getApplicationContext() : ctx;
        hostContext = appCtx;
        if (observerInstalled) {
            return;
        }
        synchronized (Launcher3IconHook.class) {
            if (observerInstalled) {
                return;
            }
            observerInstalled = true;
        }

        config = IconPackConfig.loadRemote(appCtx);

        try {
            appCtx.getContentResolver().registerContentObserver(
                    IconPackConfig.CONFIG_URI,
                    false,
                    new ContentObserver(new Handler(Looper.getMainLooper())) {
                        @Override
                        public void onChange(boolean selfChange) {
                            reloadConfig(appCtx);
                        }
                    });
        } catch (Throwable ignored) {
        }

        try {
            IntentFilter filter = new IntentFilter();
            filter.addAction(IconPackConfig.ACTION_CONFIG_CHANGED);
            filter.addAction(IconPackConfig.ACTION_RESTART_LAUNCHER);
            appCtx.registerReceiver(new BroadcastReceiver() {
                @Override
                public void onReceive(Context c, Intent intent) {
                    if (intent == null) {
                        return;
                    }
                    String action = intent.getAction();
                    if (IconPackConfig.ACTION_RESTART_LAUNCHER.equals(action)) {
                        handleRestartRequest(c, intent);
                    } else {
                        reloadConfig(c);
                    }
                }
            }, filter, Context.RECEIVER_EXPORTED);
        } catch (Throwable ignored) {
        }
    }

    private static void handleRestartRequest(Context ctx, Intent intent) {
        try {
            PendingIntent pi = intent.getParcelableExtra(
                    IconPackConfig.EXTRA_CREATOR_PI, PendingIntent.class);
            if (pi == null || !IconPackConfig.MODULE_PKG.equals(pi.getCreatorPackage())) {
                XposedBridge.log(MainHook.TAG + ": rejected unauthorized restart broadcast");
                return;
            }
            reloadConfig(ctx);
            XposedBridge.log(MainHook.TAG + ": restarting com.motorola.launcher3 to apply icon pack");
            new Handler(Looper.getMainLooper()).postDelayed(() -> {
                Process.killProcess(Process.myPid());
                System.exit(0);
            }, 120L);
        } catch (Throwable t) {
            XposedBridge.log(t);
        }
    }

    private static void reloadConfig(Context ctx) {
        try {
            IconPackConfig next = IconPackConfig.loadRemote(ctx);
            IconPackConfig prev = config;
            config = next;
            if (prev == null || !prev.packPkg.equals(next.packPkg)
                    || prev.configVersion != next.configVersion) {
                IconPackEngine.invalidateCache();
            }
        } catch (Throwable ignored) {
        }
    }

    private static Context extractProviderContext(XC_MethodHook.MethodHookParam param) {
        if (param.args != null && param.args.length > 0 && param.args[0] instanceof Context) {
            return (Context) param.args[0];
        }
        if (param.thisObject != null) {
            try {
                Object obj = XposedHelpers.getObjectField(param.thisObject, "mContext");
                if (obj instanceof Context) {
                    return (Context) obj;
                }
            } catch (Throwable ignored) {
            }
        }
        return null;
    }

    private static ComponentName extractComponent(Object[] args) {
        if (args == null || args.length == 0 || args[0] == null) {
            return null;
        }
        if (args[0] instanceof LauncherActivityInfo) {
            return ((LauncherActivityInfo) args[0]).getComponentName();
        }
        if (args[0] instanceof ActivityInfo) {
            ActivityInfo ai = (ActivityInfo) args[0];
            if (ai.packageName != null && ai.name != null) {
                return new ComponentName(ai.packageName, ai.name);
            }
        }
        return null;
    }
}
