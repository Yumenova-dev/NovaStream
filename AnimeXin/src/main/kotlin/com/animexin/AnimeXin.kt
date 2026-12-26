
package com.animexin

import com.lagradost.cloudstream3.*
import com.lagradost.cloudstream3.utils.*

class AnimeXin : MainAPI() {
    override var name = "AnimeXin"
    override var mainUrl = "https://animexin.dev"
    override var lang = "en"

    override val hasMainPage = true

    override val supportedTypes = setOf(
        TvType.Anime,
        TvType.AnimeMovie,
        TvType.TvSeries
    )

    override val mainPage = mainPageOf(
        "$mainUrl/" to "Latest",
        "$mainUrl/anime/?order=popular" to "Popular",
        "$mainUrl/anime/?order=title" to "A-Z"
    )

    override suspend fun getMainPage(
        page: Int,
        request: MainPageRequest
    ): HomePageResponse {
        return newHomePageResponse(
            listOf(
                HomePageList(
                    request.name,
                    emptyList()
                )
            )
        )
    }

    override suspend fun search(
        query: String,
        page: Int
    ): SearchResponseList? {
        return newSearchResponseList(emptyList())
    }

    override suspend fun load(url: String): LoadResponse? {
        return null
    }

    override suspend fun loadLinks(
        data: String,
        isCasting: Boolean,
        subtitleCallback: (SubtitleFile) -> Unit,
        callback: (ExtractorLink) -> Unit
    ): Boolean {
        return false
    }
}
