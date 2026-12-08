package pt.graveto.calc

import android.content.Context
import android.content.res.Configuration
import java.util.Locale

/** Translated text. WITHOUT arguments it returns the text as-is: getString(id, *args) would ALWAYS
 * run the text through String.format and a stray "%" (e.g. "Tap % to...") crashed the app. */
internal fun Context.t(id: Int, vararg args: Any): String = if (args.isEmpty()) getString(id) else getString(id, *args)
internal fun languageContext(base: Context): Context {
    val selectedLanguage = base.getSharedPreferences("graveto", Context.MODE_PRIVATE).getString("language", "en")
    val system = android.content.res.Resources.getSystem().configuration.locales[0].language
    val code = if (selectedLanguage == "pt" || selectedLanguage == "en") selectedLanguage else if (selectedLanguage == "system" && system.startsWith("pt")) "pt" else "en"
    val config = Configuration(base.resources.configuration)
    config.setLocale(Locale(code))
    return base.createConfigurationContext(config)
}
internal fun android.view.View.addTapRipple() {
    val mask = android.graphics.drawable.GradientDrawable().apply {
        shape = android.graphics.drawable.GradientDrawable.RECTANGLE
        cornerRadius = 16 * resources.displayMetrics.density
        setColor(android.graphics.Color.WHITE)
    }
    foreground = android.graphics.drawable.RippleDrawable(
        android.content.res.ColorStateList.valueOf(0x5534C759), null, mask)
}
