package com.lan.transfer;

import android.Manifest;
import android.app.Activity;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.ServiceConnection;
import android.content.pm.PackageManager;
import android.database.Cursor;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.provider.OpenableColumns;
import android.view.Gravity;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public class MainActivity extends Activity {
    private static final int PICK_FILE = 1001;
    private static final int REQ_NOTIFY = 2001;

    private TransferService service;
    private boolean bound;
    private final Handler ui = new Handler(Looper.getMainLooper());
    private final ExecutorService io = Executors.newSingleThreadExecutor();
    private Discovery.Peer targetPeer;
    private String peerSig = "", fileSig = "";

    private TextView statusView, logView, peerHead, fileHead;
    private LinearLayout peerBox, fileBox;
    private Button startBtn, pickBtn;

    private final ServiceConnection conn = new ServiceConnection() {
        @Override public void onServiceConnected(ComponentName name, IBinder b) {
            service = ((TransferService.LocalBinder) b).getService();
            bound = true;
        }
        @Override public void onServiceDisconnected(ComponentName name) {
            service = null;
            bound = false;
        }
    };

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        buildUi();
        if (Build.VERSION.SDK_INT >= 33
                && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(new String[]{Manifest.permission.POST_NOTIFICATIONS}, REQ_NOTIFY);
        } else {
            startAndBind();
        }
        ui.postDelayed(this::refresh, 800);
    }

    @Override
    public void onRequestPermissionsResult(int req, String[] perms, int[] res) {
        if (req == REQ_NOTIFY) startAndBind();
    }

    private void startAndBind() {
        try {
            startService(new Intent(this, TransferService.class));
            bindService(new Intent(this, TransferService.class), conn, Context.BIND_AUTO_CREATE);
        } catch (Exception e) {
            toast("启动服务失败：" + e.getMessage());
        }
    }

    @Override
    protected void onDestroy() {
        if (bound) unbindService(conn);
        io.shutdownNow();
        ui.removeCallbacksAndMessages(null);
        super.onDestroy();
    }

    private static final int C_BG = Color.parseColor("#F2F5FA");
    private static final int C_CARD = Color.parseColor("#FFFFFF");
    private static final int C_INK = Color.parseColor("#182033");
    private static final int C_SUB = Color.parseColor("#7A869C");
    private static final int C_LINE = Color.parseColor("#E6EBF3");
    private static final int C_BLUE = Color.parseColor("#3B6EF6");
    private static final int C_BLUE_SOFT = Color.parseColor("#EAF0FF");
    private static final int C_GREEN = Color.parseColor("#18A86B");
    private static final int C_GREEN_SOFT = Color.parseColor("#E6F8F0");
    private static final int C_RED = Color.parseColor("#E5484D");
    private static final int C_RED_SOFT = Color.parseColor("#FDECEC");

    private int dp(int v) {
        return (int) (v * getResources().getDisplayMetrics().density);
    }

    private GradientDrawable round(int fill, int stroke, int radiusDp) {
        GradientDrawable d = new GradientDrawable();
        d.setColor(fill);
        d.setCornerRadius(dp(radiusDp));
        if (stroke != 0) d.setStroke(dp(1), stroke);
        return d;
    }

    private TextView label(String text, int size, boolean bold) {
        TextView t = new TextView(this);
        t.setText(text);
        t.setTextSize(size);
        t.setTextColor(C_INK);
        if (bold) t.setTypeface(null, Typeface.BOLD);
        return t;
    }

    private TextView badge(String text, int bg, int fg) {
        TextView t = new TextView(this);
        t.setText(text);
        t.setTextSize(11);
        t.setTextColor(fg);
        t.setTypeface(null, Typeface.BOLD);
        t.setPadding(dp(8), dp(3), dp(8), dp(3));
        t.setBackground(round(bg, 0, 99));
        return t;
    }

    private Button btn(String text, boolean primary, android.view.View.OnClickListener l) {
        Button b = new Button(this);
        b.setText(text);
        b.setTextSize(13);
        b.setAllCaps(false);
        b.setMinHeight(dp(40));
        b.setPadding(dp(12), dp(6), dp(12), dp(6));
        b.setBackground(round(primary ? C_BLUE : C_CARD, primary ? 0 : C_LINE, 10));
        b.setTextColor(primary ? Color.WHITE : C_INK);
        b.setOnClickListener(l);
        return b;
    }

    private Button button(String text, android.view.View.OnClickListener l) {
        return btn(text, true, l);
    }

    private LinearLayout card() {
        LinearLayout c = new LinearLayout(this);
        c.setOrientation(LinearLayout.VERTICAL);
        c.setBackground(round(C_CARD, C_LINE, 16));
        c.setPadding(dp(15), dp(14), dp(15), dp(14));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.topMargin = dp(12);
        c.setLayoutParams(lp);
        return c;
    }

    private LinearLayout row() {
        LinearLayout r = new LinearLayout(this);
        r.setOrientation(LinearLayout.HORIZONTAL);
        r.setGravity(Gravity.CENTER_VERTICAL);
        r.setPadding(0, dp(9), 0, dp(9));
        return r;
    }

    private void divider(LinearLayout parent) {
        android.view.View v = new android.view.View(this);
        v.setBackgroundColor(C_LINE);
        v.setLayoutParams(new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(1)));
        parent.addView(v);
    }

    private void buildUi() {
        getWindow().setBackgroundDrawable(new ColorDrawable(C_BG));
        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setPadding(dp(14), dp(14), dp(14), dp(24));

        // 顶部标题卡
        LinearLayout head = card();
        LinearLayout titleRow = row();
        titleRow.setPadding(0, 0, 0, dp(4));
        TextView title = label("闪传", 22, true);
        title.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        titleRow.addView(title);
        titleRow.addView(badge("同 Wi-Fi 直连", C_BLUE_SOFT, C_BLUE));
        head.addView(titleRow);

        statusView = label("正在启动…", 13, false);
        statusView.setTextColor(C_SUB);
        statusView.setPadding(0, dp(4), 0, dp(12));
        head.addView(statusView);

        LinearLayout bar = new LinearLayout(this);
        bar.setOrientation(LinearLayout.HORIZONTAL);
        pickBtn = btn("选择文件发送", true, v -> openPicker(null));
        startBtn = btn("停止服务", false, v -> toggleService());
        LinearLayout.LayoutParams bp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        pickBtn.setLayoutParams(bp);
        startBtn.setLayoutParams(bp);
        bar.addView(pickBtn);
        bar.addView(new android.view.View(this), new LinearLayout.LayoutParams(dp(8), 1));
        bar.addView(startBtn);
        head.addView(bar);
        col.addView(head);

        TextView hint = label("同一 Wi-Fi 下自动发现设备，点「传文件」直接发送；也可在电脑浏览器打开上方地址互传。", 12, false);
        hint.setTextColor(C_SUB);
        hint.setPadding(dp(6), dp(10), dp(6), 0);
        col.addView(hint);

        // 附近设备卡
        LinearLayout peerCard = card();
        peerHead = label("附近设备", 16, true);
        peerHead.setPadding(0, 0, 0, dp(2));
        peerCard.addView(peerHead);
        peerBox = new LinearLayout(this);
        peerBox.setOrientation(LinearLayout.VERTICAL);
        peerCard.addView(peerBox);
        col.addView(peerCard);

        // 共享文件卡
        LinearLayout fileCard = card();
        fileHead = label("共享文件", 16, true);
        fileHead.setPadding(0, 0, 0, dp(2));
        fileCard.addView(fileHead);
        fileBox = new LinearLayout(this);
        fileBox.setOrientation(LinearLayout.VERTICAL);
        fileCard.addView(fileBox);
        col.addView(fileCard);

        // 日志卡
        LinearLayout logCard = card();
        logCard.addView(label("传输记录", 14, true));
        logView = label("", 12, false);
        logView.setTextColor(C_SUB);
        logView.setPadding(0, dp(6), 0, 0);
        logCard.addView(logView);
        col.addView(logCard);

        ScrollView sv = new ScrollView(this);
        sv.setBackgroundColor(C_BG);
        sv.addView(col);
        setContentView(sv);
    }

    private void toggleService() {
        if (service == null || service.getServer() == null) {
            startAndBind();
            return;
        }
        if (service.getServer().isRunning()) {
            stopService(new Intent(this, TransferService.class));
            toast("服务已停止");
        } else {
            startAndBind();
        }
        ui.postDelayed(this::refresh, 400);
    }

    private void refresh() {
        boolean on = service != null && service.getServer() != null && service.getServer().isRunning();
        String ip = Utils.localIp(this);
        String url = "http://" + ip + ":" + TransferService.PORT;
        statusView.setText((on ? "● 运行中   " : "○ 未启动   ") + url
                + "\nWi-Fi：" + Utils.wifiSsid(this));
        statusView.setTextColor(on ? C_GREEN : C_SUB);
        startBtn.setText(on ? "停止服务" : "启动服务");
        pickBtn.setEnabled(on);

        if (service != null) {
            List<String> ev = service.getEvents();
            StringBuilder sb = new StringBuilder();
            for (int i = 0; i < Math.min(6, ev.size()); i++) {
                if (i > 0) sb.append('\n');
                sb.append(ev.get(i));
            }
            logView.setText(sb.toString());
            refreshPeers(service.getDiscovery().peers());
            refreshFiles();
        }
        ui.postDelayed(this::refresh, 1500);
    }

    private void refreshPeers(List<Discovery.Peer> peers) {
        StringBuilder sig = new StringBuilder();
        for (Discovery.Peer p : peers) sig.append(p.id).append('|').append(p.name).append(';');
        if (sig.toString().equals(peerSig)) return;
        peerSig = sig.toString();
        peerHead.setText("附近设备  " + peers.size());
        peerBox.removeAllViews();
        if (peers.isEmpty()) {
            TextView t = label("未发现其他设备（双方都要打开本 App 并连同一 Wi-Fi）", 13, false);
            t.setTextColor(C_SUB);
            t.setPadding(0, dp(10), 0, dp(6));
            peerBox.addView(t);
            return;
        }
        for (int i = 0; i < peers.size(); i++) {
            Discovery.Peer p = peers.get(i);
            if (i > 0) divider(peerBox);
            LinearLayout r = row();
            TextView av = new TextView(this);
            av.setText(p.name.isEmpty() ? "?" : p.name.substring(0, 1).toUpperCase(java.util.Locale.US));
            av.setTextColor(C_BLUE);
            av.setTextSize(14);
            av.setTypeface(null, Typeface.BOLD);
            av.setGravity(Gravity.CENTER);
            av.setBackground(round(C_BLUE_SOFT, 0, 12));
            av.setLayoutParams(new LinearLayout.LayoutParams(dp(36), dp(36)));
            r.addView(av);
            r.addView(new android.view.View(this), new LinearLayout.LayoutParams(dp(10), 1));
            LinearLayout info = new LinearLayout(this);
            info.setOrientation(LinearLayout.VERTICAL);
            TextView nm = label(p.name, 14, true);
            TextView ip = label(p.ip + ":" + p.port, 11, false);
            ip.setTextColor(C_SUB);
            info.addView(nm);
            info.addView(ip);
            info.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
            r.addView(info);
            r.addView(btn("传文件", true, v -> openPicker(p)));
            r.addView(new android.view.View(this), new LinearLayout.LayoutParams(dp(6), 1));
            r.addView(btn("网页", false, v -> {
                try {
                    startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse("http://" + p.ip + ":" + p.port)));
                } catch (Exception e) { toast("没有可用的浏览器"); }
            }));
            peerBox.addView(r);
        }
    }

    private void refreshFiles() {
        File[] all = Utils.shareDir(this).listFiles();
        List<File> files = all == null ? new ArrayList<>() : new ArrayList<>(Arrays.asList(all));
        files.removeIf(f -> !f.isFile() || f.getName().startsWith(".part-"));
        files.sort(Comparator.comparingLong(File::lastModified).reversed());
        StringBuilder sig = new StringBuilder();
        for (File f : files) sig.append(f.getName()).append('|').append(f.length()).append(';');
        if (sig.toString().equals(fileSig)) return;
        fileSig = sig.toString();
        fileHead.setText("共享文件  " + files.size());
        fileBox.removeAllViews();
        if (files.isEmpty()) {
            TextView t = label("暂无文件，点上方「选择文件发送」或让对方传过来", 13, false);
            t.setTextColor(C_SUB);
            t.setPadding(0, dp(10), 0, dp(6));
            fileBox.addView(t);
            return;
        }
        for (int i = 0; i < files.size(); i++) {
            File f = files.get(i);
            if (i > 0) divider(fileBox);
            LinearLayout r = row();
            String n = f.getName().toLowerCase(java.util.Locale.US);
            int dot = n.lastIndexOf('.');
            String ext = dot > 0 ? n.substring(dot + 1) : "FILE";
            if (ext.length() > 4) ext = ext.substring(0, 4);
            int bg = C_BLUE_SOFT, fg = C_BLUE;
            if (ext.equals("pdf")) { bg = Color.parseColor("#FDECEC"); fg = Color.parseColor("#DC2626"); }
            else if (ext.equals("apk")) { bg = C_GREEN_SOFT; fg = C_GREEN; }
            else if (ext.equals("zip") || ext.equals("rar") || ext.equals("7z")) { bg = Color.parseColor("#FEF3C7"); fg = Color.parseColor("#B45309"); }
            TextView icon = new TextView(this);
            icon.setText(ext.toUpperCase(java.util.Locale.US));
            icon.setTextColor(fg);
            icon.setTextSize(10);
            icon.setTypeface(null, Typeface.BOLD);
            icon.setGravity(Gravity.CENTER);
            icon.setBackground(round(bg, 0, 10));
            icon.setLayoutParams(new LinearLayout.LayoutParams(dp(38), dp(38)));
            r.addView(icon);
            r.addView(new android.view.View(this), new LinearLayout.LayoutParams(dp(10), 1));
            LinearLayout info = new LinearLayout(this);
            info.setOrientation(LinearLayout.VERTICAL);
            TextView nm = label(f.getName(), 13, true);
            TextView meta = label(Utils.formatSize(f.length()) + " · " + Utils.time(f.lastModified()), 11, false);
            meta.setTextColor(C_SUB);
            info.addView(nm);
            info.addView(meta);
            info.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
            r.addView(info);
            r.addView(btn("打开", false, v -> openFile(f)));
            r.addView(new android.view.View(this), new LinearLayout.LayoutParams(dp(5), 1));
            r.addView(btn("分享", false, v -> shareFile(f)));
            r.addView(new android.view.View(this), new LinearLayout.LayoutParams(dp(5), 1));
            Button del = btn("删", false, v -> {
                if (f.delete()) { fileSig = ""; refreshFiles(); toast("已删除"); }
            });
            del.setBackground(round(C_RED_SOFT, 0, 10));
            del.setTextColor(C_RED);
            r.addView(del);
            fileBox.addView(r);
        }
    }

    private Uri uriFor(File f) {
        return Uri.parse("content://" + getPackageName() + ".fileprovider/" + Uri.encode(f.getName()));
    }

    private void openFile(File f) {
        try {
            Intent it = new Intent(Intent.ACTION_VIEW);
            it.setDataAndType(uriFor(f), Utils.mime(f.getName()));
            it.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
            startActivity(Intent.createChooser(it, "打开 " + f.getName()));
        } catch (Exception e) { toast("没有能打开此文件的 App"); }
    }

    private void shareFile(File f) {
        try {
            Intent it = new Intent(Intent.ACTION_SEND);
            it.setType(Utils.mime(f.getName()));
            it.putExtra(Intent.EXTRA_STREAM, uriFor(f));
            it.putExtra(Intent.EXTRA_SUBJECT, f.getName());
            it.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
            startActivity(Intent.createChooser(it, "分享 " + f.getName()));
        } catch (Exception e) { toast("分享失败"); }
    }

    private void openPicker(Discovery.Peer peer) {
        targetPeer = peer;
        Intent it = new Intent(Intent.ACTION_OPEN_DOCUMENT);
        it.setType("*/*");
        it.addCategory(Intent.CATEGORY_OPENABLE);
        it.putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true);
        try {
            startActivityForResult(Intent.createChooser(it, "选择要发送的文件"), PICK_FILE);
        } catch (Exception e) { toast("无法打开文件选择器"); }
    }

    @Override
    protected void onActivityResult(int req, int res, Intent data) {
        super.onActivityResult(req, res, data);
        if (req != PICK_FILE || res != RESULT_OK || data == null) return;
        List<Uri> uris = new ArrayList<>();
        if (data.getClipData() != null) {
            ClipData cd = data.getClipData();
            for (int i = 0; i < cd.getItemCount(); i++) uris.add(cd.getItemAt(i).getUri());
        } else if (data.getData() != null) {
            uris.add(data.getData());
        }
        final Discovery.Peer p = targetPeer;
        targetPeer = null;
        for (Uri u : uris) {
            final String name = displayName(u);
            io.execute(() -> {
                File local = Utils.uniqueFile(Utils.shareDir(this), name);
                try {
                    long size = 0;
                    try (InputStream in = getContentResolver().openInputStream(u);
                         OutputStream out = new FileOutputStream(local)) {
                        byte[] buf = new byte[65536];
                        int n;
                        while ((n = in.read(buf)) > 0) { out.write(buf, 0, n); size += n; }
                    }
                    fileSig = "";
                    ui.post(() -> refreshFiles());
                    if (p != null) {
                        boolean ok = postToPeer(p, local);
                        ui.post(() -> toast(ok ? "已发给 " + p.name : "发送给 " + p.name + " 失败"));
                    } else {
                        final long totalSize = size;
                        ui.post(() -> toast("已加入共享：" + local.getName() + " (" + Utils.formatSize(totalSize) + ")"));
                    }
                } catch (Exception e) {
                    local.delete();
                    ui.post(() -> toast("读取文件失败：" + e.getMessage()));
                }
            });
        }
    }

    private String displayName(Uri uri) {
        String name = null;
        try (Cursor c = getContentResolver().query(uri, null, null, null, null)) {
            if (c != null && c.moveToFirst()) {
                int i = c.getColumnIndex(OpenableColumns.DISPLAY_NAME);
                if (i >= 0) name = c.getString(i);
            }
        } catch (Exception ignored) {}
        if (name == null) {
            String seg = uri.getLastPathSegment();
            if (seg != null) {
                int colon = seg.lastIndexOf(':');
                name = colon >= 0 && colon < seg.length() - 1 ? seg.substring(colon + 1) : seg;
            }
        }
        return Utils.safeName(name == null ? "file-" + System.currentTimeMillis() : name);
    }

    private static String enc(String s) {
        StringBuilder b = new StringBuilder();
        for (byte v : s.getBytes(java.nio.charset.StandardCharsets.UTF_8)) {
            int c = v & 0xff;
            if ((c >= 'a' && c <= 'z') || (c >= 'A' && c <= 'Z') || (c >= '0' && c <= '9')
                    || c == '-' || c == '_' || c == '.' || c == '~') b.append((char) c);
            else b.append('%').append(String.format(java.util.Locale.US, "%02X", c));
        }
        return b.toString();
    }

    private boolean postToPeer(Discovery.Peer p, File f) {
        HttpURLConnection c = null;
        try {
            String url = "http://" + p.ip + ":" + p.port + "/upload?name=" + enc(f.getName());
            c = (HttpURLConnection) new URL(url).openConnection();
            c.setRequestMethod("POST");
            c.setDoOutput(true);
            c.setFixedLengthStreamingMode(f.length());
            c.setConnectTimeout(8000);
            c.setReadTimeout(60000);
            try (OutputStream out = c.getOutputStream();
                 InputStream in = new java.io.FileInputStream(f)) {
                byte[] buf = new byte[65536];
                int n;
                while ((n = in.read(buf)) > 0) out.write(buf, 0, n);
            }
            return c.getResponseCode() == 200;
        } catch (Exception e) {
            return false;
        } finally {
            if (c != null) c.disconnect();
        }
    }

    private void toast(String s) {
        ui.post(() -> Toast.makeText(this, s, Toast.LENGTH_SHORT).show());
    }
}
