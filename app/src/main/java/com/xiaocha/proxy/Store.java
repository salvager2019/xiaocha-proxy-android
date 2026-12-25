package com.xiaocha.proxy;

import android.content.Context;
import android.content.SharedPreferences;
import android.util.Base64;
import org.json.JSONArray;
import org.json.JSONObject;
import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.regex.*;

/** 节点存储、订阅解析、Mihomo 配置生成。订阅内容只存本机 SharedPreferences。 */
public class Store {
    public static class Node {
        public String name, type, server; public int port; public String yaml; public int delay = -2;
        Node(String n, String t, String s, int p, String y) { name=n; type=t; server=s; port=p; yaml=y; }
    }
    private final SharedPreferences sp;
    public final List<Node> nodes = new ArrayList<>();
    public String rawYaml = null; // 完整 Clash YAML 订阅时保留原文
    public Store(Context c) { sp = c.getSharedPreferences("store", Context.MODE_PRIVATE); load(); }
    public SharedPreferences prefs() { return sp; }

    public void load() {
        nodes.clear(); rawYaml = sp.getString("rawYaml", null);
        try {
            JSONArray a = new JSONArray(sp.getString("nodes", "[]"));
            for (int i = 0; i < a.length(); i++) {
                JSONObject o = a.getJSONObject(i);
                nodes.add(new Node(o.getString("name"), o.optString("type"), o.optString("server"),
                        o.optInt("port"), o.optString("yaml")));
            }
        } catch (Exception ignored) {}
        if (nodes.isEmpty()) nodes.add(new Node("直连演示（导入订阅后替换）", "direct", "-", 0,
                "  - {name: \"直连演示（导入订阅后替换）\", type: direct, udp: true}"));
    }
    public void save() {
        JSONArray a = new JSONArray();
        try {
            for (Node n : nodes) a.put(new JSONObject().put("name", n.name).put("type", n.type)
                    .put("server", n.server).put("port", n.port).put("yaml", n.yaml));
        } catch (Exception ignored) {}
        sp.edit().putString("nodes", a.toString()).putString("rawYaml", rawYaml).apply();
    }
    public String selected() { return sp.getString("selected", nodes.isEmpty() ? "" : nodes.get(0).name); }
    public void setSelected(String n) { sp.edit().putString("selected", n).apply(); }

    /** 导入文本：订阅链接 / Clash YAML / base64 / 分享链接，返回结果说明 */
    public String importText(String text) throws Exception {
        text = text.trim();
        if (text.startsWith("http://") || text.startsWith("https://")) {
            text = fetch(text);
        }
        // base64 订阅
        String compact = text.replaceAll("\\s", "");
        if (!text.contains("proxies:") && !text.contains("://") && compact.matches("[A-Za-z0-9+/=_-]+")) {
            try { text = new String(Base64.decode(compact, Base64.DEFAULT), StandardCharsets.UTF_8); }
            catch (Exception ignored) {}
        }
        if (text.contains("proxies:")) {
            List<Node> list = parseClashYaml(text);
            if (list.isEmpty()) throw new Exception("YAML 里没找到节点");
            nodes.clear(); nodes.addAll(list); rawYaml = text; save(); setSelected(list.get(0).name);
            return "已导入 Clash 订阅，共 " + list.size() + " 个节点";
        }
        // 分享链接逐行
        List<Node> list = new ArrayList<>();
        for (String line : text.split("\\n")) {
            Node n = parseShareLink(line.trim());
            if (n != null) list.add(n);
        }
        if (list.isEmpty()) throw new Exception("没识别出节点，请粘贴订阅链接、Clash YAML 或分享链接");
        nodes.clear(); nodes.addAll(list); rawYaml = null; save(); setSelected(list.get(0).name);
        return "已导入 " + list.size() + " 个节点";
    }

    private String fetch(String url) throws Exception {
        HttpURLConnection c = (HttpURLConnection) new URL(url).openConnection();
        c.setConnectTimeout(15000); c.setReadTimeout(20000);
        c.setRequestProperty("User-Agent", "clash.meta");
        if (c.getResponseCode() != 200) throw new Exception("订阅下载失败 HTTP " + c.getResponseCode());
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        InputStream in = c.getInputStream(); byte[] buf = new byte[8192]; int r;
        while ((r = in.read(buf)) > 0) out.write(buf, 0, r);
        return new String(out.toByteArray(), StandardCharsets.UTF_8);
    }

    /** 粗解析 Clash YAML 的 proxies 段：提取 name/type/server/port，保留每条原文块 */
    private List<Node> parseClashYaml(String yaml) {
        List<Node> list = new ArrayList<>();
        String[] lines = yaml.split("\\n");
        boolean inProxies = false; StringBuilder cur = null;
        List<String> blocks = new ArrayList<>();
        for (String line : lines) {
            if (line.matches("^proxies:\\s*$")) { inProxies = true; continue; }
            if (inProxies && line.matches("^[A-Za-z][^:]*:.*") && !line.startsWith(" ")) { inProxies = false; }
            if (!inProxies) continue;
            if (line.matches("^\\s*-\\s+.*")) {
                if (cur != null) blocks.add(cur.toString());
                cur = new StringBuilder(line);
            } else if (cur != null) cur.append("\n").append(line);
        }
        if (cur != null) blocks.add(cur.toString());
        for (String b : blocks) {
            String name = field(b, "name"), type = field(b, "type"), server = field(b, "server");
            String port = field(b, "port");
            if (name == null) continue;
            list.add(new Node(name, type == null ? "" : type, server == null ? "" : server,
                    port == null ? 0 : parseInt(port), b));
        }
        return list;
    }
    private String field(String block, String key) {
        Matcher m = Pattern.compile("(?m)(?:^|[,{\\s])" + key + ":\\s*\"?([^,\"}\\n]+)\"?").matcher(block);
        return m.find() ? m.group(1).trim() : null;
    }
    private int parseInt(String s) { try { return Integer.parseInt(s.trim()); } catch (Exception e) { return 0; } }

    /** 分享链接转 Clash 节点（vmess/vless/trojan/ss/hysteria2/tuic 基础字段） */
    private Node parseShareLink(String line) {
        try {
            if (line.startsWith("vmess://")) {
                String json = new String(Base64.decode(line.substring(8), Base64.DEFAULT), StandardCharsets.UTF_8);
                JSONObject o = new JSONObject(json);
                String name = o.optString("ps", "vmess"), server = o.getString("add");
                int port = o.optInt("port");
                String y = "  - {name: \"" + esc(name) + "\", type: vmess, server: " + server + ", port: " + port
                        + ", uuid: " + o.getString("id") + ", alterId: " + o.optInt("aid")
                        + ", cipher: auto, udp: true"
                        + (o.optString("tls").equals("tls") ? ", tls: true, servername: " + o.optString("sni", o.optString("host", server)) : "")
                        + (o.optString("net").equals("ws") ? ", network: ws, ws-opts: {path: \"" + o.optString("path", "/") + "\", headers: {Host: " + o.optString("host", server) + "}}" : "")
                        + "}";
                return new Node(name, "vmess", server, port, y);
            }
            URI u = new URI(line);
            String scheme = u.getScheme(); if (scheme == null) return null;
            String name = u.getFragment() != null ? URLDecoder.decode(u.getFragment(), "UTF-8") : scheme;
            String server = u.getHost(); int port = u.getPort();
            Map<String, String> q = query(u.getRawQuery());
            String user = u.getUserInfo() == null ? "" : URLDecoder.decode(u.getUserInfo(), "UTF-8");
            String y = null;
            if (scheme.equals("vless")) {
                y = "  - {name: \"" + esc(name) + "\", type: vless, server: " + server + ", port: " + port
                        + ", uuid: " + user + ", udp: true"
                        + (q.containsKey("flow") ? ", flow: " + q.get("flow") : "")
                        + ("reality".equals(q.get("security")) ? ", tls: true, servername: " + q.getOrDefault("sni", "")
                            + ", reality-opts: {public-key: " + q.getOrDefault("pbk", "") + ", short-id: \"" + q.getOrDefault("sid", "") + "\"}"
                            + ", client-fingerprint: " + q.getOrDefault("fp", "chrome")
                          : "tls".equals(q.get("security")) ? ", tls: true, servername: " + q.getOrDefault("sni", server) : "")
                        + ("ws".equals(q.get("type")) ? ", network: ws, ws-opts: {path: \"" + q.getOrDefault("path", "/") + "\", headers: {Host: " + q.getOrDefault("host", server) + "}}" : "")
                        + "}";
            } else if (scheme.equals("trojan")) {
                y = "  - {name: \"" + esc(name) + "\", type: trojan, server: " + server + ", port: " + port
                        + ", password: \"" + esc(user) + "\", udp: true, sni: " + q.getOrDefault("sni", server)
                        + ("1".equals(q.get("allowInsecure")) ? ", skip-cert-verify: true" : "") + "}";
            } else if (scheme.equals("hysteria2") || scheme.equals("hy2")) {
                y = "  - {name: \"" + esc(name) + "\", type: hysteria2, server: " + server + ", port: " + port
                        + ", password: \"" + esc(user) + "\", sni: " + q.getOrDefault("sni", server)
                        + ("1".equals(q.get("insecure")) ? ", skip-cert-verify: true" : "") + "}";
            } else if (scheme.equals("tuic")) {
                String[] up = user.split(":", 2);
                y = "  - {name: \"" + esc(name) + "\", type: tuic, server: " + server + ", port: " + port
                        + ", uuid: " + up[0] + ", password: \"" + esc(up.length > 1 ? up[1] : "") + "\""
                        + ", sni: " + q.getOrDefault("sni", server)
                        + ", congestion-controller: " + q.getOrDefault("congestion_control", "bbr")
                        + ", udp-relay-mode: " + q.getOrDefault("udp_relay_mode", "native") + "}";
            } else if (scheme.equals("ss")) {
                String decoded = new String(Base64.decode(user, Base64.DEFAULT), StandardCharsets.UTF_8);
                String[] mp = decoded.split(":", 2);
                y = "  - {name: \"" + esc(name) + "\", type: ss, server: " + server + ", port: " + port
                        + ", cipher: " + mp[0] + ", password: \"" + esc(mp.length > 1 ? mp[1] : "") + "\", udp: true}";
            }
            if (y == null || server == null) return null;
            return new Node(name, scheme, server, port, y);
        } catch (Exception e) { return null; }
    }
    private Map<String, String> query(String raw) throws Exception {
        Map<String, String> m = new HashMap<>();
        if (raw == null) return m;
        for (String p : raw.split("&")) {
            String[] kv = p.split("=", 2);
            m.put(URLDecoder.decode(kv[0], "UTF-8"), kv.length > 1 ? URLDecoder.decode(kv[1], "UTF-8") : "");
        }
        return m;
    }
    private String esc(String s) { return s.replace("\\", "\\\\").replace("\"", "\\\""); }

    /** 生成 Mihomo 配置：完整 YAML 订阅则注入端口/控制器并保留原规则；否则组装 */
    public String buildConfig(boolean globalMode) {
        String head = "mixed-port: 7890\nallow-lan: false\nmode: " + (globalMode ? "global" : "rule")
                + "\nlog-level: warning\nexternal-controller: 127.0.0.1:9090\nipv6: false\n";
        if (rawYaml != null) {
            String body = rawYaml.replaceAll("(?m)^(mixed-port|port|socks-port|redir-port|tproxy-port|external-controller|external-ui|mode|allow-lan|ipv6|log-level):.*\\n", "");
            return head + body;
        }
        StringBuilder sb = new StringBuilder(head);
        sb.append("proxies:\n");
        for (Node n : nodes) sb.append(n.yaml.startsWith(" ") ? n.yaml : "  " + n.yaml).append("\n");
        sb.append("proxy-groups:\n  - {name: 小茶选择, type: select, proxies: [");
        for (int i = 0; i < nodes.size(); i++) {
            if (i > 0) sb.append(", ");
            sb.append("\"").append(esc(nodes.get(i).name)).append("\"");
        }
        sb.append("]}\nrules:\n  - MATCH,小茶选择\n");
        return sb.toString();
    }
}
