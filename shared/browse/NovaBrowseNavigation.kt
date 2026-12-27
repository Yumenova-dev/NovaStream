
package com.novastream.shared.browse

import java.net.URLDecoder
import java.net.URLEncoder

/**
 * Shared URL navigation for NovaStream browse categories.
 *
 * Each provider can use the same category URL structure
 * without changing its website's normal anime URLs.
 */
object NovaBrowseNavigation {

    private const val CATEGORY_PATH = "/__novastream_category__/"

    fun categoryUrl(
        mainUrl: String,
        sectionId: String
    ): String {
        val base = mainUrl.trimEnd('/')
        val encodedId = URLEncoder.encode(sectionId, "UTF-8")

        return "$base$CATEGORY_PATH$encodedId"
    }

    fun sectionFromUrl(
        mainUrl: String,
        url: String
    ): String? {
        val prefix = mainUrl.trimEnd('/') + CATEGORY_PATH

        if (!url.startsWith(prefix, ignoreCase = true)) {
            return null
        }

        val encodedId = url
            .substring(prefix.length)
            .substringBefore('?')
            .substringBefore('#')
            .substringBefore('/')

        if (encodedId.isBlank()) {
            return null
        }

        return runCatching {
            URLDecoder.decode(encodedId, "UTF-8")
        }.getOrNull()?.takeIf { it.isNotBlank() }
    }

    fun isCategoryUrl(
        mainUrl: String,
        url: String
    ): Boolean = sectionFromUrl(mainUrl, url) != null
}
