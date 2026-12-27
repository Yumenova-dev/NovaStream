
package com.animexin

import com.animexin.browse.NovaBrowse
import com.animexin.browse.NovaBrowseProvider
import com.animexin.browse.NovaCategories
import com.lagradost.cloudstream3.SearchResponse
import com.novastream.shared.browse.NovaBrowseFilter
import com.novastream.shared.browse.NovaBrowseHost
import com.novastream.shared.browse.NovaBrowseOption
import com.novastream.shared.browse.NovaBrowsePage
import com.novastream.shared.browse.NovaBrowseRequest
import com.novastream.shared.browse.NovaBrowseSection

/**
 * AnimeXin adapter for NovaStream's reusable browse host.
 *
 * Shared category API lives in NovaBrowseHost.
 * AnimeXin-specific categories and scraping remain in AnimeXin.
 */
abstract class NovaBrowseHostAPI : NovaBrowseHost() {

    override val novaBrowseSections: List<NovaBrowseSection>
        get() = NovaCategories.sections.map { section ->
            NovaBrowseSection(
                id = section.id,
                title = section.title,
                filters = section.filters.map { filter ->
                    NovaBrowseFilter(
                        id = filter.id,
                        title = filter.title,
                        options = filter.options.map { option ->
                            NovaBrowseOption(
                                value = option.value,
                                label = option.label
                            )
                        }
                    )
                },
                sorts = section.sorts.map { option ->
                    NovaBrowseOption(
                        value = option.value,
                        label = option.label
                    )
                },
                english = section.english,
                glyph = section.glyph
            )
        }

    override suspend fun fetchNovaBrowsePage(
        request: NovaBrowseRequest
    ): NovaBrowsePage<SearchResponse> {

        val result = if (request.query.isNotBlank()) {

            NovaBrowseProvider.search(
                query = request.query,
                page = request.page,
                mainUrl = mainUrl
            )

        } else {

            val browser = NovaBrowse(
                mainUrl = mainUrl,
                searchProvider = { text, page ->
                    NovaBrowseProvider.search(text, page, mainUrl)
                },
                pageProvider = { url, page ->
                    NovaBrowseProvider.browse(url, mainUrl)
                }
            )

            val url = browser.buildUrl(
                NovaBrowse.Request(
                    sectionId = request.sectionId,
                    filters = request.filters,
                    query = request.query,
                    page = request.page
                )
            )

            NovaBrowseProvider.browse(url, mainUrl)
        }

        return NovaBrowsePage(
            items = result.first,
            hasNext = result.second,
            page = request.page
        )
    }
}
