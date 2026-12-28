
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

private val NOVA_BG = Color.rgb(15, 13, 24)
private val NOVA_CARD = Color.rgb(31, 27, 45)
private val NOVA_PURPLE = Color.rgb(157, 112, 255)
private val NOVA_LIGHT = Color.rgb(205, 183, 255)
private val NOVA_MUTED = Color.rgb(165, 158, 183)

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

private fun Context.roundedBackground(
    color: Int,
    radius: Int = 16,
    strokeColor: Int = Color.TRANSPARENT
): GradientDrawable {
    return GradientDrawable().apply {
        setColor(color)
        cornerRadius = dp(radius).toFloat()
        if (strokeColor != Color.TRANSPARENT) {
            setStroke(dp(1), strokeColor)
        }
    }
}

private fun Context.buttonBackground(): StateListDrawable {
    fun shape(focused: Boolean, pressed: Boolean = false) =
        GradientDrawable().apply {
            setColor(
                when {
                    pressed -> Color.rgb(117, 76, 204)
                    focused -> Color.rgb(105, 72, 180)
                    else -> NOVA_CARD
                }
            )
            cornerRadius = dp(14).toFloat()
            setStroke(
                dp(if (focused) 2 else 1),
                if (focused) Color.WHITE else Color.rgb(65, 55, 88)
            )
        }

    return StateListDrawable().apply {
        addState(
            intArrayOf(android.R.attr.state_focused),
            shape(true)
        )
        addState(
            intArrayOf(android.R.attr.state_pressed),
            shape(false, true)
        )
        addState(intArrayOf(), shape(false))
    }
}

private fun LinearLayout.label(
    value: String,
    size: Float,
    color: Int
) {
    val view = TextView(context).apply {
        text = value
        textSize = size
        setTextColor(color)
        setTypeface(null, Typeface.BOLD)
        setPadding(0, context.dp(14), 0, context.dp(6))
    }
    addView(view)
}

private fun LinearLayout.description(value: String) {
    val view = TextView(context).apply {
        text = value
        textSize = 12f
        setTextColor(NOVA_MUTED)
        setLineSpacing(context.dp(2).toFloat(), 1f)
        setPadding(0, 0, 0, context.dp(8))
    }

    addView(
        view,
        LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            LinearLayout.LayoutParams.WRAP_CONTENT
        )
    )
}

private fun LinearLayout.option(
    title: () -> String,
    action: () -> Unit
): Button {
    val button = Button(context).apply {
        text = title()
        isAllCaps = false
        textSize = 14f
        setTextColor(Color.WHITE)
        background = context.buttonBackground()
        gravity = Gravity.CENTER_VERTICAL or Gravity.START
        setPadding(context.dp(14), 0, context.dp(14), 0)

        setOnClickListener {
            action()
            text = title()
        }
    }

    val params = LinearLayout.LayoutParams(
        LinearLayout.LayoutParams.MATCH_PARENT,
        context.dp(54)
    )

    params.topMargin = context.dp(8)
    addView(button, params)

    return button
}

private fun onOff(value: Boolean) =
    if (value) "ON" else "OFF"

private fun settingsHeader(context: Context): LinearLayout {
    val header = LinearLayout(context).apply {
        orientation = LinearLayout.VERTICAL
        gravity = Gravity.CENTER_VERTICAL
        setPadding(
            context.dp(18),
            context.dp(20),
            context.dp(18),
            context.dp(20)
        )

        background = GradientDrawable(
            GradientDrawable.Orientation.LEFT_RIGHT,
            intArrayOf(
                Color.rgb(92, 54, 165),
                Color.rgb(52, 37, 91),
                Color.rgb(35, 29, 55)
            )
        ).apply {
            cornerRadius = context.dp(20).toFloat()
        }
    }

    val brand = TextView(context).apply {
        text = "N O V A"
        textSize = 25f
        setTextColor(Color.WHITE)
        setTypeface(null, Typeface.BOLD)
        letterSpacing = 0.08f
    }

    val heading = TextView(context).apply {
        text = "Settings"
        textSize = 17f
        setTextColor(Color.WHITE)
        setTypeface(null, Typeface.BOLD)
        setPadding(0, context.dp(5), 0, 0)
    }

    val subtitle = TextView(context).apply {
        text = "Personalise your streaming experience"
        textSize = 12f
        setTextColor(NOVA_LIGHT)
        setPadding(0, context.dp(4), 0, 0)
    }

    header.addView(brand)
    header.addView(heading)
    header.addView(subtitle)

    return header
}

fun showSettings(context: Context) {
    CfStore.init(context)

    val dialog = Dialog(
        context,
        android.R.style.Theme_DeviceDefault_NoActionBar
    )

    val content = LinearLayout(context).apply {
        orientation = LinearLayout.VERTICAL
        setPadding(
            context.dp(18),
            context.dp(18),
            context.dp(18),
            context.dp(20)
        )
        background = GradientDrawable(
            GradientDrawable.Orientation.TOP_BOTTOM,
            intArrayOf(
                Color.rgb(22, 18, 34),
                NOVA_BG
            )
        )
    }

    val subtitles = listOf(
        "English",
        "Indonesian",
        "All Subtitles"
    )

    content.addView(
        settingsHeader(context),
        LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            LinearLayout.LayoutParams.WRAP_CONTENT
        ).apply {
            bottomMargin = context.dp(8)
        }
    )

    content.label("BROWSING", 11f, NOVA_LIGHT)
    content.description(
        "Control how Browse appears on your CloudStream home screen."
    )

    val first = content.option({
        "Show Browse row     •     ${onOff(CfStore.categoriesRow)}"
    }) {
        CfStore.categoriesRow = !CfStore.categoriesRow

        Toast.makeText(
            context,
            "Restart CloudStream to apply",
            Toast.LENGTH_SHORT
        ).show()
    }

    content.label("PLAYBACK", 11f, NOVA_LIGHT)
    content.description(
        "Choose your preferred subtitle language."
    )

    content.option({
        val selected = subtitles.getOrElse(CfStore.subtitle) {
            subtitles[0]
        }
        "Preferred subtitles     •     $selected"
    }) {
        CfStore.subtitle =
            (CfStore.subtitle + 1) % subtitles.size
    }

    content.label("CLOUDFLARE", 11f, NOVA_LIGHT)
    content.description(
        "Manage website verification and saved access cookies."
    )

    content.option({
        "Challenge handling     •     ${onOff(CfStore.enabled)}"
    }) {
        CfStore.enabled = !CfStore.enabled
    }

    content.option({
        "Automatic verification     •     ${onOff(CfStore.autoOpen)}"
    }) {
        CfStore.autoOpen = !CfStore.autoOpen
    }

    content.option({
        "Verify now"
    }) {
        dialog.dismiss()

        showCheck(context, CF_URL) { solved ->
            val message = if (solved) {
                "Verification saved"
            } else {
                "No verification saved"
            }

            Toast.makeText(
                context,
                message,
                Toast.LENGTH_SHORT
            ).show()
        }
    }

    content.option({
        "Clear saved cookies"
    }) {
        CfStore.clear()

        Toast.makeText(
            context,
            "Cookies cleared",
            Toast.LENGTH_SHORT
        ).show()
    }

    content.label("NOVA", 11f, NOVA_LIGHT)

    content.option({
        "Close settings"
    }) {
        dialog.dismiss()
    }

    val scroll = ScrollView(context).apply {
        isFillViewport = true
        clipToPadding = false
        addView(content)
        setBackgroundColor(NOVA_BG)
    }

    dialog.setContentView(scroll)
    dialog.show()

    val screenWidth = context.resources.displayMetrics.widthPixels
    val screenHeight = context.resources.displayMetrics.heightPixels

    dialog.window?.setBackgroundDrawableResource(
        android.R.color.transparent
    )

    dialog.window?.setLayout(
        minOf(context.dp(440), screenWidth - context.dp(24)),
        minOf(
            context.dp(680),
            screenHeight - context.dp(48)
        )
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
