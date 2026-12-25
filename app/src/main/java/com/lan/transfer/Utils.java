package com.lan.transfer;

import android.content.Context;
import android.net.ConnectivityManager;
import android.net.LinkAddress;
import android.net.LinkProperties;
import android.net.Network;
import android.net.NetworkCapabilities;
import android.net.wifi.WifiInfo;
import android.net.wifi.WifiManager;
import android.os.Build;

import java.io.File;
import java.net.Inet4Address;
import java.net.InetAddress;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

final class Utils {
    private Utils() {}

    static String localIp(Context ctx) {
        try {
            ConnectivityManager cm = (ConnectivityManager) ctx.getSystemService(Context.CONNECTIVITY_SERVICE);
            if (cm != null) {
                for (Network n : cm.getAllNetworks()) {
                    NetworkCapabilities cap = cm.getNetworkCapabilities(n);
                    if (cap == null || (!cap.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)
                            && !cap.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET))) continue;
                    LinkProperties lp = cm.getLinkProperties(n);
                    if (lp == null) continue;
                    for (LinkAddress la : lp.getLinkAddresses()) {
                        InetAddress a = la.getAddress();
                        if (a instanceof Inet4Address && !a.isLoopbackAddress() && !a.isLinkLocalAddress()) {
                            return a.getHostAddress();
                        }
                    }
                }
            }
        } catch (Exception ignored) {}
        try {
            WifiManager wm = (WifiManager) ctx.getApplicationContext().getSystemService(Context.WIFI_SERVICE);
            if (wm != null) {
                int i = wm.getConnectionInfo().getIpAddress();
                if (i != 0) return String.format(Locale.US, "%d.%d.%d.%d",
                        i & 0xff, (i >> 8) & 0xff, (i >> 16) & 0xff, (i >> 24) & 0xff);
            }
        } catch (Exception ignored) {}
        return "127.0.0.1";
    }

    static String broadcastFor(String ip) {
        int p = ip.lastIndexOf('.');
        return p > 0 ? ip.substring(0, p + 1) + "255" : "255.255.255.255";
    }

    static String wifiSsid(Context ctx) {
        try {
            WifiManager wm = (WifiManager) ctx.getApplicationContext().getSystemService(Context.WIFI_SERVICE);
            if (wm != null) {
                String s = wm.getConnectionInfo().getSSID();
                if (s != null) {
                    if (s.startsWith("\"") && s.endsWith("\"")) s = s.substring(1, s.length() - 1);
                    return s.isEmpty() ? "未连接 Wi-Fi" : s;
                }
            }
        } catch (Exception ignored) {}
        return "未连接 Wi-Fi";
    }

    static File shareDir(Context ctx) {
        File base = ctx.getExternalFilesDir(null);
        if (base == null) base = ctx.getFilesDir();
        File dir = new File(base, "LanShare");
        if (!dir.exists()) dir.mkdirs();
        return dir;
    }

    static String safeName(String raw) {
        if (raw == null) return "file";
        String s = raw.replace('\\', '/');
        int slash = s.lastIndexOf('/');
        if (slash >= 0) s = s.substring(slash + 1);
        s = s.replaceAll("[\\u0000-\\u001f\\u007f/\\\\:*?\"<>|]", "_").trim();
        if (s.isEmpty() || s.equals(".") || s.equals("..")) s = "file";
        return s.length() > 120 ? s.substring(0, 120) : s;
    }

    static File uniqueFile(File dir, String name) {
        String safe = safeName(name);
        File f = new File(dir, safe);
        if (!f.exists()) return f;
        int dot = safe.lastIndexOf('.');
        String stem = dot > 0 ? safe.substring(0, dot) : safe;
        String ext = dot > 0 ? safe.substring(dot) : "";
        for (int i = 1; i < 10000; i++) {
            f = new File(dir, stem + "_" + i + ext);
            if (!f.exists()) return f;
        }
        return new File(dir, System.currentTimeMillis() + ext);
    }

    static String formatSize(long bytes) {
        if (bytes < 1024) return bytes + " B";
        if (bytes < 1024 * 1024) return String.format(Locale.US, "%.1f KB", bytes / 1024.0);
        if (bytes < 1024L * 1024 * 1024) return String.format(Locale.US, "%.1f MB", bytes / (1024.0 * 1024));
        return String.format(Locale.US, "%.2f GB", bytes / (1024.0 * 1024 * 1024));
    }

    static String time(long millis) {
        return new SimpleDateFormat("MM-dd HH:mm", Locale.US).format(new Date(millis));
    }

    static String mime(String name) {
        String n = name.toLowerCase(Locale.US);
        int dot = n.lastIndexOf('.');
        String ext = dot > 0 ? n.substring(dot + 1) : "";
        switch (ext) {
            case "html": case "htm": return "text/html; charset=utf-8";
            case "txt": case "md": return "text/plain; charset=utf-8";
            case "json": return "application/json; charset=utf-8";
            case "pdf": return "application/pdf";
            case "jpg": case "jpeg": return "image/jpeg";
            case "png": return "image/png";
            case "gif": return "image/gif";
            case "webp": return "image/webp";
            case "mp4": return "video/mp4";
            case "mkv": return "video/x-matroska";
            case "mp3": return "audio/mpeg";
            case "zip": return "application/zip";
            case "apk": return "application/vnd.android.package-archive";
            default: return "application/octet-stream";
        }
    }

    static String jsonEscape(String s) {
        StringBuilder b = new StringBuilder();
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (c == '"' || c == '\\') b.append('\\').append(c);
            else if (c < 0x20) b.append(String.format(Locale.US, "\\u%04x", (int) c));
            else b.append(c);
        }
        return b.toString();
    }

    static String deviceName() {
        return (Build.MANUFACTURER + " " + Build.MODEL).trim()
                .replaceAll("[^\\w\\u4e00-\\u9fa5 .-]", "");
    }
}
