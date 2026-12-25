package com.example

import android.annotation.SuppressLint
import android.app.Activity
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.view.ViewGroup
import android.webkit.JavascriptInterface
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.background
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.view.WindowCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.sync.LessonSyncRepository
import com.example.sync.LessonSyncViewModel
import com.example.sync.SyncSettingsDialog
import com.example.ui.theme.MyApplicationTheme
import java.io.FileInputStream

private const val HOME_ASSET_URL = "file:///android_asset/index.html"
private const val ASSET_PREFIX = "file:///android_asset/"

class MainActivity : ComponentActivity() {
  override fun onCreate(savedInstanceState: Bundle?) {
    super.onCreate(savedInstanceState)
    enableEdgeToEdge(
      statusBarStyle = SystemBarStyle.auto(
        android.graphics.Color.TRANSPARENT,
        android.graphics.Color.TRANSPARENT
      ),
      navigationBarStyle = SystemBarStyle.auto(
        android.graphics.Color.TRANSPARENT,
        android.graphics.Color.TRANSPARENT
      )
    )
    setContent {
      val systemDark = isSystemInDarkTheme()
      var isDarkTheme by remember(systemDark) { mutableStateOf(systemDark) }

      MyApplicationTheme(darkTheme = isDarkTheme) {
        val view = LocalView.current
        if (!view.isInEditMode) {
          SideEffect {
            val window = (view.context as? Activity)?.window
            if (window != null) {
              val controller = WindowCompat.getInsetsController(window, view)
              controller.isAppearanceLightStatusBars = !isDarkTheme
              controller.isAppearanceLightNavigationBars = !isDarkTheme
            }
          }
        }
        StudyWebShell(
          onThemeSynced = { dark -> isDarkTheme = dark }
        )
      }
    }
  }
}

private class ThemeBridge(
  private val onChanged: (Boolean) -> Unit
) {
  @JavascriptInterface
  fun onThemeChanged(isDark: Boolean) {
    onChanged(isDark)
  }
}

private class SyncBridge(
  private val onOpenDialog: () -> Unit,
  private val hasConfiguredUrl: () -> Boolean
) {
  @JavascriptInterface
  fun openSyncDialog() {
    onOpenDialog()
  }

  @JavascriptInterface
  fun isSyncConfigured(): Boolean = hasConfiguredUrl()
}

private fun guessMimeType(path: String): Pair<String, String?> {
  val lower = path.lowercase()
  return when {
    lower.endsWith(".html") || lower.endsWith(".htm") -> "text/html" to "UTF-8"
    lower.endsWith(".js") -> "application/javascript" to "UTF-8"
    lower.endsWith(".css") -> "text/css" to "UTF-8"
    lower.endsWith(".json") -> "application/json" to "UTF-8"
    lower.endsWith(".png") -> "image/png" to null
    lower.endsWith(".jpg") || lower.endsWith(".jpeg") -> "image/jpeg" to null
    lower.endsWith(".svg") -> "image/svg+xml" to "UTF-8"
    else -> "application/octet-stream" to null
  }
}

@SuppressLint("SetJavaScriptEnabled")
@Composable
fun StudyWebShell(
  onThemeSynced: (Boolean) -> Unit,
  syncViewModel: LessonSyncViewModel = viewModel()
) {
  val syncState by syncViewModel.uiState.collectAsStateWithLifecycle()
  val snackbarHostState = remember { SnackbarHostState() }

  var webViewRef by remember { mutableStateOf<WebView?>(null) }
  var canGoBack by remember { mutableStateOf(false) }
  var currentUrl by remember { mutableStateOf(HOME_ASSET_URL) }
  var handledReloadToken by remember { mutableIntStateOf(0) }
  var pendingHomeRefresh by remember { mutableStateOf(false) }

  val lifecycleOwner = LocalLifecycleOwner.current
  DisposableEffect(lifecycleOwner) {
    val observer = LifecycleEventObserver { _, event ->
      if (event == Lifecycle.Event.ON_RESUME) {
        syncViewModel.maybeAutoSyncOnResume()
      }
    }
    lifecycleOwner.lifecycle.addObserver(observer)
    onDispose {
      lifecycleOwner.lifecycle.removeObserver(observer)
    }
  }

  LaunchedEffect(syncState.snackbarMessage) {
    val msg = syncState.snackbarMessage
    if (!msg.isNullOrBlank()) {
      snackbarHostState.showSnackbar(msg)
      syncViewModel.consumeSnackbar()
    }
  }

  LaunchedEffect(syncState.reloadToken) {
    if (syncState.reloadToken > handledReloadToken) {
      handledReloadToken = syncState.reloadToken
      val wv = webViewRef
      if (wv != null) {
        val onLessonPage = currentUrl.contains("/lessons/")
        if (onLessonPage) {
          pendingHomeRefresh = true
        } else {
          pendingHomeRefresh = false
          wv.clearCache(true)
          wv.reload()
        }
      }
    }
  }

  BackHandler(enabled = canGoBack) {
    val wv = webViewRef
    if (wv != null && wv.canGoBack()) {
      wv.goBack()
    }
  }

  Scaffold(
    modifier = Modifier
      .fillMaxSize()
      .background(MaterialTheme.colorScheme.background)
      .windowInsetsPadding(WindowInsets.safeDrawing),
    containerColor = MaterialTheme.colorScheme.background,
    snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
    contentWindowInsets = WindowInsets(0, 0, 0, 0)
  ) { innerPadding ->
    Box(
      modifier = Modifier
        .fillMaxSize()
        .padding(innerPadding)
    ) {
      AndroidView(
        modifier = Modifier
          .fillMaxSize()
          .testTag("study_webview"),
        factory = { context ->
          val repo: LessonSyncRepository = syncViewModel.repository
          WebView(context).apply {
            layoutParams = ViewGroup.LayoutParams(
              ViewGroup.LayoutParams.MATCH_PARENT,
              ViewGroup.LayoutParams.MATCH_PARENT
            )
            settings.javaScriptEnabled = true
            settings.domStorageEnabled = true
            settings.defaultTextEncodingName = "UTF-8"
            settings.cacheMode = WebSettings.LOAD_NO_CACHE
            settings.allowContentAccess = false
            settings.setSupportZoom(true)
            settings.builtInZoomControls = true
            settings.displayZoomControls = false
            settings.useWideViewPort = true
            settings.loadWithOverviewMode = true
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
              settings.safeBrowsingEnabled = false
            }
            isVerticalScrollBarEnabled = true
            overScrollMode = WebView.OVER_SCROLL_NEVER
            setBackgroundColor(android.graphics.Color.TRANSPARENT)
            webChromeClient = WebChromeClient()

            addJavascriptInterface(
              ThemeBridge { dark ->
                post { onThemeSynced(dark) }
              },
              "AndroidThemeSync"
            )

            addJavascriptInterface(
              SyncBridge(
                onOpenDialog = { post { syncViewModel.openSyncDialog() } },
                hasConfiguredUrl = { repo.getSavedUrl().isNotBlank() }
              ),
              "AndroidSync"
            )

            webViewClient = object : WebViewClient() {
              override fun shouldInterceptRequest(
                view: WebView?,
                request: WebResourceRequest?
              ): WebResourceResponse? {
                val urlStr = request?.url?.toString() ?: return null
                if (!urlStr.startsWith(ASSET_PREFIX)) return null
                val rawPath = request.url.path ?: return null
                val relPath = Uri.decode(rawPath).removePrefix("/android_asset/")
                val syncedFile = repo.resolveSyncedFile(relPath) ?: return null
                return try {
                  val (mime, encoding) = guessMimeType(relPath)
                  WebResourceResponse(
                    mime,
                    encoding,
                    200,
                    "OK",
                    mapOf("Cache-Control" to "no-store, no-cache, must-revalidate"),
                    FileInputStream(syncedFile)
                  )
                } catch (_: Exception) {
                  null
                }
              }

              override fun shouldOverrideUrlLoading(
                view: WebView?,
                request: WebResourceRequest?
              ): Boolean {
                val url = request?.url?.toString() ?: return false
                return !url.startsWith(ASSET_PREFIX)
              }

              override fun onPageFinished(view: WebView?, url: String?) {
                super.onPageFinished(view, url)
                currentUrl = url ?: HOME_ASSET_URL
                canGoBack = view?.canGoBack() == true
                if (pendingHomeRefresh && !currentUrl.contains("/lessons/")) {
                  pendingHomeRefresh = false
                  view?.clearCache(true)
                  view?.reload()
                }
              }

              override fun doUpdateVisitedHistory(view: WebView?, url: String?, isReload: Boolean) {
                super.doUpdateVisitedHistory(view, url, isReload)
                currentUrl = url ?: HOME_ASSET_URL
                canGoBack = view?.canGoBack() == true
              }
            }

            loadUrl(HOME_ASSET_URL)
            webViewRef = this
          }
        },
        update = { view ->
          webViewRef = view
          canGoBack = view.canGoBack()
        },
        onRelease = { view ->
          view.stopLoading()
          view.destroy()
        }
      )
    }
  }

  if (syncState.showDialog) {
    SyncSettingsDialog(
      state = syncState,
      onDismiss = { syncViewModel.dismissSyncDialog() },
      onSaveAndSync = { url, auto -> syncViewModel.syncNow(url, auto) },
      onResetToBuiltIn = { syncViewModel.resetToBuiltIn() }
    )
  }
}
