
package com.novastream.shared.browse

import android.util.Log

/**
 * Identifies why CloudStream is calling a category LoadResponse.
 *
 * This prevents category previews on the home screen from
 * accidentally opening the Browse interface.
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

        return when {
            classNames.any {
                it.contains("HomeViewModel") ||
                    it.contains("HomeParentItemAdapterPreview")
            } -> Caller.PREVIEW

            classNames.any {
                it.contains("ResultViewModel")
            } -> Caller.DETAILS

            else -> {
                Log.d(
                    TAG,
                    "Category loaded by: " +
                        classNames.filter {
                            it.startsWith("com.lagradost") ||
                                it.startsWith("dev.")
                        }.distinct().take(8)
                )

                Caller.OTHER
            }
        }
    }
}
