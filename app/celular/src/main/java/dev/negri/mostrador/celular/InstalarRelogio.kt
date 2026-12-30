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

/**
 * Instala o app do relógio (vem dentro deste) pela depuração por Wi-Fi e já o deixa trocar o mostrador.
 * Recusa qualquer aparelho que não seja um relógio.
 */
suspend fun instalarNoRelogio(contexto: Context, host: String, porta: Int) = withContext(Dispatchers.IO) {
    prepararChave(contexto)
    val apk = File(contexto.cacheDir, "relogio.apk")
    contexto.assets.open("relogio.apk").use { de -> apk.outputStream().use { de.copyTo(it) } }
    Kadb.create(host, porta, connectTimeout = 10_000, socketTimeout = 120_000).use { relogio ->
        val tipo = relogio.shell("getprop ro.build.characteristics").allOutput
        check("watch" in tipo) { "O aparelho em $host não é um relógio." }
        relogio.install(apk, "-r")
        relogio.shell("pm grant $PACOTE $TROCAR")  // se falhar, o app do relógio ainda pede na tela
    }
    apk.delete()
}
