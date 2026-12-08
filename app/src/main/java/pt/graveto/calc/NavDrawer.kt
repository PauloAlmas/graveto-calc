package pt.graveto.calc

import android.app.AlertDialog
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.util.Log
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.view.View
import android.view.animation.AccelerateDecelerateInterpolator
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import java.io.File

/** Navigation Drawer (Paulo 05-11-2026 21:30:30, maquete aprovada em anexo).
 *
 * DESIGN (maquete): painel que desliza da esquerda cobrindo ~75% do ecrã;
 * fundo escuro #1E1E1E; cabeçalho em gradiente azul com título «Graveto Calc»
 * e subtítulo; resumo de HOJE; itens com ícone + rótulo — Calculadora,
 * Modo viagem (✈ com estado), Taxas, Histórico, Gerir Moedas, Exportar CSV,
 * divisor, Definições, Acerca; item ativo com destaque verde (pílula); versão no rodapé.
 * 07-11: redesenho (cabeçalho com resumo, Taxas e Modo viagem no menu, rodapé).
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
 * («Calculadora» quando o Conversor está visível; na vista Taxas
 * nenhum item fica ativo, porque Taxas não é item do menu).
 *
 * 06-12 (reorganização a pedido): SECÇÕES com títulos discretos (REGISTO,
 * MODOS, MOEDAS E TAXAS, DADOS, SISTEMA — SISTEMA atrás de divisor);
 * interruptores REAIS (android.widget.Switch) no «Modo viagem» e na
 * «Conversão rápida», em vez de pílulas LIGADO/DESLIGADO; ícones sem
 * repetição (balão de fala para Frases, «?» para Ajuda); «Ajuda» ligada ao
 * mesmo guia do «?» da topbar; rodapé com BuildConfig.VERSION_NAME.
 * O listener do interruptor é a única fonte da ação (fecha o menu e executa-a);
 * tocar na linha apenas alterna o interruptor. */

private const val NAV_BG = 0xFF1E1E1E.toInt()          // fundo do painel (maquete)
private const val NAV_ACTIVE = 0xFF2E7D32.toInt()      // destaque verde do item ativo (maquete)
private const val NAV_DIVIDER = 0xFF3A3A3A.toInt()
private const val NAV_SCRIM = 0.6f                     // alpha máximo da área escurecida

internal fun MainActivity.openNavDrawer() {
    if (navDrawer != null) return
    val w = if (navFrame.width > 0) navFrame.width else resources.displayMetrics.widthPixels
    val panelW = minOf((w * 0.78f).toInt(), dp(340))   // ~78% do ecrã, no máx. 340dp (tablets)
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
    // Cabeçalho: gradiente azul, título, subtítulo e o resumo de HOJE (toque abre o Histórico)
    val header = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        gravity = Gravity.BOTTOM
        setPadding(dp(20), dp(22), dp(20), dp(18))
        background = GradientDrawable(GradientDrawable.Orientation.TL_BR,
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
    val hoje = histBounds(HistPeriod.TODAY)
    val tot = totalEurInRange(this, hoje.first, hoje.second)
    header.addView(TextView(this).apply {
        text = if (tot.second > 0) t(R.string.today_summary, fmt(tot.first), tot.second) else t(R.string.today_none)
        textSize = 13f; setTextColor(Color.WHITE); setSingleLine()
        setTypeface(typeface, android.graphics.Typeface.BOLD)
        background = uiRounded(0x33000000, 16)
        setPadding(dp(12), dp(6), dp(12), dp(6))
        addTapRipple()
        setOnClickListener { closeNavDrawer(); showHistorySheet() }
    }, LinearLayout.LayoutParams(WC, WC).apply { topMargin = dp(14) })
    box.addView(header, LinearLayout.LayoutParams(MP, WC))

    box.addView(View(this), LinearLayout.LayoutParams(MP, dp(8)))
    // ── REGISTO ─────────────────────────────────────────────────────────
    // Cada seleção fecha o menu E executa a navegação/ação.
    addNavSection(box, t(R.string.nav_sec_registro))
    addNavItem(box, DrawerIcon.Kind.HOME, t(R.string.ui_018), active = onConverter) { showTab(true) }
    addNavItem(box, DrawerIcon.Kind.HISTORY, t(R.string.ui_019)) { showHistorySheet() }

    // ── MODOS ────────────────────────────────────────────────────────────
    addNavSection(box, t(R.string.nav_sec_modos))
    // Interruptor REAL: o switch reflete o estado e é ele que dispara a ação.
    addNavSwitchRow(box, DrawerIcon.Kind.PLANE, t(R.string.travel_mode), travelMode) {
        showTab(true); toggleTravelMode()
    }
    addNavItem(box, DrawerIcon.Kind.STORE, t(R.string.market_title)) { openMarketMode() }
    addNavItem(box, DrawerIcon.Kind.SPEECH, t(R.string.phrases_title)) { openPhrasesManager() }

    // ── MOEDAS E TAXAS ───────────────────────────────────────────────────
    addNavSection(box, t(R.string.nav_sec_moedas))
    addNavItem(box, DrawerIcon.Kind.COINS, t(R.string.ui_020)) { gerirMoedasDialog() }
    addNavItem(box, DrawerIcon.Kind.PERCENT, t(R.string.ui_033), active = !onConverter) { showTab(false) }
    // Janela flutuante → «Conversão rápida»: 1 toque no menu (antes só nas
    // Definições). Pede a permissão se faltar.
    addNavSwitchRow(box, DrawerIcon.Kind.WINDOW, t(R.string.nav_overlay), OverlayService.running) {
        toggleOverlay(!OverlayService.running)
    }

    // ── DADOS ────────────────────────────────────────────────────────────
    addNavSection(box, t(R.string.nav_sec_dados))

    // Opção de escolha de formato de exportação
    addNavItem(box, DrawerIcon.Kind.DOWNLOAD, t(R.string.export_title), subtitle = t(R.string.export_records_sub)) { showExportDialog() }
    // Itens de definições (exportar / importar)
    addNavItem(box, DrawerIcon.Kind.DOWNLOAD, t(R.string.export_settings), subtitle = t(R.string.export_settings_sub)) { exportSettingsFile() }
    addNavItem(box, DrawerIcon.Kind.DOWNLOAD, t(R.string.import_settings), subtitle = t(R.string.import_settings_sub), subtitleColor = 0xFFFFB74D.toInt()) { importSettingsFile() }
    addNavItem(box, DrawerIcon.Kind.DOWNLOAD, t(R.string.import_mm_structure), subtitle = t(R.string.import_mm_sub), subtitleColor = 0xFFFFB74D.toInt()) { importMoneyManagerStructure() }


    // ── SISTEMA (separado por divisor) ───────────────────────────────────
    box.addView(View(this).apply { setBackgroundColor(NAV_DIVIDER) },
        LinearLayout.LayoutParams(MP, dp(1)).apply { setMargins(dp(16), dp(8), dp(16), dp(8)) })
    addNavSection(box, t(R.string.nav_sec_sistema))
    addNavItem(box, DrawerIcon.Kind.SETTINGS, t(R.string.ui_022)) { settingsDialog() }
    addNavItem(box, DrawerIcon.Kind.HELP, t(R.string.help_title)) { showHelpSheet() }
    addNavItem(box, DrawerIcon.Kind.INFO, t(R.string.ui_023)) { aboutDialog() }

    // Rodapé: versão via BuildConfig (empurrado para o fundo)
    box.addView(View(this), LinearLayout.LayoutParams(MP, 0, 1f))
    box.addView(TextView(this).apply {
        text = t(R.string.version_label, BuildConfig.VERSION_NAME)
        textSize = 12f; setTextColor(UI_TEXT_FAINT)
        gravity = Gravity.CENTER
        setPadding(0, dp(8), 0, dp(14))
    }, LinearLayout.LayoutParams(MP, WC))
    // Com secções e interruptores o menu pode não caber em ecrãs curtos: ScrollView
    // (fillViewport mantém o rodapé no fundo quando cabe tudo).
    return android.widget.ScrollView(this).apply {
        isFillViewport = true; isVerticalScrollBarEnabled = false
        setBackgroundColor(NAV_BG); elevation = dp(8).toFloat()
        addView(box, FrameLayout.LayoutParams(MP, MP))
    }
}

/** Título de secção do menu: 11sp, maiúsculas, cor secundária (discreto). */
private fun MainActivity.addNavSection(box: LinearLayout, title: String) {
    box.addView(TextView(this).apply {
        text = title; textSize = 11f; setTextColor(UI_TEXT_FAINT)
        setTypeface(typeface, android.graphics.Typeface.BOLD)
        setPadding(dp(24), dp(16), dp(24), dp(6))
    }, LinearLayout.LayoutParams(MP, WC))
}

/** Linha de navegação: ícone + rótulo (+ subtítulo opcional), mín. 48dp. */
private fun MainActivity.addNavItem(box: LinearLayout, kind: DrawerIcon.Kind, label: String,
                                    active: Boolean = false, subtitle: String? = null,
                                    subtitleColor: Int = UI_TEXT_FAINT, action: () -> Unit) {
    val row = LinearLayout(this).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
        minimumHeight = dp(48)
        setPadding(dp(16), dp(8), dp(16), dp(8))
        if (active) background = GradientDrawable().apply {
            setColor(NAV_ACTIVE); cornerRadius = dp(24).toFloat()   // pílula verde = ecrã atual
        } else addTapRipple()
        contentDescription = label
        setOnClickListener {
            if (haptic) it.performHapticFeedback(android.view.HapticFeedbackConstants.KEYBOARD_TAP)
            closeNavDrawer()                                       // selecionar fecha SEMPRE
            action()
        }
    }
    row.addView(DrawerIcon(this, kind), LinearLayout.LayoutParams(dp(24), dp(24)))
    val textCol = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
    textCol.addView(TextView(this).apply {
        text = label; textSize = 16f; setTextColor(Color.WHITE)
    }, LinearLayout.LayoutParams(MP, WC))
    if (!subtitle.isNullOrBlank()) {
        textCol.addView(TextView(this).apply {
            text = subtitle; textSize = 11f; setTextColor(subtitleColor)
        }, LinearLayout.LayoutParams(MP, WC).apply { topMargin = dp(2) })
    }
    row.addView(textCol, LinearLayout.LayoutParams(0, WC, 1f).apply { marginStart = dp(16) })
    box.addView(row, LinearLayout.LayoutParams(MP, WC).apply { setMargins(dp(10), dp(1), dp(10), dp(1)) })
}

/** Linha com interruptor REAL (android.widget.Switch) à direita — «Modo viagem»
 * e «Conversão rápida». O listener do switch é a ÚNICA fonte da ação: fecha o
 * menu e executa-a; tocar na linha apenas alterna o interruptor (mesma folga
 * das Definições). Substitui as pílulas LIGADO/DESLIGADO. */
private fun MainActivity.addNavSwitchRow(box: LinearLayout, kind: DrawerIcon.Kind, label: String,
                                         checked: Boolean, action: () -> Unit) {
    val sw = android.widget.Switch(this).apply { isChecked = checked }   // antes do listener
    val row = LinearLayout(this).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
        minimumHeight = dp(48)
        setPadding(dp(16), 0, dp(16), 0)
        addTapRipple()
        contentDescription = label
        setOnClickListener { sw.toggle() }
    }
    sw.setOnCheckedChangeListener { _, _ ->
        if (haptic) row.performHapticFeedback(android.view.HapticFeedbackConstants.KEYBOARD_TAP)
        closeNavDrawer()                                               // selecionar fecha SEMPRE
        action()
    }
    row.addView(DrawerIcon(this, kind), LinearLayout.LayoutParams(dp(24), dp(24)))
    row.addView(TextView(this).apply {
        text = label; textSize = 16f; setTextColor(Color.WHITE); setPadding(dp(16), 0, 0, 0)
    }, LinearLayout.LayoutParams(0, WC, 1f))
    row.addView(sw, LinearLayout.LayoutParams(WC, WC))
    box.addView(row, LinearLayout.LayoutParams(MP, WC).apply { setMargins(dp(10), dp(1), dp(10), dp(1)) })
}

/** Diálogo de escolha de formato de exportação (CSV vs Money Manager .tsv). */
internal fun MainActivity.showExportDialog() {
    dialogSheet(t(R.string.export_title)) { wrap ->
        wrap.addView(uiRow(t(R.string.export_csv), null) { closeSheet(); exportWithCurrencyCheck { exportCsvFile()?.let { shareCsv(it) } } }, LinearLayout.LayoutParams(MP, WC))
        wrap.addView(uiRow(t(R.string.export_tsv), null) { closeSheet(); exportWithCurrencyCheck { exportCsvFile()?.let { shareMoneyManagerTsv(it) } } }, LinearLayout.LayoutParams(MP, WC))
    }
}

/** Exporta no formato Money Manager .tsv (10 colunas, UTF-16 LE + BOM, CRLF). */
internal fun MainActivity.shareMoneyManagerTsv(f: File) {
    val uri = Uri.parse("content://" + packageName + ".results/" + f.name)
    val i = Intent(Intent.ACTION_SEND).apply {
        type = "text/plain"
        putExtra(Intent.EXTRA_STREAM, uri)
        putExtra(Intent.EXTRA_SUBJECT, "Graveto Calc — Money Manager")
        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }
    startActivity(Intent.createChooser(i, "Exportar registos Money Manager"))
}

/** «Definições»: interruptores + atalhos (nenhuma função perdida na migração do «Mais»). */
internal fun MainActivity.settingsDialog() {
    dialogSheet(t(R.string.ui_022)) { wrap ->
        wrap.addView(uiSwitchRow(t(R.string.ui_027), clearAfterSave) { on -> clearAfterSave = on; saveState() },
            LinearLayout.LayoutParams(MP, WC))
        wrap.addView(uiDivider(), LinearLayout.LayoutParams(MP, 1))
        wrap.addView(uiSwitchRow(t(R.string.ui_028), haptic) { on -> haptic = on; saveState() },
            LinearLayout.LayoutParams(MP, WC))
        wrap.addView(uiDivider(), LinearLayout.LayoutParams(MP, 1))
        // Janela flutuante «Quick Add» (por cima de outras apps; precisa da permissão do sistema)
        wrap.addView(uiSwitchRow(t(R.string.overlay_setting), OverlayService.running) { on ->
            closeSheet(); toggleOverlay(on)
        }, LinearLayout.LayoutParams(MP, WC))
        val canDraw = OverlayService.canDraw(this)
        wrap.addView(TextView(this).apply {      // estado da permissão, sempre visível
            text = (if (canDraw) "✓ " else "⚠ ") + t(if (canDraw) R.string.overlay_status_ok else R.string.overlay_status_missing)
            textSize = 12f; setTextColor(if (canDraw) 0xFF34C759.toInt() else 0xFFFF9F43.toInt())
            setPadding(dp(4), 0, dp(4), dp(8))
        }, LinearLayout.LayoutParams(MP, WC))
        wrap.addView(uiSection(t(R.string.settings_more)), LinearLayout.LayoutParams(MP, WC))
        val rows = listOf(
            Triple(t(R.string.ui_024), null as String?, { refresh() }),
            Triple(t(R.string.travel_mode), null as String?, { travelSettingsSheet() }),
            Triple(t(R.string.ui_025), null as String?, { customsDialog() }),
            Triple(t(R.string.ui_026), null as String?, { showQuickHistory() }),
            Triple(t(R.string.backup_make), null as String?, { startBackupExport() }),
            Triple(t(R.string.backup_restore), null as String?, { startBackupRestore() }),
            Triple(t(R.string.ui_029), "🇵🇹 🇬🇧" as String?, { languageDialog() }))
        rows.forEachIndexed { i, (label, detail, action) ->
            if (i > 0) wrap.addView(uiDivider(), LinearLayout.LayoutParams(MP, 1))
            wrap.addView(uiRow(label, detail) { closeSheet(); action() }, LinearLayout.LayoutParams(MP, WC))
        }
    }
}

internal fun MainActivity.languageDialog() {
    // 3 opções, marca ✓ na atual.
    val codes = arrayOf("system", "pt", "en")
    val labels = arrayOf(t(R.string.ui_030), "🇵🇹 Português", "🇬🇧 English")
    val current = prefs.getString("language", "system")
    dialogSheet(t(R.string.ui_029)) { wrap ->
        labels.forEachIndexed { i, label ->
            if (i > 0) wrap.addView(uiDivider(), LinearLayout.LayoutParams(MP, 1))
            wrap.addView(uiRow(label, if (codes[i] == current) "✓" else null) {
                prefs.edit().putString("language", codes[i]).apply()
                saveState(); closeSheet(); recreate()
            }, LinearLayout.LayoutParams(MP, WC))
        }
    }
}

/** «Acerca»: REGRA UI (Paulo 07-11 15:33) — diálogo PEQUENO e CENTRADO com o fundo
 * escurecido, só o texto e o botão «OK». NÃO BottomSheet. (Visual: Ui.kt) */
internal fun MainActivity.aboutDialog() {
    val ver = try { packageManager.getPackageInfo(packageName, 0).versionName ?: "" } catch (e: Exception) { "" }
    uiDialog { wrap, dismiss ->
        wrap.addView(TextView(this).apply {
            text = "Graveto Calc $ver"
            textSize = 18f; setTextColor(Color.WHITE); setTypeface(typeface, android.graphics.Typeface.BOLD)
            gravity = Gravity.CENTER
            setPadding(0, 0, 0, dp(12))
        })
        wrap.addView(TextView(this).apply {
            text = t(R.string.about_message); textSize = 15f; setTextColor(UI_TEXT_DIM)
            setPadding(dp(4), 0, dp(4), dp(16))
        }, LinearLayout.LayoutParams(MP, WC))
        wrap.addView(uiBtn("OK", UI_OK).apply { setOnClickListener { dismiss() } },
            LinearLayout.LayoutParams(MP, dp(46)).apply { bottomMargin = dp(8) })
    }
}

/** Ícones 24dp do drawer DESENHADOS em canvas (maquete: calculadora, relógio,
 * moedas, download, engrenagem, info) — ZERO recursos novos em res/drawable,
 * na mesma linha da classe TopIcon. */
internal class DrawerIcon(context: Context, private val kind: Kind) : View(context) {
    enum class Kind { HOME, HISTORY, COINS, DOWNLOAD, SETTINGS, INFO, PLANE, PERCENT, WINDOW, STORE, SPEECH, HELP }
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
            Kind.PLANE -> CatGlyphs.drawAt(c, R.drawable.ic_cat_zplane, cx - h, cy - h, 2f * h, Color.WHITE, 2.2f, fill, stroke)
            Kind.PERCENT -> {                    // % : traço + duas rodas
                val r = h * 0.28f
                c.drawLine(cx - h + r, cy + h - r, cx + h - r, cy - h + r, stroke)
                c.drawCircle(cx - h * 0.5f, cy - h * 0.5f, r, stroke)
                c.drawCircle(cx + h * 0.5f, cy + h * 0.5f, r, stroke)
            }
            Kind.WINDOW -> {                     // janela flutuante: retângulo + barra de título
                c.drawRoundRect(cx - h, cy - h * 0.78f, cx + h, cy + h * 0.78f, s / 9f, s / 9f, stroke)
                c.drawLine(cx - h, cy - h * 0.3f, cx + h, cy - h * 0.3f, stroke)
            }
            Kind.STORE -> {                      // loja/balcão: toldo + corpo + porta
                val roof = Path().apply {
                    moveTo(cx - h, cy - h * 0.1f); lineTo(cx - h * 0.72f, cy - h * 0.9f)
                    lineTo(cx + h * 0.72f, cy - h * 0.9f); lineTo(cx + h, cy - h * 0.1f); close()
                }
                c.drawPath(roof, stroke)
                c.drawRect(cx - h * 0.8f, cy - h * 0.1f, cx + h * 0.8f, cy + h * 0.9f, stroke)
                c.drawRect(cx - h * 0.25f, cy + h * 0.3f, cx + h * 0.25f, cy + h * 0.9f, stroke)
            }
            Kind.SPEECH -> {                     // balão de fala (Frases do Mercado): corpo + rabo + 2 linhas
                c.drawRoundRect(cx - h, cy - h * 0.9f, cx + h, cy + h * 0.5f, s / 7f, s / 7f, stroke)
                c.drawLine(cx - h * 0.5f, cy - h * 0.35f, cx + h * 0.5f, cy - h * 0.35f, stroke)
                c.drawLine(cx - h * 0.5f, cy + h * 0.05f, cx + h * 0.15f, cy + h * 0.05f, stroke)
                c.drawLine(cx - h * 0.45f, cy + h * 0.5f, cx - h * 0.45f, cy + h * 0.95f, stroke)
                c.drawLine(cx - h * 0.45f, cy + h * 0.95f, cx - h * 0.05f, cy + h * 0.5f, stroke)
            }
            Kind.HELP -> {                       // «?» em círculo (Ajuda — o guia do «?» do topo)
                c.drawCircle(cx, cy, h, stroke)
                val r = h * 0.42f
                c.drawArc(android.graphics.RectF(cx - r, cy - r, cx + r, cy + r),
                          170f, 250f, false, stroke)          // gancho do ?: aberto em baixo
                c.drawLine(cx + r * 0.5f, cy + r * 0.87f, cx, cy, stroke)   // fim do gancho → centro
                c.drawLine(cx, cy, cx, cy + h * 0.34f, stroke)              // haste
                c.drawCircle(cx, cy + h * 0.66f, s / 15f, fill)             // ponto
            }
            Kind.INFO -> {                       // círculo com «i»
                c.drawCircle(cx, cy, h, stroke)
                c.drawCircle(cx, cy - h * 0.4f, s / 14f, fill)
                c.drawLine(cx, cy - h * 0.05f, cx, cy + h * 0.5f, stroke)
            }
        }
    }
}
