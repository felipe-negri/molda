package dev.negri.mostrador.celular

import android.graphics.BitmapFactory
import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.negri.mostrador.Registro
import kotlin.math.roundToInt
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import org.json.JSONObject

enum class Ferramenta(val nome: String, val simbolo: String) {
    IMAGEM("Imagem", "crop"),
    RECORTE("Recorte", "layers"),
    HORA("Hora", "schedule"),
    INDICADORES("Indicadores", "speed"),
    CORES("Cores", "palette"),
}

private val Cores = listOf("#ffffff", "#101014", "#ff5d5d", "#ff8a4c", "#ffd54a", "#7ee08a", "#96ebe8", "#6aa8ff",
    "#c9a0ff", "#ff7aa8")

// sem branco e preto, que são os neutros; o motor clareia ou escurece o tom para ler sobre o fundo
private val CoresIndicadores = Cores.drop(2) + listOf("#5ad1b0", "#b08d6a")
private val TAMANHOS = 0.35..1.4

@Composable
fun TelaEditor(arte: Arte, aviso: String?, nova: Boolean, corDaArte: (Color) -> Unit, enviar: (Colecao) -> Unit, voltar: () -> Unit) {
    var ajustes by remember { mutableStateOf(arte.ajustes()) }
    var desenhado by remember { mutableStateOf<Ajustes?>(null) }
    var cfg by remember { mutableStateOf(JSONObject(arte.cfg.readText())) }
    var versao by remember { mutableIntStateOf(0) }
    var erro by remember { mutableStateOf<String?>(null) }
    var ferramenta by rememberSaveable { mutableStateOf(if (nova) Ferramenta.IMAGEM else Ferramenta.INDICADORES) }
    var lugar by remember { mutableStateOf<Lugar?>(null) }  // o que está sendo trocado
    var pincel by remember { mutableStateOf<Boolean?>(true) }  // true soma, false tira
    var grossura by remember { mutableFloatStateOf(0.05f) }  // raio, em fração do enquadramento
    var recado by remember { mutableStateOf(aviso) }
    var recortes by remember { mutableIntStateOf(0) }  // força redesenhar depois de um recorte novo
    var ocupado by remember { mutableStateOf(false) }
    var nome by remember { mutableStateOf(arte.nome) }
    var nomeando by remember { mutableStateOf(false) }
    var apagada by remember { mutableStateOf(false) }
    val contexto = LocalContext.current
    val escopo = rememberCoroutineScope()
    val agora by rememberUpdatedState(agora())
    val catalogo by produceState<Catalogo?>(null) { value = catalogo() }

    val foto = remember { BitmapFactory.decodeFile(arte.foto.path).asImageBitmap() }
    val previa = remember(versao) { arte.previa.imagem() }
    val frente = remember(versao) { arte.frente.imagem() }
    val fundo = remember(versao) { arte.fundo.imagem() }
    val hora = remember(versao) { arte.hora.imagem() }

    LaunchedEffect(Unit) {
        snapshotFlow { Triple(ajustes, agora, recortes) }.collectLatest { (pedido, hora, _) ->
            delay(250)  // espera o dedo parar
            arte.guardar(pedido)
            try {
                cfg = montar(arte, pedido, hora)
                versao++
                desenhado = pedido
                erro = null
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Registro.anotar("montar a arte", e)
                erro = e.message
            }
        }
    }
    DisposableEffect(Unit) { onDispose { if (!apagada) arte.guardar(ajustes) } }  // sair logo em seguida não perde a mudança
    fun procurarEncaixe() {
        escopo.launch {
            ocupado = true
            try {
                val achado = encaixar(arte, ajustes)
                // se nada serve, não mexe no que o usuário escolheu
                if (achado.frente == "nada") recado = "Nenhum enquadramento deixa a hora legível atrás do assunto."
                else {
                    ajustes = achado.copy(hora = null)
                    recado = null
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Registro.anotar("encaixar", e)
                recado = "Não consegui encaixar: ${e.message}"
            }
            ocupado = false
        }
    }
    LaunchedEffect(cfg) { corDaArte(cor(cfg.getString("cor_hora"))) }
    BackHandler { if (lugar != null) lugar = null else voltar() }

    // antes da primeira escolha, o que o motor pôs
    val lugares = ajustes.lugares ?: cfg.optJSONObject("lugares")?.let(::lugaresDe).orEmpty()

    FundoArte(previa)
    Column(Modifier.fillMaxSize().statusBarsPadding()) {
        Cabecalho(nome, voltar, { nomeando = true }) {
            Botao("Enviar", { enviar(Colecao(arte.pasta.name, nome, listOf(arte.pasta.name), "acordar")) },
                simbolo = "watch", ligado = desenhado == ajustes)
        }
        BoxWithConstraints(Modifier.fillMaxWidth().padding(top = 2.dp, bottom = 12.dp), Alignment.Center) {
            val tela = LocalConfiguration.current.screenHeightDp.dp
            val lado by animateDpAsState(if (lugar == null) minOf(maxWidth * 0.8f, tela * 0.36f) else minOf(maxWidth * 0.6f, tela * 0.25f), label = "lado")
            Visor(
                foto, previa, frente, fundo, hora, remember(cfg) { Hora.ler(cfg) }, ajustes, desenhado, ferramenta,
                pincel = pincel, raio = grossura, modifier = Modifier.size(lado),
                atual = { ajustes },
                mudar = { ajustes = it },
            ) {
                val c = catalogo
                if (ferramenta == Ferramenta.INDICADORES && c != null) Contornos(c.lugares, lugares, lugar) { lugar = it }
            }
        }
        val painel = Modifier.weight(1f).fillMaxWidth().clip(RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp))
            .background(Color(0xFF14161B))
        val c = catalogo
        val aberto = lugar
        if (aberto != null && c != null) {
            EscolherIndicador(c, aberto, lugares, cfg.getString("tema"), cfg.optString("cor_indicadores").takeIf { it.startsWith("#") },
                agora, painel, fechar = { lugar = null }) { valor ->
                ajustes = ajustes.copy(lugares = if (valor == null) lugares - aberto.id else lugares + (aberto.id to valor))
                lugar = null
            }
            return@Column
        }
        Column(painel.verticalScroll(rememberScrollState()).padding(20.dp), Arrangement.spacedBy(14.dp)) {
            val texto = erro ?: if (cfg.optBoolean("hora_na_frente"))
                "O assunto cobriria a hora, então ela ficou na frente. Mova a imagem ou a hora para mudar." else recado
            if (texto != null && ferramenta != Ferramenta.INDICADORES) Dica(texto, simbolo = if (erro != null) "warning" else "info")
            when (ferramenta) {
                Ferramenta.IMAGEM -> Enquadrar(ajustes, foto, arte.mascara.exists(), ocupado, ::procurarEncaixe) { ajustes = it }
                Ferramenta.RECORTE -> {
                    if (!arte.mascara.exists()) Botao(if (ocupado) "Recortando" else "Recortar o assunto", {
                        escopo.launch {
                            ocupado = true
                            recado = separar(contexto, arte)
                            ocupado = false
                            if (recado == null) {
                                recortes++
                                procurarEncaixe()
                            }
                        }
                    }, ligado = !ocupado, simbolo = "layers")
                    Frente(ajustes, pincel, grossura, { pincel = it }, { grossura = it }) { ajustes = it }
                }
                Ferramenta.HORA -> Numeros(ajustes) { ajustes = it }
                Ferramenta.INDICADORES -> if (c != null) ListaDeLugares(c, lugares, arte, erro, { ajustes = ajustes.copy(lugares = it) }) { lugar = it }
                Ferramenta.CORES -> Estilo(ajustes, cfg.getString("cor_hora")) { ajustes = it }
            }
        }
        Row(Modifier.fillMaxWidth().background(Color(0xFF101216)).navigationBarsPadding().padding(8.dp, 8.dp).selectableGroup()) {
            Ferramenta.entries.forEach { f ->
                val esta = f == ferramenta
                Column(Modifier.weight(1f).clip(RoundedCornerShape(16.dp))
                    .background(if (esta) MaterialTheme.colorScheme.primary else Color.Transparent)
                    .selectable(esta, role = Role.Tab) { ferramenta = f }.padding(vertical = 8.dp),
                    Arrangement.spacedBy(4.dp), Alignment.CenterHorizontally) {
                    val tinta = if (esta) MaterialTheme.colorScheme.onPrimary else Suave
                    Simbolo(f.simbolo, cor = tinta)
                    Text(f.nome, color = tinta, style = MaterialTheme.typography.labelMedium, maxLines = 1)
                }
            }
        }
    }
    if (nomeando) DialogoNome(nome, { nomeando = false }, {
        arte.nome = it
        nome = it
        nomeando = false
    }) {
        apagada = true
        arte.pasta.deleteRecursively()
        voltar()
    }
}

@Composable
private fun DialogoNome(atual: String, fechar: () -> Unit, salvar: (String) -> Unit, apagar: () -> Unit) {
    var texto by remember { mutableStateOf(atual) }
    var certeza by remember { mutableStateOf(false) }
    if (certeza) AlertDialog(
        onDismissRequest = fechar, title = { Text("Apagar esta arte?") },
        text = { Text("Ela sai do app e das coleções. O que já está no relógio continua lá.") },
        confirmButton = { TextButton(apagar) { Text("Apagar") } },
        dismissButton = { TextButton(fechar) { Text("Cancelar") } },
    ) else AlertDialog(
        onDismissRequest = fechar, title = { Text("Nome da arte") },
        text = { OutlinedTextField(texto, { texto = it }, singleLine = true, shape = RoundedCornerShape(18.dp)) },
        confirmButton = { TextButton({ salvar(texto.trim()) }, enabled = texto.isNotBlank()) { Text("Salvar") } },
        dismissButton = { TextButton({ certeza = true }) { Text("Apagar arte", color = MaterialTheme.colorScheme.error) } },
    )
}

/** Onde o motor pôs a hora na última prévia (480x480): centro, topo, tamanho e a caixa em volta dos números. */
private data class Hora(val cx: Double, val topo: Double, val tamanho: Double, val caixa: IntRect) {
    companion object {
        fun ler(cfg: JSONObject): Hora? {
            val l = cfg.optJSONArray("lugar") ?: return null  // arte de uma versão anterior, ainda sem redesenhar
            val d = cfg.getJSONArray("digitos").let { t -> (0 until t.length()).map { t.getJSONArray(it) } }
            return Hora(l.getDouble(0), l.getDouble(1), l.getDouble(2), IntRect(
                d.minOf { it.getInt(0) }, d.minOf { it.getInt(1) },
                d.maxOf { it.getInt(0) + it.getInt(2) }, d.maxOf { it.getInt(1) + it.getInt(3) }))
        }
    }
}

/** O mostrador redondo: arrasta e aproxima para enquadrar, pinta o que passa na frente, ou mexe na hora. */
@Composable
private fun Visor(
    foto: ImageBitmap,
    previa: ImageBitmap?,
    frente: ImageBitmap?,
    fundo: ImageBitmap?,
    numeros: ImageBitmap?,
    feita: Hora?,
    ajustes: Ajustes,
    desenhado: Ajustes?,
    ferramenta: Ferramenta,
    pincel: Boolean?,
    raio: Float,
    modifier: Modifier,
    atual: () -> Ajustes,
    mudar: (Ajustes) -> Unit,
    sobre: @Composable () -> Unit,
) {
    val agora by rememberUpdatedState(ajustes)
    var risco by remember { mutableStateOf<List<Offset>>(emptyList()) }
    val pintando = ferramenta == Ferramenta.RECORTE && pincel != null
    val mudouQuadro = desenhado != null &&
        (desenhado.x0 != ajustes.x0 || desenhado.y0 != ajustes.y0 || desenhado.lado != ajustes.lado)

    // a hora segue o dedo antes de a prévia ficar pronta; pronta, vale onde o motor conseguiu pôr
    val pronta = desenhado == ajustes
    val lugar = feita?.let { if (pronta) it.cx to it.topo else ajustes.hora ?: (it.cx to it.topo) }
    val tamanho = if (pronta && feita != null) feita.tamanho else ajustes.tamanho
    val vezes = if (feita == null) 1f else (tamanho / feita.tamanho).toFloat()
    val movendo = ferramenta == Ferramenta.HORA && !pronta && fundo != null && numeros != null && feita != null && desenhado != null &&
        !mudouQuadro && (desenhado.hora != ajustes.hora || desenhado.tamanho != ajustes.tamanho)
    val feitaAgora by rememberUpdatedState(feita)
    val desenhadoAgora by rememberUpdatedState(desenhado)

    fun mexer(dx: Float, dy: Float, zoom: Float) {
        val f = feitaAgora ?: return
        val a = atual()  // direto do estado: podem chegar vários movimentos antes de a tela redesenhar
        val parado = a == desenhadoAgora
        val (cx, topo) = a.hora.takeUnless { parado } ?: (f.cx to f.topo)
        mudar(a.copy(hora = (cx + dx).coerceIn(0.0, 480.0) to (topo + dy).coerceIn(0.0, 480.0),
            tamanho = ((if (parado) f.tamanho else a.tamanho) * zoom).coerceIn(TAMANHOS)))
    }

    val gestos = when {
        pintando -> Modifier.pointerInput(pincel, raio) {
            detectDragGestures(
                onDragStart = { risco = listOf(it) },
                onDragCancel = { risco = emptyList() },
                onDragEnd = {
                    val a = agora
                    val escala = a.lado.toFloat() / size.width
                    mudar(a.copy(tracos = a.tracos + Traco(pincel!!, raio * a.lado,
                        risco.map { a.x0 + it.x * escala to a.y0 + it.y * escala })))
                    risco = emptyList()
                },
            ) { ponto, _ -> risco = risco + ponto.position }
        }
        ferramenta == Ferramenta.IMAGEM -> Modifier.pointerInput(Unit) {
            // acumula em float: arredondar a cada movimento perderia os arrastos curtos
            var cx = 0f
            var cy = 0f
            var lado = 0f
            var emitido: Ajustes? = null
            detectTransformGestures { _, arrasto, zoom, _ ->
                val a = agora
                if (a != emitido) {
                    lado = a.lado.toFloat()
                    cx = a.x0 + lado / 2
                    cy = a.y0 + lado / 2
                }
                val escala = lado / size.width
                lado = (lado / zoom).coerceIn(120f, maxOf(foto.width, foto.height) * 1.4f)
                cx = (cx - arrasto.x * escala).coerceIn(0f, foto.width.toFloat())
                cy = (cy - arrasto.y * escala).coerceIn(0f, foto.height.toFloat())
                emitido = a.copy(x0 = (cx - lado / 2).toInt(), y0 = (cy - lado / 2).toInt(), lado = lado.toInt())
                mudar(emitido!!)
            }
        }
        ferramenta == Ferramenta.HORA -> Modifier.pointerInput(Unit) {
            detectTransformGestures { _, arrasto, zoom, _ ->
                mexer(arrasto.x * 480 / size.width, arrasto.y * 480 / size.width, zoom)
            }
        }
        else -> Modifier
    }

    BoxWithConstraints(modifier.caixa().semantics { contentDescription = "Prévia do mostrador" }.then(gestos)) {
        Canvas(Modifier.fillMaxSize()) {
            if (mudouQuadro || previa == null) recorteCru(foto, ajustes) else if (movendo) {
                inteiro(fundo)
                val escala = size.width / 480 * vezes
                val c = feita.caixa.inflate(8).intersect(IntRect(0, 0, 480, 480))  // 8 = o halo
                drawImage(numeros, c.topLeft, c.size,
                    IntOffset((lugar!!.first * size.width / 480 + (c.left - feita.cx) * escala).toInt(),
                        (lugar.second * size.width / 480 + (c.top - feita.topo) * escala).toInt()),
                    IntSize((c.width * escala).toInt(), (c.height * escala).toInt()))
            } else inteiro(previa)
            if (risco.isNotEmpty() && frente != null && !mudouQuadro) {
                // enquanto pinta, o que passa na frente fica verde; fora disso a prévia é a do relógio
                inteiro(frente, ColorFilter.colorMatrix(ColorMatrix(floatArrayOf(
                    0f, 0f, 0f, 0f, 60f,
                    0f, 0f, 0f, 0f, 255f,
                    0f, 0f, 0f, 0f, 150f,
                    0.42f, 0f, 0f, 0f, 0f))))
            }
            if (risco.isNotEmpty()) {
                val caminho = Path().apply {
                    moveTo(risco[0].x, risco[0].y)
                    risco.forEach { lineTo(it.x, it.y) }
                }
                drawPath(caminho, if (pincel == true) Color(0xAA3CFF96) else Color(0xAAFF4060),
                    style = Stroke(raio * 2 * size.width, cap = StrokeCap.Round, join = StrokeJoin.Round))
            }
        }
        if (ferramenta == Ferramenta.HORA && feita != null && lugar != null && !mudouQuadro) {
            val ponto = maxWidth / 480  // um ponto do mostrador
            val esquerda = ponto * (lugar.first + (feita.caixa.left - feita.cx) * vezes).toFloat()
            val topo = ponto * lugar.second.toFloat()
            val largura = ponto * (feita.caixa.width * vezes)
            val altura = ponto * (feita.caixa.height * vezes)
            val cor = MaterialTheme.colorScheme.primary
            Box(Modifier.offset(esquerda - 6.dp, topo - 6.dp).size(largura + 12.dp, altura + 12.dp)
                .border(1.5.dp, cor.copy(alpha = 0.8f), RoundedCornerShape(10.dp)))
            val larguraAgora by rememberUpdatedState(largura)
            val alturaAgora by rememberUpdatedState(altura)
            Box(Modifier.offset(esquerda + largura + 6.dp - 24.dp, topo + altura + 6.dp - 24.dp).size(48.dp)
                .semantics { contentDescription = "Puxar para mudar o tamanho da hora" }
                .pointerInput(Unit) {
                    detectDragGestures { ponteiro, d ->
                        ponteiro.consume()
                        // o centro e o topo ficam parados: a largura cresce para os dois lados
                        mexer(0f, 0f, 1 + (d.x / (larguraAgora.toPx() / 2) + d.y / alturaAgora.toPx()) / 2)
                    }
                }, Alignment.Center) {
                Box(Modifier.size(20.dp).clip(CircleShape).background(cor).border(2.dp, Color.Black, CircleShape))
            }
        }
        sobre()
        if (desenhado != ajustes && !movendo) {
            CircularProgressIndicator(Modifier.align(Alignment.Center).size(36.dp))
        }
    }
}

private fun DrawScope.inteiro(imagem: ImageBitmap, filtro: ColorFilter? = null) = drawImage(
    imagem, dstSize = IntSize(size.width.toInt(), size.height.toInt()), colorFilter = filtro)

/** A foto no novo enquadramento, enquanto a prévia completa não fica pronta. */
private fun DrawScope.recorteCru(foto: ImageBitmap, a: Ajustes) {
    val escala = size.width / a.lado
    drawImage(foto, dstOffset = IntOffset((-a.x0 * escala).toInt(), (-a.y0 * escala).toInt()),
        dstSize = IntSize((foto.width * escala).toInt(), (foto.height * escala).toInt()))
}

@Composable
private fun Enquadrar(ajustes: Ajustes, foto: ImageBitmap, temRecorte: Boolean, ocupado: Boolean, encaixar: () -> Unit, mudar: (Ajustes) -> Unit) {
    Rotulo("Enquadrar", "Arraste a arte no relógio. Dois dedos aproximam ou afastam.")
    if (temRecorte) Botao(if (ocupado) "Procurando" else "Achar o melhor encaixe", encaixar, simbolo = "tune", ligado = !ocupado)
    fun quadro(lado: Int) = mudar(ajustes.copy(x0 = (foto.width - lado) / 2, y0 = (foto.height - lado) / 2, lado = lado))
    Opcoes(listOf(minOf(foto.width, foto.height) to "Preencher", maxOf(foto.width, foto.height) to "Imagem inteira"), null, ::quadro)
}

@Composable
private fun Frente(
    ajustes: Ajustes,
    pincel: Boolean?,
    grossura: Float,
    escolherPincel: (Boolean?) -> Unit,
    escolherGrossura: (Float) -> Unit,
    mudar: (Ajustes) -> Unit,
) {
    Rotulo("O que passa na frente da hora")
    Opcoes(listOf("assunto" to "O desenho", "base" to "Só a base", "cores" to "Só as cores", "nada" to "Nada"),
        ajustes.frente) {
        mudar(ajustes.copy(frente = it))
    }
    Rotulo("Corrigir com o dedo", "Pinte direto no relógio.")
    Opcoes(listOf<Pair<Boolean?, String>>(true to "Trazer para a frente", false to "Mandar para trás"), pincel, escolherPincel)
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text("Pincel", color = MaterialTheme.colorScheme.onSurfaceVariant)
        Spacer(Modifier.width(12.dp))
        Slider(grossura, escolherGrossura, valueRange = 0.012f..0.11f)
    }
    Row {
        TextButton({ mudar(ajustes.copy(tracos = ajustes.tracos.dropLast(1))) }, enabled = ajustes.tracos.isNotEmpty()) {
            Text("Desfazer")
        }
        TextButton({ mudar(ajustes.copy(tracos = emptyList())) }, enabled = ajustes.tracos.isNotEmpty()) {
            Text("Limpar pintura")
        }
    }
}

@Composable
private fun Numeros(ajustes: Ajustes, mudar: (Ajustes) -> Unit) {
    Rotulo("Formato", "Arraste a hora no relógio para mover. Puxe a bolinha do canto, ou use dois dedos, para mudar o tamanho.")
    Opcoes(listOf("moldado" to "Moldar à imagem", "padrao" to "Tamanho padrão"), ajustes.formato) {
        mudar(ajustes.copy(formato = it))
    }
    Rotulo("Fonte")
    Opcoes(listOf("redonda" to "Redonda", "quadrada" to "Quadrada", "digital" to "Digital", "contorno" to "Contorno"),
        ajustes.fonte) { mudar(ajustes.copy(fonte = it)) }
    Controle("Tamanho", ajustes.tamanho, TAMANHOS, "${(ajustes.tamanho * 100).roundToInt()}%") {
        mudar(ajustes.copy(tamanho = it))
    }
    Controle("Espessura", ajustes.espessura, 0.14..0.34, "${(ajustes.espessura / ESPESSURA * 100).roundToInt()}%") {
        mudar(ajustes.copy(espessura = it))
    }
    val automatico = ajustes.copy(tamanho = 1.0, espessura = ESPESSURA, fonte = "redonda", formato = "moldado",
        hora = null)
    TextButton({ mudar(automatico) }, enabled = ajustes != automatico) {
        Text("Voltar ao automático")
    }
}

/** Bolinhas de cor, cinco por linha. */
@Composable
private fun Paleta(cores: List<String>, escolhida: String?, escolher: (String) -> Unit) {
    cores.chunked(5).forEach { linha ->
        Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween) {
            linha.forEach { hex ->
                Box(
                    Modifier.size(52.dp).clip(CircleShape).background(cor(hex))
                        .border(1.dp, MaterialTheme.colorScheme.outline, CircleShape)
                        .clickable { escolher(hex) }
                        .semantics { contentDescription = "Cor $hex" },
                    Alignment.Center,
                ) {
                    if (escolhida == hex) Simbolo("check", descricao = "Escolhida",
                        cor = if (hex == "#101014") Color.White else Color(0xFF101014))
                }
            }
        }
    }
}

@Composable
private fun Estilo(ajustes: Ajustes, usada: String, mudar: (Ajustes) -> Unit) {
    Rotulo("Cor da hora")
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Ficha("Escolhida pela arte", ajustes.cor == null) { mudar(ajustes.copy(cor = null)) }
        Box(Modifier.size(26.dp).background(cor(usada), CircleShape).border(1.dp, MaterialTheme.colorScheme.outline, CircleShape)
            .semantics { contentDescription = "Cor em uso" })
    }
    Paleta(Cores, ajustes.cor) { mudar(ajustes.copy(cor = it)) }
    Rotulo("Cor dos indicadores")
    Opcoes(listOf("imagem" to "Cor da imagem", "coloridos" to "Coloridos", "neutros" to "Neutros"),
        ajustes.indicadores) { mudar(ajustes.copy(indicadores = it)) }
    Paleta(CoresIndicadores, ajustes.indicadores) { mudar(ajustes.copy(indicadores = it)) }
    Rotulo("Fundo dos indicadores")
    Opcoes(listOf<Pair<String?, String>>(null to "Automático", "escuro" to "Escuro", "claro" to "Claro"), ajustes.tema) {
        mudar(ajustes.copy(tema = it))
    }
}

/** Controle deslizante que anda de 1 em 1 centésimo. */
@Composable
private fun Controle(nome: String, valor: Double, faixa: ClosedFloatingPointRange<Double>, mostra: String, mudar: (Double) -> Unit) {
    Column {
        Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween) {
            Rotulo(nome)
            Text(mostra, color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
        }
        Slider(valor.toFloat(), { mudar((it * 100).roundToInt() / 100.0) }, Modifier.semantics { contentDescription = nome },
            valueRange = faixa.start.toFloat()..faixa.endInclusive.toFloat())
    }
}

@Composable
fun Rotulo(texto: String, explica: String? = null) = Column(Modifier.padding(top = 4.dp)) {
    Text(texto, style = MaterialTheme.typography.titleMedium, fontSize = 18.sp)
    if (explica != null) Text(explica, color = Suave)
}
