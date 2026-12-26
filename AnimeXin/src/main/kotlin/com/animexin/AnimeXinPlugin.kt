package com.animexin

import com.lagradost.cloudstream3.plugins.BasePlugin
import com.lagradost.cloudstream3.plugins.CloudstreamPlugin

@CloudstreamPlugin
class AnimeXinPlugin : BasePlugin() {
    override fun load() {
        registerMainAPI(AnimeXin())
    }
}
