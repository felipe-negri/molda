package dev.negri.mostrador.celular

import android.net.Uri
import android.view.WindowManager
import androidx.activity.compose.BackHandler
import androidx.activity.compose.LocalActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts.CreateDocument
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import dev.negri.mostrador.Registro
import java.io.File
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

/** Monta, assina, confere e manda. Se o relógio não estiver à mão, dá para salvar o arquivo. */
@Composable
fun TelaEnvio(pedido: Colecao, voltar: () -> Unit, concluir: () -> Unit) {
    val contexto = LocalContext.current
    val escopo = rememberCoroutineScope()
    val lista = remember { pedido.artes.map { Arte(File(contexto.filesDir, "artes/$it")) } }
    val imagem = remember { lista[0].previa.imagem() }
    var passo by remember { mutableStateOf(Passo.MONTAR) }
    var pacote by remember { mutableStateOf<Pacote?>(null) }
    var erro by remember { mutableStateOf<String?>(null) }
    var final by remember { mutableStateOf<String?>(null) }
    var salvo by remember { mutableStateOf<String?>(null) }
    var tentativa by remember { mutableIntStateOf(0) }
    var registro by remember { mutableStateOf(false) }

    LaunchedEffect(tentativa) {
        erro = null
        Registro.anotar("envio de ${lista.size} arte(s), trocam ${quando(pedido.troca)}")
        val avisar = { p: Passo -> passo = p; Registro.anotar(p.texto) }
        try {
            val p = pacote ?: construir(contexto, lista, pedido.troca, avisar).also { pacote = it }
            final = enviar(contexto, p, avisar)
            lembrarEnvio(contexto, pedido)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Registro.anotar("envio", e)
            erro = e.message ?: e.toString()
        }
    }
    val janela = LocalActivity.current?.window
    DisposableEffect(final, erro) {  // a tela apagada derruba o envio
        if (final == null && erro == null) janela?.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        onDispose { janela?.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON) }
    }
    val salvar = rememberLauncherForActivityResult(CreateDocument("application/vnd.android.package-archive")) { uri: Uri? ->
        val p = pacote
        if (uri != null && p != null) escopo.launch {
            salvo = runCatching {
                contexto.contentResolver.openOutputStream(uri)!!.use { s -> p.apk.inputStream().use { it.copyTo(s) } }
                "Arquivo salvo."
            }.getOrElse { "Não consegui salvar: ${it.message}" }
        }
    }
    BackHandler { if (final != null) concluir() else voltar() }

    if (registro) FolhaRegistro { registro = false }
    FundoArte(imagem)
    Column(Modifier.fillMaxSize().safeDrawingPadding().verticalScroll(rememberScrollState()).padding(24.dp),
        Arrangement.Center, Alignment.CenterHorizontally) {
        Relogio(imagem, "Prévia do mostrador", Modifier.fillMaxWidth(0.68f))
        Spacer(Modifier.size(26.dp))
        Text(when {
            final != null -> "Está no relógio"
            erro != null -> "Não deu certo"
            else -> "Enviando para o relógio"
        }, Modifier.semantics { liveRegion = LiveRegionMode.Polite }, style = MaterialTheme.typography.headlineSmall)
        Spacer(Modifier.size(8.dp))
        if (final != null) {
            Text(if (final!!.startsWith("Instalado.")) final!! else if (pedido.artes.size > 1)
                "${pedido.artes.size} artes. A próxima aparece ${quando(pedido.troca)}." else "É só levantar o pulso.",
                color = Suave, textAlign = TextAlign.Center)
        } else {
            Spacer(Modifier.size(10.dp))
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Passo.entries.forEach { p ->
                    val atual = p == passo
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        Box(Modifier.size(24.dp), Alignment.Center) {
                            when {
                                p < passo -> Simbolo("check", cor = MaterialTheme.colorScheme.primary, descricao = "Feito")
                                atual && erro != null -> Simbolo("warning", cor = MaterialTheme.colorScheme.error, descricao = "Falhou")
                                atual -> CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.5.dp)
                            }
                        }
                        Text(p.texto, color = if (p <= passo) Tinta else Suave)
                    }
                }
            }
        }
        erro?.let {
            Spacer(Modifier.size(16.dp))
            Text(it, color = MaterialTheme.colorScheme.error, textAlign = TextAlign.Center)
        }
        salvo?.let { Text(it, Modifier.padding(top = 8.dp)) }
        Spacer(Modifier.size(26.dp))
        when {
            final != null -> Botao("Concluir", concluir, largo = true)
            erro != null -> {
                Botao("Tentar de novo", { tentativa++ }, simbolo = "refresh", largo = true)
                if (pacote != null) TextButton({ salvar.launch("mostrador.apk") }) { Text("Salvar o arquivo do mostrador") }
                TextButton({ registro = true }) { Text("Ver o registro") }
                TextButton(voltar) { Text("Voltar") }
            }
            else -> TextButton(voltar) { Text("Cancelar") }
        }
    }
}
