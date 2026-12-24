# Nodyssey Duo — Userscript Engine Strings & Public API Contract

> Owner: `duo-scout` (Author A).
> Status: Ready for `@bootstrap` (Author C) to merge into `ui/src/commonMain/composeResources/values{,-en,-zh-rTW}/strings.xml` and wire into `AppContainer` / `NavigationKeys` / `ToolsEntries` / `SettingsEntries`.
>
> **License note**: Zero proprietary scripts (`NodeSeek-Duo.user.js`, `layui.min.js`) are bundled in the repo or APK. Users install scripts themselves at runtime via URL or local `.user.js` file.

---

## 1. Public API Surface for Author C Wiring

### `:shared` (`io.github.nodyssey.userscript`)
- `interface UserscriptBackend`
  - `val scripts: StateFlow<List<InstalledUserscript>>`
  - `val activeMenuCommands: StateFlow<List<UserscriptMenuCommand>>`
  - `val suggestedDirectoryLinks: List<UserscriptSuggestedLink>`
  - `suspend fun installFromUrl(url: String): Result<InstalledUserscript>`
  - `suspend fun installFromSource(source: String, sourceUrl: String? = null): Result<InstalledUserscript>`
  - `suspend fun setEnabled(scriptId: String, enabled: Boolean): Result<Unit>`
  - `suspend fun remove(scriptId: String): Result<Unit>`
  - `suspend fun checkUpdate(scriptId: String, autoInstall: Boolean = true): UserscriptUpdateResult`
  - `suspend fun checkAllUpdates(autoInstall: Boolean = true): List<UserscriptUpdateResult>`
  - `suspend fun clearStorage(scriptId: String): Result<Unit>`
  - `suspend fun exportBackupJson(): Result<String>`
  - `suspend fun importBackupJson(json: String, overwrite: Boolean = true): Result<Int>`
  - `fun invokeMenuCommand(commandId: String)`

### `:ui` (`io.github.nodyssey.ui.duo.engine`)
- `interface UserscriptBrowserHost`
  - `@Composable fun BrowserContent(initialUrl: String, siteOrigin: String, onOpenExternal: (String) -> Unit, onOpenManager: () -> Unit, onClose: () -> Unit, modifier: Modifier)`
- `@Composable expect fun UserscriptBrowserScreen(host: UserscriptBrowserHost?, initialUrl: String, siteOrigin: String, onOpenExternal: (String) -> Unit, onOpenManager: () -> Unit, onClose: () -> Unit, modifier: Modifier = Modifier)`
- `@Composable expect fun UserscriptManagerScreen(backend: UserscriptBackend?, onOpenBrowser: () -> Unit, onOpenExternal: (String) -> Unit, onBack: () -> Unit, modifier: Modifier = Modifier)`

### `:app` (`io.github.nodyssey.duo`)
- `class AndroidUserscriptBackend(context: Context, baseHttpClient: OkHttpClient, thirdPartyHttpClient: OkHttpClient, appScope: CoroutineScope)` implementing `UserscriptBackend`
  - Exposes `val browserHost: UserscriptBrowserHost`
  - Exposes `fun flushStorage()` (call on lifecycle stop/destroy if desired; debounced auto-flush already runs)
  - Exposes `fun close()` (cancels active `GM_xmlhttpRequest` calls and flushes storage)
- Recommended `AppContainer` properties (nullable for JVM/iOS):
  ```kotlin
  val userscriptBackend: UserscriptBackend?
  val userscriptBrowserHost: UserscriptBrowserHost?
  ```
- Recommended `DefaultAppContainer.kt` instantiation:
  ```kotlin
  override val userscriptBackend: AndroidUserscriptBackend by lazy {
      AndroidUserscriptBackend(
          context = appContext,
          baseHttpClient = okHttpClient,
          thirdPartyHttpClient = imageContentClient,
          appScope = appScope,
      )
  }
  override val userscriptBrowserHost: UserscriptBrowserHost
      get() = userscriptBackend.browserHost
  ```

> **Note**: `UserscriptBrowserHost` accepts `onOpenExternal` (handoff to Custom Tab / system browser), `onOpenManager` (navigate to `UserscriptManagerScreen`), and `onClose`. No new `CompositionLocal`s are introduced (`NativeSheetLocalsTest` stays green).

---

## 2. String Resources — `values/strings.xml` (Simplified Chinese)

```xml
    <!-- Duo Userscript Engine -->
    <string name="duo_engine_manager_title">用户脚本管理</string>
    <string name="duo_engine_browser_title">脚本浏览器</string>
    <string name="duo_engine_open_browser">打开脚本浏览器</string>
    <string name="duo_engine_open_manager">管理用户脚本</string>
    <string name="duo_engine_unsupported_platform">当前平台暂不支持内置用户脚本引擎</string>
    <string name="duo_engine_install_section">安装脚本</string>
    <string name="duo_engine_install_url_label">脚本直链 URL（.user.js）</string>
    <string name="duo_engine_install_url_placeholder">https://update.greasyfork.org/scripts/...</string>
    <string name="duo_engine_install_url_button">从链接安装</string>
    <string name="duo_engine_install_local_button">导入本地 .user.js</string>
    <string name="duo_engine_install_paste_button">粘贴脚本源码</string>
    <string name="duo_engine_install_paste_title">粘贴用户脚本源码</string>
    <string name="duo_engine_install_paste_hint">包含 ==UserScript== 元数据头</string>
    <string name="duo_engine_install_confirm">安装</string>
    <string name="duo_engine_installing">正在安装…</string>
    <string name="duo_engine_install_success">已安装：%1$s v%2$s</string>
    <string name="duo_engine_install_failed">安装失败：%1$s</string>
    <string name="duo_engine_suggested_section">推荐脚本目录（需自行安装）</string>
    <string name="duo_engine_suggested_notice">本应用不预置任何第三方脚本源码，点击下方按钮可由你自行从官方页面或直链安装。</string>
    <string name="duo_engine_suggested_author">作者：%1$s · %2$s</string>
    <string name="duo_engine_suggested_fill_install">填入并安装</string>
    <string name="duo_engine_suggested_open_page">打开来源页</string>
    <string name="duo_engine_installed_section">已安装脚本（%1$d）</string>
    <string name="duo_engine_empty_title">尚未安装用户脚本</string>
    <string name="duo_engine_empty_body">可通过上方直链、本地 .user.js 文件或推荐目录自行安装。</string>
    <string name="duo_engine_script_meta">v%1$s · %2$d 个匹配规则 · %3$d 个依赖缓存 · %4$d 条存储</string>
    <string name="duo_engine_script_author">作者：%1$s</string>
    <string name="duo_engine_script_requires">依赖缓存：%1$d</string>
    <string name="duo_engine_check_all_updates">检查全部更新</string>
    <string name="duo_engine_check_update">检查更新</string>
    <string name="duo_engine_checking_updates">正在检查更新…</string>
    <string name="duo_engine_update_none">当前已是最新版本（%1$s）</string>
    <string name="duo_engine_update_done">已更新 %1$s：%2$s → %3$s</string>
    <string name="duo_engine_update_failed">检查更新失败：%1$s</string>
    <string name="duo_engine_update_summary">检查完成：已更新 %1$d 个，失败 %2$d 个</string>
    <string name="duo_engine_clear_storage">清空数据</string>
    <string name="duo_engine_clear_storage_title">清空脚本存储？</string>
    <string name="duo_engine_clear_storage_body">将清除「%1$s」保存的所有 GM 本地设置与缓存数据，脚本本身不会删除。</string>
    <string name="duo_engine_storage_cleared">已清空「%1$s」的本地数据</string>
    <string name="duo_engine_remove">卸载</string>
    <string name="duo_engine_remove_title">卸载用户脚本？</string>
    <string name="duo_engine_remove_body">将删除「%1$s」及其缓存依赖和本地数据。</string>
    <string name="duo_engine_removed">已卸载「%1$s」</string>
    <string name="duo_engine_backup_section">备份与恢复</string>
    <string name="duo_engine_export_backup">导出脚本备份</string>
    <string name="duo_engine_import_backup">导入脚本备份</string>
    <string name="duo_engine_export_success">脚本备份已导出</string>
    <string name="duo_engine_export_failed">导出失败</string>
    <string name="duo_engine_import_success">已导入 %1$d 个脚本</string>
    <string name="duo_engine_import_failed">导入失败：%1$s</string>
    <string name="duo_engine_menu_title">脚本菜单</string>
    <string name="duo_engine_menu_empty">当前页面暂无脚本注册菜单项</string>
    <string name="duo_engine_reload">刷新</string>
    <string name="duo_engine_switch_site">切换站点</string>
    <string name="duo_engine_open_external">外部打开</string>
    <string name="duo_engine_popup_title">弹窗页面</string>
    <string name="duo_engine_close">关闭</string>
    <string name="duo_engine_cancel">取消</string>
    <string name="duo_engine_confirm">确定</string>
    <string name="duo_engine_js_alert_title">页面提示</string>
    <string name="duo_engine_js_confirm_title">页面确认</string>
    <string name="duo_engine_js_prompt_title">页面输入</string>
    <string name="duo_engine_download_saved">已保存文件：%1$s</string>
    <string name="duo_engine_download_failed">文件保存失败：%1$s</string>
    <string name="duo_engine_script_count_badge">%1$d 脚本</string>
    <string name="duo_engine_proxy_applying">代理正在切换，稍候加载…</string>
    <string name="duo_engine_proxy_unavailable">当前代理不可用，请检查网络设置</string>
```

---

## 3. String Resources — `values-en/strings.xml` (English)

```xml
    <!-- Duo Userscript Engine -->
    <string name="duo_engine_manager_title">Userscript Manager</string>
    <string name="duo_engine_browser_title">Userscript Browser</string>
    <string name="duo_engine_open_browser">Open Userscript Browser</string>
    <string name="duo_engine_open_manager">Manage Userscripts</string>
    <string name="duo_engine_unsupported_platform">The built-in userscript engine is not supported on this platform.</string>
    <string name="duo_engine_install_section">Install Script</string>
    <string name="duo_engine_install_url_label">Direct Script URL (.user.js)</string>
    <string name="duo_engine_install_url_placeholder">https://update.greasyfork.org/scripts/...</string>
    <string name="duo_engine_install_url_button">Install from URL</string>
    <string name="duo_engine_install_local_button">Import local .user.js</string>
    <string name="duo_engine_install_paste_button">Paste script source</string>
    <string name="duo_engine_install_paste_title">Paste Userscript Source</string>
    <string name="duo_engine_install_paste_hint">Must include a ==UserScript== header</string>
    <string name="duo_engine_install_confirm">Install</string>
    <string name="duo_engine_installing">Installing…</string>
    <string name="duo_engine_install_success">Installed: %1$s v%2$s</string>
    <string name="duo_engine_install_failed">Install failed: %1$s</string>
    <string name="duo_engine_suggested_section">Suggested Scripts (User-Installed)</string>
    <string name="duo_engine_suggested_notice">No third-party script code is bundled in this app. You may install scripts yourself from their official pages or direct URLs below.</string>
    <string name="duo_engine_suggested_author">Author: %1$s · %2$s</string>
    <string name="duo_engine_suggested_fill_install">Fill &amp; Install</string>
    <string name="duo_engine_suggested_open_page">Open Source Page</string>
    <string name="duo_engine_installed_section">Installed Scripts (%1$d)</string>
    <string name="duo_engine_empty_title">No userscripts installed</string>
    <string name="duo_engine_empty_body">Install scripts via a direct URL, a local .user.js file, or the suggested directory above.</string>
    <string name="duo_engine_script_meta">v%1$s · %2$d match rules · %3$d cached requires · %4$d storage keys</string>
    <string name="duo_engine_script_author">Author: %1$s</string>
    <string name="duo_engine_script_requires">Cached requires: %1$d</string>
    <string name="duo_engine_check_all_updates">Check All Updates</string>
    <string name="duo_engine_check_update">Check Update</string>
    <string name="duo_engine_checking_updates">Checking updates…</string>
    <string name="duo_engine_update_none">Already up to date (%1$s)</string>
    <string name="duo_engine_update_done">Updated %1$s: %2$s → %3$s</string>
    <string name="duo_engine_update_failed">Update check failed: %1$s</string>
    <string name="duo_engine_update_summary">Check complete: %1$d updated, %2$d failed</string>
    <string name="duo_engine_clear_storage">Clear Data</string>
    <string name="duo_engine_clear_storage_title">Clear script storage?</string>
    <string name="duo_engine_clear_storage_body">All local GM settings and cached data saved by “%1$s” will be deleted. The script itself stays installed.</string>
    <string name="duo_engine_storage_cleared">Cleared local data for “%1$s”</string>
    <string name="duo_engine_remove">Uninstall</string>
    <string name="duo_engine_remove_title">Uninstall userscript?</string>
    <string name="duo_engine_remove_body">Deletes “%1$s”, its cached @require files, and its local storage.</string>
    <string name="duo_engine_removed">Uninstalled “%1$s”</string>
    <string name="duo_engine_backup_section">Backup &amp; Restore</string>
    <string name="duo_engine_export_backup">Export Script Backup</string>
    <string name="duo_engine_import_backup">Import Script Backup</string>
    <string name="duo_engine_export_success">Script backup exported</string>
    <string name="duo_engine_export_failed">Export failed</string>
    <string name="duo_engine_import_success">Imported %1$d script(s)</string>
    <string name="duo_engine_import_failed">Import failed: %1$s</string>
    <string name="duo_engine_menu_title">Script Menu</string>
    <string name="duo_engine_menu_empty">No script menu commands registered on this page</string>
    <string name="duo_engine_reload">Reload</string>
    <string name="duo_engine_switch_site">Switch Site</string>
    <string name="duo_engine_open_external">Open Externally</string>
    <string name="duo_engine_popup_title">Popup Window</string>
    <string name="duo_engine_close">Close</string>
    <string name="duo_engine_cancel">Cancel</string>
    <string name="duo_engine_confirm">OK</string>
    <string name="duo_engine_js_alert_title">Page Alert</string>
    <string name="duo_engine_js_confirm_title">Page Confirmation</string>
    <string name="duo_engine_js_prompt_title">Page Prompt</string>
    <string name="duo_engine_download_saved">Saved file: %1$s</string>
    <string name="duo_engine_download_failed">Failed to save file: %1$s</string>
    <string name="duo_engine_script_count_badge">%1$d scripts</string>
    <string name="duo_engine_proxy_applying">Applying proxy changes…</string>
    <string name="duo_engine_proxy_unavailable">Proxy unavailable. Please check network settings.</string>
```

---

## 4. String Resources — `values-zh-rTW/strings.xml` (Traditional Chinese)

```xml
    <!-- Duo Userscript Engine -->
    <string name="duo_engine_manager_title">使用者腳本管理</string>
    <string name="duo_engine_browser_title">腳本瀏覽器</string>
    <string name="duo_engine_open_browser">開啟腳本瀏覽器</string>
    <string name="duo_engine_open_manager">管理使用者腳本</string>
    <string name="duo_engine_unsupported_platform">目前平台暫不支援內建使用者腳本引擎</string>
    <string name="duo_engine_install_section">安裝腳本</string>
    <string name="duo_engine_install_url_label">腳本直連 URL（.user.js）</string>
    <string name="duo_engine_install_url_placeholder">https://update.greasyfork.org/scripts/...</string>
    <string name="duo_engine_install_url_button">從連結安裝</string>
    <string name="duo_engine_install_local_button">匯入本機 .user.js</string>
    <string name="duo_engine_install_paste_button">貼上腳本原始碼</string>
    <string name="duo_engine_install_paste_title">貼上使用者腳本原始碼</string>
    <string name="duo_engine_install_paste_hint">需包含 ==UserScript== 中繼資料標頭</string>
    <string name="duo_engine_install_confirm">安裝</string>
    <string name="duo_engine_installing">正在安裝…</string>
    <string name="duo_engine_install_success">已安裝：%1$s v%2$s</string>
    <string name="duo_engine_install_failed">安裝失敗：%1$s</string>
    <string name="duo_engine_suggested_section">推薦腳本目錄（需自行安裝）</string>
    <string name="duo_engine_suggested_notice">本應用不預置任何第三方腳本原始碼，點擊下方按鈕可由你自行從官方頁面或直連安裝。</string>
    <string name="duo_engine_suggested_author">作者：%1$s · %2$s</string>
    <string name="duo_engine_suggested_fill_install">填入並安裝</string>
    <string name="duo_engine_suggested_open_page">開啟來源頁</string>
    <string name="duo_engine_installed_section">已安裝腳本（%1$d）</string>
    <string name="duo_engine_empty_title">尚未安裝使用者腳本</string>
    <string name="duo_engine_empty_body">可透過上方直連、本機 .user.js 檔案或推薦目錄自行安裝。</string>
    <string name="duo_engine_script_meta">v%1$s · %2$d 個比對規則 · %3$d 個依賴快取 · %4$d 筆儲存</string>
    <string name="duo_engine_script_author">作者：%1$s</string>
    <string name="duo_engine_script_requires">依賴快取：%1$d</string>
    <string name="duo_engine_check_all_updates">檢查全部更新</string>
    <string name="duo_engine_check_update">檢查更新</string>
    <string name="duo_engine_checking_updates">正在檢查更新…</string>
    <string name="duo_engine_update_none">目前已是最新版本（%1$s）</string>
    <string name="duo_engine_update_done">已更新 %1$s：%2$s → %3$s</string>
    <string name="duo_engine_update_failed">檢查更新失敗：%1$s</string>
    <string name="duo_engine_update_summary">檢查完成：已更新 %1$d 個，失敗 %2$d 個</string>
    <string name="duo_engine_clear_storage">清除資料</string>
    <string name="duo_engine_clear_storage_title">清除腳本儲存資料？</string>
    <string name="duo_engine_clear_storage_body">將清除「%1$s」儲存的所有 GM 本機設定與快取資料，腳本本身不會刪除。</string>
    <string name="duo_engine_storage_cleared">已清除「%1$s」的本機資料</string>
    <string name="duo_engine_remove">解除安裝</string>
    <string name="duo_engine_remove_title">解除安裝使用者腳本？</string>
    <string name="duo_engine_remove_body">將刪除「%1$s」及其快取依賴與本機資料。</string>
    <string name="duo_engine_removed">已解除安裝「%1$s」</string>
    <string name="duo_engine_backup_section">備份與還原</string>
    <string name="duo_engine_export_backup">匯出腳本備份</string>
    <string name="duo_engine_import_backup">匯入腳本備份</string>
    <string name="duo_engine_export_success">腳本備份已匯出</string>
    <string name="duo_engine_export_failed">匯出失敗</string>
    <string name="duo_engine_import_success">已匯入 %1$d 個腳本</string>
    <string name="duo_engine_import_failed">匯入失敗：%1$s</string>
    <string name="duo_engine_menu_title">腳本選單</string>
    <string name="duo_engine_menu_empty">目前頁面暫無腳本註冊選單項目</string>
    <string name="duo_engine_reload">重新整理</string>
    <string name="duo_engine_switch_site">切換站點</string>
    <string name="duo_engine_open_external">外部開啟</string>
    <string name="duo_engine_popup_title">彈窗頁面</string>
    <string name="duo_engine_close">關閉</string>
    <string name="duo_engine_cancel">取消</string>
    <string name="duo_engine_confirm">確定</string>
    <string name="duo_engine_js_alert_title">頁面提示</string>
    <string name="duo_engine_js_confirm_title">頁面確認</string>
    <string name="duo_engine_js_prompt_title">頁面輸入</string>
    <string name="duo_engine_download_saved">已儲存檔案：%1$s</string>
    <string name="duo_engine_download_failed">檔案儲存失敗：%1$s</string>
    <string name="duo_engine_script_count_badge">%1$d 腳本</string>
    <string name="duo_engine_proxy_applying">代理正在切換，稍候載入…</string>
    <string name="duo_engine_proxy_unavailable">目前代理無法使用，請檢查網路設定</string>
```
