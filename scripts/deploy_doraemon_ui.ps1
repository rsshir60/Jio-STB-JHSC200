<#
.SYNOPSIS
    Deploys com.jiostb.doraemonlauncher, Doraemon 1080p wallpapers, DreamService screensaver,
    and OS HOME binding to Jio STB JHSC200. Supports -Rollback to restore Projectivy Launcher.
#>
[CmdletBinding()]
param(
    [string]$Device = "",
    [switch]$Rollback
)

$ErrorActionPreference = "Stop"
$ProjectRoot = Split-Path -Parent $PSScriptRoot
$ApkPath = Join-Path $ProjectRoot "app\doraemon-launcher.apk"
$WallDir = Join-Path $ProjectRoot "assets\wallpapers"
$BootInitLocal = Join-Path $PSScriptRoot "on_device_boot_init.sh"

if (-not $Device) {
    if ($env:STB_TARGET) {
        $Device = $env:STB_TARGET
    } else {
        $devices = adb devices | Where-Object { $_ -match "\s+device$" } | ForEach-Object { ($_ -split "\s+")[0] }
        if ($devices.Count -ge 1) {
            $Device = $devices[0]
            Write-Host "[*] Auto-detected active target: $Device" -ForegroundColor Cyan
        } else {
            $Device = "192.168.137.28:5555"
            Write-Host "[*] Defaulting target to: $Device" -ForegroundColor Cyan
        }
    }
}

Write-Host "[*] Checking ADB connection to $Device..."
$state = adb -s $Device get-state 2>&1
if ($state -ne "device") {
    adb connect $Device | Out-Null
    Start-Sleep -Seconds 2
    $state = adb -s $Device get-state 2>&1
    if ($state -ne "device") { throw "ADB device unreachable: $Device ($state)" }
}

if ($Rollback) {
    Write-Host "[*] Rolling back to Projectivy Launcher..."
    adb -s $Device shell "cmd package set-home-activity com.spocky.projengmenu/.ui.home.MainActivity"
    $svcs = "com.iwedia.ledmanager/com.iwedia.ledmanager.KeyEventMonitorService:com.jiostb.doraemonlauncher/com.jiostb.doraemonlauncher.VoiceKeyService:com.spocky.projengmenu/com.spocky.projengmenu.services.ProjectivyAccessibilityService:io.github.virresh.matvt/.services.MouseEventService"
    adb -s $Device shell "settings put secure enabled_accessibility_services '$svcs'"
    adb -s $Device shell "am start -n com.spocky.projengmenu/.ui.home.MainActivity"
    Write-Host "[+] Rollback complete."
    exit 0
}

if (-not (Test-Path $ApkPath)) {
    Write-Host "[*] APK missing at $ApkPath — building from launcher-src..." -ForegroundColor Yellow
    & (Join-Path $PSScriptRoot "build_doraemon_launcher.ps1")
    if (-not (Test-Path $ApkPath)) { throw "APK still missing at $ApkPath after build." }
}

Write-Host "[1/6] Installing doraemon-launcher.apk..."
$res = (adb -s $Device install -r -g $ApkPath 2>&1) -join "`n"
Write-Host $res
if ($LASTEXITCODE -ne 0 -or $res -notmatch "Success") { throw "Install failed: $res" }

Write-Host "[2/6] Pushing 1080p Doraemon wallpaper pack to /sdcard/Pictures/doraemon/..."
adb -s $Device shell "mkdir -p /sdcard/Pictures/doraemon"
Get-ChildItem $WallDir -Filter "*.jpg" | ForEach-Object {
    adb -s $Device push $_.FullName "/sdcard/Pictures/doraemon/$($_.Name)" | Out-Null
}
adb -s $Device shell "cp /sdcard/Pictures/doraemon/wall_midnight.jpg /sdcard/Pictures/wallpaper.jpg"

Write-Host "[3/6] Applying AOT speed compile and Doze whitelist..."
adb -s $Device shell "cmd package compile -m speed -f com.jiostb.doraemonlauncher"
adb -s $Device shell "dumpsys deviceidle whitelist +com.jiostb.doraemonlauncher"

Write-Host "[4/6] Binding OS HOME, Screensaver DreamService, and Accessibility..."
adb -s $Device shell "cmd package set-home-activity com.jiostb.doraemonlauncher/.MainActivity"
adb -s $Device shell "settings put secure screensaver_enabled 1"
adb -s $Device shell "settings put secure screensaver_components com.jiostb.doraemonlauncher/.DoraemonDreamService"
$svcs = "com.iwedia.ledmanager/com.iwedia.ledmanager.KeyEventMonitorService:com.jiostb.doraemonlauncher/com.jiostb.doraemonlauncher.VoiceKeyService:io.github.virresh.matvt/.services.MouseEventService"
adb -s $Device shell "settings put secure enabled_accessibility_services '$svcs'"
adb -s $Device shell "settings put secure accessibility_enabled 1"

Write-Host "[5/6] Syncing autonomous on_device_boot_init.sh..."
adb -s $Device push $BootInitLocal /data/local/tmp/on_device_boot_init.sh | Out-Null
adb -s $Device shell "chmod 755 /data/local/tmp/on_device_boot_init.sh"

Write-Host "[6/6] Launching Doraemon Minimal TV..."
adb -s $Device shell "am force-stop com.spocky.projengmenu; am start -n com.jiostb.doraemonlauncher/.MainActivity"
Start-Sleep -Seconds 2
adb -s $Device shell "cmd package resolve-activity --brief -a android.intent.action.MAIN -c android.intent.category.HOME; dumpsys window | grep -E 'mCurrentFocus|mFocusedApp'"
