package pt.graveto.calc

import android.view.Gravity
import android.widget.LinearLayout
import android.widget.TextView

/**
 * TravelMode — «Modo viagem» (pedido 07-11) e ação «repetir último valor».
 *
 * MODO VIAGEM: o botão ✈ no topo troca a lista das 5 moedas por APENAS 2 linhas
 * grandes — a moeda do país onde estás e a nossa — para conversões e registos
 * rápidos. A lista normal (5 moedas, ordem, seleção) fica intacta e volta ao
 * desligar. A lista ativa chama-se sempre `selected` (propriedade em MainActivity),
 * por isso gravar despesas, partilhar, trocar moeda, etc. funcionam igual nos dois modos.
 * Toque longo no ✈ abre as definições (escolher a moeda do país e a nossa).
 */

/** Tamanho do valor nas linhas: maior em modo viagem (só 2 linhas, mais espaço). */
internal fun MainActivity.amountSp(): Float = if (travelMode) 44f else 32f

/** Garante o par [país, nossa]: 1.ª moeda não-EUR da lista normal + EUR. */
internal fun MainActivity.ensureTravelPair() {
    if (travelSelected.size == 2) return
    val home = "EUR"
    val dest = normalSelected.firstOrNull { it != home && rateOf(it) != null } ?: "USD"
    travelSelected.clear()
    travelSelected.add(dest)
    travelSelected.add(home)
    travelHomeIdx = 1                       // [país, nossa]; o arrasto das linhas troca-o (CurrencyListComponent)
}

/** Ícone do topo: ✈ (liga/desliga) no Conversor; ⇄ (voltar) nas Taxas. */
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
    // Conversão calculada ANTES de mudar o estado: sem taxa E com valor digitado,
    // aborta TUDO — o número nunca zera nem muda de moeda em silêncio (27-11).
    val target = if (on) travelSelected else normalSelected
    val keep = target.indexOf(oldCode)
    val targetSel = if (keep >= 0) keep
                    else (if (on) travelSel else normalSel).coerceIn(0, (target.size - 1).coerceAtLeast(0))
    val nv = if (keep >= 0) null else conv(v, oldCode, target.getOrNull(targetSel) ?: base)
    if (keep < 0 && nv == null && v != 0.0) { toast(t(R.string.ui_080)); return }
    if (travelMode) travelSel = sel else normalSel = sel      // guarda a seleção do modo que sai
    travelMode = on
    sel = targetSel
    if (keep < 0) {
        retainedValue = nv ?: 0.0                             // o valor converte-se para a nova linha
        expr = if (v == 0.0) "" else AmountEditing.editDisplay(nv ?: 0.0)
    }
    saveState()
    // Perfis (08-11): ligar o ✈ muda sozinho para o perfil «Viagem»; desligar volta ao anterior.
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

/** Definições do modo viagem: ligar/desligar + escolher a moeda do país e a nossa. */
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
        // «país» e «nossa» seguem a IDENTIDADE (travelHomeIdx), não a posição: se arrastares as
        // linhas para trocar a ordem, continuam a ser a moeda certa.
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
 * Deslizar para BAIXO numa moeda (substitui o antigo «Fixar Moeda», que não fazia
 * nada): repõe no ecrã o valor do ÚLTIMO registo guardado, na moeda em que foi
 * guardado — para registar outra vez a mesma coisa (2.º café, 3.ª cerveja) sem
 * voltar a escrever. Depois é só tocar na categoria.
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
