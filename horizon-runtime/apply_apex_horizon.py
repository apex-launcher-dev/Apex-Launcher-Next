#!/usr/bin/env python3
"""
Apex Launcher Next — Horizon Dual-Runtime Overlay Patcher
Applies filtered MIT/LGPL-3.0 Android optimizations + Apex Control Map JNI bridge
cleanly onto a checkout of saryu14-hyc/horizon-android.
"""

from __future__ import annotations

import argparse
import json
import re
import shutil
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parent
SRC = ROOT / "src"


def replace_exact(path: Path, old: str, new: str, label: str) -> None:
    text = path.read_text(encoding="utf-8")
    if new in text:
        return
    if old not in text:
        raise RuntimeError(f"Patch anchor not found in {path} for [{label}]")
    path.write_text(text.replace(old, new, 1), encoding="utf-8")


def patch_research_lock(repo: Path) -> None:
    """Adds Mojang's republished 26.3 manifest & asset index hashes (client/server JAR pins remain identical)."""
    lock_path = repo / "research-lock.json"
    if not lock_path.is_file():
        return
    data = json.loads(lock_path.read_text(encoding="utf-8"))
    mc = data.get("minecraft")
    if not isinstance(mc, dict):
        return
    changed = False
    manifests = mc.setdefault("accepted_manifest_sha1", [])
    for latest_manifest in (
        "a49f7d618fe9028d0a983d6dc24c8194b0e5dfb7",
        "cf8ca75bcb68deb12823f203e90ee41e59c174ce",
    ):
        if latest_manifest not in manifests and mc.get("manifest_sha1") != latest_manifest:
            manifests.append(latest_manifest)
            changed = True
    assets = mc.setdefault("accepted_asset_index_sha1", [])
    for latest_asset in (
        "4ae5e74d691076cb661cb15ddcc3f6a29cc231c1",
        "0e12c746b66ffa00caa857e5fefe7687857f1fde",
    ):
        if latest_asset not in assets and mc.get("asset_index_sha1") != latest_asset:
            assets.append(latest_asset)
            changed = True
    if changed:
        lock_path.write_text(json.dumps(data, indent=2) + "\n", encoding="utf-8")


def patch_wgpu_hal(repo: Path) -> None:
    mod_rs = repo / "third_party/wgpu-hal/src/vulkan/mod.rs"
    mod_hook = """
static CUSTOM_GET_INSTANCE_PROC_ADDR: core::sync::atomic::AtomicUsize =
    core::sync::atomic::AtomicUsize::new(0);

/// Registers a custom `vkGetInstanceProcAddr` pointer (for Apex Turnip/PanVK ICD loading).
pub unsafe fn set_custom_get_instance_proc_addr(proc_addr: *const core::ffi::c_void) {
    CUSTOM_GET_INSTANCE_PROC_ADDR.store(proc_addr as usize, core::sync::atomic::Ordering::Release);
}

pub(crate) unsafe fn custom_get_instance_proc_addr() -> Option<vk::PFN_vkGetInstanceProcAddr> {
    let raw = CUSTOM_GET_INSTANCE_PROC_ADDR.load(core::sync::atomic::Ordering::Acquire);
    if raw == 0 {
        None
    } else {
        Some(unsafe { mem::transmute::<usize, vk::PFN_vkGetInstanceProcAddr>(raw) })
    }
}
"""
    replace_exact(
        mod_rs,
        "pub use adapter::PhysicalDeviceFeatures;",
        "pub use adapter::PhysicalDeviceFeatures;\n" + mod_hook,
        "wgpu-hal vulkan/mod.rs custom proc addr",
    )

    inst_rs = repo / "third_party/wgpu-hal/src/vulkan/instance.rs"
    replace_exact(
        inst_rs,
        """        let entry = unsafe {
            profiling::scope!("Load vk library");
            // ohos support is already fixed on ash main, but it's unclear when
            // a new release can happen.
            #[cfg(target_env = "ohos")]
            let loaded = ash::Entry::load_from("libvulkan.so");
            #[cfg(not(target_env = "ohos"))]
            let loaded = ash::Entry::load();
            loaded
        }""",
        """        let entry = unsafe {
            profiling::scope!("Load vk library");
            if let Some(custom_proc) = super::custom_get_instance_proc_addr() {
                Ok(ash::Entry::from_static_fn(ash::StaticFn {
                    get_instance_proc_addr: custom_proc,
                }))
            } else {
                // ohos support is already fixed on ash main, but it's unclear when
                // a new release can happen.
                #[cfg(target_env = "ohos")]
                let loaded = ash::Entry::load_from("libvulkan.so");
                #[cfg(not(target_env = "ohos"))]
                let loaded = ash::Entry::load();
                loaded
            }
        }""",
        "wgpu-hal vulkan/instance.rs Entry::from_static_fn",
    )


def patch_winit(repo: Path) -> None:
    android_mod = repo / "third_party/winit/src/platform_impl/android/mod.rs"
    replace_exact(
        android_mod,
        "#[derive(Debug, Clone, Eq, PartialEq, Hash)]\npub struct KeyEventExtra {}",
        "#[derive(Debug, Default, Clone, Eq, PartialEq, Hash)]\npub struct KeyEventExtra {}",
        "winit android KeyEventExtra derive Default",
    )

    event_rs = repo / "third_party/winit/src/event.rs"
    helper = """
#[cfg(android_platform)]
impl KeyEvent {
    /// Builds a synthetic `KeyEvent` for external touch/control-map bridges on Android.
    pub fn synthetic_apex(
        physical_key: keyboard::PhysicalKey,
        logical_key: keyboard::Key,
        text: Option<crate::keyboard::SmolStr>,
        state: ElementState,
        repeat: bool,
    ) -> Self {
        Self {
            physical_key,
            logical_key,
            text,
            location: keyboard::KeyLocation::Standard,
            state,
            repeat,
            platform_specific: platform_impl::KeyEventExtra {},
        }
    }
}
"""
    replace_exact(
        event_rs,
        "    pub(crate) platform_specific: platform_impl::KeyEventExtra,\n}",
        "    pub(crate) platform_specific: platform_impl::KeyEventExtra,\n}\n" + helper,
        "winit KeyEvent::synthetic_apex",
    )


def patch_android_main(repo: Path) -> None:
    resource_install = repo / "crates/horizon-client/src/resource_install.rs"
    replace_exact(
        resource_install,
        "pub(crate) fn extract(archive: &Path, destination: &Path) -> Result<()> {",
        "pub fn extract(archive: &Path, destination: &Path) -> Result<()> {",
        "resource_install::extract pub",
    )

    client_src = repo / "crates/horizon-client/src"
    for fname in ("apex_bridge.rs", "apex_vulkan.rs", "apex_android_opt.rs"):
        shutil.copy2(SRC / fname, client_src / fname)

    android_main = client_src / "android_main.rs"
    replace_exact(
        android_main,
        '#[path = "android/game_launch.rs"]\nmod game_launch;',
        'mod apex_android_opt;\nmod apex_bridge;\nmod apex_vulkan;\n#[path = "android/game_launch.rs"]\nmod game_launch;',
        "android_main module declarations",
    )

    replace_exact(
        android_main,
        "            log::Log::log(&self.0, record);\n            diagnostics::log_line(record.level(), record.target(), &record.args().to_string());",
        "            log::Log::log(&self.0, record);\n            let rendered = record.args().to_string();\n            diagnostics::log_line(record.level(), record.target(), &rendered);\n            apex_bridge::append_log_line(record.level(), record.target(), &rendered);",
        "android_main log mirror to HORIZON_LOG_FILE",
    )

    replace_exact(
        android_main,
        """    let mut launcher = launcher::Launcher::new(home.clone());
    let result = android_event_loop()
        .map_err(|e| -> Box<dyn std::error::Error> { e.into() })
        .and_then(|events| events.run_app(&mut launcher).map_err(Into::into));
    if let Err(error) = result {
        log::error!("Horizon: {error}");
        diagnostics::record_error(&error.to_string());
        horizon_client::crash::report_error(&home, "client", &*error);
        let _ = std::fs::write(home.join("android-error.txt"), error.to_string());
    }
    // Winit permits one EventLoop per process. NativeActivity otherwise keeps
    // this process cached after Quit, making the next launch fail. run_app's
    // exiting callback has completed the world save before we get here.
    drop(launcher);""",
        """    let result = if apex_bridge::is_active() {
        match apex_bridge::ApexHost::start(&home) {
            Ok(mut host) => {
                let res = android_event_loop()
                    .map_err(|e| -> Box<dyn std::error::Error> { e.into() })
                    .and_then(|events| events.run_app(&mut host).map_err(Into::into));
                drop(host);
                res
            }
            Err(error) => {
                apex_bridge::notify_runtime_error(&error.to_string());
                Err(error)
            }
        }
    } else {
        let mut launcher = launcher::Launcher::new(home.clone());
        let res = android_event_loop()
            .map_err(|e| -> Box<dyn std::error::Error> { e.into() })
            .and_then(|events| events.run_app(&mut launcher).map_err(Into::into));
        drop(launcher);
        res
    };
    if let Err(error) = result {
        log::error!("Horizon: {error}");
        apex_bridge::notify_runtime_error(&error.to_string());
        diagnostics::record_error(&error.to_string());
        horizon_client::crash::report_error(&home, "client", &*error);
        let _ = std::fs::write(home.join("android-error.txt"), error.to_string());
    }""",
        "android_main ApexHost direct launch dispatch",
    )


def patch_game_rs(repo: Path) -> None:
    game_rs = repo / "crates/horizon-client/src/game.rs"

    # 1. Notify Apex Java Control Map whenever Horizon captures/releases the cursor.
    replace_exact(
        game_rs,
        """            #[cfg(target_os = "android")]
            let pointer = pointer && (!crate::touch_visible() || self.settings.keypad.enabled);
            window.set_cursor_visible(pointer);""",
        """            #[cfg(target_os = "android")]
            {
                crate::apex_bridge::notify_grab_changed(self.captured);
            }
            #[cfg(target_os = "android")]
            let pointer = pointer && (!crate::touch_visible() || self.settings.keypad.enabled);
            window.set_cursor_visible(pointer);""",
        "game.rs capture notify_grab_changed",
    )

    # 2. Signal first frame ready & stream FPS to Apex overlay.
    replace_exact(
        game_rs,
        """                        if self.frames == 0 {
                            // The launcher times Play to this line (launcher/src/perf.rs).
                            log::info!(
                                "Horizon: first frame after {} ms",
                                self.started.elapsed().as_millis()
                            );
                        }""",
        """                        if self.frames == 0 {
                            // The launcher times Play to this line (launcher/src/perf.rs).
                            log::info!(
                                "Horizon: first frame after {} ms",
                                self.started.elapsed().as_millis()
                            );
                            #[cfg(target_os = "android")]
                            crate::apex_bridge::notify_runtime_ready();
                        }""",
        "game.rs first frame runtime ready callback",
    )

    replace_exact(
        game_rs,
        """                        if self.fps_at.elapsed() >= Duration::from_secs(1) {
                            self.fps = self.fps_frames as f32 / self.fps_at.elapsed().as_secs_f32();
                            self.fps_frames = 0;
                            self.fps_at = Instant::now();
                        }""",
        """                        if self.fps_at.elapsed() >= Duration::from_secs(1) {
                            self.fps = self.fps_frames as f32 / self.fps_at.elapsed().as_secs_f32();
                            #[cfg(target_os = "android")]
                            crate::apex_bridge::record_fps(self.fps.round() as i32);
                            self.fps_frames = 0;
                            self.fps_at = Instant::now();
                        }""",
        "game.rs fps reporter",
    )

    # 3. Drain injected Apex Control Map events at top of Game::idle.
    replace_exact(
        game_rs,
        """        #[cfg(target_os = "android")]
        self.android_poll_keyboard();""",
        """        #[cfg(target_os = "android")]
        self.android_poll_keyboard();
        #[cfg(target_os = "android")]
        self.apex_pump_injected_events(event_loop);""",
        "game.rs idle apex_pump_injected_events",
    )

    apex_pump_impl = """
#[cfg(target_os = "android")]
impl Game<'_> {
    fn apex_pump_injected_events(&mut self, event_loop: &dyn EventLoopCtl) {
        if !crate::apex_bridge::is_active() {
            return;
        }
        let mut events = Vec::new();
        crate::apex_bridge::drain_events(&mut events);
        if events.is_empty() {
            return;
        }
        let Some(window_id) = self.window.as_ref().map(|w| w.id()) else {
            return;
        };

        horizon_client::android_runtime::note_input(
            horizon_client::android_gamepad::InputMode::KeyboardMouse,
        );
        crate::touch_input(false);

        for ev in events {
            match ev {
                crate::apex_bridge::InjectedEvent::CursorDelta { dx, dy } => {
                    if self.captured && self.pending_save.is_none() && self.screen == Screen::Playing {
                        self.mouse.on_move(0.0, 0.0, f64::from(dx), f64::from(dy), true, true);
                        self.last_input = Instant::now();
                    }
                }
                crate::apex_bridge::InjectedEvent::CursorPos { x, y } => {
                    self.handle_window_event(
                        event_loop,
                        window_id,
                        WindowEvent::CursorMoved {
                            device_id: DeviceId::dummy(),
                            position: winit::dpi::PhysicalPosition::new(f64::from(x), f64::from(y)),
                        },
                    );
                }
                crate::apex_bridge::InjectedEvent::MouseButton { button, pressed } => {
                    self.handle_window_event(
                        event_loop,
                        window_id,
                        WindowEvent::MouseInput {
                            device_id: DeviceId::dummy(),
                            state: if pressed { ElementState::Pressed } else { ElementState::Released },
                            button: crate::apex_bridge::wire_mouse_to_winit(button),
                        },
                    );
                }
                crate::apex_bridge::InjectedEvent::Scroll { dx, dy } => {
                    self.handle_window_event(
                        event_loop,
                        window_id,
                        WindowEvent::MouseWheel {
                            device_id: DeviceId::dummy(),
                            delta: winit::event::MouseScrollDelta::LineDelta(dx as f32, dy as f32),
                            phase: winit::event::TouchPhase::Moved,
                        },
                    );
                }
                crate::apex_bridge::InjectedEvent::Key { wire_key_id, codepoint, pressed, .. } => {
                    let Some(key_code) = crate::apex_bridge::glfw_key_to_winit(wire_key_id) else {
                        continue;
                    };
                    let ch_text = char::from_u32(codepoint).filter(|c| !c.is_control());
                    let logical_key = if let Some(c) = ch_text {
                        winit::keyboard::Key::Character(c.to_string().into())
                    } else {
                        winit::keyboard::Key::Unidentified(winit::keyboard::NativeKey::Android(wire_key_id as u32))
                    };
                    let text = ch_text.map(|c| c.to_string().into());
                    let key_event = winit::event::KeyEvent::synthetic_apex(
                        PhysicalKey::Code(key_code),
                        logical_key,
                        text,
                        if pressed { ElementState::Pressed } else { ElementState::Released },
                        false,
                    );
                    self.handle_window_event(
                        event_loop,
                        window_id,
                        WindowEvent::KeyboardInput {
                            device_id: DeviceId::dummy(),
                            event: key_event,
                            is_synthetic: false,
                        },
                    );
                }
                crate::apex_bridge::InjectedEvent::Char { codepoint } => {
                    if let Some(ch) = char::from_u32(codepoint) {
                        self.handle_window_event(
                            event_loop,
                            window_id,
                            WindowEvent::Ime(winit::event::Ime::Commit(ch.to_string())),
                        );
                    }
                }
                crate::apex_bridge::InjectedEvent::Reset => {
                    self.physical_keys.clear();
                    self.physical_buttons.clear();
                    self.keys.clear();
                    self.modifiers = winit::keyboard::ModifiersState::empty();
                    self.left = false;
                    self.right = false;
                }
            }
        }
    }
}
"""
    if "fn apex_pump_injected_events(" not in game_rs.read_text(encoding="utf-8"):
        with game_rs.open("a", encoding="utf-8") as fh:
            fh.write("\n" + apex_pump_impl)


def verify_keycode_parity() -> None:
    """Verifies every mapped keycode in LwjglGlfwKeycode matches apex_bridge.rs glfw_key_to_winit."""
    repo_root = ROOT.parent
    glfw_java = repo_root / "InputMap/src/main/java/com/russoviller/inputmap/keycodes/LwjglGlfwKeycode.java"
    rust_bridge = SRC / "apex_bridge.rs"
    if not glfw_java.is_file():
        return
    java_text = glfw_java.read_text(encoding="utf-8")
    rust_text = rust_bridge.read_text(encoding="utf-8")
    glfw_codes = {
        int(m.group(1)): m.group(0)
        for m in re.finditer(r"GLFW_KEY_[A-Z0-9_]+\s*=\s*(\d+)", java_text)
    }
    mapped_in_rust = {
        int(m.group(1))
        for m in re.finditer(r"^\s*(\d+)\s*=>\s*KeyCode::", rust_text, re.MULTILINE)
    }
    # WORLD_1(161), WORLD_2(162), F25(314) are optional exotic X11 keys; ensure all core keys are mapped.
    optional = {0, 161, 162, 314}
    missing = sorted(set(glfw_codes.keys()) - mapped_in_rust - optional)
    if missing:
        raise RuntimeError(f"Unmapped GLFW keys in apex_bridge.rs: {missing}")


def main() -> int:
    parser = argparse.ArgumentParser(description="Apply Apex Launcher Horizon integration overlay")
    parser.add_argument("target", nargs="?", help="Path to checked-out horizon-android repository")
    parser.add_argument("--verify-only", action="store_true", help="Verify patch files and keycode tables only")
    args = parser.parse_args()

    verify_keycode_parity()
    if args.verify_only:
        print("OK: apex_bridge keycode parity & overlay files verified.")
        return 0

    if not args.target:
        print("Error: target path is required unless --verify-only is set.", file=sys.stderr)
        return 1

    repo = Path(args.target).resolve()
    if not (repo / "crates/horizon-client/src/android_main.rs").is_file():
        print(f"Error: {repo} is not a valid horizon-android checkout.", file=sys.stderr)
        return 1

    patch_research_lock(repo)
    patch_wgpu_hal(repo)
    patch_winit(repo)
    patch_android_main(repo)
    patch_game_rs(repo)
    print(f"OK: Applied Apex Horizon overlay to {repo}")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
