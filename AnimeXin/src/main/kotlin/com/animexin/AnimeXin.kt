
package com.animexin

import com.lagradost.cloudstream3.*
import com.lagradost.cloudstream3.utils.*
import org.jsoup.nodes.Element
import java.net.URLEncoder

class AnimeXin : MainAPI() {

    override var mainUrl = "https://animexin.dev"
    override var name = "AnimeXin"
    override var lang = "en"

    override val hasMainPage = true

    override val supportedTypes = setOf(
        TvType.Anime,
        TvType.AnimeMovie,
        TvType.TvSeries
    )

    private val userAgent =
        "Mozilla/5.0 (Windows NT 10.0; Win64; x64) " +
        "AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0 Safari/537.36"

    // Homepage rows: Latest Episodes comes first
    override val mainPage = mainPageOf(
        mainPage(
            "$mainUrl/anime/?status=&type=&sub=&order=update",
            "Latest Episodes",
            true
        ),
        mainPage(
            "$mainUrl/anime/?status=&order=popular",
            "Popular"
        ),
        mainPage(
            "$mainUrl/anime/?status=&order=title",
            "A-Z"
        ),
        mainPage(
            "$mainUrl/anime/?status=&type=movie&sub=&order=",
            "Movies"
        ),
        mainPage(
            "$mainUrl/anime/?status=&type=&sub=raw&order=",
            "RAW"
        )
    )

    // Get image URL from lazy-loaded or normal images
    private fun imageOf(img: Element?): String? {
        if (img == null) return null

        val src = listOf(
            "data-src",
            "data-lazy-src",
            "src"
        ).map { img.attr(it) }
            .firstOrNull {
                it.isNotBlank() && !it.startsWith("data:")
            }

        return src?.let { fixUrl(it) }
    }

    // Image proxy for poster loading
    private fun proxyPoster(url: String?): String? {
        if (url.isNullOrBlank()) return null

        if (!url.startsWith("https://")) return url

        val rest = url.removePrefix("https://")
        val host = rest.substringBefore('/').substringBefore('?')

        if (host.isBlank() || host == "wsrv.nl") return url

        return "https://wsrv.nl/?w=800&url=" +
            URLEncoder.encode("ssl:$rest", "UTF-8")
    }

    // Extract anime cards
    private fun cards(root: Element?): List<SearchResponse> {
        if (root == null) return emptyList()

        return root.select("article.bs .bsx > a[href]")
            .mapNotNull { a ->

                val url = fixUrl(a.attr("href"))

                if (!url.startsWith(mainUrl) ||
                    url.contains("-episode-") ||
                    url.contains("/list-mode")
                ) {
                    return@mapNotNull null
                }

                val title = a.attr("title").trim()
                    .ifBlank {
                        a.selectFirst(".tt h2")
                            ?.text()
                            ?.trim()
                            .orEmpty()
                    }

                if (title.isBlank()) {
                    return@mapNotNull null
                }

                val poster = proxyPoster(
                    imageOf(a.selectFirst("img"))
                )

                val isMovie = a.selectFirst(".typez")
                    ?.text()
                    ?.contains("Movie", ignoreCase = true) == true

                newAnimeSearchResponse(
                    title,
                    url,
                    if (isMovie) TvType.AnimeMovie else TvType.Anime
                ) {
                    posterUrl = poster

                    posterHeaders = mapOf(
                        "Referer" to "$mainUrl/",
                        "User-Agent" to userAgent
                    )
                }
            }
            .distinctBy { it.url }
    }

    // Homepage category loading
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

        val document = app.get(
            pageUrl,
            headers = mapOf(
                "User-Agent" to userAgent,
                "Referer" to "$mainUrl/"
            )
        ).document

        val items = cards(
            document.selectFirst(".listupd")
        )

        val hasNext = document.selectFirst(
            ".hpage a.r, .pagination a.next, a.r[href*=page=]"
        ) != null

        return newHomePageResponse(
            request,
            items,
            hasNext && items.isNotEmpty()
        )
    }

    // Anime search
    override suspend fun search(
        query: String,
        page: Int
    ): SearchResponseList? {

        val document = app.get(
            "$mainUrl/",
            params = mapOf(
                "s" to query,
                "page" to page.toString()
            ),
            headers = mapOf(
                "User-Agent" to userAgent,
                "Referer" to "$mainUrl/"
            )
        ).document

        val items = cards(
            document.selectFirst(".listupd")
        )

        return newSearchResponseList(
            items,
            items.isNotEmpty()
        )
    }

    // Anime detail page and preview images
    override suspend fun load(url: String): LoadResponse? {

        val document = app.get(
            fixUrl(url),
            headers = mapOf(
                "User-Agent" to userAgent,
                "Referer" to "$mainUrl/"
            )
        ).document

        val title = document.selectFirst(
            "meta[property=og:title]"
        )?.attr("content")
            ?.substringBefore(" - AnimeXin")
            ?.trim()
            ?.ifBlank { null }
            ?: document.selectFirst("h1.entry-title")
                ?.text()
                ?.trim()
            ?: return null

        val poster = document.selectFirst(
            ".thumb img"
        )?.let { imageOf(it) }
            ?: document.selectFirst(
                "meta[property=og:image]"
            )?.attr("content")
                ?.takeIf { it.isNotBlank() }
                ?.let { fixUrl(it) }

        val background = document.selectFirst(
            "meta[property=og:image]"
        )?.attr("content")
            ?.takeIf { it.isNotBlank() }
            ?.let { fixUrl(it) }
            ?: poster

        val description = document.selectFirst(
            ".entry-content p, .desc, .description"
        )?.text()?.trim()

        return newAnimeLoadResponse(
            title,
            fixUrl(url),
            TvType.Anime
        ) {
            posterUrl = poster
            backgroundPosterUrl = background

            posterHeaders = mapOf(
                "Referer" to "$mainUrl/",
                "User-Agent" to userAgent
            )

            plot = description
        }
    }

    // Video extraction will be added separately
    override suspend fun loadLinks(
        data: String,
        isCasting: Boolean,
        subtitleCallback: (SubtitleFile) -> Unit,
        callback: (ExtractorLink) -> Unit
    ): Boolean {
        return false
    }
}
