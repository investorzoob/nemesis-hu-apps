package com.nathan.btscanner;

import android.bluetooth.BluetoothDevice;

/** Callbacks used by BLE / classic scans. No API 21 types, safe to reference on API 19. */
interface ScanHooks {
    void onPhase(String phase);
    void onFound(BluetoothDevice d, int rssi, String line);
    void onDone(boolean started, String detail);
}
