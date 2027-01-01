package dev.negri.mostrador.celular

import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts.RequestPermission
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.flyfishxu.kadb.mdns.KadbMdnsAndroid
import com.flyfishxu.kadb.mdns.MdnsEndpoint
import dev.negri.mostrador.Registro
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.mapNotNull
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

// a partir do Android 17, falar com a rede local precisa de autorização
private const val REDE_LOCAL = "android.permission.ACCESS_LOCAL_NETWORK"

/** "192.168.0.10:37123" vira o par, ou nulo se não for um endereço. */
private fun endereco(texto: String): Pair<String, Int>? {
    val porta = texto.substringAfterLast(':', "").trim().toIntOrNull() ?: return null
    return texto.substringBeforeLast(':').trim() to porta
}

/** Põe ou atualiza o app do relógio: direto, se ele já sabe se atualizar; senão, pela depuração por Wi-Fi. */
@Composable
fun FolhaRelogio(atualizar: Boolean = false, fechar: () -> Unit) {
    val contexto = LocalContext.current
    var direto by remember { mutableStateOf(if (atualizar) null else false) }
    LaunchedEffect(Unit) { if (direto == null) direto = runCatching { relogio(contexto, ATUALIZA) }.getOrNull() != null }
    when (direto) {
        true -> FolhaDireta({ direto = false }, fechar)
        false -> FolhaDepuracao(atualizar, fechar)
        null -> Unit
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun FolhaDireta(porDepuracao: () -> Unit, fechar: () -> Unit) {
    val contexto = LocalContext.current
    val escopo = rememberCoroutineScope()
    var andamento by remember { mutableStateOf<String?>(null) }
    var erro by remember { mutableStateOf<String?>(null) }
    var pronto by remember { mutableStateOf<String?>(null) }

    fun atualizar() = escopo.launch {
        erro = null
        andamento = "Enviando para o relógio"
        try {
            pronto = atualizarRelogio(contexto) { andamento = "Instalando no relógio" }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Registro.anotar("atualizar o relógio", e)
            erro = e.message ?: e.javaClass.simpleName
        }
        andamento = null
    }

    ModalBottomSheet(onDismissRequest = fechar, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        Column(
            Modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal = 24.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text("Atualizar o relógio", style = MaterialTheme.typography.titleLarge)
            Text(pronto ?: "O celular manda a versão nova direto para o relógio. Deixe os dois por perto. " +
                "Se o relógio perguntar, confirme nele.")
            andamento?.let {
                Text(it)
                LinearProgressIndicator(Modifier.fillMaxWidth())
            }
            erro?.let { Text(it, color = MaterialTheme.colorScheme.error) }
            if (pronto != null) Button(fechar, Modifier.fillMaxWidth()) { Text("Fechar") }
            else {
                Button({ atualizar() }, Modifier.fillMaxWidth(), enabled = andamento == null) { Text("Atualizar") }
                if (erro != null) TextButton(porDepuracao) { Text("Instalar pela depuração por Wi-Fi") }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun FolhaDepuracao(atualizar: Boolean, fechar: () -> Unit) {
    val contexto = LocalContext.current
    val escopo = rememberCoroutineScope()
    val busca = remember { KadbMdnsAndroid(contexto) }
    val achados by busca.state.collectAsState()
    var codigo by remember { mutableStateOf("") }
    var manual by remember { mutableStateOf(false) }
    var parManual by remember { mutableStateOf("") }
    var conexaoManual by remember { mutableStateOf("") }
    var andamento by remember { mutableStateOf<String?>(null) }
    var erro by remember { mutableStateOf<String?>(null) }
    var pronto by remember { mutableStateOf(false) }
    var registro by remember { mutableStateOf(false) }
    var liberado by remember {
        mutableStateOf(Build.VERSION.SDK_INT < 37 ||
            contexto.checkSelfPermission(REDE_LOCAL) == PackageManager.PERMISSION_GRANTED)
    }
    val pedir = rememberLauncherForActivityResult(RequestPermission()) { liberado = it }

    LaunchedEffect(Unit) { if (!liberado) pedir.launch(REDE_LOCAL) }
    DisposableEffect(liberado) {
        if (liberado) busca.start()
        onDispose { busca.stop() }
    }

    var ligado by remember { mutableStateOf(true) }
    LaunchedEffect(pronto) { ligado = temRelogioLigado(contexto) }

    fun instalar() = escopo.launch {
        erro = null
        try {
            var par: MdnsEndpoint? = null
            if (codigo.isNotEmpty()) {
                andamento = "Pareando"
                Registro.anotar("pareando com o relógio")
                par = achados.pairDevices.firstOrNull()
                val (host, porta) = endereco(parManual) ?: par?.let { it.host to it.port }
                    ?: error("Não achei o relógio. Deixe aberta nele a tela com o código, ou digite o endereço.")
                try {
                    parear(contexto, host, porta, codigo)
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    Registro.anotar("pareamento", e)
                    error("o relógio não aceitou o pareamento. Abra de novo Parear novo dispositivo nele " +
                        "e digite o código novo.")
                }
                codigo = ""  // pareado: uma nova tentativa não precisa do código
            }
            andamento = "Procurando a conexão"
            Registro.anotar("procurando o relógio na rede")
            val (host, porta) = endereco(conexaoManual) ?: withTimeoutOrNull(15_000) {
                busca.state.mapNotNull { s ->
                    s.connectDevices.firstOrNull { par == null || it.host == par.host }
                }.first().let { it.host to it.port }
            } ?: error("Não achei a conexão do relógio. Digite o endereço que aparece em Depuração por Wi-Fi.")
            andamento = "Instalando no relógio, leva cerca de um minuto"
            Registro.anotar("instalando o app no relógio")
            instalarNoRelogio(contexto, host, porta)
            pronto = true
            Registro.anotar("app instalado no relógio")
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Registro.anotar("instalar no relógio", e)
            erro = "Não deu certo: ${e.message ?: e.javaClass.simpleName}"
        }
        andamento = null
    }

    if (registro) FolhaRegistro { registro = false }
    ModalBottomSheet(onDismissRequest = fechar, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        Column(
            Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).imePadding().navigationBarsPadding()
                .padding(horizontal = 24.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(if (pronto) "Instalado no relógio" else if (atualizar) "Atualizar o relógio" else "Instalar no relógio", style = MaterialTheme.typography.titleLarge)
            if (!ligado) Text(SEM_RELOGIO_LIGADO, color = MaterialTheme.colorScheme.error)
            if (pronto) {
                Text(if (ligado) "Pronto. Agora é só escolher uma imagem e tocar em Enviar. Pode desligar a depuração por Wi-Fi."
                    else "O app já está no relógio. Pode desligar a depuração por Wi-Fi.")
                Button(fechar, Modifier.fillMaxWidth()) { Text("Fechar") }
                return@Column
            }
            Text("No relógio, com o celular e ele na mesma rede Wi-Fi:", color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text("1. Configurações, Sobre o relógio, Informações de software: toque 5 vezes em Versão do software.\n" +
                "2. Volte para Configurações, Opções do desenvolvedor, e ligue Depuração por Wi-Fi.\n" +
                "3. Toque em Parear novo dispositivo e digite aqui o código de 6 números.")
            Text("Só é preciso uma vez: o Molda do relógio fica autorizado a se atualizar, e as próximas versões vão direto do celular.",
                color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(
                when {
                    !liberado -> "Sem autorização para usar a rede local."
                    achados.pairDevices.isNotEmpty() -> "Relógio encontrado em ${achados.pairDevices.first().host}"
                    else -> "Procurando o relógio na rede"
                },
                color = MaterialTheme.colorScheme.primary,
            )
            OutlinedTextField(
                codigo, { codigo = it.filter(Char::isDigit).take(6) }, Modifier.fillMaxWidth(),
                label = { Text("Código de pareamento") }, singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
            )
            TextButton({ manual = !manual }) { Text("Não encontrou? Digitar o endereço") }
            if (manual) {
                OutlinedTextField(parManual, { parManual = it }, Modifier.fillMaxWidth(), singleLine = true,
                    label = { Text("IP:porta da tela do código") })
                OutlinedTextField(conexaoManual, { conexaoManual = it }, Modifier.fillMaxWidth(), singleLine = true,
                    label = { Text("IP:porta de Depuração por Wi-Fi") })
            }
            andamento?.let {
                Text(it)
                LinearProgressIndicator(Modifier.fillMaxWidth())
            }
            erro?.let {
                Text(it, color = MaterialTheme.colorScheme.error)
                TextButton({ registro = true }) { Text("Ver o registro") }
            }
            Button({ instalar() }, Modifier.fillMaxWidth(), enabled = andamento == null) {
                Text(if (codigo.isEmpty()) "Já pareei antes, instalar" else "Parear e instalar")
            }
        }
    }
}
