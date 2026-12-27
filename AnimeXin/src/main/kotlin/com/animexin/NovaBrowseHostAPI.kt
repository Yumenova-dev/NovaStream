
package com.animexin

import com.animexin.browse.NovaBrowse
import com.animexin.browse.NovaBrowseProvider
import com.animexin.browse.NovaCategories
import com.fasterxml.jackson.databind.ObjectMapper
import com.lagradost.cloudstream3.MainAPI
import com.lagradost.cloudstream3.SearchResponseList
import com.lagradost.cloudstream3.newSearchResponseList
import kotlinx.coroutines.runBlocking

/**
 * Exposes the native New Browse Features API expected by CloudStream.
 *
 * No CsAsian dependency is used.
 */
abstract class NovaBrowseHostAPI : MainAPI() {

    private val browseMapper = ObjectMapper()

    /**
     * CloudStream reads this JSON to create the native category interface.
     */
    fun csCategories(): String {
        val categories = NovaCategories.sections.map { section ->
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

        return browseMapper.writeValueAsString(categories)
    }

    /**
     * CloudStream calls this when the user opens a category,
     * changes filters, searches, sorts or requests another page.
     */
    fun csCategoryPage(
        categoryId: String,
        filtersJson: String,
        query: String,
        page: Int
    ): SearchResponseList = runBlocking {

        val section = NovaCategories.findSection(categoryId)
            ?: throw IllegalArgumentException("Unknown category: $categoryId")

        val filters = try {
            val root = browseMapper.readTree(filtersJson.ifBlank { "{}" })
            root.fields().asSequence()
                .filter { it.value.isValueNode && !it.value.isNull }
                .map { it.key to it.value.asText().trim() }
                .filter { it.second.isNotBlank() }
                .toMap()
        } catch (_: Exception) {
            emptyMap()
        }

        val browser = NovaBrowse(
            mainUrl = mainUrl,
            searchProvider = { text, currentPage ->
                NovaBrowseProvider.search(text, currentPage, mainUrl)
            },
            pageProvider = { url, currentPage ->
                NovaBrowseProvider.browse(url, mainUrl)
            }
        )

        val result = browser.load(
            NovaBrowse.Request(
                sectionId = section.id,
                filters = filters,
                query = query,
                page = page.coerceAtLeast(1)
            )
        )

        newSearchResponseList(
            result.items,
            result.hasNext
        )
    }
}
