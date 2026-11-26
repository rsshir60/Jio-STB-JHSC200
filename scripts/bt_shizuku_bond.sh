#!/system/bin/sh
# bt_shizuku_bond.sh - Bypass Jio carrier whitelist and force A2DP bond via bluetooth_manager / PairHelper
TARGET_MAC="${1:-21:39:77:62:C0:FC}"

echo "[*] Initiating privileged Bluetooth bonding with $TARGET_MAC..."

# 1. Force A2DP sink policy to 100 (ALLOWED)
cmd bluetooth_manager set-connection-policy "$TARGET_MAC" A2DP_SINK 100 2>/dev/null
cmd bluetooth_manager set-connection-policy "$TARGET_MAC" A2DP 100 2>/dev/null

# 2. Invoke pairing intent
am broadcast -a android.bluetooth.device.action.PAIRING_REQUEST --es "android.bluetooth.device.extra.DEVICE" "$TARGET_MAC" 2>/dev/null

# 3. Execute compiled PairHelper bytecode via app_process if staged on /data/local/tmp
if [ -f /data/local/tmp/pair_helper.jar ]; then
    CLASSPATH=/data/local/tmp/pair_helper.jar app_process /system/bin PairHelper "$TARGET_MAC"
else
    echo "[*] Note: Stage compiled scripts/PairHelper.java as /data/local/tmp/pair_helper.jar for direct createBond() reflection."
fi

echo "[+] Bluetooth bond dispatch complete."
