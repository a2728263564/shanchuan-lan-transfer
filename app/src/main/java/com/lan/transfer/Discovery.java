package com.lan.transfer;

import android.content.Context;

import java.net.DatagramPacket;
import java.net.DatagramSocket;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** 同一 Wi-Fi 下 UDP 广播自动发现设备，无需服务器、无需连接码 */
final class Discovery {
    static final int UDP_PORT = 9876;
    private static final String TAG = "LANSHARE";
    private static final long TTL = 8000L;

    static final class Peer {
        final String id;
        final String name;
        final String ip;
        final int port;
        long seen;

        Peer(String id, String name, String ip, int port, long seen) {
            this.id = id;
            this.name = name;
            this.ip = ip;
            this.port = port;
            this.seen = seen;
        }
    }

    interface Listener {
        void onPeers();
    }

    private final Context ctx;
    private final int port;
    private final Listener listener;
    private final Map<String, Peer> peers = new LinkedHashMap<>();
    private volatile boolean running;
    private DatagramSocket socket;

    Discovery(Context ctx, int port, Listener listener) {
        this.ctx = ctx;
        this.port = port;
        this.listener = listener;
    }

    void start() {
        if (running) return;
        try {
            socket = new DatagramSocket(null);
            socket.setReuseAddress(true);
            socket.bind(new InetSocketAddress(UDP_PORT));
            socket.setBroadcast(true);
            running = true;
            new Thread(this::recvLoop, "lan-disc-recv").start();
            new Thread(this::sendLoop, "lan-disc-send").start();
        } catch (Exception ignored) {
            running = false;
        }
    }

    void stop() {
        running = false;
        if (socket != null) socket.close();
        synchronized (peers) { peers.clear(); }
    }

    List<Peer> peers() {
        synchronized (peers) {
            prune();
            return new ArrayList<>(peers.values());
        }
    }

    private void prune() {
        long now = System.currentTimeMillis();
        Iterator<Map.Entry<String, Peer>> it = peers.entrySet().iterator();
        while (it.hasNext()) {
            if (now - it.next().getValue().seen > TTL) it.remove();
        }
    }

    private void sendLoop() {
        while (running) {
            try {
                String ip = Utils.localIp(ctx);
                String msg = TAG + "|" + Utils.deviceName() + "|" + ip + "|" + port;
                byte[] data = msg.getBytes(StandardCharsets.UTF_8);
                DatagramPacket p1 = new DatagramPacket(data, data.length,
                        InetAddress.getByName("255.255.255.255"), UDP_PORT);
                socket.send(p1);
                String bc = Utils.broadcastFor(ip);
                if (!bc.equals("255.255.255.255")) {
                    DatagramPacket p2 = new DatagramPacket(data, data.length,
                            InetAddress.getByName(bc), UDP_PORT);
                    socket.send(p2);
                }
                prune();
            } catch (Exception ignored) {}
            try { Thread.sleep(2000); } catch (InterruptedException e) { break; }
        }
    }

    private void recvLoop() {
        byte[] buf = new byte[2048];
        while (running) {
            try {
                DatagramPacket p = new DatagramPacket(buf, buf.length);
                socket.receive(p);
                String msg = new String(p.getData(), p.getOffset(), p.getLength(), StandardCharsets.UTF_8);
                String[] f = msg.split("\\|", -1);
                if (f.length < 4 || !TAG.equals(f[0])) continue;
                String name = f[1], ip = f[2];
                int peerPort = Integer.parseInt(f[3]);
                if (ip.equals(Utils.localIp(ctx)) && peerPort == port) continue;
                String id = ip + ":" + peerPort;
                synchronized (peers) {
                    Peer old = peers.get(id);
                    if (old != null) old.seen = System.currentTimeMillis();
                    else peers.put(id, new Peer(id, name, ip, peerPort, System.currentTimeMillis()));
                }
                if (listener != null) listener.onPeers();
            } catch (Exception ignored) {
                if (!running) break;
            }
        }
    }
}
