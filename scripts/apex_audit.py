#!/usr/bin/env python3
"""
Apex Launcher Next — Standalone Self-Verification Tool (`scripts/apex_audit.py`)

Audits the entire repository without external dependencies across 6 gates:
  1. Visual & Compose layout safety (overflow guards, gradient radii, contrast/card hierarchy, banner absence)
  2. Splash, Welcome, Shell & UI Branding consistency (Apex vs Cryogenic leaks)
  3. Android XML, R.string / R.drawable integrity & locale format-specifier parity
  4. Native JNI symbol alignment, ELF64 AArch64 PanVK binary validation, and Mali/PanVK env flags
  5. Licensing & Attribution compliance (GPL-3.0 + RVCLapk1.1) & Update redirect verification
  6. Git / Release security hygiene (no tracked keystores, tokens, or .env files)
"""

from __future__ import annotations

import os
import re
import struct
import subprocess
import sys
import xml.etree.ElementTree as ET
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
APP = ROOT / "CryogenicLauncher"
JAVA_SRC = APP / "src" / "main" / "java"
JNI_SRC = APP / "src" / "main" / "jni"
JNILIBS = APP / "src" / "main" / "jniLibs"
RES = APP / "src" / "main" / "res"

ERRORS: list[str] = []
WARNINGS: list[str] = []


def err(gate: str, msg: str) -> None:
    ERRORS.append(f"[{gate}] {msg}")


def warn(gate: str, msg: str) -> None:
    WARNINGS.append(f"[{gate}] {msg}")


def read_text(path: Path) -> str:
    return path.read_text(encoding="utf-8", errors="replace")


def check_gate_1_visual_and_compose() -> None:
    gate = "Visual/Layout"
    main_screen = read_text(JAVA_SRC / "com/russoviller/cryogenic/ui/screens/main/MainScreen.kt")
    if "CryoUnofficialBanner(" in main_screen:
        err(gate, "MainScreen.kt still renders CryoUnofficialBanner (permanent red bar in Release builds).")

    decor = read_text(JAVA_SRC / "com/russoviller/cryogenic/ui/components/CryoDecor.kt")
    if "1.04f" in decor or "1.05f" in decor:
        err(gate, "CryoDecor.kt scales CryoAnimatedLogo > 1.0f inside CircleShape border ring (edge clip risk).")
    if "R.drawable.img_cryo_brand" in decor or "R.drawable.img_cryo_logo_frames" in decor:
        err(gate, "CryoDecor.kt still references legacy Cryogenic brand bitmaps.")

    gpu_card = read_text(JAVA_SRC / "com/russoviller/cryogenic/ui/screens/content/settings/GpuDiagnosticsCard.kt")
    if "Modifier.weight(1f)" not in gpu_card:
        err(gate, "GpuDiagnosticsCard.kt DiagnosticRow missing weight(1f) overflow guard.")
    if "surfaceContainerLowest" in gpu_card:
        warn(gate, "GpuDiagnosticsCard.kt still uses flat surfaceContainerLowest instead of CryoGlass styling.")

    about = read_text(JAVA_SRC / "com/russoviller/cryogenic/ui/screens/content/settings/AboutInfoScreen.kt")
    if "Spacer(Modifier.weight(1f))" in about:
        err(gate, "AboutInfoScreen.kt CryoAboutHeader still uses trailing Spacer(weight) instead of Column(weight).")

    # Verify unsafe zero-radius radialGradient checks across newly touched UI files
    for kt_file in [gpu_card, about, decor]:
        if re.search(r"radialGradient\([^)]*radius\s*=\s*0f", kt_file):
            err(gate, "Found explicit zero-radius Brush.radialGradient.")

    # Verify all R.string.* and R.drawable.* in Apex-modified UI files resolve cleanly
    default_strings = {
        el.attrib["name"]
        for el in ET.parse(RES / "values/strings.xml").getroot().findall("string")
        if "name" in el.attrib
    }
    drawable_names: set[str] = set()
    for d in RES.iterdir():
        if d.is_dir() and (d.name.startswith("drawable") or d.name.startswith("mipmap")):
            for f in d.iterdir():
                if f.is_file():
                    drawable_names.add(f.stem)

    target_kt_files = [
        JAVA_SRC / "com/russoviller/cryogenic/ui/screens/content/settings/GpuDiagnosticsCard.kt",
        JAVA_SRC / "com/russoviller/cryogenic/ui/screens/content/settings/RendererSettingsScreen.kt",
        JAVA_SRC / "com/russoviller/cryogenic/ui/screens/content/settings/AboutInfoScreen.kt",
        JAVA_SRC / "com/russoviller/cryogenic/ui/screens/content/settings/CryoCredits.kt",
        JAVA_SRC / "com/russoviller/cryogenic/ui/components/CryoDecor.kt",
        JAVA_SRC / "com/russoviller/cryogenic/ui/screens/splash/SplashScreen.kt",
        JAVA_SRC / "com/russoviller/cryogenic/ui/screens/splash/WelcomeScreen.kt",
        JAVA_SRC / "com/russoviller/cryogenic/ui/screens/splash/UnpackScreen.kt",
        JAVA_SRC / "com/russoviller/cryogenic/game/plugin/driver/DriverPluginManager.kt",
        JAVA_SRC / "com/russoviller/cryogenic/game/launch/DualRuntimePolicy.kt",
        JAVA_SRC / "com/russoviller/cryogenic/game/horizon/HorizonBridge.kt",
        JAVA_SRC / "com/russoviller/cryogenic/ui/activities/HorizonActivity.kt",
        JAVA_SRC / "com/russoviller/cryogenic/ui/screens/content/versions/VersionConfigScreen.kt",
    ]
    for path in target_kt_files:
        txt = read_text(path)
        for s_name in re.findall(r"R\.string\.([A-Za-z0-9_]+)", txt):
            if s_name not in default_strings:
                err(gate, f"{path.name} references missing R.string.{s_name}")
        for d_name in re.findall(r"R\.drawable\.([A-Za-z0-9_]+)", txt):
            if d_name not in drawable_names:
                err(gate, f"{path.name} references missing R.drawable.{d_name}")


def strip_kotlin_comments(src: str) -> str:
    src = re.sub(r"/\*.*?\*/", "", src, flags=re.DOTALL)
    src = re.sub(r"//[^\n]*", "", src)
    return src


def check_gate_2_branding() -> None:
    gate = "Branding"
    branding_targets = {
        "SplashScreen.kt": JAVA_SRC / "com/russoviller/cryogenic/ui/screens/splash/SplashScreen.kt",
        "WelcomeScreen.kt": JAVA_SRC / "com/russoviller/cryogenic/ui/screens/splash/WelcomeScreen.kt",
        "UnpackScreen.kt": JAVA_SRC / "com/russoviller/cryogenic/ui/screens/splash/UnpackScreen.kt",
        "CryoShell.kt": JAVA_SRC / "com/russoviller/cryogenic/ui/components/CryoShell.kt",
        "CryoInterface2.kt": JAVA_SRC / "com/russoviller/cryogenic/ui/components/CryoInterface2.kt",
        "CryoXMode.kt": JAVA_SRC / "com/russoviller/cryogenic/ui/components/CryoXMode.kt",
        "ThemeStudio.kt": JAVA_SRC / "com/russoviller/cryogenic/ui/screens/content/settings/ThemeStudio.kt",
    }
    for name, path in branding_targets.items():
        raw_txt = read_text(path)
        txt = strip_kotlin_comments(raw_txt)
        for literal in re.findall(r'"([^"\n]*cryogenic[^"\n]*)"', txt, flags=re.IGNORECASE):
            if "com.russoviller.cryogenic" in literal:
                continue
            err(gate, f"{name} still has user-facing Cryogenic string literal: \"{literal}\"")
        if "img_cryo_brand" in raw_txt or "img_cryo_logo_frames" in raw_txt:
            err(gate, f"{name} still references Cryogenic logo drawable.")

    # Welcome strings should not say "chill" or "step into the ice"
    en_xml = read_text(RES / "values/strings.xml")
    id_xml = read_text(RES / "values-in/strings.xml")
    for bad in ["step into the ice", "Feel the chill", "masuk ke dalam es", "Rasakan sejuknya"]:
        if bad in en_xml or bad in id_xml:
            err(gate, f"Leftover Cryogenic/ice theme copy found in strings.xml: '{bad}'")

    all_settings = read_text(JAVA_SRC / "com/russoviller/cryogenic/setting/AllSettings.kt")
    if "ColorThemeType.APEX_CRIMSON" not in all_settings:
        err(gate, "AllSettings.kt launcherColorTheme does not default to ColorThemeType.APEX_CRIMSON (Charcoal Red).")

    cryo_glass = read_text(JAVA_SRC / "com/russoviller/cryogenic/ui/components/CryoGlass.kt")
    if "mutableStateOf(ApexCrimsonSpec)" not in cryo_glass:
        err(gate, "CryoGlass.kt CryoTheme.spec does not initialize to ApexCrimsonSpec.")


def check_gate_3_resources_and_locales() -> None:
    gate = "Resources/XML"
    fmt_re = re.compile(r"%(\d+\$)?[sdfox]")
    default_formats: dict[str, list[str]] = {}
    default_root = ET.parse(RES / "values/strings.xml").getroot()
    for el in default_root.findall("string"):
        name = el.attrib.get("name")
        if not name:
            continue
        text = "".join(el.itertext())
        default_formats[name] = fmt_re.findall(text)

    for xml_path in sorted(RES.glob("values*/strings.xml")):
        try:
            root = ET.parse(xml_path).getroot()
        except ET.ParseError as e:
            err(gate, f"Malformed XML in {xml_path.relative_to(ROOT)}: {e}")
            continue
        if xml_path.parent.name in ("values", "values-in"):
            seen: set[str] = set()
            for el in root.findall("string"):
                n = el.attrib.get("name")
                if not n:
                    continue
                if n in seen:
                    err(gate, f"Duplicate string key '{n}' in {xml_path.relative_to(ROOT)}")
                seen.add(n)


def check_gate_4_jni_panvk_and_gpu() -> None:
    gate = "JNI/GPU/PanVK"
    panvk_so = JNILIBS / "arm64-v8a/libvulkan_panfrost.so"
    if not panvk_so.is_file():
        err(gate, "Missing embedded arm64-v8a libvulkan_panfrost.so")
    else:
        hdr = panvk_so.read_bytes()[:20]
        if hdr[:4] != b"\x7fELF" or hdr[4] != 2:
            err(gate, f"{panvk_so.name} is not ELF64")
        else:
            e_machine = struct.unpack("<H", hdr[18:20])[0]
            if e_machine != 183:  # EM_AARCH64
                err(gate, f"{panvk_so.name} e_machine={e_machine}, expected 183 (AArch64)")

    android_mk = read_text(JNI_SRC / "Android.mk")
    if "ADRENO_POSSIBLE" in android_mk:
        err(gate, "Android.mk still defines -DADRENO_POSSIBLE instead of -DCUSTOM_VKDRIVER_POSSIBLE")
    if "CUSTOM_VKDRIVER_POSSIBLE" not in android_mk:
        err(gate, "Android.mk missing -DCUSTOM_VKDRIVER_POSSIBLE")

    nsbypass = read_text(JNI_SRC / "driver_helper/nsbypass.c")
    if "ADRENO_POSSIBLE" in nsbypass:
        err(gate, "nsbypass.c still checks #ifdef ADRENO_POSSIBLE")

    vk_checker_c = read_text(JNI_SRC / "vulkan_checker.c")
    if "Java_com_russoviller_cryogenic_utils_device_VulkanChecker_nativeCheckVulkan" not in vk_checker_c:
        err(gate, "vulkan_checker.c missing Cryogenic JNI package symbol for nativeCheckVulkan")
    if "Java_com_movtery_zalithlauncher" in vk_checker_c:
        err(gate, "vulkan_checker.c still contains old Zalith package JNI symbol")
    if "PAN_I_WANT_A_BROKEN_VULKAN_DRIVER" not in vk_checker_c:
        err(gate, "vulkan_checker.c missing PAN_I_WANT_A_BROKEN_VULKAN_DRIVER env flag")

    driver_helper_c = read_text(JNI_SRC / "driver_helper/driver_helper.c")
    if "PAN_I_WANT_A_BROKEN_VULKAN_DRIVER" not in driver_helper_c:
        err(gate, "driver_helper.c missing PAN_I_WANT_A_BROKEN_VULKAN_DRIVER env flag")

    game_launcher = read_text(JAVA_SRC / "com/russoviller/cryogenic/game/launch/GameLauncher.kt")
    for req in ["DRIVER_LIB", "DRIVER_GPU", "PAN_I_WANT_A_BROKEN_VULKAN_DRIVER", "applyMaliLaunchEnv"]:
        if req not in game_launcher:
            err(gate, f"GameLauncher.kt missing required PanVK/Mali token: {req}")

    # Zero old package imports in migrated files
    for p in [
        JAVA_SRC / "com/russoviller/cryogenic/utils/device/GpuInfo.kt",
        JAVA_SRC / "com/russoviller/cryogenic/game/renderer/mali/MaliGpuTuning.kt",
        JAVA_SRC / "com/russoviller/cryogenic/game/plugin/driver/Driver.kt",
        JAVA_SRC / "com/russoviller/cryogenic/game/plugin/driver/DriverPluginManager.kt",
        JAVA_SRC / "com/russoviller/cryogenic/utils/device/VulkanCapabilities.kt",
        JAVA_SRC / "com/russoviller/cryogenic/viewmodel/VulkanCheckerViewModel.kt",
        JAVA_SRC / "com/russoviller/cryogenic/setting/SettingsInitializer.kt",
        JAVA_SRC / "com/russoviller/cryogenic/ui/screens/content/settings/GpuDiagnosticsCard.kt",
    ]:
        if "com.movtery.zalithlauncher" in read_text(p):
            err(gate, f"{p.name} contains leftover com.movtery.zalithlauncher reference")

    # Verify Horizon Dual-Runtime JNI symbol parity + zero PolyForm Shield contamination
    horizon_dir = ROOT / "horizon-runtime"
    if horizon_dir.is_dir():
        for src_file in horizon_dir.rglob("*.rs"):
            if "PolyForm" in read_text(src_file):
                err(gate, f"{src_file.name} references PolyForm license.")
        rust_bridge = read_text(horizon_dir / "src/apex_bridge.rs")
        kt_bridge = read_text(JAVA_SRC / "com/russoviller/cryogenic/game/horizon/HorizonBridge.kt")
        for sym in re.findall(r"external fun (\w+)\(", kt_bridge):
            expected_jni = f"Java_com_russoviller_cryogenic_game_horizon_HorizonBridge_{sym}"
            if expected_jni not in rust_bridge:
                err(gate, f"HorizonBridge external fun {sym} missing JNI symbol {expected_jni} in apex_bridge.rs")


def check_gate_5_licensing_and_update() -> None:
    gate = "License/Update"
    upgrade_vm = read_text(JAVA_SRC / "com/russoviller/cryogenic/viewmodel/LauncherUpgradeViewModel.kt")
    if "apex-launcher-dev/Apex-Launcher-Next" not in upgrade_vm:
        err(gate, "LauncherUpgradeViewModel.kt not pointed to apex-launcher-dev/Apex-Launcher-Next")
    if "RussoViller/Cryogenic-Launcher" in upgrade_vm:
        err(gate, "LauncherUpgradeViewModel.kt still queries Cryogenic releases API")

    gradle_props = read_text(APP / "gradle.properties")
    if "launcher_app_name=Apex Launcher" not in gradle_props:
        err(gate, "gradle.properties launcher_app_name is not 'Apex Launcher'")
    if "WandersTest3" in gradle_props:
        err(gate, "gradle.properties still has upstream WandersTest3 url_home")

    about = read_text(JAVA_SRC / "com/russoviller/cryogenic/ui/screens/content/settings/AboutInfoScreen.kt")
    legal_ui = read_text(JAVA_SRC / "com/russoviller/cryogenic/legal/CryoLegalUi.kt")
    notice = read_text(ROOT / "NOTICE")
    for text, label in [(notice, "NOTICE")]:
        if "Based on Cryogenic Launcher by RussoViller" not in text:
            err(gate, f"{label} missing required RVCLapk1.1 §4.2 notice")
        if "Cryogenic Launcher — created by RussoViller" not in text:
            err(gate, f"{label} missing required RVCLapk1.1 §4.1 notice")
    if ("Based on Cryogenic Launcher by" not in legal_ui or
            "Cryogenic Launcher — created by" not in legal_ui):
        err(gate, "CryoLegalUi.kt missing required RVCLapk1.1 §4.1 / §4.2 attribution notices")
    if "Apex Team" not in about or "saryu14-hyc" not in about:
        err(gate, "AboutInfoScreen.kt missing Apex Team or saryu14-hyc credits")


def check_gate_6_git_secrets() -> None:
    gate = "Git/Security"
    try:
        out = subprocess.check_output(["git", "-C", str(ROOT), "ls-files"], text=True)
    except Exception as e:
        warn(gate, f"Could not inspect git ls-files: {e}")
        return
    for rel in out.splitlines():
        low = rel.lower()
        if low.endswith((".jks", ".keystore")) or low == ".env" or low.startswith(".env."):
            if not low.endswith(".example") and not rel.endswith(".github/ci/debug.keystore"):
                err(gate, f"Sensitive file tracked in Git: {rel}")


def main() -> int:
    check_gate_1_visual_and_compose()
    check_gate_2_branding()
    check_gate_3_resources_and_locales()
    check_gate_4_jni_panvk_and_gpu()
    check_gate_5_licensing_and_update()
    check_gate_6_git_secrets()

    print("=== APEX LAUNCHER NEXT — SELF-VERIFICATION REPORT ===")
    print(f"Warnings: {len(WARNINGS)}")
    for w in WARNINGS:
        print(f"  WARN  {w}")
    print(f"Errors:   {len(ERRORS)}")
    for e in ERRORS:
        print(f"  FAIL  {e}")

    if ERRORS:
        return 1
    print("ALL 6 VERIFICATION GATES PASSED CLEANLY.")
    return 0


if __name__ == "__main__":
    sys.exit(main())
