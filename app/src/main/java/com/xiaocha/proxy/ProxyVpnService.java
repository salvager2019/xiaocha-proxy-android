package com.xiaocha.proxy;

import android.app.*;
import android.content.Intent;
import android.net.VpnService;
import android.os.*;
import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;

/**
 * TUN 转发链：VpnService -> hev-socks5-tunnel(tun2socks) -> Mihomo mixed-port 7890。
 * 本应用自身排除在 VPN 外，Mihomo 子进程同 UID，出口流量不回环进 TUN。
 */
public class ProxyVpnService extends VpnService {
    public static volatile boolean running = false;
    public static volatile String status = "未连接";
    private ParcelFileDescriptor tun;
    private java.lang.Process core;

    @Override public int onStartCommand(Intent intent, int flags, int startId) {
        if (intent != null && "STOP".equals(intent.getAction())) { stopAll(); return START_NOT_STICKY; }
        new Thread(this::startAll).start();
        return START_STICKY;
    }

    private void startAll() {
        try {
            status = "正在启动内核…";
            Store store = new Store(this);
            boolean global = store.prefs().getBoolean("globalMode", true);
            File dir = getFilesDir();
            File cfg = new File(dir, "config.yaml");
            write(cfg, store.buildConfig(global));

            String coreBin = getApplicationInfo().nativeLibraryDir + "/libmihomo.so";
            core = new ProcessBuilder(coreBin, "-d", dir.getAbsolutePath(), "-f", cfg.getAbsolutePath())
                    .redirectErrorStream(true).start();
            drain(core);
            if (!waitController(15000)) throw new Exception("内核启动超时，检查订阅格式");
            selectNode(store.selected());

            Builder b = new Builder();
            b.setSession("小茶代理").setMtu(1500)
             .addAddress("198.18.0.1", 30)
             .addRoute("0.0.0.0", 0)
             .addDnsServer("8.8.8.8")
             .addDisallowedApplication(getPackageName());
            tun = b.establish();
            if (tun == null) throw new Exception("VPN 建立失败");

            File hevCfg = new File(dir, "hev.yaml");
            write(hevCfg, "tunnel:\n  mtu: 1500\n  ipv4: 198.18.0.1\nsocks5:\n  port: 7890\n  address: 127.0.0.1\n  udp: 'udp'\nmisc:\n  log-level: warn\n");
            boolean ok = hev.htproxy.TProxyService.TProxyStartService(hevCfg.getAbsolutePath(), tun.getFd());
            if (!ok) throw new Exception("tun2socks 启动失败");

            running = true; status = "已连接";
            startForeground(1, notification());
        } catch (Exception e) {
            status = "连接失败：" + e.getMessage();
            stopAll();
        }
    }

    private void stopAll() {
        running = false;
        try { hev.htproxy.TProxyService.TProxyStopService(); } catch (Throwable ignored) {}
        try { if (tun != null) tun.close(); } catch (Exception ignored) {}
        tun = null;
        if (core != null) { core.destroy(); core = null; }
        stopForeground(true);
        if (!status.startsWith("连接失败")) status = "未连接";
        stopSelf();
    }

    @Override public void onRevoke() { stopAll(); }

    private boolean waitController(long ms) {
        long end = System.currentTimeMillis() + ms;
        while (System.currentTimeMillis() < end) {
            try {
                HttpURLConnection c = (HttpURLConnection) new URL("http://127.0.0.1:9090/version").openConnection();
                c.setConnectTimeout(1000); c.setReadTimeout(1000);
                if (c.getResponseCode() == 200) return true;
            } catch (Exception ignored) {}
            try { Thread.sleep(300); } catch (InterruptedException ignored) {}
        }
        return false;
    }


    /** 测速用：未连接时临时拉起内核（不建 VPN），测完由调用方销毁；已连接返回 null */
    public static java.lang.Process startCoreForTest(android.content.Context ctx) {
        try {
            HttpURLConnection c = (HttpURLConnection) new URL("http://127.0.0.1:9090/version").openConnection();
            c.setConnectTimeout(800); c.setReadTimeout(800);
            if (c.getResponseCode() == 200) return null;
        } catch (Exception ignored) {}
        try {
            Store store = new Store(ctx);
            File dir = ctx.getFilesDir();
            File cfg = new File(dir, "config.yaml");
            try (FileOutputStream o = new FileOutputStream(cfg)) {
                o.write(store.buildConfig(true).getBytes(StandardCharsets.UTF_8));
            }
            String coreBin = ctx.getApplicationInfo().nativeLibraryDir + "/libmihomo.so";
            java.lang.Process proc = new ProcessBuilder(coreBin, "-d", dir.getAbsolutePath(), "-f", cfg.getAbsolutePath())
                    .redirectErrorStream(true).start();
            new Thread(() -> { try { proc.getInputStream().transferTo(java.io.OutputStream.nullOutputStream()); } catch (Exception ignored) {} }).start();
            long end = System.currentTimeMillis() + 10000;
            while (System.currentTimeMillis() < end) {
                try {
                    HttpURLConnection c = (HttpURLConnection) new URL("http://127.0.0.1:9090/version").openConnection();
                    c.setConnectTimeout(800); c.setReadTimeout(800);
                    if (c.getResponseCode() == 200) return proc;
                } catch (Exception ignored) {}
                Thread.sleep(300);
            }
            proc.destroy();
        } catch (Exception ignored) {}
        return null;
    }

    /** 通过外部控制器切换当前节点（组名小茶选择；完整订阅则尝试常见组名） */
    public static void selectNode(String name) {
        if (name == null || name.isEmpty()) return;
        for (String group : new String[]{"小茶选择", "GLOBAL", "Proxy", "节点选择", "🚀 节点选择"}) {
            try {
                HttpURLConnection c = (HttpURLConnection) new URL(
                        "http://127.0.0.1:9090/proxies/" + URLEncoder.encode(group, "UTF-8")).openConnection();
                c.setRequestMethod("PUT"); c.setDoOutput(true);
                c.setRequestProperty("Content-Type", "application/json");
                c.getOutputStream().write(("{\"name\":\"" + name.replace("\"", "\\\"") + "\"}")
                        .getBytes(StandardCharsets.UTF_8));
                if (c.getResponseCode() < 300) return;
            } catch (Exception ignored) {}
        }
    }

    private void drain(java.lang.Process p) {
        new Thread(() -> {
            try (BufferedReader r = new BufferedReader(new InputStreamReader(p.getInputStream()))) {
                String line; File log = new File(getFilesDir(), "core.log");
                try (FileWriter w = new FileWriter(log, false)) {
                    while ((line = r.readLine()) != null) { w.write(line + "\n"); w.flush(); }
                }
            } catch (Exception ignored) {}
        }).start();
    }
    private void write(File f, String s) throws Exception {
        try (FileOutputStream o = new FileOutputStream(f)) { o.write(s.getBytes(StandardCharsets.UTF_8)); }
    }
    private Notification notification() {
        String ch = "vpn";
        NotificationManager nm = (NotificationManager) getSystemService(NOTIFICATION_SERVICE);
        if (Build.VERSION.SDK_INT >= 26)
            nm.createNotificationChannel(new NotificationChannel(ch, "代理连接", NotificationManager.IMPORTANCE_LOW));
        Notification.Builder nb = Build.VERSION.SDK_INT >= 26
                ? new Notification.Builder(this, ch) : new Notification.Builder(this);
        return nb.setContentTitle("小茶代理已连接").setContentText("点按返回应用")
                .setSmallIcon(android.R.drawable.ic_lock_lock).build();
    }
}
