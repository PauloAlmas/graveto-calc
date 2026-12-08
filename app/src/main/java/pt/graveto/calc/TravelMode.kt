package pt.graveto.calc

import android.view.Gravity
import android.widget.LinearLayout
import android.widget.TextView

/**
 * TravelMode - "Travel mode" (07-11 request) and the "repeat last amount" action.
 *
 * TRAVEL MODE: the plane button at the top swaps the 5-currency list for ONLY 2 large
 * rows - the currency of the country you are in and the home one - for quick conversions
 * and records. The normal list (5 currencies, order, selection) stays intact and comes back
 * when turned off. The active list is always called `selected` (property in MainActivity),
 * so saving expenses, sharing, swapping currency, etc. work the same in both modes.
 * Long-press on the plane opens the settings (choose the country currency and the home one).
 */

/** Amount size on the rows: larger in travel mode (only 2 rows, more room). */
internal fun MainActivity.amountSp(): Float = if (travelMode) 44f else 32f

/** Ensures the [country, home] pair: 1st non-EUR currency of the normal list + EUR. */
internal fun MainActivity.ensureTravelPair() {
    if (travelSelected.size == 2) return
    val home = "EUR"
    val dest = normalSelected.firstOrNull { it != home && rateOf(it) != null } ?: "USD"
    travelSelected.clear()
    travelSelected.add(dest)
    travelSelected.add(home)
    travelHomeIdx = 1                       // [country, home]; dragging the rows swaps it (CurrencyListComponent)
}

/** Top icon: plane (on/off) in the Converter; swap (back) in Rates. */
internal fun MainActivity.refreshTravelIcon() {
    tabConv.kind = if (onConverter) TopIcon.Kind.PLANE else TopIcon.Kind.SWAP
    tabConv.active = onConverter && travelMode
    tabConv.contentDescription = if (onConverter) t(R.string.travel_mode) else t(R.string.ui_032)
}

internal fun MainActivity.toggleTravelMode() { setTravelMode(!travelMode) }

internal fun MainActivity.setTravelMode(on: Boolean) {
    if (on == travelMode) return
    if (on) ensureTravelPair()
    val oldCode = selected.getOrNull(sel) ?: base
    val v = currentValue() ?: 0.0
    // Conversion computed BEFORE changing state: no rate AND an amount typed,
    // aborts EVERYTHING - the number never zeroes nor changes currency in silence (27-11).
    val target = if (on) travelSelected else normalSelected
    val keep = target.indexOf(oldCode)
    val targetSel = if (keep >= 0) keep
                    else (if (on) travelSel else normalSel).coerceIn(0, (target.size - 1).coerceAtLeast(0))
    val nv = if (keep >= 0) null else conv(v, oldCode, target.getOrNull(targetSel) ?: base)
    if (keep < 0 && nv == null && v != 0.0) { toast(t(R.string.ui_080)); return }
    if (travelMode) travelSel = sel else normalSel = sel      // stores the selection of the mode being left
    travelMode = on
    sel = targetSel
    if (keep < 0) {
        retainedValue = nv ?: 0.0                             // the amount converts to the new row
        expr = if (v == 0.0) "" else AmountEditing.editDisplay(nv ?: 0.0)
    }
    saveState()
    // Profiles (08-11): turning the plane on switches by itself to the "Viagem" profile; turning off goes back.
    if (on) {
        prefs.edit().putLong("profileBeforeTravel", activeProfileId(this)).apply()
        switchProfile(PROFILE_TRAVEL_ID)
    } else {
        switchProfile(prefs.getLong("profileBeforeTravel", PROFILE_DEFAULT_ID))
    }
    renderConverter()
    refreshTravelIcon()
    toast(if (on) t(R.string.travel_on, selected[0], selected[1]) else t(R.string.travel_off))
}

/** Travel mode settings: on/off + choosing the country currency and the home one. */
internal fun MainActivity.travelSettingsSheet() {
    ensureTravelPair()
    dialogSheet(t(R.string.travel_mode)) { wrap ->
        wrap.addView(TextView(this).apply {
            text = t(R.string.travel_hint); textSize = 13f; setTextColor(UI_TEXT_DIM)
            gravity = Gravity.CENTER; setPadding(dp(4), 0, dp(4), dp(10))
        }, LinearLayout.LayoutParams(MP, WC))
        wrap.addView(uiSwitchRow(t(R.string.travel_mode), travelMode) { on -> setTravelMode(on) },
            LinearLayout.LayoutParams(MP, WC))
        wrap.addView(uiDivider(), LinearLayout.LayoutParams(MP, 1))
        // "country" and "home" follow IDENTITY (travelHomeIdx), not position: if you drag the
        // rows to swap the order, they remain the right currency.
        val countryIdx = 1 - travelHomeIdx
        wrap.addView(uiRow(t(R.string.travel_country), flag(travelSelected[countryIdx]) + " " + travelSelected[countryIdx]) {
            chooseTravelSlot(countryIdx)
        }, LinearLayout.LayoutParams(MP, WC))
        wrap.addView(uiDivider(), LinearLayout.LayoutParams(MP, 1))
        wrap.addView(uiRow(t(R.string.travel_home), flag(travelSelected[travelHomeIdx]) + " " + travelSelected[travelHomeIdx]) {
            chooseTravelSlot(travelHomeIdx)
        }, LinearLayout.LayoutParams(MP, WC))
    }
}

private fun MainActivity.chooseTravelSlot(slot: Int) {
    closeSheet()
    val title = t(if (slot == travelHomeIdx) R.string.travel_home else R.string.travel_country)
    pick(title) { code ->
        ensureTravelPair()
        travelSelected[slot] = code
        saveState()
        if (travelMode) renderConverter()
        toast(t(R.string.currency_changed, code))
    }
}

/**
 * Swiping DOWN on a currency (replaces the old "Pin Currency", which did
 * nothing): puts back on screen the amount of the LAST saved record, in the currency it was
 * saved in - to record the same thing again (2nd coffee, 3rd beer) without
 * typing it again. Then just tap the category.
 */
internal fun MainActivity.repeatLastExpense() {
    val last = listExpenses(this).firstOrNull()
    if (last == null) { toast(t(R.string.repeat_none)); return }
    val idx = selected.indexOf(last.moeda)
    if (idx < 0) { toast(t(R.string.repeat_currency_missing, last.moeda)); return }
    sel = idx
    retainedValue = null
    awaitingNewInput = false
    savedCursor = -1
    expr = AmountEditing.editDisplay(last.valor)
    renderConverter()
    saveState()
    toast(t(R.string.repeat_done, fmt(last.valor), last.moeda))
}
