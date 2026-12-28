
package com.animexin.browse

import android.app.Dialog
import android.content.Context
import android.graphics.BitmapFactory
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.AdapterView
import android.widget.ArrayAdapter
import android.widget.Button
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.Spinner
import android.widget.TextView
import com.lagradost.cloudstream3.SearchResponse
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.net.HttpURLConnection
import java.net.URL

object NovaBrowseScreen {

    private const val PREFS = "novastream_browse_preferences"
    private const val PREF_VIEW = "view_mode"
    private const val PREF_SIZE = "poster_size"

    private val pageBackground = Color.rgb(14, 13, 23)
    private val cardColor = Color.rgb(29, 26, 42)
    private val purple = Color.rgb(155, 105, 245)
    private val purpleLight = Color.rgb(190, 145, 255)
    private val white = Color.WHITE
    private val muted = Color.rgb(177, 171, 195)
    private val borderColor = Color.rgb(67, 55, 91)

    private enum class ViewMode(val label: String) {
        GRID("Grid"),
        COMPACT("Compact"),
        LIST("List")
    }

    private enum class PosterSize(val label: String) {
        BIGGER("Bigger"),
        MEDIUM("Medium"),
        SMALLER("Smaller")
    }

    private fun Context.dp(value: Int): Int =
        (value * resources.displayMetrics.density).toInt()

    private fun roundedBackground(
        context: Context,
        color: Int,
        radius: Int = 14,
        stroke: Int = 0
    ) = GradientDrawable().apply {
        setColor(color)
        cornerRadius = context.dp(radius).toFloat()

        if (stroke > 0) {
            setStroke(context.dp(1), borderColor)
        }
    }

    private fun gradientBackground(context: Context) =
        GradientDrawable(
            GradientDrawable.Orientation.TL_BR,
            intArrayOf(
                Color.rgb(57, 37, 88),
                Color.rgb(34, 27, 52),
                Color.rgb(27, 25, 41)
            )
        ).apply {
            cornerRadius = context.dp(20).toFloat()
            setStroke(context.dp(1), borderColor)
        }

    private fun label(
        context: Context,
        value: String,
        size: Float = 15f
    ) = TextView(context).apply {
        text = value
        textSize = size
        setTextColor(white)
        setTypeface(null, Typeface.BOLD)
        setPadding(
            context.dp(3),
            context.dp(11),
            context.dp(3),
            context.dp(6)
        )
    }

    private fun sectionLabel(
        context: Context,
        value: String
    ) = TextView(context).apply {
        text = value.uppercase()
        textSize = 11f
        letterSpacing = 0.12f
        setTextColor(purpleLight)
        setTypeface(null, Typeface.BOLD)
        setPadding(
            context.dp(2),
            context.dp(12),
            context.dp(2),
            context.dp(5)
        )
    }

    // Main button helper.
    private fun button(
        context: Context,
        value: String,
        action: () -> Unit,
        primary: Boolean = false
    ) = Button(context).apply {
        text = value
        isAllCaps = false
        textSize = 13f
        setTypeface(null, Typeface.BOLD)
        setTextColor(white)
        minHeight = context.dp(42)
        minimumHeight = context.dp(42)
        setPadding(
            context.dp(14),
            context.dp(5),
            context.dp(14),
            context.dp(5)
        )

        background = if (primary) {
            GradientDrawable(
                GradientDrawable.Orientation.LEFT_RIGHT,
                intArrayOf(
                    Color.rgb(145, 86, 225),
                    Color.rgb(111, 72, 195)
                )
            ).apply {
                cornerRadius = context.dp(12).toFloat()
            }
        } else {
            roundedBackground(
                context,
                Color.rgb(43, 36, 59),
                12,
                1
            )
        }

        isFocusable = true
        setOnClickListener { action() }
    }

    // Overload for trailing-lambda button calls.
    private fun button(
        context: Context,
        value: String,
        action: () -> Unit
    ) = button(
        context,
        value,
        action,
        false
    )

    private fun spinner(
        context: Context,
        values: List<String>,
        selected: Int,
        onSelected: (Int) -> Unit
    ): Spinner {
        return Spinner(context).apply {
            val adapter = ArrayAdapter(
                context,
                android.R.layout.simple_spinner_item,
                values
            )

            adapter.setDropDownViewResource(
                android.R.layout.simple_spinner_dropdown_item
            )

            this.adapter = adapter
            background = roundedBackground(
                context,
                Color.rgb(38, 33, 51),
                11,
                1
            )

            setPadding(
                context.dp(8),
                context.dp(3),
                context.dp(8),
                context.dp(3)
            )

            setSelection(
                selected.coerceIn(
                    0,
                    (values.size - 1).coerceAtLeast(0)
                ),
                false
            )

            var initial = true

            onItemSelectedListener =
                object : AdapterView.OnItemSelectedListener {
                    override fun onNothingSelected(
                        parent: AdapterView<*>?
                    ) = Unit

                    override fun onItemSelected(
                        parent: AdapterView<*>?,
                        view: View?,
                        position: Int,
                        id: Long
                    ) {
                        if (initial) {
                            initial = false
                        } else {
                            onSelected(position)
                        }
                    }
                }
        }
    }

    private suspend fun loadPoster(
        url: String,
        headers: Map<String, String>
    ) = withContext(Dispatchers.IO) {
        var connection: HttpURLConnection? = null

        try {
            connection = URL(url).openConnection() as HttpURLConnection
            connection.connectTimeout = 12000
            connection.readTimeout = 12000
            connection.instanceFollowRedirects = true

            headers.forEach { (key, value) ->
                connection.setRequestProperty(key, value)
            }

            connection.connect()

            if (connection.responseCode !in 200..299) {
                return@withContext null
            }

            connection.inputStream.use {
                BitmapFactory.decodeStream(it)
            }
        } catch (_: Exception) {
            null
        } finally {
            connection?.disconnect()
        }
    }

    fun show(
        context: Context,
        browser: NovaBrowse,
        onOpen: (SearchResponse) -> Unit,
        onClose: () -> Unit = {}
    ) {
        val preferences = context.getSharedPreferences(
            PREFS,
            Context.MODE_PRIVATE
        )

        var viewMode = runCatching {
            ViewMode.valueOf(
                preferences.getString(PREF_VIEW, "GRID") ?: "GRID"
            )
        }.getOrDefault(ViewMode.GRID)

        var posterSize = runCatching {
            PosterSize.valueOf(
                preferences.getString(PREF_SIZE, "BIGGER") ?: "BIGGER"
            )
        }.getOrDefault(PosterSize.BIGGER)

        val dialog = Dialog(
            context,
            android.R.style.Theme_DeviceDefault_NoActionBar
        )

        val scope = CoroutineScope(
            Dispatchers.Main + SupervisorJob()
        )

        var request = NovaBrowse.Request()
        var loading = false
        var hasNext = false
        var itemSelected = false

        lateinit var reload: () -> Unit

        val root = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(
                context.dp(14),
                context.dp(12),
                context.dp(14),
                context.dp(10)
            )
            background = GradientDrawable(
                GradientDrawable.Orientation.TL_BR,
                intArrayOf(
                    Color.rgb(17, 15, 28),
                    Color.rgb(14, 13, 23),
                    Color.rgb(19, 15, 30)
                )
            )
        }

        val content = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            clipChildren = false
            clipToPadding = false
        }

        val scroll = ScrollView(context).apply {
            isFillViewport = true
            clipToPadding = false
            addView(content)
        }

        val header = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            background = gradientBackground(context)
            setPadding(
                context.dp(15),
                context.dp(13),
                context.dp(10),
                context.dp(13)
            )
        }

        val headerText = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
        }

        headerText.addView(
            TextView(context).apply {
                text = "NOVA"
                textSize = 23f
                setTextColor(white)
                setTypeface(null, Typeface.BOLD)
                letterSpacing = 0.08f
            }
        )

        headerText.addView(
            TextView(context).apply {
                text = "STREAM  •  BROWSE"
                textSize = 10f
                letterSpacing = 0.16f
                setTextColor(purpleLight)
                setTypeface(null, Typeface.BOLD)
            }
        )

        header.addView(
            headerText,
            LinearLayout.LayoutParams(
                0,
                ViewGroup.LayoutParams.WRAP_CONTENT,
                1f
            )
        )

        val closeButton = TextView(context).apply {
            text = "✕"
            textSize = 19f
            gravity = Gravity.CENTER
            setTextColor(white)
            background = roundedBackground(
                context,
                Color.rgb(65, 49, 83),
                12,
                1
            )
            isFocusable = true
            setPadding(
                context.dp(13),
                context.dp(7),
                context.dp(13),
                context.dp(7)
            )
            setOnClickListener {
                dialog.dismiss()
            }
        }

        header.addView(closeButton)

        val subtitle = TextView(context).apply {
            text = "Discover your next favourite donghua."
            textSize = 13f
            setTextColor(muted)
            setPadding(
                context.dp(3),
                context.dp(9),
                context.dp(3),
                context.dp(3)
            )
        }

        val searchTitle = sectionLabel(context, "Find your anime")

        val searchRow = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }

        val search = EditText(context).apply {
            hint = "Search anime..."
            setSingleLine(true)
            textSize = 14f
            setTextColor(white)
            setHintTextColor(muted)
            setPadding(
                context.dp(13),
                context.dp(9),
                context.dp(10),
                context.dp(9)
            )
            background = roundedBackground(
                context,
                Color.rgb(36, 31, 49),
                12,
                1
            )
        }

        val searchButton = button(
            context,
            "Search",
            {
                request = browser.updateQuery(
                    request,
                    search.text.toString()
                )
                reload()
            },
            true
        )

        searchRow.addView(
            search,
            LinearLayout.LayoutParams(
                0,
                context.dp(48),
                1f
            )
        )

        searchRow.addView(
            searchButton,
            LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                context.dp(48)
            ).apply {
                leftMargin = context.dp(8)
            }
        )

        val controls = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            background = roundedBackground(
                context,
                Color.rgb(26, 23, 38),
                16,
                1
            )
            setPadding(
                context.dp(12),
                context.dp(4),
                context.dp(12),
                context.dp(12)
            )
        }

        val status = TextView(context).apply {
            text = "Loading anime..."
            textSize = 12f
            setTextColor(muted)
            gravity = Gravity.CENTER_VERTICAL
            background = roundedBackground(
                context,
                Color.rgb(29, 25, 42),
                10
            )
            setPadding(
                context.dp(11),
                context.dp(9),
                context.dp(11),
                context.dp(9)
            )
        }

        val results = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            clipChildren = false
            clipToPadding = false
        }

        val pagination = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            setPadding(
                0,
                context.dp(12),
                0,
                context.dp(14)
            )
        }

        content.addView(header)
        content.addView(subtitle)
        content.addView(searchTitle)
        content.addView(searchRow)
        content.addView(sectionLabel(context, "Refine results"))
        content.addView(controls)

        val resultsHeader = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(
                context.dp(2),
                context.dp(8),
                context.dp(2),
                context.dp(4)
            )
        }

        resultsHeader.addView(
            TextView(context).apply {
                text = "ANIME COLLECTION"
                textSize = 11f
                letterSpacing = 0.12f
                setTextColor(purpleLight)
                setTypeface(null, Typeface.BOLD)
            },
            LinearLayout.LayoutParams(
                0,
                ViewGroup.LayoutParams.WRAP_CONTENT,
                1f
            )
        )

        resultsHeader.addView(
            TextView(context).apply {
                text = "NOVA"
                textSize = 10f
                setTextColor(muted)
                setTypeface(null, Typeface.BOLD)
            }
        )

        content.addView(resultsHeader)
        content.addView(status)
        content.addView(results)
        content.addView(pagination)

        root.addView(
            scroll,
            LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                0,
                1f
            )
        )

        val section = NovaCategories.findSection(request.sectionId)

        fun posterDimensions(): Pair<Int, Int> {
            val width = when (posterSize) {
                PosterSize.BIGGER -> 116
                PosterSize.MEDIUM -> 88
                PosterSize.SMALLER -> 64
            }

            return width to (width * 1.42f).toInt()
        }

        fun createPoster(item: SearchResponse): View {
            val (width, height) = posterDimensions()

            val frame = FrameLayout(context).apply {
                background = roundedBackground(
                    context,
                    Color.rgb(39, 33, 53),
                    10
                )
                clipToOutline = true
            }

            val placeholder = TextView(context).apply {
                text = "✦"
                textSize = 30f
                gravity = Gravity.CENTER
                setTextColor(purpleLight)
            }

            val image = ImageView(context).apply {
                scaleType = ImageView.ScaleType.CENTER_CROP
            }

            frame.addView(
                placeholder,
                FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.MATCH_PARENT
                )
            )

            frame.addView(
                image,
                FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.MATCH_PARENT
                )
            )

            val posterUrl = item.posterUrl

            if (!posterUrl.isNullOrBlank()) {
                image.tag = posterUrl

                scope.launch {
                    val bitmap = loadPoster(
                        posterUrl,
                        item.posterHeaders.orEmpty()
                    )

                    if (bitmap != null && image.tag == posterUrl) {
                        image.setImageBitmap(bitmap)
                        placeholder.visibility = View.GONE
                    }
                }
            }

            frame.layoutParams = LinearLayout.LayoutParams(
                context.dp(width),
                context.dp(height)
            )

            return frame
        }

        fun openItem(item: SearchResponse) {
            itemSelected = true
            dialog.dismiss()
            onOpen(item)
        }

        fun createCard(item: SearchResponse): View {
            val card = LinearLayout(context).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(
                    context.dp(9),
                    context.dp(9),
                    context.dp(9),
                    context.dp(9)
                )
                background = roundedBackground(
                    context,
                    cardColor,
                    13,
                    1
                )
                isFocusable = true
                isClickable = true
                setOnClickListener { openItem(item) }
            }

            card.addView(createPoster(item))

            val details = LinearLayout(context).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(
                    context.dp(11),
                    0,
                    context.dp(4),
                    0
                )
            }

            details.addView(
                TextView(context).apply {
                    text = item.name
                    textSize = 15f
                    setTextColor(white)
                    setTypeface(null, Typeface.BOLD)
                    maxLines = 3
                }
            )

            details.addView(
                TextView(context).apply {
                    text = item.type?.name ?: "Anime"
                    textSize = 11f
                    setTextColor(purpleLight)
                    setPadding(
                        0,
                        context.dp(5),
                        0,
                        0
                    )
                }
            )

            card.addView(
                details,
                LinearLayout.LayoutParams(
                    0,
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                    1f
                )
            )

            return card
        }

        fun renderItems(items: List<SearchResponse>) {
            results.removeAllViews()

            if (items.isEmpty()) {
                status.text = "No results found."
                status.setTextColor(muted)
            } else {
                status.text =
                    "${items.size} titles found  •  Page ${request.page}"
                status.setTextColor(purpleLight)

                when (viewMode) {
                    ViewMode.GRID -> {
                        val columns = when (posterSize) {
                            PosterSize.BIGGER -> 2
                            PosterSize.MEDIUM -> 3
                            PosterSize.SMALLER -> 4
                        }

                        items.chunked(columns).forEach { group ->
                            val row = LinearLayout(context).apply {
                                orientation = LinearLayout.HORIZONTAL
                                gravity = Gravity.TOP
                            }

                            group.forEach { item ->
                                val card = LinearLayout(context).apply {
                                    orientation = LinearLayout.VERTICAL
                                    gravity = Gravity.CENTER
                                    setPadding(
                                        context.dp(5),
                                        context.dp(7),
                                        context.dp(5),
                                        context.dp(8)
                                    )
                                    background = roundedBackground(
                                        context,
                                        cardColor,
                                        12,
                                        1
                                    )
                                    isFocusable = true
                                    isClickable = true
                                    setOnClickListener {
                                        openItem(item)
                                    }
                                }

                                card.addView(createPoster(item))

                                card.addView(
                                    TextView(context).apply {
                                        text = item.name
                                        textSize = 11.5f
                                        setTextColor(white)
                                        maxLines = 2
                                        gravity = Gravity.CENTER
                                        setTypeface(null, Typeface.BOLD)
                                        setPadding(
                                            context.dp(2),
                                            context.dp(7),
                                            context.dp(2),
                                            context.dp(2)
                                        )
                                    },
                                    LinearLayout.LayoutParams(
                                        ViewGroup.LayoutParams.MATCH_PARENT,
                                        ViewGroup.LayoutParams.WRAP_CONTENT
                                    )
                                )

                                row.addView(
                                    card,
                                    LinearLayout.LayoutParams(
                                        0,
                                        ViewGroup.LayoutParams.WRAP_CONTENT,
                                        1f
                                    ).apply {
                                        setMargins(
                                            context.dp(4),
                                            context.dp(5),
                                            context.dp(4),
                                            context.dp(5)
                                        )
                                    }
                                )
                            }

                            repeat(columns - group.size) {
                                row.addView(
                                    View(context),
                                    LinearLayout.LayoutParams(0, 1, 1f)
                                )
                            }

                            results.addView(row)
                        }
                    }

                    ViewMode.COMPACT -> {
                        items.forEach { item ->
                            results.addView(
                                createCard(item),
                                LinearLayout.LayoutParams(
                                    ViewGroup.LayoutParams.MATCH_PARENT,
                                    ViewGroup.LayoutParams.WRAP_CONTENT
                                ).apply {
                                    bottomMargin = context.dp(8)
                                }
                            )
                        }
                    }

                    ViewMode.LIST -> {
                        items.forEach { item ->
                            results.addView(
                                createCard(item),
                                LinearLayout.LayoutParams(
                                    ViewGroup.LayoutParams.MATCH_PARENT,
                                    ViewGroup.LayoutParams.WRAP_CONTENT
                                ).apply {
                                    bottomMargin = context.dp(5)
                                }
                            )
                        }
                    }
                }
            }
        }

        fun updatePagination() {
            pagination.removeAllViews()

            if (request.page > 1) {
                pagination.addView(
                    button(context, "‹  Previous") {
                        request = request.copy(
                            page = (request.page - 1).coerceAtLeast(1)
                        )
                        reload()
                    }
                )
            }

            if (hasNext) {
                pagination.addView(
                    button(
                        context,
                        "Next  ›",
                        {
                            request = browser.nextPage(request)
                            reload()
                        },
                        true
                    ).apply {
                        if (request.page > 1) {
                            // Keep the next-page action visually prominent.
                        }
                    }
                )
            }
        }

        fun loadResults() {
            if (loading) return

            loading = true
            status.text = "Loading anime..."
            results.removeAllViews()
            pagination.removeAllViews()

            scope.launch {
                try {
                    val response = browser.load(request)
                    hasNext = response.hasNext
                    renderItems(response.items)
                    updatePagination()
                } catch (error: Exception) {
                    status.text =
                        "Unable to load results: ${error.message ?: "Please try again"}"
                    status.setTextColor(
                        Color.rgb(255, 135, 150)
                    )
                } finally {
                    loading = false
                }
            }
        }

        reload = { loadResults() }

        section?.filters?.forEach { filter ->
            controls.addView(
                sectionLabel(context, filter.title)
            )

            val choices = listOf(
                NovaCategories.Option(
                    "",
                    "Any ${filter.title}"
                )
            ) + filter.options

            val selected = choices.indexOfFirst {
                it.value == request.filters[filter.id]
            }.coerceAtLeast(0)

            controls.addView(
                spinner(
                    context,
                    choices.map { it.label },
                    selected
                ) { position ->
                    if (!loading) {
                        val value = choices[position].value

                        request = browser.updateFilter(
                            request,
                            filter.id,
                            value.ifBlank { null }
                        )

                        reload()
                    }
                },
                LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    context.dp(46)
                )
            )
        }

        controls.addView(sectionLabel(context, "Sort by"))

        val sortOptions = section?.sorts.orEmpty()

        controls.addView(
            spinner(
                context,
                sortOptions.map { it.label },
                sortOptions.indexOfFirst {
                    it.value == request.filters[NovaCategories.SORT]
                }.coerceAtLeast(0)
            ) { position ->
                if (!loading) {
                    sortOptions.getOrNull(position)?.let { selected ->
                        request = browser.updateSort(
                            request,
                            selected.value
                        )
                        reload()
                    }
                }
            },
            LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                context.dp(46)
            )
        )

        controls.addView(sectionLabel(context, "Display style"))

        controls.addView(
            spinner(
                context,
                ViewMode.values().map { it.label },
                viewMode.ordinal
            ) { position ->
                viewMode = ViewMode.values()[position]

                preferences.edit()
                    .putString(PREF_VIEW, viewMode.name)
                    .apply()

                reload()
            },
            LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                context.dp(46)
            )
        )

        controls.addView(sectionLabel(context, "Poster size"))

        controls.addView(
            spinner(
                context,
                PosterSize.values().map { it.label },
                posterSize.ordinal
            ) { position ->
                posterSize = PosterSize.values()[position]

                preferences.edit()
                    .putString(PREF_SIZE, posterSize.name)
                    .apply()

                reload()
            },
            LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                context.dp(46)
            )
        )

        controls.addView(
            button(
                context,
                "Reset filters",
                {
                    request = browser.reset(request)
                    search.setText("")
                    reload()
                }
            ),
            LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                context.dp(44)
            ).apply {
                topMargin = context.dp(13)
            }
        )

        dialog.setContentView(root)

        dialog.setOnDismissListener {
            scope.cancel()

            if (!itemSelected) {
                onClose()
            }
        }

        dialog.show()

        dialog.window?.setLayout(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.MATCH_PARENT
        )

        loadResults()
    }
}
