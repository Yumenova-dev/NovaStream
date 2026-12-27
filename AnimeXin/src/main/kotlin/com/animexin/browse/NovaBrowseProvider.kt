
package com.animexin.browse

import com.animexin.AnimeXin
import com.animexin.CfStore
import com.animexin.cfGet
import com.lagradost.cloudstream3.SearchResponse
import com.lagradost.cloudstream3.TvType
import java.net.URL
import java.net.URLEncoder

object NovaBrowseProvider {

    private const val USER_AGENT =
        "Mozilla/5.0 (Windows NT 10.0; Win64; x64) " +
        "AppleWebKit/537.36 (KHTML, like Gecko) " +
        "Chrome/131.0 Safari/537.36"

    private val api = AnimeXin()

    private fun absoluteUrl(base: String, value: String): String {
        return try {
            URL(URL(base), value).toString()
        } catch (_: Exception) {
            value
        }
    }

    private fun headers(baseUrl: String): Map<String, String> {
        val result = mutableMapOf(
            "User-Agent" to CfStore.userAgent.ifBlank { USER_AGENT },
            "Referer" to "$baseUrl/"
        )

        if (CfStore.cookie.isNotBlank()) {
            result["Cookie"] = CfStore.cookie
        }

        return result
    }

    private fun parseCards(
        document: org.jsoup.nodes.Document,
        baseUrl: String
    ): List<SearchResponse> {

        return document.select(".listupd article.bs .bsx > a[href]")
            .mapNotNull { anchor ->

                val url = absoluteUrl(baseUrl, anchor.attr("href"))

                if (!url.startsWith(baseUrl) ||
                    url.contains("-episode-") ||
                    url.contains("/list-mode")
                ) {
                    return@mapNotNull null
                }

                val title = anchor.attr("title").trim()
                    .ifBlank {
                        anchor.selectFirst(".tt h2")
                            ?.text()
                            ?.trim()
                            .orEmpty()
                    }

                if (title.isBlank()) {
                    return@mapNotNull null
                }

                val image = anchor.selectFirst("img")

                val poster = image?.let { img ->
                    listOf(
                        "data-src",
                        "data-lazy-src",
                        "data-original",
                        "src"
                    ).firstNotNullOfOrNull { attribute ->
                        img.attr(attribute)
                            .trim()
                            .takeIf { value ->
                                value.isNotBlank() &&
                                    !value.startsWith("data:")
                            }
                    }
                }?.let {
                    absoluteUrl(baseUrl, it)
                }

                val isMovie = anchor.selectFirst(".typez")
                    ?.text()
                    ?.contains("Movie", ignoreCase = true) == true

                api.newAnimeSearchResponse(
                    title,
                    url,
                    if (isMovie) TvType.AnimeMovie else TvType.Anime
                ) {
                    posterUrl = poster
                    posterHeaders = headers(baseUrl)
                }
            }
            .distinctBy { it.url }
    }

    private suspend fun fetch(
        url: String,
        baseUrl: String
    ): Pair<List<SearchResponse>, Boolean> {

        val document = cfGet(url, "$baseUrl/").document
        val items = parseCards(document, baseUrl)

        val hasNext = document.selectFirst(
            ".hpage a.r, .pagination a.next, a.r[href*=page=]"
        ) != null

        return items to (hasNext && items.isNotEmpty())
    }

    suspend fun search(
        query: String,
        page: Int,
        mainUrl: String
    ): Pair<List<SearchResponse>, Boolean> {

        val encoded = URLEncoder.encode(query.trim(), "UTF-8")

        val url = if (page <= 1) {
            "$mainUrl/?s=$encoded"
        } else {
            "$mainUrl/page/$page/?s=$encoded"
        }

        return fetch(url, mainUrl)
    }

    suspend fun browse(
        url: String,
        mainUrl: String
    ): Pair<List<SearchResponse>, Boolean> {
        return fetch(url, mainUrl)
    }
}
