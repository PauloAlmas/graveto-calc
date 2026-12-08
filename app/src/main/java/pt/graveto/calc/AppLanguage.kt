package pt.graveto.calc

import android.content.Context
import android.content.res.Configuration
import java.util.Locale

/** Texto traduzido. SEM argumentos devolve o texto tal e qual: getString(id, *args) passaria SEMPRE o
 * texto por String.format e um «%» solto (ex.: «Toca em % para…») fazia a app fechar com erro. */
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
