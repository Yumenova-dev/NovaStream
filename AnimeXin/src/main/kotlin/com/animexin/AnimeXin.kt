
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

    private fun siteHeaders() = mapOf(
        "User-Agent" to userAgent,
        "Referer" to "$mainUrl/"
    )

    override val mainPage = mainPageOf(
        mainPage("$mainUrl/", "Latest Updates", true),
        mainPage("$mainUrl/anime/?status=&order=popular", "Popular"),
        mainPage("$mainUrl/anime/?status=&order=title", "A-Z"),
        mainPage("$mainUrl/anime/?status=&type=movie&sub=&order=", "Movies"),
        mainPage("$mainUrl/anime/?status=&type=&sub=raw&order=", "RAW")
    )

    private fun imageOf(img: Element?): String? {
        if (img == null) return null

        for (attribute in listOf(
            "data-src",
            "data-lazy-src",
            "data-original",
            "src"
        )) {
            val value = img.attr(attribute).trim()

            if (value.isNotBlank() && !value.startsWith("data:")) {
                return fixUrl(value)
            }
        }

        val srcset = img.attr("srcset")
            .substringBefore(",")
            .trim()
            .substringBefore(" ")

        return srcset.takeIf { it.isNotBlank() }?.let { fixUrl(it) }
    }

    // Normal anime cards used by Popular, A-Z, Movies and RAW.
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
                        a.selectFirst(".tt h2")?.text()?.trim().orEmpty()
                    }

                if (title.isBlank()) return@mapNotNull null

                val poster = imageOf(a.selectFirst("img"))

                val isMovie = a.selectFirst(".typez")?.text()
                    ?.contains("Movie", ignoreCase = true) == true

                newAnimeSearchResponse(
                    title,
                    url,
                    if (isMovie) TvType.AnimeMovie else TvType.Anime
                ) {
                    posterUrl = poster
                    posterHeaders = siteHeaders()
                }
            }
            .distinctBy { it.url }
    }

    // Actual Latest Release episode cards from the homepage.
    private fun latestUpdateCards(document: Document): List<SearchResponse> {
        val latestSection = document.selectFirst(".latesthome")?.parent()
            ?: return emptyList()

        val root = latestSection.selectFirst(".listupd.normal")
            ?: return emptyList()

        return root.select("article.bs .bsx > a[href]")
            .mapNotNull { a ->
                val episodeUrl = fixUrl(a.attr("href"))

                if (!episodeUrl.startsWith(mainUrl) ||
                    "-episode-" !in episodeUrl
                ) return@mapNotNull null

                val seriesTitle = a.selectFirst(".egghead .eggtitle")
                    ?.text()?.trim()
                    .orEmpty()
                    .ifBlank { a.attr("title").trim() }

                val episodeTitle = a.selectFirst(".eggmeta .eggepisode")
                    ?.text()?.trim().orEmpty()

                if (seriesTitle.isBlank()) return@mapNotNull null

                val displayTitle = if (episodeTitle.isNotBlank()) {
                    "$seriesTitle - $episodeTitle"
                } else {
                    seriesTitle
                }

                val poster = imageOf(a.selectFirst("img"))

                newAnimeSearchResponse(
                    displayTitle,
                    episodeUrl,
                    TvType.Anime
                ) {
                    posterUrl = poster
                    posterHeaders = siteHeaders()
                }
            }
            .distinctBy { it.url }
    }

    override suspend fun getMainPage(
        page: Int,
        request: MainPageRequest
    ): HomePageResponse {
        val isLatest = request.data == "$mainUrl/"

        val pageUrl = when {
            isLatest -> "$mainUrl/"
            page <= 1 -> request.data
            else -> "${request.data}&page=$page"
        }

        val document = app.get(
            pageUrl,
            headers = siteHeaders()
        ).document

        val items = if (isLatest) {
            latestUpdateCards(document)
        } else {
            cards(document.selectFirst(".listupd"))
        }

        val hasNext = if (isLatest) {
            false
        } else {
            document.selectFirst(
                ".hpage a.r, .pagination a.next, a.r[href*=page=]"
            ) != null
        }

        return newHomePageResponse(
            request,
            items,
            hasNext && items.isNotEmpty()
        )
    }

    override suspend fun search(
        query: String,
        page: Int
    ): SearchResponseList? {
        val document = app.get(
            if (page <= 1) "$mainUrl/" else "$mainUrl/page/$page/",
            params = mapOf("s" to query),
            headers = siteHeaders()
        ).document

        val items = cards(document.selectFirst(".listupd"))

        return newSearchResponseList(
            items,
            items.isNotEmpty()
        )
    }

    // Extract episodes from a series page.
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

    override suspend fun load(url: String): LoadResponse? {
        var seriesUrl = fixUrl(url)

        var document = app.get(
            seriesUrl,
            headers = siteHeaders()
        ).document

        // If an episode URL is opened, find its series page.
        if ("-episode-" in seriesUrl) {
            val series = document.select(
                ".ts-breadcrumb a[href], .year a[href]"
            ).firstOrNull { anchor ->
                val href = fixUrl(anchor.attr("href"))

                href.startsWith(mainUrl) &&
                    href != "$mainUrl/" &&
                    "-episode-" !in href
            }?.attr("href")

            if (!series.isNullOrBlank()) {
                seriesUrl = fixUrl(series)

                document = app.get(
                    seriesUrl,
                    headers = siteHeaders()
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

        val metaImage = document.selectFirst(
            "meta[property=og:image]"
        )?.attr("content")
            ?.takeIf { it.isNotBlank() }
            ?.let { fixUrl(it) }

        val poster = imageOf(document.selectFirst(".thumb img"))
            ?: imageOf(document.selectFirst(".bigcover img"))
            ?: metaImage

        val background = imageOf(document.selectFirst(".bigcover img"))
            ?: metaImage
            ?: poster

        val description = document.selectFirst(
            ".entry-content[itemprop=description] p, " +
            ".entry-content p, .desc, .description"
        )?.text()?.trim()

        val episodes = findEpisodes(document)

        return newAnimeLoadResponse(
            title,
            seriesUrl,
            TvType.Anime
        ) {
            posterUrl = poster
            backgroundPosterUrl = background
            posterHeaders = siteHeaders()
            plot = description

            if (episodes.isNotEmpty()) {
                addEpisodes(DubStatus.Subbed, episodes)
            }
        }
    }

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

private data class AnimeXinServer(
    val label: String,
    val url: String
)

private fun normalizeAnimeXinEmbed(
    source: String,
    referer: String
): String {
    val resolved = try {
        URL(URL(referer), source).toString()
    } catch (_: Exception) {
        source
    }

    if ("dailymotion.com/player" !in resolved) {
        return resolved
    }

    val id = Regex("[?&]video=([A-Za-z0-9]+)")
        .find(resolved)?.groupValues?.get(1)

    return if (id != null) {
        "https://www.dailymotion.com/embed/video/$id"
    } else {
        resolved
    }
}

private fun animeXinHost(url: String): String {
    return when {
        "dailymotion.com" in url -> "Dailymotion"
        "ok.ru" in url || "odnoklassniki.ru" in url -> "OK.ru"
        "rumble.com" in url -> "Rumble"
        "odysee.com" in url -> "Odysee"
        "dood" in url -> "Dood"
        "dtube" in url -> "DTube"
        "mega.nz" in url -> "MEGA"
        else -> "AnimeXin"
    }
}

private fun animeXinDisplayName(
    label: String,
    url: String
): String {
    val host = animeXinHost(url)
    val lower = label.lowercase()

    return when {
        "all sub" in lower ->
            "$host (All Subtitles)"

        "hardsub english" in lower ||
            "hard sub english" in lower ||
            "dtube eng" in lower ->
            "$host (HardSub English)"

        "hardsub indonesia" in lower ||
            "hard sub indonesia" in lower ||
            "dtube indo" in lower ->
            "$host (HardSub Indonesian)"

        else -> host
    }
}

private suspend fun emitAnimeXinLink(
    source: String,
    displayName: String,
    url: String,
    referer: String,
    height: Int?,
    type: ExtractorLinkType,
    callback: (ExtractorLink) -> Unit
) {
    callback(
        newExtractorLink(
            source,
            displayName,
            url,
            type
        ) {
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
    displayName: String,
    callback: (ExtractorLink) -> Unit
) {
    val id = url.substringAfter("/embed/video/")
        .substringBefore("?")
        .substringBefore("/")

    if (id.isBlank()) return

    val json = animeXinMapper.readTree(
        app.get(
            "https://www.dailymotion.com/player/metadata/video/$id",
            headers = mapOf(
                "User-Agent" to ANIMEXIN_UA
            )
        ).text
    )

    for (item in json.path("qualities").path("auto")) {
        val stream = item.path("url").asText("")

        if (stream.startsWith("http")) {
            emitAnimeXinLink(
                "Dailymotion",
                displayName,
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
    displayName: String,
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
                displayName,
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
            "OK.ru",
            "$displayName HLS",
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
    displayName: String,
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
            headers = mapOf(
                "User-Agent" to "okhttp/4.12.0"
            )
        ).text
    )

    val referer = "https://rumble.com/"
    val ua = json.path("ua")

    val hls = ua.path("hls")
        .path("auto")
        .path("url")
        .asText("")

    if (hls.startsWith("http")) {
        emitAnimeXinLink(
            "Rumble",
            displayName,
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
                displayName,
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
        val path = entry.value.path("path").asText("")
        val language = entry.value.path("language").asText("")
            .ifBlank { entry.key }

        if (path.startsWith("http")) {
            subtitleCallback(
                newSubtitleFile(language, path)
            )
        }
    }
}

// Main extractor function.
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

    // Keep the mirror option's text together with its decoded iframe URL.
    val servers = doc.select("select.mirror option[value]")
        .mapNotNull { option ->
            val value = option.attr("value").trim()

            if (value.isBlank()) return@mapNotNull null

            try {
                val html = base64Decode(value)
                val frame = Jsoup.parse(html)
                    .selectFirst("iframe[src]")

                val src = frame?.attr("src")
                    ?.takeIf { it.isNotBlank() }
                    ?: return@mapNotNull null

                AnimeXinServer(
                    option.text().trim(),
                    src
                )
            } catch (_: Exception) {
                null
            }
        }
        .toMutableList()

    // Also check the currently selected player.
    doc.selectFirst("#pembed iframe")?.let { frame ->
        val src = frame.attr("data-litespeed-src")
            .ifBlank { frame.attr("src") }

        if (src.isNotBlank()) {
            servers.add(
                AnimeXinServer("Selected Player", src)
            )
        }
    }

    var found = false

    val track: (ExtractorLink) -> Unit = {
        found = true
        callback(it)
    }

    val normalized = servers
        .filter {
            it.url.isNotBlank() &&
                !it.url.startsWith("about:")
        }
        .map {
            AnimeXinServer(
                it.label,
                normalizeAnimeXinEmbed(it.url, pageUrl)
            )
        }
        .distinctBy { it.url }

    // Try every available server.
    normalized.amap { server ->
        try {
            val displayName = animeXinDisplayName(
                server.label,
                server.url
            )

            when {
                "dailymotion.com/embed/video/" in server.url ->
                    extractAnimeXinDailymotion(
                        server.url,
                        displayName,
                        track
                    )

                "ok.ru/" in server.url ->
                    extractAnimeXinOkru(
                        server.url,
                        displayName,
                        track
                    )

                "rumble.com/embed/" in server.url ->
                    extractAnimeXinRumble(
                        server.url,
                        displayName,
                        subtitleCallback,
                        track
                    )

                else ->
                    loadExtractor(
                        server.url,
                        pageUrl,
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
