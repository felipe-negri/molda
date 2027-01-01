package dev.negri.mostrador.celular

import android.content.Context
import android.content.Intent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.net.toUri
import androidx.wear.remote.interactions.RemoteActivityHelper
import com.google.android.gms.wearable.Wearable
import dev.negri.mostrador.Registro
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.guava.await
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await

// na versão da loja, quem instala e atualiza os dois apps é a Play Store

/** O anúncio mais novo do app do relógio: quem não o tem está numa versão que vale atualizar. */
const val ANUNCIO_ATUAL = "mostrador_acordado"

const val SE_JA_ESTA_LA = ""

@Composable
fun cartaoNovidade(falhou: (String) -> Unit): (@Composable () -> Unit)? = null

/** Abre a página do Molda na Play Store dos relógios ligados a este celular. */
private suspend fun abrirLojaNoRelogio(contexto: Context) {
    check(temRelogioLigado(contexto)) { SEM_RELOGIO_LIGADO }
    val pagina = Intent(Intent.ACTION_VIEW, "market://details?id=${contexto.packageName}".toUri()).addCategory(Intent.CATEGORY_BROWSABLE)
    Wearable.getNodeClient(contexto).connectedNodes.await().forEach { RemoteActivityHelper(contexto).startRemoteActivity(pagina, it.id).await() }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FolhaRelogio(atualizar: Boolean = false, fechar: () -> Unit) {
    val contexto = LocalContext.current
    val escopo = rememberCoroutineScope()
    var abriu by remember { mutableStateOf(false) }
    var erro by remember { mutableStateOf<String?>(null) }

    ModalBottomSheet(onDismissRequest = fechar, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        Column(
            Modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal = 24.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(if (atualizar) "Molda no relógio" else "Instalar no relógio", style = MaterialTheme.typography.titleLarge)
            Text(if (abriu) "Olhe o relógio: a página do Molda abriu na Play Store dele. Toque em Instalar ou Atualizar."
                else "O Molda também precisa estar no relógio. Este botão abre a página dele na Play Store do relógio.")
            erro?.let {
                Text(it, color = MaterialTheme.colorScheme.error)
                Text("Você também pode abrir a Play Store no relógio e procurar por Molda.")
            }
            if (abriu) Button(fechar, Modifier.fillMaxWidth()) { Text("Fechar") }
            else Button({
                escopo.launch {
                    erro = null
                    try {
                        abrirLojaNoRelogio(contexto)
                        abriu = true
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        Registro.anotar("abrir a loja no relógio", e)
                        erro = if (e is IllegalStateException) e.message else "Não consegui abrir a Play Store no relógio."
                    }
                }
            }, Modifier.fillMaxWidth()) { Text("Abrir no relógio") }
        }
    }
}
