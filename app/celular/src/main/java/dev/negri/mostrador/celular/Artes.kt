package dev.negri.mostrador.celular

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ImageDecoder
import android.graphics.Paint
import android.graphics.Path
import android.net.Uri
import android.text.format.DateFormat
import android.util.AtomicFile
import androidx.compose.runtime.Composable
import androidx.compose.runtime.produceState
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import com.chaquo.python.Python
import dev.negri.mostrador.Registro
import java.io.File
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

private const val LADO_MAXIMO = 1600
private val um = Mutex()

/** Chama o motor Python (o mesmo do computador), um de cada vez. */
suspend fun motor(funcao: String, vararg args: Any?): String = um.withLock {
    withContext(Dispatchers.Default) {
        Python.getInstance().getModule("mostrador.app").callAttr(funcao, *args)?.toString().orEmpty()
    }
}

/** Troca o conteúdo de uma vez: se o celular desligar no meio, fica o anterior, e não um arquivo vazio. */
fun File.gravar(texto: String) = AtomicFile(this).run {
    val saida = startWrite()
    try {
        saida.write(texto.toByteArray())
        finishWrite(saida)
    } catch (e: Exception) {
        failWrite(saida)
        throw e
    }
}

/** O que a prévia mostra: a hora e o dia de agora, no formato (12h ou 24h) do celular. */
data class Agora(val hora: String, val dia: String, val semana: String, val mes: String, val n: Int) {
    fun json(): JSONObject = JSONObject().put("hora", hora).put("dia", dia).put("semana", semana).put("mes", mes).put("n", n)

    companion object {
        fun ler(contexto: Context): Agora {
            val t = LocalDateTime.now()
            fun em(formato: String) = t.format(DateTimeFormatter.ofPattern(formato))
            return Agora(em(if (DateFormat.is24HourFormat(contexto)) "HHmm" else "hhmm"), em("d"), em("EEE").uppercase(),
                em("MMM").uppercase(), t.dayOfWeek.value % 7)
        }
    }
}

/** A hora certa, que muda a cada minuto enquanto o app está na tela. */
@Composable
fun agora(): Agora {
    val contexto = LocalContext.current
    val dono = LocalLifecycleOwner.current
    return produceState(Agora.ler(contexto), dono) {
        dono.repeatOnLifecycle(Lifecycle.State.STARTED) {
            while (true) {
                value = Agora.ler(contexto)
                delay(60_050 - System.currentTimeMillis() % 60_000)
            }
        }
    }.value
}

/** Uma arte guardada: uma pasta com a foto, o recorte, as escolhas e a prévia. */
class Arte(val pasta: File) {
    val foto = File(pasta, "foto.png")
    val mascara = File(pasta, "mascara.png")
    val previa = File(pasta, "previa.png")
    val frente = File(pasta, "frente.png")
    val fundo = File(pasta, "fundo.png")  // a prévia em duas partes, para arrastar a hora ao vivo
    val hora = File(pasta, "hora.png")
    val pincel = File(pasta, "pincel.png")
    val cfg = File(pasta, "cfg.json")
    private val escolhas = File(pasta, "ajustes.json")
    private val rotulo = File(pasta, "nome.txt")

    var nome: String
        get() = if (rotulo.exists()) rotulo.readText() else ""
        set(novo) = rotulo.gravar(novo)

    fun ajustes(): Ajustes = Ajustes.ler(JSONObject(escolhas.readText()))
    fun guardar(a: Ajustes) = escolhas.gravar(a.json().toString())
}

/** Um risco do pincel, em coordenadas da foto (assim continua no lugar se o enquadramento mudar). */
data class Traco(val somar: Boolean, val raio: Float, val pontos: List<Pair<Float, Float>>)

/** A mesma do motor (digitos.ESPESSURA). */
const val ESPESSURA = 0.29

data class Ajustes(
    val x0: Int,
    val y0: Int,
    val lado: Int,
    val frente: String = "assunto",
    val cor: String? = null,
    val tema: String? = null,
    val lugares: Map<String, String>? = null,  // lugar -> indicador (ver Indicadores.kt); nulo = a disposição inicial
    val indicadores: String = "coloridos",  // ou "neutros", "imagem", ou uma cor #rrggbb
    val tracos: List<Traco> = emptyList(),
    val tamanho: Double = 1.0,  // 1 = o que o encaixe automático achou
    val espessura: Double = ESPESSURA,
    val fonte: String = "redonda",
    val formato: String = "moldado",  // ou "padrao": números iguais, sem esticar
    val hora: Pair<Double, Double>? = null,  // centro e topo da hora em 480x480; nulo = lugar automático
) {
    fun json(): JSONObject = JSONObject()
        .put("enquadramento", JSONArray(listOf(x0, y0, lado)))
        .put("frente", frente)
        .putOpt("cor", cor)
        .putOpt("tema", tema)
        .putOpt("lugares", lugares?.let(::lugaresJson))
        .put("indicadores", indicadores)
        .put("tamanho", tamanho)
        .put("espessura", espessura)
        .put("fonte", fonte)
        .put("formato", formato)
        .putOpt("hora", hora?.let { JSONArray(it.toList()) })
        .put("tracos", JSONArray(tracos.map { t ->
            JSONObject().put("somar", t.somar).put("raio", t.raio.toDouble())
                .put("pontos", JSONArray(t.pontos.flatMap { listOf(it.first.toDouble(), it.second.toDouble()) }))
        }))

    companion object {
        fun ler(j: JSONObject): Ajustes {
            val q = j.getJSONArray("enquadramento")
            val riscos = j.optJSONArray("tracos") ?: JSONArray()
            return Ajustes(
                q.getInt(0), q.getInt(1), q.getInt(2),
                j.optString("frente", "assunto"),
                if (j.has("cor")) j.getString("cor") else null,
                if (j.has("tema")) j.getString("tema") else null,
                j.optJSONObject("lugares")?.let(::lugaresDe),
                j.optString("indicadores", "coloridos"),
                (0 until riscos.length()).map { i ->
                    val t = riscos.getJSONObject(i)
                    val p = t.getJSONArray("pontos")
                    Traco(t.getBoolean("somar"), t.getDouble("raio").toFloat(),
                        (0 until p.length() step 2).map { p.getDouble(it).toFloat() to p.getDouble(it + 1).toFloat() })
                },
                j.optDouble("tamanho", 1.0),
                j.optDouble("espessura", ESPESSURA),
                j.optString("fonte", "redonda"),
                j.optString("formato", "moldado"),
                j.optJSONArray("hora")?.let { it.getDouble(0) to it.getDouble(1) },
            )
        }
    }
}

/** Da mais nova para a mais antiga. */
fun artes(contexto: Context): List<Arte> =
    File(contexto.filesDir, "artes").listFiles().orEmpty()
        .map(::Arte).filter { it.cfg.exists() }.sortedByDescending { it.pasta.name }

/** "Arte 1", "Arte 2"... para as que ainda não têm nome. */
fun darNomes(contexto: Context) {
    val todas = artes(contexto).asReversed()
    var n = todas.mapNotNull { it.nome.removePrefix("Arte ").toIntOrNull() }.maxOrNull() ?: 0
    todas.filter { it.nome.isEmpty() }.forEach { it.nome = "Arte ${++n}" }
}

/** Copia a imagem escolhida (já girada e reduzida), recorta o assunto e guarda as escolhas iniciais. */
suspend fun novaArte(contexto: Context, imagem: Uri, avisar: (String) -> Unit): Pair<Arte, String?> {
    val arte = Arte(File(contexto.filesDir, "artes/${System.currentTimeMillis()}").apply { mkdirs() })
    try {
        avisar("Abrindo a imagem")
        val bitmap = withContext(Dispatchers.IO) {
            ImageDecoder.decodeBitmap(ImageDecoder.createSource(contexto.contentResolver, imagem)) { d, info, _ ->
                val maior = maxOf(info.size.width, info.size.height)
                if (maior > LADO_MAXIMO) {
                    d.setTargetSize(info.size.width * LADO_MAXIMO / maior, info.size.height * LADO_MAXIMO / maior)
                }
                d.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
            }
        }
        val origem = File(arte.pasta, "origem.png")
        withContext(Dispatchers.IO) { origem.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) } }
        val preparado = JSONObject(motor("preparar", origem.path, arte.foto.path))
        origem.delete()

        avisar("Separando o assunto")
        val problema = separar(contexto, arte)
        val achou = problema == null

        val q = preparado.getJSONArray("enquadramento")
        val inicial = Ajustes(q.getInt(0), q.getInt(1), q.getInt(2), frente = "nada")
        if (achou) avisar("Encaixando a hora")
        arte.guardar(if (achou) encaixar(arte, inicial) else inicial)
        avisar("Desenhando")
        montar(arte, arte.ajustes(), Agora.ler(contexto))
        darNomes(contexto)
        return arte to problema
    } catch (e: Throwable) {
        arte.pasta.deleteRecursively()
        throw e
    }
}

/** Tenta o recorte automático. Devolve nulo se deu certo, ou o que dizer ao usuário. */
suspend fun separar(contexto: Context, arte: Arte): String? = try {
    if (recortar(contexto, BitmapFactory.decodeFile(arte.foto.path), arte.mascara)) null
    else "Não achei um assunto separado do fundo. Pinte em Recorte, se quiser."
} catch (e: CancellationException) {
    throw e
} catch (e: Exception) {
    Registro.anotar("recorte automático", e)
    "Sem recorte automático: ${e.message}. Tente de novo em Recorte."
}

/** O enquadramento (e o que passa na frente) que o motor acha melhor para esta arte. */
suspend fun encaixar(arte: Arte, a: Ajustes): Ajustes {
    val r = JSONObject(motor("encaixar", arte.foto.path, arte.mascara.path))
    val q = r.getJSONArray("enquadramento")
    return a.copy(x0 = q.getInt(0), y0 = q.getInt(1), lado = q.getInt(2), frente = r.getString("frente"))
}

/** Desenha a prévia com essas escolhas e devolve o cfg que o motor montou. */
suspend fun montar(arte: Arte, a: Ajustes, agora: Agora): JSONObject {
    val pedido = a.json()
        .put("foto", arte.foto.path)
        .putOpt("mascara", arte.mascara.takeIf { it.exists() }?.path)
        .put("agora", agora.json())
        .put("saida_mascara", arte.frente.path)
        .put("saida_fundo", arte.fundo.path)
        .put("saida_hora", arte.hora.path)
    pedido.remove("tracos")
    if (a.tracos.isNotEmpty()) {
        withContext(Dispatchers.IO) { desenharPincel(a, arte.pincel) }
        pedido.put("pincel", arte.pincel.path)
    }
    val cfg = motor("montar", pedido.toString(), arte.previa.path)
    arte.cfg.gravar(cfg)
    arte.guardar(a)
    return JSONObject(cfg)
}

/** A prévia de uma arte parada, com a hora de agora. */
suspend fun atualizar(arte: Arte, agora: Agora) {
    if (JSONObject(arte.cfg.readText()).has("lugares")) {
        motor("atualizar", arte.cfg.readText(), agora.json().toString(), arte.previa.path)
    } else montar(arte, arte.ajustes(), agora)  // feita numa versão anterior do app
}

/** 480x480 no enquadramento atual: branco passa na frente, preto fica atrás, cinza não muda. */
private fun desenharPincel(a: Ajustes, destino: File) {
    val bitmap = Bitmap.createBitmap(480, 480, Bitmap.Config.ARGB_8888)
    val tela = Canvas(bitmap)
    tela.drawColor(Color.rgb(128, 128, 128))
    val escala = 480f / a.lado
    val tinta = Paint().apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
    }
    for (traco in a.tracos) {
        tinta.color = if (traco.somar) Color.WHITE else Color.BLACK
        tinta.strokeWidth = traco.raio * 2 * escala
        val caminho = Path()
        traco.pontos.forEachIndexed { i, (x, y) ->
            val px = (x - a.x0) * escala
            val py = (y - a.y0) * escala
            if (i == 0) {
                caminho.moveTo(px, py)
                caminho.lineTo(px + 0.1f, py)
            } else caminho.lineTo(px, py)
        }
        tela.drawPath(caminho, tinta)
    }
    destino.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
}
