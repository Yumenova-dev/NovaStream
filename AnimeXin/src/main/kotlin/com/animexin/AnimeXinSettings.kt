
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
import android.widget.Switch
import android.widget.TextView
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

    fun clear() {
        cookie = ""
        userAgent = ""

        CookieManager.getInstance().apply {
            setCookie(
                CF_URL,
                "cf_clearance=; Max-Age=0; path=/"
            )
            flush()
        }
    }
}

private fun Context.dp(value: Int): Int =
    (value * resources.displayMetrics.density).toInt()

private fun rounded(
    color: Int,
    radius: Float
): GradientDrawable {
    return GradientDrawable().apply {
        setColor(color)
        cornerRadius = radius
    }
}

private fun settingsText(
    context: Context,
    value: String,
    size: Float,
    color: Int,
    bold: Boolean = false
): TextView {
    return TextView(context).apply {
        text = value
        textSize = size
        setTextColor(color)

        if (bold) {
            setTypeface(null, Typeface.BOLD)
        }
    }
}

private fun settingsButton(
    context: Context,
    title: String,
    action: () -> Unit
): Button {
    return Button(context).apply {
        text = title
        isAllCaps = false
        textSize = 14f
        setTextColor(Color.WHITE)

        background = rounded(
            Color.rgb(105, 72, 180),
            context.dp(14).toFloat()
        )

        setOnClickListener {
            action()
        }
    }
}

private fun settingsSwitch(
    context: Context,
    title: String,
    description: String,
    initial: Boolean,
    onChanged: (Boolean) -> Unit
): LinearLayout {

    val row = LinearLayout(context).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL

        setPadding(
            context.dp(16),
            context.dp(14),
            context.dp(12),
            context.dp(14)
        )

        background = rounded(
            Color.rgb(35, 32, 49),
            context.dp(16).toFloat()
        )
    }

    val textColumn = LinearLayout(context).apply {
        orientation = LinearLayout.VERTICAL

        layoutParams = LinearLayout.LayoutParams(
            0,
            LinearLayout.LayoutParams.WRAP_CONTENT,
            1f
        )
    }

    textColumn.addView(
        settingsText(
            context,
            title,
            15f,
            Color.WHITE,
            true
        )
    )

    val descriptionView = settingsText(
        context,
        description,
        12f,
        Color.rgb(174, 169, 190)
    )

    val descriptionParams = LinearLayout.LayoutParams(
        LinearLayout.LayoutParams.MATCH_PARENT,
        LinearLayout.LayoutParams.WRAP_CONTENT
    )

    descriptionParams.topMargin = context.dp(5)
    textColumn.addView(descriptionView, descriptionParams)

    val toggle = Switch(context).apply {
        isChecked = initial

        thumbTintList =
            android.content.res.ColorStateList.valueOf(Color.WHITE)

        trackTintList =
            android.content.res.ColorStateList.valueOf(
                Color.rgb(139, 103, 220)
            )

        setOnCheckedChangeListener { _, checked ->
            onChanged(checked)
        }
    }

    row.addView(textColumn)
    row.addView(toggle)

    return row
}

fun showSettings(context: Context) {
    CfStore.init(context)

    val dialog = Dialog(
        context,
        android.R.style.Theme_DeviceDefault_NoActionBar
    )

    val root = LinearLayout(context).apply {
        orientation = LinearLayout.VERTICAL

        setPadding(
            context.dp(20),
            context.dp(22),
            context.dp(20),
            context.dp(18)
        )

        background = rounded(
            Color.rgb(19, 17, 29),
            context.dp(24).toFloat()
        )
    }

    val scroll = ScrollView(context)

    val content = LinearLayout(context).apply {
        orientation = LinearLayout.VERTICAL
    }

    val header = LinearLayout(context).apply {
        orientation = LinearLayout.VERTICAL
    }

    header.addView(
        settingsText(
            context,
            "ANIMEXIN",
            23f,
            Color.WHITE,
            true
        )
    )

    val subtitle = settingsText(
        context,
        "PREMIUM EXTENSION SETTINGS  •  V2",
        10f,
        Color.rgb(181, 151, 255),
        true
    )

    val subtitleParams = LinearLayout.LayoutParams(
        LinearLayout.LayoutParams.WRAP_CONTENT,
        LinearLayout.LayoutParams.WRAP_CONTENT
    )

    subtitleParams.topMargin = context.dp(5)
    header.addView(subtitle, subtitleParams)
    content.addView(header)

    val section = settingsText(
        context,
        "PROTECTION",
        11f,
        Color.rgb(181, 151, 255),
        true
    )

    val sectionParams = LinearLayout.LayoutParams(
        LinearLayout.LayoutParams.WRAP_CONTENT,
        LinearLayout.LayoutParams.WRAP_CONTENT
    )

    sectionParams.topMargin = context.dp(26)
    sectionParams.bottomMargin = context.dp(12)
    content.addView(section, sectionParams)

    content.addView(
        settingsSwitch(
            context,
            "Cloudflare Protection",
            "Enable or disable Cloudflare challenge handling.",
            CfStore.enabled
        ) {
            CfStore.enabled = it
        }
    )

    val autoOpen = settingsSwitch(
        context,
        "Automatically Open WebView",
        "Open verification when a challenge is detected.",
        CfStore.autoOpen
    ) {
        CfStore.autoOpen = it
    }

    val autoParams = LinearLayout.LayoutParams(
        LinearLayout.LayoutParams.MATCH_PARENT,
        LinearLayout.LayoutParams.WRAP_CONTENT
    )

    autoParams.topMargin = context.dp(10)
    content.addView(autoOpen, autoParams)

    val actionsTitle = settingsText(
        context,
        "MANUAL ACTIONS",
        11f,
        Color.rgb(181, 151, 255),
        true
    )

    val actionsParams = LinearLayout.LayoutParams(
        LinearLayout.LayoutParams.WRAP_CONTENT,
        LinearLayout.LayoutParams.WRAP_CONTENT
    )

    actionsParams.topMargin = context.dp(26)
    actionsParams.bottomMargin = context.dp(10)
    content.addView(actionsTitle, actionsParams)

    val verify = settingsButton(
        context,
        "Solve Cloudflare Verification"
    ) {
        dialog.dismiss()
        showCheck(context, CF_URL) {}
    }

    content.addView(
        verify,
        LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            context.dp(48)
        )
    )

    val clear = settingsButton(
        context,
        "Clear Saved Cookies"
    ) {
        CfStore.clear()
    }

    val clearParams = LinearLayout.LayoutParams(
        LinearLayout.LayoutParams.MATCH_PARENT,
        context.dp(48)
    )

    clearParams.topMargin = context.dp(10)
    content.addView(clear, clearParams)

    val note = settingsText(
        context,
        "Your preferences are saved automatically.",
        11f,
        Color.rgb(145, 139, 162)
    )

    val noteParams = LinearLayout.LayoutParams(
        LinearLayout.LayoutParams.WRAP_CONTENT,
        LinearLayout.LayoutParams.WRAP_CONTENT
    )

    noteParams.topMargin = context.dp(20)
    content.addView(note, noteParams)

    scroll.addView(content)

    root.addView(
        scroll,
        LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            0,
            1f
        )
    )

    val close = settingsButton(context, "Close") {
        dialog.dismiss()
    }

    val closeParams = LinearLayout.LayoutParams(
        LinearLayout.LayoutParams.MATCH_PARENT,
        context.dp(46)
    )

    closeParams.topMargin = context.dp(14)
    root.addView(close, closeParams)

    dialog.setContentView(root)
    dialog.show()

    dialog.window?.apply {
        setBackgroundDrawableResource(android.R.color.transparent)

        setLayout(
            context.dp(360),
            LinearLayout.LayoutParams.WRAP_CONTENT
        )
    }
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
    web.settings.userAgentString = CF_UA

    CookieManager.getInstance().apply {
        setAcceptCookie(true)
        setAcceptThirdPartyCookies(web, true)
    }

    var solved = false

    val poll = object : Runnable {
        override fun run() {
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
