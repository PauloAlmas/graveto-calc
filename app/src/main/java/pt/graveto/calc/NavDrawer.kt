package pt.graveto.calc

import android.app.AlertDialog
import android.content.Context
import android.content.Intent
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.view.View
import android.view.animation.AccelerateDecelerateInterpolator
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView

/** Navigation Drawer (Paulo 05-11-2026 21:30:30, maquete aprovada em anexo).
 *
 * DESIGN (maquete): painel que desliza da esquerda cobrindo ~75% do ecrã;
 * fundo escuro #1E1E1E; cabeçalho em gradiente azul com título «Graveto Calc»
 * e subtítulo «Multi-currency Converter»; itens com ícone + rótulo —
 * Home / Calculadora, Histórico, Gerir Moedas, Exportar CSV, divisor,
 * Definições, Acerca; item ativo com destaque verde (pill arredondada).
 *
 * INTERAÇÃO: abre pelo ≡ da TopBar; fecha ao tocar na área escurecida (scrim)
 * e ao selecionar uma opção (navega E fecha automaticamente).
 *
 * IMPLEMENTAÇÃO: o pedido diz «DrawerLayout do Android (ou o equivalente)».
 * Decisão minha a validar: equivalente PRÓPRIO, sem dependências novas — a app
 * é framework-puro (zero androidx) e o DrawerLayout do androidx exigiria
 * androidx.core/customview na build offline. O padrão (painel + scrim +
 * animação de deslize) já existe na gaveta de troca de moeda.
 *
 * MIGRAÇÃO DO MENU «Mais» (⋮ saiu da TopBar na mesma ronda, por ordem do
 * pedido — exceção nova ao lock da topbar): Histórico / Gerir Moedas /
 * Exportar CSV são itens diretos; Atualizar taxas, Taxas personalizadas,
 * Vibração das teclas e Visão Rápida ficam em «Definições»; «Sobre» passa a
 * «Acerca» (texto intacto, versão atualizada). NENHUMA função perdida.
 * Decisão minha a validar: o destaque verde assinala o ecrã ATUAL
 * («Home / Calculadora» quando o Conversor está visível; na vista Taxas
 * nenhum item fica ativo, porque Taxas não é item do menu). */

private const val NAV_BG = 0xFF1E1E1E.toInt()          // fundo do painel (maquete)
private const val NAV_ACTIVE = 0xFF2E7D32.toInt()      // destaque verde do item ativo (maquete)
private const val NAV_DIVIDER = 0xFF3A3A3A.toInt()
private const val NAV_SCRIM = 0.6f                     // alpha máximo da área escurecida

internal fun MainActivity.openNavDrawer() {
    if (navDrawer != null) return
    val w = if (navFrame.width > 0) navFrame.width else resources.displayMetrics.widthPixels
    val panelW = (w * 0.75f).toInt()                   // ~75% do ecrã (maquete)
    val scrim = View(this).apply {
        setBackgroundColor(Color.BLACK); alpha = 0f
        setOnClickListener { closeNavDrawer() }        // tocar fora fecha
    }
    navFrame.addView(scrim, FrameLayout.LayoutParams(MP, MP))
    val panel = buildNavPanel()
    navFrame.addView(panel, FrameLayout.LayoutParams(panelW, MP, Gravity.START))
    panel.translationX = -panelW.toFloat()
    navScrim = scrim; navDrawer = panel
    animateNavDrawer(opening = true)
}

internal fun MainActivity.closeNavDrawer() {
    if (navDrawer == null) return
    animateNavDrawer(opening = false)
}

private fun MainActivity.animateNavDrawer(opening: Boolean) {
    val panel = navDrawer ?: return; val scrim = navScrim ?: return
    val w = panel.layoutParams.width.toFloat()
    val anim = android.animation.ValueAnimator.ofFloat(if (opening) 0f else 1f, if (opening) 1f else 0f)
    anim.duration = 250
    anim.interpolator = AccelerateDecelerateInterpolator()
    anim.addUpdateListener {
        val p = it.animatedValue as Float
        panel.translationX = -w * (1f - p)
        scrim.alpha = NAV_SCRIM * p
    }
    if (!opening) anim.addListener(object : android.animation.AnimatorListenerAdapter() {
        override fun onAnimationEnd(animation: android.animation.Animator) {
            navFrame.removeView(panel); navFrame.removeView(scrim)
            navDrawer = null; navScrim = null
        }
    })
    anim.start()
}

private fun MainActivity.buildNavPanel(): View {
    val box = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        setBackgroundColor(NAV_BG)
        elevation = dp(8).toFloat()
    }
    // Cabeçalho: gradiente azul com título + subtítulo (maquete)
    val header = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        gravity = Gravity.CENTER_VERTICAL
        setPadding(dp(20), 0, dp(20), 0)
        background = GradientDrawable(GradientDrawable.Orientation.LEFT_RIGHT,
            intArrayOf(0xFF16407C.toInt(), 0xFF3F93E3.toInt()))
    }
    header.addView(TextView(this).apply {
        text = "Graveto Calc"; textSize = 24f; setTextColor(Color.WHITE)
        setTypeface(typeface, android.graphics.Typeface.BOLD)
    })
    header.addView(TextView(this).apply {
        text = t(R.string.ui_082); textSize = 13f
        setTextColor(0xCCFFFFFF.toInt())
    })
    box.addView(header, LinearLayout.LayoutParams(MP, dp(120)))

    // Itens na ordem e com os rótulos LITERAIS da maquete; cada seleção fecha
    // o menu E executa a navegação/ação (lógica pedida).
    addNavItem(box, DrawerIcon.Kind.HOME, t(R.string.ui_018), active = onConverter) { showTab(true) }
    addNavItem(box, DrawerIcon.Kind.HISTORY, t(R.string.ui_019)) {
        startActivity(Intent(this, HistoryActivity::class.java))
    }
    addNavItem(box, DrawerIcon.Kind.COINS, t(R.string.ui_020)) { gerirMoedasDialog() }
    addNavItem(box, DrawerIcon.Kind.DOWNLOAD, t(R.string.ui_021)) { exportCsvFile()?.let { shareCsv(it) } }
    // Divisor antes de Definições/Acerca (maquete)
    val div = View(this).apply { setBackgroundColor(NAV_DIVIDER) }
    box.addView(div, LinearLayout.LayoutParams(MP, dp(1)).apply { setMargins(dp(16), dp(8), dp(16), dp(8)) })
    addNavItem(box, DrawerIcon.Kind.SETTINGS, t(R.string.ui_022)) { settingsDialog() }
    addNavItem(box, DrawerIcon.Kind.INFO, t(R.string.ui_023)) { aboutDialog() }
    return box
}

private fun MainActivity.addNavItem(box: LinearLayout, kind: DrawerIcon.Kind, label: String,
                                    active: Boolean = false, action: () -> Unit) {
    val row = LinearLayout(this).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
        setPadding(dp(16), 0, dp(16), 0)
        if (active) background = GradientDrawable().apply {
            setColor(NAV_ACTIVE); cornerRadius = dp(24).toFloat()   // pill verde (maquete)
        }
        contentDescription = label
        setOnClickListener {
            if (haptic) it.performHapticFeedback(android.view.HapticFeedbackConstants.KEYBOARD_TAP)
            closeNavDrawer()                                       // selecionar fecha SEMPRE
            action()
        }
    }
    row.addView(DrawerIcon(this, kind), LinearLayout.LayoutParams(dp(24), dp(24)))
    row.addView(TextView(this).apply {
        text = label; textSize = 16f; setTextColor(Color.WHITE); setPadding(dp(16), 0, 0, 0)
    })
    box.addView(row, LinearLayout.LayoutParams(MP, dp(46)).apply { setMargins(dp(12), dp(2), dp(12), dp(2)) })   // mais compacto (Paulo 06-11: itens com demasiado espaço)
}

/** «Definições»: casa das opções que viviam no menu «Mais» e não são itens
 * diretos do drawer — NENHUMA função perdida na migração. */
internal fun MainActivity.settingsDialog() {
    // Paulo 06-11 06:40 (ponto 2): «Definições» deixa de ser janela central —
    // folha inferior padronizada, MESMAS opções, nenhuma função perdida.
    dialogSheet(t(R.string.ui_022)) { wrap ->
        wrap.addView(android.widget.CheckBox(this).apply {
            text = t(R.string.ui_027); isChecked = clearAfterSave
            setOnCheckedChangeListener { _, checked -> clearAfterSave = checked; saveState() }
        })
        wrap.addView(android.widget.CheckBox(this).apply {
            text = t(R.string.ui_028); isChecked = haptic
            setOnCheckedChangeListener { _, checked -> haptic = checked; saveState() }
        })
        val items = listOf(
            t(R.string.ui_024) to { refresh() },
            t(R.string.ui_025) to { customsDialog() },
            t(R.string.ui_026) to { showQuickHistory() },
            (t(R.string.ui_029) + " 🇵🇹 🇬🇧") to { languageDialog() })
        items.forEach { (label, action) ->
            wrap.addView(View(this).apply { setBackgroundColor(0x22FFFFFF) }, LinearLayout.LayoutParams(MP, 1))
            wrap.addView(TextView(this).apply {
                text = label; textSize = 16f; setTextColor(Color.WHITE)
                setPadding(dp(4), dp(14), dp(4), dp(14))
                addTapRipple()
                setOnClickListener { closeSheet(); action() }
            }, LinearLayout.LayoutParams(MP, WC))
        }
    }
}

internal fun MainActivity.languageDialog() {
    // Mesma folha inferior (ponto 2): 3 opções, marca ✓ na atual.
    val codes = arrayOf("system", "pt", "en")
    val labels = arrayOf(t(R.string.ui_030), "🇵🇹 Português", "🇬🇧 English")
    val current = prefs.getString("language", "system")
    dialogSheet(t(R.string.ui_029)) { wrap ->
        labels.forEachIndexed { i, label ->
            wrap.addView(TextView(this).apply {
                text = (if (codes[i] == current) "✓ " else "   ") + label
                textSize = 16f; setTextColor(Color.WHITE)
                setPadding(dp(4), dp(14), dp(4), dp(14))
                addTapRipple()
                setOnClickListener {
                    prefs.edit().putString("language", codes[i]).apply()
                    saveState(); closeSheet(); recreate()
                }
            }, LinearLayout.LayoutParams(MP, WC))
        }
    }
}

/** «Acerca»: REGRA UI (Paulo 07-11 15:33) — AlertDialog PEQUENO e CENTRADO
 * com o fundo escurecido, só o texto e o botão «OK». NÃO BottomSheet. */
internal fun MainActivity.aboutDialog() {
    val wrap = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        setPadding(dp(20), dp(18), dp(20), dp(16))
    }
    wrap.addView(TextView(this).apply {
        text = "Graveto Calc ${packageManager.getPackageInfo(packageName, 0).versionName}"
        textSize = 17f; setTextColor(Color.WHITE); setTypeface(typeface, android.graphics.Typeface.BOLD)
        gravity = Gravity.CENTER
        setPadding(0, 0, 0, dp(12))
    })
    wrap.addView(TextView(this).apply {
        text = t(R.string.about_message); textSize = 15f; setTextColor(0xDDFFFFFF.toInt())
        setPadding(dp(4), 0, dp(4), dp(16))
    }, LinearLayout.LayoutParams(MP, WC))
    val dlg = android.app.AlertDialog.Builder(this).setView(wrap).create()
    wrap.addView(TextView(this).apply {
        text = "OK"; textSize = 15f; setTextColor(Color.WHITE); gravity = Gravity.CENTER
        setTypeface(typeface, android.graphics.Typeface.BOLD)
        background = GradientDrawable().apply { setColor(0xFF34C759.toInt()); cornerRadius = dp(22).toFloat() }
        setOnClickListener { dlg.dismiss() }
    }, LinearLayout.LayoutParams(MP, dp(44)))
    dlg.setOnShowListener {
        dlg.window?.setBackgroundDrawable(GradientDrawable().apply {
            setColor(0xFF2B2B30.toInt()); cornerRadius = dp(18).toFloat()
        })
    }
    dlg.show()
}

/** Ícones 24dp do drawer DESENHADOS em canvas (maquete: calculadora, relógio,
 * moedas, download, engrenagem, info) — ZERO recursos novos em res/drawable,
 * na mesma linha da classe TopIcon. */
internal class DrawerIcon(context: Context, private val kind: Kind) : View(context) {
    enum class Kind { HOME, HISTORY, COINS, DOWNLOAD, SETTINGS, INFO }
    private val stroke = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE; strokeCap = Paint.Cap.ROUND; color = Color.WHITE
    }
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL; color = Color.WHITE
    }
    override fun onDraw(c: Canvas) {
        super.onDraw(c)
        val s = minOf(width, height).toFloat()
        stroke.strokeWidth = s / 12f
        val cx = width / 2f; val cy = height / 2f
        val h = s / 2f - stroke.strokeWidth
        when (kind) {
            Kind.HOME -> {                       // calculadora: corpo + grelha 3×3
                c.drawRoundRect(cx - h, cy - h, cx + h, cy + h, s / 8f, s / 8f, stroke)
                val r = s / 18f
                for (i in -1..1) for (j in -1..1)
                    c.drawCircle(cx + j * s / 4f, cy + i * s / 4f, r, fill)
            }
            Kind.HISTORY -> {                    // relógio
                c.drawCircle(cx, cy, h, stroke)
                c.drawLine(cx, cy, cx, cy - h * 0.55f, stroke)
                c.drawLine(cx, cy, cx + h * 0.45f, cy, stroke)
            }
            Kind.COINS -> {                      // duas moedas sobrepostas
                val r = h * 0.62f
                c.drawCircle(cx - s / 6f, cy + s / 6f, r, stroke)
                c.drawCircle(cx + s / 6f, cy - s / 6f, r, stroke)
            }
            Kind.DOWNLOAD -> {                   // seta para baixo + tabuleiro
                c.drawLine(cx, cy - h, cx, cy + h * 0.3f, stroke)
                val a = s / 5f
                c.drawLine(cx, cy + h * 0.3f, cx - a, cy + h * 0.3f - a, stroke)
                c.drawLine(cx, cy + h * 0.3f, cx + a, cy + h * 0.3f - a, stroke)
                c.drawLine(cx - h, cy + h * 0.5f, cx - h, cy + h, stroke)
                c.drawLine(cx + h, cy + h * 0.5f, cx + h, cy + h, stroke)
                c.drawLine(cx - h, cy + h, cx + h, cy + h, stroke)
            }
            Kind.SETTINGS -> {                   // engrenagem: anel + 8 dentes curtos e grossos
                val rAnel = h * 0.42f
                stroke.strokeWidth = s / 9f
                for (k in 0 until 8) {
                    val ang = Math.PI * k / 4
                    c.drawLine(cx + (rAnel * 1.05f * Math.cos(ang)).toFloat(), cy + (rAnel * 1.05f * Math.sin(ang)).toFloat(),
                               cx + (h * 0.88f * Math.cos(ang)).toFloat(), cy + (h * 0.88f * Math.sin(ang)).toFloat(), stroke)
                }
                stroke.strokeWidth = s / 12f
                c.drawCircle(cx, cy, rAnel, stroke)
            }
            Kind.INFO -> {                       // círculo com «i»
                c.drawCircle(cx, cy, h, stroke)
                c.drawCircle(cx, cy - h * 0.4f, s / 14f, fill)
                c.drawLine(cx, cy - h * 0.05f, cx, cy + h * 0.5f, stroke)
            }
        }
    }
}
