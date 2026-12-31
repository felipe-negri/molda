package dev.negri.mostrador.celular

import android.content.Context
import android.content.Intent
import android.os.SystemClock
import androidx.core.content.FileProvider
import androidx.core.content.edit
import dev.negri.mostrador.Registro
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import org.json.JSONObject

/** Uma versão publicada do app e o APK dela. */
class Versao(val numero: String, val endereco: String, val bytes: Long)

private const val ULTIMA = "https://api.github.com/repos/felipe-negri/molda/releases/latest"
private const val HORA = 3_600_000L
private const val ADIADA = "versaoAdiadaAte"

private var ultima: Versao? = null
private var conferida = 0L

private fun ajustes(contexto: Context) = contexto.getSharedPreferences("novidade", Context.MODE_PRIVATE)

/** A versão publicada no GitHub, se for mais nova que esta e o aviso não estiver adiado. Sem rede, fica para a próxima. */
suspend fun versaoNova(contexto: Context): Versao? {
    if (System.currentTimeMillis() < ajustes(contexto).getLong(ADIADA, 0)) return null
    val agora = SystemClock.elapsedRealtime()
    if (ultima == null || agora - conferida > 6 * HORA) try {
        ultima = withContext(Dispatchers.IO) { consultar() }
        conferida = agora
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        Registro.anotar("não deu para ver se há versão nova", e)
    }
    val esta = contexto.packageManager.getPackageInfo(contexto.packageName, 0).versionName.orEmpty()
    return ultima?.takeIf { ordem(it.numero) > ordem(esta) }.also { if (it == null) baixada(contexto).delete() }
}

fun adiarVersao(contexto: Context) =
    ajustes(contexto).edit { putLong(ADIADA, System.currentTimeMillis() + 3 * 24 * HORA) }

private fun baixada(contexto: Context) = File(contexto.cacheDir, "versao/molda.apk")

/** Baixa a versão e abre a tela de instalação do Android, que só aceita um app com a mesma assinatura deste. */
suspend fun instalarVersao(contexto: Context, versao: Versao, andou: (Int) -> Unit) {
    val apk = baixada(contexto)
    if (apk.length() != versao.bytes) withContext(Dispatchers.IO) {
        Registro.anotar("baixando a versão ${versao.numero}")
        apk.parentFile!!.mkdirs()
        val conexao = conectar(versao.endereco)
        try {
            conexao.inputStream.use { de ->
                apk.outputStream().use { para ->
                    val parte = ByteArray(64 * 1024)
                    var total = 0L
                    while (true) {
                        val lidos = de.read(parte)
                        if (lidos < 0) break
                        ensureActive()
                        para.write(parte, 0, lidos)
                        total += lidos
                        andou((total * 100 / versao.bytes).toInt())
                    }
                }
            }
        } finally {
            conexao.disconnect()
        }
        check(apk.length() == versao.bytes) { "O arquivo não veio inteiro. Tente de novo." }
    }
    Registro.anotar("abrindo a instalação da versão ${versao.numero}")
    contexto.startActivity(Intent(Intent.ACTION_VIEW)
        .setDataAndType(FileProvider.getUriForFile(contexto, "${contexto.packageName}.arquivos", apk), "application/vnd.android.package-archive")
        .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION))
}

private fun conectar(endereco: String) = (URL(endereco).openConnection() as HttpURLConnection).apply {
    connectTimeout = 10_000
    readTimeout = 10_000
    setRequestProperty("User-Agent", "Molda")  // o GitHub recusa pedido sem nome
}

private fun consultar(): Versao {
    val conexao = conectar(ULTIMA)
    try {
        val versao = JSONObject(conexao.inputStream.use { it.readBytes().decodeToString() })
        val numero = versao.getString("tag_name").removePrefix("v")
        val arquivos = versao.getJSONArray("assets")
        val apk = (0 until arquivos.length()).map(arquivos::getJSONObject).first { it.getString("name") == "molda-$numero.apk" }
        return Versao(numero, apk.getString("browser_download_url"), apk.getLong("size"))
    } finally {
        conexao.disconnect()
    }
}

/** "2.10" vem depois de "2.9". */
internal fun ordem(versao: String): Int {
    val partes = versao.split('.')
    return (0..2).fold(0) { soma, i -> soma * 1000 + (partes.getOrNull(i)?.toIntOrNull() ?: 0) }
}
