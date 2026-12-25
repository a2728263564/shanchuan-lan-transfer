package com.lan.transfer;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.os.Binder;
import android.os.IBinder;
import android.widget.Toast;

import java.util.ArrayList;
import java.util.List;

/** 前台服务：保持 HTTP 服务和设备发现常驻，切后台也不断 */
public class TransferService extends Service implements LanServer.Listener {
    public static final int PORT = 8080;
    private static final int NOTIFY_ID = 1001;
    private static final String CHANNEL = "lan_transfer";

    private LanServer server;
    private Discovery discovery;
    private final List<String> events = new ArrayList<>();
    private final IBinder binder = new LocalBinder();

    public class LocalBinder extends Binder {
        public TransferService getService() { return TransferService.this; }
    }

    @Override
    public IBinder onBind(Intent intent) { return binder; }

    @Override
    public void onCreate() {
        super.onCreate();
        NotificationManager nm = (NotificationManager) getSystemService(Context.NOTIFICATION_SERVICE);
        if (nm != null && nm.getNotificationChannel(CHANNEL) == null) {
            nm.createNotificationChannel(new NotificationChannel(
                    CHANNEL, "闪传", NotificationManager.IMPORTANCE_LOW));
        }
        server = new LanServer(this, Utils.shareDir(this), PORT, this);
        discovery = new Discovery(this, PORT, () -> {});
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        if (intent != null && "STOP".equals(intent.getAction())) {
            stopSelf();
            return START_NOT_STICKY;
        }
        try {
            startForeground(NOTIFY_ID, notification());
        } catch (Exception e) {
            Toast.makeText(this, "需要通知权限才能常驻后台", Toast.LENGTH_SHORT).show();
            stopSelf();
            return START_NOT_STICKY;
        }
        server.start();
        discovery.start();
        return START_STICKY;
    }

    private Notification notification() {
        String url = "http://" + Utils.localIp(this) + ":" + PORT;
        Intent stop = new Intent(this, TransferService.class).setAction("STOP");
        PendingIntent pi = PendingIntent.getService(this, 1, stop,
                PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
        return new Notification.Builder(this, CHANNEL)
                .setContentTitle("闪传 · 局域网直连运行中")
                .setContentText(url + " · " + Utils.wifiSsid(this))
                .setSmallIcon(android.R.drawable.stat_sys_upload_done)
                .addAction(android.R.drawable.ic_menu_close_clear_cancel, "停止", pi)
                .setOngoing(true)
                .build();
    }

    LanServer getServer() { return server; }
    Discovery getDiscovery() { return discovery; }

    List<String> getEvents() {
        synchronized (events) { return new ArrayList<>(events); }
    }

    @Override
    public void onLog(String line) { addEvent(line); }

    @Override
    public void onFileReceived(String name, long size) {
        addEvent("收到 " + name + " (" + Utils.formatSize(size) + ")");
    }

    private void addEvent(String s) {
        synchronized (events) {
            events.add(0, s);
            while (events.size() > 20) events.remove(events.size() - 1);
        }
    }

    @Override
    public void onDestroy() {
        if (discovery != null) discovery.stop();
        if (server != null) server.stop();
        stopForeground(true);
        super.onDestroy();
    }
}
