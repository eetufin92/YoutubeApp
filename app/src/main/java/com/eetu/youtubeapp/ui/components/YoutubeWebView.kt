package com.eetu.youtubeapp.ui.components

import android.annotation.SuppressLint
import android.app.Activity
import android.app.AlertDialog
import android.content.BroadcastReceiver
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.content.IntentFilter
import android.content.res.Configuration
import android.graphics.Bitmap
import android.graphics.Outline
import android.graphics.Rect
import android.media.AudioManager
import android.media.MediaMetadata
import android.media.session.MediaSession
import android.media.session.PlaybackState
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.os.Message
import android.view.View
import android.view.ViewGroup
import android.view.ViewOutlineProvider
import android.webkit.RenderProcessGoneDetail
import android.webkit.WebChromeClient
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.FrameLayout
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Language
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.SwitchAccount
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.util.lerp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupProperties
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.swiperefreshlayout.widget.SwipeRefreshLayout
import androidx.webkit.WebViewCompat
import androidx.webkit.WebViewFeature
import com.eetu.youtubeapp.MainActivity
import com.eetu.youtubeapp.bridge.AndroidBridge
import com.eetu.youtubeapp.data.AdBlockManager
import com.eetu.youtubeapp.data.YouTubeSettingsManager
import com.eetu.youtubeapp.service.PlaybackService
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.io.ByteArrayInputStream
import kotlin.math.roundToInt

private const val HOME_URL = "https://m.youtube.com"

private fun isYouTubeWatchUrl(url: String?): Boolean = YouTubeUrlRouter.isWatchUrl(url)

private fun isYouTubeBrowseUrl(url: String?): Boolean = YouTubeUrlRouter.isBrowseUrl(url)

@SuppressLint("SetJavaScriptEnabled")
@Composable
fun YoutubeWebView(
    modifier: Modifier = Modifier,
    initialUrl: String = HOME_URL,
    onLoadingStateChanged: (Boolean) -> Unit = {},
    onSkipDetected: (String, Double) -> Unit = { _, _ -> },
    onHighlightDetected: (Double) -> Unit = {},
    onFullscreenStateChanged: (Boolean) -> Unit = {},
    onVideoDimensionsChanged: (Int, Int) -> Unit = { _, _ -> },
    onOpenSettings: () -> Unit = {},
    onOpenBrowserSettings: () -> Unit = {},
    onOpenAdBlockSettings: () -> Unit = {},
    jumpToTimeRequest: Double? = null,
    onJumpToTimeHandled: () -> Unit = {},
    loadUrlRequest: String? = null,
    onUrlLoaded: () -> Unit = {},
    isInPip: Boolean = false,
    windowTransitionVersion: Int = 0
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val youtubeSettingsManager = remember { YouTubeSettingsManager(context) }
    val adBlockManager = remember { AdBlockManager.getInstance(context) }
    val isDark = isSystemInDarkTheme()
    val subtitleSize = youtubeSettingsManager.getSubtitleSize()
    val autoDim = youtubeSettingsManager.getAutoDim()
    val preferredCaptionLang = youtubeSettingsManager.getPreferredCaptionLanguage()

    val startsWithWatch = remember { isYouTubeWatchUrl(initialUrl) }

    var browseWebView by remember { mutableStateOf<WebView?>(null) }
    var watchWebView by remember { mutableStateOf<WebView?>(null) }
    var watchContainer by remember { mutableStateOf<WatchSwipeContainer?>(null) }
    var watchBridgeRef by remember { mutableStateOf<AndroidBridge?>(null) }

    var browseCanGoBack by remember { mutableStateOf(false) }
    var browseCurrentUrl by remember { mutableStateOf(if (startsWithWatch) HOME_URL else initialUrl) }
    var browseScrollY by remember { mutableIntStateOf(0) }
    var browsePivotHeightCssPx by remember { mutableFloatStateOf(0f) }
    var sawAccountAuthFlowAtMs by remember { mutableLongStateOf(0L) }
    var autoSwitchArmedUntilMs by remember { mutableLongStateOf(0L) }

    var watchUrl by remember { mutableStateOf<String?>(if (startsWithWatch) initialUrl else null) }
    var isWatchExpanded by remember { mutableStateOf(startsWithWatch) }
    val collapseProgress = remember { Animatable(if (startsWithWatch) 0f else 1f) }
    var watchTitle by remember { mutableStateOf("") }
    var watchArtist by remember { mutableStateOf("") }
    var watchIsPlaying by remember { mutableStateOf(false) }
    var watchScrollY by remember { mutableIntStateOf(0) }

    val hasActiveWatch by remember { derivedStateOf { watchUrl != null } }

    val isHomePage by remember {
        derivedStateOf { YouTubeUrlRouter.isHomeUrl(browseCurrentUrl) }
    }

    val isAccountOrSettingsPage by remember {
        derivedStateOf {
            val uri = Uri.parse(browseCurrentUrl)
            val isYoutube = uri.host?.contains("youtube.com") == true
            val path = uri.path ?: ""
            isYoutube && (path.startsWith("/select_site") || path.startsWith("/account") ||
                path.startsWith("/feed/you") || path.startsWith("/feed/library"))
        }
    }

    var isFullscreen by remember { mutableStateOf(false) }
    var customViewRef by remember { mutableStateOf<View?>(null) }
    var customViewCallbackRef by remember { mutableStateOf<WebChromeClient.CustomViewCallback?>(null) }

    var skipInfo by remember { mutableStateOf<Pair<String, Double>?>(null) }

    val currentOnSkipDetected by rememberUpdatedState(onSkipDetected)
    val currentOnHighlightDetected by rememberUpdatedState(onHighlightDetected)
    val currentOnOpenSettings by rememberUpdatedState(onOpenSettings)
    val currentOnOpenBrowserSettings by rememberUpdatedState(onOpenBrowserSettings)
    val currentOnOpenAdBlockSettings by rememberUpdatedState(onOpenAdBlockSettings)
    val currentOnVideoDimensionsChanged by rememberUpdatedState(onVideoDimensionsChanged)
    val currentOnFullscreenStateChanged by rememberUpdatedState(onFullscreenStateChanged)

    val noticeDuration = remember { youtubeSettingsManager.getNoticeDuration() }

    fun guardActiveVideoTransition(targetWebView: WebView? = watchWebView) {
        val wv = targetWebView ?: return
        wv.evaluateJavascript("if(window._sb_guardTransition) window._sb_guardTransition(2400);", null)
        wv.postDelayed({
            wv.evaluateJavascript("if(window._sb_resumeIfNeeded) window._sb_resumeIfNeeded();", null)
        }, 160)
        wv.postDelayed({
            wv.evaluateJavascript("if(window._sb_resumeIfNeeded) window._sb_resumeIfNeeded();", null)
        }, 480)
        wv.postDelayed({
            wv.evaluateJavascript("if(window._sb_resumeIfNeeded) window._sb_resumeIfNeeded();", null)
        }, 900)
    }

    fun openWatchVideo(url: String) {
        browseWebView?.evaluateJavascript("if(window._sb_pauseBrowseVideos) window._sb_pauseBrowseVideos();", null)
        if (url == watchUrl && hasActiveWatch) {
            isWatchExpanded = true
            watchWebView?.evaluateJavascript("if(window._sb_setMiniplayerMode) window._sb_setMiniplayerMode(false);", null)
            scope.launch {
                collapseProgress.animateTo(0f, spring(dampingRatio = 0.85f, stiffness = 420f))
            }
            return
        }
        watchBridgeRef?.resetWatchState()
        watchUrl = url
        isWatchExpanded = true
        watchTitle = ""
        watchArtist = ""
        watchIsPlaying = false
        watchScrollY = 0
        watchWebView?.evaluateJavascript(
            "window._sb_user_paused = false; if(window._sb_setMiniplayerMode) window._sb_setMiniplayerMode(false);",
            null
        )
        watchWebView?.loadUrl(url)
        scope.launch {
            collapseProgress.animateTo(0f, tween(260))
        }
    }

    fun minimizeWatch() {
        if (!hasActiveWatch) return
        isWatchExpanded = false
        watchWebView?.evaluateJavascript("if(window._sb_setMiniplayerMode) window._sb_setMiniplayerMode(true);", null)
        scope.launch {
            collapseProgress.animateTo(1f, spring(dampingRatio = 0.85f, stiffness = 420f))
        }
    }

    fun expandWatch() {
        if (!hasActiveWatch) return
        isWatchExpanded = true
        watchWebView?.evaluateJavascript("if(window._sb_setMiniplayerMode) window._sb_setMiniplayerMode(false);", null)
        scope.launch {
            collapseProgress.animateTo(0f, spring(dampingRatio = 0.85f, stiffness = 420f))
        }
    }

    fun dismissWatch() {
        if (isFullscreen) {
            customViewCallbackRef?.onCustomViewHidden()
        }
        watchWebView?.evaluateJavascript(
            "window._sb_user_paused = true; if(window._sb_setMiniplayerMode) window._sb_setMiniplayerMode(false); if(window._sb_resetVideoZoom) window._sb_resetVideoZoom(); var v = document.querySelector('video'); if(v) v.pause();",
            null
        )
        watchWebView?.loadUrl("about:blank")
        watchWebView?.clearHistory()
        watchBridgeRef?.resetWatchState()
        watchUrl = null
        isWatchExpanded = false
        watchIsPlaying = false
        watchScrollY = 0
        watchTitle = ""
        watchArtist = ""
        MainActivity.currentIsPlaying = false
        PlaybackService.stop(context)
        scope.launch {
            collapseProgress.snapTo(1f)
        }
    }

    fun isAccountAuthUrl(url: String?): Boolean = YouTubeUrlRouter.isAccountAuthUrl(url)

    fun isPostSwitchLandingUrl(url: String?): Boolean = YouTubeUrlRouter.isPostSwitchLandingUrl(url)

    fun closeContainersForAccountSwitch(reloadBrowseHome: Boolean = false) {
        dismissWatch()
        browseWebView?.evaluateJavascript("if(window._sb_pauseBrowseVideos) window._sb_pauseBrowseVideos();", null)
        if (reloadBrowseHome) {
            browseWebView?.clearHistory()
            browseCanGoBack = false
            browseWebView?.loadUrl(HOME_URL)
        }
    }

    fun startSwitchAccountFlow() {
        val wv = browseWebView ?: return
        closeContainersForAccountSwitch(reloadBrowseHome = false)
        sawAccountAuthFlowAtMs = 0L
        autoSwitchArmedUntilMs = System.currentTimeMillis() + 8000L
        val current = wv.url ?: ""
        if (current.contains("/select_site")) {
            wv.evaluateJavascript("if(window._sb_armSwitchAccount) window._sb_armSwitchAccount();", null)
        } else {
            wv.loadUrl("$HOME_URL/select_site")
        }
    }

    fun openBrowseFromWatch(url: String) {
        if (!hasActiveWatch || !isWatchExpanded) return
        val wantsHome = YouTubeUrlRouter.isHomeUrl(url)
        val bv = browseWebView
        if (wantsHome && isHomePage) {
            if (browseScrollY > 0) {
                bv?.evaluateJavascript("window.scrollTo({top: 0, behavior: 'smooth'});", null)
            }
            minimizeWatch()
            return
        }
        if (wantsHome && bv != null && browseCurrentUrl.contains("youtube.com") &&
            !browseCurrentUrl.contains("/select_site") && !browseCurrentUrl.contains("/account")
        ) {
            bv.evaluateJavascript(
                """
                (function() {
                    var homeBtn = document.querySelector(
                        'ytm-pivot-bar-item-renderer a[href="/"], ' +
                        'ytm-pivot-bar-item-renderer [tab-identifier="FEwhat_to_watch"], ' +
                        'ytm-home-logo a, ytm-home-logo button, #home-icon, .mobile-topbar-header-endpoint, ytm-home-logo'
                    );
                    if (homeBtn && homeBtn.getBoundingClientRect().width > 0) {
                        homeBtn.click();
                        return true;
                    }
                    return false;
                })();
                """.trimIndent()
            ) { handled ->
                if (handled != "true") {
                    bv.loadUrl(url)
                }
            }
            minimizeWatch()
            return
        }
        bv?.loadUrl(url)
        minimizeWatch()
    }

    val mediaSession = remember {
        MediaSession(context, "YoutubeApp").apply {
            setCallback(object : MediaSession.Callback() {
                override fun onPlay() {
                    watchWebView?.evaluateJavascript(
                        "window._sb_user_paused = false; if(window._sb_player) { window._sb_player.play(); }",
                        null
                    )
                }

                override fun onPause() {
                    watchWebView?.evaluateJavascript(
                        "window._sb_user_paused = true; if(window._sb_player) { window._sb_player.pause(); }",
                        null
                    )
                }

                override fun onSkipToNext() {
                    watchWebView?.evaluateJavascript(
                        "document.querySelector('.ytp-next-button')?.click() || document.querySelector('.ytm-next-button')?.click()",
                        null
                    )
                }

                override fun onSkipToPrevious() {
                    watchWebView?.evaluateJavascript("window.history.back()", null)
                }
            })
            isActive = true
        }
    }

    DisposableEffect(Unit) {
        onDispose {
            mediaSession.isActive = false
            mediaSession.release()
            PlaybackService.stop(context)
        }
    }

    LaunchedEffect(hasActiveWatch, isWatchExpanded, watchUrl, browseCurrentUrl) {
        MainActivity.hasActiveWatch = hasActiveWatch
        MainActivity.currentUrl = if (isWatchExpanded && watchUrl != null) watchUrl!! else browseCurrentUrl
        if (!hasActiveWatch) {
            mediaSession.setMetadata(null)
            mediaSession.setPlaybackState(
                PlaybackState.Builder()
                    .setState(PlaybackState.STATE_STOPPED, 0L, 1.0f)
                    .build()
            )
        }
    }

    // Pause background miniplayer if user opens Shorts in Browse so audio never clashes
    LaunchedEffect(browseCurrentUrl, hasActiveWatch, isWatchExpanded) {
        if (browseCurrentUrl.contains("/shorts") && hasActiveWatch && !isWatchExpanded && watchIsPlaying) {
            watchWebView?.evaluateJavascript(
                "window._sb_user_paused = true; var v = document.querySelector('video'); if(v && !v.paused) v.pause();",
                null
            )
        }
    }

    val noisyAudioReceiver = remember {
        object : BroadcastReceiver() {
            override fun onReceive(context: Context, intent: Intent) {
                if (intent.action == AudioManager.ACTION_AUDIO_BECOMING_NOISY) {
                    val pauseJs = "window._sb_user_paused = true; if(window._sb_player) { window._sb_player.pause(); } else { document.querySelector('video')?.pause(); }"
                    watchWebView?.evaluateJavascript(pauseJs, null)
                    browseWebView?.evaluateJavascript(pauseJs, null)
                }
            }
        }
    }

    DisposableEffect(Unit) {
        val filter = IntentFilter(AudioManager.ACTION_AUDIO_BECOMING_NOISY)
        context.registerReceiver(noisyAudioReceiver, filter)
        onDispose {
            context.unregisterReceiver(noisyAudioReceiver)
        }
    }

    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_STOP) {
                if (!MainActivity.isWatchActive) {
                    val pauseJs = "window._sb_user_paused = true; if(window._sb_player) { window._sb_player.pause(); } else { document.querySelector('video')?.pause(); }"
                    watchWebView?.evaluateJavascript(pauseJs, null)
                    browseWebView?.evaluateJavascript(pauseJs, null)
                }
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
        }
    }

    LaunchedEffect(skipInfo) {
        if (skipInfo != null) {
            delay(noticeDuration * 1000L)
            skipInfo = null
        }
    }

    // Re-arm transition pause guard and clean video-only PiP styling when PiP state or tablet window configuration changes
    LaunchedEffect(isInPip, windowTransitionVersion) {
        val target = if (hasActiveWatch) watchWebView else browseWebView
        if (isInPip) {
            target?.evaluateJavascript(
                """
                (function() {
                    if (window._sb_setPipMode) window._sb_setPipMode(true);
                    else window._sb_pip_active = true;
                    if (window._sb_guardTransition) window._sb_guardTransition(2400);
                    if (window._sb_resumeIfNeeded) window._sb_resumeIfNeeded();
                })();
                """.trimIndent(),
                null
            )
            delay(200)
            target?.evaluateJavascript("if(window._sb_resumeIfNeeded) window._sb_resumeIfNeeded();", null)
        } else {
            target?.evaluateJavascript(
                """
                (function() {
                    if (window._sb_setPipMode) window._sb_setPipMode(false);
                    else window._sb_pip_active = false;
                    if (window._sb_guardTransition) window._sb_guardTransition(2000);
                })();
                """.trimIndent(),
                null
            )
            delay(180)
            target?.evaluateJavascript("if(window._sb_resumeIfNeeded) window._sb_resumeIfNeeded();", null)
            delay(350)
            target?.evaluateJavascript("if(window._sb_resumeIfNeeded) window._sb_resumeIfNeeded();", null)
        }
    }

    // Only auto-enter fullscreen on an explicit Portrait -> Landscape rotation while watching
    val configuration = LocalConfiguration.current
    val currentOrientation = configuration.orientation
    var previousOrientation by remember { mutableIntStateOf(currentOrientation) }

    LaunchedEffect(currentOrientation) {
        val rotatedToLandscape =
            previousOrientation == Configuration.ORIENTATION_PORTRAIT &&
                currentOrientation == Configuration.ORIENTATION_LANDSCAPE
        previousOrientation = currentOrientation

        if (rotatedToLandscape && !isFullscreen && hasActiveWatch && isWatchExpanded) {
            watchWebView?.evaluateJavascript(
                """
                (function() {
                    var isFs = document.fullscreenElement || document.webkitFullscreenElement;
                    if (!isFs) {
                        if (window._sb_guardTransition) window._sb_guardTransition(2200);
                        var triggerClick = function(el) {
                            if (!el) return false;
                            el.dispatchEvent(new PointerEvent('pointerdown', {bubbles: true}));
                            el.dispatchEvent(new MouseEvent('mousedown', {bubbles: true}));
                            el.dispatchEvent(new PointerEvent('pointerup', {bubbles: true}));
                            el.dispatchEvent(new MouseEvent('mouseup', {bubbles: true}));
                            el.dispatchEvent(new MouseEvent('click', {bubbles: true}));
                            el.click();
                            return true;
                        };
                        var btn = document.querySelector('.ytp-fullscreen-button, .ytm-fullscreen-button, .fullscreen-icon, button[aria-label*="ullscreen"], button[aria-label*="näyttö"]');
                        if (!btn) {
                            var btns = document.querySelectorAll('button');
                            for(var i=0; i<btns.length; i++) {
                                var c = (btns[i].className || '').toLowerCase();
                                if(c.indexOf('fullscreen') !== -1) { btn = btns[i]; break; }
                            }
                        }
                        if (btn) {
                            triggerClick(btn);
                        }
                    }
                })();
                """.trimIndent(),
                null
            )
        }
    }

    // Back handling: Fullscreen -> Expanded Watch (minimize) -> Browse history
    if (isFullscreen) {
        BackHandler {
            guardActiveVideoTransition(if (hasActiveWatch) watchWebView else browseWebView)
            customViewCallbackRef?.onCustomViewHidden()
        }
    } else if (hasActiveWatch && isWatchExpanded) {
        BackHandler {
            minimizeWatch()
        }
    } else if (browseCanGoBack || isAccountOrSettingsPage) {
        BackHandler {
            autoSwitchArmedUntilMs = 0L
            browseWebView?.let {
                it.evaluateJavascript("window._sb_auto_switch_until = 0;", null)
                if (it.canGoBack()) {
                    it.goBack()
                    it.postDelayed({
                        browseCanGoBack = it.canGoBack()
                        browseCurrentUrl = it.url ?: ""
                    }, 100)
                } else {
                    it.loadUrl(HOME_URL)
                }
            }
        }
    }

    fun configureCommonWebView(
        webView: PersistentWebView,
        isWatchInstance: Boolean,
        swipeRefreshLayout: SwipeRefreshLayout? = null
    ) {
        webView.setBackgroundColor(if (isDark) android.graphics.Color.BLACK else android.graphics.Color.WHITE)
        webView.layoutParams = ViewGroup.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.MATCH_PARENT
        )

        webView.settings.apply {
            javaScriptEnabled = true
            domStorageEnabled = true
            databaseEnabled = true
            setSupportMultipleWindows(false)
            javaScriptCanOpenWindowsAutomatically = true
            allowFileAccess = true
            mediaPlaybackRequiresUserGesture = false

            setSupportZoom(true)
            builtInZoomControls = false
            displayZoomControls = false

            cacheMode = WebSettings.LOAD_DEFAULT
            mixedContentMode = WebSettings.MIXED_CONTENT_COMPATIBILITY_MODE

            val customUA = youtubeSettingsManager.getUserAgent()
            userAgentString = if (customUA.isNotEmpty()) {
                customUA
            } else {
                userAgentString.replace("; wv", "")
            }
        }

        if (WebViewFeature.isFeatureSupported(WebViewFeature.DOCUMENT_START_SCRIPT)) {
            WebViewCompat.addDocumentStartJavaScript(
                webView,
                YouTubeScripts.earlyVisibilityHooksJs(isWatchInstance),
                setOf("https://*.youtube.com", "https://youtube.com")
            )
        }

        val bridge = AndroidBridge(
            context = context,
            webView = webView,
            isWatchInstance = isWatchInstance,
            onSkipDetected = { category, startTime ->
                webView.post {
                    skipInfo = category to startTime
                    currentOnSkipDetected(category, startTime)
                }
            },
            onHighlightDetected = { currentOnHighlightDetected(it) },
            onOpenSettings = { currentOnOpenSettings() },
            onOpenBrowserSettings = { currentOnOpenBrowserSettings() },
            onVideoDimensionsChanged = { w, h -> currentOnVideoDimensionsChanged(w, h) },
            onMetadataChanged = { title, artist ->
                watchTitle = title
                watchArtist = artist
                mediaSession.setMetadata(
                    MediaMetadata.Builder()
                        .putString(MediaMetadata.METADATA_KEY_TITLE, title)
                        .putString(MediaMetadata.METADATA_KEY_ARTIST, artist)
                        .build()
                )
            },
            onPlaybackStateChanged = { isPlaying ->
                watchIsPlaying = isPlaying
                val activity = context.findActivity()
                if (isPlaying) {
                    activity?.window?.addFlags(android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                } else {
                    activity?.window?.clearFlags(android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                }
                webView.keepScreenOn = isPlaying
                customViewRef?.keepScreenOn = isPlaying
                val state = if (isPlaying) PlaybackState.STATE_PLAYING else PlaybackState.STATE_PAUSED
                mediaSession.setPlaybackState(
                    PlaybackState.Builder()
                        .setState(state, PlaybackState.PLAYBACK_POSITION_UNKNOWN, 1.0f)
                        .setActions(
                            PlaybackState.ACTION_PLAY or
                                PlaybackState.ACTION_PAUSE or
                                PlaybackState.ACTION_PLAY_PAUSE or
                                PlaybackState.ACTION_SKIP_TO_NEXT or
                                PlaybackState.ACTION_SKIP_TO_PREVIOUS
                        )
                        .build()
                )
            },
            onScrollChanged = { y ->
                if (!isWatchInstance) {
                    browseScrollY = y
                } else {
                    watchScrollY = y
                }
            },
            onNavigationStateChanged = {
                if (!isWatchInstance) {
                    browseCanGoBack = webView.canGoBack()
                    browseCurrentUrl = webView.url ?: ""
                } else {
                    webView.evaluateJavascript("if(window.resetDimTimer) window.resetDimTimer();", null)
                }
            },
            onOpenVideoRequested = { url -> openWatchVideo(url) },
            onOpenBrowseRequested = { url -> openBrowseFromWatch(url) },
            onPlayerRectChanged = { left, top, right, bottom, modalOpen ->
                watchContainer?.updatePlayerRectCss(left, top, right, bottom, modalOpen)
            },
            onPivotBarHeightChanged = { heightCssPx ->
                browsePivotHeightCssPx = heightCssPx
            },
            onMinimizeRequested = { minimizeWatch() },
            onAccountSwitchStageChanged = { stage ->
                when (stage) {
                    0 -> {
                        sawAccountAuthFlowAtMs = 0L
                        autoSwitchArmedUntilMs = 0L
                    }
                    1 -> closeContainersForAccountSwitch(reloadBrowseHome = false)
                    2 -> {
                        sawAccountAuthFlowAtMs = System.currentTimeMillis()
                        closeContainersForAccountSwitch(reloadBrowseHome = false)
                    }
                    3 -> {
                        sawAccountAuthFlowAtMs = 0L
                        autoSwitchArmedUntilMs = 0L
                        closeContainersForAccountSwitch(reloadBrowseHome = true)
                    }
                }
            },
            onSwitchAccountRequested = { startSwitchAccountFlow() }
        )

        if (isWatchInstance) {
            watchBridgeRef = bridge
        }
        webView.addJavascriptInterface(bridge, "AndroidBridge")

        webView.webViewClient = object : WebViewClient() {
            override fun shouldInterceptRequest(
                view: WebView?,
                request: WebResourceRequest?
            ): WebResourceResponse? {
                val requestUrl = request?.url
                if (requestUrl != null) {
                    val host = requestUrl.host
                    val urlString = requestUrl.toString()
                    if (adBlockManager.isUrlBlocked(host, urlString)) {
                        return WebResourceResponse(
                            "text/plain",
                            "UTF-8",
                            204,
                            "No Content",
                            emptyMap(),
                            ByteArrayInputStream(ByteArray(0))
                        )
                    }
                }
                return super.shouldInterceptRequest(view, request)
            }

            override fun onPageStarted(view: WebView?, url: String?, favicon: Bitmap?) {
                super.onPageStarted(view, url, favicon)
                if (!isWatchInstance) {
                    onLoadingStateChanged(true)
                    browseCanGoBack = view?.canGoBack() ?: false
                    if (isAccountAuthUrl(url)) {
                        sawAccountAuthFlowAtMs = System.currentTimeMillis()
                    }
                }
                view?.evaluateJavascript(YouTubeScripts.earlyVisibilityHooksJs(isWatchInstance), null)
                view?.evaluateJavascript("if(window.resetDimTimer) window.resetDimTimer();", null)
                if (url?.contains("youtube.com") == true && adBlockManager.isAdBlockEnabled()) {
                    view?.evaluateJavascript(adBlockManager.getScriptletJs(), null)
                }
            }

            override fun doUpdateVisitedHistory(view: WebView?, url: String?, isReload: Boolean) {
                super.doUpdateVisitedHistory(view, url, isReload)
                if (isWatchInstance) {
                    val activeWatch = watchUrl
                    if (activeWatch != null && url != null && isYouTubeBrowseUrl(url)) {
                        if (isWatchExpanded) {
                            openBrowseFromWatch(url)
                        }
                        if (view != null) {
                            val backList = view.copyBackForwardList()
                            val prevUrl = if (backList.currentIndex > 0) {
                                backList.getItemAtIndex(backList.currentIndex - 1)?.url
                            } else {
                                null
                            }
                            if (view.canGoBack() && isYouTubeWatchUrl(prevUrl)) {
                                view.goBack()
                            } else {
                                view.loadUrl(activeWatch)
                            }
                        }
                    }
                    return
                }
                browseCanGoBack = view?.canGoBack() ?: false
                browseCurrentUrl = url ?: ""
                if (isAccountAuthUrl(url)) {
                    sawAccountAuthFlowAtMs = System.currentTimeMillis()
                    closeContainersForAccountSwitch(reloadBrowseHome = false)
                } else if (sawAccountAuthFlowAtMs > 0L &&
                    (System.currentTimeMillis() - sawAccountAuthFlowAtMs) < 180_000L &&
                    url?.contains("youtube.com") == true
                ) {
                    sawAccountAuthFlowAtMs = 0L
                    autoSwitchArmedUntilMs = 0L
                    val redirectHome = isPostSwitchLandingUrl(url)
                    closeContainersForAccountSwitch(reloadBrowseHome = redirectHome)
                    if (!redirectHome) {
                        view?.clearHistory()
                        browseCanGoBack = false
                    }
                }
            }

            override fun onPageFinished(view: WebView?, url: String?) {
                super.onPageFinished(view, url)
                swipeRefreshLayout?.isRefreshing = false
                if (!isWatchInstance) {
                    onLoadingStateChanged(false)
                    browseCanGoBack = view?.canGoBack() ?: false
                    browseCurrentUrl = url ?: ""
                    if (isAccountAuthUrl(url)) {
                        sawAccountAuthFlowAtMs = System.currentTimeMillis()
                    }
                }
                if (url?.contains("youtube.com") == true) {
                    injectPageScripts(
                        webView = view,
                        isWatchInstance = isWatchInstance,
                        isDark = isDark,
                        subtitleSize = subtitleSize,
                        autoDim = autoDim,
                        preferredLang = preferredCaptionLang,
                        adBlockManager = adBlockManager
                    )
                    if (!isWatchInstance) {
                        val now = System.currentTimeMillis()
                        if (sawAccountAuthFlowAtMs > 0L && (now - sawAccountAuthFlowAtMs) < 180_000L && !isAccountAuthUrl(url)) {
                            sawAccountAuthFlowAtMs = 0L
                            autoSwitchArmedUntilMs = 0L
                            val redirectHome = isPostSwitchLandingUrl(url)
                            closeContainersForAccountSwitch(reloadBrowseHome = redirectHome)
                            if (redirectHome) {
                                return
                            }
                            view?.clearHistory()
                            browseCanGoBack = false
                        }
                        if (autoSwitchArmedUntilMs > now && (url.contains("/select_site") || url.contains("/account"))) {
                            autoSwitchArmedUntilMs = 0L
                            view?.evaluateJavascript("if(window._sb_armSwitchAccount) window._sb_armSwitchAccount();", null)
                        }
                    }
                    if (isWatchInstance && !isWatchExpanded && !isInPip) {
                        view?.evaluateJavascript("if(window._sb_setMiniplayerMode) window._sb_setMiniplayerMode(true);", null)
                    }
                }
            }

            override fun shouldOverrideUrlLoading(view: WebView?, request: WebResourceRequest?): Boolean {
                val targetUrl = request?.url?.toString() ?: return false
                if (request.isForMainFrame) {
                    if (!isWatchInstance && isAccountAuthUrl(targetUrl)) {
                        sawAccountAuthFlowAtMs = System.currentTimeMillis()
                        closeContainersForAccountSwitch(reloadBrowseHome = false)
                    }
                    if (!isWatchInstance && isYouTubeWatchUrl(targetUrl)) {
                        openWatchVideo(targetUrl)
                        return true
                    }
                    if (isWatchInstance && isYouTubeBrowseUrl(targetUrl)) {
                        if (isWatchExpanded) {
                            openBrowseFromWatch(targetUrl)
                        }
                        return true
                    }
                }
                return false
            }

            override fun onRenderProcessGone(view: WebView?, detail: RenderProcessGoneDetail?): Boolean {
                return true
            }

            override fun onReceivedError(
                view: WebView?,
                request: WebResourceRequest?,
                error: WebResourceError?
            ) {
                super.onReceivedError(view, request, error)
                if (request?.isForMainFrame == true) {
                    val failingUrl = request.url?.toString()
                    if (failingUrl == "about:blank") return
                    view?.loadDataWithBaseURL(
                        failingUrl,
                        getErrorHtml(isDark, error?.description?.toString()),
                        "text/html",
                        "UTF-8",
                        failingUrl
                    )
                }
            }

            @Suppress("DEPRECATION")
            override fun onReceivedError(
                view: WebView?,
                errorCode: Int,
                description: String?,
                failingUrl: String?
            ) {
                super.onReceivedError(view, errorCode, description, failingUrl)
                if (failingUrl == "about:blank") return
                view?.loadDataWithBaseURL(
                    failingUrl,
                    getErrorHtml(isDark, description),
                    "text/html",
                    "UTF-8",
                    failingUrl
                )
            }
        }

        webView.webChromeClient = object : WebChromeClient() {
            override fun onShowCustomView(view: View?, callback: CustomViewCallback?) {
                if (customViewRef != null) {
                    callback?.onCustomViewHidden()
                    return
                }

                guardActiveVideoTransition(webView)
                val activity = context.findActivity()
                val contentFrame = activity?.findViewById<FrameLayout>(android.R.id.content)

                view?.apply {
                    setBackgroundColor(android.graphics.Color.BLACK)
                    layoutParams = FrameLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.MATCH_PARENT
                    )
                }

                contentFrame?.addView(view)
                view?.requestFocus()

                customViewRef = view
                customViewCallbackRef = callback
                isFullscreen = true
                currentOnFullscreenStateChanged(true)
            }

            override fun onHideCustomView() {
                guardActiveVideoTransition(webView)

                val activity = context.findActivity()
                val contentFrame = activity?.findViewById<FrameLayout>(android.R.id.content)

                customViewRef?.let { view ->
                    contentFrame?.removeView(view)
                }

                customViewRef = null
                customViewCallbackRef?.onCustomViewHidden()
                customViewCallbackRef = null
                isFullscreen = false
                currentOnFullscreenStateChanged(false)
            }
        }

        webView.setOnLongClickListener {
            val result = webView.hitTestResult
            val type = result.type
            val extra = result.extra

            if (extra != null && (type == WebView.HitTestResult.SRC_ANCHOR_TYPE ||
                    type == WebView.HitTestResult.SRC_IMAGE_ANCHOR_TYPE)
            ) {
                val handler = @SuppressLint("HandlerLeak") object : Handler(Looper.getMainLooper()) {
                    override fun handleMessage(msg: Message) {
                        val url = msg.data.getString("url")
                        val finalUrl = if (!url.isNullOrEmpty()) url else extra
                        showLongPressDialog(context, finalUrl) { targetUrl ->
                            if (isYouTubeWatchUrl(targetUrl)) {
                                openWatchVideo(targetUrl)
                            } else {
                                if (isWatchInstance) openBrowseFromWatch(targetUrl)
                                else webView.loadUrl(targetUrl)
                            }
                        }
                    }
                }
                val msg = handler.obtainMessage()
                webView.requestFocusNodeHref(msg)
                true
            } else if (extra != null && type == WebView.HitTestResult.IMAGE_TYPE) {
                showLongPressDialog(context, extra) { targetUrl ->
                    if (isYouTubeWatchUrl(targetUrl)) {
                        openWatchVideo(targetUrl)
                    } else {
                        if (isWatchInstance) openBrowseFromWatch(targetUrl)
                        else webView.loadUrl(targetUrl)
                    }
                }
                true
            } else {
                false
            }
        }
    }

    BoxWithConstraints(modifier = modifier.fillMaxSize()) {
        val density = LocalDensity.current
        val containerW = constraints.maxWidth.toFloat().coerceAtLeast(1f)
        val containerH = constraints.maxHeight.toFloat().coerceAtLeast(1f)
        val containerWDp = maxWidth
        val containerHDp = maxHeight
        val isTablet = containerWDp >= 600.dp

        val pivotBarDp = if (browsePivotHeightCssPx > 0f) browsePivotHeightCssPx.dp else 0.dp
        val barWidthDp = if (isTablet) 380.dp.coerceAtMost(containerWDp - 32.dp) else (containerWDp - 16.dp).coerceAtLeast(180.dp)
        val barHeightDp = if (isTablet) 72.dp else 64.dp
        val videoWidthDp = if (isTablet) 128.dp else 114.dp
        val videoHeightDp = barHeightDp
        val barOffsetXDp = if (isTablet) (containerWDp - barWidthDp - 16.dp) else 8.dp
        val barOffsetYDp = (containerHDp - pivotBarDp - barHeightDp - if (isTablet) 16.dp else 8.dp).coerceAtLeast(0.dp)

        val progress = collapseProgress.value
        val miniAlpha = ((progress - 0.35f) / 0.65f).coerceIn(0f, 1f)

        // Layer 1: Browse WebView (Home, Search, Subscriptions, Channels, Shorts)
        AndroidView(
            modifier = Modifier.fillMaxSize(),
            factory = { ctx ->
                val swipeLayout = SwipeRefreshLayout(ctx)
                val webView = PersistentWebView(ctx).also { wv ->
                    browseWebView = wv
                    configureCommonWebView(wv, isWatchInstance = false, swipeRefreshLayout = swipeLayout)
                    wv.loadUrl(if (startsWithWatch) HOME_URL else initialUrl)
                }
                swipeLayout.addView(webView)
                swipeLayout.setOnRefreshListener { webView.reload() }
                swipeLayout
            },
            update = { swipeLayout ->
                val browseShowsVideo = browseCurrentUrl.contains("/shorts") || browseCurrentUrl.contains("/watch")
                swipeLayout.isEnabled = !browseShowsVideo && !isFullscreen && (!hasActiveWatch || !isWatchExpanded)
                val view = browseWebView ?: return@AndroidView

                view.setBackgroundColor(if (isDark) android.graphics.Color.BLACK else android.graphics.Color.WHITE)
                applyDynamicSubtitleAndPrefs(view, subtitleSize, autoDim, preferredCaptionLang)

                if (loadUrlRequest != null) {
                    if (isYouTubeWatchUrl(loadUrlRequest)) {
                        openWatchVideo(loadUrlRequest)
                    } else {
                        view.loadUrl(loadUrlRequest)
                        if (hasActiveWatch && isWatchExpanded) {
                            minimizeWatch()
                        }
                    }
                    onUrlLoaded()
                }
            }
        )

        // Layer 2: Dimming backdrop behind the expanding/collapsing Watch screen
        if (hasActiveWatch && !isInPip && progress < 0.99f) {
            val backdropAlpha = ((1f - progress) * 0.92f).coerceIn(0f, 1f)
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background((if (isDark) Color.Black else Color.White).copy(alpha = backdropAlpha))
            )
        }

        // Layer 3: Miniplayer card background rendered underneath the scaled Watch video thumbnail
        if (hasActiveWatch && !isInPip && !isFullscreen) {
            MiniplayerCardBackground(
                offsetX = barOffsetXDp,
                offsetY = barOffsetYDp,
                barWidth = barWidthDp,
                barHeight = barHeightDp,
                alpha = miniAlpha,
                isDark = isDark
            )
        }

        // Layer 4: Watch WebView inside WatchSwipeContainer (scales & clips seamlessly into Miniplayer)
        val videoWPx = with(density) { videoWidthDp.toPx() }
        val targetXPx = with(density) { barOffsetXDp.toPx() }
        val targetYPx = with(density) { barOffsetYDp.toPx() }
        val cornerRadiusPx = with(density) { 12.dp.toPx() }

        val srcVideoHPx = (containerW * 9f / 16f).coerceAtLeast(1f)
        val targetScale = (videoWPx / containerW).coerceIn(0.05f, 1f)

        val effectiveProgress = if (isInPip || isFullscreen || !hasActiveWatch) 0f else progress
        val scale = lerp(1f, targetScale, effectiveProgress)
        val transX = lerp(0f, targetXPx, effectiveProgress)
        val transY = lerp(0f, targetYPx, effectiveProgress)
        val clipHeightPx = lerp(containerH, srcVideoHPx, (effectiveProgress * 3.5f).coerceAtMost(1f))
            .roundToInt()
            .coerceAtLeast(1)

        AndroidView(
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer {
                    alpha = if (hasActiveWatch) 1f else 0f
                    transformOrigin = TransformOrigin(0f, 0f)
                    scaleX = scale
                    scaleY = scale
                    translationX = transX
                    translationY = transY
                },
            factory = { ctx ->
                val container = WatchSwipeContainer(ctx).also {
                    watchContainer = it
                    it.canContentScrollUp = {
                        watchScrollY > 12 || (watchWebView?.canScrollVertically(-1) == true)
                    }
                    it.outlineProvider = object : ViewOutlineProvider() {
                        override fun getOutline(view: View, outline: Outline) {
                            val h = view.clipBounds?.height() ?: view.height
                            val w = view.clipBounds?.width() ?: view.width
                            val r = if (collapseProgress.value > 0.5f && !isInPip && !isFullscreen) {
                                cornerRadiusPx / scale.coerceAtLeast(0.05f)
                            } else {
                                0f
                            }
                            outline.setRoundRect(0, 0, w, h, r)
                        }
                    }
                    it.clipToOutline = true
                }
                val webView = PersistentWebView(ctx).also { wv ->
                    watchWebView = wv
                    configureCommonWebView(wv, isWatchInstance = true)
                    if (startsWithWatch) {
                        wv.loadUrl(initialUrl)
                    }
                }
                container.addView(webView)
                container.onDragStart = {
                    watchWebView?.evaluateJavascript(
                        "if(window._sb_setMiniplayerMode) window._sb_setMiniplayerMode(true);",
                        null
                    )
                }
                container.onDragProgress = { dragProg ->
                    scope.launch {
                        collapseProgress.snapTo(dragProg)
                    }
                }
                container.onDragEnd = { dragProg, velocityY ->
                    val shouldMinimize = dragProg > 0.35f || (dragProg > 0.12f && velocityY > 1400f)
                    isWatchExpanded = !shouldMinimize
                    scope.launch {
                        if (shouldMinimize) {
                            watchWebView?.evaluateJavascript(
                                "if(window._sb_setMiniplayerMode) window._sb_setMiniplayerMode(true);",
                                null
                            )
                            collapseProgress.animateTo(1f, spring(dampingRatio = 0.85f, stiffness = 420f))
                        } else {
                            collapseProgress.animateTo(0f, spring(dampingRatio = 0.85f, stiffness = 420f))
                            watchWebView?.evaluateJavascript(
                                "if(window._sb_setMiniplayerMode) window._sb_setMiniplayerMode(false);",
                                null
                            )
                        }
                    }
                }
                container
            },
            update = { container ->
                container.visibility = if (hasActiveWatch) View.VISIBLE else View.INVISIBLE
                container.isInteractive = hasActiveWatch && (isWatchExpanded || container.isActivelyDragging)
                container.isDragEnabled = hasActiveWatch && isWatchExpanded && !isFullscreen && !isInPip
                container.maxDragDistancePx = targetYPx.coerceAtLeast(200f)
                container.clipBounds = if (hasActiveWatch && effectiveProgress > 0.005f) {
                    Rect(0, 0, containerW.roundToInt(), clipHeightPx)
                } else {
                    null
                }
                container.invalidateOutline()

                val view = watchWebView ?: return@AndroidView
                view.setBackgroundColor(if (isDark) android.graphics.Color.BLACK else android.graphics.Color.WHITE)

                if (jumpToTimeRequest != null) {
                    view.evaluateJavascript("if(window._sb_player) { window._sb_player.currentTime = $jumpToTimeRequest; }", null)
                    onJumpToTimeHandled()
                }
                applyDynamicSubtitleAndPrefs(view, subtitleSize, autoDim, preferredCaptionLang)
            }
        )

        // Layer 5: Miniplayer interactive controls (tap/swipe-up to expand, swipe to dismiss, play/pause, close)
        if (hasActiveWatch && !isInPip && !isFullscreen && !isWatchExpanded) {
            MiniplayerControlsOverlay(
                offsetX = barOffsetXDp,
                offsetY = barOffsetYDp,
                barWidth = barWidthDp,
                barHeight = barHeightDp,
                videoWidth = videoWidthDp,
                title = watchTitle,
                channelName = watchArtist,
                isPlaying = watchIsPlaying,
                isDark = isDark,
                alpha = miniAlpha,
                onExpand = { expandWatch() },
                onTogglePlayPause = {
                    watchWebView?.evaluateJavascript(
                        """
                        (function() {
                            const v = document.querySelector('video');
                            if (!v) return;
                            if (v.paused) {
                                window._sb_user_paused = false;
                                v.play().catch(() => {});
                            } else {
                                window._sb_user_paused = true;
                                v.pause();
                            }
                        })();
                        """.trimIndent(),
                        null
                    )
                },
                onDismiss = { dismissWatch() },
                onSwipeUpDeltaPx = { dragUpPx ->
                    val newProg = (1f - (dragUpPx / targetYPx.coerceAtLeast(200f))).coerceIn(0f, 1f)
                    scope.launch { collapseProgress.snapTo(newProg) }
                },
                onSwipeUpEnd = { totalDeltaY ->
                    if (totalDeltaY < -110f) {
                        expandWatch()
                    } else {
                        minimizeWatch()
                    }
                }
            )
        }

        // Settings FAB shown on Browse Home / Account / Settings pages when not viewing an expanded Watch page
        val showSettingsFab = (isHomePage || isAccountOrSettingsPage) && !isFullscreen && (!hasActiveWatch || !isWatchExpanded) && browseScrollY < 50
        val fabBottomPadding = if (hasActiveWatch && !isWatchExpanded) {
            pivotBarDp + barHeightDp + if (isTablet) 28.dp else 20.dp
        } else {
            72.dp
        }
        AnimatedVisibility(
            visible = showSettingsFab,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .padding(bottom = fabBottomPadding, end = 16.dp)
        ) {
            var showMenu by remember { mutableStateOf(false) }

            Box {
                FloatingActionButton(
                    onClick = { showMenu = true },
                    containerColor = Color.Red,
                    contentColor = Color.White
                ) {
                    Icon(Icons.Filled.Settings, contentDescription = "Settings")
                }

                DropdownMenu(
                    expanded = showMenu,
                    onDismissRequest = { showMenu = false }
                ) {
                    DropdownMenuItem(
                        text = { Text("Switch Account") },
                        leadingIcon = { Icon(Icons.Filled.SwitchAccount, contentDescription = null) },
                        onClick = {
                            showMenu = false
                            startSwitchAccountFlow()
                        }
                    )
                    DropdownMenuItem(
                        text = { Text("SponsorBlock Settings") },
                        leadingIcon = { Icon(Icons.Filled.SkipNext, contentDescription = null) },
                        onClick = {
                            showMenu = false
                            onOpenSettings()
                        }
                    )
                    DropdownMenuItem(
                        text = { Text("Ad Blocker Settings") },
                        leadingIcon = { Icon(Icons.Filled.Shield, contentDescription = null) },
                        onClick = {
                            showMenu = false
                            onOpenAdBlockSettings()
                        }
                    )
                    DropdownMenuItem(
                        text = { Text("Browser Settings") },
                        leadingIcon = { Icon(Icons.Filled.Language, contentDescription = null) },
                        onClick = {
                            showMenu = false
                            onOpenBrowserSettings()
                        }
                    )
                }
            }
        }

        val skipOverlay: @Composable () -> Unit = {
            AnimatedVisibility(
                visible = skipInfo != null && hasActiveWatch && (isWatchExpanded || isFullscreen),
                enter = fadeIn(),
                exit = fadeOut(),
                modifier = Modifier
                    .padding(top = if (isFullscreen) 100.dp else 120.dp)
            ) {
                skipInfo?.let { (category, startTime) ->
                    Surface(
                        color = Color.Black.copy(alpha = 0.6f),
                        shape = RoundedCornerShape(24.dp),
                        modifier = Modifier.padding(horizontal = 16.dp)
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "Skipped $category",
                                color = Color.White,
                                fontSize = 12.sp
                            )
                            TextButton(
                                onClick = {
                                    watchWebView?.evaluateJavascript(
                                        "if(window._sb_player) { window._sb_player.currentTime = $startTime; }",
                                        null
                                    )
                                    skipInfo = null
                                },
                                colors = ButtonDefaults.textButtonColors(contentColor = Color(0xFF3EA6FF))
                            ) {
                                Text("Undo", fontSize = 12.sp)
                            }
                            TextButton(
                                onClick = { skipInfo = null },
                                colors = ButtonDefaults.textButtonColors(contentColor = Color.White.copy(alpha = 0.6f))
                            ) {
                                Text("Close", fontSize = 12.sp)
                            }
                        }
                    }
                }
            }
        }

        if (isFullscreen) {
            Popup(
                alignment = Alignment.TopCenter,
                properties = PopupProperties(focusable = false)
            ) {
                skipOverlay()
            }
        } else {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
                skipOverlay()
            }
        }
    }
}

private fun applyDynamicSubtitleAndPrefs(
    view: WebView,
    subtitleSize: Int,
    autoDim: Boolean,
    preferredCaptionLang: String
) {
    view.evaluateJavascript(
        """
        (function() {
            var styleId = 'sb-subtitle-style';
            var style = document.getElementById(styleId);
            if (!style) {
                style = document.createElement('style');
                style.id = styleId;
                document.head.appendChild(style);
            }
            style.textContent = `
                .caption-window, .ytp-caption-segment, .ytm-subtitle, .ytp-caption-container, .ytp-caption-segment span {
                    font-size: ${subtitleSize}% !important;
                    line-height: normal !important;
                }
                video::-webkit-media-text-track-display {
                    font-size: ${subtitleSize}% !important;
                }
            `;
        })();
        """.trimIndent(),
        null
    )
    view.evaluateJavascript(
        "window._sb_auto_dim_enabled = $autoDim; if(window.resetDimTimer) window.resetDimTimer();",
        null
    )
    view.evaluateJavascript(
        "if (window._sb_preferred_lang !== '$preferredCaptionLang') { window._sb_preferred_lang = '$preferredCaptionLang'; window._sb_last_caption_video_id = null; }",
        null
    )
}

private fun injectPageScripts(
    webView: WebView?,
    isWatchInstance: Boolean,
    isDark: Boolean,
    subtitleSize: Int,
    autoDim: Boolean,
    preferredLang: String,
    adBlockManager: AdBlockManager
) {
    val view = webView ?: return

    view.evaluateJavascript(YouTubeScripts.earlyVisibilityHooksJs(isWatchInstance), null)

    if (adBlockManager.isAdBlockEnabled()) {
        view.evaluateJavascript(adBlockManager.getScriptletJs(), null)
    }

    val adBlockCss = if (adBlockManager.isAdBlockEnabled()) adBlockManager.getCosmeticCss() else ""
    view.evaluateJavascript(
        YouTubeScripts.buildCosmeticJs(
            isDark = isDark,
            subtitleSize = subtitleSize,
            autoDim = autoDim,
            preferredLang = preferredLang,
            adBlockCss = adBlockCss
        ),
        null
    )

    if (isWatchInstance) {
        view.evaluateJavascript(YouTubeScripts.watchObserverJs(), null)
    } else {
        view.evaluateJavascript(YouTubeScripts.browseObserverJs(), null)
    }
}

private fun showLongPressDialog(
    context: Context,
    url: String,
    onOpenUrl: (String) -> Unit
) {
    AlertDialog.Builder(context)
        .setTitle(url)
        .setItems(arrayOf("Open", "Share", "Cancel")) { dialog, which ->
            when (which) {
                0 -> onOpenUrl(url)
                1 -> {
                    val sendIntent = Intent().apply {
                        action = Intent.ACTION_SEND
                        putExtra(Intent.EXTRA_TEXT, url)
                        type = "text/plain"
                    }
                    val shareIntent = Intent.createChooser(sendIntent, null)
                    shareIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    context.startActivity(shareIntent)
                }
                2 -> dialog.dismiss()
            }
        }
        .show()
}

private fun getErrorHtml(isDark: Boolean, description: String?): String {
    val bgColor = if (isDark) "#0f0f0f" else "#ffffff"
    val textColor = if (isDark) "#ffffff" else "#000000"
    val secondaryColor = if (isDark) "#aaaaaa" else "#606060"
    val buttonBg = if (isDark) "#3ea6ff" else "#065fd4"
    val buttonText = if (isDark) "#000000" else "#ffffff"

    return """
        <!DOCTYPE html>
        <html>
        <head>
            <meta name="viewport" content="width=device-width, initial-scale=1.0, maximum-scale=1.0, user-scalable=no">
            <style>
                body {
                    background-color: $bgColor;
                    color: $textColor;
                    font-family: "Roboto", "Arial", sans-serif;
                    display: flex;
                    flex-direction: column;
                    align-items: center;
                    justify-content: center;
                    height: 100vh;
                    margin: 0;
                    padding: 24px;
                    text-align: center;
                    box-sizing: border-box;
                }
                .error-icon {
                    width: 120px;
                    height: 120px;
                    margin-bottom: 24px;
                    opacity: 0.8;
                }
                h1 {
                    font-size: 18px;
                    font-weight: 500;
                    margin: 0 0 12px 0;
                }
                p {
                    font-size: 14px;
                    color: $secondaryColor;
                    line-height: 20px;
                    margin: 0 0 32px 0;
                    max-width: 280px;
                }
                button {
                    background-color: $buttonBg;
                    color: $buttonText;
                    border: none;
                    padding: 0 16px;
                    height: 36px;
                    border-radius: 18px;
                    font-weight: 500;
                    font-size: 14px;
                    cursor: pointer;
                    text-transform: uppercase;
                }
                button:disabled {
                    opacity: 0.5;
                    cursor: default;
                }
            </style>
        </head>
        <body>
            <svg class="error-icon" viewBox="0 0 24 24" fill="$secondaryColor">
                <path d="M12,2C6.48,2,2,6.48,2,12s4.48,10,10,10,10-4.48,10-10S17.52,2,12,2z M13,17h-2v-2h2V17z M13,13h-2V7h2V13z"/>
            </svg>
            <h1>Webpage not available</h1>
            <p>${description ?: "Check your network connection and try again."}</p>
            <button id="retryBtn" onclick="retry()">Retry</button>
            <script>
                function retry() {
                    const btn = document.getElementById('retryBtn');
                    btn.innerText = 'Retrying...';
                    btn.disabled = true;
                    setTimeout(() => {
                        location.reload();
                    }, 500);
                }
            </script>
        </body>
        </html>
    """.trimIndent()
}

private fun Context.findActivity(): Activity? {
    var context = this
    while (context is ContextWrapper) {
        if (context is Activity) return context
        context = context.baseContext
    }
    return null
}

@SuppressLint("ViewConstructor")
private class PersistentWebView(context: Context) : WebView(context) {
    override fun onWindowVisibilityChanged(visibility: Int) {
        // Always report as visible to keep the engine running in background / minimized states
        super.onWindowVisibilityChanged(View.VISIBLE)
    }

    override fun onVisibilityChanged(changedView: View, visibility: Int) {
        super.onVisibilityChanged(changedView, View.VISIBLE)
    }
}
