
package com.novastream.shared.browse

import android.util.Log

/**
 * Identifies why CloudStream is loading a Browse category URL.
 *
 * Home-screen previews must not open the browser.
 * Every other category load is treated as a real category click.
 */
object NovaBrowseCaller {

    enum class Caller {
        PREVIEW,
        DETAILS,
        OTHER
    }

    private const val TAG = "NovaBrowseCaller"

    fun detect(): Caller {
        val classNames = Thread.currentThread()
            .stackTrace
            .map { it.className }

        // Prevent the browser from opening while CloudStream
        // is generating a home-screen preview.
        if (classNames.any {
                it.contains("HomeViewModel") ||
                    it.contains("HomeParentItemAdapterPreview")
            }
        ) {
            Log.d(TAG, "Category loaded for home preview")
            return Caller.PREVIEW
        }

        // CloudStream versions may use different navigation
        // call paths. Any non-preview category load is a click.
        Log.d(
            TAG,
            "Opening Browse. Category load path: " +
                classNames.filter {
                    it.startsWith("com.lagradost") ||
                        it.startsWith("dev.")
                }.distinct().take(8)
        )

        return Caller.DETAILS
    }
}
