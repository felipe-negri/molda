package dev.negri.mostrador.relogio

import android.os.SystemClock
import com.google.android.gms.tasks.Tasks
import com.google.android.gms.wearable.ChannelClient
import com.google.android.gms.wearable.MessageEvent
import com.google.android.gms.wearable.Wearable
import com.google.android.gms.wearable.WearableListenerService
import dev.negri.mostrador.Registro
import dev.negri.mostrador.acordado
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.runBlocking

/** O celular manda o mostrador por um canal: a primeira linha é o token do validador, o resto é o APK. */
class RecebedorService : WearableListenerService() {
    override fun onChannelOpened(canal: ChannelClient.Channel) {
        when (canal.path) {
            "/mostrador/apk" -> acordado(this) { receber(canal) }
            "/mostrador/versao" -> acordado(this) { receberVersao(canal) }
        }
    }

    /** O celular mandou uma versão nova deste app. */
    private fun receberVersao(canal: ChannelClient.Channel) {
        Registro.anotar("o celular vai mandar uma versão nova do app")
        val canais = Wearable.getChannelClient(this)
        val apk = File(cacheDir, "versao.apk")
        try {
            Tasks.await(canais.getInputStream(canal), 30, TimeUnit.SECONDS).use { copiar(it, apk) }
            Registro.anotar("chegaram ${apk.length() / 1024} KB")
            canais.close(canal)
            check(apk.renameTo(versaoRecebida(this))) { "O relógio está sem espaço." }  // só inteiro ele vira a versão recebida
            atualizar(this)
        } catch (e: Exception) {
            apk.delete()
            Registro.anotar("receber a versão nova", e)
            avisarCelular(this, "erro:${e.message}")
        }
    }

    private fun receber(canal: ChannelClient.Channel) {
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
                copiar(entrada, apk)
            }
            Registro.anotar("chegaram ${apk.length() / 1024} KB")
            runBlocking { instalar(this@RecebedorService, apk, token) }.also { apk.delete() }
        }.onFailure { Registro.anotar("receber o mostrador", it) }.fold({ "ok:$it" }, { "erro:${it.message}" })
        Registro.anotar("resposta ao celular: $resposta")
        Tasks.await(Wearable.getMessageClient(this).sendMessage(canal.nodeId, "/mostrador/resultado", resposta.toByteArray()))
        canais.close(canal)
    }

    /** Copia e anota onde e por quanto tempo o envio ficou parado, que é o que explica uma queda. */
    private fun copiar(entrada: InputStream, apk: File) {
        var ultimo = SystemClock.elapsedRealtime()
        fun parado() = (SystemClock.elapsedRealtime() - ultimo) / 1000
        try {
            apk.outputStream().use { saida ->
                val parte = ByteArray(8 * 1024)
                while (true) {
                    val lidos = entrada.read(parte)
                    if (lidos < 0) break
                    if (parado() >= 3) Registro.anotar("o envio ficou ${parado()} s parado em ${apk.length() / 1024} KB")
                    ultimo = SystemClock.elapsedRealtime()
                    saida.write(parte, 0, lidos)
                }
            }
        } catch (e: IOException) {
            Registro.anotar("o envio parou em ${apk.length() / 1024} KB, ${parado()} s depois do último pedaço")
            throw e
        }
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
