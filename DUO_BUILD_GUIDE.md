# Nodyssey Duo 构建与发布指南（GitHub Actions）

本仓库基于 `weishiair/nodyssey`（GPL-3.0），使用独立的 `applicationId`（`io.github.nodyssey.duo` / 开发版 `.dev`）与展示名 **Nodyssey Duo**，可与原版 Nodyssey 并存安装。

由于本机无 JDK 21 / Android SDK 且内存较紧张，默认推荐 **GitHub Actions 云端构建**（`.github/workflows/duo-ci.yml` 与 `duo-release.yml`）。上游自带的 `ci.yml`、`release.yml`、`build-ech.yml`、`ios-test.yml`、`ios-network-check.yml`、`pages.yml`、`stale.yml` 已全部加上 `github.repository == 'weishiair/nodyssey'` 保护条件，在你的仓库中不会触发、也不会消耗 macOS 额度或报错。

---

## 1. 首次上传并构建可安装 APK（零 Secrets 可直接跑）

1. **登录 GitHub CLI 并创建仓库**（推荐 **Public** 以 GPL-3.0 开源，可获 16 GB RAM `ubuntu-latest` Runner；若建 **Private** 仓库，请勾选下方的 `low_ram_runner` 选项）：
   ```powershell
   gh auth login
   cd <你的 Nodyssey-Duo 目录>
   gh repo create Nodyssey-Duo --public --source=. --remote=origin --push
   # 若只需先推 duo-main 分支：
   git push -u origin duo-main
   ```
   > 若推送时本地需走代理，可临时设置：`git -c http.proxy=http://127.0.0.1:<代理端口> -c https.proxy=http://127.0.0.1:<代理端口> push -u origin duo-main`

2. **触发构建并下载 APK（主流安卓手机通用 ARM：`arm64-v8a` + `armeabi-v7a`）**：
   - **日常检查**：推送 `duo-main` / PR 会自动触发 **Duo CI**，产出 `nodyssey-duo-debug-apk` Artifact（含格式化、全模块单测、Lint、License 卫生检查）。
   - **打优化 Release 包**：在 GitHub 仓库 → **Actions** → **Duo Release APK** → **Run workflow**（也可直接推送 `v1.4.3-duo` 或 `duo-v1.4.3` tag 自动创建 Release）：
     - 未配置签名 Secrets 时，会自动回退为 **R8 压缩、无 LeakCanary 的调试签名 `devRelease` APK**（文件名含 `-devsigned`）。
     - 若是私有仓库（7 GB RAM Runner），勾选 `low_ram_runner`（使用 `-Xmx3072m --max-workers=2`）。
     - 仅做快速打包测试时可勾选 `skip_checks`（缓存热启动约 **4–6 分钟**）。
   - 下载 Artifact（或 Release 附件）中的 `.apk` 传到 Android 手机安装即可。

> **重要提示（零 Secrets 回退模式）**：GitHub Actions 每次新建 Runner 都会随机生成临时 `debug.keystore`。未配置下方 4 个签名 Secrets 时，每次新构建的 APK 签名指纹不同，手机覆盖安装会报错「签名不一致」，需先卸载旧版（会清空登录态与本地规则）。

---

## 2. 配置个人签名密钥（1 分钟，支持以后无缝覆盖升级）

在本地（需装有 JDK 的 `keytool`，或临时使用便携版 JDK）生成一次个人签名库，**务必离线备份且绝不提交到 Git**：

```powershell
keytool -genkeypair -v `
  -keystore nodyssey-duo.jks `
  -alias duo `
  -keyalg RSA -keysize 2048 -validity 10000

# 上传 4 个仓库 Secrets（二选一：gh 命令或网页 Settings -> Secrets and variables -> Actions）
[Convert]::ToBase64String([IO.File]::ReadAllBytes("nodyssey-duo.jks")) | gh secret set DUO_KEYSTORE_BASE64
gh secret set DUO_KEYSTORE_PASSWORD
gh secret set DUO_KEY_ALIAS      # 输入: duo
gh secret set DUO_KEY_PASSWORD
```

配置完成后，再次运行 **Duo Release APK**（或推送 tag 如 `git tag v1.4.3-duo && git push origin v1.4.3-duo`），workflow 会自动切换到正式 `release` 签名模式，产出固定签名指纹的 `nodyssey-duo-<version>.apk`，以后更新均可直接在手机上覆盖安装并保留全部数据。

### `duo-release.yml` 自动校验项
- 拒绝仓库或 APK 内包含 `NodeSeek-Duo` / `layui` 文件（GPL-3.0 合规护栏）。
- 强制 `applicationId` 以 `io.github.nodyssey.duo` 开头，且绝不等于 `io.github.nodyssey` 或 `io.github.nodyssey.debug`。
- 校验仅含 `arm64-v8a` 与 `armeabi-v7a`（无 `x86`/`x86_64` 体积冗余）。
- 校验 APK 非 debuggable、无 LeakCanary 残留，并输出 `SHA256SUMS.txt` 与签名指纹摘要。

---

## 3. 同步上游 `weishiair/nodyssey` 更新

本地仓库已保留上游远端 `upstream`：

```powershell
cd <你的 Nodyssey-Duo 目录>
git fetch upstream
git checkout duo-main
git merge upstream/main   # 或创建分支合并并解决冲突后推送
```

> 注意：如后续合并或开发引入了新的 Maven 依赖，因仓库启用了 **`LockMode.STRICT`**，必须重新执行 `./gradlew resolveAndLockAll --write-locks` 并提交变更的 `gradle.lockfile`（9 个模块各自独立）。

---

## 4. 运行时安装 `NodeSeek Duo` 脚本（GreasyFork `#605053`）

因 `RocAtlas/nodeseek-duo`（`NodeSeek-Duo.user.js`）声明为 **All Rights Reserved**（未授予开源再分发许可），本仓库及构建产物**不内置、不自动抓取/提交**该脚本或其 `@require` 依赖（`layui.min.js`）。

安装好 **Nodyssey Duo** APK 后，在手机上按需自助安装：
1. 打开 App → **工具 / 设置** → **脚本管理器（Userscript Manager）**。
2. 点击 **从 URL 安装**（可直接使用快捷入口跳转到 GreasyFork `#605053`，或填入脚本直链 / 本地导入 `.user.js` 文件）。
3. 引擎会在手机本地缓存该脚本及其 `@require` 资源（存放在排除备份的 `no_backup/userscripts/` 目录）。
4. 切换到 **用户脚本浏览器（Duo 模式）** 即可加载启用，并与原生实现的违规查询、评分参考、关键词过滤/折叠/高亮、低等级屏蔽、好友/黑名单功能互补使用。
