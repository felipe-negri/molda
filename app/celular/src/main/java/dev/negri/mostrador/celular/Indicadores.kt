package dev.negri.mostrador.celular

import android.content.Context
import android.util.Base64
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import dev.negri.mostrador.Registro
import java.io.File
import java.util.zip.GZIPInputStream
import kotlinx.coroutines.CancellationException
import org.json.JSONArray
import org.json.JSONObject

/** Um lugar do mostrador. geo: canto = ângulos; faixa = centro y; redondo = centro (em 480x480). */
data class Lugar(val id: String, val nome: String, val forma: String, val geo: List<Float>)

/** Um indicador que se pode pôr. [valor] é o que vai para o motor: o id de um nativo ou o JSON de um app. */
data class Indicador(val valor: String, val nome: String, val grupo: String, val sobre: String, val configurar: Boolean = false) {
    val id = idDe(valor)
}

const val OUTROS_APPS = "Apps do relógio"

class Catalogo(val lugares: List<Lugar>, val nativos: List<Indicador>, val maximoApps: Int)

private var lido: Catalogo? = null

suspend fun catalogo(): Catalogo = lido ?: JSONObject(motor("catalogo")).run {
    fun <T> lista(nome: String, faz: (JSONObject) -> T) = getJSONArray(nome).let { a -> (0 until a.length()).map { faz(a.getJSONObject(it)) } }
    Catalogo(
        lista("lugares") { l ->
            val geo = l.getJSONArray("geo")
            Lugar(l.getString("id"), l.getString("nome"), l.getString("forma"), (0 until geo.length()).map { geo.getDouble(it).toFloat() })
        },
        lista("indicadores") { Indicador(it.getString("id"), it.getString("nome"), it.getString("grupo"), it.getString("sobre")) },
        getInt("maximo_apps"),
    )
}.also { lido = it }

fun deApp(valor: String) = valor.startsWith("{")
fun idDe(valor: String): String = if (deApp(valor)) JSONObject(valor).getString("app") else valor
fun nomeDe(valor: String, c: Catalogo): String =
    if (deApp(valor)) JSONObject(valor).getString("nome") else c.nativos.find { it.id == valor }?.nome ?: valor

fun lugaresJson(l: Map<String, String>) = JSONObject().apply { l.forEach { (k, v) -> put(k, if (deApp(v)) JSONObject(v) else v) } }
fun lugaresDe(j: JSONObject): Map<String, String> = j.keys().asSequence().filter { !j.isNull(it) }.associateWith { j.get(it).toString() }

/** O que o relógio do usuário tem de indicadores; a última lista recebida fica guardada. */
object DoRelogio {
    var lista by mutableStateOf<List<Indicador>>(emptyList())
        private set

    private fun arquivo(contexto: Context) = File(contexto.filesDir, "indicadores.json")

    fun lembrar(contexto: Context) {
        val arq = arquivo(contexto)
        if (arq.exists()) lista = ler(JSONArray(arq.readText()))
    }

    private fun ler(a: JSONArray) = (0 until a.length()).map { a.getJSONObject(it) }.map { j ->
        val motor = JSONObject()
        for (chave in listOf("app", "nome", "tipos", "exemplo", "icone")) motor.putOpt(chave, j.opt(chave))
        Indicador(motor.toString(), j.getString("nome"), OUTROS_APPS, j.getString("de"), j.optBoolean("configurar"))
    }.sortedWith(compareBy({ it.sobre }, { it.nome }))

    /** Pergunta ao relógio. Devolve nulo se deu certo, ou o que dizer ao usuário. */
    suspend fun buscar(contexto: Context): String? = try {
        val dados = perguntarIndicadores(contexto)
        val a = JSONArray(GZIPInputStream(dados.inputStream()).readBytes().decodeToString())
        val pasta = File(contexto.filesDir, "icones").apply { mkdirs() }
        for (i in 0 until a.length()) {
            val j = a.getJSONObject(i)
            val png = j.optString("icone").ifEmpty { continue }
            val arq = File(pasta, "${j.getString("app").hashCode()}.png")
            arq.writeBytes(Base64.decode(png, Base64.NO_WRAP))
            j.put("icone", arq.path)
        }
        arquivo(contexto).gravar(a.toString())
        lista = ler(a)
        null
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        Registro.anotar("lista de indicadores", e)
        e.message ?: e.toString()
    }
}
