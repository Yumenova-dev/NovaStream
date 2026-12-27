
package com.novastream.shared.browse

/**
 * Shared browse engine.
 *
 * Handles category selection, filters, sorting, searching,
 * pagination and browse state.
 *
 * Website-specific scraping remains inside each provider.
 */
class NovaBrowseEngine<T>(
    private val sections: List<NovaBrowseSection>,
    private val sortKey: String = "sort",
    private val defaultSort: String = "update",
    private val fetch: suspend (NovaBrowseRequest) -> NovaBrowsePage<T>
) {

    fun getSections(): List<NovaBrowseSection> = sections

    fun getSection(sectionId: String): NovaBrowseSection? =
        sections.firstOrNull { it.id == sectionId }

    fun initialRequest(sectionId: String): NovaBrowseRequest {
        require(getSection(sectionId) != null) {
            "Unknown browse section: $sectionId"
        }

        return NovaBrowseRequest(
            sectionId = sectionId,
            filters = mapOf(sortKey to defaultSort)
        )
    }

    fun updateFilter(
        request: NovaBrowseRequest,
        filterId: String,
        value: String?
    ): NovaBrowseRequest {
        val section = getSection(request.sectionId)
            ?: return request

        val validFilter = section.filters.any {
            it.id == filterId
        }

        if (!validFilter) return request

        return request.withFilter(filterId, value)
    }

    fun updateSort(
        request: NovaBrowseRequest,
        sort: String
    ): NovaBrowseRequest {
        val section = getSection(request.sectionId)
            ?: return request

        val validSort = section.sorts.any {
            it.value == sort
        }

        if (!validSort) return request

        return request.withFilter(sortKey, sort)
    }

    fun updateQuery(
        request: NovaBrowseRequest,
        query: String
    ): NovaBrowseRequest =
        request.withQuery(query)

    fun nextPage(
        request: NovaBrowseRequest
    ): NovaBrowseRequest =
        request.nextPage()

    fun reset(
        request: NovaBrowseRequest
    ): NovaBrowseRequest {
        return initialRequest(request.sectionId)
    }

    fun hasActiveFilters(
        request: NovaBrowseRequest
    ): Boolean {
        return request.filters.any { (key, value) ->
            key != sortKey && value.isNotBlank()
        }
    }

    suspend fun load(
        request: NovaBrowseRequest
    ): NovaBrowsePage<T> {
        require(getSection(request.sectionId) != null) {
            "Unknown browse section: ${request.sectionId}"
        }

        val safeRequest = request.copy(
            page = request.page.coerceAtLeast(1)
        )

        val result = fetch(safeRequest)

        return result.copy(
            page = safeRequest.page
        )
    }
}
