package pt.graveto.calc

import android.animation.ValueAnimator
import android.app.Activity
import android.content.Context
import android.app.AlertDialog
import android.content.Intent
import android.content.SharedPreferences
import android.os.Bundle
import android.text.Editable
import android.text.InputType
import android.text.TextWatcher
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.view.*
import android.widget.*
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.text.SimpleDateFormat
import java.util.*
import kotlin.math.abs

/**
 * CalculatorScreen — o ecrã principal.
 *
 * Monta o ecrã (barra de título, separadores Conversor/Taxas, lista + teclado),
 * os gestos auxiliares (gaveta de troca de moeda), os diálogos e o menu «Mais»,
 * a partilha de resultados e o pulso do aro da linha selecionada.
 */

internal fun MainActivity.share() {
    try {
        val v = currentValue() ?: 0.0
        val stamp = SimpleDateFormat("dd/MM/yyyy HH:mm", Locale("pt", "PT")).format(Date())
        val results = selected.mapIndexed { i, code ->
            Triple(code, name(code), if (i == sel) v else conv(v, selected[sel], code))
        }
        val text = "$stamp, " + results.joinToString(" = ") { (code, _, value) ->
            "${if (value == null || !value.isFinite()) t(R.string.ui_080) else fmt(value)} $code"
        } + "\nGraveto Calc · https://almasadventures.com"
        val width = 1080
        val rowHeight = 210
        val height = 260 + results.size * rowHeight + 180
        val bitmap = android.graphics.Bitmap.createBitmap(width, height, android.graphics.Bitmap.Config.ARGB_8888)
        val canvas = android.graphics.Canvas(bitmap)
        val paint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG)
        fun label(t: String, x: Float, y: Float, size: Float, color: Int, bold: Boolean = false) {
            paint.shader = null; paint.color = color; paint.textSize = size
            paint.typeface = android.graphics.Typeface.create("sans-serif", if(bold) android.graphics.Typeface.BOLD else android.graphics.Typeface.NORMAL)
            canvas.drawText(t, x, y, paint)
        }
        canvas.drawColor(0xFFF6F6F6.toInt())
        label("Graveto Calc", 44f, 92f, 58f, 0xFF303553.toInt(), true)
        label(t(R.string.ui_077), 44f, 144f, 32f, 0xFF616779.toInt())
        label(t(R.string.result_date, stamp), 44f, 210f, 29f, 0xFF616779.toInt())
        paint.shader = android.graphics.LinearGradient(0f,260f,0f,(260 + results.size*rowHeight).toFloat(),
            intArrayOf(0xFF22254A.toInt(),0xFF86718E.toInt(),0xFF966176.toInt()),null,android.graphics.Shader.TileMode.CLAMP)
        canvas.drawRect(0f,260f,width.toFloat(),(260 + results.size*rowHeight).toFloat(),paint)
        results.forEachIndexed { i, (code, title, value) ->
            val y = 260f + i*rowHeight
            paint.shader = null
            if(i == sel) { paint.color = 0xFF3F93E3.toInt(); canvas.drawRect(0f,y,9f,y+rowHeight,paint) }
            paint.color=0x44FFFFFF; canvas.drawLine(0f,y,width.toFloat(),y,paint)
            label(flag(code), 36f, y+115f, 70f, Color.WHITE)
            paint.textSize=34f; paint.typeface=android.graphics.Typeface.DEFAULT_BOLD
            val fitted=android.text.TextUtils.ellipsize("$code $title",android.text.TextPaint(paint),820f,android.text.TextUtils.TruncateAt.END).toString()
            label(fitted, 170f, y+65f, 34f, Color.WHITE,true)
            val valueText=if(value == null || !value.isFinite()) t(R.string.ui_080) else fmt(value)
            paint.textSize=64f
            val size=minOf(64f,64f*820f/maxOf(820f,paint.measureText(valueText)))
            label(valueText,170f,y+145f,size,Color.WHITE,true)
        }
        val foot=260f+results.size*rowHeight
        label("Graveto Calc · almasadventures.com",44f,foot+65f,33f,0xFF303553.toInt(),true)
        paint.textSize=25f
        val note=android.text.TextUtils.ellipsize(t(R.string.rates_note, updated),android.text.TextPaint(paint),992f,android.text.TextUtils.TruncateAt.END).toString()
        label(note,44f,foot+116f,25f,0xFF616779.toInt())
        val dir=java.io.File(cacheDir,"shared-results").apply { mkdirs() }
        val file=java.io.File(dir,"resultado-${System.currentTimeMillis()}.png")
        java.io.FileOutputStream(file).use { bitmap.compress(android.graphics.Bitmap.CompressFormat.PNG,100,it) }
        if (!file.isFile || file.length() == 0L) throw java.io.IOException("png vazio")
        bitmap.recycle()
        val uri=android.net.Uri.Builder().scheme("content").authority("$packageName.results").appendPath(file.name).build()
        val intent=Intent(Intent.ACTION_SEND).setType("image/png")
            .putExtra(Intent.EXTRA_STREAM,uri).putExtra(Intent.EXTRA_TEXT,text)
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        intent.clipData=android.content.ClipData.newUri(contentResolver,t(R.string.ui_079),uri)
        startActivity(Intent.createChooser(intent,t(R.string.ui_078)))
    } catch(e: Exception) { toast(t(R.string.ui_081) + " [" + e.javaClass.simpleName + "]") }   // 06-11: diagnóstico visível no aparelho do Paulo
}

internal fun MainActivity.hideAmountKeyboard() {
    if (currentFocus is CalcAmountEditor) {
        val imm = getSystemService(Context.INPUT_METHOD_SERVICE) as android.view.inputmethod.InputMethodManager
        imm.hideSoftInputFromWindow(currentFocus?.windowToken, 0)
        if(android.os.Build.VERSION.SDK_INT >= 30) window.insetsController?.hide(WindowInsets.Type.ime())
    }
}
internal fun MainActivity.buildUi() {
    val root = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setBackgroundColor(0xFF22254A.toInt()) }

    // TopBar (vc59, Paulo 05-11-2026 21:30:30): ≡ esquerda ABRE O NAVIGATION
    // DRAWER, «Graveto Calc» centrado, 2 ícones 24dp à direita — ⇄ Conversor,
    // % Taxas. O ⋮ «Mais» SAI daqui por ordem expressa do pedido do drawer
    // (exceção nova ao lock anterior da topbar): as suas opções vivem agora no
    // menu lateral (Definições/Acerca) SEM perda de funções — ver NavDrawer.kt.
    // Ícones DESENHADOS em código (classe TopIcon) — SEM recursos novos, para os
    // IDs estáveis dos vectores guardados na base (categories.icon) não mudarem.
    val bar = FrameLayout(this).apply { setBackgroundColor(0xFF3F93E3.toInt()) }
    val hamb = TopIcon(this, TopIcon.Kind.MENU).apply {
        contentDescription = "Menu"
        setOnClickListener { if (haptic) it.performHapticFeedback(android.view.HapticFeedbackConstants.KEYBOARD_TAP); openNavDrawer() }
    }
    bar.addView(hamb, FrameLayout.LayoutParams(dp(44), dp(44), Gravity.START or Gravity.CENTER_VERTICAL).apply { marginStart = dp(4) })
    val title = TextView(this).apply {
        text = "Graveto Calc"; textSize = 18f; setTextColor(Color.WHITE)
        setTypeface(typeface, android.graphics.Typeface.BOLD); gravity = Gravity.CENTER; setSingleLine()
    }
    bar.addView(title, FrameLayout.LayoutParams(MP, MP).apply { setMargins(dp(112), 0, dp(112), 0) })   // largura total + gravidade CENTER: centrado exato (ref. 17:19)
    val right = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
    tabConv = TopIcon(this, TopIcon.Kind.SWAP).apply {
        contentDescription = t(R.string.ui_032); setOnClickListener { showTab(true) }
    }
    tabRates = TopIcon(this, TopIcon.Kind.PERCENT).apply {
        contentDescription = t(R.string.ui_033); setOnClickListener { showTab(false) }
    }
    shareButton = TopIcon(this, TopIcon.Kind.SHARE).apply {
        contentDescription = t(R.string.ui_031)
        setOnClickListener { if (haptic) it.performHapticFeedback(android.view.HapticFeedbackConstants.KEYBOARD_TAP); share() }
    }
    // 06-11: alvo de toque 44dp nos três (a partilha tinha 36dp — falhas de toque no aparelho)
    listOf<View>(tabConv, shareButton, tabRates).forEach { right.addView(it, LinearLayout.LayoutParams(dp(44), dp(44))) }
    bar.addView(right, FrameLayout.LayoutParams(WC, WC, Gravity.END or Gravity.CENTER_VERTICAL).apply { marginEnd = dp(4) })
    root.addView(bar, LinearLayout.LayoutParams(MP, dp(56)))   // altura FIXA 56dp (Paulo 17:36:12)

    val content = FrameLayout(this)
    contentBox = content
    root.addView(content, LinearLayout.LayoutParams(MP, 0, 1f))

    convView = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
    rowsBox = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
    convView.addView(rowsBox, LinearLayout.LayoutParams(MP, 0, 55f))
    // Área da calculadora: alocação EXTERNA 55/45 INTACTA (contrato da base 0.1.25/018).
    // vc36: geometria SÓ INTERIOR ao calcArea por regras escritas de Paulo 15:11
    // (barra dp45 com ícones dp37, grelha 4×5 no KeypadComponent).
    val calcArea = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
    calcArea.addView(buildActionBar(), LinearLayout.LayoutParams(MP, dp(45)))
    calcArea.addView(buildKeypad(), LinearLayout.LayoutParams(MP, 0, 1f))
    convView.addView(calcArea, LinearLayout.LayoutParams(MP, 0, 45f))
    content.addView(convView, FrameLayout.LayoutParams(MP, MP))

    ratesScroll = PullRatesScroll(this).apply {
        onRefresh = { refresh() }
        onPull = { ready -> if(!refreshing) refreshLabel?.text=if(ready) t(R.string.ui_057) else t(R.string.ui_056) }
        onScrolled = { y -> topButton.visibility=if(y>dp(160)) View.VISIBLE else View.GONE }
        setBackgroundColor(0xFF3B3560.toInt())
    }
    ratesBox = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(10), dp(6), dp(10), dp(20)) }
    ratesScroll.addView(ratesBox)
    content.addView(ratesScroll, FrameLayout.LayoutParams(MP, MP))
    topButton=TextView(this).apply {
        text=t(R.string.ui_058); textSize=16f; setTextColor(Color.WHITE); setPadding(dp(16),dp(12),dp(16),dp(12))
        background=GradientDrawable().apply { setColor(0xFF1E7BD6.toInt()); cornerRadius=dp(24).toFloat() }
        visibility=View.GONE; setOnClickListener { ratesScroll.smoothScrollTo(0,0) }
    }
    content.addView(topButton,FrameLayout.LayoutParams(WC,WC,Gravity.BOTTOM or Gravity.END).apply { setMargins(0,0,dp(14),dp(16)) })

    // vc59: moldura exterior por cima de TUDO (barra incluída) para o drawer
    // cobrir também a TopBar, como na maquete (os ícones da direita ficam
    // visíveis nos 25% restantes, esbatidos pelo scrim).
    val frame = FrameLayout(this)
    frame.addView(root, FrameLayout.LayoutParams(MP, MP))
    navFrame = frame
    setContentView(frame)
    showTab(true)
}

internal fun MainActivity.showTab(conv: Boolean) {
    historyTouch=false; editingTouch=false
    onConverter = conv
    convView.visibility = if (conv) View.VISIBLE else View.GONE
    ratesScroll.visibility = if (conv) View.GONE else View.VISIBLE
    // Limpeza barra (Paulo 06-11-2026 02:04:08): SEM destaque na Calculadora;
    // o % fica VERDE só quando o ecrã Taxas está ativo.
    tabConv.active = false
    tabRates.active = !conv
    shareButton.visibility = if (conv) View.VISIBLE else View.GONE
    convView.translationX = 0f; ratesScroll.translationX = 0f
    topButton.visibility=if(!conv && ratesScroll.scrollY>dp(160)) View.VISIBLE else View.GONE
    if (!conv) renderRates()
}

internal fun MainActivity.renderAll() { renderConverter(); if (!onConverter) renderRates() }

internal fun MainActivity.setGlowAlpha(a: Int) { selRowBg?.setStroke(dp(2), Color.argb(a, 0x5A, 0xA9, 0xFF)) }

internal fun MainActivity.startPulse() {
    pulse?.cancel()
    selRowBg ?: return
    pulse = ValueAnimator.ofInt(102, 255).apply {
        duration = 1000
        repeatMode = ValueAnimator.REVERSE
        repeatCount = ValueAnimator.INFINITE
        addUpdateListener { setGlowAlpha(it.animatedValue as Int) }
        start()
    }
}

internal fun MainActivity.pausePulseAtMax() {
    pulse?.cancel(); pulse = null
    setGlowAlpha(255)
    pulseResume?.let { pulseHandler.removeCallbacks(it) }
    val r = Runnable { pulseResume = null; startPulse() }
    pulseResume = r
    pulseHandler.postDelayed(r, 2500)
}

internal fun MainActivity.replaceCurrency(i: Int, code: String) {
    // Alterar apenas esta celula; moedas repetidas sao permitidas.
    selected[i] = code
    saveState(); renderConverter()
}

internal fun MainActivity.currencyPanel(i: Int): View {
    val panel = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL; setPadding(dp(16), dp(12), dp(16), dp(12))
        setBackgroundColor(0xFF3B3560.toInt())
    }
    panel.addView(TextView(this).apply {
        text = t(R.string.replace_currency, selected[i]); textSize = 20f; setTextColor(Color.WHITE)
        setPadding(0, dp(8), 0, dp(12)); setOnClickListener { closeDrawer() }
    })
    val search = EditText(this).apply { hint = t(R.string.ui_059); setTextColor(Color.WHITE); setHintTextColor(0xBBFFFFFF.toInt()); setSingleLine() }
    val list = ListView(this)
    val codes = allCodes(); val ordered = favs.filter { it in codes } + codes.filter { it !in favs }
    val filtered = ArrayList<String>()
    fun fill(q: String) {
        filtered.clear(); filtered.addAll(ordered.filter { q.isBlank() || it.contains(q,true) || name(it).contains(q,true) })
        list.adapter = ArrayAdapter(this, android.R.layout.simple_list_item_1, filtered.map { "${flag(it)}  $it  ${name(it)}" })
    }
    fill("")
    search.addTextChangedListener(object : TextWatcher {
        override fun afterTextChanged(e: Editable?) { fill(e.toString()) }
        override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
        override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
    })
    list.setOnItemClickListener { _, _, position, _ ->
        replaceCurrency(i, filtered[position]); closeDrawer()
    }
    panel.addView(search); panel.addView(list, LinearLayout.LayoutParams(MP,0,1f))
    return panel
}

internal fun MainActivity.closeDrawer() {
    val d = drawer ?: return
    d.animate().translationX(-contentBox.width.toFloat()).setDuration(180).withEndAction {
        contentBox.removeView(d); if (drawer === d) drawer = null
    }.start()
    convView.animate().translationX(0f).setDuration(180).start()
}

internal fun MainActivity.rowAt(x: Float, y: Float): Int? {
    val loc = IntArray(2)
    rowViews.forEachIndexed { i, v ->
        v.getLocationOnScreen(loc)
        if (x >= loc[0] && x <= loc[0] + v.width && y >= loc[1] && y <= loc[1] + v.height) return i
    }
    return null
}

// ------------------------------------------------------------ diálogos
internal fun MainActivity.pick(title: String, onPick: (String) -> Unit) {
    // Paulo 06-11 08:29: «Which currency to replace?» deixa de ser janela
    // central — folha inferior padronizada com pesquisa + lista (mesma função).
    val all = allCodes()
    val ordered = favs.filter { it in all } + all.filter { it !in favs }
    val cur = ArrayList<String>()
    dialogSheet(title) { wrap ->
        val et = EditText(this).apply { hint = t(R.string.ui_060); setSingleLine() }
        val lv = ListView(this)
        fun fill(q: String) {
            cur.clear()
            cur.addAll(ordered.filter { q.isBlank() || it.contains(q, true) || name(it).contains(q, true) })
            lv.adapter = ArrayAdapter(this, android.R.layout.simple_list_item_1, cur.map { "${flag(it)}  $it  ${name(it)}" })
        }
        fill("")
        et.addTextChangedListener(object : TextWatcher {
            override fun afterTextChanged(s: Editable?) { fill(s.toString()) }
            override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
            override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
        })
        lv.setOnItemClickListener { _, _, p, _ -> closeSheet(); onPick(cur[p]) }
        wrap.addView(et, LinearLayout.LayoutParams(MP, WC))
        wrap.addView(lv, LinearLayout.LayoutParams(MP, dp(300)))
        wrap.addView(TextView(this).apply {
            text = t(R.string.ui_006); textSize = 15f; setTextColor(Color.WHITE); gravity = Gravity.CENTER
            setTypeface(typeface, android.graphics.Typeface.BOLD)
            background = GradientDrawable().apply { setColor(0xFF5A5A62.toInt()); cornerRadius = dp(22).toFloat() }
            setOnClickListener { closeSheet() }
        }, LinearLayout.LayoutParams(MP, dp(44)).apply { setMargins(0, dp(10), 0, 0) })
    }
}

internal fun MainActivity.customsDialog() {
    // 06-11 08:29 (espírito «fim das janelas ao centro»): folha inferior.
    dialogSheet(t(R.string.ui_025)) { wrap ->
        if (customs.isEmpty()) {
            wrap.addView(TextView(this).apply {
                text = t(R.string.ui_071); textSize = 15f; setTextColor(0xDDFFFFFF.toInt())
                setPadding(dp(4), dp(8), dp(4), dp(12))
            }, LinearLayout.LayoutParams(MP, WC))
        } else {
            customs.forEachIndexed { i, c ->
                wrap.addView(TextView(this).apply {
                    text = "${c.sym}: 1 ${c.base} = ${c.rate} ${c.sym}  (toque para apagar)"
                    textSize = 15f; setTextColor(Color.WHITE)
                    setPadding(dp(4), dp(12), dp(4), dp(12))
                    addTapRipple()
                    setOnClickListener {
                        closeSheet()
                        // Confirmar apagar em folha (sem janela central)
                        dialogSheet(t(R.string.ui_025)) { w2 ->
                            w2.addView(TextView(this@customsDialog).apply {
                                text = t(R.string.delete_currency, c.sym); textSize = 15f
                                setTextColor(Color.WHITE); setPadding(dp(4), dp(8), dp(4), dp(14))
                            }, LinearLayout.LayoutParams(MP, WC))
                            val row = LinearLayout(this@customsDialog).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER }
                            row.addView(TextView(this@customsDialog).apply {
                                text = t(R.string.ui_006); textSize = 15f; setTextColor(Color.WHITE); gravity = Gravity.CENTER
                                setTypeface(typeface, android.graphics.Typeface.BOLD)
                                background = GradientDrawable().apply { setColor(0xFF5A5A62.toInt()); cornerRadius = dp(22).toFloat() }
                                setOnClickListener { closeSheet() }
                            }, LinearLayout.LayoutParams(0, dp(44), 1f).apply { setMargins(0, 0, dp(6), 0) })
                            row.addView(TextView(this@customsDialog).apply {
                                text = t(R.string.ui_010); textSize = 15f; setTextColor(Color.WHITE); gravity = Gravity.CENTER
                                setTypeface(typeface, android.graphics.Typeface.BOLD)
                                background = GradientDrawable().apply { setColor(0xFFFF3B30.toInt()); cornerRadius = dp(22).toFloat() }
                                setOnClickListener {
                                    val s = c.sym; customs.removeAt(i); selected.remove(s); favs.remove(s)
                                    while (selected.size < 2) selected.add("EUR")
                                    if (sel >= selected.size) sel = 0
                                    saveState(); renderAll(); closeSheet()
                                }
                            }, LinearLayout.LayoutParams(0, dp(44), 1f).apply { setMargins(dp(6), 0, 0, 0) })
                            w2.addView(row, LinearLayout.LayoutParams(MP, WC))
                        }
                    }
                }, LinearLayout.LayoutParams(MP, WC))
            }
        }
        wrap.addView(TextView(this).apply {
            text = t(R.string.ui_005); textSize = 15f; setTextColor(Color.WHITE); gravity = Gravity.CENTER
            setTypeface(typeface, android.graphics.Typeface.BOLD)
            background = GradientDrawable().apply { setColor(0xFF34C759.toInt()); cornerRadius = dp(22).toFloat() }
            setOnClickListener { closeSheet(); addCustom() }
        }, LinearLayout.LayoutParams(MP, dp(44)).apply { setMargins(0, dp(12), 0, 0) })
    }
}

internal fun MainActivity.addCustom() {
    // 06-11 08:29: folha inferior (4 campos, sobe acima do teclado).
    dialogSheet(t(R.string.ui_070)) { wrap ->
        val caps = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_CHARACTERS
        val sym = EditText(this).apply { hint = t(R.string.ui_066); inputType = caps; setSingleLine() }
        val nm = EditText(this).apply { hint = t(R.string.ui_067); setSingleLine() }
        val bs = EditText(this).apply { hint = t(R.string.ui_068); inputType = caps; setText("EUR"); setSingleLine() }
        val rt = EditText(this).apply { hint = t(R.string.ui_069); inputType = InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_FLAG_DECIMAL }
        listOf(sym, nm, bs, rt).forEach { wrap.addView(it, LinearLayout.LayoutParams(MP, WC)) }
        val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER; setPadding(0, dp(12), 0, 0) }
        row.addView(TextView(this).apply {
            text = t(R.string.ui_006); textSize = 15f; setTextColor(Color.WHITE); gravity = Gravity.CENTER
            setTypeface(typeface, android.graphics.Typeface.BOLD)
            background = GradientDrawable().apply { setColor(0xFF5A5A62.toInt()); cornerRadius = dp(22).toFloat() }
            setOnClickListener { closeSheet() }
        }, LinearLayout.LayoutParams(0, dp(44), 1f).apply { setMargins(0, 0, dp(6), 0) })
        row.addView(TextView(this).apply {
            text = t(R.string.ui_007); textSize = 15f; setTextColor(Color.WHITE); gravity = Gravity.CENTER
            setTypeface(typeface, android.graphics.Typeface.BOLD)
            background = GradientDrawable().apply { setColor(0xFF34C759.toInt()); cornerRadius = dp(22).toFloat() }
            setOnClickListener {
                val s = sym.text.toString().trim().uppercase()
                val b = bs.text.toString().trim().uppercase()
                val r = rt.text.toString().replace(',', '.').toDoubleOrNull()
                if (s.length !in 2..6 || perEur[b] == null || r == null || r <= 0.0 || perEur.containsKey(s)) {
                    toast(t(R.string.ui_072))
                } else {
                    customs.removeAll { it.sym == s }
                    customs.add(MainActivity.Custom(s, nm.text.toString().ifBlank { s }, b, r))
                    saveState(); renderAll(); closeSheet(); toast(t(R.string.currency_saved, s))
                }
            }
        }, LinearLayout.LayoutParams(0, dp(44), 1f).apply { setMargins(dp(6), 0, 0, 0) })
        wrap.addView(row, LinearLayout.LayoutParams(MP, WC))
    }
}


/** «Gerir Moedas» (Paulo 17:10:56): troca UMA das 5 moedas visíveis por outra
 * disponível (API + personalizadas). NÃO adiciona nem remove linhas (sempre 5),
 * mantém a ordem das restantes e o índice selecionado; persiste via saveState
 * (origem: kv.sel na base). */
internal fun MainActivity.gerirMoedasDialog() {
    // 06-11 08:29: folha inferior — lista dos 5 espaços; tocar num espaço abre
    // a folha «Which currency to replace?» (pick) com pesquisa.
    dialogSheet(t(R.string.ui_073)) { wrap ->
        selected.forEachIndexed { i, code ->
            wrap.addView(TextView(this).apply {
                text = "${flag(code)}  $code  ${name(code)}"
                textSize = 16f; setTextColor(Color.WHITE)
                setPadding(dp(4), dp(14), dp(4), dp(14))
                addTapRipple()
                setOnClickListener {
                    val atuais = selected.toSet()
                    val livres = allCodes().filter { it !in atuais || it == selected[i] }
                    closeSheet()
                    pick(t(R.string.new_currency_position, i + 1)) { code2 ->
                        if (code2 !in livres) { toast(t(R.string.ui_072)); return@pick }
                        selected[i] = code2
                        saveState()              // persiste a ordem/seleção na BASE (kv.sel)
                        renderConverter()        // UI atualiza imediatamente
                        toast(t(R.string.currency_changed, code2))
                    }
                }
            }, LinearLayout.LayoutParams(MP, WC))
        }
    }
}

/** Ícone 24dp da TopBar, desenhado em Canvas (Paulo 17:19:16): ≡ menu, ⇄
 * conversor, % taxas, ⚙ mais. Sem recursos novos (IDs estáveis). Toque 44dp.
 * Limpeza (Paulo 02:04:08): sem sublinhado nem traço; ativo = VERDE app,
 * inativo = branco 60%. O estado ativo é usado apenas no ícone % (Taxas). */
internal class TopIcon(context: Context, private val kind: Kind) : android.view.View(context) {
    enum class Kind { MENU, SWAP, PERCENT, DOTS, SHARE }
    var active: Boolean = false
        set(v) { field = v; invalidate() }
    private val stroke = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
        style = android.graphics.Paint.Style.STROKE; strokeCap = android.graphics.Paint.Cap.ROUND
    }
    private val fill = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
        style = android.graphics.Paint.Style.FILL
    }
    override fun onDraw(c: android.graphics.Canvas) {
        super.onDraw(c)
        val s = dp(24).toFloat()                       // glifo 24dp dentro do toque 44dp
        val cx = width / 2f; val cy = height / 2f
        val col = if (active) 0xFF34C759.toInt() else 0x99FFFFFF.toInt()
        stroke.color = col; fill.color = col
        stroke.strokeWidth = s / 10f
        val h = s / 2f
        when (kind) {
            Kind.MENU -> for (k in -1..1)
                c.drawLine(cx - h, cy + k * s / 4f, cx + h, cy + k * s / 4f, stroke)
            Kind.SWAP -> {
                val y1 = cy - s / 7f; val y2 = cy + s / 7f; val a = s / 6f
                c.drawLine(cx - h, y1, cx + h, y1, stroke)   // seta para a direita (em cima)
                c.drawLine(cx + h, y1, cx + h - a, y1 - a, stroke)
                c.drawLine(cx + h, y1, cx + h - a, y1 + a, stroke)
                c.drawLine(cx - h, y2, cx + h, y2, stroke)   // seta para a esquerda (em baixo)
                c.drawLine(cx - h, y2, cx - h + a, y2 - a, stroke)
                c.drawLine(cx - h, y2, cx - h + a, y2 + a, stroke)
            }
            Kind.PERCENT -> {
                val r = s / 6f
                c.drawLine(cx - h + r / 2f, cy + h - r / 2f, cx + h - r / 2f, cy - h + r / 2f, stroke)
                c.drawCircle(cx - s / 4f, cy - s / 4f, r, stroke)
                c.drawCircle(cx + s / 4f, cy + s / 4f, r, stroke)
            }
            Kind.SHARE -> {
                val r = s / 8f
                c.drawLine(cx-h+r, cy, cx+h-r, cy-h+r, stroke)
                c.drawLine(cx-h+r, cy, cx+h-r, cy+h-r, stroke)
                c.drawCircle(cx-h+r, cy, r, stroke)
                c.drawCircle(cx+h-r, cy-h+r, r, stroke)
                c.drawCircle(cx+h-r, cy+h-r, r, stroke)
            }
            Kind.DOTS -> {                      // ⋮ menu «Mais» (Paulo 17:36:12 — a engrenagem parecia um sol)
                val r = s / 9f
                for (k in -1..1) c.drawCircle(cx, cy + k * s / 3.2f, r, fill)
            }
        }
    }
    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()
}
