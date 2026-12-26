package com.xiaocha.proxy;

import android.app.Activity;
import android.content.*;
import android.graphics.*;
import android.graphics.drawable.GradientDrawable;
import android.net.VpnService;
import android.os.*;
import android.view.*;
import android.widget.*;
import java.net.*;
import java.util.*;

/** 简约风四页：首页大按钮 / 节点列表测速 / 订阅导入 / 设置（深浅切换）。 */
public class MainActivity extends Activity {
    private Store store;
    private boolean dark;
    private int tab = 0;
    private FrameLayout content;
    private LinearLayout tabBar;
    private TextView statusTv, nodeTv, trafficTv, delayTv;
    private Button connectBtn;
    private final Handler ui = new Handler(Looper.getMainLooper());
    private Runnable ticker;

    // 主题色
    private int bg() { return dark ? 0xFF101418 : 0xFFF4F6F8; }
    private int card() { return dark ? 0xFF1B2129 : 0xFFFFFFFF; }
    private int text() { return dark ? 0xFFF2F5F7 : 0xFF17202A; }
    private int sub() { return dark ? 0xFF9AA7B4 : 0xFF6B7785; }
    private int accent() { return 0xFF0D9488; }
    private int dp(int v) { return (int) (v * getResources().getDisplayMetrics().density); }

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        store = new Store(this);
        dark = store.prefs().getBoolean("dark", false);
        buildRoot();
        showTab(0);
        ticker = new Runnable() {
            public void run() { refreshHome(); ui.postDelayed(this, 1000); }
        };
        ui.post(ticker);
    }
    @Override protected void onDestroy() { ui.removeCallbacks(ticker); super.onDestroy(); }

    private void buildRoot() {
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(bg());
        TextView title = new TextView(this);
        title.setText("小茶代理");
        title.setTextSize(22); title.setTypeface(Typeface.DEFAULT_BOLD);
        title.setTextColor(text()); title.setPadding(dp(20), dp(18), dp(20), dp(6));
        root.addView(title);
        content = new FrameLayout(this);
        root.addView(content, new LinearLayout.LayoutParams(-1, 0, 1));
        tabBar = new LinearLayout(this);
        tabBar.setOrientation(LinearLayout.HORIZONTAL);
        tabBar.setBackgroundColor(card());
        String[] names = {"首页", "节点", "订阅", "设置"};
        for (int i = 0; i < names.length; i++) {
            final int idx = i;
            Button btn = new Button(this);
            btn.setText(names[i]); btn.setTextSize(15);
            btn.setBackgroundColor(Color.TRANSPARENT);
            btn.setTextColor(i == tab ? accent() : sub());
            btn.setOnClickListener(v -> showTab(idx));
            tabBar.addView(btn, new LinearLayout.LayoutParams(0, dp(56), 1));
        }
        root.addView(tabBar);
        setContentView(root);
    }

    private void showTab(int idx) {
        tab = idx;
        for (int i = 0; i < tabBar.getChildCount(); i++)
            ((Button) tabBar.getChildAt(i)).setTextColor(i == idx ? accent() : sub());
        content.removeAllViews();
        if (idx == 0) content.addView(homePage());
        else if (idx == 1) content.addView(nodesPage());
        else if (idx == 2) content.addView(subPage());
        else content.addView(settingsPage());
    }

    private ScrollView scroll(View v) {
        ScrollView s = new ScrollView(this); s.addView(v); return s;
    }
    private LinearLayout col() {
        LinearLayout l = new LinearLayout(this);
        l.setOrientation(LinearLayout.VERTICAL); l.setPadding(dp(20), dp(12), dp(20), dp(20));
        return l;
    }
    private TextView tv(String s, int size, int color) {
        TextView t = new TextView(this); t.setText(s); t.setTextSize(size); t.setTextColor(color);
        return t;
    }
    private GradientDrawable round(int color, int radius) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(color); g.setCornerRadius(dp(radius)); return g;
    }

    // ---------- 首页 ----------
    private View homePage() {
        LinearLayout l = col(); l.setGravity(Gravity.CENTER_HORIZONTAL);
        statusTv = tv("", 15, sub()); statusTv.setGravity(Gravity.CENTER);
        l.addView(statusTv);
        connectBtn = new Button(this);
        int size = dp(168);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(size, size);
        lp.topMargin = dp(28); lp.bottomMargin = dp(28);
        connectBtn.setLayoutParams(lp);
        connectBtn.setTextSize(20); connectBtn.setTextColor(Color.WHITE);
        connectBtn.setOnClickListener(v -> toggleConnect());
        l.addView(connectBtn);
        nodeTv = tv("", 16, text()); nodeTv.setGravity(Gravity.CENTER); l.addView(nodeTv);
        delayTv = tv("", 14, sub()); delayTv.setGravity(Gravity.CENTER); l.addView(delayTv);
        trafficTv = tv("", 14, sub()); trafficTv.setGravity(Gravity.CENTER);
        trafficTv.setPadding(0, dp(16), 0, 0); l.addView(trafficTv);
        refreshHome();
        return scroll(l);
    }
    private void refreshHome() {
        if (tab != 0 || connectBtn == null) return;
        boolean on = ProxyVpnService.running;
        statusTv.setText(ProxyVpnService.status);
        connectBtn.setText(on ? "断开" : "连接");
        GradientDrawable g = new GradientDrawable();
        g.setShape(GradientDrawable.OVAL);
        g.setColor(on ? 0xFFDC2626 : accent());
        connectBtn.setBackground(g);
        nodeTv.setText("当前节点：" + store.selected());
        Store.Node cur = null;
        for (Store.Node n : store.nodes) if (n.name.equals(store.selected())) cur = n;
        delayTv.setText(cur != null && cur.delay >= 0 ? "延迟 " + cur.delay + " ms" : "延迟 --（节点页可测速）");
        if (on) {
            try {
                long[] s = hev.htproxy.TProxyService.TProxyGetStats();
                trafficTv.setText("↑ " + fmtBytes(s[3]) + "   ↓ " + fmtBytes(s[1]));
            } catch (Throwable e) { trafficTv.setText(""); }
        } else trafficTv.setText("内核 Mihomo v1.19.36 · Naive / 数独v2 已支持");
    }
    private String fmtBytes(long b) {
        if (b < 1024) return b + " B";
        if (b < 1024 * 1024) return String.format(Locale.US, "%.1f KB", b / 1024.0);
        if (b < 1024L * 1024 * 1024) return String.format(Locale.US, "%.1f MB", b / 1048576.0);
        return String.format(Locale.US, "%.2f GB", b / 1073741824.0);
    }
    private void toggleConnect() {
        if (ProxyVpnService.running) {
            Intent i = new Intent(this, ProxyVpnService.class); i.setAction("STOP");
            startService(i);
            ProxyVpnService.status = "未连接";
            ui.postDelayed(this::refreshHome, 600);
            return;
        }
        Intent prep = VpnService.prepare(this);
        if (prep != null) startActivityForResult(prep, 1);
        else startVpn();
    }
    @Override protected void onActivityResult(int req, int res, Intent data) {
        if (req == 1 && res == RESULT_OK) startVpn();
        else if (req == 1) toast("需要允许 VPN 权限才能连接");
    }
    private void startVpn() {
        ProxyVpnService.status = "正在连接…"; refreshHome();
        Intent i = new Intent(this, ProxyVpnService.class);
        if (Build.VERSION.SDK_INT >= 26) startForegroundService(i); else startService(i);
    }

    // ---------- 节点页 ----------
    private View nodesPage() {
        LinearLayout l = col();
        LinearLayout head = new LinearLayout(this);
        head.setOrientation(LinearLayout.HORIZONTAL); head.setGravity(Gravity.CENTER_VERTICAL);
        TextView h = tv("节点（" + store.nodes.size() + "）", 17, text());
        h.setTypeface(Typeface.DEFAULT_BOLD);
        head.addView(h, new LinearLayout.LayoutParams(0, -2, 1));
        Button test = new Button(this); test.setText("全部测速");
        test.setTextColor(Color.WHITE); test.setBackground(round(accent(), 10));
        head.addView(test);
        l.addView(head);
        LinearLayout list = new LinearLayout(this); list.setOrientation(LinearLayout.VERTICAL);
        l.addView(list);
        Runnable render = () -> {
            list.removeAllViews();
            for (Store.Node n : store.nodes) {
                LinearLayout row = new LinearLayout(this);
                row.setOrientation(LinearLayout.HORIZONTAL); row.setGravity(Gravity.CENTER_VERTICAL);
                row.setBackground(round(card(), 12));
                row.setPadding(dp(14), dp(12), dp(14), dp(12));
                LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(-1, -2);
                rlp.topMargin = dp(10); row.setLayoutParams(rlp);
                LinearLayout texts = new LinearLayout(this); texts.setOrientation(LinearLayout.VERTICAL);
                TextView name = tv((n.name.equals(store.selected()) ? "● " : "") + n.name, 15, text());
                TextView meta = tv(n.type + (n.server.equals("-") ? "" : " · " + n.server + ":" + n.port), 12, sub());
                texts.addView(name); texts.addView(meta);
                row.addView(texts, new LinearLayout.LayoutParams(0, -2, 1));
                String d = n.delay == -2 ? "--" : n.delay == -3 ? "UDP·连接验证" : n.delay < 0 ? "超时" : n.delay + " ms";
                int dc = n.delay < 0 ? sub() : n.delay < 300 ? accent() : n.delay < 800 ? 0xFFF59E0B : 0xFFDC2626;
                row.addView(tv(d, 14, dc));
                row.setOnClickListener(v -> {
                    store.setSelected(n.name);
                    new Thread(() -> ProxyVpnService.selectNode(n.name)).start();
                    toast("已选：" + n.name);
                    showTab(1);
                });
                list.addView(row);
            }
        };
        render.run();
        test.setOnClickListener(v -> {
            test.setText("测速中…"); test.setEnabled(false);
            new Thread(() -> {
                java.lang.Process tmp = ProxyVpnService.startCoreForTest(this);
                for (Store.Node n : store.nodes) n.delay = nodeDelay(n);
                if (tmp != null) tmp.destroy();
                ui.post(() -> { test.setText("全部测速"); test.setEnabled(true); render.run(); });
            }).start();
        });
        return scroll(l);
    }
    private int nodeDelay(Store.Node n) {
        // 优先用内核控制器真测速（UDP 协议 Hy2/TUIC 也准，需已连接）
        try {
            String u = "http://127.0.0.1:9090/proxies/" + java.net.URLEncoder.encode(n.name, "UTF-8")
                + "/delay?url=" + java.net.URLEncoder.encode("https://www.gstatic.com/generate_204", "UTF-8") + "&timeout=5000";
            java.net.HttpURLConnection c = (java.net.HttpURLConnection) new java.net.URL(u).openConnection();
            c.setConnectTimeout(6000); c.setReadTimeout(6000);
            if (c.getResponseCode() == 200) {
                String body = new String(c.getInputStream().readAllBytes(), "UTF-8");
                java.util.regex.Matcher m = java.util.regex.Pattern.compile("\"delay\"\\s*:\\s*(\\d+)").matcher(body);
                if (m.find()) return Integer.parseInt(m.group(1));
            }
            c.disconnect();
        } catch (Exception ignored) {}
        // 未连接时 TCP 计时；UDP 协议 TCP 测不准，标 -3 提示连接验证
        if (n.type.equals("hysteria2") || n.type.equals("tuic")) return -3;
        if (n.port <= 0 || n.server.equals("-")) return -1;
        long t0 = System.currentTimeMillis();
        try (Socket s = new Socket()) {
            s.connect(new InetSocketAddress(n.server, n.port), 3000);
            return (int) (System.currentTimeMillis() - t0);
        } catch (Exception e) { return -1; }
    }

    // ---------- 订阅页 ----------
    private View subPage() {
        LinearLayout l = col();
        l.addView(tv("导入订阅", 17, text()));
        TextView hint = tv("粘贴订阅链接（Clash/Mihomo 格式）、整段 Clash YAML，或分享链接（vmess/vless/trojan/ss/hysteria2/tuic，每行一条）。订阅只存本机。", 13, sub());
        hint.setPadding(0, dp(8), 0, dp(12)); l.addView(hint);
        EditText input = new EditText(this);
        input.setHint("https://… 或粘贴配置");
        input.setMinLines(5); input.setGravity(Gravity.TOP);
        input.setTextColor(text()); input.setHintTextColor(sub());
        input.setBackground(round(card(), 12)); input.setPadding(dp(14), dp(12), dp(14), dp(12));
        l.addView(input);
        Button imp = new Button(this); imp.setText("导入");
        imp.setTextColor(Color.WHITE); imp.setBackground(round(accent(), 12));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, dp(52));
        lp.topMargin = dp(16); imp.setLayoutParams(lp);
        l.addView(imp);
        TextView cur = tv("当前节点数：" + store.nodes.size()
                + (store.rawYaml != null ? "（Clash 订阅，保留原规则）" : ""), 13, sub());
        cur.setPadding(0, dp(14), 0, 0); l.addView(cur);
        imp.setOnClickListener(v -> {
            String text = input.getText().toString();
            if (text.trim().isEmpty()) { toast("先粘贴订阅链接或配置"); return; }
            imp.setText("导入中…"); imp.setEnabled(false);
            new Thread(() -> {
                try {
                    String msg = store.importText(text);
                    ui.post(() -> { toast(msg); showTab(1); });
                } catch (Exception e) {
                    ui.post(() -> { toast("导入失败：" + e.getMessage());
                        imp.setText("导入"); imp.setEnabled(true); });
                }
            }).start();
        });
        return scroll(l);
    }

    // ---------- 设置页 ----------
    private View settingsPage() {
        LinearLayout l = col();
        l.addView(tv("设置", 17, text()));
        l.addView(switchRow("深色模式", dark, on -> {
            dark = on; store.prefs().edit().putBoolean("dark", on).apply();
            buildRoot(); showTab(3);
        }));
        boolean global = store.prefs().getBoolean("globalMode", true);
        l.addView(switchRow("全局模式（关=规则分流）", global,
                on -> store.prefs().edit().putBoolean("globalMode", on).apply()));
        TextView info = tv("\n版本 0.1.4\n内核 Mihomo v1.19.36（arm64）\n支持 NaiveProxy、数独 v2、Hy2、TUIC、\nVLESS/Reality、VMess、Trojan、SS、WireGuard 等\n（以订阅节点协议与服务端为准）\n\nsing-box 第二内核：下一版加入\n本地代理端口 127.0.0.1:7890（mixed）\n\n版权所有 © 小茶软件说", 13, sub());
        l.addView(info);
        return scroll(l);
    }
    private View switchRow(String label, boolean val, java.util.function.Consumer<Boolean> cb) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL); row.setGravity(Gravity.CENTER_VERTICAL);
        row.setBackground(round(card(), 12));
        row.setPadding(dp(14), dp(10), dp(14), dp(10));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
        lp.topMargin = dp(12); row.setLayoutParams(lp);
        row.addView(tv(label, 15, text()), new LinearLayout.LayoutParams(0, -2, 1));
        Switch sw = new Switch(this); sw.setChecked(val);
        sw.setOnCheckedChangeListener((b, on) -> cb.accept(on));
        row.addView(sw);
        return row;
    }
    private void toast(String s) { Toast.makeText(this, s, Toast.LENGTH_LONG).show(); }
}
