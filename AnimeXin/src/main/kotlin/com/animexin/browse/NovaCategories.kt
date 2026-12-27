
package com.animexin.browse

import java.util.Calendar

object NovaCategories {

    data class Option(
        val value: String,
        val label: String
    )

    data class Filter(
        val id: String,
        val title: String,
        val options: List<Option>
    )

    data class Section(
        val id: String,
        val title: String,
        val filters: List<Filter>,
        val sorts: List<Option>,
        val english: String,
        val glyph: String
    )

    const val SORT = "sort"

    private fun options(
        vararg pairs: Pair<String, String>
    ): List<Option> {
        return pairs.map { (value, label) ->
            Option(value, label)
        }
    }

    fun years(count: Int = 10): List<Option> {
        val currentYear = Calendar.getInstance()
            .get(Calendar.YEAR)

        return (currentYear downTo currentYear - count)
            .map { year ->
                Option(year.toString(), year.toString())
            }
    }

    val donghua = Section(
        id = "donghua",
        title = "Donghua",

        filters = listOf(

            Filter(
                id = "genre",
                title = "Genre",
                options = options(
                    "action" to "Action",
                    "adventure" to "Adventure",
                    "comedy" to "Comedy",
                    "cultivation" to "Cultivation",
                    "demon" to "Demon",
                    "drama" to "Drama",
                    "fantasy" to "Fantasy",
                    "historical" to "Historical",
                    "isekai" to "Isekai",
                    "magic" to "Magic",
                    "martial-arts" to "Martial Arts",
                    "mystery" to "Mystery",
                    "mythology" to "Mythology",
                    "over-power" to "Over Power",
                    "reincarnation" to "Reincarnation",
                    "romance" to "Romance",
                    "school" to "School",
                    "sci-fi" to "Sci-fi",
                    "supernatural" to "Supernatural",
                    "time-travel" to "Time Travel",
                    "war" to "War",
                    "wuxia" to "Wuxia",
                    "xianxia" to "Xianxia"
                )
            ),

            Filter(
                id = "status",
                title = "Status",
                options = options(
                    "ongoing" to "Ongoing",
                    "completed" to "Completed",
                    "upcoming" to "Upcoming",
                    "hiatus" to "Hiatus"
                )
            ),

            Filter(
                id = "year",
                title = "Year",
                options = years(10)
            )
        ),

        sorts = options(
            "update" to "Latest Update",
            "latest" to "Latest Added",
            "popular" to "Popular",
            "rating" to "Rating"
        ),

        english = "Donghua",
        glyph = "\uD83D\uDC09"
    )

    val sections = listOf(donghua)

    fun findSection(id: String): Section? {
        return sections.firstOrNull {
            it.id == id
        }
    }

    fun defaultFilters(): Map<String, String> {
        return mapOf(
            SORT to "update"
        )
    }
}
