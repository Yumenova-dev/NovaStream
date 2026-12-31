
package com.novastream.shared.cloudflare

import android.app.Dialog
import android.content.Context
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.webkit.CookieManager
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView
import com.lagradost.cloudstream3.CommonActivity
import com.lagradost.nicehttp.NiceResponse
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.net.URI
import java.util.concurrent.ConcurrentHashMap

/**
 * Shared Cloudflare verification engine for NovaStream extensions.
 *
 * Each extension has its own saved preferences and cookies.
 * All extensions use the same branded verification interface.
 */
object NovaCloudflare {

    private const val DEFAULT_UA =
        "Mozilla/5.0 (Windows NT 10.0; Win64; x64) " +
        "AppleWebKit/537.36 (KHTML, like Gecko) " +
        "Chrome/131.0 Safari/537.36"

    private const val PREF_ENABLED = "enabled"
    private const val PREF_AUTO = "auto_open"
    private const val PREF_COOKIE = "cookie"
    private const val PREF_UA = "user_agent"

    private val locks = ConcurrentHashMap<String, Mutex>()

    private fun preferences(
        context: Context,
        extensionId: String
    ) = context.applicationContext.getSharedPreferences(
        "nova_cloudflare_$extensionId",
        Context.MODE_PRIVATE
    )

    private fun lockFor(extensionId: String): Mutex {
        return locks.getOrPut(extensionId) { Mutex() }
    }

    // ------------------------------------------------
    // Extension settings
    // ------------------------------------------------

    fun isEnabled(
        context: Context,
        extensionId: String
    ): Boolean {
        return preferences(context, extensionId)
            .getBoolean(PREF_ENABLED, true)
    }

    fun setEnabled(
        context: Context,
        extensionId: String,
        value: Boolean
    ) {
        preferences(context, extensionId)
            .edit()
            .putBoolean(PREF_ENABLED, value)
            .apply()
    }

    fun isAutoEnabled(
        context: Context,
        extensionId: String
    ): Boolean {
        return preferences(context, extensionId)
            .getBoolean(PREF_AUTO, true)
    }

    fun setAutoEnabled(
        context: Context,
        extensionId: String,
        value: Boolean
    ) {
        preferences(context, extensionId)
            .edit()
            .putBoolean(PREF_AUTO, value)
            .apply()
    }

    fun savedCookie(
        context: Context,
        extensionId: String
    ): String {
        return preferences(context, extensionId)
            .getString(PREF_COOKIE, "")
            .orEmpty()
    }

    fun savedUserAgent(
        context: Context,
        extensionId: String
    ): String {
        return preferences(context, extensionId)
            .getString(PREF_UA, "")
            .orEmpty()
    }

    private fun saveVerification(
        context: Context,
        extensionId: String,
        cookie: String,
        userAgent: String
    ) {
        preferences(context, extensionId)
            .edit()
            .putString(PREF_COOKIE, cookie)
            .putString(PREF_UA, userAgent)
            .apply()
    }

    fun clear(
        context: Context,
        extensionId: String,
        websiteUrl: String
    ) {
        preferences(context, extensionId)
            .edit()
            .remove(PREF_COOKIE)
            .remove(PREF_UA)
            .apply()

        expireClearance(websiteUrl)
    }

    // ------------------------------------------------
    // Cookie helpers
    // ------------------------------------------------

    private fun websiteOrigin(url: String): String? {
        return try {
            val uri = URI(url)
            "${uri.scheme}://${uri.host}/"
        } catch (_: Exception) {
            null
        }
    }

    private fun expireClearance(url: String) {
        val origin = websiteOrigin(url) ?: return

        try {
            CookieManager.getInstance().apply {
                setCookie(
                    origin,
                    "cf_clearance=; Max-Age=0; path=/"
                )

                val host = URI(origin).host

                if (!host.isNullOrBlank()) {
                    setCookie(
                        origin,
                        "cf_clearance=; Max-Age=0; path=/; domain=$host"
                    )
                }

                flush()
            }
        } catch (_: Exception) {
            // Cookie cleanup must not crash an extension.
        }
    }

    private fun hasClearance(cookie: String): Boolean {
        return cookie.split(";").any { part ->
            val pieces = part.trim().split("=", limit = 2)

            pieces.size == 2 &&
                pieces[0].trim() == "cf_clearance" &&
                pieces[1].isNotBlank()
        }
    }

    // ------------------------------------------------
    // Website information
    // ------------------------------------------------

    private fun websiteName(url: String): String {
        return try {
            URI(url).host
                ?.removePrefix("www.")
                ?.ifBlank { "Website" }
                ?: "Website"
        } catch (_: Exception) {
            "Website"
        }
    }

    // ------------------------------------------------
    // Cloudflare detection
    // ------------------------------------------------

    private fun NiceResponse.isCloudflareChallenge(): Boolean {
        if (code != 403 && code != 503) return false

        return text.contains("Just a moment", true) ||
            text.contains("challenge-platform", true) ||
            text.contains("cf-chl-", true) ||
            text.contains("Enable JavaScript and cookies", true)
    }

    // ------------------------------------------------
    // Shared request engine
    // ------------------------------------------------

    suspend fun get(
        context: Context,
        extensionId: String,
        url: String,
        referer: String,
        userAgent: String = DEFAULT_UA,
        params: Map<String, String> = emptyMap(),
        request: suspend (
            headers: Map<String, String>,
            params: Map<String, String>
        ) -> NiceResponse
    ): NiceResponse {

        val appContext = context.applicationContext

        suspend fun performRequest(): NiceResponse {
            val headers = mutableMapOf(
                "User-Agent" to savedUserAgent(
                    appContext,
                    extensionId
                ).ifBlank { userAgent },

                "Referer" to referer
            )

            val cookie = savedCookie(
                appContext,
                extensionId
            )

            if (cookie.isNotBlank()) {
                headers["Cookie"] = cookie
            }

            return request(headers, params)
        }

        val first = performRequest()

        if (!isEnabled(appContext, extensionId) ||
            !first.isCloudflareChallenge()
        ) {
            return first
        }

        return lockFor(extensionId).withLock {

            val retry = performRequest()

            if (!retry.isCloudflareChallenge()) {
                return@withLock retry
            }

            if (!isAutoEnabled(appContext, extensionId)) {
                return@withLock retry
            }

            val result = CompletableDeferred<Boolean>()

            withContext(Dispatchers.Main) {
                val activity = CommonActivity.activity

                if (activity == null) {
                    result.complete(false)
                } else {
                    showVerification(
                        context = activity,
                        extensionId = extensionId,
                        websiteUrl = url,
                        userAgent = userAgent
                    ) { solved ->
                        result.complete(solved)
                    }
                }
            }

            if (result.await()) {
                performRequest()
            } else {
                retry
            }
        }
    }

    // ------------------------------------------------
    // NOVA verification interface
    // ------------------------------------------------

    private const val BG = 0xFF202020.toInt()
    private const val PANEL = 0xFF292929.toInt()
    private const val PURPLE = 0xFF7770E8.toInt()
    private const val GREEN = 0xFF35C878.toInt()
    private const val MUTED = 0xFFAAAAAA.toInt()
    private const val WHITE = 0xFFFFFFFF.toInt()

    private fun rounded(
        color: Int,
        radius: Float
    ) = GradientDrawable().apply {
        setColor(color)
        cornerRadius = radius
    }

    private fun makeButton(
        context: Context,
        label: String,
        backgroundColor: Int
    ): Button {
        val density =
            context.resources.displayMetrics.density

        return Button(context).apply {
            text = label
            isAllCaps = false
            textSize = 14f
            setTextColor(WHITE)
            minHeight = 0
            minimumHeight = 0
            minWidth = 0
            minimumWidth = 0
            setPadding(
                (12 * density).toInt(),
                0,
                (12 * density).toInt(),
                0
            )
            background = rounded(
                backgroundColor,
                18f * density
            )
        }
    }

    /**
     * Opens the actual protected website.
     * The Cloudflare challenge is never simulated.
     */
    fun showVerification(
        context: Context,
        extensionId: String,
        websiteUrl: String,
        userAgent: String = DEFAULT_UA,
        onDone: (Boolean) -> Unit
    ) {
        val handler = Handler(Looper.getMainLooper())

        val dialog = Dialog(
            context,
            android.R.style.Theme_DeviceDefault_NoActionBar
        )

        val density =
            context.resources.displayMetrics.density

        fun dp(value: Int) =
            (value * density).toInt()

        val site = websiteName(websiteUrl)

        val root = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(
                dp(18),
                dp(18),
                dp(18),
                dp(14)
            )
            setBackgroundColor(BG)
        }

        // --------------------------------------------
        // Header
        // --------------------------------------------

        val header = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(
                dp(2),
                dp(12),
                dp(2),
                dp(16)
            )
        }

        val shield = TextView(context).apply {
            text = "✓"
            textSize = 29f
            gravity = Gravity.CENTER
            setTypeface(null, Typeface.BOLD)
            setTextColor(GREEN)
            background = rounded(
                0xFF343052.toInt(),
                dp(50).toFloat()
            )
        }

        header.addView(
            shield,
            LinearLayout.LayoutParams(
                dp(50),
                dp(50)
            )
        )

        val heading = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(12), 0, dp(4), 0)
        }

        val title = TextView(context).apply {
            text = "Quick security check"
            textSize = 19f
            setTypeface(null, Typeface.BOLD)
            setTextColor(WHITE)
        }

        val subtitle = TextView(context).apply {
            text = "$site · protected by Cloudflare"
            textSize = 13f
            setTextColor(MUTED)
            maxLines = 1
        }

        heading.addView(title)
        heading.addView(subtitle)

        header.addView(
            heading,
            LinearLayout.LayoutParams(
                0,
                ViewGroup.LayoutParams.WRAP_CONTENT,
                1f
            )
        )

        val close = TextView(context).apply {
            text = "×"
            textSize = 34f
            gravity = Gravity.CENTER
            setTextColor(MUTED)
            setPadding(dp(8), 0, dp(4), 0)
            setOnClickListener {
                finish(false)
            }
        }

        header.addView(
            close,
            LinearLayout.LayoutParams(
                dp(42),
                dp(50)
            )
        )

        // --------------------------------------------
        // Actual website WebView
        // --------------------------------------------

        val web = WebView(context).apply {
            setBackgroundColor(Color.BLACK)
            isVerticalScrollBarEnabled = true
            isHorizontalScrollBarEnabled = false
            overScrollMode = View.OVER_SCROLL_NEVER
        }

        web.settings.apply {
            javaScriptEnabled = true
            domStorageEnabled = true
            loadsImagesAutomatically = true
            javaScriptCanOpenWindowsAutomatically = true
            userAgentString = userAgent
        }

        CookieManager.getInstance().apply {
            setAcceptCookie(true)
            setAcceptThirdPartyCookies(web, true)
        }

        var solved = false
        var closed = false
        var callbackSent = false

        // --------------------------------------------
        // Status area
        // --------------------------------------------

        val status = TextView(context).apply {
            text = "Checking website security..."
            textSize = 14f
            setTextColor(GREEN)
            setPadding(
                0,
                dp(16),
                0,
                dp(8)
            )
        }

        val helper = TextView(context).apply {
            text =
                "Complete the security check if one appears. " +
                "This screen closes automatically after verification."
            textSize = 12f
            setTextColor(MUTED)
            setPadding(
                0,
                dp(2),
                0,
                dp(12)
            )
        }

        // --------------------------------------------
        // Finish and callback
        // --------------------------------------------

        fun finish(success: Boolean) {
            if (closed) return

            solved = success
            dialog.dismiss()
        }

        // --------------------------------------------
        // Automatic Cloudflare cookie detection
        // --------------------------------------------

        val poll = object : Runnable {
            override fun run() {
                if (closed || solved) return

                val cookies = try {
                    CookieManager.getInstance()
                        .getCookie(websiteUrl)
                        .orEmpty()
                } catch (_: Exception) {
                    ""
                }

                if (hasClearance(cookies)) {

                    // Save the complete cookie string for this extension.
                    saveVerification(
                        context,
                        extensionId,
                        cookies,
                        web.settings.userAgentString
                    )

                    CookieManager.getInstance().flush()

                    status.text =
                        "Verified! Loading $site..."

                    status.setTextColor(GREEN)

                    helper.text =
                        "Verification successful. Returning to the website..."

                    solved = true

                    // Give the success status time to appear,
                    // then close the verification screen.
                    handler.postDelayed(
                        {
                            finish(true)
                        },
                        750
                    )
                } else {
                    handler.postDelayed(this, 900)
                }
            }
        }

        // --------------------------------------------
        // WebView navigation
        // --------------------------------------------

        web.webViewClient = object : WebViewClient() {

            override fun onPageFinished(
                view: WebView?,
                pageUrl: String?
            ) {
                super.onPageFinished(view, pageUrl)

                if (!closed && !solved) {
                    status.text =
                        "Complete the Cloudflare security check"

                    status.setTextColor(GREEN)

                    handler.removeCallbacks(poll)
                    handler.post(poll)
                }
            }
        }

        // --------------------------------------------
        // Reload and Cancel buttons
        // --------------------------------------------

        val actions = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.END or Gravity.CENTER_VERTICAL
        }

        val reload = makeButton(
            context,
            "Reload",
            PURPLE
        )

        val cancel = makeButton(
            context,
            "Cancel",
            0xFF303030.toInt()
        )

        actions.addView(
            reload,
            LinearLayout.LayoutParams(
                dp(112),
                dp(50)
            ).apply {
                rightMargin = dp(10)
            }
        )

        actions.addView(
            cancel,
            LinearLayout.LayoutParams(
                dp(112),
                dp(50)
            )
        )

        reload.setOnClickListener {
            if (solved || closed) return@setOnClickListener

            status.text = "Checking website security..."
            status.setTextColor(GREEN)

            web.reload()

            handler.removeCallbacks(poll)
            handler.postDelayed(poll, 900)
        }

        cancel.setOnClickListener {
            finish(false)
        }

        // --------------------------------------------
        // Assemble interface
        // --------------------------------------------

        root.addView(header)

        root.addView(
            web,
            LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                0,
                1f
            )
        )

        root.addView(status)
        root.addView(helper)
        root.addView(actions)

        dialog.setContentView(root)

        dialog.setOnDismissListener {
            closed = true

            handler.removeCallbacks(poll)

            try {
                web.stopLoading()
                web.destroy()
            } catch (_: Exception) {
                // Ignore WebView cleanup errors.
            }

            if (!callbackSent) {
                callbackSent = true
                onDone(solved)
            }
        }

        dialog.show()

        dialog.window?.apply {
            setBackgroundDrawableResource(
                android.R.color.transparent
            )

            setLayout(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )
        }

        web.loadUrl(websiteUrl)
        handler.postDelayed(poll, 900)
    }
}
