
package com.novastream.shared.browse

import com.fasterxml.jackson.databind.ObjectMapper

/**
 * Converts reusable browse categories into the JSON structure
 * consumed by compatible CloudStream browse hosts.
 */
object NovaBrowseCategories {

    private val mapper = ObjectMapper()

    fun toJson(
        sections: List<NovaBrowseSection>,
        sortKey: String = "sort"
    ): String {
        val categories = sections.map { section ->
            mapOf(
                "id" to section.id,
                "name" to section.title,
                "filters" to section.filters.map { filter ->
                    mapOf(
                        "key" to filter.id,
                        "name" to filter.title,
                        "options" to filter.options.map { option ->
                            mapOf(
                                "value" to option.value,
                                "label" to option.label
                            )
                        }
                    )
                },
                "sorts" to section.sorts.map { option ->
                    mapOf(
                        "value" to option.value,
                        "label" to option.label
                    )
                }
            )
        }

        return mapper.writeValueAsString(categories)
    }

    /**
     * Reads selected filters from the host's JSON request.
     * Invalid or empty values are ignored.
     */
    fun parseFilters(
        filtersJson: String
    ): Map<String, String> {
        return try {
            val root = mapper.readTree(
                filtersJson.ifBlank { "{}" }
            )

            if (!root.isObject) {
                return emptyMap()
            }

            root.fields().asSequence()
                .filter {
                    it.value.isValueNode &&
                        !it.value.isNull
                }
                .map {
                    it.key to it.value.asText().trim()
                }
                .filter {
                    it.second.isNotBlank()
                }
                .toMap()

        } catch (_: Exception) {
            emptyMap()
        }
    }

    /**
     * Creates a browse request from a host category selection.
     */
    fun request(
        sections: List<NovaBrowseSection>,
        categoryId: String,
        filtersJson: String,
        query: String,
        page: Int,
        sortKey: String = "sort"
    ): NovaBrowseRequest? {
        val section = sections.firstOrNull {
            it.id == categoryId
        } ?: return null

        val selected = parseFilters(filtersJson)
            .filter { (key, value) ->
                key == sortKey ||
                    section.filters.any { it.id == key }
            }

        return NovaBrowseRequest(
            sectionId = section.id,
            filters = selected,
            query = query.trim(),
            page = page.coerceAtLeast(1)
        )
    }
}
