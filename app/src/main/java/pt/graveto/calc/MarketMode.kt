package pt.graveto.calc

import android.content.Context
import android.content.Intent
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.speech.tts.TextToSpeech
import android.text.SpannableString
import android.text.Spanned
import android.text.style.RelativeSizeSpan
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import java.util.Locale
import kotlin.math.abs
import kotlin.math.min

/**
 * MarketMode — «Modo Mercado» (balcão de mercados/viagens) + «Frases do Mercado».
 *
 * MODO MERCADO: ecrã por cima de tudo (como o Modo Viagem, vive em navFrame) que o VENDEDOR usa:
 *  - cartão branco com a frase na língua da moeda ativa + significado em português (deslizar ou tocar
 *    muda de frase; lápis abre o gestor; altifalante só aparece se o telemóvel tiver voz TTS para o idioma);
 *  - valor gigante com o código da moeda e, em baixo, a conversão para a moeda base;
 *  - teclado simples: 0-9, 000, C e ⌫ (sem operadores, só inteiros).
 *  Cadeado: bloqueia a saída (X e «voltar») contra toques acidentais. Ao sair com valor > 0 o valor
 *  passa para o visor da calculadora principal (mesma moeda), pronto para registar a despesa.
 *
 * FRASES DO MERCADO: lista por idioma com adicionar / editar / apagar; guardadas em SharedPreferences
 * (MarketPhrases.kt) e incluídas no backup JSON. Tradução: Intent para a app Google Tradutor (sem SDKs).
 * Tudo desenhado em código (zero recursos de imagem), 100 % offline.
 */

/** Estado de uma sessão do Modo Mercado (vive enquanto o ecrã está aberto). */
internal class MarketSession(val code: String, val langKey: String) {
    var digits = ""
    var phraseIdx = 0
    var locked = false
    var phrases: List<MarketPhrase> = emptyList()
    var phraseView: TextView? = null
    var meaningView: TextView? = null
    var indexView: TextView? = null
    var amountView: TextView? = null
    var convView: TextView? = null
    var speaker: View? = null
    var lockIcon: MarketIcon? = null
}

private const val MARKET_BG = 0xFF15171C.toInt()
private const val MARKET_BAR = 0xFF1B4F9E.toInt()
private const val MARKET_KEY = 0xFF3C3C3C.toInt()
private const val MARKET_KEY_LIGHT = 0xFF7C7C7C.toInt()
private const val MARKET_RED = 0xFFE53935.toInt()
private const val MARKET_MAX_DIGITS = 12

// ------------------------------------------------------------------ abrir / fechar

internal fun MainActivity.openMarketMode() {
    if (market != null) return
    val code = selected.getOrNull(sel) ?: base
    val s = MarketSession(code, MarketPhrases.langKeyForCurrency(code))
    s.phrases = MarketPhrases.load(prefs, s.langKey)
    market = s
    ensureMarketTts()
    window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)

    val root = FrameLayout(this).apply { setBackgroundColor(MARKET_BG); isClickable = true }
    val col = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
    root.addView(col, FrameLayout.LayoutParams(MP, MP))

    // cabeçalho azul com cantos de baixo redondos
    val head = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        background = GradientDrawable().apply {
            setColor(MARKET_BAR); val r = dp(24).toFloat(); cornerRadii = floatArrayOf(0f, 0f, 0f, 0f, r, r, r, r)
        }
    }
    val bar = FrameLayout(this)
    val lock = MarketIcon(this, MarketIcon.Kind.LOCK_OPEN).apply {
        tint = 0x99FFFFFF.toInt()
        contentDescription = "Lock"
        setOnClickListener { marketToggleLock() }
    }
    s.lockIcon = lock
    bar.addView(lock, FrameLayout.LayoutParams(dp(52), dp(52), Gravity.START or Gravity.CENTER_VERTICAL).apply { marginStart = dp(6) })
    bar.addView(TextView(this).apply {
        text = t(R.string.market_title); textSize = 20f; setTextColor(Color.WHITE)
        setTypeface(typeface, Typeface.BOLD); gravity = Gravity.CENTER; setSingleLine()
    }, FrameLayout.LayoutParams(MP, MP).apply { setMargins(dp(64), 0, dp(64), 0) })
    val close = MarketIcon(this, MarketIcon.Kind.CLOSE).apply {
        contentDescription = "Close"
        setOnClickListener { marketBack() }
    }
    bar.addView(close, FrameLayout.LayoutParams(dp(52), dp(52), Gravity.END or Gravity.CENTER_VERTICAL).apply { marginEnd = dp(6) })
    head.addView(bar, LinearLayout.LayoutParams(MP, dp(56)))
    head.addView(View(this), LinearLayout.LayoutParams(MP, dp(44)))      // espaço onde o cartão sobe
    col.addView(head, LinearLayout.LayoutParams(MP, WC))

    // cartão branco da frase
    val card = FrameLayout(this).apply {
        background = GradientDrawable().apply { setColor(Color.WHITE); cornerRadius = dp(16).toFloat() }
        elevation = dp(4).toFloat()
        setPadding(dp(20), dp(14), dp(16), dp(14))
        minimumHeight = dp(150)
    }
    val texts = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
    s.phraseView = TextView(this).apply {
        setTextColor(Color.BLACK); setTypeface(typeface, Typeface.BOLD); maxLines = 3
        setPadding(0, 0, dp(64), 0)
    }
    s.meaningView = TextView(this).apply {
        setTextColor(0xFF757575.toInt()); textSize = 20f; setPadding(0, dp(6), dp(64), dp(24))
    }
    texts.addView(s.phraseView, LinearLayout.LayoutParams(MP, WC))
    texts.addView(s.meaningView, LinearLayout.LayoutParams(MP, WC))
    card.addView(texts, FrameLayout.LayoutParams(MP, WC))
    val speaker = MarketIcon(this, MarketIcon.Kind.SPEAKER).apply {
        background = GradientDrawable().apply { setColor(0xFF757575.toInt()); shape = GradientDrawable.OVAL }
        visibility = View.GONE
        contentDescription = "Speak"
        setOnClickListener { marketSpeak() }
    }
    s.speaker = speaker
    card.addView(speaker, FrameLayout.LayoutParams(dp(56), dp(56), Gravity.END or Gravity.TOP))
    s.indexView = TextView(this).apply { setTextColor(0xFF9E9E9E.toInt()); textSize = 13f }
    card.addView(s.indexView, FrameLayout.LayoutParams(WC, WC, Gravity.END or Gravity.BOTTOM).apply { marginEnd = dp(44); bottomMargin = dp(8) })
    val pencil = MarketIcon(this, MarketIcon.Kind.PENCIL).apply {
        tint = 0xFF616161.toInt()
        contentDescription = "Edit phrases"
        setOnClickListener {
            if (s.locked) toast(t(R.string.market_locked_hint)) else openPhrasesManager(s.langKey)
        }
    }
    card.addView(pencil, FrameLayout.LayoutParams(dp(40), dp(40), Gravity.END or Gravity.BOTTOM))
    // deslizar na horizontal ou tocar: troca de frase
    var downX = 0f; var downY = 0f
    card.setOnTouchListener { _, ev ->
        when (ev.actionMasked) {
            MotionEvent.ACTION_DOWN -> { downX = ev.x; downY = ev.y; true }
            MotionEvent.ACTION_UP -> {
                val dx = ev.x - downX; val dy = ev.y - downY
                if (abs(dx) > dp(48) && abs(dx) > abs(dy)) marketStep(if (dx < 0) 1 else -1)
                else if (abs(dx) < dp(12) && abs(dy) < dp(12)) marketStep(1)
                true
            }
            else -> true
        }
    }
    col.addView(card, LinearLayout.LayoutParams(MP, WC).apply { setMargins(dp(12), -dp(36), dp(12), 0) })

    // valor + conversão
    val disp = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER_VERTICAL }
    s.amountView = TextView(this).apply {
        setTextColor(Color.WHITE); gravity = Gravity.END; setSingleLine()
        setPadding(dp(16), 0, dp(20), 0)
    }
    s.convView = TextView(this).apply {
        setTextColor(0xFF9A9A9A.toInt()); textSize = 17f; gravity = Gravity.END
        setPadding(dp(16), dp(2), dp(22), 0)
    }
    disp.addView(s.amountView, LinearLayout.LayoutParams(MP, WC))
    disp.addView(s.convView, LinearLayout.LayoutParams(MP, WC))
    col.addView(disp, LinearLayout.LayoutParams(MP, 0, 1f))

    // teclado
    col.addView(buildMarketKeypad(s), LinearLayout.LayoutParams(MP, 0, 2.3f).apply { setMargins(dp(10), 0, dp(10), dp(10)) })

    navFrame.addView(root, FrameLayout.LayoutParams(MP, MP))
    marketView = root
    marketRefreshCard()
    marketRefreshDisplay()
}

private fun MainActivity.buildMarketKeypad(s: MarketSession): LinearLayout {
    val pad = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
    val rows = listOf(listOf("1", "2", "3"), listOf("4", "5", "6"), listOf("7", "8", "9"), listOf("000", "0", "C", "⌫"))
    for (r in rows) {
        val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        for (k in r) {
            val color = when (k) { "C" -> MARKET_RED; "000", "⌫" -> MARKET_KEY_LIGHT; else -> MARKET_KEY }
            val key = TextView(this).apply {
                text = k; textSize = 36f; setTextColor(Color.WHITE); gravity = Gravity.CENTER
                background = GradientDrawable().apply { setColor(color); cornerRadius = dp(26).toFloat() }
                contentDescription = when (k) { "⌫" -> "Backspace"; "C" -> "Clear"; else -> k }
                addTapRipple()
                setOnClickListener {
                    if (haptic) it.performHapticFeedback(android.view.HapticFeedbackConstants.KEYBOARD_TAP)
                    marketKey(k)
                }
            }
            row.addView(key, LinearLayout.LayoutParams(0, MP, 1f).apply { setMargins(dp(4), dp(4), dp(4), dp(4)) })
        }
        pad.addView(row, LinearLayout.LayoutParams(MP, 0, 1f))
    }
    return pad
}

internal fun MarketSession.applyKey(k: String): Boolean {
    when (k) {
        "C" -> digits = ""
        "⌫" -> digits = digits.dropLast(1)
        else -> {
            if (digits.isEmpty() && k.all { it == '0' }) return true       // sem zeros à esquerda
            if (digits.length + k.length > MARKET_MAX_DIGITS) return false
            digits += k
        }
    }
    return true
}

private fun MainActivity.marketKey(k: String) {
    val s = market ?: return
    if (!s.applyKey(k)) toast(t(R.string.market_limit))
    marketRefreshDisplay()
}

/** 50000 → «50.000» (agrupamento por milhares com ponto, como no mockup). */
internal fun marketGroup(digits: String): String =
    (if (digits.isEmpty()) "0" else digits).reversed().chunked(3).joinToString(".").reversed()

private fun MainActivity.marketRefreshDisplay() {
    val s = market ?: return
    val n = s.digits.length
    val size = when { n <= 8 -> 64f; n <= 10 -> 52f; else -> 42f }
    val num = marketGroup(s.digits)
    val sp = SpannableString("$num ${s.code}")
    sp.setSpan(RelativeSizeSpan(0.42f), num.length, sp.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
    s.amountView?.apply { textSize = size; text = sp }
    val v = s.digits.toDoubleOrNull() ?: 0.0
    s.convView?.apply {
        if (s.code == base) { text = ""; return@apply }
        val c = conv(v, s.code, base)
        text = "≈ " + (if (c == null || !c.isFinite()) t(R.string.ui_080) else fmt(c)) + " " + base
    }
}

private fun MainActivity.marketStep(delta: Int) {
    val s = market ?: return
    if (s.phrases.size < 2) return
    s.phraseIdx = (s.phraseIdx + delta + s.phrases.size) % s.phrases.size
    marketRefreshCard()
}

/** Recarrega as frases (podem ter mudado no gestor) e redesenha o cartão. */
internal fun MainActivity.marketRefreshCard() {
    val s = market ?: return
    s.phrases = MarketPhrases.load(prefs, s.langKey)
    if (s.phraseIdx >= s.phrases.size) s.phraseIdx = 0
    val p = s.phrases.getOrNull(s.phraseIdx)
    val txt = p?.local ?: t(R.string.phrases_empty)
    s.phraseView?.apply {
        text = txt
        textSize = when { txt.length <= 14 -> 44f; txt.length <= 28 -> 34f; else -> 26f }
    }
    s.meaningView?.text = p?.meaning ?: ""
    s.indexView?.text = if (s.phrases.size > 1) "${s.phraseIdx + 1}/${s.phrases.size}" else ""
    marketRefreshSpeaker()
}

private fun MainActivity.marketToggleLock() {
    val s = market ?: return
    s.locked = !s.locked
    s.lockIcon?.apply { kind = if (s.locked) MarketIcon.Kind.LOCK else MarketIcon.Kind.LOCK_OPEN; tint = if (s.locked) Color.WHITE else 0x99FFFFFF.toInt() }
    toast(t(if (s.locked) R.string.market_lock_on else R.string.market_lock_off))
}

/** «X» e «voltar»: sair (se não estiver bloqueado). */
internal fun MainActivity.marketBack() {
    val s = market ?: return
    if (s.locked) { toast(t(R.string.market_locked_hint)); return }
    closeMarketMode()
}

internal fun MainActivity.closeMarketMode() {
    val s = market ?: return
    val v = s.digits.toDoubleOrNull() ?: 0.0
    marketView?.let { navFrame.removeView(it) }
    marketView = null
    market = null
    window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
    shutdownMarketTts()
    if (v > 0.0) {
        // o valor segue para o visor da calculadora (mesma moeda, que continua selecionada)
        val idx = selected.indexOf(s.code)
        if (idx >= 0) sel = idx
        retainedValue = v
        expr = AmountEditing.editDisplay(v)
    }
    renderConverter()
}

// ------------------------------------------------------------------ voz (TextToSpeech do sistema)

private fun MainActivity.ensureMarketTts() {
    if (marketTts != null) return
    try {
        marketTts = TextToSpeech(this) { status ->
            marketTtsReady = status == TextToSpeech.SUCCESS
            runOnUiThread { marketRefreshSpeaker() }
        }
    } catch (e: Exception) { marketTts = null; marketTtsReady = false }
}

internal fun MainActivity.shutdownMarketTts() {
    try { marketTts?.stop(); marketTts?.shutdown() } catch (e: Exception) { }
    marketTts = null; marketTtsReady = false
}

private fun MainActivity.marketVoiceAvailable(langKey: String): Boolean {
    val tts = marketTts ?: return false
    if (!marketTtsReady) return false
    return try {
        tts.isLanguageAvailable(Locale.forLanguageTag(MarketPhrases.lang(langKey).localeTag)) >= TextToSpeech.LANG_AVAILABLE
    } catch (e: Exception) { false }
}

private fun MainActivity.marketRefreshSpeaker() {
    val s = market ?: return
    val has = s.phrases.isNotEmpty() && marketVoiceAvailable(s.langKey)
    s.speaker?.visibility = if (has) View.VISIBLE else View.GONE
}

private fun MainActivity.marketSpeak() {
    val s = market ?: return
    val p = s.phrases.getOrNull(s.phraseIdx) ?: return
    val tts = marketTts ?: return
    try {
        tts.setLanguage(Locale.forLanguageTag(MarketPhrases.lang(s.langKey).localeTag))
        tts.speak(p.local, TextToSpeech.QUEUE_FLUSH, null, "market")
    } catch (e: Exception) { }
}

// ------------------------------------------------------------------ Frases do Mercado (gestor)

internal fun MainActivity.openPhrasesManager(initialLang: String? = null) {
    if (phrasesView != null) return
    var langKey = initialLang ?: MarketPhrases.langKeyForCurrency(selected.getOrNull(sel) ?: base)
    val root = FrameLayout(this).apply { setBackgroundColor(MARKET_BG); isClickable = true }
    val col = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(12), dp(8), dp(12), dp(8)) }
    root.addView(col, FrameLayout.LayoutParams(MP, MP))

    val top = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
    top.addView(MarketIcon(this, MarketIcon.Kind.BACK).apply {
        contentDescription = "Back"; setOnClickListener { closePhrasesManager() }
    }, LinearLayout.LayoutParams(dp(48), dp(48)))
    top.addView(TextView(this).apply {
        text = t(R.string.phrases_title); textSize = 26f; setTextColor(Color.WHITE); setTypeface(typeface, Typeface.BOLD)
    }, LinearLayout.LayoutParams(WC, WC).apply { marginStart = dp(4) })
    col.addView(top, LinearLayout.LayoutParams(MP, WC))

    val langRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL; setPadding(dp(4), dp(6), 0, dp(8)) }
    langRow.addView(TextView(this).apply { text = t(R.string.phrases_language); textSize = 16f; setTextColor(UI_TEXT_DIM) })
    val langBox = TextView(this).apply {
        textSize = 16f; setTextColor(Color.WHITE); setPadding(dp(14), dp(10), dp(14), dp(10))
        background = GradientDrawable().apply { setColor(Color.TRANSPARENT); cornerRadius = dp(8).toFloat(); setStroke(dp(1), 0x66FFFFFF) }
        addTapRipple()
    }
    langRow.addView(langBox, LinearLayout.LayoutParams(WC, WC).apply { marginStart = dp(8) })
    col.addView(langRow, LinearLayout.LayoutParams(MP, WC))

    val list = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
    val scroll = ScrollView(this).apply { addView(list, FrameLayout.LayoutParams(MP, WC)) }
    col.addView(scroll, LinearLayout.LayoutParams(MP, 0, 1f))

    fun langLabel(k: String): String { val l = MarketPhrases.lang(k); return "${l.labelPt} (${l.codes}) ${flag(l.flagCode)} ▾" }

    lateinit var render: () -> Unit
    fun persist(newList: List<MarketPhrase>) { MarketPhrases.save(prefs, langKey, newList); render() }

    render = {
        langBox.text = langLabel(langKey)
        list.removeAllViews()
        val phrases = MarketPhrases.load(prefs, langKey)
        if (phrases.isEmpty()) list.addView(TextView(this).apply {
            text = t(R.string.phrases_empty); textSize = 15f; setTextColor(UI_TEXT_FAINT); setPadding(dp(8), dp(16), dp(8), dp(16))
        })
        phrases.forEachIndexed { i, p ->
            val item = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
                background = uiRounded(UI_DIALOG_BG, 12); setPadding(dp(14), dp(10), dp(6), dp(10))
            }
            val tx = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
            tx.addView(TextView(this).apply { text = p.local; textSize = 26f; setTextColor(Color.WHITE) })
            tx.addView(TextView(this).apply { text = p.meaning; textSize = 15f; setTextColor(UI_TEXT_DIM) })
            item.addView(tx, LinearLayout.LayoutParams(0, WC, 1f))
            item.addView(MarketIcon(this, MarketIcon.Kind.PENCIL).apply {
                tint = 0xFFBDBDBD.toInt(); contentDescription = "Edit"
                setOnClickListener { phraseDialog(langKey, p) { np -> persist(phrases.toMutableList().also { it[i] = np }) } }
            }, LinearLayout.LayoutParams(dp(44), dp(44)))
            item.addView(MarketIcon(this, MarketIcon.Kind.TRASH).apply {
                tint = 0xFFE5604F.toInt(); contentDescription = "Delete"
                setOnClickListener {
                    uiConfirm(t(R.string.phrases_delete_title), p.local, t(R.string.phrases_delete_go), true) {
                        persist(phrases.toMutableList().also { it.removeAt(i) })
                    }
                }
            }, LinearLayout.LayoutParams(dp(44), dp(44)))
            list.addView(item, LinearLayout.LayoutParams(MP, WC).apply { bottomMargin = dp(8) })
        }
        // botões
        val btns = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.TOP; setPadding(0, dp(8), 0, dp(16)) }
        btns.addView(TextView(this).apply {
            text = "+  " + t(R.string.phrases_add); textSize = 15f; setTextColor(Color.WHITE); gravity = Gravity.CENTER
            setTypeface(typeface, Typeface.BOLD)
            background = GradientDrawable().apply { setColor(Color.TRANSPARENT); cornerRadius = dp(12).toFloat(); setStroke(dp(1), 0x88FFFFFF.toInt()) }
            addTapRipple()
            setOnClickListener { phraseDialog(langKey, null) { np -> persist(phrases + np) } }
        }, LinearLayout.LayoutParams(0, dp(52), 1f).apply { marginEnd = dp(6) })
        val tr = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        tr.addView(TextView(this).apply {
            text = t(R.string.phrases_translate); textSize = 14f; setTextColor(Color.WHITE); gravity = Gravity.CENTER
            setTypeface(typeface, Typeface.BOLD)
            background = GradientDrawable().apply { setColor(Color.TRANSPARENT); cornerRadius = dp(12).toFloat(); setStroke(dp(1), 0x88FFFFFF.toInt()) }
            setPadding(dp(8), dp(6), dp(8), dp(6))
            addTapRipple()
            setOnClickListener { translateDialog(langKey) }
        }, LinearLayout.LayoutParams(MP, WC))
        tr.addView(TextView(this).apply {
            text = t(R.string.phrases_translate_sub); textSize = 12f; setTextColor(UI_TEXT_FAINT); gravity = Gravity.CENTER
        }, LinearLayout.LayoutParams(MP, WC).apply { topMargin = dp(4) })
        btns.addView(tr, LinearLayout.LayoutParams(0, WC, 1.2f).apply { marginStart = dp(6) })
        list.addView(btns, LinearLayout.LayoutParams(MP, WC))
    }

    langBox.setOnClickListener {
        uiDialog { wrap, dismiss ->
            for (l in MarketPhrases.langs) {
                wrap.addView(TextView(this).apply {
                    text = "${l.labelPt} (${l.codes})  ${flag(l.flagCode)}"; textSize = 17f; setTextColor(Color.WHITE)
                    setPadding(dp(8), dp(14), dp(8), dp(14)); addTapRipple()
                    setOnClickListener { langKey = l.key; dismiss(); render() }
                }, LinearLayout.LayoutParams(MP, WC))
            }
        }
    }
    render()
    navFrame.addView(root, FrameLayout.LayoutParams(MP, MP))
    phrasesView = root
}

internal fun MainActivity.closePhrasesManager() {
    phrasesView?.let { navFrame.removeView(it) }
    phrasesView = null
    hideKeyboardSafe()
    marketRefreshCard()           // se o Modo Mercado está por baixo, mostra já as frases novas
}

private fun MainActivity.hideKeyboardSafe() {
    try {
        val imm = getSystemService(Context.INPUT_METHOD_SERVICE) as android.view.inputmethod.InputMethodManager
        imm.hideSoftInputFromWindow(window.decorView.windowToken, 0)
    } catch (e: Exception) { }
}

/** Diálogo «Nova frase» / «Editar frase»: dois campos (local + significado). */
private fun MainActivity.phraseDialog(langKey: String, old: MarketPhrase?, onSave: (MarketPhrase) -> Unit) {
    uiDialog { wrap, dismiss ->
        wrap.addView(TextView(this).apply {
            text = t(if (old == null) R.string.phrases_new_title else R.string.phrases_edit_title)
            textSize = 18f; setTextColor(UI_TEXT); setTypeface(typeface, Typeface.BOLD); gravity = Gravity.CENTER
        }, LinearLayout.LayoutParams(MP, WC))
        val local = uiInput(t(R.string.phrases_local_hint)).apply { setText(old?.local ?: "") }
        val meaning = uiInput(t(R.string.phrases_meaning_hint)).apply { setText(old?.meaning ?: "") }
        wrap.addView(local, LinearLayout.LayoutParams(MP, dp(48)).apply { topMargin = dp(14) })
        wrap.addView(meaning, LinearLayout.LayoutParams(MP, dp(48)).apply { topMargin = dp(10) })
        wrap.addView(TextView(this).apply {
            text = t(R.string.phrases_translate); textSize = 13f; setTextColor(UI_ACCENT); gravity = Gravity.CENTER
            setPadding(dp(8), dp(12), dp(8), dp(4)); addTapRipple()
            setOnClickListener { openGoogleTranslate(meaning.text.toString().trim(), langKey) }
        }, LinearLayout.LayoutParams(MP, WC))
        val cancel = uiBtn(t(R.string.ui_006), UI_NEUTRAL).apply { setOnClickListener { dismiss() } }
        val ok = uiBtn(t(R.string.phrases_save), UI_OK).apply {
            setOnClickListener {
                val l = local.text.toString().trim()
                if (l.isEmpty()) { toast(t(R.string.phrases_need_local)); return@setOnClickListener }
                dismiss(); onSave(MarketPhrase(l, meaning.text.toString().trim()))
            }
        }
        wrap.addView(uiBtnRow(cancel, ok), LinearLayout.LayoutParams(MP, WC))
    }
}

/** Botão do gestor: pede o texto e abre o Google Tradutor com o idioma de destino. */
private fun MainActivity.translateDialog(langKey: String) {
    uiDialog { wrap, dismiss ->
        val input = uiInput(t(R.string.phrases_translate_text_hint))
        wrap.addView(input, LinearLayout.LayoutParams(MP, dp(48)))
        val cancel = uiBtn(t(R.string.ui_006), UI_NEUTRAL).apply { setOnClickListener { dismiss() } }
        val ok = uiBtn(t(R.string.phrases_translate_open), UI_OK).apply {
            setOnClickListener { dismiss(); openGoogleTranslate(input.text.toString().trim(), langKey) }
        }
        wrap.addView(uiBtnRow(cancel, ok), LinearLayout.LayoutParams(MP, WC))
    }
}

/** Código de idioma do Google Tradutor para a chave de idioma da app. */
internal fun translateTarget(langKey: String): String = if (langKey == "zh") "zh-CN" else langKey

/**
 * Abre a app Google Tradutor (Intent nativa, sem SDKs) com o texto e o idioma de destino.
 * Os extras de idioma não são documentados pela Google: se a app os ignorar, o utilizador escolhe o
 * idioma lá. Sem a app instalada abre o site do Google Tradutor no navegador.
 */
internal fun MainActivity.openGoogleTranslate(text: String, langKey: String) {
    val to = translateTarget(langKey)
    try {
        val i = Intent(Intent.ACTION_SEND).setType("text/plain")
            .putExtra(Intent.EXTRA_TEXT, text)
            .putExtra("key_text_input", text)
            .putExtra("key_language_from", "pt")
            .putExtra("key_language_to", to)
            .setPackage("com.google.android.apps.translate")
        startActivity(i)
    } catch (e: Exception) {
        try {
            val url = "https://translate.google.com/?sl=pt&tl=$to&text=" + Uri.encode(text) + "&op=translate"
            startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
            toast(t(R.string.phrases_translate_missing), 3500)
        } catch (e2: Exception) { toast(t(R.string.phrases_translate_fail), 3500) }
    }
}

// ------------------------------------------------------------------ ícones desenhados em código

internal class MarketIcon(context: Context, kind: Kind) : View(context) {
    enum class Kind { LOCK_OPEN, LOCK, CLOSE, SPEAKER, PENCIL, TRASH, BACK }
    var kind: Kind = kind
        set(v) { field = v; invalidate() }
    var tint: Int = Color.WHITE
        set(v) { field = v; invalidate() }
    private val p = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE; strokeCap = Paint.Cap.ROUND; strokeJoin = Paint.Join.ROUND
    }
    private val f = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    override fun onDraw(c: Canvas) {
        super.onDraw(c)
        val s = min(width, height) * 0.46f
        val cx = width / 2f; val cy = height / 2f; val h = s / 2f
        p.color = tint; f.color = tint; p.strokeWidth = s / 9f
        when (kind) {
            Kind.CLOSE -> {
                p.strokeWidth = s / 7f
                c.drawLine(cx - h, cy - h, cx + h, cy + h, p); c.drawLine(cx - h, cy + h, cx + h, cy - h, p)
            }
            Kind.BACK -> {
                p.strokeWidth = s / 7f
                c.drawLine(cx + h, cy, cx - h, cy, p)
                c.drawLine(cx - h, cy, cx - h * 0.1f, cy - h * 0.9f, p); c.drawLine(cx - h, cy, cx - h * 0.1f, cy + h * 0.9f, p)
            }
            Kind.LOCK, Kind.LOCK_OPEN -> {
                c.drawRoundRect(RectF(cx - h * 0.8f, cy - h * 0.1f, cx + h * 0.8f, cy + h), s / 8f, s / 8f, p)
                c.drawCircle(cx, cy + h * 0.45f, s / 12f, f)
                val path = Path()
                if (kind == Kind.LOCK) {
                    path.moveTo(cx - h * 0.5f, cy - h * 0.1f); path.lineTo(cx - h * 0.5f, cy - h * 0.5f)
                    path.arcTo(RectF(cx - h * 0.5f, cy - h * 1.0f, cx + h * 0.5f, cy), 180f, 180f, false)
                    path.lineTo(cx + h * 0.5f, cy - h * 0.1f)
                } else {
                    path.moveTo(cx - h * 0.5f, cy - h * 0.1f); path.lineTo(cx - h * 0.5f, cy - h * 0.5f)
                    path.arcTo(RectF(cx - h * 0.5f, cy - h * 1.0f, cx + h * 0.5f, cy), 180f, 180f, false)
                }
                c.drawPath(path, p)
            }
            Kind.SPEAKER -> {
                val cone = Path().apply {
                    moveTo(cx - h * 0.9f, cy - h * 0.35f); lineTo(cx - h * 0.4f, cy - h * 0.35f)
                    lineTo(cx + h * 0.2f, cy - h * 0.9f); lineTo(cx + h * 0.2f, cy + h * 0.9f)
                    lineTo(cx - h * 0.4f, cy + h * 0.35f); lineTo(cx - h * 0.9f, cy + h * 0.35f); close()
                }
                c.drawPath(cone, f)
                c.drawArc(RectF(cx - h * 0.1f, cy - h * 0.5f, cx + h * 0.7f, cy + h * 0.5f), -55f, 110f, false, p)
                c.drawArc(RectF(cx - h * 0.1f, cy - h * 0.95f, cx + h * 1.15f, cy + h * 0.95f), -55f, 110f, false, p)
            }
            Kind.PENCIL -> {
                p.strokeWidth = s / 3.2f; p.strokeCap = Paint.Cap.BUTT
                c.drawLine(cx - h * 0.35f, cy + h * 0.35f, cx + h * 0.7f, cy - h * 0.7f, p)
                val tip = Path().apply {
                    moveTo(cx - h, cy + h); lineTo(cx - h * 0.8f, cy + h * 0.3f); lineTo(cx - h * 0.3f, cy + h * 0.8f); close()
                }
                c.drawPath(tip, f)
            }
            Kind.TRASH -> {
                p.strokeWidth = s / 8f
                c.drawLine(cx - h, cy - h * 0.6f, cx + h, cy - h * 0.6f, p)
                c.drawLine(cx - h * 0.35f, cy - h * 0.6f, cx - h * 0.35f, cy - h, p)
                c.drawLine(cx - h * 0.35f, cy - h, cx + h * 0.35f, cy - h, p)
                c.drawLine(cx + h * 0.35f, cy - h, cx + h * 0.35f, cy - h * 0.6f, p)
                val body = Path().apply {
                    moveTo(cx - h * 0.75f, cy - h * 0.45f); lineTo(cx - h * 0.6f, cy + h); lineTo(cx + h * 0.6f, cy + h)
                    lineTo(cx + h * 0.75f, cy - h * 0.45f); close()
                }
                c.drawPath(body, f)
            }
        }
    }
}
