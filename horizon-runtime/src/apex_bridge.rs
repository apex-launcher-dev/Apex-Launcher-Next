// Apex Launcher Next — JNI bridge & Control Map input injector for Horizon Rust (GPL-3.0 / LGPL-3.0 / MIT)
// Matches `com.russoviller.cryogenic.game.horizon.HorizonBridge` & `HorizonInputMapper`.

use std::collections::VecDeque;
use std::path::{Path, PathBuf};
use std::sync::atomic::{AtomicBool, AtomicI32, Ordering};
use std::sync::{Mutex, OnceLock};

use jni::JNIEnv;
use jni::objects::{GlobalRef, JClass, JString, JValue};
use jni::sys::{jboolean, jdouble, jfloat, jint, jlong, jstring};
use std::io::Write;
use winit::application::ApplicationHandler;
use winit::event::{DeviceEvent, DeviceId, MouseButton, WindowEvent};
use winit::event_loop::{ActiveEventLoop, ControlFlow};
use winit::keyboard::KeyCode;
use winit::window::WindowId;

#[derive(Clone, Debug)]
pub(crate) struct ApexLaunchConfig {
    pub resources_dir: PathBuf,
    pub game_home_dir: PathBuf,
    pub player_name: String,
    pub server_ip: String,
    pub vulkan_driver_path: String,
    pub open_gl: bool,
    pub gpu_batching: bool,
}

#[derive(Clone, Debug)]
pub(crate) enum InjectedEvent {
    Key {
        wire_key_id: i32,
        codepoint: u32,
        modifiers: i32,
        pressed: bool,
    },
    Char {
        codepoint: u32,
    },
    CursorPos {
        x: f32,
        y: f32,
    },
    CursorDelta {
        dx: f32,
        dy: f32,
    },
    MouseButton {
        button: i32,
        pressed: bool,
    },
    Scroll {
        dx: f64,
        dy: f64,
    },
    Reset,
}

static PENDING_LAUNCH: Mutex<Option<ApexLaunchConfig>> = Mutex::new(None);
static EVENT_QUEUE: Mutex<VecDeque<InjectedEvent>> = Mutex::new(VecDeque::new());
static SHUTDOWN_REQUESTED: AtomicBool = AtomicBool::new(false);
static APEX_ACTIVE: AtomicBool = AtomicBool::new(false);
static LAST_FPS: AtomicI32 = AtomicI32::new(0);
static LAST_GRABBED: AtomicBool = AtomicBool::new(false);
static JAVA_VM: OnceLock<jni::JavaVM> = OnceLock::new();
static BRIDGE_CLASS: OnceLock<GlobalRef> = OnceLock::new();
static LOG_FILE_SINK: Mutex<Option<PathBuf>> = Mutex::new(None);
static LOG_FILE_HANDLE: Mutex<Option<(PathBuf, std::fs::File)>> = Mutex::new(None);

pub(crate) fn set_log_file_path(path: PathBuf) {
    if let Some(parent) = path.parent() {
        let _ = std::fs::create_dir_all(parent);
    }
    if let Ok(mut sink) = LOG_FILE_SINK.lock() {
        *sink = Some(path.clone());
    }
    if let Ok(mut handle) = LOG_FILE_HANDLE.lock() {
        *handle = std::fs::OpenOptions::new()
            .create(true)
            .write(true)
            .truncate(true)
            .open(&path)
            .ok()
            .map(|f| (path, f));
    }
}

pub(crate) fn append_log_line(level: log::Level, target: &str, msg: &str) {
    let sink_path = LOG_FILE_SINK
        .lock()
        .ok()
        .and_then(|s| s.clone())
        .or_else(|| std::env::var_os("HORIZON_LOG_FILE").map(PathBuf::from));
    let Some(path) = sink_path else {
        return;
    };
    let Ok(mut guard) = LOG_FILE_HANDLE.lock() else {
        return;
    };
    let needs_open = guard.as_ref().is_none_or(|(p, _)| p != &path);
    if needs_open {
        if let Some(parent) = path.parent() {
            let _ = std::fs::create_dir_all(parent);
        }
        *guard = std::fs::OpenOptions::new()
            .create(true)
            .append(true)
            .open(&path)
            .ok()
            .map(|f| (path, f));
    }
    if let Some((_, file)) = guard.as_mut() {
        let _ = writeln!(file, "[{level}][{target}] {msg}");
    }
}

pub(crate) fn is_active() -> bool {
    APEX_ACTIVE.load(Ordering::Acquire) || std::env::var_os("HORIZON_APEX_DIRECT").is_some()
}

pub(crate) fn take_launch_config() -> Option<ApexLaunchConfig> {
    PENDING_LAUNCH.lock().ok().and_then(|mut slot| slot.take())
}

pub(crate) fn drain_events(out: &mut Vec<InjectedEvent>) {
    if let Ok(mut queue) = EVENT_QUEUE.lock() {
        out.extend(queue.drain(..));
    }
}

pub(crate) fn shutdown_requested() -> bool {
    SHUTDOWN_REQUESTED.load(Ordering::Acquire)
}

pub(crate) fn record_fps(fps: i32) {
    LAST_FPS.store(fps.max(0), Ordering::Release);
}

fn push_event(ev: InjectedEvent) {
    if let Ok(mut queue) = EVENT_QUEUE.lock() {
        if queue.len() > 4096 {
            queue.pop_front();
        }
        queue.push_back(ev);
    }
}

fn with_bridge_env<F>(f: F)
where
    F: FnOnce(&mut JNIEnv<'_>, &JClass<'_>),
{
    let Some(vm) = JAVA_VM.get() else { return };
    let Some(cls_ref) = BRIDGE_CLASS.get() else { return };
    let Ok(mut env) = vm.attach_current_thread() else {
        return;
    };
    let cls: &JClass<'_> = cls_ref.as_obj().into();
    f(&mut env, cls);
}

pub(crate) fn notify_grab_changed(grabbed: bool) {
    let prev = LAST_GRABBED.swap(grabbed, Ordering::AcqRel);
    if prev == grabbed {
        return;
    }
    with_bridge_env(|env, cls| {
        let _ = env.call_static_method(
            cls,
            "onGrabStateChanged",
            "(Z)V",
            &[JValue::Bool(if grabbed { 1 } else { 0 })],
        );
    });
}

pub(crate) fn notify_runtime_ready() {
    with_bridge_env(|env, cls| {
        let _ = env.call_static_method(cls, "onRuntimeReady", "()V", &[]);
    });
}

pub(crate) fn notify_runtime_error(message: &str) {
    with_bridge_env(|env, cls| {
        if let Ok(jmsg) = env.new_string(message) {
            let _ = env.call_static_method(
                cls,
                "onRuntimeError",
                "(Ljava/lang/String;)V",
                &[JValue::Object(&jmsg)],
            );
        }
    });
}

/// Maps Apex Launcher `HorizonInputMapper` / GLFW keycodes to `winit::keyboard::KeyCode`.
pub(crate) fn glfw_key_to_winit(glfw: i32) -> Option<KeyCode> {
    Some(match glfw {
        32 => KeyCode::Space,
        39 => KeyCode::Quote,
        44 => KeyCode::Comma,
        45 => KeyCode::Minus,
        46 => KeyCode::Period,
        47 => KeyCode::Slash,
        48 => KeyCode::Digit0,
        49 => KeyCode::Digit1,
        50 => KeyCode::Digit2,
        51 => KeyCode::Digit3,
        52 => KeyCode::Digit4,
        53 => KeyCode::Digit5,
        54 => KeyCode::Digit6,
        55 => KeyCode::Digit7,
        56 => KeyCode::Digit8,
        57 => KeyCode::Digit9,
        59 => KeyCode::Semicolon,
        61 => KeyCode::Equal,
        65 => KeyCode::KeyA,
        66 => KeyCode::KeyB,
        67 => KeyCode::KeyC,
        68 => KeyCode::KeyD,
        69 => KeyCode::KeyE,
        70 => KeyCode::KeyF,
        71 => KeyCode::KeyG,
        72 => KeyCode::KeyH,
        73 => KeyCode::KeyI,
        74 => KeyCode::KeyJ,
        75 => KeyCode::KeyK,
        76 => KeyCode::KeyL,
        77 => KeyCode::KeyM,
        78 => KeyCode::KeyN,
        79 => KeyCode::KeyO,
        80 => KeyCode::KeyP,
        81 => KeyCode::KeyQ,
        82 => KeyCode::KeyR,
        83 => KeyCode::KeyS,
        84 => KeyCode::KeyT,
        85 => KeyCode::KeyU,
        86 => KeyCode::KeyV,
        87 => KeyCode::KeyW,
        88 => KeyCode::KeyX,
        89 => KeyCode::KeyY,
        90 => KeyCode::KeyZ,
        91 => KeyCode::BracketLeft,
        92 => KeyCode::Backslash,
        93 => KeyCode::BracketRight,
        96 => KeyCode::Backquote,
        256 => KeyCode::Escape,
        257 => KeyCode::Enter,
        258 => KeyCode::Tab,
        259 => KeyCode::Backspace,
        260 => KeyCode::Insert,
        261 => KeyCode::Delete,
        262 => KeyCode::ArrowRight,
        263 => KeyCode::ArrowLeft,
        264 => KeyCode::ArrowDown,
        265 => KeyCode::ArrowUp,
        266 => KeyCode::PageUp,
        267 => KeyCode::PageDown,
        268 => KeyCode::Home,
        269 => KeyCode::End,
        280 => KeyCode::CapsLock,
        281 => KeyCode::ScrollLock,
        282 => KeyCode::NumLock,
        283 => KeyCode::PrintScreen,
        284 => KeyCode::Pause,
        290 => KeyCode::F1,
        291 => KeyCode::F2,
        292 => KeyCode::F3,
        293 => KeyCode::F4,
        294 => KeyCode::F5,
        295 => KeyCode::F6,
        296 => KeyCode::F7,
        297 => KeyCode::F8,
        298 => KeyCode::F9,
        299 => KeyCode::F10,
        300 => KeyCode::F11,
        301 => KeyCode::F12,
        302 => KeyCode::F13,
        303 => KeyCode::F14,
        304 => KeyCode::F15,
        305 => KeyCode::F16,
        306 => KeyCode::F17,
        307 => KeyCode::F18,
        308 => KeyCode::F19,
        309 => KeyCode::F20,
        310 => KeyCode::F21,
        311 => KeyCode::F22,
        312 => KeyCode::F23,
        313 => KeyCode::F24,
        320 => KeyCode::Numpad0,
        321 => KeyCode::Numpad1,
        322 => KeyCode::Numpad2,
        323 => KeyCode::Numpad3,
        324 => KeyCode::Numpad4,
        325 => KeyCode::Numpad5,
        326 => KeyCode::Numpad6,
        327 => KeyCode::Numpad7,
        328 => KeyCode::Numpad8,
        329 => KeyCode::Numpad9,
        330 => KeyCode::NumpadDecimal,
        331 => KeyCode::NumpadDivide,
        332 => KeyCode::NumpadMultiply,
        333 => KeyCode::NumpadSubtract,
        334 => KeyCode::NumpadAdd,
        335 => KeyCode::NumpadEnter,
        336 => KeyCode::NumpadEqual,
        340 => KeyCode::ShiftLeft,
        341 => KeyCode::ControlLeft,
        342 => KeyCode::AltLeft,
        343 => KeyCode::SuperLeft,
        344 => KeyCode::ShiftRight,
        345 => KeyCode::ControlRight,
        346 => KeyCode::AltRight,
        347 => KeyCode::SuperRight,
        348 => KeyCode::ContextMenu,
        _ => return None,
    })
}

pub(crate) fn wire_mouse_to_winit(button: i32) -> MouseButton {
    match button {
        0 => MouseButton::Left,
        1 => MouseButton::Right,
        2 => MouseButton::Middle,
        3 => MouseButton::Back,
        4 => MouseButton::Forward,
        other => MouseButton::Other(other.clamp(0, u16::MAX as i32) as u16),
    }
}

fn prepare_resources_dir(config: &ApexLaunchConfig, app_home: &Path) -> horizon_client::Result<PathBuf> {
    let raw = &config.resources_dir;
    if raw.join("horizon-resources.json").is_file() && raw.join("assets").is_dir() {
        return Ok(raw.clone());
    }

    let prepared = app_home
        .join(".local/horizon-client")
        .join(horizon_core::VANILLA_VERSION);
    if horizon_client::official_install::ready(app_home) {
        let _ = horizon_client::android_resources::repair_structure_transforms(
            &app_home.join("engine-data.zip"),
            &prepared,
        );
        return Ok(prepared);
    }

    Err(format!(
        "Horizon {} resources are not prepared yet at {}. Run 'Download & Prepare Horizon Data' in Apex Launcher first.",
        horizon_core::VANILLA_VERSION,
        prepared.display()
    )
    .into())
}

/// Direct `ApplicationHandler` host that boots Horizon headless-of-launcher straight into the game,
/// bypassing Horizon's built-in Rust launcher UI so Apex Launcher controls UX + Control Maps.
pub(crate) struct ApexHost {
    game: Option<Box<dyn ApplicationHandler>>,
}

impl ApexHost {
    pub(crate) fn start(home: &Path) -> horizon_client::Result<Self> {
        let mut config = take_launch_config().unwrap_or_else(|| ApexLaunchConfig {
            resources_dir: home.to_path_buf(),
            game_home_dir: home.to_path_buf(),
            player_name: std::env::var("HORIZON_PLAYER_NAME").unwrap_or_else(|_| "Player".into()),
            server_ip: std::env::var("HORIZON_SERVER").unwrap_or_default(),
            vulkan_driver_path: std::env::var("HORIZON_VULKAN_DRIVER").unwrap_or_default(),
            open_gl: std::env::var("HORIZON_OPEN_GL").is_ok_and(|v| v == "1" || v == "true"),
            gpu_batching: true,
        });

        crate::apex_vulkan::install_custom_driver(
            (!config.vulkan_driver_path.is_empty()).then_some(config.vulkan_driver_path.as_str()),
        );
        crate::apex_android_opt::apply_early_optimizations(home, Some(&config.game_home_dir));

        config.resources_dir = prepare_resources_dir(&config, home)?;
        std::fs::create_dir_all(&config.game_home_dir)?;

        let request = crate::game_launch::LaunchRequest {
            resources: config.resources_dir,
            game_home: config.game_home_dir,
            session_file: None,
            offline_name: if config.player_name.trim().is_empty() {
                "Player".to_string()
            } else {
                config.player_name
            },
            server: config.server_ip,
            control_socket: None,
            extra_arguments: Vec::new(),
            open_gl: config.open_gl,
            gpu_batching: config.gpu_batching,
        };
        let game = crate::game_launch::start(request)?;
        Ok(Self { game: Some(game) })
    }
}

impl ApplicationHandler for ApexHost {
    fn resumed(&mut self, event_loop: &ActiveEventLoop) {
        if let Some(game) = &mut self.game {
            game.resumed(event_loop);
        }
    }

    fn suspended(&mut self, event_loop: &ActiveEventLoop) {
        if let Some(game) = &mut self.game {
            game.suspended(event_loop);
        }
    }

    fn window_event(&mut self, event_loop: &ActiveEventLoop, id: WindowId, event: WindowEvent) {
        if let Some(game) = &mut self.game {
            game.window_event(event_loop, id, event);
        }
    }

    fn device_event(&mut self, event_loop: &ActiveEventLoop, id: DeviceId, event: DeviceEvent) {
        if let Some(game) = &mut self.game {
            game.device_event(event_loop, id, event);
        }
    }

    fn about_to_wait(&mut self, event_loop: &ActiveEventLoop) {
        if shutdown_requested() {
            event_loop.exit();
            return;
        }
        if let Some(game) = &mut self.game {
            game.about_to_wait(event_loop);
        } else {
            event_loop.set_control_flow(ControlFlow::Wait);
        }
    }

    fn exiting(&mut self, event_loop: &ActiveEventLoop) {
        if let Some(game) = &mut self.game {
            game.exiting(event_loop);
        }
    }
}

fn jstring_to_string(env: &mut JNIEnv<'_>, s: JString<'_>) -> String {
    env.get_string(&s).map(|j| j.to_string_lossy().into_owned()).unwrap_or_default()
}

#[unsafe(no_mangle)]
pub extern "system" fn Java_com_russoviller_cryogenic_game_horizon_HorizonBridge_nativePrepareLaunch(
    mut env: JNIEnv<'_>,
    cls: JClass<'_>,
    resources_dir: JString<'_>,
    game_home_dir: JString<'_>,
    player_name: JString<'_>,
    server_ip: JString<'_>,
    vulkan_driver_path: JString<'_>,
    open_gl: jboolean,
    gpu_batching: jboolean,
) {
    if let Ok(vm) = env.get_java_vm() {
        let _ = JAVA_VM.set(vm);
    }
    if let Ok(global) = env.new_global_ref(&cls) {
        let _ = BRIDGE_CLASS.set(global);
    }

    let cfg = ApexLaunchConfig {
        resources_dir: PathBuf::from(jstring_to_string(&mut env, resources_dir)),
        game_home_dir: PathBuf::from(jstring_to_string(&mut env, game_home_dir)),
        player_name: jstring_to_string(&mut env, player_name),
        server_ip: jstring_to_string(&mut env, server_ip),
        vulkan_driver_path: jstring_to_string(&mut env, vulkan_driver_path),
        open_gl: open_gl != 0,
        gpu_batching: gpu_batching != 0,
    };

    if let Ok(mut slot) = PENDING_LAUNCH.lock() {
        *slot = Some(cfg);
    }
    SHUTDOWN_REQUESTED.store(false, Ordering::Release);
    APEX_ACTIVE.store(true, Ordering::Release);
}

#[unsafe(no_mangle)]
pub extern "system" fn Java_com_russoviller_cryogenic_game_horizon_HorizonBridge_nativeSendKey(
    _env: JNIEnv<'_>,
    _cls: JClass<'_>,
    wire_key_id: jint,
    codepoint: jint,
    modifiers: jint,
    is_down: jboolean,
) {
    push_event(InjectedEvent::Key {
        wire_key_id,
        codepoint: codepoint.max(0) as u32,
        modifiers,
        pressed: is_down != 0,
    });
}

#[unsafe(no_mangle)]
pub extern "system" fn Java_com_russoviller_cryogenic_game_horizon_HorizonBridge_nativeSendChar(
    _env: JNIEnv<'_>,
    _cls: JClass<'_>,
    codepoint: jint,
    _modifiers: jint,
) {
    if codepoint > 0 {
        push_event(InjectedEvent::Char {
            codepoint: codepoint as u32,
        });
    }
}

#[unsafe(no_mangle)]
pub extern "system" fn Java_com_russoviller_cryogenic_game_horizon_HorizonBridge_nativeSendCursorPos(
    _env: JNIEnv<'_>,
    _cls: JClass<'_>,
    x: jfloat,
    y: jfloat,
) {
    if x.is_finite() && y.is_finite() {
        push_event(InjectedEvent::CursorPos { x, y });
    }
}

#[unsafe(no_mangle)]
pub extern "system" fn Java_com_russoviller_cryogenic_game_horizon_HorizonBridge_nativeSendCursorDelta(
    _env: JNIEnv<'_>,
    _cls: JClass<'_>,
    dx: jfloat,
    dy: jfloat,
) {
    if dx.is_finite() && dy.is_finite() {
        push_event(InjectedEvent::CursorDelta { dx, dy });
    }
}

#[unsafe(no_mangle)]
pub extern "system" fn Java_com_russoviller_cryogenic_game_horizon_HorizonBridge_nativeSendMouseButton(
    _env: JNIEnv<'_>,
    _cls: JClass<'_>,
    button: jint,
    _modifiers: jint,
    is_down: jboolean,
) {
    push_event(InjectedEvent::MouseButton {
        button,
        pressed: is_down != 0,
    });
}

#[unsafe(no_mangle)]
pub extern "system" fn Java_com_russoviller_cryogenic_game_horizon_HorizonBridge_nativeSendScroll(
    _env: JNIEnv<'_>,
    _cls: JClass<'_>,
    x_offset: jdouble,
    y_offset: jdouble,
) {
    if x_offset.is_finite() && y_offset.is_finite() {
        push_event(InjectedEvent::Scroll {
            dx: x_offset,
            dy: y_offset,
        });
    }
}

#[unsafe(no_mangle)]
pub extern "system" fn Java_com_russoviller_cryogenic_game_horizon_HorizonBridge_nativeResetInput(
    _env: JNIEnv<'_>,
    _cls: JClass<'_>,
) {
    push_event(InjectedEvent::Reset);
}

#[unsafe(no_mangle)]
pub extern "system" fn Java_com_russoviller_cryogenic_game_horizon_HorizonBridge_nativeShutdownRequested(
    _env: JNIEnv<'_>,
    _cls: JClass<'_>,
) {
    SHUTDOWN_REQUESTED.store(true, Ordering::Release);
}

#[unsafe(no_mangle)]
pub extern "system" fn Java_com_russoviller_cryogenic_game_horizon_HorizonBridge_nativeGetFps(
    _env: JNIEnv<'_>,
    _cls: JClass<'_>,
) -> jint {
    LAST_FPS.load(Ordering::Acquire)
}

#[unsafe(no_mangle)]
pub extern "system" fn Java_com_russoviller_cryogenic_game_horizon_HorizonBridge_nativeGetVanillaVersion(
    env: JNIEnv<'_>,
    _cls: JClass<'_>,
) -> jstring {
    env.new_string(horizon_core::VANILLA_VERSION)
        .map(|s| s.into_raw())
        .unwrap_or(std::ptr::null_mut())
}

#[unsafe(no_mangle)]
pub extern "system" fn Java_com_russoviller_cryogenic_game_horizon_HorizonBridge_nativeIsResourcesReady(
    mut env: JNIEnv<'_>,
    _cls: JClass<'_>,
    app_home_dir: JString<'_>,
) -> jboolean {
    let home = jstring_to_string(&mut env, app_home_dir);
    if home.is_empty() {
        return 0;
    }
    if horizon_client::official_install::ready(Path::new(&home)) {
        1
    } else {
        0
    }
}

#[unsafe(no_mangle)]
pub extern "system" fn Java_com_russoviller_cryogenic_game_horizon_HorizonBridge_nativeClearResources(
    mut env: JNIEnv<'_>,
    _cls: JClass<'_>,
    app_home_dir: JString<'_>,
) -> jboolean {
    let home = jstring_to_string(&mut env, app_home_dir);
    if home.is_empty() {
        return 0;
    }
    let target = Path::new(&home)
        .join(".local/horizon-client")
        .join(horizon_core::VANILLA_VERSION);
    if !target.exists() {
        return 1;
    }
    if std::fs::remove_dir_all(&target).is_ok() { 1 } else { 0 }
}

fn install_stage_index(stage: horizon_client::official_install::InstallStage) -> i32 {
    use horizon_client::official_install::InstallStage;
    match stage {
        InstallStage::Metadata => 0,
        InstallStage::Download => 1,
        InstallStage::Extract => 2,
        InstallStage::WorldData => 3,
        InstallStage::Controls => 4,
        InstallStage::Finalize => 5,
    }
}

fn notify_prepare_progress(stage_idx: i32, stage_label: &str, done: u64, total: u64) {
    with_bridge_env(|env, cls| {
        if let Ok(jlabel) = env.new_string(stage_label) {
            let _ = env.call_static_method(
                cls,
                "onPrepareProgress",
                "(ILjava/lang/String;JJ)V",
                &[
                    JValue::Int(stage_idx),
                    JValue::Object(&jlabel),
                    JValue::Long(done as jlong),
                    JValue::Long(total as jlong),
                ],
            );
        }
    });
}

#[unsafe(no_mangle)]
pub extern "system" fn Java_com_russoviller_cryogenic_game_horizon_HorizonBridge_nativePrepareResources(
    mut env: JNIEnv<'_>,
    cls: JClass<'_>,
    app_home_dir: JString<'_>,
    cache_dir: JString<'_>,
    engine_data_zip: JString<'_>,
    log_file: JString<'_>,
) -> jstring {
    if let Ok(vm) = env.get_java_vm() {
        let _ = JAVA_VM.set(vm);
    }
    if let Ok(global) = env.new_global_ref(&cls) {
        let _ = BRIDGE_CLASS.set(global);
    }

    let app_home = PathBuf::from(jstring_to_string(&mut env, app_home_dir));
    let cache = PathBuf::from(jstring_to_string(&mut env, cache_dir));
    let engine_zip = PathBuf::from(jstring_to_string(&mut env, engine_data_zip));
    let log_path = jstring_to_string(&mut env, log_file);
    if !log_path.is_empty() {
        set_log_file_path(PathBuf::from(log_path));
    }
    crate::init_logging();

    let run = (|| -> horizon_client::Result<()> {
        if app_home.as_os_str().is_empty() {
            return Err("Missing Horizon appHome directory".into());
        }
        std::fs::create_dir_all(&app_home)?;
        crate::apex_android_opt::ensure_nomedia(&app_home);
        if !cache.as_os_str().is_empty() {
            std::fs::create_dir_all(&cache)?;
            horizon_client::official_install::configure_download_cache_dir(cache);
        }

        let target_zip = app_home.join("engine-data.zip");
        if !engine_zip.as_os_str().is_empty() && engine_zip.is_file() && engine_zip != target_zip {
            let partial = app_home.join("engine-data.partial");
            std::fs::copy(&engine_zip, &partial)?;
            std::fs::rename(&partial, &target_zip)?;
        }
        if !target_zip.is_file() {
            return Err(format!("Missing engine-data.zip at {}", target_zip.display()).into());
        }

        let last_report = Mutex::new((-1i32, 0u64));
        horizon_client::official_install::install_with_progress(&app_home, |p| {
            let idx = install_stage_index(p.stage);
            let should_emit = if let Ok(mut guard) = last_report.lock() {
                let stage_changed = guard.0 != idx;
                let completed = p.total > 0 && p.done >= p.total;
                let stepped = p.done.saturating_sub(guard.1) >= 256 * 1024;
                if stage_changed || completed || stepped || p.total == 0 {
                    *guard = (idx, p.done);
                    true
                } else {
                    false
                }
            } else {
                true
            };
            if should_emit {
                notify_prepare_progress(idx, p.stage.label(), p.done, p.total);
            }
        })?;
        log::info!(
            "Horizon {} data prepared at {}",
            horizon_core::VANILLA_VERSION,
            app_home.join(".local/horizon-client").join(horizon_core::VANILLA_VERSION).display()
        );
        Ok(())
    })();

    let msg = match run {
        Ok(()) => String::new(),
        Err(err) => {
            log::error!("Horizon prepare failed: {err}");
            err.to_string()
        }
    };
    env.new_string(msg)
        .map(|s| s.into_raw())
        .unwrap_or(std::ptr::null_mut())
}
