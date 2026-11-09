package pt.graveto.calc

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings

/**
 * OverlayControl — lado da ACTIVITY da janela flutuante (OverlayService):
 *  1. liga/desliga a partir das Definições;
 *  2. sem permissão «Sobrepor a outras apps» (SYSTEM_ALERT_WINDOW) abre o ecrã do sistema
 *     para a app e guarda `overlayPending`; ao voltar (onResume) liga sozinha se já foi concedida;
 *  3. Android 13+: pede POST_NOTIFICATIONS (a notificação do serviço em 1.º plano).
 * Nunca arranca sozinha: só por ação explícita do utilizador (exigência do Android 14).
 */
internal fun MainActivity.toggleOverlay(on: Boolean) {
    if (!on) { OverlayService.stop(this); return }
    if (!OverlayService.canDraw(this)) {
        overlayPending = true
        toast(t(R.string.overlay_permission_hint), 4500)
        startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:$packageName")))
        return
    }
    if (Build.VERSION.SDK_INT >= 33 &&
        checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
        requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 77)   // assíncrono; o serviço corre na mesma
    }
    OverlayService.start(this)
    toast(t(R.string.overlay_started))
}

/** Chamado em onResume: voltou do ecrã de permissões? Se foi concedida, liga a janela. */
internal fun MainActivity.resumeOverlayIfPending() {
    if (!overlayPending) return
    overlayPending = false
    if (OverlayService.canDraw(this)) toggleOverlay(true)
}
