
package com.animexin

import android.annotation.SuppressLint
import android.app.Dialog
import android.content.Context
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.ViewGroup
import android.webkit.CookieManager
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import android.graphics.drawable.StateListDrawable
import com.lagradost.cloudstream3.CommonActivity
import com.lagradost.cloudstream3.app
import com.lagradost.nicehttp.NiceResponse
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

private const val CF_URL = "https://animexin.dev/"
private const val CF_UA =
    "Mozilla/5.0 (Windows NT 10.0; Win64; x64) " +
    "AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0 Safari/537.36"

object CfStore {
    private var context: Context? = null

    private val prefs
        get() = context?.getSharedPreferences(
            "animexin_cf",
            Context.MODE_PRIVATE
        )

    fun init(context: Context) {
        this.context = context.applicationContext
    }

    var enabled: Boolean
        get() = prefs?.getBoolean("enabled", true) ?: true
        set(value) {
            prefs?.edit()?.putBoolean("enabled", value)?.apply()
        }

    var autoOpen: Boolean
        get() = prefs?.getBoolean("auto_open", true) ?: true
        set(value) {
            prefs?.edit()?.putBoolean("auto_open", value)?.apply()
        }

    var categoriesRow: Boolean
        get() = prefs?.getBoolean("categories_row", true) ?: true
        set(value) {
            prefs?.edit()?.putBoolean("categories_row", value)?.apply()
        }

    // 0 = English, 1 = Indonesian, 2 = All Subtitles
    var subtitle: Int
        get() = prefs?.getInt("subtitle", 0) ?: 0
        set(value) {
            prefs?.edit()?.putInt("subtitle", value)?.apply()
        }

    var cookie: String
        get() = prefs?.getString("cookie", "") ?: ""
        set(value) {
            prefs?.edit()?.putString("cookie", value)?.apply()
        }

    var userAgent: String
        get() = prefs?.getString("ua", "") ?: ""
        set(value) {
            prefs?.edit()?.putString("ua", value)?.apply()
        }

    fun expireClearance() {
        CookieManager.getInstance().apply {
            setCookie(CF_URL, "cf_clearance=; Max-Age=0; path=/")
            setCookie(CF_URL, "cf_clearance=; Max-Age=0; path=/; domain=.animexin.dev")
            flush()
        }
    }

    fun clear() {
        cookie = ""
        userAgent = ""
        expireClearance()
    }
}

private fun Context.dp(value: Int): Int =
    (value * resources.displayMetrics.density).toInt()

// White outline when focused, so a TV remote shows where you are.
private fun Context.buttonBackground(): StateListDrawable {
    fun shape(focused: Boolean) = GradientDrawable().apply {
        setColor(if (focused) Color.rgb(105, 72, 180) else Color.rgb(35, 32, 49))
        cornerRadius = dp(14).toFloat()
        if (focused) setStroke(dp(3), Color.WHITE)
    }
    return StateListDrawable().apply {
        addState(intArrayOf(android.R.attr.state_focused), shape(true))
        addState(intArrayOf(android.R.attr.state_pressed), shape(true))
        addState(intArrayOf(), shape(false))
    }
}

private fun LinearLayout.label(value: String, size: Float, color: Int) {
    val view = TextView(context).apply {
        text = value
        textSize = size
        setTextColor(color)
        setTypeface(null, Typeface.BOLD)
        setPadding(0, context.dp(14), 0, context.dp(6))
    }
    addView(view)
}

private fun LinearLayout.option(title: () -> String, action: () -> Unit): Button {
    val button = Button(context).apply {
        text = title()
        isAllCaps = false
        textSize = 14f
        setTextColor(Color.WHITE)
        background = context.buttonBackground()
        setOnClickListener {
            action()
            text = title()
        }
    }
    val params = LinearLayout.LayoutParams(
        LinearLayout.LayoutParams.MATCH_PARENT,
        context.dp(52)
    )
    params.topMargin = context.dp(8)
    addView(button, params)
    return button
}

private fun onOff(value: Boolean) = if (value) "ON" else "OFF"

fun showSettings(context: Context) {
    CfStore.init(context)

    val dialog = Dialog(context, android.R.style.Theme_DeviceDefault_NoActionBar)

    val content = LinearLayout(context).apply {
        orientation = LinearLayout.VERTICAL
        setPadding(context.dp(20), context.dp(18), context.dp(20), context.dp(18))
        setBackgroundColor(Color.rgb(19, 17, 29))
    }

    val purple = Color.rgb(181, 151, 255)
    val subtitles = listOf("English", "Indonesian", "All Subtitles")

    content.label("ANIMEXIN SETTINGS", 20f, Color.WHITE)

    content.label("BROWSING", 11f, purple)
    val first = content.option({ "Categories row: ${onOff(CfStore.categoriesRow)}" }) {
        CfStore.categoriesRow = !CfStore.categoriesRow
        Toast.makeText(context, "Restart CloudStream to apply", Toast.LENGTH_SHORT).show()
    }

    content.label("PLAYBACK", 11f, purple)
    content.option({ "Preferred subtitles: ${subtitles[CfStore.subtitle]}" }) {
        CfStore.subtitle = (CfStore.subtitle + 1) % subtitles.size
    }

    content.label("CLOUDFLARE", 11f, purple)
    content.option({ "Challenge handling: ${onOff(CfStore.enabled)}" }) {
        CfStore.enabled = !CfStore.enabled
    }
    content.option({ "Open verification automatically: ${onOff(CfStore.autoOpen)}" }) {
        CfStore.autoOpen = !CfStore.autoOpen
    }
    content.option({ "Verify now" }) {
        dialog.dismiss()
        showCheck(context, CF_URL) { solved ->
            val message = if (solved) "Verification saved" else "No verification saved"
            Toast.makeText(context, message, Toast.LENGTH_SHORT).show()
        }
    }
    content.option({ "Clear saved cookies" }) {
        CfStore.clear()
        Toast.makeText(context, "Cookies cleared", Toast.LENGTH_SHORT).show()
    }
    content.option({ "Close" }) {
        dialog.dismiss()
    }

    dialog.setContentView(ScrollView(context).apply { addView(content) })
    dialog.show()

    val screenWidth = context.resources.displayMetrics.widthPixels
    dialog.window?.setLayout(
        minOf(context.dp(420), screenWidth - context.dp(24)),
        ViewGroup.LayoutParams.WRAP_CONTENT
    )
    first.requestFocus()
}

@SuppressLint("SetJavaScriptEnabled")
fun showCheck(
    context: Context,
    url: String,
    onDone: (Boolean) -> Unit
) {
    val handler = Handler(Looper.getMainLooper())

    val dialog = Dialog(
        context,
        android.R.style.Theme_DeviceDefault_NoActionBar
    )

    val web = WebView(context)

    web.settings.javaScriptEnabled = true
    web.settings.domStorageEnabled = true

    CookieManager.getInstance().apply {
        setAcceptCookie(true)
        setAcceptThirdPartyCookies(web, true)
    }

    // An old cookie would close this screen at once.
    CfStore.expireClearance()

    var solved = false
    var closed = false

    val poll = object : Runnable {
        override fun run() {
            if (closed) return

            val cookies = CookieManager.getInstance()
                .getCookie(url)
                .orEmpty()

            if ("cf_clearance=" in cookies) {
                solved = true

                CfStore.cookie = cookies
                CfStore.userAgent = web.settings.userAgentString

                CookieManager.getInstance().flush()
                dialog.dismiss()
            } else {
                handler.postDelayed(this, 1000)
            }
        }
    }

    web.webViewClient = object : WebViewClient() {
        override fun onPageFinished(
            view: WebView?,
            pageUrl: String?
        ) {
            super.onPageFinished(view, pageUrl)

            handler.removeCallbacks(poll)
            handler.post(poll)
        }
    }

    dialog.setContentView(web)

    dialog.setOnDismissListener {
        closed = true
        handler.removeCallbacks(poll)
        web.stopLoading()
        web.destroy()
        onDone(solved)
    }

    dialog.show()

    dialog.window?.setLayout(
        ViewGroup.LayoutParams.MATCH_PARENT,
        ViewGroup.LayoutParams.MATCH_PARENT
    )

    web.loadUrl(url)
    handler.postDelayed(poll, 1000)
}

private val cfCheckLock = Mutex()

private fun NiceResponse.isCloudflareBlocked(): Boolean {
    return (code == 403 || code == 503) &&
        (
            text.contains("Just a moment", true) ||
            text.contains("challenge-platform", true) ||
            text.contains("cf-chl-", true)
        )
}

suspend fun cfGet(
    url: String,
    referer: String,
    params: Map<String, String> = emptyMap()
): NiceResponse {

    suspend fun request(): NiceResponse {
        val headers = mutableMapOf(
            "User-Agent" to CfStore.userAgent.ifBlank { CF_UA },
            "Referer" to referer
        )

        if (CfStore.cookie.isNotBlank()) {
            headers["Cookie"] = CfStore.cookie
        }

        return app.get(
            url,
            params = params,
            headers = headers
        )
    }

    val first = request()

    if (!CfStore.enabled || !first.isCloudflareBlocked()) {
        return first
    }

    return cfCheckLock.withLock {
        val retry = request()

        if (!retry.isCloudflareBlocked()) {
            return@withLock retry
        }

        if (!CfStore.autoOpen) {
            return@withLock retry
        }

        val result = CompletableDeferred<Boolean>()

        withContext(Dispatchers.Main) {
            val activity = CommonActivity.activity

            if (activity == null) {
                result.complete(false)
            } else {
                showCheck(activity, url) { solved ->
                    result.complete(solved)
                }
            }
        }

        if (result.await()) {
            request()
        } else {
            retry
        }
    }
}
