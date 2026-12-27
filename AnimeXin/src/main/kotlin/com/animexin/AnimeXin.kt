
package com.animexin

import com.csasian.shared.CsBrowse
import com.csasian.shared.CsCategories
import com.fasterxml.jackson.databind.ObjectMapper
import com.lagradost.cloudstream3.*
import com.lagradost.cloudstream3.utils.*
import org.jsoup.Jsoup
import org.jsoup.nodes.Document
import org.jsoup.nodes.Element
import java.net.URL
import java.net.URLEncoder
import java.util.concurrent.ConcurrentLinkedQueue
import kotlinx.coroutines.withTimeoutOrNull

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

    private fun siteHeaders(): Map<String, String> {
        val headers = mutableMapOf(
            "User-Agent" to CfStore.userAgent.ifBlank { userAgent },
            "Referer" to "$mainUrl/"
        )
        if (CfStore.cookie.isNotBlank()) headers["Cookie"] = CfStore.cookie
        return headers
    }

    // ---- Category screen ----

    private fun options(vararg pairs: Pair<String, String>) =
        pairs.map { (value, label) -> CsCategories.Option(value, label) }

    private val browse = CsBrowse(
        this,
        name,
        listOf(
            CsBrowse.Section(
                "donghua",
                "Donghua",
                listOf(
                    CsCategories.Filter(
                        "genre", "Genre",
                        options(
                            "action" to "Action", "adventure" to "Adventure",
                            "comedy" to "Comedy", "cultivation" to "Cultivation",
                            "demon" to "Demon", "drama" to "Drama",
                            "fantasy" to "Fantasy", "historical" to "Historical",
                            "isekai" to "Isekai", "magic" to "Magic",
                            "martial-arts" to "Martial Arts", "mystery" to "Mystery",
                            "mythology" to "Mythology", "over-power" to "Over Power",
                            "reincarnation" to "Reincarnation", "romance" to "Romance",
                            "school" to "School", "sci-fi" to "Sci-fi",
                            "supernatural" to "Supernatural", "time-travel" to "Time Travel",
                            "war" to "War", "wuxia" to "Wuxia", "xianxia" to "Xianxia"
                        )
                    ),
                    CsCategories.Filter(
                        "status", "Status",
                        options(
                            "ongoing" to "Ongoing", "completed" to "Completed",
                            "upcoming" to "Upcoming", "hiatus" to "Hiatus"
                        )
                    ),
                    CsCategories.Filter("year", "Year", CsBrowse.years(10))
                ),
                options(
                    "update" to "Latest Update", "latest" to "Latest Added",
                    "popular" to "Popular", "rating" to "Rating"
                ),
                english = "Donghua",
                glyph = "\uD83D\uDC09"
            )
        ),
        popularSort = "popular"
    ) { _, filters, query, page ->
        if (query.isNotBlank()) return@CsBrowse searchOwn(query, page)

        val params = buildString {
            filters["genre"]?.let { append("genre%5B%5D=").append(it).append('&') }
            filters["status"]?.let { append("status=").append(it).append('&') }
            filters["year"]?.let { append("season%5B%5D=").append(it).append('&') }
            append("order=").append(filters[CsCategories.SORT] ?: "update")
        }

        val document = cfGet("$mainUrl/anime/?$params&page=$page", "$mainUrl/").document
        val items = cards(document.selectFirst(".listupd"))
        items to (items.isNotEmpty() && hasNextLink(document))
    }

    private fun hasNextLink(document: Document) = document.selectFirst(
        ".hpage a.r, .pagination a.next, a.r[href*=page=]"
    ) != null

    fun csCategories(): String = browse.categoriesJson()

    fun csCategoryPage(categoryId: String, filtersJson: String, query: String, page: Int): SearchResponseList =
        browse.categoryPage(categoryId, filtersJson, query, page)

    override val mainPage = mainPageOf(
        mainPage("$mainUrl/anime/?status=&type=&order=update", "Latest Updates", true),
        mainPage("$mainUrl/anime/?status=&order=popular", "Popular"),
        mainPage("$mainUrl/anime/?status=&order=title", "A-Z"),
        mainPage("$mainUrl/anime/?status=&type=movie&sub=&order=", "Movies"),
        mainPage("$mainUrl/anime/?status=&type=&sub=raw&order=", "RAW")
    ).let { rows -> if (CfStore.categoriesRow) browse.mainPage(rows) else rows }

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

    // Normal anime cards used by all homepage categories.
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

    override suspend fun getMainPage(
        page: Int,
        request: MainPageRequest
    ): HomePageResponse {
        browse.rowPage(request)?.let { return it }

        val latestUrl =
            "$mainUrl/anime/?status=&type=&order=update"

        val isLatest = request.data == latestUrl

        val pageUrl = when {
            isLatest && page <= 1 -> latestUrl
            isLatest ->
                "$mainUrl/anime/?page=$page&status=&type=&order=update"

            page <= 1 -> request.data
            else -> "${request.data}&page=$page"
        }

        val document = cfGet(
            pageUrl,
            "$mainUrl/"
        ).document

        val items = cards(document.selectFirst(".listupd"))

        // Latest Updates keeps loading until an archive page has no cards.
        // Other categories use the site's normal next-page link.
        val hasNext = if (isLatest) {
            items.isNotEmpty()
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
        val (items, hasNext) = searchOwn(query, page)
        return newSearchResponseList(items, hasNext)
    }

    private suspend fun searchOwn(query: String, page: Int): Pair<List<SearchResponse>, Boolean> {
        val encoded = URLEncoder.encode(query.trim(), "UTF-8")
        val url = if (page <= 1) "$mainUrl/?s=$encoded" else "$mainUrl/page/$page/?s=$encoded"
        val document = cfGet(url, "$mainUrl/").document
        val items = cards(document.selectFirst(".listupd"))
        return items to (items.isNotEmpty() && hasNextLink(document))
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
        // Must stay first: a category card opens the category screen.
        browse.load(url)?.let { return it }

        var seriesUrl = fixUrl(url)

        var document = cfGet(
            seriesUrl,
            "$mainUrl/"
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

                document = cfGet(
                    seriesUrl,
                    "$mainUrl/"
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

        fun info(label: String): String? = document.select(".info-content .spe span")
            .firstOrNull {
                it.selectFirst("b")?.text()?.trim()?.removeSuffix(":")
                    .equals(label, ignoreCase = true)
            }
            ?.text()?.substringAfter(':')?.trim()?.ifBlank { null }

        val kind = info("Type")
        val status = info("Status")
        val releaseYear = info("Released")?.let {
            Regex("(19|20)\\d{2}").find(it)?.value?.toIntOrNull()
        }
        val genres = document.select(".genxed a").map { it.text().trim() }
            .filter { it.isNotBlank() }
        val recommended = cards(
            document.select(".bixbox").firstOrNull {
                it.selectFirst(".releases h3")?.text()?.contains("Recommended", true) == true
            }?.selectFirst(".listupd")
        ).filter { it.url != seriesUrl }

        if (kind?.contains("Movie", true) == true && episodes.size == 1) {
            return newMovieLoadResponse(title, seriesUrl, TvType.AnimeMovie, episodes[0].data) {
                posterUrl = poster
                backgroundPosterUrl = background
                posterHeaders = siteHeaders()
                plot = description
                year = releaseYear
                tags = genres
                recommendations = recommended
            }
        }

        return newAnimeLoadResponse(
            title,
            seriesUrl,
            TvType.Anime
        ) {
            posterUrl = poster
            backgroundPosterUrl = background
            posterHeaders = siteHeaders()
            plot = description
            year = releaseYear
            tags = genres
            recommendations = recommended
            showStatus = when {
                status?.contains("Completed", true) == true -> ShowStatus.Completed
                status?.contains("Ongoing", true) == true -> ShowStatus.Ongoing
                else -> null
            }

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
        // Play button on a category page opens the category screen again.
        browse.reopen(data)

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

private fun animeXinSubtitleRank(label: String): Int {
    val lower = label.lowercase()
    val language = when {
        "all sub" in lower -> 2
        "indo" in lower -> 1
        "eng" in lower -> 0
        else -> 3
    }
    return if (language == CfStore.subtitle) -1 else language
}

private fun animeXinHostRank(url: String): Int = when {
    "ok.ru" in url -> 0
    "rumble.com" in url -> 1
    "dailymotion.com" in url -> 2
    else -> 3
}

// Main extractor function.
private suspend fun loadAnimeXin(
    pageUrl: String,
    siteReferer: String,
    subtitleCallback: (SubtitleFile) -> Unit,
    callback: (ExtractorLink) -> Unit
): Boolean {
    val doc = cfGet(
        pageUrl,
        siteReferer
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
        .filterNot { server ->
            listOf("mega.nz", "d.tube", "odysee.com").any { it in server.url }
        }
        .sortedWith(
            compareBy<AnimeXinServer>(
                { animeXinSubtitleRank(it.label) },
                { animeXinHostRank(it.url) }
            )
        )

    // All servers run together; each one gets at most 10 seconds.
    val results = normalized.amap { server ->
        val links = ConcurrentLinkedQueue<ExtractorLink>()
        val collect: (ExtractorLink) -> Unit = { links.add(it) }

        withTimeoutOrNull(10_000L) {
            try {
                val displayName = animeXinDisplayName(
                    server.label,
                    server.url
                )

                when {
                    "dailymotion.com/embed/video/" in server.url ->
                        extractAnimeXinDailymotion(server.url, displayName, collect)

                    "ok.ru/" in server.url ->
                        extractAnimeXinOkru(server.url, displayName, collect)

                    "rumble.com/embed/" in server.url ->
                        extractAnimeXinRumble(server.url, displayName, subtitleCallback, collect)

                    else ->
                        loadExtractor(server.url, pageUrl, subtitleCallback, collect)
                }
            } catch (e: Exception) {
                if (e is kotlinx.coroutines.CancellationException) throw e
            }
        }

        links.toList()
    }

    // Hand links to the app in your preferred order.
    results.flatten().forEach {
        found = true
        callback(it)
    }

    return found
}
