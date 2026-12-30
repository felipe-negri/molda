package dev.negri.mostrador.relogio

import com.google.android.gms.tasks.Tasks
import com.google.android.gms.wearable.ChannelClient
import com.google.android.gms.wearable.MessageEvent
import com.google.android.gms.wearable.Wearable
import com.google.android.gms.wearable.WearableListenerService
import java.io.File
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.runBlocking

/** O celular manda o mostrador por um canal: a primeira linha é o token do validador, o resto é o APK. */
class RecebedorService : WearableListenerService() {
    override fun onChannelOpened(canal: ChannelClient.Channel) {
        if (canal.path != "/mostrador/apk") return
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
            runBlocking { instalar(this@RecebedorService, apk, token) }.also { apk.delete() }
        }.fold({ "ok:$it" }, { "erro:${it.message}" })
        Tasks.await(Wearable.getMessageClient(this).sendMessage(canal.nodeId, "/mostrador/resultado", resposta.toByteArray()))
        canais.close(canal)
    }

    /** O celular pergunta quais indicadores os apps deste relógio oferecem. */
    override fun onMessageReceived(evento: MessageEvent) {
        if (evento.path != "/mostrador/listar") return
        val lista = runBlocking { indicadores(this@RecebedorService) }
        Tasks.await(Wearable.getMessageClient(this).sendMessage(evento.sourceNodeId, "/mostrador/indicadores", lista))
    }
}
