package dev.negri.mostrador.celular

import android.content.Context
import android.os.SystemClock
import androidx.core.content.edit
import dev.negri.mostrador.Registro
import java.net.HttpURLConnection
import java.net.URL
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject

/** Uma versão publicada do app; [baixar] é o APK dela ou, se faltar, a página da versão. */
class Versao(val numero: String, val baixar: String)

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
    return ultima?.takeIf { ordem(it.numero) > ordem(esta) }
}

fun adiarVersao(contexto: Context) =
    ajustes(contexto).edit { putLong(ADIADA, System.currentTimeMillis() + 3 * 24 * HORA) }

private fun consultar(): Versao {
    val conexao = URL(ULTIMA).openConnection() as HttpURLConnection
    conexao.connectTimeout = 10_000
    conexao.readTimeout = 10_000
    conexao.setRequestProperty("User-Agent", "Molda")  // o GitHub recusa pedido sem nome
    try {
        val versao = JSONObject(conexao.inputStream.use { it.readBytes().decodeToString() })
        val numero = versao.getString("tag_name").removePrefix("v")
        val arquivos = versao.getJSONArray("assets")
        val apk = (0 until arquivos.length()).map(arquivos::getJSONObject).find { it.getString("name") == "molda-$numero.apk" }
        return Versao(numero, apk?.getString("browser_download_url") ?: versao.getString("html_url"))
    } finally {
        conexao.disconnect()
    }
}

/** "2.10" vem depois de "2.9". */
internal fun ordem(versao: String): Int {
    val partes = versao.split('.')
    return (0..2).fold(0) { soma, i -> soma * 1000 + (partes.getOrNull(i)?.toIntOrNull() ?: 0) }
}
