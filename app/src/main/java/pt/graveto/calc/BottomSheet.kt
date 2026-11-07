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

/**
 * BottomSheet — painel «Selecione a categoria».
 *
 * Abre/fecha o painel inferior ao tocar na linha selecionada.
 * ATIVO: tocar numa categoria guarda a despesa na base SQLite
 * (DatabaseModule) e mostra a barra «Despesa Registada / Desfazer».
 */

internal fun MainActivity.openSheet() {
    if (sheet != null || !onConverter || drawer != null) return
    hideAmountKeyboard()
    val box = contentBox
    val sheetHeight = (box.height * 0.45f).toInt().coerceAtLeast(dp(160))
    val v = currentValue() ?: 0.0
    val code = selected.getOrNull(sel) ?: base

    val dim = View(this).apply {
        setBackgroundColor(0x59000000.toInt()); alpha = 0f
        setOnClickListener { closeSheet() }
    }
    box.addView(dim, FrameLayout.LayoutParams(MP, MP))
    scrim = dim

    val panel = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        background = GradientDrawable().apply {
            setColor(0xFF2C262C.toInt())
            cornerRadii = floatArrayOf(dp(16).toFloat(), dp(16).toFloat(), dp(16).toFloat(), dp(16).toFloat(), 0f, 0f, 0f, 0f)
        }
        elevation = dp(8).toFloat()
    }
    val handleWrap = LinearLayout(this).apply { gravity = Gravity.CENTER; setPadding(0, dp(10), 0, dp(6)) }
    val handle = View(this).apply {
        background = GradientDrawable().apply { setColor(0xFF9A9AA5.toInt()); cornerRadius = dp(2).toFloat() }
    }
    handleWrap.addView(handle, LinearLayout.LayoutParams(dp(40), dp(4)))
    panel.addView(handleWrap, LinearLayout.LayoutParams(MP, WC))
    panel.addView(TextView(this).apply {
        text = t(R.string.category_for, fmt(v), code)
        textSize = 16f; setTextColor(Color.WHITE); gravity = Gravity.CENTER
        setPadding(dp(16), dp(4), dp(16), dp(8))
    }, LinearLayout.LayoutParams(MP, WC))
    // Lista de categorias ATIVA (gravação autorizada nesta fase).
    // Nomes EXATOS definidos por Paulo (12:12:09). Sem Lápis nem «+» nesta fase.
    val categories = listOf("Supermercado", "Comida de Rua", "Higiene", "Saúde", "Roupa", "Alojamento", "Transporte")
    val catList = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
    categories.forEachIndexed { i, cat ->
        if (i > 0) catList.addView(View(this).apply { setBackgroundColor(0x22FFFFFF) }, LinearLayout.LayoutParams(MP, 1))
        catList.addView(TextView(this).apply {
            text = cat; textSize = 16f; setTextColor(Color.WHITE)
            setPadding(dp(20), dp(13), dp(20), dp(13))
            setOnClickListener {
                if (haptic) it.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
                saveExpense(cat)     // guarda na base SQLite e mostra «Despesa Registada / Desfazer»
                closeSheet()
            }
        }, LinearLayout.LayoutParams(MP, WC))
    }
    panel.addView(ScrollView(this).apply { addView(catList, LinearLayout.LayoutParams(MP, WC)) },
        LinearLayout.LayoutParams(MP, 0, 1f))

    val dragSlop = ViewConfiguration.get(this).scaledTouchSlop
    var dragStartY = 0f
    var dragging = false
    panel.setOnTouchListener { view, ev ->
        when (ev.actionMasked) {
            MotionEvent.ACTION_DOWN -> { dragStartY = ev.rawY; dragging = false; sheetDragDy = 0f; true }
            MotionEvent.ACTION_MOVE -> {
                val dy = ev.rawY - dragStartY
                if (!dragging && abs(dy) > dragSlop) dragging = true
                if (dragging) { sheetDragDy = dy.coerceAtLeast(0f); view.translationY = sheetDragDy }
                true
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                val dy = sheetDragDy.coerceAtLeast(0f)
                if (ev.actionMasked == MotionEvent.ACTION_UP && dy > view.height * 0.25f) closeSheet()
                else view.animate().translationY(0f).setDuration(180).start()
                sheetDragDy = -1f; true
            }
            else -> true
        }
    }
    box.addView(panel, FrameLayout.LayoutParams(MP, sheetHeight, Gravity.BOTTOM))
    sheet = panel
    panel.translationY = sheetHeight.toFloat()
    panel.animate().translationY(0f).setDuration(250)
        .setInterpolator(android.view.animation.DecelerateInterpolator()).start()
    dim.animate().alpha(1f).setDuration(200).start()
}


// «+» da barra (Paulo 16:42:08): sheet rapido com grelha de TODAS as categorias;
// toque grava com o valor atual e fecha. Reutiliza sheet/scrim/closeSheet genericos.
internal fun MainActivity.openAllCategoriesSheet() {
    if (sheet != null || drawer != null || !onConverter) return
    val cats = loadCategoriesFromDb(this)
    if (cats.isEmpty()) return
    val box = contentBox
    val dim = View(this).apply {
        setBackgroundColor(0x99000000.toInt()); alpha = 0f
        setOnClickListener { closeSheet() }
    }
    box.addView(dim, FrameLayout.LayoutParams(MP, MP))
    scrim = dim

    val cols = 4
    val density = resources.displayMetrics.density
    fun dp(v: Int) = (v * density).toInt()
    val panelH = (box.height * 0.60f).toInt()   // padronizado 60% (Paulo 06-11); conteúdo desliza

    val panel = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        background = GradientDrawable().apply {
            setColor(0xFF1C1C20.toInt())
            cornerRadii = floatArrayOf(dp(16).toFloat(), dp(16).toFloat(), dp(16).toFloat(), dp(16).toFloat(), 0f, 0f, 0f, 0f)
        }
        elevation = dp(8).toFloat()
    }
    panel.addView(TextView(this).apply {
        text = t(R.string.ui_001); setTextColor(0xFFFFFFFF.toInt())
        textSize = 17f; typeface = android.graphics.Typeface.DEFAULT_BOLD
        gravity = Gravity.CENTER; setPadding(0, dp(16), 0, dp(10))
    }, LinearLayout.LayoutParams(MP, WC))

    val grid = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
    var i = 0
    while (i < cats.size) {
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(dp(12), dp(8), dp(12), dp(8))
        }
        for (c in 0 until cols) {
            if (i >= cats.size) break
            val cat = cats[i]; i++
            val cell = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER_HORIZONTAL
            }
            val ball = FrameLayout(this).apply {
                background = GradientDrawable().apply {
                    shape = GradientDrawable.OVAL; setColor(cat.cor)
                }
                addView(ImageView(context).apply {
                    setImageResource(cat.icon)
                    setColorFilter(0xFF1B1E24.toInt())
                    scaleType = ImageView.ScaleType.CENTER
                }, FrameLayout.LayoutParams(dp(26), dp(26), Gravity.CENTER))
            }
            cell.addView(ball, LinearLayout.LayoutParams(dp(52), dp(52)))
            cell.addView(TextView(this).apply {
                text = cat.nome; setTextColor(0xFFDDDDDD.toInt()); textSize = 11f
                gravity = Gravity.CENTER; maxLines = 1
                ellipsize = android.text.TextUtils.TruncateAt.END
                setPadding(0, dp(4), 0, 0)
            }, LinearLayout.LayoutParams(MP, WC))
            cell.setOnClickListener { saveExpense(cat.nome); closeSheet() }
            row.addView(cell, LinearLayout.LayoutParams(0, WC, 1f))
        }
        grid.addView(row)
    }
    val scroll = ScrollView(this).apply { addView(grid, LinearLayout.LayoutParams(MP, WC)) }
    panel.addView(scroll, LinearLayout.LayoutParams(MP, 0, 1f))
    box.addView(panel, FrameLayout.LayoutParams(MP, panelH, Gravity.BOTTOM))
    sheet = panel
    panel.translationY = panelH.toFloat()
    panel.animate().translationY(0f).setDuration(250)
        .setInterpolator(android.view.animation.DecelerateInterpolator()).start()
    dim.animate().alpha(1f).setDuration(200).start()
}

internal fun MainActivity.closeSheet() {
    val panel = sheet ?: return
    val dim = scrim
    sheet = null; scrim = null
    // vc71 (Paulo 07-11 13:12, revisao main): fechar o teclado do SISTEMA ao
    // fechar a folha — com adjustResize o layout principal fica esmagado
    // enquanto o IME estiver aberto (visto na captura: teclado sobre o
    // teclado numérico apos guardar a nota).
    (getSystemService(android.content.Context.INPUT_METHOD_SERVICE) as android.view.inputmethod.InputMethodManager)
        .hideSoftInputFromWindow(panel.windowToken, 0)
    dim?.animate()?.alpha(0f)?.setDuration(180)?.start()
    panel.animate().translationY(panel.height.toFloat()).setDuration(200)
        .setInterpolator(android.view.animation.AccelerateInterpolator()).withEndAction {
            contentBox.removeView(panel)
            dim?.let { contentBox.removeView(it) }
        }.start()
}

internal fun MainActivity.sheetTapTrigger(ev: MotionEvent): Boolean {
    if (!onConverter || drawer != null || gestureBusy || gestureMode != 0) return false
    val row = rowViews.getOrNull(sel) ?: return false
    val rect = android.graphics.Rect()
    if (!row.getGlobalVisibleRect(rect) || !rect.contains(ev.rawX.toInt(), ev.rawY.toInt())) return false
    if ((activeEditor as? CalcAmountEditor)?.hitsNumber(ev.rawX, ev.rawY) == true) return false
    val slop = ViewConfiguration.get(this).scaledTouchSlop
    if (abs(ev.x - downX) > slop || abs(ev.y - downY) > slop) return false
    openSheet()
    return sheet != null
}
