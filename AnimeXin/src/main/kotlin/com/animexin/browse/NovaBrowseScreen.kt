
package com.animexin.browse

import android.app.Dialog
import android.content.Context
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.view.ViewGroup
import android.widget.ArrayAdapter
import android.widget.Button
import android.widget.EditText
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

object NovaBrowseScreen {

    private val pageBackground = Color.rgb(19, 17, 29)
    private val purple = Color.rgb(145, 95, 230)
    private val white = Color.WHITE
    private val muted = Color.rgb(190, 185, 205)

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

            setOnClickListener {
                action()
            }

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

    fun show(
        context: Context,
        browser: NovaBrowse,
        onOpen: (String) -> Unit
    ) {
        val dialog = Dialog(
            context,
            android.R.style.Theme_DeviceDefault_NoActionBar
        )

        val scope = CoroutineScope(
            Dispatchers.Main + SupervisorJob()
        )

        var request = NovaBrowse.Request()
        var loading = false

        lateinit var refresh: () -> Unit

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

        val resultsTitle = makeLabel(
            context,
            "RESULTS"
        )

        val status = TextView(context).apply {
            text = "Choose filters or search."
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

        fun addFilter(
            filter: NovaCategories.Filter
        ) {
            controls.addView(
                makeLabel(context, filter.title, 14f)
            )

            val choices = listOf(
                NovaCategories.Option(
                    "",
                    "Any ${filter.title}"
                )
            ) + filter.options

            val spinner = Spinner(context)

            val adapter = ArrayAdapter(
                context,
                android.R.layout.simple_spinner_item,
                choices.map { it.label }
            )

            adapter.setDropDownViewResource(
                android.R.layout.simple_spinner_dropdown_item
            )

            spinner.adapter = adapter

            val selected = request.filters[filter.id]

            val selectedIndex = choices.indexOfFirst {
                it.value == selected
            }

            spinner.setSelection(
                selectedIndex.coerceAtLeast(0),
                false
            )

            spinner.onItemSelectedListener =
                object : android.widget.AdapterView.OnItemSelectedListener {

                    override fun onNothingSelected(
                        parent: android.widget.AdapterView<*>?
                    ) = Unit

                    override fun onItemSelected(
                        parent: android.widget.AdapterView<*>?,
                        view: android.view.View?,
                        position: Int,
                        id: Long
                    ) {
                        if (loading) return

                        val value = choices[position].value

                        if (request.filters[filter.id] == value) {
                            return
                        }

                        request = browser.updateFilter(
                            request,
                            filter.id,
                            value.ifBlank { null }
                        )

                        refresh()
                    }
                }

            controls.addView(spinner)
        }

        val section = NovaCategories.findSection(
            request.sectionId
        )

        section?.filters?.forEach {
            addFilter(it)
        }

        controls.addView(
            makeLabel(context, "SORT BY", 14f)
        )

        val sortOptions = section?.sorts.orEmpty()

        val sortSpinner = Spinner(context)

        val sortAdapter = ArrayAdapter(
            context,
            android.R.layout.simple_spinner_item,
            sortOptions.map { it.label }
        )

        sortAdapter.setDropDownViewResource(
            android.R.layout.simple_spinner_dropdown_item
        )

        sortSpinner.adapter = sortAdapter

        val initialSort = sortOptions.indexOfFirst {
            it.value == request.filters[NovaCategories.SORT]
        }

        sortSpinner.setSelection(
            initialSort.coerceAtLeast(0),
            false
        )

        sortSpinner.onItemSelectedListener =
            object : android.widget.AdapterView.OnItemSelectedListener {

                override fun onNothingSelected(
                    parent: android.widget.AdapterView<*>?
                ) = Unit

                override fun onItemSelected(
                    parent: android.widget.AdapterView<*>?,
                    view: android.view.View?,
                    position: Int,
                    id: Long
                ) {
                    if (loading) return

                    val selected = sortOptions.getOrNull(position)
                        ?: return

                    if (request.filters[NovaCategories.SORT] == selected.value) {
                        return
                    }

                    request = browser.updateSort(
                        request,
                        selected.value
                    )

                    refresh()
                }
            }

        controls.addView(sortSpinner)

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

            loading = true

            section?.filters?.forEachIndexed { index, _ ->
                val spinner = controls.getChildAt(
                    index * 2 + 1
                ) as? Spinner

                spinner?.setSelection(0)
            }

            sortSpinner.setSelection(0)

            loading = false
            refresh()
        }

        controls.addView(searchButton)
        controls.addView(resetButton)

        fun renderItems(items: List<SearchResponse>) {
            results.removeAllViews()

            if (items.isEmpty()) {
                status.text = "No results found."
                return
            }

            status.text =
                "${items.size} results • Page ${request.page}"

            items.forEach { item ->
                val card = LinearLayout(context).apply {
                    orientation = LinearLayout.VERTICAL

                    setPadding(
                        context.dp(12),
                        context.dp(8),
                        context.dp(12),
                        context.dp(8)
                    )

                    background = GradientDrawable().apply {
                        setColor(Color.rgb(34, 30, 47))
                        cornerRadius = context.dp(10).toFloat()
                    }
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

                card.addView(title)
                card.addView(type)

                card.setOnClickListener {
                    dialog.dismiss()
                    onOpen(item.url)
                }

                card.isFocusable = true

                results.addView(
                    card,
                    LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.WRAP_CONTENT
                    ).apply {
                        bottomMargin = context.dp(8)
                    }
                )
            }
        }

        fun updatePagination(hasNext: Boolean) {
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

                    renderItems(response.items)
                    updatePagination(response.hasNext)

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
