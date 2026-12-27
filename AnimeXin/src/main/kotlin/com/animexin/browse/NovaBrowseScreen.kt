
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

    private val pageBackground = Color.rgb(19, 17, 29)
    private val cardColor = Color.rgb(34, 30, 47)
    private val purple = Color.rgb(145, 95, 230)
    private val white = Color.WHITE
    private val muted = Color.rgb(190, 185, 205)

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

    private fun label(
        context: Context,
        value: String,
        size: Float = 16f
    ) = TextView(context).apply {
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

    private fun button(
        context: Context,
        value: String,
        action: () -> Unit
    ) = Button(context).apply {
        text = value
        isAllCaps = false
        textSize = 14f
        setTextColor(white)
        background = GradientDrawable().apply {
            setColor(Color.rgb(48, 39, 68))
            cornerRadius = context.dp(12).toFloat()
            setStroke(context.dp(1), purple)
        }
        isFocusable = true
        setOnClickListener { action() }
    }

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
                context.dp(16),
                context.dp(12),
                context.dp(16),
                context.dp(12)
            )
            setBackgroundColor(pageBackground)
        }

        val content = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
        }

        val scroll = ScrollView(context).apply {
            isFillViewport = true
            addView(content)
        }

        val heading = label(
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

        val status = TextView(context).apply {
            text = "Loading..."
            textSize = 13f
            setTextColor(muted)
            setPadding(0, context.dp(6), 0, context.dp(8))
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

        content.addView(heading)
        content.addView(subtitle)
        content.addView(label(context, "SEARCH"))
        content.addView(search)
        content.addView(controls)
        content.addView(label(context, "RESULTS"))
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
                background = GradientDrawable().apply {
                    setColor(cardColor)
                    cornerRadius = context.dp(8).toFloat()
                }
                clipToOutline = true
            }

            val placeholder = TextView(context).apply {
                text = "🎬"
                textSize = 28f
                gravity = Gravity.CENTER
                setTextColor(muted)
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
                    context.dp(8),
                    context.dp(8),
                    context.dp(8),
                    context.dp(8)
                )
                background = GradientDrawable().apply {
                    setColor(cardColor)
                    cornerRadius = context.dp(10).toFloat()
                }
                isFocusable = true
                isClickable = true
                setOnClickListener { openItem(item) }
            }

            card.addView(createPoster(item))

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

            details.addView(
                TextView(context).apply {
                    text = item.name
                    textSize = 15f
                    setTextColor(white)
                    setTypeface(null, Typeface.BOLD)
                }
            )

            details.addView(
                TextView(context).apply {
                    text = item.type?.name ?: "Anime"
                    textSize = 12f
                    setTextColor(muted)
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
            } else {
                status.text =
                    "${items.size} results • Page ${request.page}"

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
                                        context.dp(4),
                                        context.dp(6),
                                        context.dp(4),
                                        context.dp(8)
                                    )
                                    background = GradientDrawable().apply {
                                        setColor(cardColor)
                                        cornerRadius = context.dp(9).toFloat()
                                    }
                                    isFocusable = true
                                    isClickable = true
                                    setOnClickListener { openItem(item) }
                                }

                                card.addView(createPoster(item))

                                card.addView(
                                    TextView(context).apply {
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
                                            context.dp(4),
                                            context.dp(4),
                                            context.dp(4)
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
                                    bottomMargin = context.dp(6)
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
                                    bottomMargin = context.dp(4)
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
                    button(context, "Previous") {
                        request = request.copy(
                            page = (request.page - 1).coerceAtLeast(1)
                        )
                        reload()
                    }
                )
            }

            if (hasNext) {
                pagination.addView(
                    button(context, "Next") {
                        request = browser.nextPage(request)
                        reload()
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

        reload = { loadResults() }

        section?.filters?.forEach { filter ->
            controls.addView(label(context, filter.title, 14f))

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
                }
            )
        }

        controls.addView(label(context, "SORT BY", 14f))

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
            }
        )

        controls.addView(label(context, "VIEW", 14f))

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
            }
        )

        controls.addView(label(context, "POSTER SIZE", 14f))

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
            }
        )

        controls.addView(
            button(context, "Search") {
                request = browser.updateQuery(
                    request,
                    search.text.toString()
                )
                reload()
            }
        )

        controls.addView(
            button(context, "Reset filters") {
                request = browser.reset(request)
                search.setText("")
                reload()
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
