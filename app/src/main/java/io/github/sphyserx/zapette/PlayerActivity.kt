package io.github.sphyserx.zapette

import android.annotation.SuppressLint
import android.app.Activity
import android.content.Intent
import android.content.pm.ActivityInfo
import android.graphics.Bitmap
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.SystemClock
import android.util.Log
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.webkit.CookieManager
import android.webkit.PermissionRequest
import android.webkit.RenderProcessGoneDetail
import android.webkit.WebChromeClient
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import android.window.OnBackInvokedCallback
import android.window.OnBackInvokedDispatcher

/** Plays one channel's official live page in a WebView, or shows an account's sign-in page. */
class PlayerActivity : Activity() {

    companion object {
        const val EXTRA_CHANNEL_ID = "channel_id"

        /** Domain of an [Account]: opens its sign-in page instead of a channel. */
        const val EXTRA_ACCOUNT = "account"
        private const val TAG = "Zapette"
        private const val ONLINE_CHECK_MS = 2000L
        private const val RESTART_PAUSE_MS = 30_000L
        private var lastRestart = -RESTART_PAUSE_MS

        /** Pauses every video element of the page when the app leaves the screen. */
        private const val PAUSE_MEDIA_JS =
            "document.querySelectorAll('video,audio').forEach(function(m){try{m.pause()}catch(e){}});"
    }

    private lateinit var channel: Channel
    private lateinit var screen: PlayerScreen
    private lateinit var autoFullscreen: AutoFullscreen
    private var account: Account? = null
    private var wasSignedIn = false
    private var justSignedIn = false
    private var mainFrameFailed = false
    private var customView: View? = null
    private var customViewCallback: WebChromeClient.CustomViewCallback? = null

    /** The registered [OnBackInvokedCallback]; typed loosely because the class starts at Android 13. */
    private var backCallback: Any? = null

    private val web: WebView get() = screen.web
    private val pageName: String get() = account?.name ?: channel.name
    private val startUrl: String get() = account?.loginUrl ?: channel.url
    internal val isFullscreen: Boolean get() = customView != null

    /** Starts the channel by itself once the connection is back. */
    private val retryWhenOnline = Runnable { if (screen.isShowingError) load() }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        account = Accounts.all.firstOrNull { it.domain == intent.getStringExtra(EXTRA_ACCOUNT) }
        channel = findChannel() ?: return finish()
        wasSignedIn = account?.let { AccountStatus.get(this, it) } == true
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        screen = PlayerScreen(this, channel, account, onRetry = ::load)
        setContentView(screen)
        configureWebView()
        listenForBack(overPage = false)
        autoFullscreen = AutoFullscreen(web, watchOnly = account != null, listener = PageListener())
        load()
    }

    /** The channel to play, or for a sign-in the first channel of that account. */
    private fun findChannel(): Channel? {
        val list = runCatching { ChannelStore.current(this) }.getOrNull() ?: return null
        val id = intent.getStringExtra(EXTRA_CHANNEL_ID)
        return account?.let { Accounts.channels(list, it).firstOrNull() } ?: list.visible.firstOrNull { it.id == id }
    }

    // ------------------------------------------------- what the page shows

    private inner class PageListener : AutoFullscreen.Listener {
        private val site = Accounts.all.firstOrNull { it.domain == channel.drmDomain }

        override fun onNeedsViewer() = screen.showPage()

        override fun onRefused() {
            web.onPause()
            screen.showError(getString(R.string.error_refused, channel.name))
        }

        override fun onSignedIn(signedIn: Boolean) {
            val site = site ?: return
            // A sign-in page shows its form before signing in, and some channels play signed out.
            val proves = if (account != null) signedIn else !signedIn || channel.id !in site.openChannels
            if (proves) saveSignIn(site, signedIn)
        }

        /** A viewer already known as signed in stays so. */
        override fun onCookieNotice() {
            val site = site ?: return
            if (AccountStatus.get(this@PlayerActivity, site) == null) saveSignIn(site, false)
        }
    }

    private fun saveSignIn(site: Account, signedIn: Boolean) {
        AccountStatus.set(this, site, signedIn)
        if (!signedIn) return
        justSignedIn = !wasSignedIn
        screen.showSignedIn()
    }

    /** Saves the session at once, so that it survives even if the app is killed. */
    private fun saveSession() {
        CookieManager.getInstance().flush()
        account?.let { if (AccountStatus.hasSessionCookie(it)) saveSignIn(it, true) }
    }

    // -------------------------------------------------------------- web view

    @SuppressLint("SetJavaScriptEnabled")
    private fun configureWebView() {
        web.settings.apply {
            javaScriptEnabled = true
            domStorageEnabled = true
            mediaPlaybackRequiresUserGesture = false
            mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
            loadWithOverviewMode = true
            useWideViewPort = true
            setSupportMultipleWindows(false) // window.open loads in this same view
            javaScriptCanOpenWindowsAutomatically = false
            allowFileAccess = false
            allowContentAccess = false
            // The page decides its own layout; no desktop user agent, no spoofing.
        }
        CookieManager.getInstance().apply {
            setAcceptCookie(true)
            setAcceptThirdPartyCookies(web, true)
        }

        web.webViewClient = object : WebViewClient() {
            override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean =
                handleNavigation(request.url)

            override fun onPageStarted(view: WebView, url: String?, favicon: Bitmap?) {
                screen.showProgress(0)
            }

            override fun onPageFinished(view: WebView, url: String?) {
                screen.showProgress(null)
                if (!mainFrameFailed) screen.hideError()
                saveSession()
            }

            /** Also runs when a page signs in without reloading. */
            override fun doUpdateVisitedHistory(view: WebView, url: String?, isReload: Boolean) = saveSession()

            /** The page's process was killed or crashed: start over instead of letting Android close the app. */
            override fun onRenderProcessGone(view: WebView, detail: RenderProcessGoneDetail): Boolean {
                val now = SystemClock.elapsedRealtime()
                Log.w(TAG, "page process gone, crashed=${detail.didCrash()}")
                if (now - lastRestart > RESTART_PAUSE_MS) {
                    lastRestart = now
                    recreate()
                } else {
                    finish()
                }
                return true
            }

            override fun onReceivedError(view: WebView, request: WebResourceRequest, error: WebResourceError) {
                if (!request.isForMainFrame) return
                Log.w(TAG, "main frame error ${error.errorCode} ${error.description} on ${request.url.host}")
                mainFrameFailed = true
                screen.showError(if (isOnline()) getString(R.string.error_load, pageName) else getString(R.string.error_offline))
            }

            override fun onReceivedHttpError(view: WebView, request: WebResourceRequest, response: WebResourceResponse) {
                if (!request.isForMainFrame) return
                Log.w(TAG, "main frame HTTP ${response.statusCode} on ${request.url.host}")
                if (response.statusCode >= 500) {
                    mainFrameFailed = true
                    screen.showError(getString(R.string.error_load, pageName))
                }
            }
        }

        web.webChromeClient = object : WebChromeClient() {
            override fun onProgressChanged(view: WebView, newProgress: Int) {
                if (newProgress < 100) screen.showProgress(newProgress)
            }

            override fun onPermissionRequest(request: PermissionRequest) {
                val host = request.origin?.host.orEmpty()
                val wantsDrm = request.resources.contains(PermissionRequest.RESOURCE_PROTECTED_MEDIA_ID)
                if (wantsDrm && hostMatches(host, channel.drmDomain)) {
                    Log.i(TAG, "protected media granted to $host")
                    request.grant(arrayOf(PermissionRequest.RESOURCE_PROTECTED_MEDIA_ID))
                } else {
                    Log.w(TAG, "permission denied to $host: ${request.resources.joinToString()}")
                    request.deny()
                }
            }

            override fun onShowCustomView(view: View, callback: CustomViewCallback) {
                if (customView != null) {
                    callback.onCustomViewHidden()
                    return
                }
                if (account == null) autoFullscreen.watchFullScreen(view) else autoFullscreen.finish()
                if (account == null) LastChannel.set(this@PlayerActivity, channel.id)
                customView = view
                customViewCallback = callback
                screen.enterFullscreen(view)
                setSystemBarsHidden(true)
                listenForBack(overPage = true)
                requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
            }

            override fun onHideCustomView() = exitFullscreen()

            /** A transparent poster instead of the grey placeholder before the video starts. */
            override fun getDefaultVideoPoster(): Bitmap =
                Bitmap.createBitmap(1, 1, Bitmap.Config.ARGB_8888)
        }
    }

    /** Returns true when the WebView must not load [uri] itself. */
    private fun handleNavigation(uri: Uri): Boolean {
        return when (uri.scheme?.lowercase()) {
            "https" -> false
            "http" -> {
                // HTTPS only: retry the same address over HTTPS.
                web.loadUrl(uri.buildUpon().scheme("https").build().toString())
                true
            }
            "intent" -> {
                // "Open in the app" links: start the app only if it is installed, never the store.
                val _ = runCatching {
                    val intent = Intent.parseUri(uri.toString(), Intent.URI_INTENT_SCHEME)
                    intent.addCategory(Intent.CATEGORY_BROWSABLE)
                    intent.component = null
                    intent.selector = null
                    if (intent.resolveActivity(packageManager) != null) startActivity(intent)
                }
                true
            }
            else -> true
        }
    }

    private fun load() {
        mainFrameFailed = false
        screen.hideError()
        if (!isOnline()) {
            mainFrameFailed = true
            screen.showError(getString(R.string.error_offline))
            screen.removeCallbacks(retryWhenOnline)
            screen.postDelayed(retryWhenOnline, ONLINE_CHECK_MS)
            return
        }
        web.onResume()
        if (web.url == null) web.loadUrl(startUrl) else web.reload()
    }

    // ------------------------------------------------------------ fullscreen

    private fun exitFullscreen() {
        val view = customView ?: return
        autoFullscreen.finish()
        screen.exitFullscreen(view)
        customView = null
        customViewCallback?.onCustomViewHidden()
        customViewCallback = null
        setSystemBarsHidden(false)
        listenForBack(overPage = false)
        requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
    }

    /** Touches of the viewer only: the app sends its own straight to the page. */
    override fun dispatchTouchEvent(event: MotionEvent): Boolean {
        if (::autoFullscreen.isInitialized) autoFullscreen.viewerTouched()
        return super.dispatchTouchEvent(event)
    }

    // ------------------------------------------------------------------ back

    private fun handleBack() {
        when {
            // A channel opens straight into full screen, so Back returns straight to the channel list.
            customView != null && account == null -> finish()
            customView != null -> exitFullscreen()
            // After signing in, the page before is the empty form: back to the accounts instead.
            account != null && justSignedIn -> finishAfterTransition()
            web.canGoBack() && !screen.isShowingError -> web.goBack()
            else -> finishAfterTransition()
        }
    }

    /**
     * Android 13 and later deliver Back to a callback, and the last one registered wins at equal priority.
     * The WebView registers its own with its full-screen view, to leave full screen: [overPage] ranks above it.
     * Without full screen the default priority lets the keyboard take Back first.
     */
    private fun listenForBack(overPage: Boolean) {
        if (Build.VERSION.SDK_INT < 33) return
        stopListeningForBack()
        val callback = OnBackInvokedCallback { handleBack() }
        onBackInvokedDispatcher.registerOnBackInvokedCallback(
            if (overPage) OnBackInvokedDispatcher.PRIORITY_OVERLAY else OnBackInvokedDispatcher.PRIORITY_DEFAULT,
            callback,
        )
        backCallback = callback
    }

    /** The first releases of Android 13 keep the callbacks of an activity that is created again in the same window. */
    private fun stopListeningForBack() {
        if (Build.VERSION.SDK_INT < 33) return
        (backCallback as OnBackInvokedCallback?)?.let(onBackInvokedDispatcher::unregisterOnBackInvokedCallback)
        backCallback = null
    }

    /**
     * Before Android 13 Back is a key press. It is caught here in a channel's full screen, because the page's
     * full-screen view would otherwise use it to leave full screen.
     */
    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        if (event.keyCode == KeyEvent.KEYCODE_BACK && customView != null && account == null) {
            if (event.action == KeyEvent.ACTION_UP && !event.isCanceled) handleBack()
            return true
        }
        return super.dispatchKeyEvent(event)
    }

    @SuppressLint("GestureBackNavigation") // newer versions use the callback above
    @Deprecated("Called before Android 13 only")
    override fun onBackPressed() = handleBack()

    // ------------------------------------------------------------- lifecycle

    override fun onResume() {
        super.onResume()
        if (!::screen.isInitialized) return
        web.onResume()
        autoFullscreen.start()
    }

    override fun onPause() {
        if (::screen.isInitialized) {
            autoFullscreen.stop()
            web.evaluateJavascript(PAUSE_MEDIA_JS, null)
            web.onPause()
            CookieManager.getInstance().flush() // keeps the sign-in after the app is closed
        }
        super.onPause()
    }

    override fun onDestroy() {
        stopListeningForBack()
        if (::screen.isInitialized) {
            screen.removeCallbacks(retryWhenOnline)
            screen.removePage()
            web.stopLoading()
            web.destroy()
        }
        super.onDestroy()
    }
}
