package dev.negri.mostrador.celular

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts.CreateDocument
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.FileProvider
import dev.negri.mostrador.Registro
import java.io.File
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** O registro do relógio e o do celular. A tela mostra só o que aconteceu; o arquivo leva também o ponto do código. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FolhaRegistro(fechar: () -> Unit) {
    val contexto = LocalContext.current
    val rolagem = rememberLazyListState()
    var relogio by remember { mutableStateOf<String?>(null) }
    var texto by remember { mutableStateOf("") }
    var aviso by remember { mutableStateOf<String?>(null) }
    val escopo = rememberCoroutineScope()
    val exportar = rememberLauncherForActivityResult(CreateDocument("text/plain")) { uri: Uri? ->
        if (uri != null) escopo.launch {
            aviso = runCatching {
                withContext(Dispatchers.IO) { contexto.contentResolver.openOutputStream(uri)!!.use { it.write(texto.toByteArray()) } }
                "Arquivo salvo."
            }.getOrElse { "Não consegui salvar: ${it.message}" }
        }
    }

    LaunchedEffect(relogio) {
        val celular = withContext(Dispatchers.IO) { Registro.ler() }
        texto = "===== RELÓGIO =====\n${relogio ?: "buscando"}\n\n===== CELULAR =====\n$celular"
    }
    LaunchedEffect(Unit) { relogio = registroDoRelogio(contexto).trimEnd() }
    val linhas = remember(texto) { texto.trimEnd().lines().filterNot { CODIGO.containsMatchIn(it) } }
    LaunchedEffect(linhas) { rolagem.scrollToItem(linhas.lastIndex) }  // o mais novo fica no fim

    ModalBottomSheet(onDismissRequest = fechar, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        Column(Modifier.fillMaxWidth().fillMaxHeight(0.92f).navigationBarsPadding().padding(horizontal = 24.dp, vertical = 8.dp),
            Arrangement.spacedBy(12.dp)) {
            Text("Registro", style = MaterialTheme.typography.titleLarge)
            Text("O que o Molda fez e o que deu errado, no celular e no relógio. Não tem imagens nem senhas. " +
                "Tem o modelo dos aparelhos e pode ter o endereço deles na sua rede. Só sai daqui se você exportar ou compartilhar.",
                color = Suave, style = MaterialTheme.typography.bodyMedium)
            LazyColumn(Modifier.fillMaxWidth().weight(1f).background(Fundo, RoundedCornerShape(14.dp)).padding(12.dp), rolagem) {
                items(linhas) { Text(it, color = if (ERRO.containsMatchIn(it)) MaterialTheme.colorScheme.error else Color.Unspecified, fontFamily = FontFamily.Monospace, fontSize = 11.sp, lineHeight = 15.sp) }
            }
            aviso?.let { Text(it) }
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Botao("Exportar", { exportar.launch(nomeDoArquivo()) }, Modifier.weight(1f), ligado = relogio != null)
                Botao("Compartilhar", { compartilhar(contexto, texto) }, Modifier.weight(1f), ligado = relogio != null, secundario = true)
            }
        }
    }
}

private val CODIGO = Regex("^\\s+(at |\\.\\.\\. \\d+ more)")  // por onde o erro passou no código
private val ERRO = Regex("^(\\d\\d/\\d\\d [\\d:.]+ ERRO|Caused by:)")

private fun nomeDoArquivo() = "molda-registro-${LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyy-MM-dd-HHmm"))}.txt"

private fun compartilhar(contexto: Context, texto: String) {
    val arquivo = File(contexto.cacheDir, "registro/${nomeDoArquivo()}").apply { parentFile!!.run { deleteRecursively(); mkdirs() }; writeText(texto) }
    val uri = FileProvider.getUriForFile(contexto, "${contexto.packageName}.arquivos", arquivo)
    contexto.startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/plain")
        .putExtra(Intent.EXTRA_STREAM, uri).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION), null))
}
