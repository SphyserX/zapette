package fr.tele.app

import android.annotation.SuppressLint
import android.app.Activity
import android.content.Intent
import android.content.pm.ActivityInfo
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.Typeface
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.SystemClock
import android.util.Log
import android.util.TypedValue
import android.view.Gravity
import android.view.KeyEvent
import android.view.View
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.view.WindowInsets
import android.view.WindowInsetsController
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
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.TextView

/** Plays one channel's official live page in a WebView, or shows an account's sign-in page. */
class PlayerActivity : Activity() {

    companion object {
        const val EXTRA_CHANNEL_ID = "channel_id"

        /** Domain of an [Account]: opens its sign-in page instead of a channel. */
        const val EXTRA_ACCOUNT = "account"
        private const val TAG = "Tele"
        private const val ONLINE_CHECK_MS = 2000L
        private const val RESTART_PAUSE_MS = 30_000L
        private var lastRestart = -RESTART_PAUSE_MS

        /** Pauses every video element of the page when the app leaves the screen. */
        private const val PAUSE_MEDIA_JS =
            "document.querySelectorAll('video,audio').forEach(function(m){try{m.pause()}catch(e){}});"
    }

    private lateinit var channel: Channel
    private var account: Account? = null
    private val pageName: String get() = account?.name ?: channel.name
    private val startUrl: String get() = account?.loginUrl ?: channel.url
    private lateinit var root: FrameLayout
    private lateinit var web: WebView
    private lateinit var topBar: LinearLayout
    private lateinit var progress: ProgressBar
    private lateinit var errorPanel: LinearLayout
    private lateinit var errorText: TextView
    private lateinit var fullscreenHolder: FrameLayout
    private var tuning: View? = null
    private var hintLine: TextView? = null
    private var officialApp: View? = null

    private var customView: View? = null
    internal val isFullscreen: Boolean get() = customView != null
    private var customViewCallback: WebChromeClient.CustomViewCallback? = null
    private var mainFrameFailed = false
    private var autoFullscreen: AutoFullscreen? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val id = intent.getStringExtra(EXTRA_CHANNEL_ID)
        account = intent.getStringExtra(EXTRA_ACCOUNT)?.let { domain -> Accounts.all.firstOrNull { it.domain == domain } }
        val found = runCatching {
            val list = ChannelStore.embedded(this)
            account?.let { Accounts.channels(list, it).firstOrNull() } ?: list.visible.firstOrNull { it.id == id }
        }.getOrNull()
        if (found == null) {
            finish()
            return
        }
        channel = found
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)

        buildViews()
        setContentView(root)
        configureWebView()
        autoFullscreen = AutoFullscreen(web, ::showPage, ::saveSignIn, ::showRefused, watchOnly = account != null)
        load()
    }

    // ---------------------------------------------------------------- views

    private fun buildViews() {
        root = FrameLayout(this).apply { setBackgroundColor(Color.BLACK) }
        val content = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Palette.GROUND)
        }
        applySystemBarPadding(content, 0)

        topBar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setBackgroundColor(Palette.GROUND)
            setPadding(dp(8), dp(6), dp(8), dp(6))
        }
        val back = if (account == null) R.string.back_to_channels else R.string.accounts
        val backDescription = if (account == null) R.string.back_to_channels_description else R.string.back_to_accounts_description
        topBar.addView(textButton(getString(back), filled = false, icon = R.drawable.ic_back) {
            finish()
        }.apply {
            contentDescription = getString(backDescription)
            background = pressable(Color.TRANSPARENT, dp(12).toFloat())
        })
        topBar.addView(TextView(this).apply {
            text = account?.name ?: "${channel.number}  ${channel.name}"
            setTextColor(Palette.TEXT)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 20f)
            typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
            gravity = Gravity.CENTER
            maxLines = 1
            ellipsize = android.text.TextUtils.TruncateAt.END
        }, LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f))
        // A shorter label on narrow screens, so the channel name stays readable.
        val wide = resources.configuration.screenWidthDp >= 600
        topBar.addView(textButton(getString(if (wide) R.string.official_app else R.string.official_app_short), filled = false, icon = R.drawable.ic_open) {
            OfficialApp.open(this, channel)
        }.apply {
            officialApp = this
            contentDescription = getString(R.string.official_app_description, channel.name)
            background = pressable(Color.TRANSPARENT, dp(12).toFloat())
            // Signing in happens in this app's own session, so the official app is no help there.
            // The space stays reserved to keep the title centred.
            if (account != null) visibility = View.INVISIBLE
        })
        content.addView(topBar, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT))
        account?.let { a ->
            content.addView(TextView(this).apply {
                hintLine = this
                accessibilityLiveRegion = View.ACCESSIBILITY_LIVE_REGION_POLITE
                text = getString(a.hint)
                setTextColor(Palette.TEXT_MUTED)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 16f)
                setLineSpacing(0f, 1.15f)
                setPadding(dp(20), 0, dp(20), dp(12))
            }, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT))
        }

        progress = ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal).apply {
            max = 100
            progressTintList = android.content.res.ColorStateList.valueOf(channel.color)
            progressBackgroundTintList = android.content.res.ColorStateList.valueOf(Palette.GROUND)
            setBackgroundColor(Palette.GROUND)
        }
        content.addView(progress, LinearLayout.LayoutParams(MATCH_PARENT, dp(3)))

        val stage = FrameLayout(this)
        web = WebView(this).apply { setBackgroundColor(Color.BLACK) }
        stage.addView(web, FrameLayout.LayoutParams(MATCH_PARENT, MATCH_PARENT))
        errorPanel = buildErrorPanel()
        stage.addView(errorPanel, FrameLayout.LayoutParams(MATCH_PARENT, MATCH_PARENT))
        content.addView(stage, LinearLayout.LayoutParams(MATCH_PARENT, 0, 1f))

        root.addView(content, FrameLayout.LayoutParams(MATCH_PARENT, MATCH_PARENT))
        if (account == null) {
            tuning = buildTuningScreen().also { root.addView(it, FrameLayout.LayoutParams(MATCH_PARENT, MATCH_PARENT)) }
        }
        fullscreenHolder = FrameLayout(this).apply {
            setBackgroundColor(Color.BLACK)
            visibility = View.GONE
        }
        root.addView(fullscreenHolder, FrameLayout.LayoutParams(MATCH_PARENT, MATCH_PARENT))
    }

    /** Shown like a TV changing channel, over the page, until the video fills the screen. */
    private fun buildTuningScreen() = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        gravity = Gravity.CENTER
        setBackgroundColor(Color.BLACK)
        isClickable = true // keeps touches off the page underneath
        addView(TextView(context).apply {
            text = channel.number.toString()
            setTextColor(Palette.TEXT)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 72f)
            typeface = Typeface.create("sans-serif", Typeface.BOLD)
            includeFontPadding = false
        }, LinearLayout.LayoutParams(WRAP_CONTENT, WRAP_CONTENT))
        addView(TextView(context).apply {
            text = channel.name
            setTextColor(Palette.TEXT)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 24f)
            typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
            gravity = Gravity.CENTER
        }, LinearLayout.LayoutParams(WRAP_CONTENT, WRAP_CONTENT).apply { topMargin = dp(8) })
        Guide.current.at(channel.guide, System.currentTimeMillis())?.let { programme ->
            addView(TextView(context).apply {
                text = programme.title
                setTextColor(Palette.TEXT_MUTED)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 18f)
                gravity = Gravity.CENTER
                setPadding(dp(32), 0, dp(32), 0)
            }, LinearLayout.LayoutParams(WRAP_CONTENT, WRAP_CONTENT).apply { topMargin = dp(8) })
        }
        addView(ProgressBar(context).apply {
            indeterminateTintList = android.content.res.ColorStateList.valueOf(Palette.TEXT_MUTED)
        }, LinearLayout.LayoutParams(dp(32), dp(32)).apply { topMargin = dp(32) })
    }

    private fun showRefused() {
        web.onPause()
        showError(getString(R.string.error_refused, channel.name))
    }

    private fun saveSignIn(signedIn: Boolean) {
        val site = Accounts.all.firstOrNull { it.domain == channel.drmDomain } ?: return
        // A sign-in page shows its form before signing in: it only ever confirms.
        if (if (account == null) signedIn && channel.id in site.openChannels else !signedIn) return
        AccountStatus.set(this, site, signedIn)
        if (account != null && signedIn) hintLine?.apply {
            text = getString(R.string.account_done)
            setTextColor(Palette.POSITIVE)
        }
    }

    /** Uncovers the page: it needs the viewer, or the video is already full screen. */
    private fun showPage() {
        tuning?.let { root.removeView(it) }
        tuning = null
    }

    private fun buildErrorPanel(): LinearLayout = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        gravity = Gravity.CENTER
        setBackgroundColor(Palette.GROUND)
        setPadding(dp(32), dp(32), dp(32), dp(32))
        visibility = View.GONE
        isClickable = true // keeps touches off the page underneath

        errorText = TextView(this@PlayerActivity).apply {
            setTextColor(Palette.TEXT)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 22f)
            gravity = Gravity.CENTER
            setLineSpacing(0f, 1.25f)
        }
        addView(errorText, LinearLayout.LayoutParams(WRAP_CONTENT, WRAP_CONTENT).apply { bottomMargin = dp(24) })
        addView(textButton(getString(R.string.retry), filled = true) { load() },
            LinearLayout.LayoutParams(dp(280), WRAP_CONTENT).apply { bottomMargin = dp(12) })
        addView(textButton(getString(R.string.open_official_app), filled = false) {
            OfficialApp.open(this@PlayerActivity, channel)
        }, LinearLayout.LayoutParams(dp(280), WRAP_CONTENT))
    }

    private fun showError(message: String) {
        showPage()
        officialApp?.visibility = View.INVISIBLE // the panel has the same button, in full
        errorText.text = message
        errorPanel.setVisible(true)
        progress.visibility = View.INVISIBLE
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
                progress.visibility = View.VISIBLE
            }

            override fun onPageFinished(view: WebView, url: String?) {
                progress.visibility = View.INVISIBLE
                if (!mainFrameFailed) errorPanel.setVisible(false)
                CookieManager.getInstance().flush()
            }

            /** Also runs when a page signs in without reloading: the session is saved at once. */
            override fun doUpdateVisitedHistory(view: WebView, url: String?, isReload: Boolean) {
                CookieManager.getInstance().flush()
                account?.let { if (AccountStatus.hasSessionCookie(it)) saveSignIn(true) }
            }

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
                showError(if (isOnline()) getString(R.string.error_load, pageName) else getString(R.string.error_offline))
            }

            override fun onReceivedHttpError(view: WebView, request: WebResourceRequest, response: WebResourceResponse) {
                if (!request.isForMainFrame) return
                Log.w(TAG, "main frame HTTP ${response.statusCode} on ${request.url.host}")
                if (response.statusCode >= 500) {
                    mainFrameFailed = true
                    showError(getString(R.string.error_load, pageName))
                }
            }
        }

        web.webChromeClient = object : WebChromeClient() {
            override fun onProgressChanged(view: WebView, newProgress: Int) {
                progress.progress = newProgress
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
                autoFullscreen?.finished()
                showPage()
                customView = view
                customViewCallback = callback
                fullscreenHolder.addView(view, FrameLayout.LayoutParams(MATCH_PARENT, MATCH_PARENT))
                fullscreenHolder.setVisible(true)
                setSystemBarsHidden(true)
                requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
            }

            override fun onHideCustomView() {
                exitFullscreen()
            }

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
                runCatching {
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

    /** Starts the channel by itself once the connection is back. */
    private val retryWhenOnline = Runnable { if (errorPanel.isShown) load() }

    private fun load() {
        mainFrameFailed = false
        errorPanel.setVisible(false)
        if (account == null) officialApp?.visibility = View.VISIBLE
        if (!isOnline()) {
            mainFrameFailed = true
            showError(getString(R.string.error_offline))
            root.removeCallbacks(retryWhenOnline)
            root.postDelayed(retryWhenOnline, ONLINE_CHECK_MS)
            return
        }
        web.onResume()
        if (web.url == null) web.loadUrl(startUrl) else web.reload()
    }

    // ------------------------------------------------------------ fullscreen

    private fun exitFullscreen() {
        val view = customView ?: return
        fullscreenHolder.removeView(view)
        fullscreenHolder.setVisible(false)
        customView = null
        customViewCallback?.onCustomViewHidden()
        customViewCallback = null
        setSystemBarsHidden(false)
        requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
    }

    private fun setSystemBarsHidden(on: Boolean) {
        if (Build.VERSION.SDK_INT >= 30) {
            val controller = window.insetsController ?: return
            if (on) {
                controller.hide(WindowInsets.Type.systemBars())
                controller.systemBarsBehavior = WindowInsetsController.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            } else {
                controller.show(WindowInsets.Type.systemBars())
            }
        } else {
            @Suppress("DEPRECATION")
            window.decorView.systemUiVisibility = if (on) {
                View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY or View.SYSTEM_UI_FLAG_FULLSCREEN or
                    View.SYSTEM_UI_FLAG_HIDE_NAVIGATION or View.SYSTEM_UI_FLAG_LAYOUT_STABLE or
                    View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION or View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN
            } else {
                View.SYSTEM_UI_FLAG_LAYOUT_STABLE or View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION or
                    View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN
            }
        }
    }

    // ------------------------------------------------------------- lifecycle

    /**
     * A channel opens straight into full screen, so Back returns straight to the channel list.
     * Caught here because the page's full-screen view would otherwise use the key to leave full screen.
     */
    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        if (event.keyCode == KeyEvent.KEYCODE_BACK && customView != null && account == null) {
            if (event.action == KeyEvent.ACTION_UP && !event.isCanceled) finish()
            return true
        }
        return super.dispatchKeyEvent(event)
    }

    @Deprecated("Back is handled here on every supported version")
    override fun onBackPressed() {
        when {
            customView != null -> exitFullscreen()
            web.canGoBack() && !errorPanel.isShown -> web.goBack()
            else -> super.onBackPressed()
        }
    }

    override fun onResume() {
        super.onResume()
        if (::web.isInitialized) web.onResume()
        autoFullscreen?.start()
    }

    override fun onPause() {
        autoFullscreen?.stop()
        if (::web.isInitialized) {
            web.evaluateJavascript(PAUSE_MEDIA_JS, null)
            web.onPause()
            CookieManager.getInstance().flush() // keeps the sign-in after the app is closed
        }
        super.onPause()
    }

    override fun onDestroy() {
        if (::root.isInitialized) root.removeCallbacks(retryWhenOnline)
        if (::web.isInitialized) {
            (web.parent as? FrameLayout)?.removeView(web)
            web.stopLoading()
            web.destroy()
        }
        super.onDestroy()
    }
}
