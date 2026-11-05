package pt.graveto.calc

import android.app.AlertDialog
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.text.InputType
import android.view.Gravity
import android.view.WindowManager
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.TextView

/**
 * NoteDialog — modal «Adicionar nota» (TAREFA 1 do pedido Paulo 15:31:53).
 *
 * Gatilho: ícone Lápis na barra de categorias. AlertDialog escuro com o título
 * «Adicionar nota para [Valor] [Moeda]», campo com placeholder
 * «Ex: Almoço com João...» e botões PREENCHIDOS como na imagem de referência
 * autorizada: «Cancelar» pílula cinza, «Guardar» pílula verde (029 — antes eram
 * só texto colorido; divergência apanhada na revisão de main 15:43).
 * A nota fica em memória (pendingNote) e entra na PRÓXIMA gravação de despesa;
 * depois de gravar é limpa. Não é persistida sozinha.
 */
internal fun MainActivity.showNoteDialog() {
    val v = currentValue() ?: 0.0
    val code = selected.getOrNull(sel) ?: base

    val wrap = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        setPadding(dp(20), dp(18), dp(20), dp(16))
    }
    wrap.addView(TextView(this).apply {
        text = "Adicionar nota para ${fmt(v)} $code"
        textSize = 17f; setTextColor(Color.WHITE); setTypeface(typeface, android.graphics.Typeface.BOLD)
        gravity = Gravity.CENTER
        setPadding(0, 0, 0, dp(14))
    })
    val input = EditText(this).apply {
        hint = "Ex: Almoço com João..."
        setHintTextColor(0x66FFFFFF); setTextColor(Color.WHITE); textSize = 15f
        setSingleLine(); inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_SENTENCES
        setText(pendingNote); setSelection(text.length)
        background = GradientDrawable().apply {
            setColor(0xFF3A3A40.toInt()); cornerRadius = dp(10).toFloat()
            setStroke(dp(1), 0xFF5AA9FF.toInt())
        }
        setPadding(dp(14), 0, dp(14), 0)
    }
    wrap.addView(input, LinearLayout.LayoutParams(MP, dp(48)))

    val dlg = AlertDialog.Builder(this).setView(wrap).create()

    val btnRow = LinearLayout(this).apply {
        orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER
        setPadding(0, dp(14), 0, 0)
    }
    btnRow.addView(TextView(this).apply {
        text = "Cancelar"; textSize = 15f; setTextColor(Color.WHITE); gravity = Gravity.CENTER
        setTypeface(typeface, android.graphics.Typeface.BOLD)
        background = GradientDrawable().apply { setColor(0xFF5A5A62.toInt()); cornerRadius = dp(22).toFloat() }
        setOnClickListener { dlg.dismiss() }
    }, LinearLayout.LayoutParams(0, dp(44), 1f).apply { setMargins(0, 0, dp(6), 0) })
    btnRow.addView(TextView(this).apply {
        text = "Guardar"; textSize = 15f; setTextColor(Color.WHITE); gravity = Gravity.CENTER
        setTypeface(typeface, android.graphics.Typeface.BOLD)
        background = GradientDrawable().apply { setColor(0xFF34C759.toInt()); cornerRadius = dp(22).toFloat() }
        setOnClickListener {
            val nota = input.text.toString().trim()
            pendingNote = nota
            dlg.dismiss()
            // Feedback pedido (Paulo 16:59:30): Toast no TOPO ao guardar.
            // A nota continua PENDENTE para a próxima despesa — nada é inserido na DB aqui.
            if (nota.isNotBlank()) toast("Nota guardada com sucesso!")
        }
    }, LinearLayout.LayoutParams(0, dp(44), 1f).apply { setMargins(dp(6), 0, 0, 0) })
    wrap.addView(btnRow, LinearLayout.LayoutParams(MP, WC))

    dlg.setOnShowListener {
        dlg.window?.setBackgroundDrawable(GradientDrawable().apply {
            setColor(0xFF2B2B30.toInt()); cornerRadius = dp(18).toFloat()
        })
        dlg.window?.clearFlags(WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_ALT_FOCUSABLE_IM)
        input.requestFocus()
    }
    dlg.show()
}
