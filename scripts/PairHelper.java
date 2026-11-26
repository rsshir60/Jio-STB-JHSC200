import android.bluetooth.BluetoothAdapter;
import android.bluetooth.BluetoothDevice;
import android.os.Looper;
import java.lang.reflect.Method;

public class PairHelper {
    public static void main(String[] args) {
        try {
            Looper.prepare();
            BluetoothAdapter adapter = BluetoothAdapter.getDefaultAdapter();
            if (adapter == null) {
                System.out.println("[-] Adapter is null");
                return;
            }
            String mac = "21:39:77:62:C0:FC";
            if (args.length > 0) mac = args[0];
            BluetoothDevice device = adapter.getRemoteDevice(mac);
            System.out.println("[*] Target Device: " + device.getName() + " (" + device.getAddress() + ")");
            System.out.println("[*] Current Bond State: " + device.getBondState());

            // Remove bond if exists
            try {
                Method rem = device.getClass().getMethod("removeBond");
                rem.invoke(device);
                System.out.println("[*] removeBond invoked");
            } catch (Exception e) {}

            Thread.sleep(1000);

            // Try createBond
            try {
                Method m = device.getClass().getMethod("createBond", int.class);
                boolean initiated = (Boolean) m.invoke(device, 1); // 1 = TRANSPORT_BREDR
                System.out.println("[*] createBond(BREDR) result: " + initiated);
            } catch (NoSuchMethodException nsme) {
                boolean initiated = device.createBond();
                System.out.println("[*] createBond() result: " + initiated);
            }
        } catch (Exception e) {
            e.printStackTrace();
        }
    }
}
