package com.novastream.shared.browse

/**
 * Reusable models for NovaStream's shared browse system.
 * Provider-specific categories and scraping stay outside this file.
 */

data class NovaBrowseOption(
    val value: String,
    val label: String
)

data class NovaBrowseFilter(
    val id: String,
    val title: String,
    val options: List<NovaBrowseOption>
)

data class NovaBrowseSection(
    val id: String,
    val title: String,
    val filters: List<NovaBrowseFilter>,
    val sorts: List<NovaBrowseOption>,
    val english: String = "",
    val glyph: String = ""
)

data class NovaBrowseRequest(
    val sectionId: String,
    val filters: Map<String, String> = emptyMap(),
    val query: String = "",
    val page: Int = 1
) {
    fun nextPage(): NovaBrowseRequest =
        copy(page = (page + 1).coerceAtLeast(1))

    fun resetPage(): NovaBrowseRequest =
        copy(page = 1)

    fun withFilter(key: String, value: String?): NovaBrowseRequest {
        val updated = filters.toMutableMap()

        if (value.isNullOrBlank()) {
            updated.remove(key)
        } else {
            updated[key] = value
        }

        return copy(filters = updated, page = 1)
    }

    fun withQuery(value: String): NovaBrowseRequest =
        copy(query = value, page = 1)
}

data class NovaBrowsePage<T>(
    val items: List<T>,
    val hasNext: Boolean,
    val page: Int = 1
)
