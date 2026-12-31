package dev.negri.mostrador.celular

import androidx.compose.ui.res.painterResource
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.Image
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts.PickVisualMedia
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.LifecycleResumeEffect
import dev.negri.mostrador.Registro
import kotlin.coroutines.cancellation.CancellationException
import java.io.IOException
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** As prévias das artes, sempre com a hora de agora: pasta -> imagem. */
@Composable
fun previas(lista: List<Arte>): Map<String, ImageBitmap> {
    val imagens = remember { mutableStateMapOf<String, ImageBitmap>() }
    val agora = agora()
    LaunchedEffect(lista, agora) {
        for (arte in lista) if (arte.pasta.name !in imagens) arte.previa.imagem()?.let { imagens[arte.pasta.name] = it }
        for (arte in lista) {
            try {
                atualizar(arte, agora)
                arte.previa.imagem()?.let { imagens[arte.pasta.name] = it }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Registro.anotar("prévia de ${arte.pasta.name}", e)  // fica a imagem anterior
            }
        }
    }
    return imagens
}

@Composable
fun TelaInicio(abrir: (Arte, String?, Boolean) -> Unit, montar: (Colecao?) -> Unit, enviar: (Colecao) -> Unit) {
    val contexto = LocalContext.current
    val escopo = rememberCoroutineScope()
    val lista = remember { artes(contexto) }
    val colecoes = remember { colecoes(contexto) }
    val imagens = previas(lista)
    var andamento by remember { mutableStateOf<String?>(null) }
    var erro by remember { mutableStateOf<String?>(null) }
    var conectado by remember { mutableStateOf<String?>(null) }
    var falta by remember { mutableStateOf<String?>(null) }  // o que o app do relógio precisa
    var procurou by remember { mutableStateOf(false) }
    var instalando by remember { mutableStateOf(false) }
    var registro by remember { mutableStateOf(false) }
    var vez by remember { mutableIntStateOf(0) }
    var novidade by remember { mutableStateOf<Versao?>(null) }
    var baixando by remember { mutableStateOf<Job?>(null) }
    var baixado by remember { mutableIntStateOf(0) }

    LifecycleResumeEffect(Unit) {
        val busca = escopo.launch { novidade = versaoNova(contexto) }
        onPauseOrDispose { busca.cancel() }
    }

    LaunchedEffect(instalando) {
        // depois de instalar, o relógio leva uns segundos para se anunciar
        var buscou = false
        repeat(10) { volta ->
            conectado = runCatching { relogio(contexto)?.displayName }.getOrNull()
            // o anúncio mais novo do relógio: quem não o tem está numa versão que vale atualizar
            val atual = runCatching { relogio(contexto, "mostrador_acordado") }.getOrNull() != null
            falta = faltaNoRelogio(conectado != null, atual, volta >= 2 && temRelogioLigado(contexto))
            procurou = true
            if (!buscou && runCatching { relogio(contexto, "mostrador_indicadores") }.getOrNull() != null) {
                buscou = true
                Registro.anotar("relógio encontrado")
                DoRelogio.buscar(contexto)  // se falhar, fica a lista anterior e o editor deixa tentar de novo
            }
            if (atual) return@LaunchedEffect
            delay(3000)
        }
        Registro.anotar(if (conectado != null) "o app do relógio é antigo" else "relógio não encontrado. ${porQueSemRelogio(contexto)}")
    }
    val escolher = rememberLauncherForActivityResult(PickVisualMedia()) { uri ->
        if (uri != null) escopo.launch {
            andamento = "Abrindo a imagem"
            runCatching { novaArte(contexto, uri) { andamento = it } }
                .onSuccess { (arte, aviso) -> abrir(arte, aviso, true) }
                .onFailure {
                    Registro.anotar("nova arte", it) // a tela só mostra a mensagem
                    erro = it.message ?: it.toString()
                }
            andamento = null
        }
    }
    val nova = { escolher.launch(PickVisualMediaRequest(PickVisualMedia.ImageOnly)) }

    val enviada = remember { ultimoEnvio(contexto)?.let { e -> e.copy(artes = e.artes.filter { a -> lista.any { it.pasta.name == a } }) } }
        ?.takeIf { it.artes.isNotEmpty() }
    val mostra = enviada?.let { it.artes[vez % it.artes.size] } ?: lista.firstOrNull()?.pasta?.name

    FundoArte(imagens[mostra])
    LazyVerticalGrid(
        GridCells.Fixed(2), Modifier.fillMaxSize().safeDrawingPadding(),
        contentPadding = PaddingValues(20.dp, 0.dp, 20.dp, 28.dp),
        horizontalArrangement = Arrangement.spacedBy(16.dp), verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        fun inteira(chave: String, conteudo: @Composable () -> Unit) =
            item(chave, { GridItemSpan(2) }) { conteudo() }
        inteira("topo") {
            Row(Modifier.fillMaxWidth().padding(top = 14.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
                Row(Modifier.weight(1f), Arrangement.spacedBy(2.dp), Alignment.CenterVertically) {
                    // o desenho do ícone tem margem em volta: o recuo o alinha com o resto
                    Image(painterResource(R.drawable.icone_frente), null, Modifier.offset(x = (-12).dp).size(60.dp))
                    Text("Molda", Modifier.offset(x = (-12).dp), style = MaterialTheme.typography.headlineSmall)
                }
                Conexao(conectado, procurou) { instalando = true }
            }
        }
        novidade?.let { versao ->
            inteira("novidade") {
                Column(Modifier.fillMaxWidth().background(Painel, RoundedCornerShape(22.dp)).padding(16.dp),
                    Arrangement.spacedBy(12.dp)) {
                    Text("Saiu o Molda ${versao.numero}", style = MaterialTheme.typography.titleMedium)
                    Text("São ${versao.bytes / 1_000_000} MB. Suas artes e coleções ficam.", color = Suave)
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        Botao(if (baixando == null) "Atualizar" else "Baixando $baixado%", {
                            baixado = 0
                            baixando = escopo.launch {
                                try {
                                    instalarVersao(contexto, versao) { baixado = it }
                                } catch (e: CancellationException) {
                                    throw e
                                } catch (e: Exception) {
                                    Registro.anotar("atualizar o app", e)
                                    erro = if (e is IOException) "Não consegui baixar a versão nova. Confira a internet e tente de novo."
                                        else "Não consegui atualizar: ${e.message}"
                                } finally {
                                    baixando = null
                                }
                            }
                        }, Modifier.weight(1f), ligado = baixando == null)
                        if (baixando == null) Botao("Depois", { adiarVersao(contexto); novidade = null }, Modifier.weight(1f), secundario = true)
                        else Botao("Cancelar", { baixando?.cancel() }, Modifier.weight(1f), secundario = true)
                    }
                }
            }
        }
        falta?.let { texto -> inteira("falta") {
            Column(Modifier.fillMaxWidth().background(Painel, RoundedCornerShape(22.dp)).padding(16.dp),
                Arrangement.spacedBy(12.dp)) {
                Text(texto)
                Botao(if (conectado != null) "Atualizar o relógio" else "Instalar no relógio", { instalando = true },
                    simbolo = "watch", secundario = true)
            }
        } }
        inteira("agora") {
            Column(Modifier.fillMaxWidth(), Arrangement.spacedBy(6.dp), Alignment.CenterHorizontally) {
                if (mostra == null) AnelVazio(agora().hora)
                else Relogio(imagens[mostra], "Mostrador", Modifier.fillMaxWidth(0.74f).widthIn(max = 340.dp)
                    .then(if ((enviada?.artes?.size ?: 0) > 1) Modifier.clip(CircleShape)
                        .clickable(onClickLabel = "Passar para a próxima arte") { vez++ } else Modifier))
                Spacer(Modifier.height(8.dp))
                Text(enviada?.nome ?: if (mostra == null) "Sua imagem, com a hora por trás" else "Pronto para enviar",
                    style = MaterialTheme.typography.headlineSmall, textAlign = TextAlign.Center)
                Text(when {
                    enviada == null && mostra == null -> "Escolha um desenho ou foto. O assunto passa na frente dos números."
                    enviada == null -> "Abra uma arte para ajustar e enviar ao relógio."
                    enviada.artes.size > 1 -> "Último envio ao relógio: ${enviada.artes.size} artes, trocam ${quando(enviada.troca)}."
                    else -> "Último envio ao relógio."
                }, color = Suave, textAlign = TextAlign.Center)
                Spacer(Modifier.height(10.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Botao("Nova arte", nova, Modifier.weight(1f), "add_photo_alternate")
                    if (lista.size > 1) Botao("Nova coleção", { montar(null) }, Modifier.weight(1f), "auto_awesome_motion",
                        secundario = true)
                }
            }
        }
        if (colecoes.isNotEmpty()) inteira("t-colecoes") { Titulo("Coleções") }
        items(colecoes, { "c" + it.id }, { GridItemSpan(2) }) { c ->
            Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(22.dp)).background(Painel)
                .clickable(onClickLabel = "Abrir a coleção") { montar(c) }.padding(start = 14.dp, top = 12.dp, bottom = 12.dp, end = 6.dp),
                Arrangement.spacedBy(14.dp), Alignment.CenterVertically) {
                Row(horizontalArrangement = Arrangement.spacedBy((-20).dp)) {
                    c.artes.take(3).forEach { Face(imagens[it], Modifier.background(Painel, CircleShape).padding(3.dp).size(54.dp)) }
                }
                Column(Modifier.weight(1f)) {
                    Text(c.nome, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text("${c.artes.size} artes, ${quando(c.troca)}", color = Suave, style = MaterialTheme.typography.bodySmall)
                }
                BotaoSimbolo("watch", "Enviar ${c.nome} para o relógio") { enviar(c) }
            }
        }
        if (lista.isNotEmpty()) inteira("t-artes") { Titulo("Artes") }
        items(lista, { it.pasta.name }) { arte ->
            Column(Modifier.clip(RoundedCornerShape(24.dp)).clickable(onClickLabel = "Ajustar") { abrir(arte, null, false) }
                .padding(bottom = 6.dp), Arrangement.spacedBy(8.dp), Alignment.CenterHorizontally) {
                Face(imagens[arte.pasta.name], Modifier.fillMaxWidth())
                Text(arte.nome, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
        inteira("registro") {
            TextButton({ registro = true }) { Text("Algo deu errado? Ver o registro", color = Suave) }
        }
    }
    andamento?.let { texto ->
        Column(Modifier.fillMaxSize().background(Fundo.copy(alpha = 0.94f)).pointerInput(Unit) {},
            Arrangement.Center, Alignment.CenterHorizontally) {
            CircularProgressIndicator()
            Spacer(Modifier.height(20.dp))
            Text(texto, style = MaterialTheme.typography.titleMedium)
        }
    }
    if (registro) FolhaRegistro { registro = false }
    if (instalando) FolhaRelogio(atualizar = conectado != null) { instalando = false }
    erro?.let {
        AlertDialog(onDismissRequest = { erro = null }, confirmButton = { TextButton({ erro = null }) { Text("Fechar") } },
            dismissButton = { TextButton({ erro = null; registro = true }) { Text("Ver o registro") } },
            title = { Text("Não deu certo") }, text = { Text(it) })
    }
}

@Composable
private fun Titulo(texto: String) =
    Text(texto, Modifier.padding(top = 14.dp), style = MaterialTheme.typography.titleLarge.copy(fontSize = 20.sp))

@Composable
private fun Conexao(nome: String?, procurou: Boolean, instalar: () -> Unit) {
    val falta = procurou && nome == null
    Row(Modifier.heightIn(min = 36.dp).clip(CircleShape).background(Color.White.copy(alpha = 0.1f))
        .then(if (procurou) Modifier.clickable(onClickLabel = if (falta) "Instalar o app no relógio" else "Atualizar o app do relógio",
            onClick = instalar) else Modifier)
        .padding(horizontal = 13.dp, vertical = 8.dp), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) {
        Box(Modifier.size(8.dp).background(when {
            nome != null -> Color(0xFF48E08F)
            falta -> Color(0xFFFFB43C)
            else -> Suave
        }, CircleShape))
        Text(when {
            nome != null -> "Relógio conectado"
            falta -> "Conectar relógio"
            else -> "Procurando"
        }, style = MaterialTheme.typography.bodySmall, maxLines = 1)
    }
}

/** Os quatro arcos do mostrador, como ilustração da tela vazia. */
@Composable
private fun AnelVazio(hora: String) {
    Box(Modifier.size(220.dp).background(Painel, CircleShape), Alignment.Center) {
        Canvas(Modifier.fillMaxSize().padding(14.dp)) {
            val cores = listOf(0xFF50B4FF, 0xFFFFB43C, 0xFF3CE696, 0xFFFF6482)
            listOf(-82f, 25f, 207f, 96f).forEachIndexed { i, inicio ->
                drawArc(Color(cores[i]), inicio - 90f, 57f, false, Offset.Zero, Size(size.width, size.height),
                    style = Stroke(10.dp.toPx(), cap = StrokeCap.Round))
            }
        }
        Text("${hora.take(2)}:${hora.drop(2)}", fontSize = 56.sp, fontWeight = FontWeight.ExtraBold, color = Destaque)
    }
}
