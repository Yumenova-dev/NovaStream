
package com.animexin.browse

import android.app.Dialog
import android.content.Context
import android.graphics.Bitmap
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

    private val pageBackground = Color.rgb(19, 17, 29)
    private val purple = Color.rgb(145, 95, 230)
    private val white = Color.WHITE
    private val muted = Color.rgb(190, 185, 205)
    private val cardBackground = Color.rgb(34, 30, 47)

    private const val PREFS = "novastream_browse_preferences"
    private const val PREF_VIEW = "view_mode"
    private const val PREF_SIZE = "poster_size"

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

    private fun makeButton(
        context: Context,
        text: String,
        action: () -> Unit
    ): Button {
        return Button(context).apply {
            this.text = text
            isAllCaps = false
            textSize = 14f
            setTextColor(white)

            background = GradientDrawable().apply {
                setColor(Color.rgb(48, 39, 68))
                cornerRadius = context.dp(12).toFloat()
                setStroke(context.dp(1), purple)
            }

            setOnClickListener { action() }
            isFocusable = true
        }
    }

    private fun makeLabel(
        context: Context,
        value: String,
        size: Float = 16f
    ): TextView {
        return TextView(context).apply {
            text = value
            textSize = size
            setTextColor(white)
            setTypeface(null, Typeface.BOLD)
            setPadding(
                context.dp(4),
                context.dp(12),
                context.dp(4),
                context.dp(6)
            )
        }
    }

    private fun makeSpinner(
        context: Context,
        labels: List<String>,
        selected: Int,
        onSelected: (Int) -> Unit
    ): Spinner {
        val spinner = Spinner(context)

        val adapter = ArrayAdapter(
            context,
            android.R.layout.simple_spinner_item,
            labels
        )

        adapter.setDropDownViewResource(
            android.R.layout.simple_spinner_dropdown_item
        )

        spinner.adapter = adapter
        spinner.setSelection(selected.coerceIn(
            0,
            (labels.size - 1).coerceAtLeast(0)
        ), false)

        var firstSelection = true

        spinner.onItemSelectedListener =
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
                    if (firstSelection) {
                        firstSelection = false
                        return
                    }

                    onSelected(position)
                }
            }

        return spinner
    }

    private suspend fun downloadPoster(
        url: String,
        headers: Map<String, String>
    ): Bitmap? = withContext(Dispatchers.IO) {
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
        onOpen: (SearchResponse) -> Unit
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

        lateinit var refresh: () -> Unit
        lateinit var renderItems: (List<SearchResponse>) -> Unit

        val root = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(
                context.dp(16),
                context.dp(12),
                context.dp(16),
                context.dp(12)
            )
            setBackgroundColor(pageBackground)
        }

        val heading = makeLabel(
            context,
            "NOVASTREAM  •  DONGHUA",
            21f
        )

        val subtitle = TextView(context).apply {
            text = "Browse anime your way"
            textSize = 13f
            setTextColor(muted)
        }

        val search = EditText(context).apply {
            hint = "Search anime..."
            setSingleLine(true)
            textSize = 15f
            setTextColor(white)
            setHintTextColor(muted)
            setPadding(
                context.dp(12),
                context.dp(8),
                context.dp(12),
                context.dp(8)
            )
            background = GradientDrawable().apply {
                setColor(Color.rgb(38, 34, 51))
                cornerRadius = context.dp(10).toFloat()
                setStroke(context.dp(1), purple)
            }
        }

        val controls = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
        }

        val resultsTitle = makeLabel(context, "RESULTS")

        val status = TextView(context).apply {
            text = "Loading..."
            textSize = 13f
            setTextColor(muted)
            setPadding(
                0,
                context.dp(6),
                0,
                context.dp(8)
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
        }

        val scrollContent = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
        }

        val scroll = ScrollView(context).apply {
            isFillViewport = true
            addView(scrollContent)
        }

        scrollContent.addView(heading)
        scrollContent.addView(subtitle)
        scrollContent.addView(makeLabel(context, "SEARCH"))
        scrollContent.addView(search)
        scrollContent.addView(controls)
        scrollContent.addView(resultsTitle)
        scrollContent.addView(status)
        scrollContent.addView(results)
        scrollContent.addView(pagination)

        root.addView(
            scroll,
            LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                0,
                1f
            )
        )

        fun addFilter(filter: NovaCategories.Filter) {
            controls.addView(
                makeLabel(context, filter.title, 14f)
            )

            val choices = listOf(
                NovaCategories.Option(
                    "",
                    "Any ${filter.title}"
                )
            ) + filter.options

            val spinner = makeSpinner(
                context,
                choices.map { it.label },
                choices.indexOfFirst {
                    it.value == request.filters[filter.id]
                }.coerceAtLeast(0)
            ) { position ->
                if (loading) return@makeSpinner

                val value = choices[position].value

                if (request.filters[filter.id] == value) {
                    return@makeSpinner
                }

                request = browser.updateFilter(
                    request,
                    filter.id,
                    value.ifBlank { null }
                )

                refresh()
            }

            controls.addView(spinner)
        }

        val section = NovaCategories.findSection(
            request.sectionId
        )

        section?.filters?.forEach {
            addFilter(it)
        }

        controls.addView(makeLabel(context, "SORT BY", 14f))

        val sortOptions = section?.sorts.orEmpty()

        val sortSpinner = makeSpinner(
            context,
            sortOptions.map { it.label },
            sortOptions.indexOfFirst {
                it.value == request.filters[NovaCategories.SORT]
            }.coerceAtLeast(0)
        ) { position ->
            if (loading) return@makeSpinner

            val selected = sortOptions.getOrNull(position)
                ?: return@makeSpinner

            if (request.filters[NovaCategories.SORT] == selected.value) {
                return@makeSpinner
            }

            request = browser.updateSort(
                request,
                selected.value
            )

            refresh()
        }

        controls.addView(sortSpinner)

        // Display settings
        controls.addView(makeLabel(context, "VIEW", 14f))

        val viewSpinner = makeSpinner(
            context,
            ViewMode.values().map { it.label },
            viewMode.ordinal
        ) { position ->
            viewMode = ViewMode.values()[position]

            preferences.edit()
                .putString(PREF_VIEW, viewMode.name)
                .apply()

            renderItems(emptyList())
            refresh()
        }

        controls.addView(viewSpinner)

        controls.addView(makeLabel(context, "POSTER SIZE", 14f))

        val sizeSpinner = makeSpinner(
            context,
            PosterSize.values().map { it.label },
            posterSize.ordinal
        ) { position ->
            posterSize = PosterSize.values()[position]

            preferences.edit()
                .putString(PREF_SIZE, posterSize.name)
                .apply()

            refresh()
        }

        controls.addView(sizeSpinner)

        val searchButton = makeButton(
            context,
            "Search"
        ) {
            request = browser.updateQuery(
                request,
                search.text.toString()
            )
            refresh()
        }

        val resetButton = makeButton(
            context,
            "Reset filters"
        ) {
            request = browser.reset(request)
            search.setText("")
            refresh()
        }

        controls.addView(searchButton)
        controls.addView(resetButton)

        fun posterDimensions(): Pair<Int, Int> {
            val width = when (posterSize) {
                PosterSize.BIGGER -> 116
                PosterSize.MEDIUM -> 88
                PosterSize.SMALLER -> 64
            }

            val height = (width * 1.42f).toInt()
            return width to height
        }

        fun createPoster(
            item: SearchResponse,
            width: Int,
            height: Int
        ): LinearLayout {
            val container = LinearLayout(context).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER
            }

            val imageFrame = android.widget.FrameLayout(context).apply {
                background = GradientDrawable().apply {
                    setColor(cardBackground)
                    cornerRadius = context.dp(8).toFloat()
                }
                clipToOutline = true
            }

            val image = ImageView(context).apply {
                scaleType = ImageView.ScaleType.CENTER_CROP
                setBackgroundColor(cardBackground)
            }

            val placeholder = TextView(context).apply {
                text = "🎬"
                textSize = 27f
                gravity = Gravity.CENTER
                setTextColor(muted)
            }

            imageFrame.addView(
                placeholder,
                android.widget.FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.MATCH_PARENT
                )
            )

            imageFrame.addView(
                image,
                android.widget.FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.MATCH_PARENT
                )
            )

            container.addView(
                imageFrame,
                LinearLayout.LayoutParams(
                    context.dp(width),
                    context.dp(height)
                )
            )

            val posterUrl = item.posterUrl

            if (!posterUrl.isNullOrBlank()) {
                scope.launch {
                    val bitmap = downloadPoster(
                        posterUrl,
                        item.posterHeaders.orEmpty()
                    )

                    if (bitmap != null &&
                        image.tag == posterUrl
                    ) {
                        image.setImageBitmap(bitmap)
                        placeholder.visibility = View.GONE
                    }
                }

                image.tag = posterUrl
            }

            return container
        }

        fun makeAnimeCard(
            item: SearchResponse
        ): View {
            val card = LinearLayout(context).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(
                    context.dp(8),
                    context.dp(8),
                    context.dp(8),
                    context.dp(8)
                )
                background = GradientDrawable().apply {
                    setColor(cardBackground)
                    cornerRadius = context.dp(10).toFloat()
                }
                isFocusable = true
                isClickable = true
            }

            val (posterWidth, posterHeight) = posterDimensions()

            val poster = createPoster(
                item,
                posterWidth,
                posterHeight
            )

            card.addView(poster)

            val details = LinearLayout(context).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(
                    context.dp(10),
                    0,
                    context.dp(4),
                    0
                )
            }

            val title = TextView(context).apply {
                text = item.name
                textSize = 15f
                setTextColor(white)
                setTypeface(null, Typeface.BOLD)
            }

            val type = TextView(context).apply {
                text = item.type?.name ?: "Anime"
                textSize = 12f
                setTextColor(muted)
            }

            details.addView(title)
            details.addView(type)

            card.addView(
                details,
                LinearLayout.LayoutParams(
                    0,
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                    1f
                )
            )

            card.setOnClickListener {
                dialog.dismiss()
                onOpen(item)
            }

            return card
        }

        renderItems = { items ->
            results.removeAllViews()

            if (items.isEmpty()) {
                if (!loading) {
                    status.text = "No results found."
                }
                return@let
            }

            status.text =
                "${items.size} results • Page ${request.page}"

            when (viewMode) {
                ViewMode.GRID -> {
                    val columns = when (posterSize) {
                        PosterSize.BIGGER -> 2
                        PosterSize.MEDIUM -> 3
                        PosterSize.SMALLER -> 4
                    }

                    items.chunked(columns).forEach { line ->
                        val row = LinearLayout(context).apply {
                            orientation = LinearLayout.HORIZONTAL
                            gravity = Gravity.TOP
                            clipChildren = false
                        }

                        line.forEach { item ->
                            val card = LinearLayout(context).apply {
                                orientation = LinearLayout.VERTICAL
                                gravity = Gravity.CENTER
                                setPadding(
                                    context.dp(4),
                                    context.dp(6),
                                    context.dp(4),
                                    context.dp(8)
                                )
                                isFocusable = true
                                isClickable = true
                                background = GradientDrawable().apply {
                                    setColor(cardBackground)
                                    cornerRadius = context.dp(9).toFloat()
                                }
                            }

                            val (w, h) = posterDimensions()

                            card.addView(createPoster(item, w, h))

                            val title = TextView(context).apply {
                                text = item.name
                                textSize = 12f
                                setTextColor(white)
                                maxLines = 2
                                gravity = Gravity.CENTER
                                setPadding(
                                    context.dp(2),
                                    context.dp(5),
                                    context.dp(2),
                                    context.dp(2)
                                )
                            }

                            card.addView(
                                title,
                                LinearLayout.LayoutParams(
                                    ViewGroup.LayoutParams.MATCH_PARENT,
                                    ViewGroup.LayoutParams.WRAP_CONTENT
                                )
                            )

                            card.setOnClickListener {
                                dialog.dismiss()
                                onOpen(item)
                            }

                            row.addView(
                                card,
                                LinearLayout.LayoutParams(
                                    0,
                                    ViewGroup.LayoutParams.WRAP_CONTENT,
                                    1f
                                ).apply {
                                    setMargins(
                                        context.dp(4),
                                        context.dp(4),
                                        context.dp(4),
                                        context.dp(4)
                                    )
                                }
                            )
                        }

                        repeat(columns - line.size) {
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
                        val card = makeAnimeCard(item)

                        results.addView(
                            card,
                            LinearLayout.LayoutParams(
                                ViewGroup.LayoutParams.MATCH_PARENT,
                                ViewGroup.LayoutParams.WRAP_CONTENT
                            ).apply {
                                bottomMargin = context.dp(6)
                            }
                        )
                    }
                }

                ViewMode.LIST -> {
                    items.forEach { item ->
                        val card = makeAnimeCard(item)

                        results.addView(
                            card,
                            LinearLayout.LayoutParams(
                                ViewGroup.LayoutParams.MATCH_PARENT,
                                ViewGroup.LayoutParams.WRAP_CONTENT
                            ).apply {
                                bottomMargin = context.dp(4)
                            }
                        )
                    }
                }
            }
        }

        fun updatePagination() {
            pagination.removeAllViews()

            if (request.page > 1) {
                pagination.addView(
                    makeButton(context, "Previous") {
                        request = request.copy(
                            page = (request.page - 1).coerceAtLeast(1)
                        )
                        refresh()
                    }
                )
            }

            if (hasNext) {
                pagination.addView(
                    makeButton(context, "Next") {
                        request = browser.nextPage(request)
                        refresh()
                    }
                )
            }
        }

        fun loadResults() {
            if (loading) return

            loading = true
            status.text = "Loading..."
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
                        "Error: ${error.message ?: "Unable to load results"}"
                } finally {
                    loading = false
                }
            }
        }

        refresh = {
            loadResults()
        }

        dialog.setContentView(root)

        dialog.setOnDismissListener {
            scope.cancel()
        }

        dialog.show()

        dialog.window?.setLayout(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.MATCH_PARENT
        )

        searchButton.requestFocus()
        loadResults()
    }
}
