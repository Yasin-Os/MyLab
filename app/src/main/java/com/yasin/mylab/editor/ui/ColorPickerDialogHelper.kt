package com.yasin.mylab.editor.ui

import android.app.AlertDialog
import android.content.Context
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.text.Editable
import android.text.TextWatcher
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.SeekBar
import android.widget.TextView

object ColorPickerDialogHelper {

    fun show(
        context: Context,
        initialColor: Int,
        theme: StudioTheme,
        title: String = "Custom Color",
        onPicked: (Int) -> Unit
    ) {
        val density = context.resources.displayMetrics.density
        fun dp(v: Int) = (v * density).toInt()

        var r = Color.red(initialColor)
        var g = Color.green(initialColor)
        var b = Color.blue(initialColor)
        var updatingFromSliders = false

        val root = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(12), dp(16), dp(8))
            setBackgroundColor(theme.bgDark)
        }

        val preview = View(context).apply {
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(52)).apply {
                bottomMargin = dp(12)
            }
            background = GradientDrawable().apply {
                cornerRadius = dp(12).toFloat()
                setColor(Color.rgb(r, g, b))
                setStroke(dp(1), theme.divider)
            }
        }
        root.addView(preview)

        val hexInput = EditText(context).apply {
            setText(String.format("#%02X%02X%02X", r, g, b))
            setTextColor(theme.textPrimary)
            setHintTextColor(theme.textSecondary)
            hint = "#RRGGBB"
            textSize = 15f
            isSingleLine = true
            setPadding(dp(12), dp(10), dp(12), dp(10))
            background = GradientDrawable().apply {
                cornerRadius = dp(10).toFloat()
                setColor(theme.surfaceElevated)
                setStroke(dp(1), theme.divider)
            }
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                bottomMargin = dp(10)
            }
        }
        root.addView(hexInput)

        lateinit var sbR: SeekBar
        lateinit var sbG: SeekBar
        lateinit var sbB: SeekBar
        lateinit var valR: TextView
        lateinit var valG: TextView
        lateinit var valB: TextView

        fun refreshPreview(updateHex: Boolean) {
            val col = Color.rgb(r, g, b)
            (preview.background as? GradientDrawable)?.setColor(col)
            valR.text = r.toString()
            valG.text = g.toString()
            valB.text = b.toString()
            if (updateHex) {
                updatingFromSliders = true
                val hex = String.format("#%02X%02X%02X", r, g, b)
                hexInput.setText(hex)
                hexInput.setSelection(hex.length)
                updatingFromSliders = false
            }
        }

        fun makeChannelRow(label: String, initial: Int, tint: Int, onChange: (Int) -> Unit): Pair<SeekBar, TextView> {
            val row = LinearLayout(context).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(0, dp(6), 0, dp(6))
            }
            val lbl = TextView(context).apply {
                text = label
                textSize = 13f
                setTextColor(tint)
                layoutParams = LinearLayout.LayoutParams(dp(28), ViewGroup.LayoutParams.WRAP_CONTENT)
            }
            val valTv = TextView(context).apply {
                text = initial.toString()
                textSize = 13f
                gravity = Gravity.END
                setTextColor(theme.textPrimary)
                layoutParams = LinearLayout.LayoutParams(dp(38), ViewGroup.LayoutParams.WRAP_CONTENT)
            }
            val sb = SeekBar(context).apply {
                max = 255
                progress = initial
                layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
                setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                    override fun onProgressChanged(seekBar: SeekBar?, progress: Int, fromUser: Boolean) {
                        if (fromUser) onChange(progress)
                    }
                    override fun onStartTrackingTouch(seekBar: SeekBar?) = Unit
                    override fun onStopTrackingTouch(seekBar: SeekBar?) = Unit
                })
            }
            row.addView(lbl)
            row.addView(sb)
            row.addView(valTv)
            root.addView(row)
            return sb to valTv
        }

        val pR = makeChannelRow("R", r, Color.parseColor("#EF4444")) { r = it; refreshPreview(true) }
        sbR = pR.first; valR = pR.second
        val pG = makeChannelRow("G", g, Color.parseColor("#22C55E")) { g = it; refreshPreview(true) }
        sbG = pG.first; valG = pG.second
        val pB = makeChannelRow("B", b, Color.parseColor("#3B82F6")) { b = it; refreshPreview(true) }
        sbB = pB.first; valB = pB.second

        hexInput.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) = Unit
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
                if (updatingFromSliders) return
                val raw = s?.toString()?.trim().orEmpty()
                if (raw.matches(Regex("^#?[0-9A-Fa-f]{6}$"))) {
                    val norm = if (raw.startsWith("#")) raw else "#$raw"
                    runCatching {
                        val parsed = Color.parseColor(norm)
                        r = Color.red(parsed)
                        g = Color.green(parsed)
                        b = Color.blue(parsed)
                        sbR.progress = r
                        sbG.progress = g
                        sbB.progress = b
                        refreshPreview(false)
                    }
                }
            }
            override fun afterTextChanged(s: Editable?) = Unit
        })

        val dialogTheme = if (theme.isLight) android.R.style.Theme_DeviceDefault_Light_Dialog_Alert
        else android.R.style.Theme_DeviceDefault_Dialog_Alert

        AlertDialog.Builder(context, dialogTheme)
            .setTitle(title)
            .setView(root)
            .setPositiveButton("Apply") { _, _ -> onPicked(Color.rgb(r, g, b)) }
            .setNegativeButton("Cancel", null)
            .show()
    }
}
