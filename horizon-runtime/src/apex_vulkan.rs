// Apex Launcher Next — Clean-room Android Vulkan ICD loader hook (GPL-3.0 / MIT compatible)
// Loads Apex's configured PanVK (libvulkan_panfrost.so) or Turnip (libvulkan_freedreno.so)
// shared library and wires its vkGetInstanceProcAddr into wgpu_hal::vulkan before Instance::init.

use std::ffi::{CString, c_void};
use std::path::Path;
use std::sync::atomic::{AtomicBool, Ordering};

static CUSTOM_DRIVER_INSTALLED: AtomicBool = AtomicBool::new(false);

unsafe extern "C" {
    fn dlopen(filename: *const std::ffi::c_char, flags: std::ffi::c_int) -> *mut c_void;
    fn dlsym(handle: *mut c_void, symbol: *const std::ffi::c_char) -> *mut c_void;
}

const RTLD_NOW: std::ffi::c_int = 0x00002;
const RTLD_LOCAL: std::ffi::c_int = 0x00000;

/// Attempts to load the Vulkan ICD pointed to by `HORIZON_VULKAN_DRIVER` (or explicit `driver_path`)
/// and registers its `vkGetInstanceProcAddr` symbol with `wgpu_hal::vulkan::set_custom_get_instance_proc_addr`.
pub(crate) fn install_custom_driver(explicit_path: Option<&str>) {
    if CUSTOM_DRIVER_INSTALLED.load(Ordering::Acquire) {
        return;
    }

    let env_path = std::env::var("HORIZON_VULKAN_DRIVER").ok();
    let candidate = explicit_path
        .map(str::trim)
        .filter(|s| !s.is_empty())
        .or_else(|| env_path.as_deref().map(str::trim).filter(|s| !s.is_empty()));

    let Some(driver_path) = candidate else {
        log::info!("ApexVulkan: using system libvulkan.so");
        return;
    };

    if !Path::new(driver_path).is_file() {
        log::warn!("ApexVulkan: configured driver missing at {driver_path}, using system libvulkan.so");
        return;
    }

    let Ok(c_path) = CString::new(driver_path) else {
        log::warn!("ApexVulkan: invalid driver path (interior NUL)");
        return;
    };

    let handle = unsafe { dlopen(c_path.as_ptr(), RTLD_NOW | RTLD_LOCAL) };
    if handle.is_null() {
        log::warn!("ApexVulkan: dlopen({driver_path}) failed; falling back to system libvulkan.so");
        return;
    }

    let proc_addr = unsafe { dlsym(handle, c"vkGetInstanceProcAddr".as_ptr()) };
    if proc_addr.is_null() {
        log::warn!("ApexVulkan: vkGetInstanceProcAddr missing in {driver_path}");
        return;
    }

    // Keep `handle` intentionally open for process lifetime so ICD code pages remain mapped.
    unsafe {
        wgpu::hal::vulkan::set_custom_get_instance_proc_addr(proc_addr);
    }
    CUSTOM_DRIVER_INSTALLED.store(true, Ordering::Release);
    log::info!("ApexVulkan: hooked custom Vulkan driver {driver_path}");
}
