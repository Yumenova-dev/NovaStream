
package com.animexin

import com.fasterxml.jackson.databind.ObjectMapper
import com.lagradost.cloudstream3.*
import com.lagradost.cloudstream3.utils.*
import org.jsoup.Jsoup
import org.jsoup.nodes.Document
import org.jsoup.nodes.Element
import java.net.URL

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

    // Homepage categories. Latest Episodes is first.
    override val mainPage = mainPageOf(
        mainPage("$mainUrl/", "Latest Episodes", true),
        mainPage("$mainUrl/anime/?status=&order=popular", "Popular"),
        mainPage("$mainUrl/anime/?status=&order=title", "A-Z"),
        mainPage("$mainUrl/anime/?status=&type=movie&sub=&order=", "Movies"),
        mainPage("$mainUrl/anime/?status=&type=&sub=raw&order=", "RAW")
    )

    private fun imageOf(img: Element?): String? {
        if (img == null) return null

        val candidates = listOf(
            "data-src",
            "data-lazy-src",
            "data-original",
            "src"
        )

        for (attribute in candidates) {
            val value = img.attr(attribute).trim()
            if (value.isNotBlank() && !value.startsWith("data:")) {
                return fixUrl(value)
            }
        }

        val srcset = img.attr("srcset")
        if (srcset.isNotBlank()) {
            val value = srcset.substringBefore(",")
                .trim()
                .substringBefore(" ")
            if (value.isNotBlank()) return fixUrl(value)
        }

        return null
    }

    private fun cards(root: Element?): List<SearchResponse> {
        if (root == null) return emptyList()

        return root.select("article.bs .bsx > a[href]")
            .mapNotNull { a ->

                val url = fixUrl(a.attr("href"))

                if (!url.startsWith(mainUrl) ||
                    url.contains("-episode-") ||
                    url.contains("/list-mode")
                ) return@mapNotNull null

                val title = a.attr("title").trim()
                    .ifBlank {
                        a.selectFirst(".tt h2")
                            ?.text()
                            ?.trim()
                            .orEmpty()
                    }

                if (title.isBlank()) return@mapNotNull null

                val poster = imageOf(a.selectFirst("img"))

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

        val items = cards(document.selectFirst(".listupd"))

        val hasNext = document.selectFirst(
            ".hpage a.r, .pagination a.next, a.r[href*=page=]"
        ) != null

        return newHomePageResponse(
            request,
            items,
            hasNext && items.isNotEmpty()
        )
    }

    // Search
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

        val items = cards(document.selectFirst(".listupd"))

        return newSearchResponseList(
            items,
            items.isNotEmpty()
        )
    }

    // Extract episodes from the series page
    private fun findEpisodes(document: Document): List<Episode> {
        val noise = Regex(
            "\\s*(Multiple Subtitles|Subtitles?|Indonesia English Sub(bed)?)\\s*$",
            RegexOption.IGNORE_CASE
        )

        return document.select(".eplister li a[href]")
            .reversed()
            .mapNotNull { a ->

                val url = fixUrl(a.attr("href"))
                if (url.isBlank()) return@mapNotNull null

                val label = a.selectFirst(".epl-num")
                    ?.text()?.trim().orEmpty()

                val title = a.selectFirst(".epl-title")
                    ?.text()?.trim().orEmpty()
                    .replace(noise, "")

                val date = a.selectFirst(".epl-date")
                    ?.text()?.trim()

                newEpisode(url) {
                    name = title.ifBlank { "Episode $label" }
                    episode = Regex("\\d+")
                        .find(label)?.value?.toIntOrNull()

                    if (!date.isNullOrBlank()) {
                        addDate(date, "MMMM d, yyyy")
                    }
                }
            }
            .distinctBy { it.data }
    }

    // Series detail page
    override suspend fun load(url: String): LoadResponse? {

        var seriesUrl = fixUrl(url)

        var document = app.get(
            seriesUrl,
            headers = mapOf(
                "User-Agent" to userAgent,
                "Referer" to "$mainUrl/"
            )
        ).document

        // If an episode URL is opened, go back to its series page.
        if ("-episode-" in seriesUrl) {
            val series = document.select(
                ".ts-breadcrumb a[href*=/anime/], .year a[href*=/anime/]"
            ).firstOrNull()?.attr("href")

            if (!series.isNullOrBlank()) {
                seriesUrl = fixUrl(series)

                document = app.get(
                    seriesUrl,
                    headers = mapOf(
                        "User-Agent" to userAgent,
                        "Referer" to "$mainUrl/"
                    )
                ).document
            }
        }

        val title = document.selectFirst("h1.entry-title")
            ?.text()?.trim()
            ?: document.selectFirst("meta[property=og:title]")
                ?.attr("content")
                ?.substringBefore(" - AnimeXin")
                ?.trim()
            ?: return null

        val poster = imageOf(
            document.selectFirst(".thumb img")
        ) ?: imageOf(
            document.selectFirst(".bigcover img")
        ) ?: document.selectFirst(
            "meta[property=og:image]"
        )?.attr("content")
            ?.takeIf { it.isNotBlank() }
            ?.let { fixUrl(it) }

        val background = document.selectFirst(
            ".bigcover img"
        )?.let { imageOf(it) }
            ?: document.selectFirst(
                "meta[property=og:image]"
            )?.attr("content")
                ?.takeIf { it.isNotBlank() }
                ?.let { fixUrl(it) }
            ?: poster

        val description = document.selectFirst(
            ".entry-content[itemprop=description] p, .entry-content p, .desc, .description"
        )?.text()?.trim()

        val episodes = findEpisodes(document)

        return newAnimeLoadResponse(
            title,
            seriesUrl,
            TvType.Anime
        ) {
            posterUrl = poster
            backgroundPosterUrl = background

            posterHeaders = mapOf(
                "Referer" to "$mainUrl/",
                "User-Agent" to userAgent
            )

            plot = description

            if (episodes.isNotEmpty()) {
                addEpisodes(
                    DubStatus.Subbed,
                    episodes
                )
            }
        }
    }

    // Video and subtitle extraction
    override suspend fun loadLinks(
        data: String,
        isCasting: Boolean,
        subtitleCallback: (SubtitleFile) -> Unit,
        callback: (ExtractorLink) -> Unit
    ): Boolean {
        return loadAnimeXin(
            data,
            "$mainUrl/",
            subtitleCallback,
            callback
        )
    }
}

// ----------------------------------------------------
// AnimeXin video extractor
// ----------------------------------------------------

private val animeXinMapper = ObjectMapper()

private const val ANIMEXIN_UA =
    "Mozilla/5.0 (Windows NT 10.0; Win64; x64) " +
    "AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0 Safari/537.36"

private fun normalizeAnimeXinEmbed(
    source: String,
    referer: String
): String {
    val resolved = try {
        URL(URL(referer), source).toString()
    } catch (_: Exception) {
        source
    }

    if ("dailymotion.com/player" !in resolved) return resolved

    val id = Regex("[?&]video=([A-Za-z0-9]+)")
        .find(resolved)?.groupValues?.get(1)

    return if (id != null) {
        "https://www.dailymotion.com/embed/video/$id"
    } else {
        resolved
    }
}

private suspend fun emitAnimeXinLink(
    source: String,
    url: String,
    referer: String,
    height: Int?,
    type: ExtractorLinkType,
    callback: (ExtractorLink) -> Unit
) {
    callback(
        newExtractorLink(source, source, url, type) {
            this.referer = referer
            this.quality = height ?: Qualities.Unknown.value
            this.headers = mapOf(
                "User-Agent" to ANIMEXIN_UA
            )
        }
    )
}

private suspend fun extractAnimeXinDailymotion(
    url: String,
    callback: (ExtractorLink) -> Unit
) {
    val id = url.substringAfter("/embed/video/")
        .substringBefore("?")
        .substringBefore("/")

    if (id.isBlank()) return

    val json = animeXinMapper.readTree(
        app.get(
            "https://www.dailymotion.com/player/metadata/video/$id",
            headers = mapOf("User-Agent" to ANIMEXIN_UA)
        ).text
    )

    for (item in json.path("qualities").path("auto")) {
        val stream = item.path("url").asText("")

        if (stream.startsWith("http")) {
            emitAnimeXinLink(
                "Dailymotion",
                stream,
                "https://www.dailymotion.com/",
                null,
                ExtractorLinkType.M3U8,
                callback
            )
        }
    }
}

private suspend fun extractAnimeXinOkru(
    url: String,
    callback: (ExtractorLink) -> Unit
) {
    val referer = "https://ok.ru/"

    val embed = url
        .replace("odnoklassniki.ru", "ok.ru")
        .replace("/video/", "/videoembed/")

    val options = app.get(
        embed,
        headers = mapOf(
            "User-Agent" to ANIMEXIN_UA,
            "Referer" to referer
        )
    ).document.selectFirst("[data-options]")
        ?.attr("data-options")
        ?: return

    var meta = animeXinMapper.readTree(options)
        .path("flashvars")
        .path("metadata")

    if (meta.isTextual) {
        meta = animeXinMapper.readTree(meta.asText())
    }

    val heights = mapOf(
        "mobile" to 144,
        "lowest" to 240,
        "low" to 360,
        "sd" to 480,
        "hd" to 720,
        "full" to 1080,
        "quad" to 1440,
        "ultra" to 2160
    )

    for (video in meta.path("videos")) {
        val stream = video.path("url").asText("")
        val label = video.path("name").asText("").lowercase()

        if (stream.startsWith("http")) {
            emitAnimeXinLink(
                "OK.ru",
                stream,
                referer,
                heights[label],
                ExtractorLinkType.VIDEO,
                callback
            )
        }
    }

    val hls = meta.path("ondemandHls").asText("")

    if (hls.startsWith("http")) {
        emitAnimeXinLink(
            "OK.ru HLS",
            hls,
            referer,
            null,
            ExtractorLinkType.M3U8,
            callback
        )
    }
}

private suspend fun extractAnimeXinRumble(
    url: String,
    subtitleCallback: (SubtitleFile) -> Unit,
    callback: (ExtractorLink) -> Unit
) {
    val id = url.substringAfter("/embed/")
        .substringBefore("/")
        .substringBefore("?")

    if (id.isBlank()) return

    val json = animeXinMapper.readTree(
        app.get(
            "https://rumble.com/embedJS/u3/?request=video&ver=2&v=$id",
            headers = mapOf("User-Agent" to "okhttp/4.12.0")
        ).text
    )

    val referer = "https://rumble.com/"
    val ua = json.path("ua")

    val hls = ua.path("hls").path("auto").path("url").asText("")

    if (hls.startsWith("http")) {
        emitAnimeXinLink(
            "Rumble",
            hls,
            referer,
            null,
            ExtractorLinkType.M3U8,
            callback
        )
    }

    for (entry in ua.path("mp4")) {
        val stream = entry.path("url").asText("")
        val height = entry.path("meta").path("h").asInt(0)

        if (stream.startsWith("http")) {
            emitAnimeXinLink(
                "Rumble",
                stream,
                referer,
                height.takeIf { it > 0 },
                ExtractorLinkType.VIDEO,
                callback
            )
        }
    }

    val captions = json.path("cc").fields()

    while (captions.hasNext()) {
        val entry = captions.next()
        val code = entry.key
        val track = entry.value

        val path = track.path("path").asText("")
        val language = track.path("language")
            .asText("")
            .ifBlank { code }

        if (path.startsWith("http")) {
            subtitleCallback(
                newSubtitleFile(language, path)
            )
        }
    }
}

// Main extractor function
private suspend fun loadAnimeXin(
    pageUrl: String,
    siteReferer: String,
    subtitleCallback: (SubtitleFile) -> Unit,
    callback: (ExtractorLink) -> Unit
): Boolean {

    val doc = app.get(
        pageUrl,
        headers = mapOf(
            "User-Agent" to ANIMEXIN_UA,
            "Referer" to siteReferer
        )
    ).document

    // Server options contain Base64-encoded iframe HTML.
    val embeds = doc.select("select.mirror option[value]")
        .mapNotNull { option ->
            val value = option.attr("value").trim()

            if (value.isBlank()) return@mapNotNull null

            try {
                Jsoup.parse(
                    base64Decode(value)
                ).selectFirst("iframe[src]")?.attr("src")
            } catch (_: Exception) {
                null
            }
        }
        .toMutableList()

    doc.selectFirst("#pembed iframe")?.let { frame ->
        val src = frame.attr("data-litespeed-src")
            .ifBlank { frame.attr("src") }

        if (src.isNotBlank()) embeds.add(src)
    }

    var found = false

    val track: (ExtractorLink) -> Unit = {
        found = true
        callback(it)
    }

    val normalized = embeds
        .filter { it.isNotBlank() && !it.startsWith("about:") }
        .map { normalizeAnimeXinEmbed(it, siteReferer) }
        .distinct()

    for (url in normalized) {
        try {
            when {
                "dailymotion.com/embed/video/" in url ->
                    extractAnimeXinDailymotion(url, track)

                "ok.ru/" in url ->
                    extractAnimeXinOkru(url, track)

                "rumble.com/embed/" in url ->
                    extractAnimeXinRumble(
                        url,
                        subtitleCallback,
                        track
                    )

                else ->
                    loadExtractor(
                        url,
                        siteReferer,
                        subtitleCallback,
                        track
                    )
            }
        } catch (_: Exception) {
            // Continue if one server fails.
        }
    }

    return found
}
