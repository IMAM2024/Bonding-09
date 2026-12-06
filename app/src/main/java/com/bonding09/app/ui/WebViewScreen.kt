package com.bonding09.app.ui

import android.annotation.SuppressLint
import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import android.provider.MediaStore
import android.view.ViewGroup
import android.webkit.CookieManager
import android.webkit.ValueCallback
import android.webkit.WebChromeClient
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.FileProvider
import androidx.swiperefreshlayout.widget.SwipeRefreshLayout
import com.bonding09.app.util.NetworkMonitor
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@SuppressLint("SetJavaScriptEnabled")
@Composable
fun WebViewScreen(
    initialUrl: String,
    allowedHost: String
) {
    val context = LocalContext.current
    val activity = context as? Activity

    val isOnline by remember(context) {
        NetworkMonitor.observeConnectivity(context)
    }.collectAsState(initial = NetworkMonitor.isOnline(context))

    var currentUrl by rememberSaveable { mutableStateOf(initialUrl) }
    var loadingProgress by remember { mutableIntStateOf(0) }
    var isRefreshing by remember { mutableStateOf(false) }
    var hasPageError by remember { mutableStateOf(!NetworkMonitor.isOnline(context)) }
    var lastBackPressedAt by remember { mutableLongStateOf(0L) }

    var webViewRef by remember { mutableStateOf<WebView?>(null) }
    var swipeRefreshRef by remember { mutableStateOf<SwipeRefreshLayout?>(null) }

    // File upload state for <input type="file">
    var filePathCallback by remember { mutableStateOf<ValueCallback<Array<Uri>>?>(null) }
    var cameraImageUri by remember { mutableStateOf<Uri?>(null) }

    val fileChooserLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult()
    ) { result ->
        val callback = filePathCallback
        filePathCallback = null
        if (callback == null) return@rememberLauncherForActivityResult

        if (result.resultCode == Activity.RESULT_OK) {
            val data = result.data
            val uris: Array<Uri>? = when {
                data?.clipData != null -> {
                    val count = data.clipData!!.itemCount
                    Array(count) { i -> data.clipData!!.getItemAt(i).uri }
                }
                data?.data != null -> arrayOf(data.data!!)
                cameraImageUri != null -> arrayOf(cameraImageUri!!)
                else -> null
            }
            callback.onReceiveValue(uris)
        } else {
            callback.onReceiveValue(null)
        }
        cameraImageUri = null
    }

    // Automatically recover when internet comes back while on error screen
    LaunchedEffect(isOnline) {
        if (isOnline && hasPageError) {
            hasPageError = false
            webViewRef?.loadUrl(currentUrl)
        } else if (!isOnline) {
            isRefreshing = false
            swipeRefreshRef?.isRefreshing = false
            hasPageError = true
        }
    }

    // System Back Button: navigate WebView history or double-tap to exit
    BackHandler(enabled = true) {
        val webView = webViewRef
        if (!hasPageError && webView != null && webView.canGoBack()) {
            webView.goBack()
        } else {
            val now = System.currentTimeMillis()
            if (now - lastBackPressedAt < 2000L) {
                activity?.finish()
            } else {
                lastBackPressedAt = now
                Toast.makeText(
                    context,
                    "Press back again to exit",
                    Toast.LENGTH_SHORT
                ).show()
            }
        }
    }

    DisposableEffect(Unit) {
        onDispose {
            filePathCallback?.onReceiveValue(null)
            filePathCallback = null
            webViewRef?.stopLoading()
            webViewRef?.destroy()
            webViewRef = null
        }
    }

    val primaryColorArgb = MaterialTheme.colorScheme.primary.toArgb()
    val animatedProgress by animateFloatAsState(
        targetValue = (loadingProgress.coerceIn(0, 100)) / 100f,
        label = "webview_progress"
    )

    Box(
        modifier = Modifier
            .fillMaxSize()
            .windowInsetsPadding(WindowInsets.safeDrawing)
    ) {
        if (!hasPageError && isOnline) {
            AndroidView(
                modifier = Modifier.fillMaxSize(),
                factory = { ctx ->
                    val webView = WebView(ctx).apply {
                        layoutParams = ViewGroup.LayoutParams(
                            ViewGroup.LayoutParams.MATCH_PARENT,
                            ViewGroup.LayoutParams.MATCH_PARENT
                        )

                        CookieManager.getInstance().apply {
                            setAcceptCookie(true)
                            setAcceptThirdPartyCookies(this@apply, true)
                        }

                        settings.apply {
                            javaScriptEnabled = true
                            domStorageEnabled = true
                            databaseEnabled = true
                            allowFileAccess = true
                            allowContentAccess = true
                            javaScriptCanOpenWindowsAutomatically = true
                            loadWithOverviewMode = true
                            useWideViewPort = true
                            builtInZoomControls = true
                            displayZoomControls = false
                            mediaPlaybackRequiresUserGesture = false
                            mixedContentMode = WebSettings.MIXED_CONTENT_COMPATIBILITY_MODE
                            cacheMode = WebSettings.LOAD_DEFAULT
                        }

                        webViewClient = object : WebViewClient() {
                            override fun shouldOverrideUrlLoading(
                                view: WebView?,
                                request: WebResourceRequest?
                            ): Boolean {
                                val uri = request?.url ?: return false
                                return handleUrlNavigation(ctx, uri, allowedHost)
                            }

                            override fun onPageStarted(
                                view: WebView?,
                                url: String?,
                                favicon: Bitmap?
                            ) {
                                super.onPageStarted(view, url, favicon)
                                if (!url.isNullOrBlank() && url != "about:blank") {
                                    currentUrl = url
                                }
                                hasPageError = false
                            }

                            override fun onPageFinished(view: WebView?, url: String?) {
                                super.onPageFinished(view, url)
                                isRefreshing = false
                                swipeRefreshRef?.isRefreshing = false
                            }

                            override fun onReceivedError(
                                view: WebView?,
                                request: WebResourceRequest?,
                                error: WebResourceError?
                            ) {
                                super.onReceivedError(view, request, error)
                                if (request?.isForMainFrame == true) {
                                    val errorCode = error?.errorCode ?: 0
                                    val isNetworkFailure = !NetworkMonitor.isOnline(ctx) ||
                                        errorCode == ERROR_HOST_LOOKUP ||
                                        errorCode == ERROR_CONNECT ||
                                        errorCode == ERROR_TIMEOUT ||
                                        errorCode == ERROR_IO
                                    if (isNetworkFailure) {
                                        isRefreshing = false
                                        swipeRefreshRef?.isRefreshing = false
                                        hasPageError = true
                                    }
                                }
                            }
                        }

                        webChromeClient = object : WebChromeClient() {
                            override fun onProgressChanged(view: WebView?, newProgress: Int) {
                                super.onProgressChanged(view, newProgress)
                                loadingProgress = newProgress
                                if (newProgress == 100) {
                                    isRefreshing = false
                                    swipeRefreshRef?.isRefreshing = false
                                }
                            }

                            override fun onShowFileChooser(
                                webView: WebView?,
                                callback: ValueCallback<Array<Uri>>?,
                                fileChooserParams: FileChooserParams?
                            ): Boolean {
                                filePathCallback?.onReceiveValue(null)
                                filePathCallback = callback

                                val acceptTypes = fileChooserParams?.acceptTypes
                                    ?.filter { it.isNotBlank() }
                                    .orEmpty()
                                val wantsImage = acceptTypes.isEmpty() ||
                                    acceptTypes.any { it.startsWith("image") || it == "*/*" }

                                val cameraIntent = if (wantsImage) {
                                    createCameraCaptureIntent(ctx) { uri ->
                                        cameraImageUri = uri
                                    }
                                } else {
                                    null
                                }

                                val contentIntent = fileChooserParams?.createIntent()
                                    ?: Intent(Intent.ACTION_GET_CONTENT).apply {
                                        addCategory(Intent.CATEGORY_OPENABLE)
                                        type = "*/*"
                                    }

                                val chooserIntent = Intent.createChooser(
                                    contentIntent,
                                    "Select File"
                                ).apply {
                                    if (cameraIntent != null) {
                                        putExtra(
                                            Intent.EXTRA_INITIAL_INTENTS,
                                            arrayOf(cameraIntent)
                                        )
                                    }
                                }

                                return try {
                                    fileChooserLauncher.launch(chooserIntent)
                                    true
                                } catch (e: ActivityNotFoundException) {
                                    filePathCallback?.onReceiveValue(null)
                                    filePathCallback = null
                                    cameraImageUri = null
                                    Toast.makeText(
                                        ctx,
                                        "No file picker app available",
                                        Toast.LENGTH_SHORT
                                    ).show()
                                    false
                                }
                            }
                        }

                        loadUrl(currentUrl)
                    }

                    webViewRef = webView

                    SwipeRefreshLayout(ctx).apply {
                        layoutParams = ViewGroup.LayoutParams(
                            ViewGroup.LayoutParams.MATCH_PARENT,
                            ViewGroup.LayoutParams.MATCH_PARENT
                        )
                        setColorSchemeColors(primaryColorArgb)
                        setOnChildScrollUpCallback { _, _ ->
                            webView.scrollY > 0
                        }
                        setOnRefreshListener {
                            if (NetworkMonitor.isOnline(ctx)) {
                                isRefreshing = true
                                webView.reload()
                            } else {
                                isRefreshing = false
                                this.isRefreshing = false
                                hasPageError = true
                            }
                        }
                        addView(webView)
                        swipeRefreshRef = this
                    }
                },
                update = { swipeLayout ->
                    swipeLayout.isRefreshing = isRefreshing
                }
            )

            // Sleek top linear loading progress bar
            AnimatedVisibility(
                visible = loadingProgress in 1..99,
                enter = fadeIn(),
                exit = fadeOut(),
                modifier = Modifier.align(Alignment.TopCenter)
            ) {
                LinearProgressIndicator(
                    progress = { animatedProgress },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(3.dp),
                    color = MaterialTheme.colorScheme.primary,
                    trackColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f),
                    strokeCap = StrokeCap.Butt
                )
            }
        } else {
            NoInternetScreen(
                onRetry = {
                    if (NetworkMonitor.isOnline(context)) {
                        hasPageError = false
                        webViewRef?.loadUrl(currentUrl)
                    } else {
                        Toast.makeText(
                            context,
                            "Still offline. Check your connection.",
                            Toast.LENGTH_SHORT
                        ).show()
                    }
                }
            )
        }
    }
}

private fun handleUrlNavigation(
    context: Context,
    uri: Uri,
    allowedHost: String
): Boolean {
    val scheme = uri.scheme?.lowercase(Locale.ROOT).orEmpty()
    val host = uri.host?.lowercase(Locale.ROOT).orEmpty()

    if (scheme == "about" || scheme == "data" || scheme == "blob") {
        return false
    }

    // Keep Bonding-09 domain URLs inside the in-app WebView
    if ((scheme == "http" || scheme == "https") &&
        (host == allowedHost || host.endsWith(".$allowedHost"))
    ) {
        return false
    }

    // Handle Android intent:// URIs (used by some social/payment buttons)
    if (scheme == "intent") {
        return try {
            val intent = Intent.parseUri(uri.toString(), Intent.URI_INTENT_SCHEME)
            if (intent.resolveActivity(context.packageManager) != null) {
                intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                context.startActivity(intent)
            } else {
                val fallbackUrl = intent.getStringExtra("browser_fallback_url")
                if (!fallbackUrl.isNullOrBlank()) {
                    openExternalUri(context, Uri.parse(fallbackUrl))
                }
            }
            true
        } catch (_: Exception) {
            true
        }
    }

    // Open WhatsApp, Facebook, YouTube, tel:, mailto:, and external sites in external apps
    openExternalUri(context, uri)
    return true
}

private fun openExternalUri(context: Context, uri: Uri) {
    val intent = Intent(Intent.ACTION_VIEW, uri).apply {
        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }
    try {
        context.startActivity(intent)
    } catch (_: ActivityNotFoundException) {
        Toast.makeText(
            context,
            "No installed app can open this link",
            Toast.LENGTH_SHORT
        ).show()
    }
}

private fun createCameraCaptureIntent(
    context: Context,
    onUriCreated: (Uri) -> Unit
): Intent? {
    return try {
        val timeStamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
        val imageDir = File(context.cacheDir, "camera").apply { mkdirs() }
        val photoFile = File.createTempFile("IMG_${timeStamp}_", ".jpg", imageDir)
        val photoUri = FileProvider.getUriForFile(
            context,
            "${context.packageName}.fileprovider",
            photoFile
        )
        onUriCreated(photoUri)
        Intent(MediaStore.ACTION_IMAGE_CAPTURE).apply {
            putExtra(MediaStore.EXTRA_OUTPUT, photoUri)
            addFlags(Intent.FLAG_GRANT_WRITE_URI_PERMISSION)
        }
    } catch (_: Exception) {
        null
    }
}
