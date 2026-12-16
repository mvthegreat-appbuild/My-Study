package com.example

import android.annotation.SuppressLint
import android.app.Activity
import android.os.Bundle
import android.view.ViewGroup
import android.webkit.JavascriptInterface
import android.webkit.WebResourceRequest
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
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.view.WindowCompat
import com.example.ui.theme.MyApplicationTheme

private const val HOME_ASSET_URL = "file:///android_asset/index.html"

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

@SuppressLint("SetJavaScriptEnabled")
@Composable
fun StudyWebShell(
  onThemeSynced: (Boolean) -> Unit
) {
  var webViewRef by remember { mutableStateOf<WebView?>(null) }
  var canGoBack by remember { mutableStateOf(false) }

  BackHandler(enabled = canGoBack) {
    val wv = webViewRef
    if (wv != null && wv.canGoBack()) {
      wv.goBack()
    }
  }

  Box(
    modifier = Modifier
      .fillMaxSize()
      .background(MaterialTheme.colorScheme.background)
      .windowInsetsPadding(WindowInsets.safeDrawing)
  ) {
    AndroidView(
      modifier = Modifier
        .fillMaxSize()
        .testTag("study_webview"),
      factory = { context ->
        WebView(context).apply {
          layoutParams = ViewGroup.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.MATCH_PARENT
          )
          settings.javaScriptEnabled = true
          settings.domStorageEnabled = true
          settings.defaultTextEncodingName = "UTF-8"
          settings.builtInZoomControls = false
          settings.displayZoomControls = false
          settings.useWideViewPort = true
          settings.loadWithOverviewMode = true
          isVerticalScrollBarEnabled = true
          overScrollMode = WebView.OVER_SCROLL_NEVER
          setBackgroundColor(android.graphics.Color.TRANSPARENT)

          addJavascriptInterface(
            ThemeBridge { dark ->
              post { onThemeSynced(dark) }
            },
            "AndroidThemeSync"
          )

          webViewClient = object : WebViewClient() {
            override fun shouldOverrideUrlLoading(
              view: WebView?,
              request: WebResourceRequest?
            ): Boolean {
              val url = request?.url?.toString() ?: return false
              return !url.startsWith("file:///android_asset/")
            }

            override fun onPageFinished(view: WebView?, url: String?) {
              super.onPageFinished(view, url)
              canGoBack = view?.canGoBack() == true
            }

            override fun doUpdateVisitedHistory(view: WebView?, url: String?, isReload: Boolean) {
              super.doUpdateVisitedHistory(view, url, isReload)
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
      }
    )
  }
}
