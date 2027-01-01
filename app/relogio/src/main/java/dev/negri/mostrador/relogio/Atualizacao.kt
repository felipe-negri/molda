package dev.negri.mostrador.relogio

import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInstaller
import android.content.pm.PackageInstaller.SessionParams
import androidx.compose.runtime.mutableStateOf
import com.google.android.gms.tasks.Tasks
import com.google.android.gms.wearable.Wearable
import dev.negri.mostrador.Registro
import java.io.File
import kotlin.concurrent.thread

/** A versão nova deste app que o celular mandou e ainda não foi instalada. */
fun versaoRecebida(contexto: Context) = File(contexto.filesDir, "versao.apk")

/** O sistema recusou a versão recebida, que já foi apagada. */
val versaoFalhou = mutableStateOf(false)

/** Pede ao sistema para trocar este app pela [versaoRecebida]. Se der certo, o app fecha; o que acontecer chega em [Atualizacao]. */
fun atualizar(contexto: Context) {
    versaoFalhou.value = false
    val apk = versaoRecebida(contexto)
    val instalador = contexto.packageManager.packageInstaller
    instalador.mySessions.forEach { runCatching { instalador.abandonSession(it.sessionId) } }  // pedidos que ninguém confirmou
    val pedido = SessionParams(SessionParams.MODE_FULL_INSTALL).apply {
        setAppPackageName(contexto.packageName)  // qualquer outro app é recusado
        setRequireUserAction(SessionParams.USER_ACTION_NOT_REQUIRED)
    }
    instalador.openSession(instalador.createSession(pedido)).use { sessao ->
        sessao.openWrite("molda", 0, apk.length()).use { saida ->
            apk.inputStream().use { it.copyTo(saida) }
            sessao.fsync(saida)
        }
        sessao.commit(PendingIntent.getBroadcast(contexto, 0, Intent(contexto, Atualizacao::class.java),
            PendingIntent.FLAG_MUTABLE or PendingIntent.FLAG_UPDATE_CURRENT).intentSender)
    }
}

/** O que o sistema diz da atualização, e o aviso de que ela terminou. O celular fica esperando por isso. */
class Atualizacao : BroadcastReceiver() {
    override fun onReceive(contexto: Context, aviso: Intent) {
        val texto = if (aviso.action == Intent.ACTION_MY_PACKAGE_REPLACED) {
            versaoRecebida(contexto).delete()
            "ok:" + contexto.packageManager.getPackageInfo(contexto.packageName, 0).versionName
        } else when (val situacao = aviso.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE)) {
            PackageInstaller.STATUS_SUCCESS -> return  // quem avisa é o app já trocado
            PackageInstaller.STATUS_FAILURE_ABORTED -> return  // recusado no relógio, ou trocado por um pedido mais novo
            PackageInstaller.STATUS_PENDING_USER_ACTION -> {
                // só abre com o Molda na tela; fora dela o sistema ignora, e o botão Atualizar faz o pedido de novo
                aviso.getParcelableExtra(Intent.EXTRA_INTENT, Intent::class.java)
                    ?.let { contexto.startActivity(it.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
                "confirmar"
            }
            else -> {
                versaoRecebida(contexto).delete()
                versaoFalhou.value = true
                "erro:${aviso.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE) ?: "motivo $situacao"}"
            }
        }
        Registro.anotar("atualização do app: $texto")
        val fim = goAsync()
        thread {
            try {
                avisarCelular(contexto, texto)
            } catch (e: Exception) {
                Registro.anotar("avisar o celular da atualização", e)
            } finally {
                fim.finish()
            }
        }
    }
}

fun avisarCelular(contexto: Context, texto: String) = Tasks.await(Wearable.getNodeClient(contexto).connectedNodes).forEach {
    Tasks.await(Wearable.getMessageClient(contexto).sendMessage(it.id, "/mostrador/atualizado", texto.toByteArray()))
}
