package dev.negri.mostrador.celular

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier

class MainActivity : ComponentActivity() {
    override fun onCreate(estado: Bundle?) {
        super.onCreate(estado)
        val barras = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT)
        enableEdgeToEdge(barras, barras)
        carregarSimbolos(this)
        darNomes(this)
        DoRelogio.lembrar(this)
        setContent { App() }
    }
}

private sealed interface Tela {
    data object Inicio : Tela
    class Editor(val arte: Arte, val aviso: String?, val nova: Boolean) : Tela
    class Montar(val colecao: Colecao?) : Tela
    class Envio(val pedido: Colecao, val depois: Tela) : Tela
}

@Composable
private fun App() {
    var tela by remember { mutableStateOf<Tela>(Tela.Inicio) }
    var daArte by remember { mutableStateOf(Destaque) }
    val comCor = tela is Tela.Editor || (tela as? Tela.Envio)?.depois is Tela.Editor
    TemaMostrador(if (comCor) daArte else Destaque) {
        Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
            when (val t = tela) {
                Tela.Inicio -> TelaInicio(
                    abrir = { arte, aviso, nova -> daArte = Destaque; tela = Tela.Editor(arte, aviso, nova) },
                    montar = { tela = Tela.Montar(it) },
                    enviar = { tela = Tela.Envio(it, t) },
                )
                is Tela.Editor -> TelaEditor(t.arte, t.aviso, t.nova, corDaArte = { daArte = it },
                    enviar = { tela = Tela.Envio(it, Tela.Editor(t.arte, null, false)) }, voltar = { tela = Tela.Inicio })
                is Tela.Montar -> TelaColecao(t.colecao, enviar = { tela = Tela.Envio(it, Tela.Montar(it)) },
                    voltar = { tela = Tela.Inicio })
                is Tela.Envio -> TelaEnvio(t.pedido, voltar = { tela = t.depois }, concluir = { tela = Tela.Inicio })
            }
        }
    }
}
