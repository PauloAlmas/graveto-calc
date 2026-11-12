package pt.graveto.calc

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Typeface
import android.net.Uri
import android.os.Build
import android.provider.Settings
import android.view.Gravity
import android.widget.LinearLayout
import android.widget.TextView

/**
 * OverlayControl — lado da ACTIVITY da janela flutuante (OverlayService).
 *
 * PERMISSÃO «Sobrepor a outras apps» (SYSTEM_ALERT_WINDOW): o Android NÃO a pede sozinho.
 * Fluxo (08-11, depois de a janela não aparecer por cima do Facebook/X):
 *  1. Ao LIGAR a função (menu ou Definições) sem permissão → diálogo que explica porquê e
 *     abre o ecrã certo do sistema («Abrir definições»). «Agora não» desliga a função.
 *  2. Ao voltar (onResume) a permissão é re-verificada VÁRIAS VEZES (~1,5 s): alguns telemóveis
 *     demoram a refletir o «ativado». Se continua em falta → o diálogo volta, desta vez com
 *     «Tentar na mesma» (algumas marcas mentem em canDrawOverlays; o teste real é o addView).
 *  3. `overlayWanted` (pref) lembra que o utilizador quer a janela: ao abrir a app, se estava
 *     ligada, volta a arrancar (ou pede a permissão que entretanto faltou).
 * Nunca arranca sem uma ação do utilizador na vida do pedido (exigência do Android 14).
 */
internal fun MainActivity.setOverlayWanted(on: Boolean) {
    prefs.edit().putBoolean("overlayWanted", on).apply()
}

internal fun MainActivity.overlayWanted(): Boolean = prefs.getBoolean("overlayWanted", false)

/** Liga/desliga a janela (menu lateral e Definições). */
internal fun MainActivity.toggleOverlay(on: Boolean) {
    if (!on) { setOverlayWanted(false); OverlayService.stop(this); return }
    setOverlayWanted(true)
    if (OverlayService.canDraw(this)) launchOverlayService(true) else askOverlayPermission(false)
}

/** Arranca o serviço. Se o Android recusar (ex.: restrições de 1.º plano), mostra o motivo.
 * [goBack]: o utilizador acabou de a ligar → a app principal vai para segundo plano
 * (moveTaskToBack) para a janela flutuante ficar sobre o ecrã anterior (Facebook, X…).
 * No arranque automático ao abrir a app NÃO se esconde a app. */
internal fun MainActivity.launchOverlayService(goBack: Boolean = false) {
    if (Build.VERSION.SDK_INT >= 33 &&
        checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
        requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 77)   // assíncrono; o serviço corre na mesma
    }
    try {
        OverlayService.start(this)
        toast(t(R.string.overlay_started), 4000)
        if (goBack) window.decorView.postDelayed({ moveTaskToBack(true) }, 450)
    } catch (e: Exception) {
        toast(t(R.string.overlay_failed) + " (" + e.javaClass.simpleName + ")", 5000)
    }
}

/** Diálogo da permissão. [again] = já voltou das definições e continua sem ela. */
internal fun MainActivity.askOverlayPermission(again: Boolean) {
    uiDialog { wrap, dismiss ->
        wrap.addView(TextView(this).apply {
            text = t(R.string.overlay_perm_title); textSize = 18f; setTextColor(UI_TEXT)
            setTypeface(typeface, Typeface.BOLD); gravity = Gravity.CENTER
        }, LinearLayout.LayoutParams(MP, WC))
        wrap.addView(TextView(this).apply {
            text = t(if (again) R.string.overlay_perm_again else R.string.overlay_perm_body)
            textSize = 15f; setTextColor(UI_TEXT_DIM); gravity = Gravity.CENTER
            setPadding(dp(4), dp(10), dp(4), dp(6))
        }, LinearLayout.LayoutParams(MP, WC))
        if (again) wrap.addView(TextView(this).apply {
            text = t(R.string.overlay_perm_try); textSize = 14f; setTextColor(UI_ACCENT)
            setTypeface(typeface, Typeface.BOLD); gravity = Gravity.CENTER
            setPadding(0, dp(8), 0, dp(4))
            setOnClickListener { dismiss(); launchOverlayService(true) }
        }, LinearLayout.LayoutParams(MP, WC))
        val later = uiBtn(t(R.string.overlay_perm_later), UI_NEUTRAL).apply {
            setOnClickListener { dismiss(); setOverlayWanted(false) }
        }
        val open = uiBtn(t(R.string.overlay_perm_open), UI_OK).apply {
            setOnClickListener { dismiss(); openOverlaySettings() }
        }
        wrap.addView(uiBtnRow(later, open), LinearLayout.LayoutParams(MP, WC))
    }
}

/** Abre o ecrã do sistema «Sobrepor a outras apps» já no Graveto Calc (ou a lista geral). */
private fun MainActivity.openOverlaySettings() {
    overlayPending = true
    try {
        startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:$packageName")))
    } catch (e: Exception) {
        try {
            startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION))
        } catch (e2: Exception) {
            overlayPending = false
            toast(t(R.string.overlay_failed), 5000)
        }
    }
}

/** Re-verifica a permissão (até 3×, de 0,5 em 0,5 s) antes de desistir e voltar a pedir. */
private fun MainActivity.recheckOverlayPermission(attempt: Int) {
    if (OverlayService.canDraw(this)) { launchOverlayService(true); return }
    if (attempt < 3) {
        window.decorView.postDelayed({ recheckOverlayPermission(attempt + 1) }, 500L)
        return
    }
    askOverlayPermission(true)
}

/** onResume: voltou do ecrã de permissões? / a janela devia estar ligada e não está? */
internal fun MainActivity.resumeOverlayIfPending() {
    if (overlayPending) {
        overlayPending = false
        recheckOverlayPermission(0)
    } else if (overlayWanted() && !OverlayService.running && !OverlayService.autoTried) {
        OverlayService.autoTried = true            // 1 tentativa por processo: sem repetições/avisos em ciclo
        if (OverlayService.canDraw(this)) launchOverlayService() else askOverlayPermission(false)
    }
}

/**
 * «Expandir» da janela flutuante: a app principal recebe o valor calculado e a moeda onde foi escrito
 * (extras do Intent). A moeda passa a ser a linha selecionada com esse valor; se não estiver na lista
 * ativa, o valor converte-se para a linha atual. Chamado em onCreate e onNewIntent.
 */
internal fun MainActivity.applyOverlayHandoff(intent: Intent?) {
    if (intent == null) return
    val raw = intent.getStringExtra(OverlayService.EXTRA_AMOUNT) ?: return
    val code = intent.getStringExtra(OverlayService.EXTRA_CODE) ?: return
    intent.removeExtra(OverlayService.EXTRA_AMOUNT)       // consumido: não se repete ao recriar a atividade
    intent.removeExtra(OverlayService.EXTRA_CODE)
    val v = raw.toDoubleOrNull() ?: return
    if (!onConverter) showTab(true)
    var amount = v
    val idx = selected.indexOf(code)
    if (idx >= 0) {
        sel = idx
    } else {
        val target = selected.getOrNull(sel) ?: base
        amount = conv(v, code, target) ?: v
    }
    retainedValue = null
    awaitingNewInput = false
    savedCursor = -1
    expr = AmountEditing.editDisplay(amount)
    renderConverter()
    saveState()
    toast(t(R.string.overlay_handoff, fmt(v), code))
}
