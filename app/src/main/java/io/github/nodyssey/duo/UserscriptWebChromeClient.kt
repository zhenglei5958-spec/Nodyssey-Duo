package io.github.nodyssey.duo

import android.net.Uri
import android.os.Message
import android.webkit.ConsoleMessage
import android.webkit.JsPromptResult
import android.webkit.JsResult
import android.webkit.ValueCallback
import android.webkit.WebChromeClient
import android.webkit.WebView

/** Structured JS dialog event rendered by Compose Material 3 dialogs inside the host screen. */
sealed interface UserscriptJsDialogRequest {
    data class Alert(
        val message: String,
        val result: JsResult,
    ) : UserscriptJsDialogRequest

    data class Confirm(
        val message: String,
        val result: JsResult,
    ) : UserscriptJsDialogRequest

    data class Prompt(
        val message: String,
        val defaultValue: String,
        val result: JsPromptResult,
    ) : UserscriptJsDialogRequest
}

/** File chooser request carrying MIME accept types and `multiple` flag from `<input type="file">`. */
data class UserscriptFileChooserRequest(
    val acceptTypes: List<String>,
    val allowMultiple: Boolean,
    val callback: ValueCallback<Array<Uri>>,
)

/**
 * [WebChromeClient] implementing:
 * - `onShowFileChooser` (supports `multiple` images and `.json` backup imports)
 * - `onCreateWindow` / `onCloseWindow` (supports `window.open(..., "_blank")` like NodeImage login
 *   in an in-app popup WebView sharing `CookieManager`)
 * - `onJsAlert` / `onJsConfirm` / `onJsPrompt`
 * - Progress, title, and console forwarding.
 */
class UserscriptWebChromeClient(
    private val onProgress: (Int) -> Unit,
    private val onTitle: (String) -> Unit,
    private val onFileChooser: (UserscriptFileChooserRequest) -> Unit,
    private val onCreatePopup: (Message) -> Boolean,
    private val onJsDialog: (UserscriptJsDialogRequest) -> Unit,
    private val onConsoleLog: (String, String) -> Unit,
) : WebChromeClient() {
    override fun onProgressChanged(
        view: WebView?,
        newProgress: Int,
    ) {
        onProgress(newProgress)
    }

    override fun onReceivedTitle(
        view: WebView?,
        title: String?,
    ) {
        onTitle(title.orEmpty())
    }

    override fun onShowFileChooser(
        webView: WebView?,
        filePathCallback: ValueCallback<Array<Uri>>?,
        fileChooserParams: FileChooserParams?,
    ): Boolean {
        val cb = filePathCallback ?: return false
        val types =
            fileChooserParams
                ?.acceptTypes
                ?.filter { it.isNotBlank() }
                ?.flatMap { it.split(',') }
                ?.map { it.trim() }
                ?.filter { it.isNotEmpty() }
                .orEmpty()
        val allowMultiple = fileChooserParams?.mode == FileChooserParams.MODE_OPEN_MULTIPLE
        onFileChooser(
            UserscriptFileChooserRequest(
                acceptTypes = types.ifEmpty { listOf("*/*") },
                allowMultiple = allowMultiple,
                callback = cb,
            ),
        )
        return true
    }

    override fun onCreateWindow(
        view: WebView?,
        isDialog: Boolean,
        isUserGesture: Boolean,
        resultMsg: Message?,
    ): Boolean {
        val msg = resultMsg ?: return false
        return onCreatePopup(msg)
    }

    override fun onJsAlert(
        view: WebView?,
        url: String?,
        message: String?,
        result: JsResult?,
    ): Boolean {
        val res = result ?: return false
        onJsDialog(UserscriptJsDialogRequest.Alert(message.orEmpty(), res))
        return true
    }

    override fun onJsConfirm(
        view: WebView?,
        url: String?,
        message: String?,
        result: JsResult?,
    ): Boolean {
        val res = result ?: return false
        onJsDialog(UserscriptJsDialogRequest.Confirm(message.orEmpty(), res))
        return true
    }

    override fun onJsPrompt(
        view: WebView?,
        url: String?,
        message: String?,
        defaultValue: String?,
        result: JsPromptResult?,
    ): Boolean {
        val res = result ?: return false
        onJsDialog(UserscriptJsDialogRequest.Prompt(message.orEmpty(), defaultValue.orEmpty(), res))
        return true
    }

    override fun onConsoleMessage(consoleMessage: ConsoleMessage?): Boolean {
        if (consoleMessage != null) {
            onConsoleLog(consoleMessage.messageLevel().name, consoleMessage.message().orEmpty())
        }
        return true
    }
}
