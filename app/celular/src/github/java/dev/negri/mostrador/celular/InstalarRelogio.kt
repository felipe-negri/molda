package dev.negri.mostrador.celular

import android.content.Context
import com.flyfishxu.kadb.Kadb
import com.flyfishxu.kadb.cert.KadbCert
import com.flyfishxu.kadb.cert.OkioFilePrivateKeyStore
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okio.Path.Companion.toOkioPath

private const val PACOTE = "dev.negri.mostrador"
private const val TROCAR = "com.google.wear.permission.SET_PUSHED_WATCH_FACE_AS_ACTIVE"

private var comChave = false

/** A chave ADB fica no app: o relógio só pede o código de pareamento na primeira vez. */
private fun prepararChave(contexto: Context) {
    if (comChave) return
    KadbCert.configure(store = OkioFilePrivateKeyStore(File(contexto.filesDir, "adbkey").toOkioPath()))
    comChave = true
}

suspend fun parear(contexto: Context, host: String, porta: Int, codigo: String) {
    prepararChave(contexto)
    Kadb.pair(host, porta, codigo, "Molda")
}

/** O app do relógio que vem dentro deste, copiado para um arquivo. */
suspend fun appDoRelogio(contexto: Context): File = withContext(Dispatchers.IO) {
    File(contexto.cacheDir, "relogio.apk").also { apk ->
        contexto.assets.open("relogio.apk").use { de -> apk.outputStream().use { de.copyTo(it) } }
    }
}

/**
 * Instala o app do relógio (vem dentro deste) pela depuração por Wi-Fi e já o deixa trocar o mostrador.
 * Recusa qualquer aparelho que não seja um relógio.
 */
suspend fun instalarNoRelogio(contexto: Context, host: String, porta: Int) = withContext(Dispatchers.IO) {
    prepararChave(contexto)
    val apk = appDoRelogio(contexto)
    Kadb.create(host, porta, connectTimeout = 10_000, socketTimeout = 120_000).use { relogio ->
        val tipo = relogio.shell("getprop ro.build.characteristics").allOutput
        check("watch" in tipo) { "O aparelho em $host não é um relógio." }
        relogio.install(apk, "-r")
        relogio.shell("pm grant $PACOTE $TROCAR")  // se falhar, o app do relógio ainda pede na tela
        relogio.shell("appops set $PACOTE REQUEST_INSTALL_PACKAGES allow")  // para as próximas versões irem direto do celular
    }
    apk.delete()
}

const val SE_JA_ESTA_LA = " Se ele já está lá, instale de novo: até a versão 2.5, ele não se anunciava para o celular."

/** Anunciada pelo app do relógio que aceita versão nova mandada pelo celular (2.10 em diante). */
const val ATUALIZA = "mostrador_atualiza"

/** O anúncio mais novo do app do relógio: quem não o tem está numa versão que vale atualizar. */
const val ANUNCIO_ATUAL = "mostrador_chave"  // 2.11: aceita a assinatura nova, a da Play Store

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
