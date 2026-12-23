# Moto IconPack Pro

Xposed module for **Motorola Hello UI Launcher (`com.motorola.launcher3`, Android 15–17)** that applies any standard third-party icon pack — **without hooking `system_server`** and **without relying on Motorola's limited `IconPacksActivity`**.

## Features

- **Universal `appfilter.xml` Engine:** Scans ADW, Nova, Apex, GO, Lawnchair, OnePlus, Next, Sony, LG, ASUS, and Motorola intents **plus** any installed APK containing `appfilter.xml` (`res/xml/appfilter.xml` or `assets/appfilter.xml`).
- **Smart Adaptive Fallback Framing:** Unthemed `AdaptiveIconDrawable` apps render their background full-bleed inside the chosen shape and center their foreground with safe-zone inset (`108dp → 72dp`, `0.86×` fg scale) so wide text logos (banking/UPI apps) never clip against Circle edges.
- **Icon Shape Masking:** Force any square or squircle pack into **Circle**, **Squircle**, **Rounded square**, **Square**, or **Teardrop** (or **Original**), with automatic transparent-padding trim, adjustable fill zoom (`95%`–`130%`), and a live preview strip.
- **Preserve Original Shape:** Skips `BaseIconFactory.normalizeAndWrapToAdaptiveIcon` for themed drawables so transparent/shapeless packs and custom shape masks render without forced white/black boxes.
- **Dynamic Calendar Icons:** Supports `<calendar component="..." prefix="..."/>` day-of-month icons.
- **Automatic Icon Cache Refresh:** Appends the active pack and config version to `IconProvider.getSystemIconState()` so Launcher3 automatically rebuilds `app_icons.db` when restarting.
- **Curated Visual Per-App Overrides:** 4-column icon grid defaulting to **Suggested** icons only (original app icon, matching icons from *every* installed icon pack, app-keyword variants, and icons mapped to your installed apps) — filtering out missing/broken/utility resources. Includes a **Search pack** tab when you want to search valid icons manually.
- **Custom Icon Scale & Manual Icon Size:** Resize icon-pack drawables (`80%`–`125%`) and manually adjust the actual launcher icon grid size (`24 dp`–`90 dp`, or `Default`) across home screen, folders, and app drawer.

## Module Scope (Vector / LSPosed)

Enable **Moto IconPack Pro** and check:
- `com.motorola.launcher3`

No `system_server` scope or reboot is required.

## Usage

1. Install any Play Store icon pack.
2. Open **Moto IconPack Pro**, select the icon pack, and adjust options if desired.
3. Tap **Apply** → **Open Launcher Info** → **Force stop** once to refresh the launcher's icon cache.

## Building

```bash
./build.sh
```

Or build automatically via **GitHub Actions** (`Build APK` workflow).
