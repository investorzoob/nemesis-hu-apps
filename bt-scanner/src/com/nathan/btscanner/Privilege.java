package com.nathan.btscanner;

import android.content.Context;
import android.content.pm.PackageManager;
import android.os.Process;

import java.io.BufferedReader;
import java.io.FileReader;

/** Process uid, permission grants, and whether su is available. */
final class Privilege {
    private Privilege() { }

    static String report(Context ctx) {
        StringBuilder sb = new StringBuilder();
        int uid = -1, pid = -1, appUid = -1;
        try { uid = Process.myUid(); } catch (Throwable t) { sb.append("Process.myUid failed: ").append(AdapterInfo.err(t)).append('\n'); }
        try { pid = Process.myPid(); } catch (Throwable ignored) { }
        try { appUid = ctx.getApplicationInfo().uid; } catch (Throwable ignored) { }
        sb.append("Process.myUid=").append(uid)
                .append("  myPid=").append(pid)
                .append("  applicationInfo.uid=").append(appUid)
                .append(uid == 0 ? "  (process is root uid 0)" : "  (process is not uid 0)")
                .append('\n');
        sb.append("/proc/self/status Uid: ").append(statusUid()).append('\n');
        sb.append("permission BLUETOOTH=").append(perm(ctx, "android.permission.BLUETOOTH"))
                .append("  BLUETOOTH_ADMIN=").append(perm(ctx, "android.permission.BLUETOOTH_ADMIN"))
                .append("  BLUETOOTH_PRIVILEGED=").append(perm(ctx, "android.permission.BLUETOOTH_PRIVILEGED"))
                .append('\n');
        sb.append("permission ACCESS_WIFI_STATE=").append(perm(ctx, "android.permission.ACCESS_WIFI_STATE"))
                .append("  CHANGE_WIFI_STATE=").append(perm(ctx, "android.permission.CHANGE_WIFI_STATE"))
                .append("  WRITE_SETTINGS=").append(perm(ctx, "android.permission.WRITE_SETTINGS"))
                .append('\n');
        sb.append("id: ").append(oneLine(Shell.run("id", 2000))).append('\n');
        if (uid != 0) {
            sb.append("su -c id: ").append(oneLine(Shell.su("id", 3000))).append('\n');
        }
        sb.append("packageCodePath=").append(ctx.getPackageCodePath()).append('\n');
        return sb.toString();
    }

    static String perm(Context ctx, String name) {
        try {
            int r = ctx.checkCallingOrSelfPermission(name);
            return r == PackageManager.PERMISSION_GRANTED ? "granted" : "denied";
        } catch (Throwable t) {
            return AdapterInfo.err(t);
        }
    }

    static String statusUid() {
        BufferedReader br = null;
        try {
            br = new BufferedReader(new FileReader("/proc/self/status"));
            String line;
            while ((line = br.readLine()) != null) {
                if (line.startsWith("Uid:")) return line.substring(4).trim();
            }
            return "(no Uid line)";
        } catch (Throwable t) {
            return AdapterInfo.err(t);
        } finally {
            try { if (br != null) br.close(); } catch (Throwable ignored) { }
        }
    }

    static String oneLine(String s) {
        if (s == null) return "";
        return s.replace("\n", " | ").trim();
    }
}
