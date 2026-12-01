package com.zubie.stingergauges;

import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;

/** Opens the stock Vehicle Settings (drive mode / custom) or N Mode if that APK is installed. Never sends a car_cmd. */
final class StockScreens {
    private StockScreens() { }
    static final String SETTINGS_PKG = "com.android.vehiclesettings";
    static final String SETTINGS_CLS = "com.android.vehiclesettings.VehicleSetting";
    static final String NMODE_PKG = "com.hkmc.app.nmode.ui";
    static final String NMODE_CLS = "com.hkmc.app.nmode.ui.NMode_MainActivity";

    static boolean openDriveMode(Context ctx) {
        if (SystemModeProbe.present(ctx, NMODE_PKG, NMODE_CLS) && start(ctx, NMODE_PKG, NMODE_CLS)) return true;
        return start(ctx, SETTINGS_PKG, SETTINGS_CLS);
    }

    static boolean start(Context ctx, String pkg, String cls) {
        try {
            Intent i = new Intent();
            i.setComponent(new ComponentName(pkg, cls));
            i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            ctx.startActivity(i);
            return true;
        } catch (Throwable t) { return false; }
    }
}
