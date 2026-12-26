# 小茶代理 安卓客户端

Mihomo 内核安卓代理客户端，订阅导入、一键连接。

## 功能
- 首页大按钮连接/断开，实时流量与延迟
- 节点列表：分组、全部测速（内核真测速，UDP 协议也准）、点选切换
- 订阅导入：订阅链接、Clash/Mihomo YAML、base64 订阅、分享链接逐行导入
- 设置：深浅切换、全局/规则模式
- 协议：NaiveProxy、数独 v2、Hysteria2、TUIC、VLESS/Reality、VMess、Trojan、Shadowsocks、AnyTLS、WireGuard 等（以订阅节点与服务端为准）

## 下载
到 Releases 下载 APK（arm64-v8a，Android 8.0+）。侧载安装时系统提示未知来源，允许即可。

## 架构
VpnService TUN -> hev-socks5-tunnel (tun2socks) -> Mihomo 内核 (mixed-port 7890)。本应用排除在 VPN 外防回环。

## 构建
需要 JDK 17+、Android SDK 34、Mihomo arm64 二进制与 hev-socks5-tunnel AAR 放到对应目录后运行 `bash build.sh`。签名 keystore 自行生成，不要提交到仓库；签名密码放本地 `.ks-pass` 文件（勿提交）或用环境变量 `KS_PASS` 传入。

## 说明
- 订阅链接含个人凭证，只存本机，不要外传
- 配套服务端脚本：https://github.com/salvager2019/xiaocha-sbx

## 版权与许可
版权所有 © 小茶软件说

- 本仓库代码采用 MIT 许可（见 LICENSE），版权声明与 MIT 许可并存
- 内核 Mihomo 为 GPL-3.0，遵循其原许可
