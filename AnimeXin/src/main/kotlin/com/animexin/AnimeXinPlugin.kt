package com.animexin

import android.content.Context
import com.lagradost.cloudstream3.plugins.Plugin
import com.lagradost.cloudstream3.plugins.CloudstreamPlugin

@CloudstreamPlugin
class AnimeXinPlugin : Plugin() {

    override fun load(context: Context) {
        CfStore.init(context)

        val animeXin = AnimeXin()

        registerMainAPI(animeXin)

        openSettings = { settingsContext ->
            NovaBrowseLauncher.show(
                settingsContext,
                animeXin
            )
        }
    }
}
