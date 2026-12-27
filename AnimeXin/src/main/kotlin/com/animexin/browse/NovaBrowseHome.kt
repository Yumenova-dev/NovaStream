package com.animexin.browse

import com.lagradost.cloudstream3.HomePageList
import com.lagradost.cloudstream3.HomePageResponse
import com.lagradost.cloudstream3.LoadResponse
import com.lagradost.cloudstream3.MainAPI
import com.lagradost.cloudstream3.MainPageData
import com.lagradost.cloudstream3.MainPageRequest
import com.lagradost.cloudstream3.TvType
import com.lagradost.cloudstream3.newHomePageResponse
import com.lagradost.cloudstream3.newMovieLoadResponse
import com.lagradost.cloudstream3.newMovieSearchResponse
import java.net.URLDecoder
import java.net.URLEncoder

object NovaBrowseHome {
    const val CATEGORY_ROW_DATA = "novastream://browse/categories"

    private const val CATEGORY_PATH = "/__novastream_browse__/"

    private const val CATEGORY_IMAGE =
        "https://raw.githubusercontent.com/Yumenova-dev/NovaStream/master/novastream-logo.png"

    fun categoryUrl(api: MainAPI, sectionId: String): String {
        val id = URLEncoder.encode(sectionId, "UTF-8")
        return "${api.mainUrl.trimEnd('/')}$CATEGORY_PATH$id"
    }

    fun sectionFromUrl(api: MainAPI, url: String): String? {
        val prefix = "${api.mainUrl.trimEnd('/')}$CATEGORY_PATH"

        if (!url.startsWith(prefix)) return null

        val encoded = url.removePrefix(prefix)
            .substringBefore('?')
            .substringBefore('#')
            .substringBefore('/')

        return runCatching {
            URLDecoder.decode(encoded, "UTF-8")
        }.getOrNull()
    }

    fun mainPage(content: List<MainPageData>): List<MainPageData> {
        return listOf(
            MainPageData("Categories", CATEGORY_ROW_DATA, true)
        ) + content
    }

    fun rowPage(
        api: MainAPI,
        request: MainPageRequest
    ): HomePageResponse? {
        if (request.data != CATEGORY_ROW_DATA) return null

        val cards = NovaCategories.sections.map { section ->
            api.newMovieSearchResponse(
                section.title,
                categoryUrl(api, section.id),
                TvType.Movie
            ) {
                posterUrl = CATEGORY_IMAGE
            }
        }

        return newHomePageResponse(
            listOf(
                HomePageList(request.name, cards, true)
            ),
            false
        )
    }

    suspend fun categoryResponse(
        api: MainAPI,
        sectionId: String
    ): LoadResponse? {
        val section = NovaCategories.findSection(sectionId)
            ?: return null

        val url = categoryUrl(api, section.id)

        return api.newMovieLoadResponse(
            "${section.title} · Category",
            url,
            TvType.Others,
            url
        ) {
            posterUrl = CATEGORY_IMAGE
            backgroundPosterUrl = CATEGORY_IMAGE
            plot = "Open the category browser to search, filter, sort and browse anime."
            tags = listOf("Category", section.title)
        }
    }

    fun isHomePreview(): Boolean {
        val names = Thread.currentThread().stackTrace
            .map { it.className }

        return names.any {
            it.contains("HomeViewModel") ||
                it.contains("HomeParentItemAdapterPreview")
        }
    }
}
