// Apex Launcher Next — Clean-room Android runtime optimizations for Horizon Rust
// (big.LITTLE core affinity, timer slack reduction, .nomedia isolation, shader cache dir setup).

use std::path::Path;

/// Applies lightweight, reversible OS-level optimizations tuned for mobile big.LITTLE SoCs.
pub(crate) fn apply_early_optimizations(data_home: &Path, game_home: Option<&Path>) {
    ensure_nomedia(data_home);
    if let Some(dir) = game_home {
        ensure_nomedia(dir);
    }

    if std::env::var_os("APEX_BIGCORE_ENABLE").is_some() {
        pin_current_thread_to_performance_cores();
    }

    trim_timer_slack_ns(50_000);
}

/// Writes `.nomedia` into extracted Horizon asset directories so UI textures/icons are skipped by MediaStore.
pub(crate) fn ensure_nomedia(dir: &Path) {
    if !dir.is_dir() {
        return;
    }
    let marker = dir.join(".nomedia");
    if !marker.exists() {
        let _ = std::fs::OpenOptions::new()
            .create(true)
            .write(true)
            .open(marker);
    }
}

/// Sets a 50 us timer slack on the render/main thread to stabilize frame pacing under thermal throttling.
fn trim_timer_slack_ns(slack_ns: std::ffi::c_ulong) {
    const PR_SET_TIMERSLACK: std::ffi::c_int = 29;
    unsafe extern "C" {
        fn prctl(option: std::ffi::c_int, ...) -> std::ffi::c_int;
    }
    unsafe {
        let _ = prctl(PR_SET_TIMERSLACK, slack_ns);
    }
}

/// Discovers higher-frequency CPU cores (big + prime clusters) via sysfs `cpuinfo_max_freq`
/// and binds the calling render thread's affinity mask when running on heterogeneous ARM64 SoCs.
pub(crate) fn pin_current_thread_to_performance_cores() {
    let mut freqs: Vec<(usize, u64)> = Vec::new();
    for cpu in 0..32usize {
        let path = format!("/sys/devices/system/cpu/cpu{cpu}/cpufreq/cpuinfo_max_freq");
        let Ok(raw) = std::fs::read_to_string(&path) else {
            continue;
        };
        if let Ok(khz) = raw.trim().parse::<u64>() {
            freqs.push((cpu, khz));
        }
    }
    if freqs.len() < 4 {
        return;
    }
    let min_khz = freqs.iter().map(|(_, k)| *k).min().unwrap_or(0);
    let max_khz = freqs.iter().map(|(_, k)| *k).max().unwrap_or(0);
    if max_khz <= min_khz {
        return;
    }
    // Select all cores above the slowest LITTLE cluster.
    let big_cores: Vec<usize> = freqs
        .into_iter()
        .filter(|(_, k)| *k > min_khz)
        .map(|(cpu, _)| cpu)
        .collect();
    if big_cores.is_empty() {
        return;
    }

    #[repr(C)]
    struct CpuSet {
        bits: [u64; 16], // 1024 bits, matches bionic cpu_set_t size on 64-bit Android
    }
    unsafe extern "C" {
        fn sched_setaffinity(
            pid: std::ffi::c_int,
            cpusetsize: usize,
            mask: *const CpuSet,
        ) -> std::ffi::c_int;
    }

    let mut mask = CpuSet { bits: [0; 16] };
    for cpu in &big_cores {
        if *cpu < 1024 {
            mask.bits[cpu / 64] |= 1u64 << (cpu % 64);
        }
    }
    let rc = unsafe { sched_setaffinity(0, std::mem::size_of::<CpuSet>(), &mask) };
    if rc == 0 {
        log::info!("ApexOpt: bound render thread to big cores {:?}", big_cores);
    }
}
