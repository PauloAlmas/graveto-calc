package pt.graveto.calc

import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.animation.DecelerateInterpolator
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView

/**
 * Ui - the SINGLE visual system of the windows (uniformization requested on 07-11).
 *
 * RULE (keeps Paulo's 07-11 15:33 one):
 *  - Lists and forms      -> BOTTOM SHEET (uiSheetShell + uiSheetPresent).
 *  - Confirmations and short notices (About, Note, Delete...) -> SMALL CENTERED DIALOG
 *    (uiDialog / uiConfirm).
 * Same colours, same corners, same buttons and same handle everywhere. All drawn
 * in code (zero images).
 */

internal const val UI_SHEET_BG = 0xFF1C1C20.toInt()
internal const val UI_DIALOG_BG = 0xFF26262B.toInt()
internal const val UI_SURFACE = 0xFF2A2A31.toInt()
internal const val UI_SURFACE_HI = 0xFF35353D.toInt()
internal const val UI_DIVIDER = 0x22FFFFFF
internal const val UI_TEXT = 0xFFFFFFFF.toInt()
internal const val UI_TEXT_DIM = 0xB3FFFFFF.toInt()
internal const val UI_TEXT_FAINT = 0x80FFFFFF.toInt()
internal const val UI_ACCENT = 0xFF3F93E3.toInt()
internal const val UI_OK = 0xFF34C759.toInt()
internal const val UI_DANGER = 0xFFFF3B30.toInt()
internal const val UI_NEUTRAL = 0xFF3C3C44.toInt()

/** Rounded background of a single colour. */
internal fun MainActivity.uiRounded(color: Int, radiusDp: Int): GradientDrawable =
    GradientDrawable().apply { setColor(color); cornerRadius = dp(radiusDp).toFloat() }

/** Standard pill button (46dp). Colours: UI_OK (primary), UI_NEUTRAL (cancel), UI_DANGER. */
internal fun MainActivity.uiBtn(label: String, color: Int): TextView = TextView(this).apply {
    text = label; textSize = 15f; setTextColor(Color.WHITE); gravity = Gravity.CENTER
    setTypeface(typeface, Typeface.BOLD)
    background = uiRounded(color, 23)
    addTapRipple()
}

/** Row of two equal buttons [left][right]. The 2nd child is ALWAYS the primary button. */
internal fun MainActivity.uiBtnRow(left: View, right: View): LinearLayout = LinearLayout(this).apply {
    orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER
    setPadding(0, dp(12), 0, dp(12))
    addView(left, LinearLayout.LayoutParams(0, dp(46), 1f).apply { setMargins(0, 0, dp(6), 0) })
    addView(right, LinearLayout.LayoutParams(0, dp(46), 1f).apply { setMargins(dp(6), 0, 0, 0) })
}

/** Standard text field (soft background, 12dp corners). Suggested height: 48dp. */
internal fun MainActivity.uiInput(hintText: String): EditText = EditText(this).apply {
    hint = hintText; setHintTextColor(UI_TEXT_FAINT); setTextColor(UI_TEXT); textSize = 15f
    background = GradientDrawable().apply {
        setColor(UI_SURFACE); cornerRadius = dp(12).toFloat(); setStroke(dp(1), 0x555AA9FF)
    }
    setPadding(dp(14), 0, dp(14), 0)
    setSingleLine()
}

/** Thin divider line. */
internal fun MainActivity.uiDivider(): View = View(this).apply { setBackgroundColor(UI_DIVIDER) }

/** Small section title (e.g. "Favourites"). */
internal fun MainActivity.uiSection(text: String): TextView = TextView(this).apply {
    this.text = text; textSize = 13f; setTextColor(UI_TEXT_FAINT)
    setTypeface(typeface, Typeface.BOLD)
    setPadding(dp(4), dp(14), 0, dp(6))
}

/** Standard list row: text + optional detail + ">" arrow. Tap with ripple. */
internal fun MainActivity.uiRow(label: String, detail: String?, onTap: () -> Unit): LinearLayout =
    LinearLayout(this).apply {
        orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
        setPadding(dp(4), 0, dp(4), 0)
        minimumHeight = dp(52)
        addTapRipple()
        addView(TextView(this@uiRow).apply {
            text = label; textSize = 16f; setTextColor(UI_TEXT)
        }, LinearLayout.LayoutParams(0, WC, 1f))
        if (detail != null) addView(TextView(this@uiRow).apply {
            text = detail; textSize = 14f; setTextColor(UI_TEXT_DIM); setPadding(dp(8), 0, 0, 0)
        }, LinearLayout.LayoutParams(WC, WC))
        addView(TextView(this@uiRow).apply {
            text = "›"; textSize = 22f; setTextColor(UI_TEXT_FAINT); setPadding(dp(12), 0, dp(2), 0)
        }, LinearLayout.LayoutParams(WC, WC))
        setOnClickListener { onTap() }
    }

/** Row with a switch (Settings). */
internal fun MainActivity.uiSwitchRow(label: String, checked: Boolean, onChange: (Boolean) -> Unit): LinearLayout =
    LinearLayout(this).apply {
        orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
        setPadding(dp(4), 0, dp(4), 0)
        minimumHeight = dp(52)
        addView(TextView(this@uiSwitchRow).apply {
            text = label; textSize = 16f; setTextColor(UI_TEXT)
        }, LinearLayout.LayoutParams(0, WC, 1f))
        val sw = android.widget.Switch(this@uiSwitchRow).apply {
            isChecked = checked
            setOnCheckedChangeListener { _, value -> onChange(value) }
        }
        addView(sw, LinearLayout.LayoutParams(WC, WC))
        setOnClickListener { sw.toggle() }
    }

// ------------------------------------------------------------------ bottom sheet

/** Panel + dimmed background of a sheet. NOT on screen yet. */
internal class UiSheet(val panel: LinearLayout, val dim: View)

/** Sheet height in px: fraction of the content area (minimum 260dp). */
internal fun MainActivity.uiSheetHeight(fraction: Float): Int =
    (contentBox.height * fraction).toInt().coerceAtLeast(dp(260))

/**
 * Creates the sheet: background, 20dp top corners, handle and (optional) centered title.
 * [closer] closes the sheet (tap on the dimmed background or drag the handle down).
 */
internal fun MainActivity.uiSheetShell(title: String?, closer: () -> Unit): UiSheet {
    val dim = View(this).apply {
        setBackgroundColor(0x66000000); alpha = 0f
        setOnClickListener { closer() }
    }
    val panel = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        background = GradientDrawable().apply {
            setColor(UI_SHEET_BG)
            val r = dp(20).toFloat()
            cornerRadii = floatArrayOf(r, r, r, r, 0f, 0f, 0f, 0f)
        }
        elevation = dp(8).toFloat()
    }
    val head = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER_HORIZONTAL }
    head.addView(View(this).apply { background = uiRounded(0x55FFFFFF, 2) },
        LinearLayout.LayoutParams(dp(36), dp(4)).apply { topMargin = dp(8); bottomMargin = if (title == null) dp(4) else 0 })
    if (title != null) head.addView(TextView(this).apply {
        text = title; textSize = 17f; setTextColor(UI_TEXT)
        setTypeface(typeface, Typeface.BOLD); gravity = Gravity.CENTER
        setPadding(dp(16), dp(10), dp(16), dp(10))
    }, LinearLayout.LayoutParams(MP, WC))
    panel.addView(head, LinearLayout.LayoutParams(MP, WC))
    uiAttachDrag(head, panel, closer)
    return UiSheet(panel, dim)
}

/** Dragging the handle down closes the sheet (> 25% of the height); otherwise it springs back. */
internal fun MainActivity.uiAttachDrag(handle: View, panel: View, onClose: () -> Unit) {
    var startY = 0f
    handle.setOnTouchListener { _, ev ->
        when (ev.actionMasked) {
            MotionEvent.ACTION_DOWN -> { startY = ev.rawY; true }
            MotionEvent.ACTION_MOVE -> { panel.translationY = (ev.rawY - startY).coerceAtLeast(0f); true }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                val dy = (ev.rawY - startY).coerceAtLeast(0f)
                if (ev.actionMasked == MotionEvent.ACTION_UP && dy > panel.height * 0.25f) onClose()
                else panel.animate().translationY(0f).setDuration(160).start()
                true
            }
            else -> true
        }
    }
}

/**
 * Places the sheet on screen with the standard animation. [heightPx] can be WC (content
 * height). Normal sheet -> registered in `sheet`/`scrim` (closeSheet closes it);
 * [asEditor] -> registered in `editorSheet`/`editorScrim` (the category editor).
 * [trackIme] makes the sheet rise/expand above the keyboard (forms with text).
 */
internal fun MainActivity.uiSheetPresent(s: UiSheet, heightPx: Int, trackIme: Boolean, asEditor: Boolean = false) {
    contentBox.addView(s.dim, FrameLayout.LayoutParams(MP, MP))
    val lp = FrameLayout.LayoutParams(MP, heightPx, Gravity.BOTTOM)
    contentBox.addView(s.panel, lp)
    if (asEditor) { editorSheet = s.panel; editorScrim = s.dim } else { sheet = s.panel; scrim = s.dim }
    val start = if (heightPx > 0) heightPx else dp(380)
    s.panel.translationY = start.toFloat()
    s.panel.animate().translationY(0f).setDuration(240).setInterpolator(DecelerateInterpolator()).start()
    s.dim.animate().alpha(1f).setDuration(200).start()
    if (trackIme && heightPx > 0) {
        trackImeAboveKeyboard(s.panel, contentBox, lp, heightPx) {
            if (asEditor) editorSheet === s.panel else sheet === s.panel
        }
    }
}

// ------------------------------------------------------------------ centered dialog

/**
 * SMALL CENTERED dialog (dimmed background), 88% of the width. [build] receives the
 * container and the close function. Used by About, Note and confirmations.
 */
internal fun MainActivity.uiDialog(build: (LinearLayout, () -> Unit) -> Unit): android.app.AlertDialog {
    val wrap = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        setPadding(dp(22), dp(20), dp(22), dp(10))
    }
    val dlg = android.app.AlertDialog.Builder(this).setView(wrap).create()
    build(wrap) { dlg.dismiss() }
    dlg.setOnShowListener {
        dlg.window?.setBackgroundDrawable(uiRounded(UI_DIALOG_BG, 20))
        dlg.window?.setLayout((resources.displayMetrics.widthPixels * 0.88f).toInt(),
            android.view.WindowManager.LayoutParams.WRAP_CONTENT)
    }
    dlg.show()
    return dlg
}

/** Standard confirmation: title, message, [Cancel] [confirm]. */
internal fun MainActivity.uiConfirm(
    title: String, message: String, confirmLabel: String, danger: Boolean, onConfirm: () -> Unit
) {
    uiDialog { wrap, dismiss ->
        wrap.addView(TextView(this).apply {
            text = title; textSize = 18f; setTextColor(UI_TEXT)
            setTypeface(typeface, Typeface.BOLD); gravity = Gravity.CENTER
        }, LinearLayout.LayoutParams(MP, WC))
        wrap.addView(TextView(this).apply {
            text = message; textSize = 15f; setTextColor(UI_TEXT_DIM); gravity = Gravity.CENTER
            setPadding(dp(4), dp(10), dp(4), dp(6))
        }, LinearLayout.LayoutParams(MP, WC))
        val cancel = uiBtn(t(R.string.ui_006), UI_NEUTRAL).apply { setOnClickListener { dismiss() } }
        val ok = uiBtn(confirmLabel, if (danger) UI_DANGER else UI_OK).apply {
            setOnClickListener { dismiss(); onConfirm() }
        }
        wrap.addView(uiBtnRow(cancel, ok), LinearLayout.LayoutParams(MP, WC))
    }
}
