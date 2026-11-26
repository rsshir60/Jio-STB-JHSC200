# boot_tuning.ps1 — Run after ADB reconnect to re-apply volatile setprops & services
# These are runtime-only on Amlogic user builds (persist.* blocked by selinux)
param(
    [string]$STB = ""
)

if (-not $STB) {
    if ($env:STB_TARGET) {
        $STB = $env:STB_TARGET
    } else {
        $devices = adb devices | Where-Object { $_ -match "\s+device$" } | ForEach-Object { ($_ -split "\s+")[0] }
        if ($devices.Count -ge 1) {
            $STB = $devices[0]
            Write-Host "[*] Auto-detected active target: $STB" -ForegroundColor Cyan
        } else {
            $STB = "192.168.137.28:5555"
            Write-Host "[*] Defaulting target to: $STB" -ForegroundColor Cyan
        }
    }
}

Write-Host "[boot_tuning] Connecting and applying runtime tuning to $STB..." -ForegroundColor Cyan

$props = @{
    # Hardware decoders
    "media.decoder.mpeg2"           = "hardware"
    "media.decoder.avc"             = "hardware"
    "media.decoder.hevc"            = "hardware"
    "media.decoder.vp9"             = "hardware"
    "media.stagefright.thumbnail.prefer_hw_codecs" = "true"
    # SurfaceFlinger
    "debug.sf.set_idle_timer_ms"    = "2000"
    "debug.sf.enable_gl_backpressure" = "1"
    "debug.sf.latch_unsignaled"     = "1"
    # HWUI
    "debug.hwui.renderer"           = "opengl"
    "debug.hwui.use_gpu_pixel_buffers" = "true"
    # Dalvik
    "dalvik.vm.dex2oat-threads"     = "4"
    "dalvik.vm.image-dex2oat-threads" = "4"
    "dalvik.vm.gctype"              = "SS"
    "dalvik.vm.checkjni"            = "false"
}

foreach ($k in $props.Keys) {
    adb -s $STB shell "setprop $k $($props[$k])" | Out-Null
    Write-Host "  SET $k = $($props[$k])" -ForegroundColor Green
}

# 1. Start Shizuku server if binary exists and is not running
$shizukuState = (adb -s $STB shell "if [ -x /data/local/tmp/shizuku ]; then if pgrep -f shizuku_server >/dev/null 2>&1; then echo ALIVE; else nohup /data/local/tmp/shizuku >/dev/null 2>&1 & echo STARTED; fi; else echo MISSING; fi" 2>&1 | Out-String).Trim()
if ($shizukuState -eq "STARTED") {
    Write-Host "  Shizuku server started in background." -ForegroundColor Yellow
} elseif ($shizukuState -eq "ALIVE") {
    Write-Host "  Shizuku server is ALIVE." -ForegroundColor Green
} else {
    Write-Host "  Shizuku binary absent at /data/local/tmp/shizuku (skipped)." -ForegroundColor Gray
}

# 2. Re-apply Voice Assist services
adb -s $STB shell "am startservice -n com.android.app.jio.voiceassist/.jiohome.JioHomeMobileRemoteService" 2>&1 | Out-Null
adb -s $STB shell "am startservice -n com.android.app.jio.voiceassist/.voice.VoiceService.VoiceServiceWrapper" 2>&1 | Out-Null

# 3. Preserve active HOME launcher's accessibility interception alongside LED manager & MATVT
$homeComp = (adb -s $STB shell "cmd package resolve-activity --brief -a android.intent.action.MAIN -c android.intent.category.HOME | tail -n 1" 2>&1 | Out-String).Trim()
if ($homeComp -match "com\.jiostb\.doraemonlauncher") {
    $svcs = "com.iwedia.ledmanager/com.iwedia.ledmanager.KeyEventMonitorService:com.jiostb.doraemonlauncher/com.jiostb.doraemonlauncher.VoiceKeyService:io.github.virresh.matvt/.services.MouseEventService"
} else {
    $svcs = "com.iwedia.ledmanager/com.iwedia.ledmanager.KeyEventMonitorService:com.spocky.projengmenu/com.spocky.projengmenu.services.ProjectivyAccessibilityService:io.github.virresh.matvt/.services.MouseEventService"
}
adb -s $STB shell "settings put secure enabled_accessibility_services '$svcs'" | Out-Null
adb -s $STB shell "settings put secure accessibility_enabled 1" | Out-Null

# 4. Kill JioTV+ background resource hog
adb -s $STB shell "am force-stop com.jio.media.jiotvplus" 2>&1 | Out-Null

Write-Host "[boot_tuning] Done. STB: $STB tuned." -ForegroundColor Green
