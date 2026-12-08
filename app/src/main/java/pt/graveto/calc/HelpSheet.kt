package pt.graveto.calc

import android.graphics.Typeface
import android.widget.LinearLayout
import android.widget.TextView

/**
 * HelpSheet - the top bar "?": sheet (Ui.kt standard) explaining the app functions.
 * Text 100% in PT/EN strings (help_*); each section = blue title + paragraph.
 */
internal fun MainActivity.showHelpSheet() {
    val sections = listOf(
        R.string.help_s1_t to R.string.help_s1_b,   // recording
        R.string.help_s2_t to R.string.help_s2_b,   // pencil / note
        R.string.help_s3_t to R.string.help_s3_b,   // currencies and gestures
        R.string.help_s4_t to R.string.help_s4_b,   // travel mode
        R.string.help_s5_t to R.string.help_s5_b,   // history
        R.string.help_s6_t to R.string.help_s6_b,   // categories
        R.string.help_s7_t to R.string.help_s7_b,   // rates
        R.string.help_s8_t to R.string.help_s8_b,   // floating window
        R.string.help_s9_t to R.string.help_s9_b    // profiles and subcategories
    )
    dialogSheet(t(R.string.help_title)) { wrap ->
        sections.forEach { (titleRes, bodyRes) ->
            wrap.addView(TextView(this).apply {
                text = t(titleRes); textSize = 15f; setTextColor(UI_ACCENT)
                setTypeface(typeface, Typeface.BOLD)
                setPadding(dp(4), dp(14), dp(4), dp(2))
            }, LinearLayout.LayoutParams(MP, WC))
            wrap.addView(TextView(this).apply {
                text = t(bodyRes); textSize = 14f; setTextColor(UI_TEXT_DIM)
                setLineSpacing(0f, 1.15f)
                setPadding(dp(4), 0, dp(4), dp(2))
            }, LinearLayout.LayoutParams(MP, WC))
        }
    }
}
