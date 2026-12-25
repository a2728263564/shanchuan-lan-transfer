package com.lan.transfer;

import android.content.Context;

import java.io.BufferedInputStream;
import java.io.BufferedOutputStream;
import java.io.ByteArrayOutputStream;
import java.io.EOFException;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.io.RandomAccessFile;
import java.net.InetSocketAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/** 内置 HTTP 服务：同一 Wi-Fi 的浏览器或另一台手机可直接上传/下载文件 */
final class LanServer {
    interface Listener {
        void onLog(String line);
        void onFileReceived(String name, long size);
    }

    private final Context ctx;
    private final File root;
    private final int port;
    private final Listener listener;
    private final Set<Socket> clients = ConcurrentHashMap.newKeySet();
    private ServerSocket server;
    private volatile boolean running;

    LanServer(Context ctx, File root, int port, Listener listener) {
        this.ctx = ctx;
        this.root = root;
        this.port = port;
        this.listener = listener;
    }

    boolean isRunning() { return running; }
    int getPort() { return port; }

    void start() {
        if (running) return;
        try {
            server = new ServerSocket();
            server.setReuseAddress(true);
            server.bind(new InetSocketAddress("0.0.0.0", port), 64);
            running = true;
            new Thread(this::acceptLoop, "lan-accept").start();
            log("服务已启动，端口 " + port);
        } catch (IOException e) {
            log("启动失败: " + e.getMessage());
        }
    }

    void stop() {
        running = false;
        if (server != null) {
            try { server.close(); } catch (IOException ignored) {}
        }
        for (Socket s : clients) {
            try { s.close(); } catch (IOException ignored) {}
        }
        clients.clear();
        log("服务已停止");
    }

    private void log(String s) {
        if (listener != null) listener.onLog(s);
    }

    private void acceptLoop() {
        while (running) {
            try {
                Socket s = server.accept();
                s.setSoTimeout(30000);
                clients.add(s);
                new Thread(() -> handle(s), "lan-conn").start();
            } catch (IOException e) {
                if (running) log("accept: " + e.getMessage());
            }
        }
    }

    private static String readLine(InputStream in) throws IOException {
        ByteArrayOutputStream b = new ByteArrayOutputStream();
        int c;
        while ((c = in.read()) != -1) {
            if (c == '\n') break;
            if (c != '\r' && b.size() < 8192) b.write(c);
        }
        return c == -1 && b.size() == 0 ? null
                : new String(b.toByteArray(), StandardCharsets.ISO_8859_1);
    }

    private static String decode(String s) {
        try {
            return URLDecoder.decode(s.replace("+", "%2B"), "UTF-8");
        } catch (Exception e) {
            return s;
        }
    }

    private static String encode(String s) {
        StringBuilder b = new StringBuilder();
        byte[] bytes = s.getBytes(StandardCharsets.UTF_8);
        for (byte v : bytes) {
            int c = v & 0xff;
            if ((c >= 'a' && c <= 'z') || (c >= 'A' && c <= 'Z') || (c >= '0' && c <= '9')
                    || c == '-' || c == '_' || c == '.' || c == '~') {
                b.append((char) c);
            } else {
                b.append('%').append(String.format(Locale.US, "%02X", c));
            }
        }
        return b.toString();
    }

    private static void head(OutputStream out, int code, String reason, String ctype,
                             long length, Map<String, String> extra) throws IOException {
        StringBuilder sb = new StringBuilder();
        sb.append("HTTP/1.1 ").append(code).append(' ').append(reason).append("\r\n");
        sb.append("Content-Type: ").append(ctype).append("\r\n");
        if (length >= 0) sb.append("Content-Length: ").append(length).append("\r\n");
        sb.append("Access-Control-Allow-Origin: *\r\n");
        sb.append("Access-Control-Allow-Methods: GET, POST, OPTIONS, HEAD\r\n");
        sb.append("Access-Control-Allow-Headers: Content-Type, X-File-Name\r\n");
        sb.append("Access-Control-Expose-Headers: Content-Disposition, Content-Length\r\n");
        sb.append("Cache-Control: no-store\r\n");
        sb.append("Connection: close\r\n");
        if (extra != null) {
            for (Map.Entry<String, String> e : extra.entrySet()) {
                sb.append(e.getKey()).append(": ").append(e.getValue()).append("\r\n");
            }
        }
        sb.append("\r\n");
        out.write(sb.toString().getBytes(StandardCharsets.ISO_8859_1));
    }

    private static void text(OutputStream out, int code, String reason, String msg) throws IOException {
        byte[] b = msg.getBytes(StandardCharsets.UTF_8);
        head(out, code, reason, "text/plain; charset=utf-8", b.length, null);
        out.write(b);
    }

    private static void json(OutputStream out, String msg) throws IOException {
        byte[] b = msg.getBytes(StandardCharsets.UTF_8);
        head(out, 200, "OK", "application/json; charset=utf-8", b.length, null);
        out.write(b);
    }

    private void handle(Socket s) {
        try (Socket sock = s;
             InputStream in = new BufferedInputStream(sock.getInputStream());
             OutputStream out = new BufferedOutputStream(sock.getOutputStream())) {
            String line = readLine(in);
            if (line == null || line.isEmpty()) return;
            String[] parts = line.split(" ");
            if (parts.length < 2) return;
            String method = parts[0].toUpperCase(Locale.US);
            String target = parts[1];
            Map<String, String> headers = new HashMap<>();
            while (true) {
                String h = readLine(in);
                if (h == null || h.isEmpty()) break;
                int c = h.indexOf(':');
                if (c > 0) headers.put(h.substring(0, c).trim().toLowerCase(Locale.US), h.substring(c + 1).trim());
            }
            int q = target.indexOf('?');
            String path = q >= 0 ? target.substring(0, q) : target;
            Map<String, String> query = new HashMap<>();
            if (q >= 0) {
                for (String kv : target.substring(q + 1).split("&")) {
                    int eq = kv.indexOf('=');
                    if (eq > 0) query.put(decode(kv.substring(0, eq)), decode(kv.substring(eq + 1)));
                }
            }
            if ("OPTIONS".equals(method)) {
                head(out, 204, "No Content", "text/plain", 0, null);
                return;
            }
            if ("GET".equals(method) || "HEAD".equals(method)) {
                if (path.equals("/") || path.equals("/index.html")) {
                    byte[] b = readAsset("web.html");
                    head(out, 200, "OK", "text/html; charset=utf-8", b.length, null);
                    if ("GET".equals(method)) out.write(b);
                } else if (path.equals("/api/files")) {
                    if ("GET".equals(method)) json(out, listJson());
                    else head(out, 200, "OK", "application/json; charset=utf-8", -1, null);
                } else if (path.equals("/download")) {
                    download(out, method, headers, query.get("name"));
                } else {
                    text(out, 404, "Not Found", "Not found");
                }
            } else if ("POST".equals(method)) {
                if (path.equals("/delete")) {
                    delete(out, query.get("name"));
                } else {
                    upload(in, out, headers, query.get("name"));
                }
            } else {
                text(out, 405, "Method Not Allowed", "Method not allowed");
            }
            out.flush();
        } catch (Exception e) {
            // 连接中断属正常情况
        } finally {
            clients.remove(s);
        }
    }

    private byte[] readAsset(String name) throws IOException {
        ByteArrayOutputStream b = new ByteArrayOutputStream();
        try (InputStream in = ctx.getAssets().open(name)) {
            byte[] buf = new byte[8192];
            int n;
            while ((n = in.read(buf)) > 0) b.write(buf, 0, n);
        }
        return b.toByteArray();
    }

    private String listJson() throws IOException {
        File[] all = root.listFiles();
        File[] files = all == null ? new File[0] : all;
        Arrays.sort(files, Comparator.comparingLong(File::lastModified).reversed());
        StringBuilder js = new StringBuilder("[");
        boolean first = true;
        for (File f : files) {
            if (!f.isFile() || f.getName().startsWith(".part-")) continue;
            if (!first) js.append(',');
            first = false;
            js.append("{\"name\":\"").append(Utils.jsonEscape(f.getName())).append('"')
              .append(",\"size\":").append(f.length())
              .append(",\"mtime\":").append(f.lastModified())
              .append(",\"time\":\"").append(Utils.time(f.lastModified())).append('"')
              .append(",\"url\":\"/download?name=").append(encode(f.getName())).append("\"}");
        }
        js.append(']');
        return js.toString();
    }

    private void download(OutputStream out, String method, Map<String, String> headers, String rawName)
            throws IOException {
        String name = Utils.safeName(decode(rawName == null ? "" : rawName));
        File f = new File(root, name);
        if (!f.isFile() || !f.getCanonicalPath().startsWith(root.getCanonicalPath() + File.separator)) {
            text(out, 404, "Not Found", "Not found");
            return;
        }
        long size = f.length();
        long start = 0, end = size - 1;
        int code = 200;
        String range = headers.get("range");
        if (range != null && range.startsWith("bytes=")) {
            String spec = range.substring(6).split(",")[0].trim();
            int dash = spec.indexOf('-');
            try {
                if (dash > 0) start = Long.parseLong(spec.substring(0, dash));
                if (dash >= 0 && dash < spec.length() - 1) end = Long.parseLong(spec.substring(dash + 1));
                else end = size - 1;
                if (start >= size || end < start) {
                    head(out, 416, "Range Not Satisfiable", "text/plain", 0, null);
                    return;
                }
                end = Math.min(end, size - 1);
                code = 206;
            } catch (NumberFormatException ignored) {
                start = 0;
                end = size - 1;
            }
        }
        Map<String, String> extra = new HashMap<>();
        extra.put("Content-Disposition", "attachment; filename*=UTF-8''" + encode(f.getName()));
        extra.put("Accept-Ranges", "bytes");
        if (code == 206) extra.put("Content-Range", "bytes " + start + "-" + end + "/" + size);
        head(out, code, code == 206 ? "Partial Content" : "OK",
                Utils.mime(f.getName()), end - start + 1, extra);
        if ("HEAD".equals(method)) return;
        try (RandomAccessFile raf = new RandomAccessFile(f, "r")) {
            raf.seek(start);
            byte[] buf = new byte[65536];
            long left = end - start + 1;
            while (left > 0) {
                int n = raf.read(buf, 0, (int) Math.min(buf.length, left));
                if (n < 0) break;
                out.write(buf, 0, n);
                left -= n;
            }
        }
    }

    private long readChunked(InputStream in, OutputStream fileOut) throws IOException {
        long total = 0;
        byte[] buf = new byte[65536];
        while (true) {
            String sz = readLine(in);
            if (sz == null) break;
            int semi = sz.indexOf(';');
            long len = Long.parseLong((semi >= 0 ? sz.substring(0, semi) : sz).trim(), 16);
            if (len == 0) {
                readLine(in);
                break;
            }
            long left = len;
            while (left > 0) {
                int n = in.read(buf, 0, (int) Math.min(buf.length, left));
                if (n < 0) throw new EOFException("chunked truncated");
                fileOut.write(buf, 0, n);
                left -= n;
                total += n;
            }
            readLine(in);
        }
        return total;
    }

    private void upload(InputStream in, OutputStream out, Map<String, String> headers, String qName)
            throws IOException {
        String raw = qName != null ? qName : headers.get("x-file-name");
        if (raw == null || raw.isEmpty()) raw = "file-" + System.currentTimeMillis();
        String name = Utils.safeName(decode(raw));
        File tmp = new File(root, ".part-" + System.nanoTime());
        long total = 0;
        try {
            try (FileOutputStream fo = new FileOutputStream(tmp)) {
                String te = headers.get("transfer-encoding");
                String cl = headers.get("content-length");
                if (te != null && te.toLowerCase(Locale.US).contains("chunked")) {
                    total = readChunked(in, fo);
                } else if (cl != null) {
                    long left = Long.parseLong(cl.trim());
                    byte[] buf = new byte[65536];
                    while (left > 0) {
                        int n = in.read(buf, 0, (int) Math.min(buf.length, left));
                        if (n < 0) throw new EOFException("body truncated");
                        fo.write(buf, 0, n);
                        left -= n;
                        total += n;
                    }
                } else {
                    throw new IOException("missing Content-Length");
                }
            }
            File target = Utils.uniqueFile(root, name);
            if (!tmp.renameTo(target)) {
                throw new IOException("rename failed");
            }
            String finalName = target.getName();
            log("收到 " + finalName + " (" + Utils.formatSize(total) + ")");
            if (listener != null) listener.onFileReceived(finalName, total);
            json(out, "{\"ok\":true,\"name\":\"" + Utils.jsonEscape(finalName)
                    + "\",\"size\":" + total + "}");
        } finally {
            if (tmp.exists()) tmp.delete();
        }
    }

    private void delete(OutputStream out, String rawName) throws IOException {
        String name = Utils.safeName(decode(rawName == null ? "" : rawName));
        File f = new File(root, name);
        if (!f.isFile() || !f.getCanonicalPath().startsWith(root.getCanonicalPath() + File.separator)) {
            text(out, 404, "Not Found", "Not found");
            return;
        }
        if (!f.delete()) {
            text(out, 500, "Internal Server Error", "delete failed");
            return;
        }
        log("删除 " + name);
        json(out, "{\"ok\":true,\"name\":\"" + Utils.jsonEscape(name) + "\"}");
    }
}
