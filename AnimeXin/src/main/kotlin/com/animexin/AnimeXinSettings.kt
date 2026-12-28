
package com.animexin

import android.content.Context
import android.app.Dialog
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.StateListDrawable
import android.view.Gravity
import android.view.ViewGroup
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import com.lagradost.cloudstream3.app
import com.lagradost.nicehttp.NiceResponse
import com.novastream.shared.cloudflare.NovaCloudflare

private const val CF_URL = "https://animexin.dev/"
private const val CF_EXTENSION_ID = "animexin"

private const val CF_UA =
    "Mozilla/5.0 (Windows NT 10.0; Win64; x64) " +
    "AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0 Safari/537.36"

private val NOVA_BG = Color.rgb(15, 13, 24)
private val NOVA_CARD = Color.rgb(31, 27, 45)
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

    fun applicationContext(): Context {
        return context
            ?: throw IllegalStateException(
                "AnimeXin Cloudflare context is not initialized"
            )
    }

    var enabled: Boolean
        get() = context?.let {
            NovaCloudflare.isEnabled(it, CF_EXTENSION_ID)
        } ?: true
        set(value) {
            context?.let {
                NovaCloudflare.setEnabled(it, CF_EXTENSION_ID, value)
            }
        }

    var autoOpen: Boolean
        get() = context?.let {
            NovaCloudflare.isAutoEnabled(it, CF_EXTENSION_ID)
        } ?: true
        set(value) {
            context?.let {
                NovaCloudflare.setAutoEnabled(it, CF_EXTENSION_ID, value)
            }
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

    val cookie: String
        get() = context?.let {
            NovaCloudflare.savedCookie(it, CF_EXTENSION_ID)
        }.orEmpty()

    val userAgent: String
        get() = context?.let {
            NovaCloudflare.savedUserAgent(it, CF_EXTENSION_ID)
        }.orEmpty()

    fun clear() {
        context?.let {
            NovaCloudflare.clear(
                it,
                CF_EXTENSION_ID,
                CF_URL
            )
        }
    }
}

private fun Context.dp(value: Int): Int =
    (value * resources.displayMetrics.density).toInt()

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
    addView(
        TextView(context).apply {
            text = value
            textSize = size
            setTextColor(color)
            setTypeface(null, Typeface.BOLD)
            setPadding(0, context.dp(14), 0, context.dp(6))
        }
    )
}

private fun LinearLayout.description(value: String) {
    addView(
        TextView(context).apply {
            text = value
            textSize = 12f
            setTextColor(NOVA_MUTED)
            setLineSpacing(context.dp(2).toFloat(), 1f)
            setPadding(0, 0, 0, context.dp(8))
        },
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

    addView(
        button,
        LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            context.dp(54)
        ).apply {
            topMargin = context.dp(8)
        }
    )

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

    header.addView(
        TextView(context).apply {
            text = "N O V A"
            textSize = 25f
            setTextColor(Color.WHITE)
            setTypeface(null, Typeface.BOLD)
            letterSpacing = 0.08f
        }
    )

    header.addView(
        TextView(context).apply {
            text = "Settings"
            textSize = 17f
            setTextColor(Color.WHITE)
            setTypeface(null, Typeface.BOLD)
            setPadding(0, context.dp(5), 0, 0)
        }
    )

    header.addView(
        TextView(context).apply {
            text = "Personalise your streaming experience"
            textSize = 12f
            setTextColor(NOVA_LIGHT)
            setPadding(0, context.dp(4), 0, 0)
        }
    )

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
        "Shared NovaStream verification for this extension."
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

        NovaCloudflare.clear(
            context,
            CF_EXTENSION_ID,
            CF_URL
        )

        NovaCloudflare.showVerification(
            context = context,
            extensionId = CF_EXTENSION_ID,
            websiteUrl = CF_URL,
            userAgent = CF_UA
        ) { solved ->
            Toast.makeText(
                context,
                if (solved) {
                    "Verification saved"
                } else {
                    "Verification cancelled or not completed"
                },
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

/**
 * Compatibility wrapper for the existing AnimeXin scraper.
 * All requests now pass through the shared NovaCloudflare engine.
 */
suspend fun cfGet(
    url: String,
    referer: String,
    params: Map<String, String> = emptyMap()
): NiceResponse {

    val appContext = CfStore.applicationContext()

    return NovaCloudflare.get(
        context = appContext,
        extensionId = CF_EXTENSION_ID,
        url = url,
        referer = referer,
        userAgent = CF_UA,
        params = params
    ) { headers, requestParams ->
        app.get(
            url,
            params = requestParams,
            headers = headers
        )
    }
}
