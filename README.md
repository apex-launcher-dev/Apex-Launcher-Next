<div align="center">

<img src="CryogenicLauncher/src/main/res/drawable/img_apex_brand.png" alt="Apex Launcher" width="128" />

# Apex Launcher

### Charcoal Red Liquid Glass UI/UX + ARM Mali PanVK & Multi-GPU *Minecraft: Java Edition* Launcher for Android

[![Release](https://img.shields.io/github/v/release/apex-launcher-dev/Apex-Launcher-Next?include_prereleases&label=Release&color=db324b)](https://github.com/apex-launcher-dev/Apex-Launcher-Next/releases)
[![Status: Hiatus](https://img.shields.io/badge/Status-Hiatus-f59e0b.svg)](#about)
[![Release APK CI](https://github.com/apex-launcher-dev/Apex-Launcher-Next/actions/workflows/release_apk.yml/badge.svg)](https://github.com/apex-launcher-dev/Apex-Launcher-Next/actions/workflows/release_apk.yml)
[![Debug APKs CI](https://github.com/apex-launcher-dev/Apex-Launcher-Next/actions/workflows/debug_apk.yml/badge.svg)](https://github.com/apex-launcher-dev/Apex-Launcher-Next/actions/workflows/debug_apk.yml)
[![License: GPL v3](https://img.shields.io/badge/License-GPLv3-blue.svg)](LICENSE)
[![Donate: SociaBuzz](https://img.shields.io/badge/Donate-SociaBuzz-ff4d67)](https://sociabuzz.com/saryu14_hyc/tribe)

</div>

---

> [!WARNING]
> **⚠️ Project Status: Temporary Hiatus / Reduced Development**
>
> Development of Apex Launcher is currently experiencing a temporary slowdown due to several ongoing responsibilities and internal commitments throughout December, including RP server management, funding matters, server administration, and other projects.
>
> **Apex Launcher is NOT discontinued or abandoned.**
>
> Updates and maintenance will continue, but releases may be infrequent and development will progress gradually until these responsibilities are resolved.
>
> Once everything is settled, development will return to a more active pace, with larger updates, major improvements, and the continuation of our long-term roadmap.
>
> Thank you for your patience, understanding, and continued support.
>
> — Apex Launcher Team 🍀

## About

**Apex Launcher** (`apex-launcher-dev/Apex-Launcher-Next`, package `com.apexlauncher.next`) is maintained by **Apex Team** (Founder / Developer: [**saryu14-hyc**](https://github.com/saryu14-hyc)). It succeeds the archived legacy repository [`apex-launcher-dev/Apex-Launcher`](https://github.com/apex-launcher-dev/Apex-Launcher).

Apex Launcher combines the modern **Cryogenic Launcher** interface base (**Charcoal Red** default theme, **Liquid Glass**, Theme Studio, Home Cards, HUD systems, and CryoMods) with Apex Launcher's native GPU detection, built-in **ARM Mali PanVK** driver support, and pre-launch component verification.

> [!IMPORTANT]
> **Based on Cryogenic Launcher by RussoViller.**
>
> **Cryogenic Launcher — created by RussoViller** ([`RussoViller/Cryogenic-Launcher`](https://github.com/RussoViller/Cryogenic-Launcher)), built on the codebase of [**Zalith Launcher 2**](https://github.com/ZalithLauncher/ZalithLauncher2) and **PojavLauncher** under **GNU GPL-3.0** and [**RVCLapk1.1**](RVCLapk1.0.md).
>
> Apex Launcher is an independent modified derivative. It is **not** an official Cryogenic Launcher or Zalith Launcher 2 release, and is not affiliated with or endorsed by RussoViller, Zalith Launcher 2, Mojang, or Microsoft.

---

## ✨ Features

### UI/UX & Launcher Capabilities
- **Charcoal Red Default Theme (`Apex Crimson`):** Neutral dark charcoal surfaces (`#121214` / `#1C1C20`) paired with crimson accents (`#FF4D67` / `#DB324B`) active out-of-the-box across Splash, Welcome, Unpack, Shell, and Liquid Glass — with **Cryogenic** Ice Blue and 12+ other themes selectable in **Theme Studio**.
- **Liquid Glass & Theme Studio:** Real-time preview, color saturation/vibrance/contrast sliders, animated gradients, custom wallpapers, presets, and Rest Mode.
- **Account & Wardrobe Management:** Microsoft, offline, and Yggdrasil (`authlib-injector` / Ely.by / Nide8) accounts with skin & cape support.
- **Download Center:** Install Minecraft versions, loaders, mods, shaders, modpacks, resource packs, and worlds.
- **In-Game Tools & Streaming:**
  - **ChunkBase** (`cubiomes`) biome/structure finder & **Delete Chunks** world trimmer.
  - **HUD Systems:** Cryogenic, FCL, and PojaRush HUDs with dedicated editors.
  - **TikTok Live** (`RootEncoder`), **Streamer Mode** overlays, **Secondary Version** floating window, in-game music player, file manager, gamepad support, and full config export/import.
- **Upstream Sync (`Cryogenic Launcher r2.0.1` / `f8a88ee`):** Includes **CryoMods API 4** (client-side `CryoBridge` menus & menu skins), **Hyoka** 3D AI assistant, **Terracotta** multiplayer, **Launcher Logs**, **Schematics** crash fixes, **Ely.by** DNS/timeout fix, **SDL 26.x** keyboard fix, and new themes (`Veneno`, `Ice Cream`, `Blood Moon`, `Love`). See [`CryoMod-Tutorial.txt`](CryoMod-Tutorial.txt) and [`cmod-sdk`](cmod-sdk).

### GPU Detection, ARM Mali PanVK & Launch Stability
- **Built-in PanVK (`arm64-v8a`):** Bundles `libvulkan_panfrost.so` from [**`JimVulkan/mali-panvk`**](https://github.com/JimVulkan/mali-panvk) (Mesa 27.0.0 Vulkan 1.4) for **Bifrost**, **Valhall**, and **5th Gen** ARM Mali GPUs on Android 12+ via `liblinkerhook` and `/dev/mali0` (`PAN_I_WANT_A_BROKEN_VULKAN_DRIVER=1`).
- **Custom Vulkan Driver Import:** Safe `.zip` importer for Turnip and PanVK drivers with zip-slip protection, SHA-256 tracking, and custom driver deletion.
- **Multi-GPU & Renderer Auto-Config:** Identifies ARM Mali (`Midgard` through `5th Gen`), Qualcomm Adreno, Imagination PowerVR, and Samsung Xclipse (`GpuInfo`, `VulkanCapabilities`) to apply safe **MobileGlues** presets, Mesa disk shader cache, big.LITTLE CPU core affinity (`bigcoreaffinity.c`), and 24-bit → 16-bit EGL depth fallback (`gl_bridge.c`).
- **Pre-Launch Component Integrity:** Verifies byte lengths & CRC32 checksums of core agent JARs (`authlib-injector.jar`, `nide8auth.jar`, Caciocavallo, `MioLibPatcher`) before launching the JVM and repairs corrupted assets automatically.

---

## 📱 Releases & Installation

| Item | Details |
|---|---|
| Application | Apex Launcher |
| Package ID | `com.apexlauncher.next` (normal) · `com.apexlauncher.next.is` (Internal Storage `-IS`) |
| Architectures | `arm64-v8a` · `armeabi-v7a` (+ `-IS` variants) |
| Latest Stable | `v3.0.1` (`arm64-v8a`, `armeabi-v7a`, `arm64-v8a-IS`, `armeabi-v7a-IS`) |
| Previous Release | `v3.0.0` (`arm64-v8a`) · `v3.0.1-pre1` (pre-release) |
| Maintainer | **Apex Team** ([saryu14-hyc](https://github.com/saryu14-hyc)) |
| Support / Donate (Apex Team) | [**SociaBuzz (`saryu14_hyc`)**](https://sociabuzz.com/saryu14_hyc/tribe) |

1. Download the signed `.apk` matching your device from [**Releases**](https://github.com/apex-launcher-dev/Apex-Launcher-Next/releases) (`arm64-v8a` is recommended for 64-bit Android devices; `-IS` stores game files in internal storage and installs alongside the standard build).
2. Open the APK on your Android device (allow unknown sources if prompted) and install.
3. Only install APKs from trusted sources.

> [!NOTE]
> Both `arm64-v8a` and `armeabi-v7a` (32-bit ARM), along with their `-IS` Internal Storage variants, are built and released; built-in PanVK (`libvulkan_panfrost.so`) is supported on `arm64-v8a` devices with Bifrost/Valhall/5th-Gen Mali GPUs on Android 12+.

---

## 🧩 Build From Source & Verification

Full environment requirements are documented in [`BUILDING.md`](BUILDING.md) (JDK 21, Android SDK `compileSdk 37` / `platforms;android-37.2`, NDK `25.2.9519653`, Rust + `cargo-ndk`).

```bash
# 1. Run standalone 6-gate repository audit
python3 scripts/apex_audit.py

# 2. Run Compose UI, GPU, PanVK & versioning unit tests (arm64)
./gradlew :CryogenicLauncher:testDebugUnitTest \
  --tests "com.russoviller.cryogenic.ui.ApexUiAndConfigVerifierTest" \
  --tests "com.russoviller.cryogenic.game.plugin.driver.DriverMetaTest" \
  --tests "com.russoviller.cryogenic.game.renderer.mali.MaliGpuTuningTest" \
  --tests "com.russoviller.cryogenic.game.launch.MaliLaunchEnvTest" \
  --tests "com.russoviller.cryogenic.viewmodel.CryoVersionCodeTest" \
  -Darch=arm64

# 3. Build Release APK (arm64-v8a)
./gradlew :CryogenicLauncher:assembleRelease -Darch=arm64
```

Without the Apex release keystore (`CryogenicLauncher/apex_launcher.jks`, kept out of Git via CI secrets), Gradle release outputs require your own signing key. Debug CI artifacts are signed with `.github/ci/debug.keystore`.

---

## ⚖️ Licensing, Signing & Credits

This repository is licensed under **[GNU GPL-3.0](LICENSE)** with supplemental **Section 7** terms under [**RVCLapk1.1**](RVCLapk1.0.md) (see also [`NOTICE`](NOTICE)):

- **Required Attribution:** Every copy must visibly preserve **"Cryogenic Launcher — created by RussoViller"** (`https://github.com/RussoViller/Cryogenic-Launcher`) and **"Based on Cryogenic Launcher by RussoViller."** inside the application and source notices.
- **Release Signing Proof:**
  - **Apex Launcher Next** releases in this repository are signed with Apex Launcher's certificate (`SHA-256: 08:82:C4:5D:3B:08:D8:92:F2:B8:5D:40:5A:69:E8:B8:0E:09:01:4A:63:83:C9:1B:05:F2:DE:FA:93:9F:B4:46`).
  - Official **Cryogenic Launcher** releases by RussoViller are signed with RussoViller's certificate (`SHA-256: c7:3a:73:77:aa:07:50:7b:2f:21:52:91:c9:1f:0e:2f:88:e1:6e:3b:88:21:9a:ff:ce:f5:65:18:ac:30:aa:56`).
- **Inherited Code & Third-Party Libraries:** Retain their respective copyright notices and licenses.

### Open-Source Credits
- **Upstream Base:** [**Cryogenic Launcher**](https://github.com/RussoViller/Cryogenic-Launcher) (RussoViller), [**Zalith Launcher 2**](https://github.com/ZalithLauncher/ZalithLauncher2) (MovTery and contributors), [**PojavLauncher**](https://github.com/PojavLauncherTeam/PojavLauncher)
- **GPU, Renderers & Native:** [**JimVulkan/mali-panvk**](https://github.com/JimVulkan/mali-panvk), [**Mesa / PanVK**](https://mesa3d.org/), [**MobileGlues**](https://github.com/MobileGL-Dev/MobileGlues), [**cubiomes**](https://github.com/Cubitect/cubiomes) (MIT), [**SDL3**](https://github.com/libsdl-org/SDL), [**ByteHook**](https://github.com/bytedance/bhook)
- **UI, Media & HUD Credits:** Jetpack Compose, Material 3 Expressive, Navigation 3, [**Miuix**](https://github.com/compose-miuix-ui/miuix) (Apache-2.0), [**RootEncoder**](https://github.com/pedroSG94/RootEncoder) (Apache-2.0), [**Fold Craft Launcher**](https://github.com/FCL-Team/FoldCraftLauncher) (GPL-3.0), [**PojaRush**](https://github.com/WandersTest3/Pojarush_Test3) (WandersTest3)
