
package com.novastream.shared.browse

import com.lagradost.cloudstream3.MainAPI
import com.lagradost.cloudstream3.SearchResponse
import com.lagradost.cloudstream3.SearchResponseList
import com.lagradost.cloudstream3.newSearchResponseList
import kotlinx.coroutines.runBlocking

/**
 * Shared CloudStream browse host.
 *
 * Providers supply their own category configuration and scraper.
 * This class handles the common category JSON and page API.
 */
abstract class NovaBrowseHost : MainAPI() {

    abstract val novaBrowseSections: List<NovaBrowseSection>

    abstract suspend fun fetchNovaBrowsePage(
        request: NovaBrowseRequest
    ): NovaBrowsePage<SearchResponse>

    private val browseEngine: NovaBrowseEngine<SearchResponse>
        get() = NovaBrowseEngine(
            sections = novaBrowseSections,
            fetch = ::fetchNovaBrowsePage
        )

    /**
     * Category definitions for compatible New Browse hosts.
     */
    fun csCategories(): String {
        return NovaBrowseCategories.toJson(novaBrowseSections)
    }

    /**
     * Category results requested by compatible New Browse hosts.
     */
    fun csCategoryPage(
        categoryId: String,
        filtersJson: String,
        query: String,
        page: Int
    ): SearchResponseList = runBlocking {

        val request = NovaBrowseCategories.request(
            sections = novaBrowseSections,
            categoryId = categoryId,
            filtersJson = filtersJson,
            query = query,
            page = page
        ) ?: return@runBlocking newSearchResponseList(
            emptyList(),
            false
        )

        val result = browseEngine.load(request)

        newSearchResponseList(
            result.items,
            result.hasNext
        )
    }
}
