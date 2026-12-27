package com.animexin

import android.app.AlertDialog
import android.content.Context
import android.widget.Toast
import androidx.fragment.app.FragmentActivity
import com.lagradost.cloudstream3.CommonActivity
import com.animexin.browse.NovaBrowse
import com.animexin.browse.NovaBrowseProvider
import com.animexin.browse.NovaBrowseScreen

object NovaBrowseLauncher {

    fun show(context: Context, api: AnimeXin) {
        AlertDialog.Builder(context)
            .setTitle("ANIMEXIN")
            .setItems(
                arrayOf(
                    "Browse Anime",
                    "AnimeXin Settings"
                )
            ) { _, position ->
                when (position) {
                    0 -> openBrowse(context, api)
                    1 -> showSettings(context)
                }
            }
            .show()
    }

    private fun openBrowse(context: Context, api: AnimeXin) {
        val browser = NovaBrowse(
            mainUrl = api.mainUrl,
            searchProvider = { query, page ->
                NovaBrowseProvider.search(
                    query,
                    page,
                    api.mainUrl
                )
            },
            pageProvider = { url, _ ->
                NovaBrowseProvider.browse(
                    url,
                    api.mainUrl
                )
            }
        )

        NovaBrowseScreen.show(context, browser) { url ->
            openAnime(context, url)
        }
    }

    private fun openAnime(context: Context, url: String) {
        try {
            val activity = CommonActivity.activity
                ?: context as? FragmentActivity
                ?: throw IllegalStateException("CloudStream activity unavailable")

            val mainActivityClass = Class.forName(
                "com.lagradost.cloudstream3.MainActivity"
            )

            val companion = mainActivityClass
                .getField("Companion")
                .get(null)

            val handler = companion.javaClass.methods.firstOrNull {
                it.name == "handleAppIntentUrl" &&
                    it.parameterTypes.size == 4
            } ?: throw NoSuchMethodException(
                "CloudStream navigation handler not found"
            )

            val result = handler.invoke(
                companion,
                activity,
                url,
                false,
                null
            ) as? Boolean ?: false

            if (!result) {
                Toast.makeText(
                    context,
                    "CloudStream could not open this anime",
                    Toast.LENGTH_LONG
                ).show()
            }

        } catch (error: Exception) {
            Toast.makeText(
                context,
                "Unable to open anime: ${error.message}",
                Toast.LENGTH_LONG
            ).show()
        }
    }
}
