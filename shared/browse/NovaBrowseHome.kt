
package com.novastream.shared.browse

import com.lagradost.cloudstream3.HomePageList
import com.lagradost.cloudstream3.HomePageResponse
import com.lagradost.cloudstream3.MainAPI
import com.lagradost.cloudstream3.MainPageData
import com.lagradost.cloudstream3.MainPageRequest
import com.lagradost.cloudstream3.TvType
import com.lagradost.cloudstream3.newHomePageResponse
import com.lagradost.cloudstream3.newMovieSearchResponse

/**
 * Shared home-screen category row for NovaStream providers.
 *
 * Each provider supplies its own sections and tile image.
 */
object NovaBrowseHome {

    const val CATEGORY_ROW_DATA =
        "novastream://browse/categories"

    fun categoryUrl(
        api: MainAPI,
        sectionId: String
    ): String {
        return NovaBrowseNavigation.categoryUrl(
            api.mainUrl,
            sectionId
        )
    }

    fun mainPage(
        content: List<MainPageData>
    ): List<MainPageData> {
        return listOf(
            MainPageData(
                "Categories",
                CATEGORY_ROW_DATA,
                true
            )
        ) + content
    }

    fun rowPage(
        api: MainAPI,
        request: MainPageRequest,
        sections: List<NovaBrowseSection>,
        tileImageUrl: String
    ): HomePageResponse? {

        if (request.data != CATEGORY_ROW_DATA) {
            return null
        }

        val cards = sections.map { section ->
            api.newMovieSearchResponse(
                section.title,
                categoryUrl(api, section.id),
                TvType.Movie
            ) {
                posterUrl = tileImageUrl
            }
        }

        return newHomePageResponse(
            listOf(
                HomePageList(
                    request.name,
                    cards,
                    true
                )
            ),
            false
        )
    }

    fun sectionFromUrl(
        api: MainAPI,
        url: String
    ): String? {
        return NovaBrowseNavigation.sectionFromUrl(
            api.mainUrl,
            url
        )
    }
}
