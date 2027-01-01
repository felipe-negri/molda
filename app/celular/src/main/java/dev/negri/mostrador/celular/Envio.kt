package dev.negri.mostrador.celular

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import com.android.apksig.ApkSigner
import com.android.apksig.KeyConfig
import com.google.android.gms.common.api.ApiException
import com.google.android.gms.wearable.CapabilityClient
import com.google.android.gms.wearable.ChannelIOException
import com.google.android.gms.wearable.MessageClient
import com.google.android.gms.wearable.Node
import com.google.android.gms.wearable.Wearable
import com.google.android.wearable.watchface.validator.client.CheckCategory
import com.google.android.wearable.watchface.validator.client.DwfValidatorFactory
import dev.negri.mostrador.Registro
import dev.negri.mostrador.acordado
import java.io.File
import java.io.IOException
import java.security.KeyPairGenerator
import java.security.KeyStore
import java.security.PrivateKey
import java.security.cert.X509Certificate
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONObject

enum class Passo(val texto: String) {
    MONTAR("Montando o mostrador"),
    ASSINAR("Assinando"),
    CONFERIR("Conferindo"),
    ENVIAR("Enviando para o relógio"),
    INSTALAR("Instalando no relógio"),
}

class Pacote(val apk: File, val token: String)

private const val CHAVE = "mostrador"

/** Gera, assina e confere o APK do mostrador; com mais de uma arte, elas se revezam conforme [troca]. */
suspend fun construir(contexto: Context, artes: List<Arte>, troca: String, passo: (Passo) -> Unit): Pacote {
    passo(Passo.MONTAR)
    val pasta = File(contexto.cacheDir, "pacote").apply { mkdirs() }
    val molde = File(pasta, "molde.apk")
    val cru = File(pasta, "cru.apk")
    val pronto = File(pasta, "mostrador.apk")
    withContext(Dispatchers.IO) {
        contexto.assets.open("molde.apk").use { de -> molde.outputStream().use { de.copyTo(it) } }
    }
    val cfgs = artes.map { arte ->
        if (!JSONObject(arte.cfg.readText()).has("lugares")) atualizar(arte, Agora.ler(contexto))
        arte.cfg.readText()
    }
    motor("empacotar", cfgs[0], molde.path, cru.path, troca, *cfgs.drop(1).toTypedArray())

    passo(Passo.ASSINAR)
    withContext(Dispatchers.Default) { assinar(cru, pronto) }

    passo(Passo.CONFERIR)
    val token = withContext(Dispatchers.Default) {
        val resultado = DwfValidatorFactory.create().validate(pronto, contexto.packageName)
        check(resultado.failures().none { it.category() == CheckCategory.MEMORY_FOOTPRINT }) {
            "Esta coleção pesa mais do que o relógio aceita. Tire uma ou duas artes e tente de novo."
        }
        check(resultado.failures().isEmpty()) {
            resultado.failures().joinToString("; ") { "${it.name()}: ${it.failureMessage()}" }
        }
        resultado.validationToken()
    }
    check('\n' !in token) { "token do validador em formato inesperado" }
    return Pacote(pronto, token)
}

/** A chave nasce no aparelho e nunca sai dele. */
private fun assinar(entrada: File, saida: File) {
    val cofre = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
    if (!cofre.containsAlias(CHAVE)) {
        KeyPairGenerator.getInstance(KeyProperties.KEY_ALGORITHM_RSA, "AndroidKeyStore").apply {
            initialize(
                KeyGenParameterSpec.Builder(CHAVE, KeyProperties.PURPOSE_SIGN)
                    .setKeySize(2048)
                    .setDigests(KeyProperties.DIGEST_SHA256, KeyProperties.DIGEST_SHA512)
                    .setSignaturePaddings(KeyProperties.SIGNATURE_PADDING_RSA_PKCS1)
                    .build()
            )
        }.generateKeyPair()
    }
    val assinante = ApkSigner.SignerConfig.Builder(
        "MOSTRADOR",
        KeyConfig.Jca(cofre.getKey(CHAVE, null) as PrivateKey),
        listOf(cofre.getCertificate(CHAVE) as X509Certificate),
    ).build()
    saida.delete()
    ApkSigner.Builder(listOf(assinante)).setInputApk(entrada).setOutputApk(saida)
        .setV2SigningEnabled(true).setV3SigningEnabled(true).build().sign()
}

/** Anunciada pelo app do relógio que aceita versão nova mandada pelo celular (2.10 em diante). */
const val ATUALIZA = "mostrador_atualiza"

/** O relógio ao alcance que tem o app (ou, com outra capacidade, uma versão dele que a oferece). */
suspend fun relogio(contexto: Context, capacidade: String = "mostrador_relogio"): Node? {
    val nos = try {
        Wearable.getCapabilityClient(contexto)
            .getCapability(capacidade, CapabilityClient.FILTER_REACHABLE).await().nodes
    } catch (e: ApiException) {
        Registro.anotar("o Google Play não deu acesso ao relógio (código ${e.statusCode})")
        return null  // aparelho sem o app do relógio pareado não tem essa parte do Google Play
    }
    return nos.firstOrNull { it.isNearby } ?: nos.firstOrNull()
}

/** Se algum relógio está ligado a este celular agora, com ou sem o Molda. */
suspend fun temRelogioLigado(contexto: Context): Boolean = try {
    Wearable.getNodeClient(contexto).connectedNodes.await().isNotEmpty()
} catch (e: ApiException) {
    false  // como em [relogio]: sem relógio pareado, o Google Play não tem essa parte
}

const val SEM_RELOGIO_LIGADO = "Este celular não está ligado a um relógio agora. As artes só passam pelo celular que está " +
    "pareado com ele no Galaxy Wearable. Se for este, ligue o Bluetooth e deixe o relógio por perto."

/** O aviso da tela inicial sobre o app do relógio, ou nulo se está tudo certo ou não há relógio [ligado]. */
internal fun faltaNoRelogio(achou: Boolean, atual: Boolean, ligado: Boolean): String? = when {
    atual -> null
    achou -> "O app do relógio precisa ser atualizado."
    ligado -> "Seu relógio está ligado a este celular, mas não achei o Molda nele. Se ele já está lá, instale de novo: " +
        "até a versão 2.5, ele não se anunciava para o celular."
    else -> null
}

/** O que dizer quando [relogio] não acha nenhum: as duas causas pedem consertos diferentes. */
suspend fun porQueSemRelogio(contexto: Context): String =
    if (!temRelogioLigado(contexto)) SEM_RELOGIO_LIGADO
    else "O relógio está ligado a este celular, mas não achei o Molda nele. Toque em Conectar relógio na tela inicial " +
        "e instale, mesmo que ele já esteja lá: o das versões 2.2 a 2.5 não se anuncia para o celular."

/** Faz [pedir] e espera a mensagem de resposta do relógio; nulo se ela não vem no prazo. */
private suspend fun resposta(contexto: Context, caminho: String, prazo: Long, pedir: suspend () -> Unit): ByteArray? {
    val mensagens = Wearable.getMessageClient(contexto)
    val chegou = CompletableDeferred<ByteArray>()
    val ouvinte = MessageClient.OnMessageReceivedListener { if (it.path == caminho) chegou.complete(it.data) }
    mensagens.addListener(ouvinte).await()
    try {
        pedir()
        return withTimeoutOrNull(prazo) { chegou.await() }
    } finally {
        mensagens.removeListener(ouvinte)
    }
}

suspend fun perguntarIndicadores(contexto: Context): ByteArray {
    val no = relogio(contexto, "mostrador_indicadores") ?: error(
        if (relogio(contexto) == null) porQueSemRelogio(contexto)
        else "O app do relógio é de uma versão antiga. Atualize para ver os indicadores dele.")
    return checkNotNull(resposta(contexto, "/mostrador/indicadores", 60_000) {
        Wearable.getMessageClient(contexto).sendMessage(no.id, "/mostrador/listar", null).await()
    }) { "O relógio não respondeu. Tente de novo com ele por perto." }
}

/** O registro que o app do relógio guarda ou, entre parênteses, por que não veio. */
suspend fun registroDoRelogio(contexto: Context): String = try {
    val no = relogio(contexto, "mostrador_registro")
    if (no == null) {
        if (relogio(contexto) == null) "(${porQueSemRelogio(contexto)})" else "(o app do relógio é antigo e não guarda registro.\nPara atualizar, toque em Relógio conectado na tela inicial)"
    } else resposta(contexto, "/mostrador/registro", 15_000) {
        Wearable.getMessageClient(contexto).sendMessage(no.id, "/mostrador/ler-registro", null).await()
    }?.decodeToString() ?: "(o relógio não respondeu)"
} catch (e: CancellationException) {
    throw e
} catch (e: Exception) {
    "(não veio: ${e.message})"
}

/** Manda o pacote e espera o relógio dizer o que aconteceu. */
suspend fun enviar(contexto: Context, pacote: Pacote, passo: (Passo) -> Unit): String {
    passo(Passo.ENVIAR)
    val no = relogio(contexto) ?: error(porQueSemRelogio(contexto))
    Registro.anotar("relógio por perto: ${no.isNearby}; arquivo de ${pacote.apk.length() / 1024} KB")
    val texto = mandar(contexto, no, "/mostrador/apk", "${pacote.token}\n", pacote.apk, "/mostrador/resultado") { passo(Passo.INSTALAR) }
    check(texto.startsWith("ok:")) { "O relógio recusou: ${texto.removePrefix("erro:")}" }
    return texto.removePrefix("ok:")
}

/** Manda ao relógio a versão do app dele que vem dentro deste. Devolve o que dizer ao usuário. */
suspend fun atualizarRelogio(contexto: Context, mandou: () -> Unit): String {
    val no = relogio(contexto, ATUALIZA) ?: error(porQueSemRelogio(contexto))
    val apk = appDoRelogio(contexto)
    val texto = mandar(contexto, no, "/mostrador/versao", "", apk, "/mostrador/atualizado", mandou)
    apk.delete()
    check(!texto.startsWith("erro:")) { "O relógio recusou: ${texto.removePrefix("erro:")}" }
    return if (texto == "confirmar") "O relógio recebeu a versão nova. Abra o Molda nele, toque em Atualizar e confirme."
    else "O relógio está com o Molda ${texto.removePrefix("ok:")}."
}

/** Manda [comeco] e [arquivo] pelo canal [caminho] e espera a mensagem [volta]. */
private suspend fun mandar(contexto: Context, no: Node, caminho: String, comeco: String, arquivo: File, volta: String,
    mandou: () -> Unit): String {
    try {
        val dados = acordado(contexto) { resposta(contexto, volta, 90_000) {
            val canais = Wearable.getChannelClient(contexto)
            val canal = canais.openChannel(no.id, caminho).await()
            withContext(Dispatchers.IO) {
                canais.getOutputStream(canal).await().use { saida ->
                    saida.write(comeco.toByteArray())
                    arquivo.inputStream().use { it.copyTo(saida) }
                }
            }
            mandou()
        } }
        val texto = checkNotNull(dados?.decodeToString()) {
            "O relógio não respondeu. Abra o app Molda nele e tente de novo."
        }
        Registro.anotar("o relógio respondeu $texto")
        return texto
    } catch (e: ChannelIOException) {
        throw IOException("A conexão com o relógio caiu durante o envio (${arquivo.length() / 1024} KB, " +
            "motivo ${e.closeReason}). Deixe o relógio perto, com a tela acesa, e tente de novo.", e)
    }
}
