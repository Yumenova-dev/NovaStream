package com.novastream.cloudflaretest

import android.content.Context
import com.lagradost.cloudstream3.plugins.CloudstreamPlugin
import com.lagradost.cloudstream3.plugins.Plugin

@CloudstreamPlugin
class NovaCloudflareTestPlugin : Plugin() {

    override fun load(context: Context) {
        NovaCloudflareTestStore.init(context)
        registerMainAPI(NovaCloudflareTest())
    }
}

object NovaCloudflareTestStore {
    private var appContext: Context? = null

    fun init(context: Context) {
        appContext = context.applicationContext
    }

    fun context(): Context {
        return appContext
            ?: throw IllegalStateException(
                "NovaCloudflareTest context is not initialized"
            )
    }
}
