
package com.novastream.shared.browse

/**
 * Stores the user's browse session.
 *
 * Designed to preserve browse selections when navigating
 * between category results and normal detail pages.
 */
data class NovaBrowseState<T>(
    val request: NovaBrowseRequest,
    val results: List<T> = emptyList(),
    val hasNext: Boolean = false,
    val scrollPosition: Int = 0,
    val isLoading: Boolean = false,
    val error: String? = null
) {

    fun withRequest(
        updated: NovaBrowseRequest
    ): NovaBrowseState<T> {
        return copy(
            request = updated,
            results = emptyList(),
            hasNext = false,
            scrollPosition = 0,
            error = null
        )
    }

    fun withResults(
        page: NovaBrowsePage<T>
    ): NovaBrowseState<T> {
        return copy(
            results = if (page.page <= 1) {
                page.items
            } else {
                results + page.items
            }.distinctBy { it },
            hasNext = page.hasNext,
            isLoading = false,
            error = null
        )
    }

    fun loading(): NovaBrowseState<T> =
        copy(isLoading = true, error = null)

    fun failed(message: String): NovaBrowseState<T> =
        copy(isLoading = false, error = message)

    fun saveScroll(position: Int): NovaBrowseState<T> =
        copy(scrollPosition = position.coerceAtLeast(0))
}
