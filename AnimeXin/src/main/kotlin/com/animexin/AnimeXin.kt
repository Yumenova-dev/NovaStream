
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
        mainPage("$mainUrl/anime/?type=&sub=&order=update", "Latest"),
        mainPage("$mainUrl/anime/?status=&order=popular", "Popular", true),
        mainPage("$mainUrl/anime/?status=&order=title", "A-Z"),
        mainPage("$mainUrl/anime/?status=&type=movie&sub=&order=", "Movies"),
        mainPage("$mainUrl/anime/?status=&type=&sub=raw&order=", "RAW")
    )

    private fun parseAnimeCards(
        document: org.jsoup.nodes.Document
    ): List<SearchResponse> {
        return document.select(".listupd .bs").mapNotNull { card ->

            val link = card.selectFirst("a.tip")
                ?: card.selectFirst("a")
                ?: return@mapNotNull null

            val url = link.attr("href")
            if (url.isBlank()) return@mapNotNull null

            val title = card.selectFirst(".tt")?.ownText()
                ?.trim()
                ?.ifBlank { null }
                ?: link.attr("title").ifBlank { null }
                ?: return@mapNotNull null

            val image = card.selectFirst("img")

            val poster = image?.let {
                it.attr("src")
                    .ifBlank { it.attr("data-src") }
                    .ifBlank { it.attr("data-lazy-src") }
                    .ifBlank { it.attr("data-original") }
            }?.takeIf { it.isNotBlank() }
                ?.let { fixUrl(it) }

            val typeText = card.selectFirst(".typez")
                ?.text()
                ?.lowercase()
                .orEmpty()

            val tvType = if (typeText.contains("movie")) {
                TvType.AnimeMovie
            } else {
                TvType.Anime
            }

            newAnimeSearchResponse(title, fixUrl(url), tvType) {
                posterUrl = poster
            }
        }
    }

    override suspend fun getMainPage(
        page: Int,
        request: MainPageRequest
    ): HomePageResponse {
        val baseUrl = request.data

        val pageUrl = if (page <= 1) {
            baseUrl
        } else {
            "$baseUrl${if (baseUrl.contains("?")) "&" else "?"}page=$page"
        }

        val document = app.get(pageUrl).document
        val results = parseAnimeCards(document)

        val hasNext = document.selectFirst(
            ".pagination a.next, a.next"
        ) != null

        return newHomePageResponse(
            request,
            results,
            hasNext
        )
    }

    override suspend fun search(
        query: String,
        page: Int
    ): SearchResponseList? {
        val document = app.get(
            "$mainUrl/",
            params = mapOf(
                "s" to query,
                "page" to page.toString()
            )
        ).document

        val results = parseAnimeCards(document)

        return newSearchResponseList(
            results,
            results.isNotEmpty()
        )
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
