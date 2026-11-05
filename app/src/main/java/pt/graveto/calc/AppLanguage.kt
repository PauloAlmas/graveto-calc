package pt.graveto.calc

import android.content.Context
import android.content.res.Configuration
import java.util.Locale

internal fun Context.t(id: Int, vararg args: Any): String = getString(id, *args)
internal fun languageContext(base: Context): Context {
    val selectedLanguage = base.getSharedPreferences("graveto", Context.MODE_PRIVATE).getString("language", "system")
    val system = android.content.res.Resources.getSystem().configuration.locales[0].language
    val code = if (selectedLanguage == "pt" || selectedLanguage == "en") selectedLanguage else if (system.startsWith("pt")) "pt" else "en"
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
