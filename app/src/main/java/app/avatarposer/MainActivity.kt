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
 */
class MainActivity : Activity() {

    private lateinit var webView: WebView
    private var filePathCallback: ValueCallback<Array<Uri>>? = null

    @SuppressLint("SetJavaScriptEnabled")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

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
            runOnUiThread {
                Toast.makeText(this, "Save failed: ${e.message}", Toast.LENGTH_LONG).show()
            }
        }
    }

    companion object {
        private const val REQUEST_FILE_CHOOSER = 1001
    }
}
