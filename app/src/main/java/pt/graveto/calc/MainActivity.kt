package pt.graveto.calc

import android.animation.ValueAnimator
import android.app.Activity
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

internal const val MP = ViewGroup.LayoutParams.MATCH_PARENT
internal const val WC = ViewGroup.LayoutParams.WRAP_CONTENT

/**
 * MainActivity — ponto de entrada da app.
 *
 * Dona do estado partilhado (campos), do ciclo de vida e dos gestos globais
 * (dispatchTouchEvent / onBackPressed). Os blocos funcionais vivem nos
 * componentes: CalculatorScreen, CurrencyListComponent, KeypadComponent,
 * DatabaseModule, TaxasScreen e BottomSheet.
 */
class MainActivity : Activity() {
    override fun attachBaseContext(base: android.content.Context) { super.attachBaseContext(languageContext(base)) }


    /** true quando a lista de taxas já foi construída (lateinit só pode ser lida neste ficheiro). */
    internal fun ratesBoxReady(): Boolean = ::ratesBox.isInitialized

    data class Custom(val sym: String, val name: String, val base: String, val rate: Double)

    internal lateinit var prefs: SharedPreferences
    internal val perEur = HashMap<String, Double>()          // unidades de cada moeda por 1 EUR
    internal val customs = ArrayList<Custom>()
    // Lista de moedas ATIVA. Modo normal = as 5 do utilizador (normalSelected);
    // Modo viagem = só 2 (travelSelected: [moeda do país, a nossa]). O resto do código
    // continua a usar `selected` sem saber em que modo está (ver TravelMode.kt).
    internal val normalSelected = ArrayList<String>()
    internal val travelSelected = ArrayList<String>()
    internal val selected: ArrayList<String> get() = if (travelMode) travelSelected else normalSelected
    internal var travelMode = false
    // Modo Mercado / Frases do Mercado (MarketMode.kt): ecrãs por cima de tudo, dentro de navFrame
    internal var market: MarketSession? = null
    internal var marketView: View? = null
    internal var phrasesView: View? = null
    internal var marketTts: android.speech.tts.TextToSpeech? = null
    internal var marketTtsReady = false
    internal var normalSel = 0                  // linha selecionada do modo normal enquanto em viagem
    internal var travelSel = 0                  // linha selecionada do modo viagem enquanto em normal
    internal var travelHomeIdx = 1              // posição da «nossa moeda» no par de viagem (0/1): acompanha o arrasto
    internal var barDragging = false            // a arrastar uma categoria na barra: sem gestos globais por baixo
    internal var profileLabel: TextView? = null   // «Dia a Dia ▾» por cima da barra (ProfilesUi.kt)
    internal var todayLabel: TextView? = null     // «Hoje: 18,54 EUR»
    internal var subPopup: View? = null           // popup rápido das subcategorias (ActionBarComponent.kt)
    internal var trashZone: View? = null          // zona do caixote durante o arrasto de uma categoria
    internal var barOrganize = false            // MODO ORGANIZAR da barra: arrastar = mover, tocar = editar
    internal var organizeBanner: View? = null   // faixa «Organizar… [Concluir]» por cima da barra
    internal var overlayPending = false         // à espera da permissão «sobrepor outras apps» (Definições do sistema)
    internal var lastRowTapAt = 0L              // duplo toque numa linha (CurrencyListComponent)
    internal var lastRowTapIdx = -1
    internal var pulse: ValueAnimator? = null
    internal var selRowBg: GradientDrawable? = null
    internal var placeholderView: TextView? = null
    internal val pulseHandler = android.os.Handler(android.os.Looper.getMainLooper())
    internal var pulseResume: Runnable? = null
    internal val favs = LinkedHashSet<String>()
    internal var base = "EUR"
    internal var updated = ""
    internal var sel = 0
    internal var expr = ""
    internal var savedCursor = -1
    internal var retainedValue: Double? = null
    internal var lastValidResult = 0.0
    internal val titleViews = ArrayList<TextView>()
    internal fun currentValue(): Double? {
        retainedValue?.let { return it }
        if(expr.isBlank()) { lastValidResult = 0.0; return 0.0 }
        val evaluated = eval(expr)
        if(evaluated != null) lastValidResult = evaluated
        return evaluated ?: lastValidResult
    }
    // Gravação estrita (correção 07-11, defeito confirmado nas análises Replit/Instinct):
    // só grava o valor da expressão ATUAL; NUNCA cai no lastValidResult — antes,
    // uma expressão que não avalia (ex.: 1÷0) gravava o resultado anterior.
    // Com a linha vazia, usa o valor retido da conversão de moeda (fluxo legítimo).
    internal fun valueForSaving(): Double? {
        if(expr.isBlank()) return retainedValue?.takeIf { it.isFinite() }
        return eval(expr)?.takeIf { it.isFinite() }
    }
    internal var activeEditor: EditText? = null
    internal val amountViews = ArrayList<TextView>()
    internal var updatingEditor = false
    internal var haptic = true
    internal var clearAfterSave = true                    // 066 (Paulo 02:26): defeito ON
    internal var onConverter = true

    internal lateinit var tabConv: TopIcon
    internal lateinit var shareButton: TopIcon
    internal lateinit var tabRates: TopIcon
    internal lateinit var convView: LinearLayout
    internal lateinit var rowsBox: LinearLayout
    internal lateinit var ratesScroll: ScrollView
    internal lateinit var ratesBox: LinearLayout
    internal lateinit var topButton: TextView
    internal var refreshing = false
    internal var refreshLabel: TextView? = null
    internal var chartCode = "CNY"
    internal var chartPeriod = "1M"
    internal var chartPlot: View? = null
    internal var historyTouch = false
    internal val history = HashMap<String, List<Pair<String,Double>>>()
    internal val historyBusy = HashSet<String>()
    internal val historyFailed = HashSet<String>()
    internal lateinit var contentBox: FrameLayout
    internal val rowViews = ArrayList<View>()

    // Navigation Drawer (vc59, Paulo 05-11-2026 21:30:30): moldura exterior +
    // painel/scrim do menu lateral — ver NavDrawer.kt.
    internal lateinit var navFrame: FrameLayout
    internal var navDrawer: View? = null
    internal var navScrim: View? = null

    internal fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()

    // REGRA GLOBAL (Paulo 16:18:10): avisos temporários NUNCA na base do ecrã
    // (a palma da mão tapa) — sempre TOPO ou CENTRO. Como Toast.setGravity é
    // ignorado para text toasts no target atual, o aviso é uma pílula PRÓPRIA
    // ancorada no código ao topo do contentBox (posição nossa, não do sistema).
    internal var toastView: View? = null
    internal val toastHandler = android.os.Handler(android.os.Looper.getMainLooper())
    internal var tipView: View? = null                         // balão do long press
    internal val tipHandler = android.os.Handler(android.os.Looper.getMainLooper())
    internal fun toast(s: String, durMs: Long = 2200) {
        if (!::contentBox.isInitialized) { Toast.makeText(this, s, Toast.LENGTH_SHORT).show(); return }
        toastView?.let { contentBox.removeView(it) }; toastView = null
        toastHandler.removeCallbacksAndMessages(null)
        val t = TextView(this).apply {
            text = s; textSize = 14f; setTextColor(0xFFFFFFFF.toInt())
            setPadding(dp(16), dp(8), dp(16), dp(8))
            background = GradientDrawable().apply { setColor(0xE6323232.toInt()); cornerRadius = dp(16).toFloat() }
            elevation = dp(4).toFloat()
        }
        // topMargin dp64: fica ABAIXO da zona do aviso «Guardado» (dp6+48), sem sobrepor.
        contentBox.addView(t, FrameLayout.LayoutParams(WC, WC, Gravity.TOP or Gravity.CENTER_HORIZONTAL).apply { topMargin = dp(64) })
        toastView = t
        t.translationY = -dp(24).toFloat(); t.alpha = 0f
        t.animate().translationY(0f).alpha(1f).setDuration(150).start()
        toastHandler.postDelayed({
            if (toastView === t) { toastView = null; t.animate().alpha(0f).setDuration(150).withEndAction { contentBox.removeView(t) }.start() }
        }, durMs)
    }
    override fun onCreate(b: Bundle?) {
        super.onCreate(b)
        window.statusBarColor = 0xFF3A83CC.toInt()
        window.navigationBarColor = 0xFF3F93E3.toInt()
        updated = t(R.string.ui_054)
        loadState()
        buildUi()
        renderAll()
        refresh()
        applyOverlayHandoff(intent)       // aberta pelo «Expandir» da janela flutuante?
    }

    /** Resultado do seletor de ficheiros (Storage Access Framework): backup / restauro (Backup.kt). */
    @Suppress("DEPRECATION")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: android.content.Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        handleBackupResult(requestCode, resultCode, data)
        handleImportResult(requestCode, resultCode, data)
        handleImportMMResult(requestCode, resultCode, data)
    }

    /** A app já estava aberta e a janela flutuante pediu-lhe o valor («Expandir»). */
    override fun onNewIntent(intent: android.content.Intent?) {
        super.onNewIntent(intent)
        setIntent(intent)
        applyOverlayHandoff(intent)
    }


    override fun onPause() {
        if(::prefs.isInitialized) saveState()
        pulse?.cancel(); pulse = null
        super.onPause()
    }

    override fun onDestroy() { shutdownMarketTts(); super.onDestroy() }

    override fun onResume() {
        super.onResume()
        window.decorView.post { hideAmountKeyboard() }
        resumeOverlayIfPending()          // voltou do ecrã «Sobrepor a outras apps»?
        refreshInfoRow()                  // a janela flutuante pode ter gravado despesas entretanto
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if(hasFocus) window.decorView.post { hideAmountKeyboard() }
    }

    // ------------------------------------------------------------ gestos
    internal var downX = 0f
    internal var downY = 0f
    internal var gestureMode = 0 // 1: abrir Taxas; 2: regressar; 3: trocar moeda
    internal var gestureRow: Int? = null
    internal var gestureDistance = 0f
    internal var movingView: View? = null
    internal var drawer: View? = null
    internal var gestureBusy = false
    internal var gestureEligible = false
    internal var editingTouch = false
    internal var gestureWidth = 1f

    // ------------------------------------------------------------ bottom sheet (categorias)
    internal var sheet: View? = null
    internal var scrim: View? = null
    internal var sheetScrimDown = false
    internal var sheetDownX = 0f
    internal var sheetDownY = 0f
    internal var sheetDragDy = -1f

    // ---------------------------------------- gravação de despesas (DatabaseModule)
    // Estado da última gravação e do aviso «Guardado / ANULAR» (undo).
    internal var lastExpenseId: Long = -1L
    internal val lastTapAt = HashMap<String, Long>()          // debounce por ícone (400 ms)
    internal var awaitingNewInput = false                     // valor mantido: 1.ª tecla inicia número novo
    internal var snackView: View? = null
    internal var catTooltip: View? = null                 // balão do nome da categoria (Paulo 17:16:02)
    internal val snackHandler = android.os.Looper.getMainLooper().let { android.os.Handler(it) }
    internal var pendingNote = ""                          // nota do modal Lápis: entra na PRÓXIMA gravação
    internal var categories: MutableList<CatDef> = mutableListOf()   // CategoriesModel (persistido)
    internal var actionBar: LinearLayout? = null
    internal var editorSheet: View? = null                 // editor de categorias
    internal var editorGridBox: LinearLayout? = null         // grelha do editor (refresh pós-adição)
    internal var editorScrim: View? = null

    override fun dispatchTouchEvent(ev: MotionEvent): Boolean {
        // Editor de categorias aberto / categoria a ser arrastada na barra: nada de gestos globais
        if (market != null || phrasesView != null) return super.dispatchTouchEvent(ev)    // Modo Mercado: sem gestos globais por baixo
        if (editorSheet != null || barDragging || subPopup != null) return super.dispatchTouchEvent(ev)
        if (sheet != null) {
            val sh = sheet!!
            val rect = android.graphics.Rect()
            val inSheet = sh.getGlobalVisibleRect(rect) && rect.contains(ev.rawX.toInt(), ev.rawY.toInt())
            if (inSheet) return super.dispatchTouchEvent(ev)
            val slop = ViewConfiguration.get(this).scaledTouchSlop
            when (ev.actionMasked) {
                MotionEvent.ACTION_DOWN -> { sheetScrimDown = true; sheetDownX = ev.rawX; sheetDownY = ev.rawY }
                MotionEvent.ACTION_UP -> {
                    if (sheetScrimDown && abs(ev.rawX - sheetDownX) <= slop && abs(ev.rawY - sheetDownY) <= slop) closeSheet()
                    sheetScrimDown = false
                }
                MotionEvent.ACTION_CANCEL -> sheetScrimDown = false
            }
            return true
        }
        if(ev.actionMasked == MotionEvent.ACTION_DOWN) {
            val panel=chartPlot; val rect=android.graphics.Rect()
            historyTouch = !onConverter && panel != null && panel.getGlobalVisibleRect(rect) && rect.contains(ev.rawX.toInt(),ev.rawY.toInt())
        }
        if(historyTouch && !onConverter) {
            val handled=super.dispatchTouchEvent(ev)
            if(ev.actionMasked==MotionEvent.ACTION_UP || ev.actionMasked==MotionEvent.ACTION_CANCEL) historyTouch=false
            return handled
        }
        if(ev.actionMasked == MotionEvent.ACTION_DOWN) editingTouch =
            drawer == null && onConverter && (activeEditor as? CalcAmountEditor)?.hitsNumber(ev.rawX,ev.rawY) == true
        if(editingTouch) {
            val handled = super.dispatchTouchEvent(ev)
            if(ev.actionMasked == MotionEvent.ACTION_UP || ev.actionMasked == MotionEvent.ACTION_CANCEL) editingTouch=false
            return handled
        }
        // Com o Navigation Drawer aberto, NÃO detetar gestos de troca de vista:
        // os toques pertencem ao painel/scrim (toque fora fecha o menu).
        if (navDrawer != null) return super.dispatchTouchEvent(ev)
        if (gestureBusy) return true
        when (ev.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                downX = ev.x; downY = ev.y; gestureMode = 0; gestureDistance = 0f
                val loc = IntArray(2); contentBox.getLocationOnScreen(loc)
                gestureEligible = ev.rawX >= loc[0] && ev.rawX < loc[0]+contentBox.width &&
                    ev.rawY >= loc[1] && ev.rawY < loc[1]+contentBox.height
                // A barra de categorias desliza na horizontal: um toque que COMEÇA nela nunca vira o gesto
                // global (esquerda = Histórico, direita = trocar moeda); o scroll da barra é que manda.
                actionBar?.let { bar ->
                    val r = android.graphics.Rect()
                    if (bar.getGlobalVisibleRect(r) && r.contains(ev.rawX.toInt(), ev.rawY.toInt())) gestureEligible = false
                }
                gestureWidth = contentBox.width.toFloat().coerceAtLeast(1f)
                gestureRow = if (onConverter) sel else null
            }
            MotionEvent.ACTION_MOVE -> {
                val dx = ev.x - downX; val dy = ev.y - downY
                val width = gestureWidth
                if (gestureEligible && gestureMode == 0 && abs(dx) > ViewConfiguration.get(this).scaledTouchSlop && abs(dx) > abs(dy) * 1.5f) {
                    gestureMode = when {
                        drawer != null && dx < 0 -> 4
                        drawer != null -> 0
                        onConverter && dx > 0 && gestureRow != null -> 3
                        onConverter && dx < 0 -> 5      // 08-11: esquerda no Conversor abre o HISTÓRICO (antes: Taxas)
                        !onConverter && dx > 0 -> 2
                        else -> 0
                    }
                    if (gestureMode != 0) {
                        val cancel = MotionEvent.obtain(ev); cancel.action = MotionEvent.ACTION_CANCEL
                        super.dispatchTouchEvent(cancel); cancel.recycle()
                        movingView = if (gestureMode == 4) drawer else if (onConverter) convView else ratesScroll
                        if (gestureMode == 1) {
                            renderRates(); ratesScroll.visibility = View.VISIBLE; ratesScroll.translationX = width
                        } else if (gestureMode == 2) {
                            convView.visibility = View.VISIBLE; convView.translationX = -width
                        } else if (gestureMode == 3) {
                            drawer = currencyPanel(gestureRow!!)
                            contentBox.addView(drawer, FrameLayout.LayoutParams(width.toInt(),MP)); drawer!!.translationX = -width
                        }
                    }
                }
                if (gestureMode != 0) {
                    gestureDistance = if (gestureMode == 1 || gestureMode == 4 || gestureMode == 5) dx.coerceIn(-width,0f) else dx.coerceIn(0f,width)
                    movingView?.translationX = gestureDistance
                    when (gestureMode) {
                        5 -> convView.translationX = gestureDistance * 0.3f      // resistência: só dá a sensação do puxão
                        1 -> ratesScroll.translationX = width + gestureDistance
                        2 -> convView.translationX = -width + gestureDistance
                        3 -> drawer?.translationX = -width + gestureDistance
                    }
                    return true
                }
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                // GATILHO DESATIVADO (Paulo 15:52:19): o toque na célula da moeda já NÃO abre
                // o BottomSheet «Selecione a categoria». Código preservado em BottomSheet.kt.
                // if (ev.actionMasked == MotionEvent.ACTION_UP && gestureMode == 0 && sheetTapTrigger(ev)) return true
                if (gestureMode != 0) {
                    val mode = gestureMode; val width = gestureWidth
                    if (mode == 5) {
                        // Swipe esquerdo no Conversor → folha do Histórico (>= 22% da largura, só no UP).
                        gestureMode = 0
                        val pulled = (downX - ev.x).coerceIn(0f, width)
                        val open = ev.actionMasked == MotionEvent.ACTION_UP && pulled >= width * 0.22f
                        convView.animate().translationX(0f).setDuration(160).start()
                        if (open) {
                            if (haptic) convView.performHapticFeedback(android.view.HapticFeedbackConstants.KEYBOARD_TAP)
                            showHistorySheet()
                        }
                        return true
                    }
                    val releaseDx = ev.x - downX
                    gestureDistance = if (mode == 1 || mode == 4) releaseDx.coerceIn(-width,0f) else releaseDx.coerceIn(0f,width)
                    val commit = GestureThreshold.completes(gestureDistance, width, ev.actionMasked == MotionEvent.ACTION_CANCEL)
                    if (mode == 4) {
                        gestureMode = 0; gestureBusy = true
                        val closing = drawer ?: run { gestureBusy=false; gestureMode=0; return true }
                        closing.animate().translationX(if(commit) -width else 0f).setDuration(180).withEndAction {
                            if(commit) { contentBox.removeView(closing); drawer = null }
                            gestureBusy = false
                        }.start()
                        return true
                    }
                    gestureMode = 0; gestureBusy = true
                    val target = if (commit) (if (mode == 1) -width else width) else 0f
                    movingView?.animate()?.translationX(target)?.setDuration(180)?.start()
                    val entering = when(mode) { 1 -> ratesScroll; 2 -> convView; else -> drawer }
                    if(entering == null) { gestureBusy=false; convView.translationX=0f; return true }
                    entering.animate().translationX(if (commit) 0f else if(mode == 1) width else -width)
                        .setDuration(180).withEndAction {
                            gestureBusy = false
                            if (mode == 3) {
                                convView.translationX = 0f
                                if (!commit) { drawer?.let { contentBox.removeView(it) }; drawer = null }
                            } else showTab(if(commit) mode == 2 else mode == 1)
                        }.start()
                    return true
                }
            }
        }
        return super.dispatchTouchEvent(ev)
    }

    @Deprecated("Deprecated in Android")
    override fun onBackPressed() { when {
        phrasesView != null -> closePhrasesManager()
        market != null -> marketBack()
        navDrawer != null -> closeNavDrawer()
        subPopup != null -> dismissSubPopup()
        sheet != null -> closeSheet()                 // folha por cima do editor fecha primeiro
        editorSheet != null -> closeCategoryEditor()
        barOrganize -> exitOrganize()                 // «voltar» sai do modo organizar
        drawer != null -> closeDrawer()
        !onConverter -> showTab(true)                 // em Taxas, «voltar» regressa ao Conversor
        else -> super.onBackPressed()
    } }

}
