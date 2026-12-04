package app.avatarposer

import android.annotation.SuppressLint
import android.app.Activity
import android.app.AlertDialog
import android.content.ContentValues
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.res.ColorStateList
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.Outline
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Environment
import android.provider.MediaStore
import android.util.Base64
import android.util.Log
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.ViewOutlineProvider
import android.view.WindowInsets
import android.webkit.ConsoleMessage
import android.webkit.JavascriptInterface
import android.webkit.RenderProcessGoneDetail
import android.webkit.ValueCallback
import android.webkit.WebChromeClient
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.Button
import android.widget.ImageButton
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import androidx.webkit.WebViewAssetLoader
import org.json.JSONObject
import java.io.ByteArrayInputStream
import java.io.File
import java.io.FileOutputStream

/**
 * Avatar Poser — native Android shell around the three.js poser page in
 * assets/poser.html.
 *
 * Native responsibilities:
 *  - Loads common character poses from assets/poses.json and displays them
 *    in a RecyclerView in the main layout alongside a categorized dialog.
 *  - Communicates bidirectionally with the three.js layer inside WebView
 *    via evaluateJavascript (AvatarPoserApp.*) and PoserBridge (@JavascriptInterface).
 *  - WebChromeClient file chooser for GLB/glTF/BVH/JSON files.
 *  - MediaStore / Downloads export bridge for pose JSON and PNG snapshots.
 */
class MainActivity : Activity() {

    private lateinit var webView: WebView
    private lateinit var activePoseLabel: TextView
    private lateinit var poseRecyclerView: RecyclerView
    private lateinit var emptyFavoritesText: TextView
    private lateinit var favoritesFilterButton: ImageButton
    private lateinit var poseAdapter: PoseAdapter
    private lateinit var favoriteStore: FavoritePosesStore

    private var filePathCallback: ValueCallback<Array<Uri>>? = null
    private var posesJsonRaw: String = """{"version":1,"poses":[]}"""
    private var posePresets: List<PosePreset> = emptyList()
    private var favoritePoseIds: Set<String> = emptySet()
    private var showFavoritesOnly: Boolean = false
    private var activePoseId: String = ""
    private var isEngineReady: Boolean = false
    private var pendingPoseJson: String? = null
    private var pendingResetPose: Boolean = false

    data class PosePreset(
        val id: String,
        val name: String,
        val category: String,
        val description: String,
        val rawJson: String,
        val thumbnail: Bitmap
    )

    @SuppressLint("SetJavaScriptEnabled")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        favoriteStore = FavoritePosesStore(this)
        favoritePoseIds = favoriteStore.getFavoriteIds()
        loadLocalPoses()
        setupColorsForSystemBars()
        setContentView(R.layout.activity_main)

        val rootContainer = findViewById<View>(R.id.rootContainer)
        rootContainer.setOnApplyWindowInsetsListener { view, insets ->
            val (top, bottom, left, right) = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                val sys = insets.getInsets(WindowInsets.Type.systemBars())
                listOf(sys.top, sys.bottom, sys.left, sys.right)
            } else {
                @Suppress("DEPRECATION")
                listOf(
                    insets.systemWindowInsetTop,
                    insets.systemWindowInsetBottom,
                    insets.systemWindowInsetLeft,
                    insets.systemWindowInsetRight
                )
            }
            view.setPadding(left, top, right, bottom)
            insets
        }

        webView = findViewById(R.id.poserWebView)
        activePoseLabel = findViewById(R.id.activePoseLabel)
        poseRecyclerView = findViewById(R.id.poseRecyclerView)
        emptyFavoritesText = findViewById(R.id.emptyFavoritesText)
        favoritesFilterButton = findViewById(R.id.favoritesFilterButton)

        val resetButton = findViewById<Button>(R.id.resetPoseButton)
        val allPosesButton = findViewById<Button>(R.id.allPosesButton)
        resetButton.background = pillDrawable(COLOR_CHIP)
        allPosesButton.background = pillDrawable(COLOR_ACCENT)
        resetButton.setOnClickListener { resetPoseInThreeJs() }
        allPosesButton.setOnClickListener { showAllPosesDialog() }
        favoritesFilterButton.setOnClickListener {
            showFavoritesOnly = !showFavoritesOnly
            refreshPoseListUi()
        }

        activePoseLabel.text = getString(R.string.poses_header_count, posePresets.size)

        poseAdapter = PoseAdapter(
            onPoseSelected = { pose -> applyPoseToThreeJs(pose) },
            onFavoriteToggled = { pose -> togglePoseFavorite(pose) }
        )
        poseRecyclerView.apply {
            layoutManager = LinearLayoutManager(this@MainActivity, LinearLayoutManager.HORIZONTAL, false)
            adapter = poseAdapter
        }
        poseAdapter.setFavoritePoseIds(favoritePoseIds)
        refreshPoseListUi()

        configureWebView()
        webView.loadUrl(ASSET_BASE_URL + "poser.html")
    }

    private fun setupColorsForSystemBars() {
        @Suppress("DEPRECATION")
        window.statusBarColor = COLOR_BG_DARK
        @Suppress("DEPRECATION")
        window.navigationBarColor = COLOR_SURFACE
    }

    private fun loadLocalPoses() {
        try {
            posesJsonRaw = assets.open("poses.json").bufferedReader().use { it.readText() }
            val rootObj = JSONObject(posesJsonRaw)
            val arr = rootObj.optJSONArray("poses") ?: return
            val list = mutableListOf<PosePreset>()
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                val id = obj.optString("id").ifBlank { "pose_$i" }
                val name = obj.optString("name").ifBlank { id }
                val category = obj.optString("category", "General")
                val description = obj.optString("description", "")
                val rawJson = obj.toString()
                val thumbnail = PoseThumbnailGenerator.generateThumbnail(rawJson, dp(48).coerceAtLeast(96))
                list.add(
                    PosePreset(
                        id = id,
                        name = name,
                        category = category,
                        description = description,
                        rawJson = rawJson,
                        thumbnail = thumbnail
                    )
                )
            }
            posePresets = list
        } catch (e: Exception) {
            Toast.makeText(this, "Could not load poses.json: ${e.message}", Toast.LENGTH_LONG).show()
        }
    }

    @SuppressLint("SetJavaScriptEnabled")
    private fun configureWebView() {
        val isDebuggable = (applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE) != 0
        if (isDebuggable) {
            WebView.setWebContentsDebuggingEnabled(true)
        }

        val assetLoader = WebViewAssetLoader.Builder()
            .addPathHandler("/assets/", WebViewAssetLoader.AssetsPathHandler(this))
            .build()

        webView.setLayerType(View.LAYER_TYPE_HARDWARE, null)
        webView.settings.apply {
            javaScriptEnabled = true
            domStorageEnabled = true
            allowFileAccess = false
            allowContentAccess = true
            loadWithOverviewMode = true
            useWideViewPort = true
            builtInZoomControls = false
            mediaPlaybackRequiresUserGesture = false
        }
        webView.webViewClient = object : WebViewClient() {
            override fun shouldInterceptRequest(
                view: WebView?,
                request: WebResourceRequest
            ): WebResourceResponse? {
                if (request.url.path == "/favicon.ico") {
                    return WebResourceResponse(
                        "image/x-icon",
                        null,
                        204,
                        "No Content",
                        emptyMap(),
                        ByteArrayInputStream(ByteArray(0))
                    )
                }
                return assetLoader.shouldInterceptRequest(request.url)
            }

            override fun onPageFinished(view: WebView?, url: String?) {
                super.onPageFinished(view, url)
                val quoted = JSONObject.quote(posesJsonRaw)
                view?.evaluateJavascript(
                    "window.AvatarPoserApp && window.AvatarPoserApp.loadPosesFromNative($quoted);",
                    null
                )
            }

            override fun onReceivedError(
                view: WebView?,
                request: WebResourceRequest?,
                error: WebResourceError?
            ) {
                super.onReceivedError(view, request, error)
                val urlStr = request?.url?.toString().orEmpty()
                val desc = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                    error?.description?.toString().orEmpty()
                } else {
                    "Unknown WebView error"
                }
                Log.e(TAG_WEBVIEW, "WebView resource error ($urlStr): $desc")
            }

            override fun onRenderProcessGone(
                view: WebView?,
                detail: RenderProcessGoneDetail?
            ): Boolean {
                Log.e(TAG_WEBVIEW, "WebView render process gone (didCrash=${detail?.didCrash()})")
                isEngineReady = false
                Toast.makeText(
                    this@MainActivity,
                    "3D view reset after graphics interruption",
                    Toast.LENGTH_SHORT
                ).show()
                return true
            }
        }
        webView.webChromeClient = object : WebChromeClient() {
            override fun onConsoleMessage(consoleMessage: ConsoleMessage): Boolean {
                val msg = "${consoleMessage.message()} (${consoleMessage.sourceId()}:${consoleMessage.lineNumber()})"
                when (consoleMessage.messageLevel()) {
                    ConsoleMessage.MessageLevel.ERROR -> {
                        Log.e(TAG_WEBVIEW, msg)
                    }
                    ConsoleMessage.MessageLevel.WARNING -> {
                        Log.w(TAG_WEBVIEW, msg)
                    }
                    else -> {
                        Log.d(TAG_WEBVIEW, msg)
                    }
                }
                return true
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
    }

    private fun pillDrawable(fillColor: Int): RippleDrawable {
        val shape = GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = dp(10).toFloat()
            setColor(fillColor)
        }
        return RippleDrawable(ColorStateList.valueOf(COLOR_RIPPLE), shape, null)
    }

    private fun applyPoseToThreeJs(pose: PosePreset) {
        updateActivePoseUi(pose.id, pose.name)
        if (!isEngineReady) {
            pendingPoseJson = pose.rawJson
            pendingResetPose = false
            return
        }
        val js = "window.AvatarPoserApp && window.AvatarPoserApp.applyPoseData(${pose.rawJson});"
        webView.evaluateJavascript(js, null)
    }

    private fun resetPoseInThreeJs() {
        updateActivePoseUi("bind_t_pose", "T-Pose")
        if (!isEngineReady) {
            pendingPoseJson = null
            pendingResetPose = true
            return
        }
        webView.evaluateJavascript("window.AvatarPoserApp && window.AvatarPoserApp.resetPose();", null)
    }

    private fun togglePoseFavorite(pose: PosePreset) {
        favoritePoseIds = favoriteStore.toggleFavorite(pose.id)
        poseAdapter.setFavoritePoseIds(favoritePoseIds)
        if (showFavoritesOnly) {
            refreshPoseListUi()
        }
    }

    private fun refreshPoseListUi() {
        favoritesFilterButton.background = pillDrawable(
            if (showFavoritesOnly) COLOR_ACCENT else COLOR_CHIP
        )
        favoritesFilterButton.setImageResource(
            if (showFavoritesOnly) R.drawable.ic_star_filled else R.drawable.ic_star_outline
        )
        favoritesFilterButton.imageTintList = ColorStateList.valueOf(
            if (showFavoritesOnly) COLOR_FAVORITE_ACTIVE else COLOR_TEXT_SECONDARY
        )

        val visiblePoses = if (showFavoritesOnly) {
            posePresets.filter { favoritePoseIds.contains(it.id) }
        } else {
            posePresets
        }
        poseAdapter.submitPoses(visiblePoses)
        val isEmptyFavs = showFavoritesOnly && visiblePoses.isEmpty()
        emptyFavoritesText.visibility = if (isEmptyFavs) View.VISIBLE else View.GONE
        poseRecyclerView.visibility = if (isEmptyFavs) View.GONE else View.VISIBLE
    }

    private fun updateActivePoseUi(poseId: String, poseName: String) {
        activePoseId = poseId
        activePoseLabel.text = if (poseName.isNotBlank()) {
            getString(R.string.poses_header_active, poseName)
        } else {
            getString(R.string.poses_header_count, posePresets.size)
        }
        val selectedIndex = poseAdapter.setSelectedPoseId(poseId)
        if (selectedIndex >= 0) {
            poseRecyclerView.smoothScrollToPosition(selectedIndex)
        }
    }

    private fun showAllPosesDialog() {
        if (posePresets.isEmpty()) {
            Toast.makeText(this, "No poses available", Toast.LENGTH_SHORT).show()
            return
        }

        val container = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(COLOR_SURFACE)
            setPadding(dp(16), dp(12), dp(16), dp(12))
        }

        lateinit var dialog: AlertDialog
        val grouped = posePresets.groupBy { it.category }
        val thumbCorner = dp(8).toFloat()

        grouped.forEach { (category, poses) ->
            val catTitle = TextView(this).apply {
                text = category.uppercase()
                setTextColor(COLOR_CATEGORY)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
                typeface = Typeface.DEFAULT_BOLD
                setPadding(dp(4), dp(10), dp(4), dp(6))
            }
            container.addView(catTitle)

            poses.forEach { pose ->
                val itemRow = LinearLayout(this).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER_VERTICAL
                    minimumHeight = dp(56)
                    setPadding(dp(10), dp(8), dp(12), dp(8))
                    background = pillDrawable(
                        if (pose.id == activePoseId) COLOR_ACCENT else COLOR_CHIP
                    )
                    contentDescription = "Select ${pose.name} pose"
                    isClickable = true
                    isFocusable = true
                    layoutParams = LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.WRAP_CONTENT
                    ).apply {
                        bottomMargin = dp(8)
                    }
                    setOnClickListener {
                        applyPoseToThreeJs(pose)
                        dialog.dismiss()
                    }
                }

                val thumbView = ImageView(this).apply {
                    setImageBitmap(pose.thumbnail)
                    scaleType = ImageView.ScaleType.CENTER_CROP
                    contentDescription = null
                    outlineProvider = object : ViewOutlineProvider() {
                        override fun getOutline(view: View, outline: Outline) {
                            outline.setRoundRect(0, 0, view.width, view.height, thumbCorner)
                        }
                    }
                    clipToOutline = true
                    layoutParams = LinearLayout.LayoutParams(dp(48), dp(48)).apply {
                        marginEnd = dp(12)
                    }
                }
                itemRow.addView(thumbView)

                val textCol = LinearLayout(this).apply {
                    orientation = LinearLayout.VERTICAL
                    layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
                }

                val nameTv = TextView(this).apply {
                    text = pose.name
                    setTextColor(Color.WHITE)
                    setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f)
                    typeface = Typeface.DEFAULT_BOLD
                }
                textCol.addView(nameTv)

                if (pose.description.isNotBlank()) {
                    val descTv = TextView(this).apply {
                        text = pose.description
                        setTextColor(COLOR_TEXT_SECONDARY)
                        setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
                        setPadding(0, dp(2), 0, 0)
                    }
                    textCol.addView(descTv)
                }

                itemRow.addView(textCol)

                val dialogFavBtn = ImageButton(this).apply {
                    val updateFavVisual = { isFav: Boolean ->
                        setImageResource(if (isFav) R.drawable.ic_star_filled else R.drawable.ic_star_outline)
                        imageTintList = ColorStateList.valueOf(
                            if (isFav) COLOR_FAVORITE_ACTIVE else COLOR_TEXT_SECONDARY
                        )
                        contentDescription = getString(
                            if (isFav) R.string.favorite_remove_desc else R.string.favorite_add_desc,
                            pose.name
                        )
                    }
                    updateFavVisual(favoritePoseIds.contains(pose.id))
                    setBackgroundColor(Color.TRANSPARENT)
                    scaleType = ImageView.ScaleType.CENTER_INSIDE
                    setPadding(dp(12), dp(12), dp(12), dp(12))
                    layoutParams = LinearLayout.LayoutParams(dp(48), dp(48))
                    setOnClickListener {
                        togglePoseFavorite(pose)
                        updateFavVisual(favoritePoseIds.contains(pose.id))
                    }
                }
                itemRow.addView(dialogFavBtn)

                container.addView(itemRow)
            }
        }

        val scroll = ScrollView(this).apply {
            setBackgroundColor(COLOR_SURFACE)
            addView(container)
        }

        dialog = AlertDialog.Builder(this, android.R.style.Theme_Material_Dialog_Alert)
            .setTitle(R.string.dialog_select_pose_title)
            .setView(scroll)
            .setNegativeButton(R.string.dialog_close, null)
            .create()
        dialog.show()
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

        /** Called by poser.html once Three.js + Bento avatar initialization completes. */
        @JavascriptInterface
        fun onEngineReady() {
            runOnUiThread {
                isEngineReady = true
                val quoted = JSONObject.quote(posesJsonRaw)
                webView.evaluateJavascript(
                    "window.AvatarPoserApp && window.AvatarPoserApp.loadPosesFromNative($quoted);",
                    null
                )
                val queuedPose = pendingPoseJson
                pendingPoseJson = null
                if (queuedPose != null) {
                    webView.evaluateJavascript(
                        "window.AvatarPoserApp && window.AvatarPoserApp.applyPoseData($queuedPose);",
                        null
                    )
                } else if (pendingResetPose) {
                    pendingResetPose = false
                    webView.evaluateJavascript(
                        "window.AvatarPoserApp && window.AvatarPoserApp.resetPose();",
                        null
                    )
                }
            }
        }

        /** Return the local poses.json catalog to the three.js WebView layer. */
        @JavascriptInterface
        fun getPresetPosesJson(): String = posesJsonRaw

        /** Sync active pose selection back to the native Android UI when changed in WebView. */
        @JavascriptInterface
        fun onPoseApplied(poseId: String, poseName: String) {
            runOnUiThread {
                updateActivePoseUi(poseId, poseName)
            }
        }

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

    private fun dp(value: Int): Int {
        return TypedValue.applyDimension(
            TypedValue.COMPLEX_UNIT_DIP,
            value.toFloat(),
            resources.displayMetrics
        ).toInt()
    }

    companion object {
        private const val TAG_WEBVIEW = "AvatarPoserWebView"
        private const val ASSET_BASE_URL = "https://appassets.androidplatform.net/assets/"
        private const val REQUEST_FILE_CHOOSER = 1001
        private val COLOR_BG_DARK = Color.parseColor("#14171C")
        private val COLOR_SURFACE = Color.parseColor("#1C2129")
        private val COLOR_CHIP = Color.parseColor("#262D38")
        private val COLOR_ACCENT = Color.parseColor("#2B6CB0")
        private val COLOR_RIPPLE = Color.parseColor("#40FFFFFF")
        private val COLOR_TEXT_SECONDARY = Color.parseColor("#AEB8C4")
        private val COLOR_CATEGORY = Color.parseColor("#9FB4CC")
        private val COLOR_FAVORITE_ACTIVE = Color.parseColor("#FBBF24")
    }
}
