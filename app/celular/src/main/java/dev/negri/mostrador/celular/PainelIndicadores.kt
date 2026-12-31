package dev.negri.mostrador.celular

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.negri.mostrador.Registro
import java.io.File
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

private const val RAIO = 224f  // linha do meio dos cantos, como em mostrador/indicadores.py

private fun polar(angulo: Float) = Math.toRadians(angulo - 90.0).let {
    Offset(240 + RAIO * cos(it).toFloat(), 240 + RAIO * sin(it).toFloat())
}

/** O contorno de um lugar, em 480x480. */
private fun Lugar.forma(): Path = Path().apply {
    when (forma) {
        "canto" -> {
            val (a, b) = geo
            fun roda(centro: Offset, raio: Float, de: Float, varre: Float) = arcTo(Rect(centro, raio), de - 90, varre, false)
            val meio = Offset(240f, 240f)
            roda(meio, RAIO + 15, a, b - a)
            roda(polar(b), 15f, b, 180f)
            roda(meio, RAIO - 15, b, a - b)
            roda(polar(a), 15f, a + 180, 180f)
            close()
        }
        "faixa" -> addRoundRect(RoundRect(Rect(162f, geo[0] - 26, 318f, geo[0] + 26), CornerRadius(24f)))
        else -> addOval(Rect(Offset(geo[0], geo[1]), 44f))
    }
}

private fun Lugar.centro() = when (forma) {
    "canto" -> polar((geo[0] + geo[1]) / 2)
    "faixa" -> Offset(240f, geo[0])
    else -> Offset(geo[0], geo[1])
}

/** O dedo caiu neste lugar? Com folga, porque os cantos são finos. */
private fun Lugar.contem(p: Offset): Boolean = when (forma) {
    "canto" -> {
        val angulo = (Math.toDegrees(atan2(p.y - 240.0, p.x - 240.0)) + 450) % 360
        hypot(p.x - 240, p.y - 240) > 190 && angulo in geo[0] - 7.0..geo[1] + 7.0
    }
    "faixa" -> abs(p.x - 240) < 82 && abs(p.y - geo[0]) < 32
    else -> hypot(p.x - geo[0], p.y - geo[1]) < 50
}

/** Os dez lugares desenhados sobre a prévia; tocar num deles abre a escolha. A lista embaixo faz o mesmo. */
@Composable
fun Contornos(lugares: List<Lugar>, postos: Map<String, String>, aberto: Lugar?, abrir: (Lugar) -> Unit) {
    val ultimo by rememberUpdatedState(abrir)
    val formas = remember(lugares) { lugares.map { it to it.forma() } }
    Canvas(Modifier.fillMaxSize().pointerInput(lugares) {
        detectTapGestures { toque ->
            val p = toque * (480f / size.width)
            lugares.sortedBy { it.forma == "canto" }.firstOrNull { it.contem(p) }?.let { ultimo(it) }
        }
    }) {
        scale(size.width / 480, Offset.Zero) {
            for ((lugar, forma) in formas) {
                val este = lugar == aberto
                if (lugar.id !in postos) {
                    drawPath(forma, Color.Black.copy(alpha = 0.45f))
                    val c = lugar.centro()
                    for (d in listOf(Offset(9f, 0f), Offset(0f, 9f))) drawLine(Color.White, c - d, c + d, 4f, StrokeCap.Round)
                }
                drawPath(forma, Color.White.copy(alpha = if (este) 1f else 0.75f), style = Stroke(if (este) 6f else 2.5f,
                    pathEffect = if (este) null else PathEffect.dashPathEffect(floatArrayOf(7f, 7f))))
            }
        }
    }
}

/** Um relógio pequeno com o lugar aceso. */
@Composable
private fun Mapa(lugar: Lugar) {
    val cor = MaterialTheme.colorScheme.primary
    val forma = remember(lugar) { lugar.forma() }
    Canvas(Modifier.size(42.dp)) {
        scale(size.width / 480, Offset.Zero) {
            drawCircle(Color.White.copy(alpha = 0.1f), 238f, Offset(240f, 240f))
            drawPath(forma, cor)
            drawPath(forma, cor, style = Stroke(26f))
        }
    }
}

/** O painel de indicadores: os dez lugares e o que há em cada um. */
@Composable
fun ListaDeLugares(
    c: Catalogo, postos: Map<String, String>, arte: Arte, erro: String?, mudar: (Map<String, String>) -> Unit, abrir: (Lugar) -> Unit,
) {
    val contexto = LocalContext.current
    val escopo = rememberCoroutineScope()
    var copia by remember(postos) { mutableStateOf<String?>(null) }
    Rotulo("Indicadores", "Toque num lugar do relógio, ou na lista, para escolher o que aparece ali.")
    if (erro != null) Dica(erro, simbolo = "warning")
    Column {
        c.lugares.forEach { lugar ->
            val posto = postos[lugar.id]
            Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).clickable { abrir(lugar) }.padding(vertical = 10.dp),
                Arrangement.spacedBy(14.dp), Alignment.CenterVertically) {
                Mapa(lugar)
                Column(Modifier.weight(1f)) {
                    Text(posto?.let { nomeDe(it, c) } ?: "Vazio", style = MaterialTheme.typography.titleSmall,
                        color = if (posto == null) Suave else Tinta)
                    Text(lugar.nome, color = Suave, style = MaterialTheme.typography.bodySmall)
                }
                Simbolo(if (posto == null) "add" else "chevron_right", cor = Suave)
            }
            HorizontalDivider(color = Color.White.copy(alpha = 0.08f))
        }
    }
    if (c.lugares.any { it.forma == "redondo" && it.id in postos })
        Text("Com os redondos em uso, a hora encolhe e desvia deles.", color = Suave, style = MaterialTheme.typography.bodySmall)
    if (artes(contexto).size > 1) Botao(copia ?: "Usar em todas as artes", {
        copia = "Copiando"
        escopo.launch {
            copia = try {
                for (outra in artes(contexto)) if (outra.pasta != arte.pasta) {
                    montar(outra, outra.ajustes().copy(lugares = postos), Agora.ler(contexto))
                }
                "Copiado para todas"
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Registro.anotar("copiar indicadores", e)
                "Não consegui copiar"
            }
        }
    }, simbolo = if (copia == "Copiado para todas") "check" else "content_copy", secundario = true, largo = true, ligado = copia != "Copiando")
    if (postos.isNotEmpty()) Botao("Tirar todos", { mudar(emptyMap()) }, simbolo = "delete", secundario = true, largo = true)
}

/** A escolha do que vai num lugar. */
@Composable
fun EscolherIndicador(
    c: Catalogo, lugar: Lugar, postos: Map<String, String>, tema: String, cor: String?, agora: Agora,
    modifier: Modifier, fechar: () -> Unit, escolher: (String?) -> Unit,
) {
    val contexto = LocalContext.current
    val escopo = rememberCoroutineScope()
    var busca by remember { mutableStateOf("") }
    var grupo by remember { mutableStateOf<String?>(null) }
    var buscando by remember { mutableStateOf(false) }
    var problema by remember { mutableStateOf<String?>(null) }
    val atual = postos[lugar.id]?.let(::idDe)
    val grupos = c.nativos.map { it.grupo }.distinct() + OUTROS_APPS
    // um app a mais do que o relógio aceita não pode ser escolhido (trocar o deste lugar pode)
    val lotado = postos.count { (l, v) -> l != lugar.id && deApp(v) } >= c.maximoApps
    val serve = (c.nativos + DoRelogio.lista).filter {
        (grupo == null || it.grupo == grupo) && (it.nome + " " + it.sobre).contains(busca.trim(), ignoreCase = true)
    }

    Column(modifier.imePadding().padding(top = 10.dp)) {
        Row(Modifier.fillMaxWidth().padding(start = 20.dp, end = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(lugar.nome, Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
            BotaoSimbolo("close", "Fechar", fechar)
        }
        TextField(busca, { busca = it }, Modifier.fillMaxWidth().padding(horizontal = 20.dp), singleLine = true,
            placeholder = { Text("Procurar indicador") }, leadingIcon = { Simbolo("search", cor = Suave) }, shape = CircleShape,
            colors = TextFieldDefaults.colors(focusedIndicatorColor = Color.Transparent, unfocusedIndicatorColor = Color.Transparent,
                focusedContainerColor = PainelAlto, unfocusedContainerColor = PainelAlto))
        LazyRow(Modifier.padding(vertical = 10.dp), contentPadding = PaddingValues(horizontal = 20.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            item { Ficha("Todos", grupo == null) { grupo = null } }
            items(grupos) { g -> Ficha(g, grupo == g) { grupo = g } }
        }
        LazyColumn(Modifier.weight(1f).navigationBarsPadding(), contentPadding = PaddingValues(12.dp, 0.dp, 12.dp, 20.dp)) {
            if (atual != null) item("vazio") {
                Linha(false, { escolher(null) }, { Simbolo("block", tam = 30.dp, cor = Suave) }, "Deixar vazio", null)
            }
            for (g in grupos) {
                val deste = serve.filter { it.grupo == g }
                if (deste.isEmpty() && (g != OUTROS_APPS || grupo !in listOf(null, OUTROS_APPS))) continue
                item("g$g") { Text(g, Modifier.padding(start = 10.dp, top = 14.dp, bottom = 4.dp), color = Suave, style = MaterialTheme.typography.titleSmall) }
                items(deste, { it.id }) { i ->
                    val cheio = lotado && deApp(i.valor)
                    Linha(i.id == atual, { escolher(i.valor) }, { Amostra(i, tema, cor, agora) }, i.nome,
                        if (i.configurar) "${i.sobre}. Pede ajuste no relógio e pode ficar vazio" else i.sobre, !cheio)
                }
                if (g == OUTROS_APPS) item("relogio") {
                    Column(Modifier.padding(8.dp), Arrangement.spacedBy(10.dp)) {
                        when {
                            problema != null -> Dica(problema!!, simbolo = "warning")
                            lotado -> Dica("O relógio aceita até ${c.maximoApps} indicadores de apps. Tire um para pôr outro.")
                            DoRelogio.lista.isEmpty() -> Dica("Aqui entram os indicadores dos apps do seu relógio, como Samsung Health e Clima.")
                        }
                        Botao(if (buscando) "Perguntando ao relógio" else if (DoRelogio.lista.isEmpty()) "Buscar no relógio" else "Atualizar a lista", {
                            buscando = true
                            escopo.launch {
                                problema = DoRelogio.buscar(contexto)
                                buscando = false
                            }
                        }, simbolo = "refresh", secundario = true, ligado = !buscando)
                    }
                }
            }
        }
    }
}

@Composable
private fun Linha(escolhida: Boolean, acao: () -> Unit, figura: @Composable () -> Unit, nome: String, sobre: String?, ligada: Boolean = true) {
    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(if (escolhida) Color.White.copy(alpha = 0.1f) else Color.Transparent)
        .clickable(ligada, onClick = acao).semantics { selected = escolhida }.alpha(if (ligada) 1f else 0.4f).padding(8.dp),
        Arrangement.spacedBy(14.dp), Alignment.CenterVertically) {
        Box(Modifier.size(62.dp), Alignment.Center) { figura() }
        Column(Modifier.weight(1f)) {
            Text(nome, style = MaterialTheme.typography.titleSmall)
            if (sobre != null) Text(sobre, color = Suave, style = MaterialTheme.typography.bodySmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
        if (escolhida) Simbolo("check", cor = MaterialTheme.colorScheme.primary, descricao = "Em uso")
    }
}

/** O indicador desenhado pelo motor, como ficaria num dos redondos. */
@Composable
private fun Amostra(i: Indicador, tema: String, cor: String?, agora: Agora) {
    val contexto = LocalContext.current
    val imagem by produceState<ImageBitmap?>(null, i.valor, tema, cor) {
        val arq = File(contexto.cacheDir, "amostras/${listOf(i.valor, tema, cor, agora.dia).hashCode()}.png")
        try {
            if (!arq.exists()) {
                arq.parentFile!!.mkdirs()
                val valor = if (deApp(i.valor)) i.valor else "\"${i.valor}\""
                motor("amostra", valor, "fe", tema, cor, agora.json().toString(), arq.path)
            }
            value = arq.imagem()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Registro.anotar("amostra de ${i.id}", e)
        }
    }
    imagem?.let { Image(it, null, Modifier.fillMaxSize()) }
}
