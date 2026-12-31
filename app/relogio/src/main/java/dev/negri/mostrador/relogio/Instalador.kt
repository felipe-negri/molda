package dev.negri.mostrador.relogio

import android.content.Context
import android.content.pm.PackageManager
import android.os.ParcelFileDescriptor
import androidx.wear.watchfacepush.WatchFacePushManager
import androidx.wear.watchfacepush.WatchFacePushManagerFactory
import dev.negri.mostrador.Registro
import java.io.File

const val PERMISSAO_ATIVAR = "com.google.wear.permission.SET_PUSHED_WATCH_FACE_AS_ACTIVE"

/** O que o app sabe do mostrador enviado. `ativo` é nulo quando ainda não há nenhum. */
data class Situacao(val suportado: Boolean, val instalado: Boolean, val ativo: Boolean?)

private fun gerente(contexto: Context): WatchFacePushManager =
    WatchFacePushManagerFactory.createWatchFacePushManager(contexto)

private fun memoria(contexto: Context) = contexto.getSharedPreferences("mostrador", Context.MODE_PRIVATE)

suspend fun situacao(contexto: Context): Situacao {
    if (!WatchFacePushManagerFactory.isSupported()) return Situacao(false, false, null)
    val m = gerente(contexto)
    val atual = m.listWatchFaces().installedWatchFaceDetails.firstOrNull()
    return Situacao(true, atual != null, atual?.let { m.isWatchFaceActive(it.packageName) })
}

/** Instala ou substitui o mostrador enviado (só existe uma vaga) e tenta ativá-lo. Devolve o que dizer ao usuário. */
suspend fun instalar(contexto: Context, apk: File, token: String): String {
    check(WatchFacePushManagerFactory.isSupported()) { "Este relógio não aceita mostradores enviados (precisa do Wear OS 6)." }
    val m = gerente(contexto)
    ParcelFileDescriptor.open(apk, ParcelFileDescriptor.MODE_READ_ONLY).use { arquivo ->
        val antigo = m.listWatchFaces().installedWatchFaceDetails.firstOrNull()
        if (antigo == null) {
            m.addWatchFace(arquivo, token)
        } else {
            // perguntar antes: logo depois de atualizar o sistema ainda está no mostrador reserva
            val estavaAtivo = m.isWatchFaceActive(antigo.packageName)
            try {
                m.updateWatchFace(antigo.slotId, arquivo, token)
                if (estavaAtivo) return "Mostrador atualizado."
            } catch (e: WatchFacePushManager.UpdateWatchFaceException) {
                // assinatura diferente (app do celular reinstalado): tira o antigo e põe o novo
                Registro.anotar("atualização recusada, reinstalando", e)
                m.removeWatchFace(antigo.slotId)
                ParcelFileDescriptor.open(apk, ParcelFileDescriptor.MODE_READ_ONLY).use { m.addWatchFace(it, token) }
            }
        }
    }
    return ativar(contexto)
}

/** O sistema só deixa o app ativar sozinho uma vez; depois disso a escolha é na tela do relógio. */
suspend fun ativar(contexto: Context): String {
    val m = gerente(contexto)
    val atual = m.listWatchFaces().installedWatchFaceDetails.firstOrNull() ?: return "Nenhum mostrador enviado ainda."
    if (m.isWatchFaceActive(atual.packageName)) return "Mostrador atualizado."
    val permitido = contexto.checkSelfPermission(PERMISSAO_ATIVAR) == PackageManager.PERMISSION_GRANTED
    if (permitido && !memoria(contexto).getBoolean("ativou", false)) {
        m.setWatchFaceAsActive(atual.slotId)
        memoria(contexto).edit().putBoolean("ativou", true).apply()
        return "Mostrador instalado e ativado."
    }
    return "Instalado. Segure a tela do relógio e escolha Molda."
}
