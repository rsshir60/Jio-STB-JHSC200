@echo off
setlocal EnableDelayedExpansion
title Jio STB JHSC200 / JMSC / JMSB - Operator Console
cd /d "%~dp0"

:MENU
cls
echo ===============================================================================
echo        JIO SET-TOP BOX (JHSC200 / JMSC / JMSB) - 1%% OPERATOR PLAYBOOK
echo ===============================================================================
echo  [1] Check Connected ADB Devices
echo  [2] Connect to STB over Network ADB (Default: 192.168.137.28:5555)
echo  [3] Scan Local Subnets for Active STBs (Port 5555 Probe)
echo  [4] Run Standalone Zero-Dependency JHS ACS + DNS Server (standalone_jhs_server.py)
echo  [5] Run TR-069 Pre-Flight Doctor Check (doctor.py --quick)
echo  [6] Run Surgical Debloat & Performance Optimization (debloat_stb.ps1)
echo  [7] Run Aggressive RAM & Drain Disablement (freeze_worst_apps.ps1)
echo  [8] Apply Volatile Hardware Codec & SurfaceFlinger Properties (boot_tuning.ps1)
echo  [9] Deploy Autonomous On-Device Boot Script (on_device_boot_init.sh)
echo  [10] Deploy Projectivy Launcher v4.73 Modernization Suite
echo  [11] Build Custom Doraemon Anime Launcher APK (build_doraemon_launcher.ps1)
echo  [12] Deploy Doraemon Launcher ^& Wallpapers (deploy_doraemon_ui.ps1)
echo  [13] Install Top 1%% Android TV Power Suite (SmartTube, TV Bro, VLC, etc.)
echo  [14] Deploy TVFileBox Auto-Sync Daemon (sync_tvfilebox.sh)
echo  [15] Apply Bluetooth A2DP Audio / Soundbar Fix (bt_fix_aavante.sh)
echo  [16] Force Privileged Bluetooth Reflection Bond (bt_shizuku_bond.sh)
echo  [17] Run Comprehensive 4-Tier E2E Test Suite (run_e2e_tests.ps1)
echo  [18] Inspect Mobile Hotspot State ^& Connected Clients (check_hotspot.ps1)
echo  [19] Capture High-Res Screencap to Working Directory
echo  [20] Open Interactive Remote ADB Shell
echo  [21] Rollback Debloat (Restore All Factory System Packages)
echo  [22] Exit
echo ===============================================================================
set /p choice="Select an operational task [1-22]: "

if "%choice%"=="1" (
    echo.
    echo [*] Polling ADB devices...
    adb devices
    echo.
    pause
    goto MENU
)

if "%choice%"=="2" (
    echo.
    set "stbip=192.168.137.28"
    set /p userip="Enter STB IP Address [Enter for 192.168.137.28]: "
    if not "!userip!"=="" set "stbip=!userip!"
    echo [*] Connecting to !stbip!:5555...
    adb connect !stbip!:5555
    echo.
    pause
    goto MENU
)

if "%choice%"=="3" (
    echo.
    echo [*] Launching subnet probe for STB on port 5555...
    powershell -NoProfile -ExecutionPolicy Bypass -File "%~dp0tests\find_stb.ps1"
    echo.
    pause
    goto MENU
)

if "%choice%"=="4" (
    echo.
    echo [*] Launching Standalone JHS ACS + Selective DNS Server...
    python "%~dp0sideload-jiostb\jhs\standalone_jhs_server.py"
    echo.
    pause
    goto MENU
)

if "%choice%"=="5" (
    echo.
    echo [*] Executing TR-069 Pre-Flight Doctor Check...
    cd /d "%~dp0sideload-jiostb"
    python doctor.py --quick
    cd /d "%~dp0"
    echo.
    pause
    goto MENU
)

if "%choice%"=="6" (
    echo.
    powershell -NoProfile -ExecutionPolicy Bypass -File "%~dp0debloat_stb.ps1"
    echo.
    pause
    goto MENU
)

if "%choice%"=="7" (
    echo.
    powershell -NoProfile -ExecutionPolicy Bypass -File "%~dp0scripts\freeze_worst_apps.ps1"
    echo.
    pause
    goto MENU
)

if "%choice%"=="8" (
    echo.
    powershell -NoProfile -ExecutionPolicy Bypass -File "%~dp0scripts\boot_tuning.ps1"
    echo.
    pause
    goto MENU
)

if "%choice%"=="9" (
    echo.
    echo [*] Pushing on_device_boot_init.sh to STB...
    adb push "%~dp0scripts\on_device_boot_init.sh" /data/local/tmp/on_device_boot_init.sh
    adb shell chmod +x /data/local/tmp/on_device_boot_init.sh
    echo [*] Executing autonomous boot initialization...
    adb shell sh /data/local/tmp/on_device_boot_init.sh
    echo.
    pause
    goto MENU
)

if "%choice%"=="10" (
    echo.
    powershell -NoProfile -ExecutionPolicy Bypass -File "%~dp0scripts\configure_projectivy.ps1"
    echo.
    pause
    goto MENU
)

if "%choice%"=="11" (
    echo.
    powershell -NoProfile -ExecutionPolicy Bypass -File "%~dp0scripts\build_doraemon_launcher.ps1"
    echo.
    pause
    goto MENU
)

if "%choice%"=="12" (
    echo.
    powershell -NoProfile -ExecutionPolicy Bypass -File "%~dp0scripts\deploy_doraemon_ui.ps1"
    echo.
    pause
    goto MENU
)

if "%choice%"=="13" (
    echo.
    powershell -NoProfile -ExecutionPolicy Bypass -File "%~dp0install_top_apps.ps1"
    echo.
    pause
    goto MENU
)

if "%choice%"=="14" (
    echo.
    echo [*] Pushing TVFileBox Scoped Storage Sync Daemon to STB...
    adb push "%~dp0scripts\sync_tvfilebox.sh" /data/local/tmp/sync_tvfilebox.sh
    adb shell chmod +x /data/local/tmp/sync_tvfilebox.sh
    echo [*] Starting sync daemon in background...
    adb shell "nohup sh /data/local/tmp/sync_tvfilebox.sh >/dev/null 2>&1 &"
    echo [+] Daemon started. Uploads to TVFileBox will auto-move to /sdcard/Movies.
    echo.
    pause
    goto MENU
)

if "%choice%"=="15" (
    echo.
    echo [*] Applying Bluetooth A2DP Soundbar Fix to STB...
    adb push "%~dp0scripts\bt_fix_aavante.sh" /data/local/tmp/bt_fix_aavante.sh
    adb shell chmod +x /data/local/tmp/bt_fix_aavante.sh
    adb shell sh /data/local/tmp/bt_fix_aavante.sh
    echo.
    pause
    goto MENU
)

if "%choice%"=="16" (
    echo.
    echo [*] Triggering Privileged Bluetooth Reflection Bond...
    adb push "%~dp0scripts\bt_shizuku_bond.sh" /data/local/tmp/bt_shizuku_bond.sh
    adb shell chmod +x /data/local/tmp/bt_shizuku_bond.sh
    adb shell sh /data/local/tmp/bt_shizuku_bond.sh
    echo.
    pause
    goto MENU
)

if "%choice%"=="17" (
    echo.
    powershell -NoProfile -ExecutionPolicy Bypass -File "%~dp0scripts\run_e2e_tests.ps1"
    echo.
    pause
    goto MENU
)

if "%choice%"=="18" (
    echo.
    powershell -NoProfile -ExecutionPolicy Bypass -File "%~dp0scripts\check_hotspot.ps1"
    echo.
    pause
    goto MENU
)

if "%choice%"=="19" (
    echo.
    echo [*] Grabbing framebuffer screencap from STB...
    adb shell screencap -p /sdcard/stb_screencap.png
    adb pull /sdcard/stb_screencap.png "%~dp0stb_screencap.png"
    adb shell rm /sdcard/stb_screencap.png
    echo [+] Saved to %~dp0stb_screencap.png
    echo.
    pause
    goto MENU
)

if "%choice%"=="20" (
    echo.
    echo [*] Spawning remote interactive shell (Type 'exit' to return)...
    adb shell
    goto MENU
)

if "%choice%"=="21" (
    echo.
    powershell -NoProfile -ExecutionPolicy Bypass -File "%~dp0rollback_debloat.ps1"
    echo.
    pause
    goto MENU
)

if "%choice%"=="22" (
    exit /b 0
)

goto MENU
