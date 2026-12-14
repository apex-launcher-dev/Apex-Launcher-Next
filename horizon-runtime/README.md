# Apex Launcher Next — Horizon Dual-Runtime Integration (`horizon-runtime`)

This directory integrates the native **Horizon** engine (`horizon-rust/horizon` core + `saryu14-hyc/horizon-android` MIT Android port) with Apex Launcher Next's **Java JVM** runtime (`DualRuntimePolicy`), Vulkan driver manager (`PanVK` / `Turnip` / imported AdrenoTools), and **Control Map (`LayerController` + FCL/PojaRush HUD + Virtual Mouse)**.

## License Boundary (Strict Compliance)
- **Apex Launcher Next:** GPL-3.0 + RVCLapk1.1
- **Horizon core (`horizon-rust/horizon`):** GNU LGPL-3.0
- **`saryu14-hyc/horizon-android` port:** MIT License
- **`starling-client/starling`:** Only design knowledge of general Android optimizations and MIT commits at/before `97dd36553a67cbd7af3038603464f7725b9efaa0` are referenced. **No PolyForm Shield source files or code from post-`97dd3655` Starling commits are copied into this repository.**

## Filtered Android Optimizations Included
1. **16 MiB Rust Main Stack (`RUST_MIN_STACK=16777216`)**: Prevents stack overflow during shader/chunk initialization on ARM64 Android.
2. **Custom Vulkan Driver Hook (`apex_vulkan.rs` + `wgpu-hal` `set_custom_get_instance_proc_addr`)**: Routes `wgpu`'s `ash::Entry` through `HORIZON_VULKAN_DRIVER` (`libvulkan_panfrost.so` for Mali Bifrost/Valhall/5th-Gen PanVK with `PAN_I_WANT_A_BROKEN_VULKAN_DRIVER=1`, or Turnip `libvulkan_freedreno.so` for Adreno).
3. **big.LITTLE Core Affinity & Timer Slack (`apex_android_opt.rs`)**: Pins render/game threads to big/prime CPU cores discovered via `/sys/devices/system/cpu/cpu*/cpufreq/cpuinfo_max_freq` and trims kernel wake-up jitter.
4. **Gallery & Media Store Protection (`.nomedia`)**: Drops `.nomedia` into horizon cache/game directories so extracted asset PNGs never pollute Android Photo Gallery.
5. **Direct Native Headless Launch (`HORIZON_APEX_DIRECT=1`)**: Skips Horizon's internal Rust launcher UI completely and launches straight via `game_launch::start(LaunchRequest)`.
6. **Control Map JNI Bridge (`apex_bridge.rs` <-> `HorizonBridge.kt`)**: Routes Apex's `CallbackBridge.InputRedirect` (on-screen Control Map buttons, virtual camera delta swipe, hotbar, gyroscope, gamepad, and soft keyboard IME) straight into Horizon's `Game` event loop, and notifies `ZLBridgeStates.changeCursorMode` whenever Horizon grabs or releases the cursor.
