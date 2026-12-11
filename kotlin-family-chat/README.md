# HearthChat — 前后端分离 Kotlin 家庭私密聊天（双 APK + 32 位口令码闭环架构）

HearthChat 是一个纯 Kotlin 编写的多家庭隔离端到端加密聊天工程，拆分为三个 Gradle 模块并通过 GitHub Actions 自动打包出 **两个独立 APK**：

- **`:server-app`（后端服务端 APK，建议装于家里常连电源与 Wi-Fi 的闲置手机）**：Android `ForegroundService`（含电池优化白名单引导）+ **Ktor Netty（仅监听回环端口 `127.0.0.1:3000`）** + **Room SQLite** + **内置 Cloudflare Tunnel (`libcloudflared.so`, 默认 `--protocol http2` 断线指数退避重连)** + **管理员专属离线 AI 整理中心（ML Kit 中文 OCR + MediaPipe 本地模型）**。
- **`:client-app`（前端客户端 APK，管理员与家庭成员手机均安装此 APK）**：**Jetpack Compose (Material 3)** + **Ktor OkHttp WebSocket（20s 心跳保活，401 自动退回登录）** + **AES-256-GCM 端到端加密（登录后自动同步家庭加密密钥）** + **Multi-Family AccountVault（多家庭账号切换）** + **管理员专属成员 32 位口令码授权中心**。
- **`:shared`（共享协议与加密模块）**：统一 DTO、WebSocket 帧、管理端对接协议（`BackendManagerLogin*` / `ClientManagerLogin*` / `MemberSync*`）与 `CryptoBox`。

---

## 一、 全口令码闭环流程（无二维码、主成员权限严格隔离）

1. **管理端开户（`https://v0v0.cc.cd`）**：
   - 管理端设置主管理员授权手机号并生成 **32 位主口令码**，同时创建专属 Cloudflare 隧道（`tunnelId`、`domain`、`url`、`token`）。
2. **闲置手机启动家庭后端（`:server-app`）**：
   - 机主打开 `:server-app`，输入主管理员手机号 + 32 位主口令码 + 管理员昵称与密码。
   - 后端调用管理端 `POST /api/external/backend/login` 获取专属域名与隧道 `token`，自动生成本家庭专属 E2EE 密钥、持久化本地管理员账号、启动 `127.0.0.1:3000` 服务及 `libcloudflared.so`（HTTP/2）隧道。
3. **前端管理员登录并开启授权中心（`:client-app`）**：
   - 管理员在日常手机打开 `:client-app`，输入主管理员手机号 + 32 位主口令码 + 密码（首次可填昵称或直接复用后端已注册昵称）。
   - 前端先调用管理端 `POST /api/external/client/login` 获取专属 HTTPS 域名（**管理端绝不向前端下发 `token`**），随即断开管理端并自动切换至专属域名完成后端 `POST /api/v1/auth/passcode-login` 登录，并自动同步端到端加密密钥。
   - **仅管理员账号会在界面右上角看到「授权」管理中心入口，普通家庭成员不可见。**
4. **管理员为家人签发独立 32 位口令码并同步管理端**：
   - 前端管理员在「管理员成员授权中心」输入家人手机号，后端为其生成**完全独立的 32 位随机口令码**（与管理员主口令隔离），写入本地白名单并携带隧道 `token` 自动调用管理端 `POST /api/external/members/sync` 存到该管理员名下。
   - 即使家庭成员的 32 位口令码泄露，也绝无法用于管理员登录或提取后端隧道 Token。
5. **家庭成员加入聊天室**：
   - 家人打开 `:client-app`，输入自己的手机号 + 管理员发给他的 32 位口令码 + 个人聊天昵称与密码。
   - 前端调用管理端 `POST /api/external/client/login` 拿到该家庭专属域名后自动切换直连家庭后端注册登录，自动同步端到端加密密钥并进入聊天室。

---

## 二、 管理端接口对接文档

完整的管理端接口契约、存储结构、权限隔离要求与联调 `curl` 用例请见：

- **`/kotlin-family-chat/MANAGEMENT_API_SPEC.txt`**（可直接发送给管理端开发者完成接口改造）

核心端点一览（默认基址 `https://v0v0.cc.cd`，可通过 CI 变量 `MANAGEMENT_PORTAL_URL` 覆盖）：
- `GET /api/health`
- `POST /api/external/backend/login`（仅限主管理员 + 主口令码，返回隧道 `token` 与域名）
- `POST /api/external/client/login`（支持主管理员或已同步成员，仅返回 `role` 与域名，**禁止返回 `token`**）
- `POST /api/external/members/sync`（`Authorization: Bearer <tunnelToken>`，支持 `upsert` / `revoke`）

---

## 三、 推送到 GitHub 并自动生成双 APK

工程已在 **两个位置** 同步配置了 GitHub Actions 自动打包工作流：
1. 仓库根目录 `/.github/workflows/build-apks.yml`（推送整个工作区仓库时触发）；
2. `/kotlin-family-chat/.github/workflows/build-apks.yml`（单独推送 `kotlin-family-chat` 目录时触发）。

每次分支推送或手动触发都会自动递增版本号（`versionName` 与 `versionCode`）、交叉编译含 Android DNS 补丁的静态 `libcloudflared.so`、完成 `zipalign` 与 **V1+V2+V3 签名校验**，并在 GitHub **Releases** 页面直接发布可安装的 `.apk` 文件。

---

## 四、 本地构建与安全说明

- **架构要求**：`:server-app` 仅打包 `arm64-v8a`（适配主流 64 位 Android 真机，内置 `libcloudflared.so` 与 MediaPipe 端侧推理库）。
- **本地 Gradle 构建**：安装 Gradle `8.10.2` 与 JDK 17 后，在 `kotlin-family-chat` 目录执行 `gradle :client-app:assembleDebug :server-app:assembleDebug`。
- **端到端加密与本机密钥保护**：消息采用 `AES-256-GCM`（结合 `familyId` 的家庭作用域 PBKDF2 派生盐）；客户端 JWT、加密密钥与服务端管理员凭证均经 Android Keystore AES-GCM 或加盐 PBKDF2 保护持久化，且全面禁用明文 `http://` 连接。
