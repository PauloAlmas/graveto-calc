package pt.graveto.calc

import android.app.AlertDialog
import android.content.Context
import android.graphics.Color
import android.text.InputType
import android.view.Gravity
import android.view.WindowManager
import android.view.inputmethod.InputMethodManager
import android.widget.LinearLayout
import android.widget.TextView

/**
 * NoteDialog - "Add note" modal (trigger: the bar Pencil icon).
 *
 * UI RULE (Paulo 07-11 15:33): SMALL, CENTERED AlertDialog with a dimmed
 * background, NOT a BottomSheet. Field with a "E.g. Lunch with
 * John..." placeholder and filled buttons: grey "Cancel", green "Save".
 * The note stays in memory (pendingNote) and goes into the NEXT expense save;
 * after saving it is cleared. It is not persisted on its own.
 * Preserved from vc71: on close, the system keyboard is hidden (the main
 * layout never stays squashed) and the "Note saved!" Toast comes out at the TOP
 * 250 ms after closing, for 3.5 s.
 */
internal fun MainActivity.showNoteDialog() {
    val v = currentValue() ?: 0.0
    val code = selected.getOrNull(sel) ?: base
    showRecordNoteDialog(
        title = t(R.string.note_for, fmt(v), code),
        initialNote = pendingNote
    ) { novaNota ->
        pendingNote = novaNota
        if (novaNota.isNotBlank()) toastHandler.postDelayed({ toast(t(R.string.ui_075), 3500) }, 250)
    }
}

/** Generic add/edit note dialog with the amount/title at the top. */
internal fun MainActivity.showRecordNoteDialog(
    title: String,
    initialNote: String,
    onSave: (String) -> Unit
) {
    val wrap = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        setPadding(dp(22), dp(20), dp(22), dp(10))
    }
    wrap.addView(TextView(this).apply {
        text = title
        textSize = 18f; setTextColor(Color.WHITE); setTypeface(typeface, android.graphics.Typeface.BOLD)
        gravity = Gravity.CENTER
        setPadding(0, 0, 0, dp(14))
    })
    val input = uiInput(t(R.string.ui_074)).apply {      // standard field (Ui.kt)
        inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_SENTENCES
        setText(initialNote); setSelection(text.length)
    }
    wrap.addView(input, LinearLayout.LayoutParams(MP, dp(48)))

    val dlg = AlertDialog.Builder(this).setView(wrap).create()

    val cancelBtn = uiBtn(t(R.string.ui_006), UI_NEUTRAL).apply { setOnClickListener { dlg.dismiss() } }
    val saveBtn = uiBtn(t(R.string.ui_007), UI_OK).apply {
        setOnClickListener {
            val nota = input.text.toString().trim()
            dlg.dismiss()
            onSave(nota)
        }
    }
    wrap.addView(uiBtnRow(cancelBtn, saveBtn), LinearLayout.LayoutParams(MP, WC))

    dlg.window?.clearFlags(WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_ALT_FOCUSABLE_IM)
    dlg.window?.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_VISIBLE or WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE)
    input.requestFocus()
    dlg.setOnShowListener {
        dlg.window?.setBackgroundDrawable(uiRounded(UI_DIALOG_BG, 20))
        dlg.window?.setLayout((resources.displayMetrics.widthPixels * 0.88f).toInt(), WindowManager.LayoutParams.WRAP_CONTENT)
        input.postDelayed({
            input.requestFocus()
            val imm = getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager
            imm.showSoftInput(input, 0) // 0 = SHOW_EXPLICIT
        }, 150)
    }
    dlg.setOnDismissListener {
        val imm = getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager
        imm.hideSoftInputFromWindow(input.windowToken, 0)
    }
    dlg.show()
}
