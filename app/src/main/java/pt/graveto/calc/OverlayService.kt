package pt.graveto.calc

import android.animation.ValueAnimator
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.provider.Settings
import android.util.Log
import android.widget.Toast
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.widget.FrameLayout
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import android.widget.TextView
import org.json.JSONArray
import org.json.JSONObject

/**
 * OverlayService — «Quick Add»: janela FLUTUANTE por cima de outras apps (08-11).
 *
 * - Foreground Service (tipo specialUse, notificação com ação «Fechar») + permissão
 *   SYSTEM_ALERT_WINDOW («Sobrepor a outras apps»), pedida em Definições.
 * - Painel compacto arrastável: 2 moedas (do país e a nossa — as do modo viagem), teclado
 *   numérico próprio (NÃO usa o teclado do sistema: janelas flutuantes não-focáveis não
 *   recebem IME de forma fiável), e as 4 categorias MAIS USADAS. Tocar numa categoria grava
 *   a despesa na MESMA base da app (insertExpense) e limpa o valor.
 * - «–» recolhe para uma bolha arrastável (toque = expande); «✕» ou a notificação fecham.
 * - Lê taxas/moedas/categorias da base e das preferências da app — não depende de a
 *   MainActivity estar aberta. Sem dependências externas; tudo desenhado em código.
 */
class OverlayService : Service() {

    companion object {
        @Volatile var running = false
        /** O arranque automático ao abrir a app já foi tentado neste processo (evita avisos em ciclo). */
        @Volatile var autoTried = false
        const val ACTION_STOP = "pt.graveto.calc.action.STOP_OVERLAY"
        /** «Expandir»: valor (número com ponto decimal) e moeda entregues à app principal. */
        const val EXTRA_AMOUNT = "pt.graveto.calc.extra.AMOUNT"
        const val EXTRA_CODE = "pt.graveto.calc.extra.CODE"
        private const val CHANNEL = "quick_add"
        private const val NOTIF_ID = 4101

        /** Permissão «sobrepor a outras apps» concedida? (abaixo de API 23 é implícita) */
        fun canDraw(ctx: Context): Boolean = Build.VERSION.SDK_INT < 23 || Settings.canDrawOverlays(ctx)

        fun start(ctx: Context) {
            val i = Intent(ctx, OverlayService::class.java)
            if (Build.VERSION.SDK_INT >= 26) ctx.startForegroundService(i) else ctx.startService(i)
        }

        fun stop(ctx: Context) { ctx.stopService(Intent(ctx, OverlayService::class.java)) }
    }

    private lateinit var wm: WindowManager
    private val ui = Handler(Looper.getMainLooper())
    private var panel: View? = null
    private var bubble: View? = null
    private lateinit var panelLp: WindowManager.LayoutParams
    private lateinit var bubbleLp: WindowManager.LayoutParams

    private val rates = HashMap<String, Double>()
    private val customSyms = HashSet<String>()
    private var codes = arrayOf("THB", "EUR")        // [moeda do país, a nossa]
    private var active = 0                           // linha onde se escreve
    private var buf = ""                             // «12,5»
    private var cats: List<CatDef> = emptyList()        // categorias PRINCIPAIS (a barra da janela)
    private var allCats: List<CatDef> = emptyList()     // todas (principais + subcategorias) do perfil ativo
    private var subPopup: View? = null                  // popup das subcategorias (2.ª janela flutuante)
    private val amountViews = ArrayList<TextView>()
    private val rowBoxes = ArrayList<LinearLayout>()
    private var statusView: TextView? = null
    private var lastSaveAt = 0L
    private var sizeIdx = 1                          // 0 = Pequeno · 1 = Médio · 2 = Grande
    private val keyViews = ArrayList<TextView>()     // teclas e linhas: a animação de tamanho altera-lhes a altura
    private var sizeButton: TextView? = null
    private var sizeAnim: ValueAnimator? = null

    // ------------------------------------------------------------ ciclo de vida
    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        wm = getSystemService(Context.WINDOW_SERVICE) as WindowManager
        startAsForeground()                          // 1.º: obrigatório poucos segundos após startForegroundService
        try { loadData() } catch (e: Exception) { Log.e("OverlayService", "loadData falhou", e) }   // nunca fechar a app por dados em mau estado
        val prefs = getSharedPreferences("graveto", Context.MODE_PRIVATE)
        sizeIdx = prefs.getInt("overlaySize", 1).coerceIn(0, 2)
        panelLp = newParams(widthFor(sizeIdx))
        bubbleLp = newParams(WindowManager.LayoutParams.WRAP_CONTENT)
        panelLp.x = prefs.getInt("overlayX", dp(16)); panelLp.y = prefs.getInt("overlayY", dp(140))
        bubbleLp.x = panelLp.x; bubbleLp.y = panelLp.y
        showPanel()
        running = true
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) { stopByUser(); return START_NOT_STICKY }
        // arranque repetido com a janela já ligada (ex.: tocar outra vez no menu): garante que está visível
        if (running && panel == null && bubble == null) showPanel()
        return START_NOT_STICKY                      // não renasce sozinho: só abre por ação do utilizador
    }

    override fun onDestroy() {
        running = false
        ui.removeCallbacksAndMessages(null)
        sizeAnim?.cancel()
        dismissSubPopup()
        removeQuietly(panel); removeQuietly(bubble)
        panel = null; bubble = null
        super.onDestroy()
    }

    /** Fecho pedido pelo utilizador (✕ ou «Fechar» na notificação): também desliga o «quero a janela». */
    private fun stopByUser() {
        dismissSubPopup()
        getSharedPreferences("graveto", Context.MODE_PRIVATE).edit().putBoolean("overlayWanted", false).apply()
        stopSelf()
    }

    // ------------------------------------------------------------ notificação (obrigatória)
    private fun startAsForeground() {
        val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        if (Build.VERSION.SDK_INT >= 26) {
            nm.createNotificationChannel(
                NotificationChannel(CHANNEL, getString(R.string.overlay_title), NotificationManager.IMPORTANCE_LOW))
        }
        val flags = PendingIntent.FLAG_UPDATE_CURRENT or (if (Build.VERSION.SDK_INT >= 23) PendingIntent.FLAG_IMMUTABLE else 0)
        val stopPi = PendingIntent.getService(this, 1, Intent(this, OverlayService::class.java).setAction(ACTION_STOP), flags)
        val openPi = PendingIntent.getActivity(this, 2, Intent(this, MainActivity::class.java), flags)
        val b = if (Build.VERSION.SDK_INT >= 26) Notification.Builder(this, CHANNEL) else Notification.Builder(this)
        b.setSmallIcon(android.R.drawable.ic_menu_edit)
            .setContentTitle(getString(R.string.overlay_title))
            .setContentText(getString(R.string.overlay_notif_text))
            .setContentIntent(openPi)
            .setOngoing(true)
            .addAction(android.R.drawable.ic_menu_close_clear_cancel, getString(R.string.overlay_close), stopPi)
        val n = b.build()
        if (Build.VERSION.SDK_INT >= 34) startForeground(NOTIF_ID, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
        else startForeground(NOTIF_ID, n)
    }

    // ------------------------------------------------------------ dados
    private fun loadData() {
        val prefs = getSharedPreferences("graveto", Context.MODE_PRIVATE)
        rates.clear(); customSyms.clear()
        val r = prefs.getString("rates", null)
        if (r != null) {
            val o = JSONObject(r)
            o.keys().forEach { rates[it] = o.getDouble(it) }
        } else {
            rates.putAll(mapOf("EUR" to 1.0, "THB" to 37.5, "BRL" to 6.12, "CNY" to 7.5, "LAK" to 24920.0, "USD" to 1.10, "GBP" to 0.85))
        }
        val arr = JSONArray(prefs.getString("customs", "[]"))
        for (i in 0 until arr.length()) {
            val o = arr.getJSONObject(i)
            customSyms.add(o.getString("s"))
            val base = rates[o.getString("b")]
            if (base != null) rates[o.getString("s")] = base * o.getDouble("r")
        }
        // Par de moedas: o do modo viagem [país, nossa]; sem ele, a 1.ª não-EUR da lista + EUR.
        val travel = prefs.getString("travelList", "")!!.split(",").filter { it.isNotBlank() }
        if (travel.size == 2) {
            val homeIdx = prefs.getInt("travelHomeIdx", 1).coerceIn(0, 1)
            codes = arrayOf(travel[1 - homeIdx], travel[homeIdx])
        } else {
            val normal = prefs.getString("sel", "USD,EUR,GBP,JPY,CNY")!!.split(",").filter { it.isNotBlank() }
            codes = arrayOf(normal.firstOrNull { it != "EUR" } ?: "USD", "EUR")
        }
        // Categorias PRINCIPAIS do perfil ativo: as mais usadas primeiro, depois as restantes (a barra desliza).
        allCats = loadCategoriesFromDb(this)
        val tops = topLevelCats(allCats)
        val ordered = ArrayList<CatDef>()
        topCategoryNames(this, 80).forEach { nome ->
            val c = tops.firstOrNull { it.nome == nome }
            if (c != null && ordered.none { it.nome == c.nome }) ordered.add(c)
        }
        for (c in tops) if (ordered.none { it.nome == c.nome }) ordered.add(c)
        cats = ordered
    }

    private fun conv(v: Double, from: String, to: String): Double? {
        val a = rates[from] ?: return null
        val b = rates[to] ?: return null
        if (a == 0.0) return null
        return v / a * b
    }

    private fun flagOf(c: String): String {
        if (c == "EUR") return "\uD83C\uDDEA\uD83C\uDDFA"
        if (c.length != 3 || c.startsWith("X") || customSyms.contains(c)) return "\uD83E\uDE99"
        val a = 0x1F1E6 + (c[0] - 'A'); val b = 0x1F1E6 + (c[1] - 'A')
        return String(Character.toChars(a)) + String(Character.toChars(b))
    }

    // ------------------------------------------------------------ janelas
    private fun dp(v: Int): Int = (v * resources.displayMetrics.density).toInt()

    private fun overlayType(): Int =
        if (Build.VERSION.SDK_INT >= 26) WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY else legacyType()

    @Suppress("DEPRECATION")
    private fun legacyType(): Int = WindowManager.LayoutParams.TYPE_PHONE

    private fun newParams(width: Int): WindowManager.LayoutParams {
        val p = WindowManager.LayoutParams(
            width, WindowManager.LayoutParams.WRAP_CONTENT, overlayType(),
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL,
            PixelFormat.TRANSLUCENT)
        p.gravity = Gravity.TOP or Gravity.START
        return p
    }

    private fun rounded(color: Int, radiusDp: Int): GradientDrawable =
        GradientDrawable().apply { setColor(color); cornerRadius = dp(radiusDp).toFloat() }

    private fun removeQuietly(v: View?) {
        if (v == null) return
        try { wm.removeView(v) } catch (e: Exception) { /* já removida */ }
    }

    private fun savePos(lp: WindowManager.LayoutParams) {
        getSharedPreferences("graveto", Context.MODE_PRIVATE).edit()
            .putInt("overlayX", lp.x).putInt("overlayY", lp.y).apply()
    }

    /** Arrasta a janela [target] ao mexer em [handle]; um toque sem mexer chama [onTap]. */
    private fun attachDrag(handle: View, target: View, lp: WindowManager.LayoutParams, onTap: (() -> Unit)?) {
        var startX = 0; var startY = 0
        var downX = 0f; var downY = 0f
        var moved = false
        handle.setOnTouchListener { _, ev ->
            when (ev.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    startX = lp.x; startY = lp.y; downX = ev.rawX; downY = ev.rawY; moved = false; true
                }
                MotionEvent.ACTION_MOVE -> {
                    val dx = (ev.rawX - downX).toInt(); val dy = (ev.rawY - downY).toInt()
                    if (!moved && (Math.abs(dx) > dp(4) || Math.abs(dy) > dp(4))) moved = true
                    if (moved) {
                        dismissSubPopup()                      // o popup não acompanha a janela: fecha ao arrastar
                        lp.x = startX + dx; lp.y = startY + dy
                        try { wm.updateViewLayout(target, lp) } catch (e: Exception) { /* janela já removida */ }
                    }
                    true
                }
                MotionEvent.ACTION_UP -> {
                    if (moved) savePos(lp) else onTap?.invoke()
                    true
                }
                else -> true
            }
        }
    }

    private fun showPanel() {
        removeQuietly(bubble); bubble = null
        panelLp.x = bubbleLp.x; panelLp.y = bubbleLp.y
        val v = buildPanel()
        panel = v
        try {
            wm.addView(v, panelLp)
        } catch (e: Exception) {
            // BadTokenException = sem permissão «Sobrepor a outras apps»: dizer porquê, nunca falhar em silêncio
            Log.e("OverlayService", "addView falhou", e)
            Toast.makeText(this, getString(R.string.overlay_failed), Toast.LENGTH_LONG).show()
            stopSelf(); return
        }
        refresh()
    }

    private fun showBubble() {
        dismissSubPopup()
        removeQuietly(panel); panel = null
        bubbleLp.x = panelLp.x; bubbleLp.y = panelLp.y
        val b = TextView(this).apply {
            text = "+"; textSize = 26f; setTextColor(Color.WHITE); gravity = Gravity.CENTER
            setTypeface(typeface, Typeface.BOLD)
            background = GradientDrawable().apply { shape = GradientDrawable.OVAL; setColor(0xFF34C759.toInt()) }
            elevation = dp(8).toFloat()
            minWidth = dp(52); minHeight = dp(52)
        }
        bubble = b
        attachDrag(b, b, bubbleLp) { showPanel() }   // toque = expandir
        try {
            wm.addView(b, bubbleLp)
        } catch (e: Exception) {
            Log.e("OverlayService", "addView (bolha) falhou", e)
            Toast.makeText(this, getString(R.string.overlay_failed), Toast.LENGTH_LONG).show()
            stopSelf()
        }
    }

    // ------------------------------------------------------------ tamanhos (Pequeno · Médio · Grande)
    private fun widthFor(i: Int): Int = dp(intArrayOf(236, 300, 344)[i.coerceIn(0, 2)])
    private fun keyHeightFor(i: Int): Int = dp(intArrayOf(30, 38, 48)[i.coerceIn(0, 2)])
    private fun rowHeightFor(i: Int): Int = dp(intArrayOf(36, 44, 52)[i.coerceIn(0, 2)])

    private fun sizeLetter(i: Int): String = getString(intArrayOf(R.string.overlay_size_s, R.string.overlay_size_m, R.string.overlay_size_l)[i.coerceIn(0, 2)])

    private fun sizeName(i: Int): String = getString(intArrayOf(R.string.overlay_size_small, R.string.overlay_size_medium, R.string.overlay_size_large)[i.coerceIn(0, 2)])

    /** Alterna entre os 3 tamanhos com animação suave: largura da janela (WindowManager.LayoutParams)
     * e altura das teclas/linhas interpoladas ao mesmo tempo; o tamanho fica guardado. */
    private fun cycleSize() {
        dismissSubPopup()
        val target = (sizeIdx + 1) % 3
        val w0 = panelLp.width; val w1 = widthFor(target)
        val k0 = keyHeightFor(sizeIdx); val k1 = keyHeightFor(target)
        val r0 = rowHeightFor(sizeIdx); val r1 = rowHeightFor(target)
        sizeIdx = target
        getSharedPreferences("graveto", Context.MODE_PRIVATE).edit().putInt("overlaySize", target).apply()
        sizeButton?.text = sizeLetter(target)
        flash(getString(R.string.overlay_size_fmt, sizeName(target)), true)
        sizeAnim?.cancel()
        sizeAnim = ValueAnimator.ofFloat(0f, 1f).apply {
            duration = 220
            addUpdateListener { a ->
                val f = a.animatedValue as Float
                panelLp.width = (w0 + (w1 - w0) * f).toInt()
                val kh = (k0 + (k1 - k0) * f).toInt()
                val rh = (r0 + (r1 - r0) * f).toInt()
                for (v in keyViews) {
                    val lp = v.layoutParams
                    lp.height = kh
                    v.layoutParams = lp
                }
                for (row in rowBoxes) {
                    val lp = row.layoutParams
                    lp.height = rh
                    row.layoutParams = lp
                }
                val p = panel
                if (p != null) { try { wm.updateViewLayout(p, panelLp) } catch (e: Exception) { /* janela já removida */ } }
            }
            start()
        }
    }

    // ------------------------------------------------------------ saídas para a app principal
    /** Traz a app principal para a frente (opcionalmente com o valor da calculadora). Chamado ENQUANTO
     * a janela flutuante ainda está visível: é isso que permite ao Android abrir a atividade a partir
     * de um serviço (exceção da permissão «Sobrepor a outras apps»). */
    private fun openMainApp(amount: String?, code: String?) {
        val i = Intent(this, MainActivity::class.java).addFlags(
            Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_REORDER_TO_FRONT or Intent.FLAG_ACTIVITY_SINGLE_TOP)
        if (amount != null && code != null) { i.putExtra(EXTRA_AMOUNT, amount); i.putExtra(EXTRA_CODE, code) }
        try { startActivity(i) } catch (e: Exception) { Log.e("OverlayService", "abrir a app falhou", e) }
    }

    /** ✕ (sem valor) ou ↗ «Expandir» (com o valor): fecha a janela e abre a app principal. */
    private fun closeToApp(withValue: Boolean) {
        val v = amount()
        if (withValue && v != null && v > 0.0) openMainApp(v.toString(), codes[active]) else openMainApp(null, null)
        stopByUser()
    }

    private fun headButton(label: String, onClick: () -> Unit): TextView = TextView(this).apply {
        text = label; textSize = 16f; setTextColor(0xB3FFFFFF.toInt()); gravity = Gravity.CENTER
        setOnClickListener { onClick() }
    }

    private fun buildPanel(): View {
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = rounded(0xF21C1C20.toInt(), 18)
            setPadding(dp(10), dp(4), dp(10), dp(10))
            elevation = dp(10).toFloat()
        }
        keyViews.clear()
        // Cabeçalho: arrastar · [tamanho P/M/G] · [↗ expandir] · [– recolher] · [✕ fechar]
        val head = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        val status = TextView(this).apply {
            text = getString(R.string.overlay_title); textSize = 12f; setTextColor(0xB3FFFFFF.toInt())
            setSingleLine(); gravity = Gravity.CENTER_VERTICAL
        }
        statusView = status
        head.addView(status, LinearLayout.LayoutParams(0, dp(34), 1f))
        val sizeBtn = headButton(sizeLetter(sizeIdx)) { cycleSize() }.apply {
            textSize = 13f; setTypeface(typeface, Typeface.BOLD)
            contentDescription = getString(R.string.overlay_resize)
        }
        sizeButton = sizeBtn
        head.addView(sizeBtn, LinearLayout.LayoutParams(dp(34), dp(34)))
        head.addView(headButton("↗") { closeToApp(true) }.apply { contentDescription = getString(R.string.overlay_expand) },
            LinearLayout.LayoutParams(dp(34), dp(34)))
        head.addView(headButton("–") { showBubble() }, LinearLayout.LayoutParams(dp(34), dp(34)))
        head.addView(headButton("✕") { closeToApp(false) }.apply { contentDescription = getString(R.string.overlay_close) },
            LinearLayout.LayoutParams(dp(34), dp(34)))
        box.addView(head, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(34)))
        attachDrag(status, box, panelLp, null)

        // Duas moedas: tocar escolhe onde se escreve; a outra mostra o valor convertido
        amountViews.clear(); rowBoxes.clear()
        for (k in 0..1) {
            val row = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
                setPadding(dp(10), 0, dp(10), 0)
                setOnClickListener { active = k; refresh() }
            }
            row.addView(TextView(this).apply { text = flagOf(codes[k]); textSize = 20f })
            row.addView(TextView(this).apply {
                text = codes[k]; textSize = 14f; setTextColor(Color.WHITE)
                setTypeface(typeface, Typeface.BOLD); setPadding(dp(8), 0, dp(8), 0)
            })
            val amt = TextView(this).apply {
                textSize = 20f; setTextColor(Color.WHITE); setTypeface(typeface, Typeface.BOLD)
                gravity = Gravity.END or Gravity.CENTER_VERTICAL; setSingleLine()
            }
            row.addView(amt, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, 1f))
            amountViews.add(amt); rowBoxes.add(row)
            box.addView(row, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, rowHeightFor(sizeIdx)).apply { topMargin = dp(4) })
        }

        // Teclado numérico compacto 3x4
        val keys = listOf("7", "8", "9", "4", "5", "6", "1", "2", "3", ",", "0", "⌫")
        for (r in 0 until 4) {
            val line = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
            for (c in 0 until 3) {
                val label = keys[r * 3 + c]
                val key = TextView(this).apply {
                    text = label; textSize = 17f; setTextColor(Color.WHITE); gravity = Gravity.CENTER
                    background = rounded(0xFF2C2C34.toInt(), 10)
                    setOnClickListener { onKey(label) }
                    if (label == "⌫") setOnLongClickListener { buf = ""; refresh(); true }
                }
                keyViews.add(key)
                line.addView(key, LinearLayout.LayoutParams(0, keyHeightFor(sizeIdx), 1f).apply { setMargins(dp(2), dp(2), dp(2), dp(2)) })
            }
            box.addView(line, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
                topMargin = if (r == 0) dp(6) else 0
            })
        }

        // Categorias principais do perfil ativo: barra com SCROLL HORIZONTAL (mais usadas primeiro)
        val catRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        for (cat in cats) {
            val cell = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER_HORIZONTAL
                setPadding(0, dp(4), 0, 0)
                setOnClickListener { onCategoryTap(cat, it) }
            }
            cell.addView(CatGlyphView(this).apply {
                background = GradientDrawable().apply { shape = GradientDrawable.OVAL; setColor(cat.cor) }
                icon = cat.icon
                glyphColor = 0xFF1B1E24.toInt(); glyphScale = 0.6f
            }, LinearLayout.LayoutParams(dp(42), dp(42)))
            cell.addView(TextView(this).apply {
                text = cat.nome; textSize = 10f; setTextColor(0xFFDDDDDD.toInt()); gravity = Gravity.CENTER
                setSingleLine(); ellipsize = android.text.TextUtils.TruncateAt.END
            }, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT))
            catRow.addView(cell, LinearLayout.LayoutParams(dp(60), LinearLayout.LayoutParams.WRAP_CONTENT))
        }
        val catScroll = HorizontalScrollView(this).apply {
            isHorizontalScrollBarEnabled = false
            overScrollMode = View.OVER_SCROLL_NEVER
            addView(catRow, FrameLayout.LayoutParams(FrameLayout.LayoutParams.WRAP_CONTENT, FrameLayout.LayoutParams.WRAP_CONTENT))
        }
        box.addView(catScroll, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
            topMargin = dp(6)
        })
        return box
    }

    // ------------------------------------------------------------ subcategorias (popup)
    /** Categoria SEM subcategorias grava logo; COM subcategorias abre o popup (como na app principal). */
    private fun onCategoryTap(cat: CatDef, anchor: View) {
        if (childrenOf(allCats, cat.nome).isEmpty()) { dismissSubPopup(); save(cat) } else showSubPopup(cat, anchor)
    }

    private fun dismissSubPopup() {
        removeQuietly(subPopup)
        subPopup = null
    }

    /**
     * Popup (2.ª janela flutuante, por baixo da janela principal — ou por cima se não couber) com
     * [Gravar Geral] (grava na categoria principal) e a lista das subcategorias. Escolher grava e
     * fecha; tocar fora também fecha (FLAG_WATCH_OUTSIDE_TOUCH).
     */
    private fun showSubPopup(cat: CatDef, anchor: View) {
        dismissSubPopup()
        val subs = childrenOf(allCats, cat.nome)
        val popupW = dp(224)
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = rounded(0xF2232328.toInt(), 16)
            setPadding(dp(8), dp(8), dp(8), dp(8))
            elevation = dp(12).toFloat()
        }
        box.addView(TextView(this).apply {
            text = getString(R.string.overlay_sub_title, cat.nome)
            textSize = 12f; setTextColor(0xB3FFFFFF.toInt()); setSingleLine()
            ellipsize = android.text.TextUtils.TruncateAt.END
            setPadding(dp(6), 0, dp(6), dp(6))
        }, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT))
        box.addView(TextView(this).apply {
            text = getString(R.string.overlay_save_general)
            textSize = 14f; setTextColor(Color.WHITE); setTypeface(typeface, Typeface.BOLD); gravity = Gravity.CENTER
            background = rounded(0xFF34C759.toInt(), 18)
            setPadding(dp(14), dp(10), dp(14), dp(10))
            setOnClickListener { dismissSubPopup(); save(cat) }          // «Gravar Geral» = na principal
        }, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT))
        val list = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        subs.forEach { sub ->
            val row = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
                setPadding(dp(6), dp(4), dp(6), dp(4))
                setOnClickListener { dismissSubPopup(); save(sub) }
            }
            row.addView(CatGlyphView(this).apply {
                background = GradientDrawable().apply { shape = GradientDrawable.OVAL; setColor(sub.cor) }
                icon = sub.icon
                glyphColor = 0xFF1B1E24.toInt(); glyphScale = 0.6f
            }, LinearLayout.LayoutParams(dp(32), dp(32)))
            row.addView(TextView(this).apply {
                text = sub.nome; textSize = 14f; setTextColor(Color.WHITE); setSingleLine()
                ellipsize = android.text.TextUtils.TruncateAt.END; setPadding(dp(10), 0, 0, 0)
            }, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
            list.addView(row, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(44)))
        }
        // lista rolável com altura máxima (≈ 4 subcategorias visíveis)
        val listH = minOf(subs.size * dp(44), dp(176))
        box.addView(android.widget.ScrollView(this).apply { addView(list) },
            LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, listH).apply { topMargin = dp(6) })
        box.setOnTouchListener { _, ev ->
            if (ev.actionMasked == MotionEvent.ACTION_OUTSIDE) { dismissSubPopup(); true } else false
        }

        val lp = WindowManager.LayoutParams(
            popupW, WindowManager.LayoutParams.WRAP_CONTENT, overlayType(),
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or
                WindowManager.LayoutParams.FLAG_WATCH_OUTSIDE_TOUCH,
            PixelFormat.TRANSLUCENT)
        lp.gravity = Gravity.TOP or Gravity.START
        // posição: centrado sobre a janela principal; por baixo dela se couber, senão por cima
        box.measure(View.MeasureSpec.makeMeasureSpec(popupW, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED))
        val popupH = box.measuredHeight
        val ph = panel?.height ?: dp(300)
        val screenH = resources.displayMetrics.heightPixels
        lp.x = (panelLp.x + (panelLp.width - popupW) / 2).coerceAtLeast(0)
        var y = panelLp.y + ph + dp(6)
        if (y + popupH > screenH - dp(48)) y = panelLp.y - popupH - dp(6)
        lp.y = y.coerceAtLeast(0)
        try {
            wm.addView(box, lp)
            subPopup = box
        } catch (e: Exception) {
            Log.e("OverlayService", "popup de subcategorias falhou", e)
            save(cat)                                 // nunca perder o toque: grava na principal
        }
    }

    // ------------------------------------------------------------ lógica
    private fun amount(): Double? = buf.replace(',', '.').toDoubleOrNull()

    private fun onKey(k: String) {
        when (k) {
            "⌫" -> { if (buf.isNotEmpty()) buf = buf.dropLast(1) }
            "," -> { if (!buf.contains(",")) buf = if (buf.isEmpty()) "0," else "$buf," }
            else -> {
                val dec = buf.indexOf(',')
                if (dec >= 0) { if (buf.length - dec - 1 < 2) buf += k }      // máx. 2 casas decimais
                else if (buf == "0") buf = k                                  // sem zeros à esquerda
                else if (buf.length < 9) buf += k
            }
        }
        refresh()
    }

    private fun refresh() {
        val v = amount() ?: 0.0
        for (k in 0..1) {
            if (k >= amountViews.size) return
            val isActive = k == active
            rowBoxes[k].background = rounded(if (isActive) 0xFF1E4C9A.toInt() else 0xFF2A2A31.toInt(), 12)
            amountViews[k].text = if (isActive) {
                if (buf.isEmpty()) "0" else buf
            } else {
                val c = conv(v, codes[active], codes[k])
                if (c == null) "—" else AmountEditing.display(c)
            }
        }
    }

    private fun flash(msg: String, good: Boolean) {
        val st = statusView ?: return
        st.text = msg
        st.setTextColor(if (good) 0xFF34C759.toInt() else 0xFFFF9F43.toInt())
        ui.removeCallbacksAndMessages(null)
        ui.postDelayed({
            st.text = getString(R.string.overlay_title); st.setTextColor(0xB3FFFFFF.toInt())
        }, 1800)
    }

    private fun save(cat: CatDef) {
        val now = System.currentTimeMillis()
        if (now - lastSaveAt < 400) return                       // debounce: toque duplo acidental
        val v = amount()
        if (v == null || v == 0.0) { flash(getString(R.string.enter_amount_first), false); return }
        val code = codes[active]
        val eur = if (code == "EUR") null else conv(v, code, "EUR")?.takeIf { it.isFinite() }   // taxa do MOMENTO
        if (insertExpense(this, now, v, code, cat.nome, "", eur)) {
            lastSaveAt = now
            flash(getString(R.string.overlay_saved, AmountEditing.display(v), code, cat.nome), true)
            buf = ""
            refresh()
        } else flash(getString(R.string.ui_049), false)
    }
}
