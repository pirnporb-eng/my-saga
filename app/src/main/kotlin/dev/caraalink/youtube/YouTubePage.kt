package dev.caraalink.youtube

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import android.os.SystemClock
import android.text.TextUtils
import android.util.Log
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.webkit.RenderProcessGoneDetail
import android.webkit.WebChromeClient
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import app.mysaga.looks.Colors
import app.mysaga.looks.Fonts
import app.mysaga.looks.R
import app.mysaga.looks.column
import app.mysaga.looks.dp
import app.mysaga.looks.frost
import app.mysaga.looks.label
import app.mysaga.looks.onPress
import app.mysaga.looks.picture
import app.mysaga.looks.rounded
import dev.caraalink.home.GpsSpeed
import dev.caraalink.home.change

/**
 * YouTube's own website, only while the car stands still. When the car moves or the speed is unknown, the video
 * pauses and a card covers it. [stage] shows a view over the whole car screen, or takes it away again with null.
 */
class YouTubePage(context: Context, private val stage: (View?) -> Unit) : FrameLayout(context) {
    private val lock = VideoLock()
    private var web: WebView? = null
    private var keyboard: SearchKeyboard? = null
    private var typed = "" // stays when the keyboard closes, also when the car moves
    private var fullScreen: WebChromeClient.CustomViewCallback? = null
    private var failed = false
    /** The website is on the screen. Another thread asks for it too. */
    @Volatile var isPlayable = false
        private set

    private lateinit var searchPill: TextView

    /** The website's place. A finger on it belongs to the website, not to the pages of the home screen. */
    private val screen = object : FrameLayout(context) {
        override fun dispatchTouchEvent(event: MotionEvent): Boolean {
            if (event.actionMasked == MotionEvent.ACTION_DOWN) parent.requestDisallowInterceptTouchEvent(true)
            return super.dispatchTouchEvent(event)
        }
    }
    private val site = context.column().apply {
        background = context.rounded(DARK, 28)
        // Inside the round corners. Cutting the corners off every picture of a video would cost smoothness.
        val inset = context.dp(9)
        setPadding(inset, 0, inset, inset)
        addView(bar(), LinearLayout.LayoutParams(MATCH_PARENT, context.dp(72)))
        addView(screen, LinearLayout.LayoutParams(MATCH_PARENT, 0, 1f))
    }
    private val title = context.label("", 34, Colors.TEXT, Fonts.title)
    private val note = context.label("", 20, Colors.MUTED).apply { gravity = Gravity.CENTER }
    private val card = context.column().apply {
        frost(30)
        gravity = Gravity.CENTER
        isClickable = true
        addView(context.picture(R.drawable.tile_youtube), LinearLayout.LayoutParams(context.dp(110), context.dp(110)))
        addView(title, LinearLayout.LayoutParams(WRAP_CONTENT, WRAP_CONTENT).apply { topMargin = context.dp(28) })
        addView(note, LinearLayout.LayoutParams(context.dp(560), WRAP_CONTENT).apply { topMargin = context.dp(12) })
        setOnClickListener { if (failed) tryAgain() }
    }

    init {
        val gap = context.dp(24)
        setPadding(gap, context.dp(72), gap, gap)
        addView(site, LayoutParams(MATCH_PARENT, MATCH_PARENT))
        addView(card, LayoutParams(MATCH_PARENT, MATCH_PARENT))
        site.visibility = INVISIBLE
        explain(VideoLock.State.STOPPING)
    }

    /** Called every second while the home screen can be seen, and when the page changes. [inFront] is whether this page is the one shown. */
    fun refresh(inFront: Boolean) {
        val state = lock.check(GpsSpeed.kmh(), SystemClock.elapsedRealtime())
        val free = state == VideoLock.State.FREE
        if (inFront && free && !failed && web == null) openSite()
        val now = inFront && free && !failed
        if (!now) stopVideo()
        if (now && !isPlayable) web?.onResume()
        isPlayable = now
        // The keyboard and the site are gone too, so there is nothing to look at while driving.
        site.visibility = if (free && !failed) VISIBLE else INVISIBLE
        card.visibility = if (free && !failed) INVISIBLE else VISIBLE
        explain(state)
    }

    /** The home screen is closing: nobody checks the speed any more, so nothing may go on playing. */
    fun leave() {
        stopVideo()
        isPlayable = false
    }

    fun destroy() {
        stopVideo()
        web?.let {
            screen.removeView(it)
            it.destroy()
        }
        web = null
    }

    /** The car's Back button. False when there is nothing to go back to. */
    fun goBack(): Boolean {
        when {
            keyboard != null -> closeKeyboard()
            fullScreen != null -> leaveFullScreen()
            isPlayable && web?.canGoBack() == true -> web?.goBack()
            else -> return false
        }
        return true
    }

    /** Asked again every second while it is locked, in case the website starts the video by itself. */
    private fun stopVideo() {
        leaveFullScreen()
        closeKeyboard()
        val web = web ?: return
        web.evaluateJavascript("document.querySelectorAll('video,audio').forEach(function(m){m.pause()})", null)
        if (isPlayable) web.onPause()
    }

    private fun explain(state: VideoLock.State) {
        val (what, why) = when {
            state == VideoLock.State.MOVING -> "Paused while driving" to "Your video waits here until you park."
            state == VideoLock.State.NO_GPS -> "Waiting for GPS" to "YouTube opens when My Saga knows the car stands still."
            failed -> "YouTube didn't open" to "Check your phone's internet, then tap here to try again."
            else -> "One moment" to "YouTube opens when the car has stood still for 5 seconds."
        }
        title.change(what)
        note.change(why)
    }

    // --- the website ---

    @SuppressLint("SetJavaScriptEnabled") // YouTube needs it. Only YouTube's own pages open here.
    private fun openSite() {
        val new = try {
            WebView(context)
        } catch (e: RuntimeException) { // Android's web viewer is switched off or being updated
            Log.w(TAG, "no web viewer", e)
            failed = true
            return
        }
        new.setBackgroundColor(DARK)
        new.settings.apply {
            javaScriptEnabled = true
            domStorageEnabled = true
            allowFileAccess = false
            allowContentAccess = false
        }
        new.webViewClient = pages
        new.webChromeClient = extras
        web = new
        screen.addView(new, LayoutParams(MATCH_PARENT, MATCH_PARENT))
        new.loadUrl(YouTubeSite.home)
    }

    private val pages = object : WebViewClient() {
        override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest) =
            request.isForMainFrame && !YouTubeSite.isAllowed(request.url.toString())

        /** The website's own search needs Android's keyboard, so ours takes its place. */
        override fun doUpdateVisitedHistory(view: WebView, url: String, isReload: Boolean) {
            if (!url.endsWith("#searching")) return
            view.goBack()
            if (isPlayable) openKeyboard()
        }

        override fun onReceivedError(view: WebView, request: WebResourceRequest, error: WebResourceError) {
            if (request.isForMainFrame) giveUp("site: ${error.errorCode} ${error.description}")
        }

        /** Without this, a crash of the website would close all of My Saga. */
        override fun onRenderProcessGone(view: WebView, detail: RenderProcessGoneDetail): Boolean {
            giveUp("site stopped, crash=${detail.didCrash()}")
            return true
        }
    }

    private val extras = object : WebChromeClient() {
        override fun onShowCustomView(view: View, callback: CustomViewCallback) {
            if (!isPlayable || fullScreen != null) return callback.onCustomViewHidden()
            fullScreen = callback
            stage(FrameLayout(context).apply {
                setBackgroundColor(Color.BLACK)
                isClickable = true
                addView(view, LayoutParams(MATCH_PARENT, MATCH_PARENT))
                addView(roundHome(), LayoutParams(context.dp(64), context.dp(64)).apply { setMargins(context.dp(24), context.dp(24), 0, 0) })
            })
        }

        override fun onHideCustomView() = leaveFullScreen()

        // Without this, Android shows a grey play button before a video has a picture.
        override fun getDefaultVideoPoster(): Bitmap = Bitmap.createBitmap(1, 1, Bitmap.Config.ARGB_8888)
    }

    private fun roundHome() = FrameLayout(context).apply {
        contentDescription = "Back to My Saga"
        background = context.rounded(Color.parseColor("#B3101418"), 32)
        addView(context.picture(R.drawable.ic_home), LayoutParams(context.dp(32), context.dp(32), Gravity.CENTER))
        onPress { leaveFullScreen() }
    }

    private fun leaveFullScreen() {
        val callback = fullScreen ?: return
        fullScreen = null
        stage(null)
        callback.onCustomViewHidden()
    }

    private fun giveUp(why: String) {
        Log.w(TAG, why)
        failed = true
        post { // not in the middle of the website's own call
            destroy()
            isPlayable = false
            site.visibility = INVISIBLE
            card.visibility = VISIBLE
            explain(VideoLock.State.FREE)
        }
    }

    private fun tryAgain() {
        failed = false
        refresh(inFront = true)
    }

    // --- the bar above it ---

    private fun bar() = LinearLayout(context).apply {
        gravity = Gravity.CENTER_VERTICAL
        val gap = context.dp(12)
        setPadding(gap, 0, gap, 0)
        fun pill(name: String, wide: LinearLayout.LayoutParams, color: Int, press: () -> Unit) =
            context.label(name, 21, color, Fonts.title).apply {
                gravity = Gravity.CENTER
                background = context.rounded(FIELD, 26)
                isSingleLine = true
                ellipsize = TextUtils.TruncateAt.END
                setPadding(gap, 0, gap, 0)
                onPress(press)
            }.also { addView(it, wide.apply { leftMargin = gap / 2; rightMargin = gap / 2 }) }
        val tall = context.dp(52)
        pill("Back", LinearLayout.LayoutParams(context.dp(96), tall), Colors.TEXT) { goBack() }
        searchPill = pill("Search YouTube", LinearLayout.LayoutParams(0, tall, 1f), Colors.MUTED) { openKeyboard() }
    }

    private fun openKeyboard() {
        if (!isPlayable || keyboard != null) return
        keyboard = SearchKeyboard(context, typed, onWords = ::keepWords, onSearch = { words ->
            closeKeyboard()
            web?.loadUrl(YouTubeSite.search(words))
        }, onClose = ::closeKeyboard).also { addView(it, LayoutParams(MATCH_PARENT, MATCH_PARENT)) }
    }

    private fun keepWords(words: String) {
        typed = words
        searchPill.text = words.ifEmpty { "Search YouTube" }
        searchPill.setTextColor(if (words.isEmpty()) Colors.MUTED else Colors.TEXT)
    }

    private fun closeKeyboard() {
        keyboard?.let(::removeView)
        keyboard = null
    }

    companion object {
        private const val TAG = "YouTubePage"
        internal val DARK = Color.parseColor("#0F0F0F")
        internal val RED = Color.parseColor("#E1002D")
        private val FIELD = Color.parseColor("#272727")
    }
}
