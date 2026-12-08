package pt.graveto.calc

import android.animation.ValueAnimator
import android.app.Activity
import android.content.Intent
import android.content.SharedPreferences
import android.os.Bundle
import android.graphics.drawable.GradientDrawable
import android.view.*
import android.widget.*
import java.util.*
import kotlin.math.abs

internal const val MP = ViewGroup.LayoutParams.MATCH_PARENT
internal const val WC = ViewGroup.LayoutParams.WRAP_CONTENT

/**
 * MainActivity - the app's entry point.
 *
 * Owns the shared state (fields), the lifecycle and the global gestures
 * (dispatchTouchEvent / onBackPressed). The functional blocks live in the
 * components: CalculatorScreen, CurrencyListComponent, KeypadComponent,
 * DatabaseModule, TaxasScreen and BottomSheet.
 */
class MainActivity : Activity() {
    override fun attachBaseContext(base: android.content.Context) { super.attachBaseContext(languageContext(base)) }


    /** true once the rates list has been built (lateinit can only be read in this file). */
    internal fun ratesBoxReady(): Boolean = ::ratesBox.isInitialized

    data class Custom(val sym: String, val name: String, val base: String, val rate: Double)

    internal lateinit var prefs: SharedPreferences
    internal val perEur = HashMap<String, Double>()          // units of each currency per 1 EUR
    internal val customs = ArrayList<Custom>()
    // ACTIVE currency list. Normal mode = the user's 5 (normalSelected);
    // Travel mode = only 2 (travelSelected: [country currency, home one]). The rest of the code
    // keeps using `selected` without knowing which mode is on (see TravelMode.kt).
    internal val normalSelected = ArrayList<String>()
    internal val travelSelected = ArrayList<String>()
    internal val selected: ArrayList<String> get() = if (travelMode) travelSelected else normalSelected
    internal var travelMode = false
    // Market Mode / Market Phrases (MarketMode.kt): screens above everything, inside navFrame
    internal var market: MarketSession? = null
    internal var marketView: View? = null
    internal var phrasesView: View? = null
    internal var marketTts: android.speech.tts.TextToSpeech? = null
    internal var marketTtsReady = false
    internal var normalSel = 0                  // selected row of normal mode while travelling
    internal var travelSel = 0                  // selected row of travel mode while in normal
    internal var travelHomeIdx = 1              // position of the "home currency" in the travel pair (0/1): follows the drag
    internal var barDragging = false            // dragging a category in the bar: no global gestures underneath
    internal var profileLabel: TextView? = null   // "Dia a Dia ▾" above the bar (ProfilesUi.kt)
    internal var todayLabel: TextView? = null     // "Today: 18.54 EUR"
    internal var subPopup: View? = null           // quick subcategory popup (ActionBarComponent.kt)
    internal var trashZone: View? = null          // trash zone while dragging a category
    internal var barOrganize = false            // bar ORGANIZE MODE: drag = move, tap = edit
    internal var organizeBanner: View? = null   // "Organize... [Done]" strip above the bar
    internal var overlayPending = false         // waiting for the "draw over other apps" permission (system Settings)
    internal var lastRowTapAt = 0L              // double tap on a row (CurrencyListComponent)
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
    // Strict saving (07-11 fix, default confirmed in the Replit/Instinct reviews):
    // only saves the CURRENT expression's value; NEVER falls back to lastValidResult - before,
    // an expression that does not evaluate (e.g. 1/0) saved the previous result.
    // With the row empty, uses the retained value from the currency conversion (legitimate flow).
    internal fun valueForSaving(): Double? {
        if(expr.isBlank()) return retainedValue?.takeIf { it.isFinite() }
        return eval(expr)?.takeIf { it.isFinite() }
    }
    internal var activeEditor: EditText? = null
    internal val amountViews = ArrayList<TextView>()
    internal var updatingEditor = false
    internal var haptic = true
    internal var clearAfterSave = true                    // 066 (Paulo 02:26): default ON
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

    // Navigation Drawer (vc59, Paulo 05-11-2026 21:30:30): outer frame +
    // side-menu panel/scrim - see NavDrawer.kt.
    internal lateinit var navFrame: FrameLayout
    internal var navDrawer: View? = null
    internal var navScrim: View? = null

    internal fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()

    // GLOBAL RULE (Paulo 16:18:10): temporary notices NEVER at the bottom of the
    // screen (the palm covers it) - always TOP or CENTRE. Since Toast.setGravity is
    // ignored for text toasts on the current target, the notice is a custom PILL
    // anchored in code to the top of contentBox (our position, not the system's).
    internal var toastView: View? = null
    internal val toastHandler = android.os.Handler(android.os.Looper.getMainLooper())
    internal var tipView: View? = null                         // long-press balloon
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
        // topMargin dp64: sits BELOW the "Saved" notice zone (dp6+48), without overlapping.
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
        applyOverlayHandoff(intent)       // opened by the floating window "Expand"?
    }

    /** Resultado do seletor de ficheiros (Storage Access Framework): backup / restauro (Backup.kt). */
    @Suppress("DEPRECATION")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: android.content.Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        handleBackupResult(requestCode, resultCode, data)
        handleImportResult(requestCode, resultCode, data)
        handleImportMMResult(requestCode, resultCode, data)
    }

    /** The app was already open and the floating window asked it for the value ("Expand"). */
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
        resumeOverlayIfPending()          // back from the "Draw over other apps" screen?
        refreshInfoRow()                  // the floating window may have saved expenses meanwhile
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if(hasFocus) window.decorView.post { hideAmountKeyboard() }
    }

    // ------------------------------------------------------------ gestures
    internal var downX = 0f
    internal var downY = 0f
    internal var gestureMode = 0 // 1: open Rates; 2: go back; 3: swap currency
    internal var gestureRow: Int? = null
    internal var gestureDistance = 0f
    internal var movingView: View? = null
    internal var drawer: View? = null
    internal var gestureBusy = false
    internal var gestureEligible = false
    internal var editingTouch = false
    internal var gestureWidth = 1f

    // ------------------------------------------------------------ bottom sheet (categories)
    internal var sheet: View? = null
    internal var scrim: View? = null
    internal var sheetScrimDown = false
    internal var sheetDownX = 0f
    internal var sheetDownY = 0f
    internal var sheetDragDy = -1f

    // ---------------------------------------- expense storage (DatabaseModule)
    // State of the last save and of the "Saved / UNDO" notice (undo).
    internal var lastExpenseId: Long = -1L
    internal val lastTapAt = HashMap<String, Long>()          // per-icon debounce (400 ms)
    internal var awaitingNewInput = false                     // value kept: 1st key starts a new number
    internal var snackView: View? = null
    internal var catTooltip: View? = null                 // category-name balloon (Paulo 17:16:02)
    internal val snackHandler = android.os.Looper.getMainLooper().let { android.os.Handler(it) }
    internal var pendingNote = ""                          // note from the Pencil modal: goes into the NEXT save
    internal var categories: MutableList<CatDef> = mutableListOf()   // CategoriesModel (persistido)
    internal var actionBar: LinearLayout? = null
    internal var editorSheet: View? = null                 // category editor
    internal var editorGridBox: LinearLayout? = null         // editor grid (refresh after adding)
    internal var editorScrim: View? = null

    override fun dispatchTouchEvent(ev: MotionEvent): Boolean {
        // Category editor open / category being dragged in the bar: no global gestures
        if (market != null || phrasesView != null) return super.dispatchTouchEvent(ev)    // Market Mode: no global gestures underneath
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
        // With the Navigation Drawer open, do NOT detect view-switch gestures:
        // the touches belong to the panel/scrim (tap outside closes the menu).
        if (navDrawer != null) return super.dispatchTouchEvent(ev)
        if (gestureBusy) return true
        when (ev.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                downX = ev.x; downY = ev.y; gestureMode = 0; gestureDistance = 0f
                val loc = IntArray(2); contentBox.getLocationOnScreen(loc)
                gestureEligible = ev.rawX >= loc[0] && ev.rawX < loc[0]+contentBox.width &&
                    ev.rawY >= loc[1] && ev.rawY < loc[1]+contentBox.height
                // The category bar scrolls horizontally: a touch that STARTS on it never becomes the global
                // gesture (left = History, right = switch currency); the bar scroll wins.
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
                        onConverter && dx < 0 -> 5      // 08-11: left on the Converter opens HISTORY (was: Rates)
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
                        5 -> convView.translationX = gestureDistance * 0.3f      // resistance: only gives the feel of the pull
                        1 -> ratesScroll.translationX = width + gestureDistance
                        2 -> convView.translationX = -width + gestureDistance
                        3 -> drawer?.translationX = -width + gestureDistance
                    }
                    return true
                }
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                // TRIGGER DISABLED (Paulo 15:52:19): tapping the currency cell NO LONGER opens
                // the "Select the category" BottomSheet. Code preserved in BottomSheet.kt.
                // if (ev.actionMasked == MotionEvent.ACTION_UP && gestureMode == 0 && sheetTapTrigger(ev)) return true
                if (gestureMode != 0) {
                    val mode = gestureMode; val width = gestureWidth
                    if (mode == 5) {
                        // Left swipe on the Converter -> History sheet (>= 22% of the width, only on UP).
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
        sheet != null -> closeSheet()                 // a sheet on top of the editor closes first
        editorSheet != null -> closeCategoryEditor()
        barOrganize -> exitOrganize()                 // "back" leaves organize mode
        drawer != null -> closeDrawer()
        !onConverter -> showTab(true)                 // em Taxas, «voltar» regressa ao Conversor
        else -> super.onBackPressed()
    } }

}
