# Housekeeper for macOS

客户端需要可访问的 Housekeeper 网页服务。它用 Tauri 2 和系统 WKWebView 打开已部署的 Vue 页面，复用网站的 Cookie 登录、流式聊天和家庭权限。服务器升级 UI 后，从菜单栏选择“重新载入”即可。暂不支持离线管理。

## 使用

1. 从 DMG 将 Housekeeper 拖入“应用程序”，再启动。当前本机构建适用于 Apple Silicon，最低系统版本为 macOS 12。
2. 填写你信任的网页根地址，例如 `https://home.example.org`。本机运行 `./stack dev` 时可点“使用本机开发服务”，默认地址为 `http://127.0.0.1:15173`。端口有调整时以实际网页地址为准。
3. 连接后在网页内登录。Mac 客户端有单独的 Cookie 存储。关闭窗口后仍保持运行和登录，公用电脑上请主动退出账户。
4. 用 Control + Option + H 或菜单栏图标唤起主窗口。切换服务器前先保存编辑，然后从菜单栏打开“连接设置”。登录启动可在此开关，默认关闭。彻底退出请按 Command + Q。

仅本地设置窗口可调用连接和启动设置命令。客户端将服务器地址保存在应用配置目录的 server.txt 中，不在该文件保存账号或密码。服务器必须在根路径部署，并提供同源的 /api/auth/me。对于带有额外认证网关、证书错误或重定向的地址，连接检查可能失败。推荐 HTTPS，尤其是使用摄像头和麦克风时。局域网明文 HTTP 不加密，仅在可信网络中使用。语音识别取决于系统 WebView 支持。

## 本地构建

安装 Xcode Command Line Tools、Rust stable 和 Node.js 后，在 desktop 目录运行：

```sh
npm ci
npm run dev
npm run build
npm run dmg
cargo test --release --manifest-path src-tauri/Cargo.toml
```

产物在 `src-tauri/target/release/bundle/`。默认使用本机临时签名。对外分发前需配置 Apple Developer ID 签名和公证。
