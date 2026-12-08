package pt.graveto.calc

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Typeface
import android.net.Uri
import android.os.Build
import android.provider.Settings
import android.view.Gravity
import android.widget.LinearLayout
import android.widget.TextView

/**
 * OverlayControl - ACTIVITY side of the floating window (OverlayService).
 *
 * "Draw over other apps" PERMISSION (SYSTEM_ALERT_WINDOW): Android does NOT ask for it by itself.
 * Flow (08-11, after the window failed to appear over Facebook/X):
 *  1. When TURNING ON the feature (menu or Settings) without the permission -> dialog explaining why
 *     and opening the right system screen ("Open settings"). "Not now" turns the feature off.
 *  2. On return (onResume) the permission is re-checked SEVERAL TIMES (~1.5 s): some phones
 *     take a while to reflect the "enabled". If still missing -> the dialog returns, this time with
 *     "Try anyway" (some brands lie in canDrawOverlays; the real test is addView).
 *  3. `overlayWanted` (pref) remembers the user wants the window: when the app opens, if it was
 *     on, it starts again (or asks for the permission that went missing).
 * It never starts without a user action within the request's lifetime (Android 14 requirement).
 */
internal fun MainActivity.setOverlayWanted(on: Boolean) {
    prefs.edit().putBoolean("overlayWanted", on).apply()
}

internal fun MainActivity.overlayWanted(): Boolean = prefs.getBoolean("overlayWanted", false)

/** Turns the window on/off (side menu and Settings). */
internal fun MainActivity.toggleOverlay(on: Boolean) {
    if (!on) { setOverlayWanted(false); OverlayService.stop(this); return }
    setOverlayWanted(true)
    if (OverlayService.canDraw(this)) launchOverlayService(true) else askOverlayPermission(false)
}

/** Starts the service. If Android refuses (e.g. foreground restrictions), shows the reason.
 * [goBack]: the user just turned it on -> the main app goes to the background
 * (moveTaskToBack) so the floating window sits over the previous screen (Facebook, X...).
 * On automatic start when the app opens, the app is NOT hidden. */
internal fun MainActivity.launchOverlayService(goBack: Boolean = false) {
    if (Build.VERSION.SDK_INT >= 33 &&
        checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
        requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 77)   // async; the service runs anyway
    }
    try {
        OverlayService.start(this)
        toast(t(R.string.overlay_started), 4000)
        if (goBack) window.decorView.postDelayed({ moveTaskToBack(true) }, 450)
    } catch (e: Exception) {
        toast(t(R.string.overlay_failed) + " (" + e.javaClass.simpleName + ")", 5000)
    }
}

/** Permission dialog. [again] = already returned from settings and still without it. */
internal fun MainActivity.askOverlayPermission(again: Boolean) {
    uiDialog { wrap, dismiss ->
        wrap.addView(TextView(this).apply {
            text = t(R.string.overlay_perm_title); textSize = 18f; setTextColor(UI_TEXT)
            setTypeface(typeface, Typeface.BOLD); gravity = Gravity.CENTER
        }, LinearLayout.LayoutParams(MP, WC))
        wrap.addView(TextView(this).apply {
            text = t(if (again) R.string.overlay_perm_again else R.string.overlay_perm_body)
            textSize = 15f; setTextColor(UI_TEXT_DIM); gravity = Gravity.CENTER
            setPadding(dp(4), dp(10), dp(4), dp(6))
        }, LinearLayout.LayoutParams(MP, WC))
        if (again) wrap.addView(TextView(this).apply {
            text = t(R.string.overlay_perm_try); textSize = 14f; setTextColor(UI_ACCENT)
            setTypeface(typeface, Typeface.BOLD); gravity = Gravity.CENTER
            setPadding(0, dp(8), 0, dp(4))
            setOnClickListener { dismiss(); launchOverlayService(true) }
        }, LinearLayout.LayoutParams(MP, WC))
        val later = uiBtn(t(R.string.overlay_perm_later), UI_NEUTRAL).apply {
            setOnClickListener { dismiss(); setOverlayWanted(false) }
        }
        val open = uiBtn(t(R.string.overlay_perm_open), UI_OK).apply {
            setOnClickListener { dismiss(); openOverlaySettings() }
        }
        wrap.addView(uiBtnRow(later, open), LinearLayout.LayoutParams(MP, WC))
    }
}

/** Opens the system "Draw over other apps" screen already on Graveto Calc (or the general list). */
private fun MainActivity.openOverlaySettings() {
    overlayPending = true
    try {
        startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:$packageName")))
    } catch (e: Exception) {
        try {
            startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION))
        } catch (e2: Exception) {
            overlayPending = false
            toast(t(R.string.overlay_failed), 5000)
        }
    }
}

/** Re-checks the permission (up to 3x, every 0.5 s) before giving up and asking again. */
private fun MainActivity.recheckOverlayPermission(attempt: Int) {
    if (OverlayService.canDraw(this)) { launchOverlayService(true); return }
    if (attempt < 3) {
        window.decorView.postDelayed({ recheckOverlayPermission(attempt + 1) }, 500L)
        return
    }
    askOverlayPermission(true)
}

/** onResume: back from the permission screen? / the window should be on and is not? */
internal fun MainActivity.resumeOverlayIfPending() {
    if (overlayPending) {
        overlayPending = false
        recheckOverlayPermission(0)
    } else if (overlayWanted() && !OverlayService.running && !OverlayService.autoTried) {
        OverlayService.autoTried = true            // 1 attempt per process: no repeats/notices in a loop
        if (OverlayService.canDraw(this)) launchOverlayService() else askOverlayPermission(false)
    }
}

/**
 * "Expand" from the floating window: the main app receives the calculated amount and the currency
 * where it was typed (Intent extras). That currency becomes the selected row holding the amount;
 * if it is not in the active list, the amount converts to the current row. Called in onCreate and onNewIntent.
 */
internal fun MainActivity.applyOverlayHandoff(intent: Intent?) {
    if (intent == null) return
    val raw = intent.getStringExtra(OverlayService.EXTRA_AMOUNT) ?: return
    val code = intent.getStringExtra(OverlayService.EXTRA_CODE) ?: return
    intent.removeExtra(OverlayService.EXTRA_AMOUNT)       // consumed: does not repeat when the activity is recreated
    intent.removeExtra(OverlayService.EXTRA_CODE)
    val v = raw.toDoubleOrNull() ?: return
    if (!onConverter) showTab(true)
    var amount = v
    val idx = selected.indexOf(code)
    if (idx >= 0) {
        sel = idx
    } else {
        val target = selected.getOrNull(sel) ?: base
        amount = conv(v, code, target) ?: v
    }
    retainedValue = null
    awaitingNewInput = false
    savedCursor = -1
    expr = AmountEditing.editDisplay(amount)
    renderConverter()
    saveState()
    toast(t(R.string.overlay_handoff, fmt(v), code))
}
