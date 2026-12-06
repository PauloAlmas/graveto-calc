package pt.graveto.calc

import android.app.AlertDialog
import android.content.Context
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.text.InputType
import android.view.Gravity
import android.view.WindowManager
import android.view.inputmethod.InputMethodManager
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.TextView

/**
 * NoteDialog — modal «Adicionar nota» (gatilho: ícone Lápis na barra).
 *
 * REGRA UI (Paulo 07-11 15:33): AlertDialog PEQUENO e CENTRADO com o fundo
 * escurecido (dim), NÃO BottomSheet. Campo com placeholder «Ex: Almoço com
 * João...» e botões preenchidos: «Cancelar» cinza, «Guardar» verde.
 * A nota fica em memória (pendingNote) e entra na PRÓXIMA gravação de despesa;
 * depois de gravar é limpa. Não é persistida sozinha.
 * Preservado da vc71: ao fechar, o teclado do sistema é escondido (layout
 * principal nunca fica comprimido) e o Toast «Nota guardada!» sai no TOPO
 * 250 ms depois do fecho, durante 3,5 s.
 */
internal fun MainActivity.showNoteDialog() {
    val v = currentValue() ?: 0.0
    val code = selected.getOrNull(sel) ?: base

    val wrap = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        setPadding(dp(22), dp(20), dp(22), dp(10))
    }
    wrap.addView(TextView(this).apply {
        text = t(R.string.note_for, fmt(v), code)
        textSize = 18f; setTextColor(Color.WHITE); setTypeface(typeface, android.graphics.Typeface.BOLD)
        gravity = Gravity.CENTER
        setPadding(0, 0, 0, dp(14))
    })
    val input = uiInput(t(R.string.ui_074)).apply {      // campo padrão (Ui.kt)
        inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_SENTENCES
        setText(pendingNote); setSelection(text.length)
    }
    wrap.addView(input, LinearLayout.LayoutParams(MP, dp(48)))

    val dlg = AlertDialog.Builder(this).setView(wrap).create()

    val cancelBtn = uiBtn(t(R.string.ui_006), UI_NEUTRAL).apply { setOnClickListener { dlg.dismiss() } }
    val saveBtn = uiBtn(t(R.string.ui_007), UI_OK).apply {
        setOnClickListener {
            val nota = input.text.toString().trim()
            pendingNote = nota
            dlg.dismiss()
            // Toast no TOPO depois do diálogo fechar (z-ordem garantida), 3,5 s.
            // A nota continua PENDENTE para a próxima despesa — nada na DB aqui.
            if (nota.isNotBlank()) toastHandler.postDelayed({ toast(t(R.string.ui_075), 3500) }, 250)
        }
    }
    wrap.addView(uiBtnRow(cancelBtn, saveBtn), LinearLayout.LayoutParams(MP, WC))

    // O softInputMode tem de ser definido ANTES do show(): depois da janela
    // estar attached o sistema ignora a mudança. Sem STATE_VISIBLE o diálogo
    // herda o stateAlwaysHidden da activity (keypad próprio) e o IME não abre.
    dlg.window?.clearFlags(WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_ALT_FOCUSABLE_IM)
    // STATE_ALWAYS_VISIBLE: com a activity em stateAlwaysHidden, STATE_VISIBLE
    // simples não chega — o «always» da activity vence; o diálogo precisa do
    // seu próprio «always» para o equilibrar.
    dlg.window?.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_VISIBLE or WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE)
    input.requestFocus()
    dlg.setOnShowListener {
        dlg.window?.setBackgroundDrawable(uiRounded(UI_DIALOG_BG, 20))
        dlg.window?.setLayout((resources.displayMetrics.widthPixels * 0.88f).toInt(), WindowManager.LayoutParams.WRAP_CONTENT)
        // Reforço: post simples corre ANTES da janela ganhar foco (o foco de
        // janela chega depois do primeiro draw) e o pedido falha em silêncio.
        // Com delay, a janela já tem foco quando o pedido explícito chega.
        input.postDelayed({
            input.requestFocus()
            val imm = getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager
            imm.showSoftInput(input, 0) // 0 = SHOW_EXPLICIT
        }, 150)
    }
    // vc71: qualquer janela que abre o IME tem de o esconder ao fechar.
    dlg.setOnDismissListener {
        val imm = getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager
        imm.hideSoftInputFromWindow(input.windowToken, 0)
    }
    dlg.show()
}
