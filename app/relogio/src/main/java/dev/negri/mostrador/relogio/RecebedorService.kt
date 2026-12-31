package dev.negri.mostrador.relogio

import com.google.android.gms.tasks.Tasks
import com.google.android.gms.wearable.ChannelClient
import com.google.android.gms.wearable.MessageEvent
import com.google.android.gms.wearable.Wearable
import com.google.android.gms.wearable.WearableListenerService
import dev.negri.mostrador.Registro
import java.io.File
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.runBlocking

/** O celular manda o mostrador por um canal: a primeira linha é o token do validador, o resto é o APK. */
class RecebedorService : WearableListenerService() {
    override fun onChannelOpened(canal: ChannelClient.Channel) {
        if (canal.path != "/mostrador/apk") return
        Registro.anotar("o celular vai mandar um mostrador")
        val canais = Wearable.getChannelClient(this)
        val resposta = runCatching {
            val apk = File(cacheDir, "recebido.apk")
            var token = ""
            Tasks.await(canais.getInputStream(canal), 30, TimeUnit.SECONDS).use { entrada ->
                val linha = StringBuilder()
                while (true) {
                    val c = entrada.read()
                    if (c < 0 || c == '\n'.code) break
                    linha.append(c.toChar())
                }
                token = linha.toString()
                apk.outputStream().use { entrada.copyTo(it) }
            }
            Registro.anotar("chegaram ${apk.length() / 1024} KB")
            runBlocking { instalar(this@RecebedorService, apk, token) }.also { apk.delete() }
        }.onFailure { Registro.anotar("receber o mostrador", it) }.fold({ "ok:$it" }, { "erro:${it.message}" })
        Registro.anotar("resposta ao celular: $resposta")
        Tasks.await(Wearable.getMessageClient(this).sendMessage(canal.nodeId, "/mostrador/resultado", resposta.toByteArray()))
        canais.close(canal)
    }

    /** O celular pede os indicadores que os apps deste relógio oferecem, ou o registro. */
    override fun onMessageReceived(evento: MessageEvent) {
        val (caminho, dados) = when (evento.path) {
            "/mostrador/listar" -> "/mostrador/indicadores" to runBlocking { indicadores(this@RecebedorService) }
            "/mostrador/ler-registro" -> "/mostrador/registro" to
                Registro.ler().toByteArray().let { it.copyOfRange(maxOf(0, it.size - LIMITE), it.size) }
            else -> return
        }
        Tasks.await(Wearable.getMessageClient(this).sendMessage(evento.sourceNodeId, caminho, dados))
    }
}
