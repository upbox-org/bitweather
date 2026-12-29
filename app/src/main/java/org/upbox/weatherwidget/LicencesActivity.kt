// SPDX-License-Identifier: GPL-3.0-or-later

package org.upbox.weatherwidget

import android.app.Activity
import android.graphics.Typeface
import android.os.Build
import android.os.Bundle
import android.util.TypedValue
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.TextView

/** Scrollable licence list; each line opens and closes its full text. */
class LicencesActivity : Activity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_licences)

        findViewById<TextView>(R.id.licences_intro).text =
            getString(R.string.licences_intro, getString(R.string.app_name))

        val sections = findViewById<LinearLayout>(R.id.licences_sections)
        val entries = LicenceText.load(this)
        if (entries.isEmpty()) {
            val empty = TextView(this).apply {
                text = getString(R.string.licences_empty)
                setTextColor(getColor(R.color.app_muted))
                textSize = 14f
            }
            sections.addView(empty)
            return
        }

        val themeContext = this
        entries.forEach { entry ->
            val row = TextView(this).apply {
                textSize = 16f
                setTextColor(getColor(R.color.app_text))
                typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
                minimumHeight = dp(48)
                gravity = android.view.Gravity.CENTER_VERTICAL
                setPadding(dp(4), dp(12), dp(4), dp(12))
                isClickable = true
                isFocusable = true
                val attrs = intArrayOf(android.R.attr.selectableItemBackground)
                val typed = themeContext.obtainStyledAttributes(attrs)
                val backgroundRes = typed.getResourceId(0, 0)
                typed.recycle()
                if (backgroundRes != 0) setBackgroundResource(backgroundRes)
            }
            val body = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(dp(16), 0, dp(4), dp(12))
                visibility = android.view.View.GONE
            }

            entry.documents.forEach { document ->
                document.title?.let { docTitle ->
                    body.addView(
                        TextView(this).apply {
                            text = docTitle
                            textSize = 14f
                            setTextColor(getColor(R.color.app_accent))
                            typeface = Typeface.DEFAULT_BOLD
                            setPadding(0, dp(8), 0, dp(2))
                            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                                isAccessibilityHeading = true
                            }
                        },
                        LinearLayout.LayoutParams(
                            ViewGroup.LayoutParams.MATCH_PARENT,
                            ViewGroup.LayoutParams.WRAP_CONTENT,
                        ),
                    )
                }
                body.addView(
                    TextView(this).apply {
                        text = document.shownText
                        setTextColor(getColor(R.color.app_text))
                        textSize = 13f
                        setLineSpacing(dp(2).toFloat(), 1f)
                        setTextIsSelectable(true)
                        setPadding(0, dp(2), 0, dp(10))
                    },
                    LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.WRAP_CONTENT,
                    ),
                )
            }

            fun render(expanded: Boolean) {
                val state = getString(
                    if (expanded) R.string.licences_state_expanded
                    else R.string.licences_state_collapsed,
                )
                row.text = (if (expanded) "▾ " else "▸ ") + entry.title
                row.contentDescription = "${entry.title}, $state"
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                    row.stateDescription = state
                }
                body.visibility = if (expanded) android.view.View.VISIBLE else android.view.View.GONE
            }
            var expanded = false
            render(false)
            row.setOnClickListener {
                expanded = !expanded
                render(expanded)
            }

            sections.addView(
                row,
                LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                ),
            )
            sections.addView(
                body,
                LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                ),
            )
        }
    }

    private fun dp(value: Int): Int =
        TypedValue.applyDimension(
            TypedValue.COMPLEX_UNIT_DIP,
            value.toFloat(),
            resources.displayMetrics,
        ).toInt()
}
