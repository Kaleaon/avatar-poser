package app.avatarposer

import android.annotation.SuppressLint
import android.app.Activity
import android.content.ContentValues
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Environment
import android.provider.MediaStore
import android.util.Base64
import android.util.Log
import android.webkit.ConsoleMessage
import android.webkit.JavascriptInterface
import android.webkit.ValueCallback
import android.webkit.WebChromeClient
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.Toast
import java.io.File
import java.io.FileOutputStream

/**
 * Avatar Poser — a thin native shell around the three.js poser page in
 * assets/poser.html. Deliberately plain android.app.Activity with no
 * AndroidX dependency, so the shell stays tiny and auditable.
 *
 * Native responsibilities (the parts a web page cannot do well on Android):
 *  - WebChromeClient file chooser, so the poser's <input type="file">
 *    elements open the Android document picker for GLB/glTF/BVH files.
 *  - A small JavascriptInterface bridge ("AvatarPoser") that lets the page
 *    save pose JSON and PNG snapshots into the device Downloads folder
 *    (MediaStore on Android 10+, app Downloads directory below that).
 *  - Bug reporting (BugReporter): the crash hook is installed before
 *    anything else, reports queued by a crashed run are flushed at
 *    launch, page errors arrive through the bridge and the console
 *    hook, and a manual "Report bug" button in the page files a MANUAL
 *    report. All of it is silent background POST — no UI, no composer.
 */
class MainActivity : Activity() {

    private lateinit var webView: WebView
    private lateinit var bugReporter: BugReporter
    private var filePathCallback: ValueCallback<Array<Uri>>? = null

    @SuppressLint("SetJavaScriptEnabled")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        // Bug reporting first: crash hook + flush of any queue a
        // previous (crashed) run left behind, before new work starts.
        val versionName = try {
            @Suppress("DEPRECATION")
            packageManager.getPackageInfo(packageName, 0).versionName ?: "unknown"
        } catch (e: Exception) { "unknown" }
        bugReporter = BugReporter(
            queueDir = File(filesDir, "bug-reports"),
            appVersion = versionName,
            appKey = BuildConfig.BUG_REPORT_KEY,
        )
        bugReporter.installCrashHandler()
        bugReporter.addLog("Avatar Poser $versionName launched")
        bugReporter.flushAsync()

        webView = WebView(this)
        setContentView(webView)

        webView.settings.apply {
            javaScriptEnabled = true
            domStorageEnabled = true
            allowFileAccess = true
            allowContentAccess = true
            loadWithOverviewMode = true
            useWideViewPort = true
            builtInZoomControls = false
        }
        webView.webViewClient = WebViewClient()
        webView.webChromeClient = object : WebChromeClient() {
            override fun onConsoleMessage(message: ConsoleMessage?): Boolean {
                if (message != null) {
                    val line = "${message.sourceId()}:${message.lineNumber()} ${message.message()}"
                    if (::bugReporter.isInitialized) {
                        bugReporter.addLog(line)
                        if (message.messageLevel() == ConsoleMessage.MessageLevel.ERROR) {
                            bugReporter.report("ERROR", "WebView console error", line)
                        }
                    }
                }
                return super.onConsoleMessage(message)
            }

            override fun onShowFileChooser(
                view: WebView?,
                callback: ValueCallback<Array<Uri>>?,
                params: FileChooserParams?
            ): Boolean {
                filePathCallback?.onReceiveValue(null)
                filePathCallback = callback
                val intent = params?.createIntent() ?: Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
                    addCategory(Intent.CATEGORY_OPENABLE)
                    type = "*/*"
                }
                return try {
                    @Suppress("DEPRECATION")
                    startActivityForResult(intent, REQUEST_FILE_CHOOSER)
                    true
                } catch (e: Exception) {
                    filePathCallback = null
                    false
                }
            }
        }
        webView.addJavascriptInterface(PoserBridge(), "AvatarPoser")
        webView.loadUrl("file:///android_asset/poser.html")
    }

    @Deprecated("File chooser result for the WebView")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode != REQUEST_FILE_CHOOSER) return
        val callback = filePathCallback
        filePathCallback = null
        if (callback == null) return
        if (resultCode != RESULT_OK) {
            callback.onReceiveValue(null)
            return
        }
        val clip = data?.clipData
        when {
            clip != null -> {
                val uris = Array(clip.itemCount) { i -> clip.getItemAt(i).uri }
                callback.onReceiveValue(uris)
            }
            data?.data != null -> callback.onReceiveValue(arrayOf(data.data!!))
            else -> callback.onReceiveValue(null)
        }
    }

    override fun onDestroy() {
        if (::webView.isInitialized) webView.destroy()
        super.onDestroy()
    }

    /** Methods the poser page calls as window.AvatarPoser.* */
    inner class PoserBridge {

        /** Save a UTF-8 text file (pose JSON) into Downloads. */
        @JavascriptInterface
        fun saveText(filename: String, text: String) {
            saveToDownloads(filename, text.toByteArray(Charsets.UTF_8), "application/json")
        }

        /** Save a base64 payload (PNG snapshot, data-URL prefix ok) into Downloads. */
        @JavascriptInterface
        fun saveBase64(filename: String, base64: String, mime: String) {
            try {
                val bytes = Base64.decode(base64.substringAfter(","), Base64.DEFAULT)
                saveToDownloads(filename, bytes, mime)
            } catch (e: Exception) {
                toast("Save failed: ${e.message}")
            }
        }

        /** Page JS error (window.onerror / unhandledrejection in poser.html). */
        @JavascriptInterface
        fun reportError(title: String, detail: String) {
            try {
                bugReporter.report("ERROR", title, detail)
            } catch (e: Exception) {
                Log.w("AvatarPoser", "reportError failed", e)
            }
        }

        /** The page's "Report bug" button: a user-filed report. */
        @JavascriptInterface
        fun reportBug(title: String, detail: String) {
            try {
                bugReporter.report("MANUAL", title, detail)
                toast("Bug report queued — it sends itself in the background. Thank you!")
            } catch (e: Exception) {
                toast("Could not queue the bug report")
            }
        }

        @JavascriptInterface
        fun toast(message: String) {
            runOnUiThread {
                Toast.makeText(this@MainActivity, message, Toast.LENGTH_SHORT).show()
            }
        }
    }

    private fun saveToDownloads(filename: String, bytes: ByteArray, mime: String) {
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                val values = ContentValues().apply {
                    put(MediaStore.Downloads.DISPLAY_NAME, filename)
                    put(MediaStore.Downloads.MIME_TYPE, mime)
                    put(MediaStore.Downloads.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS)
                }
                val uri = contentResolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
                    ?: throw IllegalStateException("MediaStore insert failed")
                contentResolver.openOutputStream(uri)?.use { it.write(bytes) }
                    ?: throw IllegalStateException("Could not open output stream")
            } else {
                val dir = getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS)
                    ?: File(filesDir, "Downloads").apply { mkdirs() }
                FileOutputStream(File(dir, filename)).use { it.write(bytes) }
            }
            runOnUiThread {
                Toast.makeText(this, "Saved $filename to Downloads", Toast.LENGTH_SHORT).show()
            }
        } catch (e: Exception) {
            if (::bugReporter.isInitialized) {
                bugReporter.captureThrowable("ERROR", "Save to Downloads failed: $filename", e)
                bugReporter.flushAsync()
            }
            runOnUiThread {
                Toast.makeText(this, "Save failed: ${e.message}", Toast.LENGTH_LONG).show()
            }
        }
    }

    companion object {
        private const val REQUEST_FILE_CHOOSER = 1001
    }
}
