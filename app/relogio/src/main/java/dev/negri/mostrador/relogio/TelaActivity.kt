package dev.negri.mostrador.relogio

import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.wear.compose.material3.Button
import androidx.wear.compose.material3.ButtonDefaults
import androidx.wear.compose.material3.MaterialTheme
import androidx.wear.compose.material3.Text
import dev.negri.mostrador.Registro
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

class TelaActivity : ComponentActivity() {
    override fun onCreate(estado: Bundle?) {
        super.onCreate(estado)
        // só no build de teste: instala um APK posto por adb na pasta do app
        val teste = intent.getStringExtra("arquivo")
            ?.takeIf { applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE != 0 }
        setContent { MaterialTheme { Tela(teste, intent.getStringExtra("token").orEmpty()) } }
    }
}

@androidx.compose.runtime.Composable
private fun Tela(teste: String?, token: String) {
    val contexto = LocalContext.current
    val escopo = rememberCoroutineScope()
    var aviso by remember { mutableStateOf("Monte um mostrador no celular e toque em Enviar.") }
    var nova by remember { mutableStateOf(false) }
    LifecycleResumeEffect(Unit) {
        nova = versaoRecebida(contexto).exists()
        onPauseOrDispose { }
    }
    var permitido by remember {
        mutableStateOf(contexto.checkSelfPermission(PERMISSAO_ATIVAR) == PackageManager.PERMISSION_GRANTED)
    }
    val pedir = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { sim ->
        permitido = sim
        escopo.launch { aviso = runCatching { ativar(contexto) }.onFailure { Registro.anotar("ativar", it) }.getOrElse { "Falhou: ${it.message}" } }
    }

    androidx.compose.runtime.LaunchedEffect(Unit) {
        aviso = runCatching {
            if (teste == "listar") File(contexto.getExternalFilesDir(null), "lista.gz").run { writeBytes(indicadores(contexto)); path }
            else if (teste != null) instalar(contexto, File(contexto.getExternalFilesDir(null), teste), token)
            else situacao(contexto).let {
                when {
                    !it.suportado -> "Este relógio não aceita mostradores enviados (precisa do Wear OS 6)."
                    it.ativo == true -> "Seu mostrador está em uso."
                    it.instalado -> "Mostrador instalado. Segure a tela do relógio e escolha Molda."
                    else -> aviso
                }
            }
        }.onFailure { Registro.anotar("ver a situação", it) }.getOrElse { "Falhou: ${it.message}" }
        Registro.anotar(aviso)
    }

    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 24.dp, vertical = 36.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp, Alignment.CenterVertically),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text("Molda", color = Color(0xFFFFA45C), style = MaterialTheme.typography.titleMedium)
        Text(aviso, textAlign = TextAlign.Center, style = MaterialTheme.typography.bodySmall)
        if (versaoFalhou.value) {
            Text("A atualização não deu certo. Mande de novo pelo celular.", textAlign = TextAlign.Center)
        } else if (nova) {
            Text("Chegou uma versão nova do Molda.", textAlign = TextAlign.Center)
            Button(
                onClick = {
                    escopo.launch(Dispatchers.IO) {
                        runCatching { atualizar(contexto) }.onFailure { Registro.anotar("atualizar o app", it) }
                            .onFailure { aviso = "Falhou: ${it.message}" }
                    }
                },
                colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFFFA45C), contentColor = Color(0xFF0B0C10)),
            ) { Text("Atualizar") }
        }
        if (!permitido) {
            Button(
                onClick = { pedir.launch(PERMISSAO_ATIVAR) },
                colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFFFA45C), contentColor = Color(0xFF0B0C10)),
            ) { Text("Deixar o app trocar o mostrador") }
        }
    }
}
