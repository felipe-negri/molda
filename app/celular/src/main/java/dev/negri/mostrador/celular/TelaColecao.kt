package dev.negri.mostrador.celular

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import org.json.JSONObject

private val PASSOS = listOf("Escolha as artes", "Quando trocar", "Veja como fica")

/** Monta uma coleção em três passos: quais artes e em que ordem, quando trocar, e a simulação. */
@Composable
fun TelaColecao(inicial: Colecao?, enviar: (Colecao) -> Unit, voltar: () -> Unit) {
    val contexto = LocalContext.current
    val lista = remember { artes(contexto) }
    val imagens = previas(lista)
    var passo by remember { mutableIntStateOf(1) }
    var c by remember {
        mutableStateOf(inicial ?: Colecao(System.currentTimeMillis().toString(), "Coleção ${colecoes(contexto).size + 1}",
            emptyList(), "acordar"))
    }
    var vez by remember { mutableIntStateOf(0) }
    var apagando by remember { mutableStateOf(false) }
    fun salvar() = c.copy(nome = c.nome.trim().ifEmpty { "Coleção" }).also { c = it; guardar(contexto, it) }
    val recua: () -> Unit = {
        if (passo == 3) salvar()  // o nome pode ter mudado
        if (passo > 1) passo-- else voltar()
    }
    BackHandler(onBack = recua)

    val mostrada = c.artes.getOrNull(vez % c.artes.size.coerceAtLeast(1))
    if (passo == 3) FundoArte(imagens[mostrada])
    Column(Modifier.fillMaxSize().statusBarsPadding()) {
        Cabecalho(PASSOS[passo - 1], recua) {
            if (inicial != null) BotaoSimbolo("delete", "Apagar a coleção") { apagando = true }
        }
        Row(Modifier.fillMaxWidth().padding(horizontal = 20.dp).semantics { contentDescription = "Passo $passo de 3" },
            Arrangement.spacedBy(6.dp)) {
            repeat(3) {
                Box(Modifier.weight(1f).height(4.dp).background(
                    if (it < passo) MaterialTheme.colorScheme.primary else Color.White.copy(alpha = 0.15f), CircleShape))
            }
        }
        Box(Modifier.weight(1f).fillMaxWidth()) {
            when (passo) {
                1 -> Escolher(lista, c.artes, imagens) { c = c.copy(artes = it) }
                2 -> Quando(c.troca) { c = c.copy(troca = it) }
                3 -> Simular(c, lista, imagens[mostrada], vez, { vez++ }) { c = c.copy(nome = it) }
            }
        }
        Column(Modifier.fillMaxWidth().background(Color(0xFF101216), RoundedCornerShape(topStart = 26.dp, topEnd = 26.dp))
            .navigationBarsPadding().padding(20.dp, 14.dp, 20.dp, 16.dp), Arrangement.spacedBy(12.dp)) {
            Ordem(c.artes, imagens)
            Botao(
                when {
                    c.artes.size < 2 -> "Escolha pelo menos 2"
                    passo < 3 -> "Continuar com ${c.artes.size} artes"
                    else -> "Enviar para o relógio"
                },
                {
                    if (passo == 3) enviar(salvar())
                    else {
                        passo++
                        vez = 0
                        if (passo == 3) salvar()
                    }
                },
                simbolo = if (passo == 3) "watch" else null, ligado = c.artes.size > 1, largo = true,
            )
        }
    }
    if (apagando) AlertDialog(
        onDismissRequest = { apagando = false }, title = { Text("Apagar esta coleção?") },
        text = { Text("As artes continuam no app, e o que já está no relógio continua lá.") },
        confirmButton = { TextButton({ apagar(contexto, c); voltar() }) { Text("Apagar") } },
        dismissButton = { TextButton({ apagando = false }) { Text("Cancelar") } },
    )
}

@Composable
private fun Escolher(lista: List<Arte>, escolhidas: List<String>, imagens: Map<String, ImageBitmap>, mudar: (List<String>) -> Unit) {
    LazyVerticalGrid(GridCells.Fixed(2), contentPadding = PaddingValues(20.dp, 16.dp),
        horizontalArrangement = Arrangement.spacedBy(16.dp), verticalArrangement = Arrangement.spacedBy(18.dp)) {
        item("texto", { GridItemSpan(2) }) {
            Text("O relógio mostra uma arte de cada vez, na ordem em que você tocar. De 2 a $MAXIMO artes.", color = Suave)
        }
        items(lista, { it.pasta.name }) { arte ->
            val id = arte.pasta.name
            val n = escolhidas.indexOf(id)
            val cheio = n < 0 && escolhidas.size >= MAXIMO
            Column(Modifier.clip(RoundedCornerShape(12.dp)).clickable(enabled = !cheio) {
                mudar(if (n >= 0) escolhidas - id else escolhidas + id)
            }.semantics {
                selected = n >= 0
                stateDescription = if (n >= 0) "Número ${n + 1}" else "Fora da coleção"
            }.padding(bottom = 4.dp), Arrangement.spacedBy(8.dp), Alignment.CenterHorizontally) {
                Box {
                    Face(imagens[id], Modifier.fillMaxWidth().marcada(n >= 0, MaterialTheme.colorScheme.primary)
                        .alpha(if (n >= 0) 1f else if (cheio) 0.3f else 0.65f))
                    val bola = Modifier.align(Alignment.TopEnd).size(36.dp)
                    if (n >= 0) Box(bola.background(MaterialTheme.colorScheme.primary, CircleShape), Alignment.Center) {
                        Text("${n + 1}", color = Fundo, fontWeight = FontWeight.ExtraBold)
                    } else Box(bola.background(Painel.copy(alpha = 0.85f), CircleShape)
                        .border(2.dp, Color.White.copy(alpha = 0.3f), CircleShape))
                }
                Text(arte.nome, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}

@Composable
private fun Quando(troca: String, mudar: (String) -> Unit) {
    Column(Modifier.verticalScroll(rememberScrollState()).padding(20.dp), Arrangement.spacedBy(12.dp)) {
        for ((id, simbolo, titulo, texto) in listOf(
            listOf("acordar", "light_mode", "Ao acender a tela", "Se o minuto virou com a tela apagada, aparece outra arte quando ela acende. Idas rápidas ao menu não trocam."),
            listOf("minuto", "schedule", "A cada minuto", "A arte muda junto com a hora, mesmo com a tela já acesa."),
        )) {
            val escolhida = troca == id
            Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(24.dp)).background(Painel)
                .border(3.dp, if (escolhida) MaterialTheme.colorScheme.primary else Color.Transparent, RoundedCornerShape(24.dp))
                .clickable { mudar(id) }.semantics { selected = escolhida }.padding(18.dp),
                Arrangement.spacedBy(16.dp), Alignment.CenterVertically) {
                Simbolo(simbolo, tam = 34.dp, cor = MaterialTheme.colorScheme.primary)
                Column {
                    Text(titulo, style = MaterialTheme.typography.titleMedium)
                    Text(texto, color = Suave, style = MaterialTheme.typography.bodyMedium)
                }
            }
        }
        Dica("Cada arte leva os números, as cores e os indicadores dela.")
    }
}

@Composable
private fun Simular(c: Colecao, lista: List<Arte>, imagem: ImageBitmap?, vez: Int, passar: () -> Unit, nomear: (String) -> Unit) {
    val atual = vez % c.artes.size
    val avisos by produceState(emptyList<String>()) { value = appsEmConflito(lista.filter { it.pasta.name in c.artes }
        .sortedBy { c.artes.indexOf(it.pasta.name) }) }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(20.dp),
        Arrangement.spacedBy(6.dp), Alignment.CenterHorizontally) {
        Relogio(imagem, "Arte ${atual + 1}", Modifier.fillMaxWidth(0.74f).widthIn(max = 340.dp).clip(CircleShape)
            .clickable(onClickLabel = "Passar para a próxima arte", onClick = passar))
        Spacer(Modifier.height(8.dp))
        Text(lista.find { it.pasta.name == c.artes[atual] }?.nome.orEmpty(), style = MaterialTheme.typography.headlineSmall)
        Text("Arte ${atual + 1} de ${c.artes.size}. " + if (c.troca == "acordar") "Toque no relógio para simular a tela acendendo."
            else "Toque no relógio para simular um minuto passando.", color = Suave, textAlign = TextAlign.Center)
        OutlinedTextField(c.nome, nomear, Modifier.fillMaxWidth().padding(top = 10.dp), singleLine = true,
            label = { Text("Nome da coleção") }, shape = RoundedCornerShape(18.dp))
        avisos.forEach { Dica(it, Modifier.padding(top = 6.dp)) }
    }
}

/** O relógio aceita um app só por lugar: se as artes pedem apps diferentes ali, vale o da primeira. */
private suspend fun appsEmConflito(artes: List<Arte>): List<String> {
    val c = catalogo()
    val postos = artes.map { JSONObject(it.cfg.readText()).optJSONObject("lugares")?.let(::lugaresDe).orEmpty() }
    return c.lugares.mapNotNull { lugar ->
        val apps = postos.mapNotNull { l -> l[lugar.id]?.takeIf(::deApp) }.distinctBy(::idDe)
        if (apps.size < 2) null
        else "${lugar.nome}: as artes pedem indicadores de apps diferentes, e o relógio só aceita um por lugar. " +
            "Vai aparecer ${nomeDe(apps[0], c)} nelas. Para ter os dois, mude um deles de lugar."
    }
}

@Composable
private fun Ordem(escolhidas: List<String>, imagens: Map<String, ImageBitmap>) {
    // fora da fileira rolável, que não quebra a linha
    if (escolhidas.isEmpty()) return Text("Toque nas artes na ordem em que devem aparecer.", Modifier.heightIn(min = 48.dp), color = Suave)
    Row(Modifier.fillMaxWidth().heightIn(min = 48.dp).horizontalScroll(rememberScrollState()),
        Arrangement.spacedBy(7.dp), Alignment.CenterVertically) {
        escolhidas.forEachIndexed { i, id ->
            if (i > 0) Simbolo("arrow_forward", tam = 18.dp, cor = Suave)
            Face(imagens[id], Modifier.size(48.dp))
        }
        if (escolhidas.size > 1) Simbolo("replay", tam = 18.dp, cor = Suave)
    }
}
