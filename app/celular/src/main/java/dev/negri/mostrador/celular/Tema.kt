package dev.negri.mostrador.celular

import android.content.Context
import android.graphics.BitmapFactory
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.ExperimentalTextApi
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.graphics.scale
import java.io.File
import org.json.JSONObject

val Fundo = Color(0xFF0C0D10)
val Painel = Color(0xFF17191F)
val PainelAlto = Color(0xFF22252D)
val Tinta = Color(0xFFF4F5F7)
val Suave = Color(0xFFA9AFBB)
val Destaque = Color(0xFFFFA45C)
private val Escuro = Color(0xFF0B0C10)  // texto sobre a cor de destaque

@OptIn(ExperimentalTextApi::class)
private val Figtree = FontFamily(listOf(400, 500, 600, 700, 800).map {
    Font(R.font.figtree, FontWeight(it), variationSettings = FontVariation.Settings(FontVariation.weight(it)))
})
private val Letras = Typography().run {
    fun TextStyle.nossa(peso: FontWeight? = null) = copy(fontFamily = Figtree, fontWeight = peso ?: fontWeight)
    Typography(
        displayLarge.nossa(), displayMedium.nossa(), displaySmall.nossa(),
        headlineLarge.nossa(FontWeight.ExtraBold), headlineMedium.nossa(FontWeight.ExtraBold),
        headlineSmall.nossa(FontWeight.ExtraBold),
        titleLarge.nossa(FontWeight.Bold), titleMedium.nossa(FontWeight.Bold), titleSmall.nossa(FontWeight.SemiBold),
        bodyLarge.nossa(), bodyMedium.nossa().copy(fontSize = 15.sp, lineHeight = 21.sp), bodySmall.nossa().copy(fontSize = 13.5.sp),
        labelLarge.nossa(FontWeight.Bold).copy(fontSize = 15.sp), labelMedium.nossa(FontWeight.SemiBold), labelSmall.nossa(),
    )
}

/** Tema escuro; a cor de destaque acompanha a arte que está aberta. */
@Composable
fun TemaMostrador(destaque: Color, conteudo: @Composable () -> Unit) {
    val cor = if (destaque.luminance() < 0.25f) Destaque else destaque
    MaterialTheme(
        colorScheme = darkColorScheme(
            primary = cor, onPrimary = Escuro,
            primaryContainer = cor.copy(alpha = 0.22f), onPrimaryContainer = Tinta,
            secondaryContainer = cor.copy(alpha = 0.22f), onSecondaryContainer = Tinta,
            background = Fundo, onBackground = Tinta, surface = Fundo, onSurface = Tinta,
            surfaceContainerLow = Painel, surfaceContainer = Painel, surfaceContainerHigh = PainelAlto,
            surfaceContainerHighest = PainelAlto, onSurfaceVariant = Suave,
            outline = Color(0xFF555B68), outlineVariant = Color(0xFF353A44),
        ),
        typography = Letras, content = conteudo,
    )
}

/** Os ícones vêm da mesma fonte de símbolos que o mostrador usa. */
private val FonteSimbolos = FontFamily(Font(R.font.simbolos))
private var glifos: JSONObject? = null

fun carregarSimbolos(contexto: Context) {
    glifos = JSONObject(contexto.assets.open("simbolos.json").use { it.readBytes().decodeToString() })
}

@Composable
fun Simbolo(nome: String, modifier: Modifier = Modifier, tam: Dp = 24.dp, cor: Color = Color.Unspecified, descricao: String? = null) {
    val corpo = with(LocalDensity.current) { tam.toSp() }  // não cresce com a letra do sistema
    Text(glifos?.optString(nome).orEmpty(), modifier.clearAndSetSemantics { if (descricao != null) contentDescription = descricao },
        color = cor, style = TextStyle(fontFamily = FonteSimbolos, fontSize = corpo, lineHeight = corpo))
}

@Composable
fun BotaoSimbolo(nome: String, descricao: String, acao: () -> Unit) =
    IconButton(acao) { Simbolo(nome, descricao = descricao) }

@Composable
fun Botao(
    texto: String, acao: () -> Unit, modifier: Modifier = Modifier, simbolo: String? = null, ligado: Boolean = true,
    secundario: Boolean = false, largo: Boolean = false,
) {
    Button(
        acao, modifier.then(if (largo) Modifier.fillMaxWidth() else Modifier).heightIn(min = if (largo) 56.dp else 48.dp),
        enabled = ligado, contentPadding = PaddingValues(horizontal = 18.dp),
        colors = ButtonDefaults.buttonColors(
            containerColor = if (secundario) Color.White.copy(alpha = 0.12f) else MaterialTheme.colorScheme.primary,
            contentColor = if (secundario) Tinta else Escuro,
            disabledContainerColor = PainelAlto, disabledContentColor = Color(0xFF8B919D)),
    ) {
        if (simbolo != null) {
            Simbolo(simbolo)
            Spacer(Modifier.width(9.dp))
        }
        Text(texto, maxLines = 1, overflow = TextOverflow.Ellipsis, fontSize = if (largo) 17.sp else 15.sp)
    }
}

@Composable
fun Cabecalho(titulo: String, voltar: () -> Unit, tocarTitulo: (() -> Unit)? = null, acoes: @Composable RowScope.() -> Unit = {}) {
    Row(Modifier.fillMaxWidth().padding(start = 6.dp, end = 14.dp, top = 8.dp, bottom = 6.dp),
        Arrangement.spacedBy(4.dp), Alignment.CenterVertically) {
        BotaoSimbolo("arrow_back", "Voltar", voltar)
        Text(titulo, Modifier.weight(1f).then(if (tocarTitulo == null) Modifier else Modifier.clip(RoundedCornerShape(12.dp))
            .clickable(onClickLabel = "Mudar o nome ou apagar", onClick = tocarTitulo)).padding(vertical = 10.dp, horizontal = 4.dp),
            style = MaterialTheme.typography.titleLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
        acoes()
    }
}

/** A caixa do relógio em volta do mostrador. */
fun Modifier.caixa(): Modifier = aspectRatio(1f).shadow(24.dp, CircleShape)
    .background(Brush.linearGradient(0f to Color(0xFF5B5F68), 0.45f to Color(0xFF1B1D21), 1f to Color(0xFF3A3D44)), CircleShape)
    .padding(10.dp).background(Color(0xFF050506), CircleShape).padding(7.dp).clip(CircleShape).background(Color.Black)

@Composable
fun Relogio(imagem: ImageBitmap?, descricao: String, modifier: Modifier = Modifier, sobre: @Composable BoxScope.() -> Unit = {}) {
    Box(modifier.caixa(), Alignment.Center) {
        imagem?.let { Image(it, descricao, Modifier.fillMaxSize()) }
        sobre()
    }
}

/** Só o mostrador redondo, para listas. */
@Composable
fun Face(imagem: ImageBitmap?, modifier: Modifier = Modifier) {
    Box(modifier.aspectRatio(1f).clip(CircleShape).background(Color.Black)) {
        imagem?.let { Image(it, null, Modifier.fillMaxSize()) }
    }
}

/** A arte desfocada e escura atrás da tela, sumindo para baixo. */
@Composable
fun FundoArte(imagem: ImageBitmap?) {
    imagem ?: return
    // reduzir e ampliar dá o mesmo desfoque de um filtro na tela toda, sem o custo dele a cada quadro
    val borrada = remember(imagem) { imagem.asAndroidBitmap().scale(60, 60).scale(14, 14).asImageBitmap() }
    val escurece = ColorFilter.colorMatrix(ColorMatrix().apply { setToSaturation(1.2f); timesAssign(ColorMatrix().apply { setToScale(0.4f, 0.4f, 0.4f, 1f) }) })
    Box(Modifier.fillMaxSize()) {
        Image(borrada, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop, colorFilter = escurece,
            filterQuality = FilterQuality.High)
        Box(Modifier.fillMaxSize().background(Brush.verticalGradient(0.2f to Color.Transparent, 0.78f to Fundo)))
    }
}

@Composable
fun Dica(texto: String, modifier: Modifier = Modifier, simbolo: String = "info") {
    Row(modifier.fillMaxWidth().background(Color.White.copy(alpha = 0.08f), RoundedCornerShape(18.dp)).padding(14.dp, 12.dp),
        Arrangement.spacedBy(10.dp), Alignment.CenterVertically) {
        Simbolo(simbolo, cor = MaterialTheme.colorScheme.primary)
        Text(texto, style = MaterialTheme.typography.bodyMedium)
    }
}

@Composable
fun Ficha(texto: String, escolhida: Boolean, modifier: Modifier = Modifier, escolher: () -> Unit) {
    Box(modifier.heightIn(min = 44.dp).clip(CircleShape).background(if (escolhida) Tinta else PainelAlto)
        .clickable(onClick = escolher).semantics { selected = escolhida }.padding(horizontal = 16.dp), Alignment.Center) {
        Text(texto, color = if (escolhida) Escuro else Tinta, style = MaterialTheme.typography.titleSmall, fontSize = 15.sp)
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun <T> Opcoes(opcoes: List<Pair<T, String>>, escolhida: T?, escolher: (T) -> Unit) {
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        opcoes.forEach { (valor, nome) -> Ficha(nome, valor == escolhida) { escolher(valor) } }
    }
}

fun Modifier.marcada(sim: Boolean, cor: Color): Modifier = if (sim) border(4.dp, cor, CircleShape).padding(8.dp) else this

fun File.imagem(): ImageBitmap? = BitmapFactory.decodeFile(path)?.asImageBitmap()

fun cor(hex: String) = Color(android.graphics.Color.parseColor(hex))
