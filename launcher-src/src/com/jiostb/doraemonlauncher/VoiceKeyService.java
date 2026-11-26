package com.jiostb.doraemonlauncher;

import android.accessibilityservice.AccessibilityService;
import android.accessibilityservice.AccessibilityServiceInfo;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.os.SystemClock;
import android.util.Log;
import android.view.KeyEvent;
import android.view.accessibility.AccessibilityEvent;

/**
 * Global accessibility key bridge for the Jio TV remote Mic key.
 * Stock framework GlobalKeyManager intercepts KEYCODE_VOICE_ASSIST (231) and dispatches it
 * strictly to the disabled stock launcher; AccessibilityInputFilter runs earlier in the input
 * pipeline and lets this service launch Jio VoiceAssist directly from any launcher or app.
 */
public class VoiceKeyService extends AccessibilityService {

    private static final String TAG = "DoraemonVoiceKey";

    public static final int SCAN_CODE_JIO_RCU = 217;
    public static final int SCAN_CODE_JIO_RCU_KL = 582;
    public static final int SCAN_CODE_JIO_POD = 20;

    private static final int VIRTUAL_VENDOR_JIO_RCU = 1402;
    private static final int VIRTUAL_VENDOR_JIO_POD = 1394;

    private static final String EXTRA_INPUT_DEVICE_ID = "android.intent.extra.ASSIST_INPUT_DEVICE_ID";
    private static final String ACTION_JIO_VOICE_ASSIST = "com.jio.pod.VOICE_ASSIST";
    private static final String ACTION_JIO_POD_WAKEUP = "com.jio.pod.wake.up.detect";

    private static final String PKG_VOICE_ASSIST = "com.android.app.jio.voiceassist";
    private static final String ACT_VOICE_MAIN = "com.android.app.jio.voiceassist.search.modified.ui.MainActivity";
    private static final String ACT_VOICE_KEYBOARD = "com.jio.voiceassist.keyboard.ui.GlobalKeyboardActivity";

    private static final long DEBOUNCE_MS = 250L;
    private long lastTriggerUptimeMs = 0L;

    @Override
    protected void onServiceConnected() {
        super.onServiceConnected();
        AccessibilityServiceInfo info = getServiceInfo();
        if (info == null) {
            info = new AccessibilityServiceInfo();
        }
        info.eventTypes = AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED;
        info.feedbackType = AccessibilityServiceInfo.FEEDBACK_GENERIC;
        info.flags |= AccessibilityServiceInfo.FLAG_REQUEST_FILTER_KEY_EVENTS;
        info.notificationTimeout = 0;
        setServiceInfo(info);
        Log.i(TAG, "VoiceKeyService connected with FLAG_REQUEST_FILTER_KEY_EVENTS");
    }

    @Override
    public void onAccessibilityEvent(AccessibilityEvent event) {
        // Key events only; window state events unused.
    }

    @Override
    public void onInterrupt() {
        // No transient state to tear down.
    }

    public static boolean isGlobalMicKey(KeyEvent event) {
        if (event == null) return false;
        int code = event.getKeyCode();
        int scan = event.getScanCode();
        return code == KeyEvent.KEYCODE_VOICE_ASSIST
                || code == KeyEvent.KEYCODE_ASSIST
                || scan == SCAN_CODE_JIO_RCU
                || scan == SCAN_CODE_JIO_RCU_KL;
    }

    /** Launches Jio VoiceAssist with the exact RCU intent contract used by JioLauncher GlobalKeyReceiver. */
    public static boolean launchVoiceAssist(Context context, int scanCode, int keyCode) {
        if (context == null) return false;

        if (scanCode == SCAN_CODE_JIO_POD && keyCode == KeyEvent.KEYCODE_VOICE_ASSIST) {
            try {
                Intent wake = new Intent(ACTION_JIO_POD_WAKEUP);
                wake.putExtra(EXTRA_INPUT_DEVICE_ID, VIRTUAL_VENDOR_JIO_POD);
                wake.addFlags(Intent.FLAG_INCLUDE_STOPPED_PACKAGES);
                context.sendBroadcast(wake);
                Log.i(TAG, "Dispatched JioPod wake broadcast");
                return true;
            } catch (Throwable t) {
                Log.w(TAG, "JioPod wake broadcast failed: " + t.getMessage());
            }
        }

        try {
            Intent va = new Intent(ACTION_JIO_VOICE_ASSIST);
            va.setComponent(new ComponentName(PKG_VOICE_ASSIST, ACT_VOICE_MAIN));
            va.putExtra(EXTRA_INPUT_DEVICE_ID, VIRTUAL_VENDOR_JIO_RCU);
            va.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);
            context.startActivity(va);
            Log.i(TAG, "Launched VoiceAssist MainActivity (scanCode=" + scanCode + ", keyCode=" + keyCode + ")");
            return true;
        } catch (Throwable primaryErr) {
            Log.w(TAG, "Primary VoiceAssist launch failed: " + primaryErr.getMessage());
        }

        try {
            Intent kb = new Intent();
            kb.setComponent(new ComponentName(PKG_VOICE_ASSIST, ACT_VOICE_KEYBOARD));
            kb.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            context.startActivity(kb);
            Log.i(TAG, "Launched VoiceAssist GlobalKeyboardActivity fallback");
            return true;
        } catch (Throwable kbErr) {
            Log.w(TAG, "GlobalKeyboardActivity fallback failed: " + kbErr.getMessage());
        }

        try {
            Intent assist = new Intent(Intent.ACTION_ASSIST);
            assist.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            context.startActivity(assist);
            return true;
        } catch (Throwable ignored) {
            return false;
        }
    }

    @Override
    protected boolean onKeyEvent(KeyEvent event) {
        if (!isGlobalMicKey(event)) {
            return false;
        }

        int action = event.getAction();
        int code = event.getKeyCode();
        int scan = event.getScanCode();

        if (action == KeyEvent.ACTION_DOWN) {
            // Consume key down so framework GlobalKeyManager does not swallow and drop it on release.
            return true;
        }

        if (action == KeyEvent.ACTION_UP) {
            long now = SystemClock.uptimeMillis();
            if (now - lastTriggerUptimeMs > DEBOUNCE_MS) {
                lastTriggerUptimeMs = now;
                Log.i(TAG, "Intercepted global mic key UP: code=" + code + " scan=" + scan + " dev=" + event.getDeviceId());
                launchVoiceAssist(this, scan, code);
            }
            return true;
        }

        return true;
    }
}
