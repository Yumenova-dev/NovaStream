
package com.animexin.browse

import com.lagradost.cloudstream3.SearchResponse
import com.lagradost.cloudstream3.SearchResponseList
import com.lagradost.cloudstream3.newSearchResponseList
import java.net.URLEncoder

class NovaBrowse(
    private val mainUrl: String,
    private val searchProvider: suspend (String, Int) -> Pair<List<SearchResponse>, Boolean>,
    private val pageProvider: suspend (String, Int) -> Pair<List<SearchResponse>, Boolean>
) {

    data class Request(
        val sectionId: String = "donghua",
        val filters: Map<String, String> = NovaCategories.defaultFilters(),
        val query: String = "",
        val page: Int = 1
    )

    fun buildUrl(request: Request): String {
        val filters = request.filters
        val params = mutableListOf<String>()

        filters["genre"]?.takeIf { it.isNotBlank() }?.let {
            params.add("genre%5B%5D=${encode(it)}")
        }

        filters["status"]?.takeIf { it.isNotBlank() }?.let {
            params.add("status=${encode(it)}")
        }

        filters["year"]?.takeIf { it.isNotBlank() }?.let {
            params.add("season%5B%5D=${encode(it)}")
        }

        val sort = filters[NovaCategories.SORT]
            ?.takeIf { it.isNotBlank() }
            ?: "update"

        params.add("order=${encode(sort)}")
        params.add("page=${request.page.coerceAtLeast(1)}")

        return "$mainUrl/anime/?${params.joinToString("&")}"
    }

    private fun encode(value: String): String {
        return URLEncoder.encode(value, "UTF-8")
    }

    suspend fun load(request: Request): SearchResponseList {
        val page = request.page.coerceAtLeast(1)

        val result = if (request.query.isNotBlank()) {
            searchProvider(request.query.trim(), page)
        } else {
            pageProvider(
                buildUrl(request.copy(page = page)),
                page
            )
        }

        return newSearchResponseList(
            result.first,
            result.second && result.first.isNotEmpty()
        )
    }

    fun updateFilter(
        request: Request,
        filterId: String,
        value: String?
    ): Request {
        val updated = request.filters.toMutableMap()

        if (value.isNullOrBlank()) {
            updated.remove(filterId)
        } else {
            updated[filterId] = value
        }

        return request.copy(
            filters = updated,
            page = 1
        )
    }

    fun updateSort(
        request: Request,
        sort: String
    ): Request {
        return request.copy(
            filters = request.filters + (
                NovaCategories.SORT to sort
            ),
            page = 1
        )
    }

    fun updateQuery(
        request: Request,
        query: String
    ): Request {
        return request.copy(
            query = query,
            page = 1
        )
    }

    fun nextPage(request: Request): Request {
        return request.copy(
            page = request.page + 1
        )
    }

    fun reset(request: Request): Request {
        return request.copy(
            filters = NovaCategories.defaultFilters(),
            query = "",
            page = 1
        )
    }

    fun hasFilters(request: Request): Boolean {
        return request.filters.any {
            it.key != NovaCategories.SORT
        }
    }

    fun section(request: Request): NovaCategories.Section? {
        return NovaCategories.findSection(request.sectionId)
    }
}
