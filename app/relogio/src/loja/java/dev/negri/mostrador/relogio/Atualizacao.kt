package dev.negri.mostrador.relogio

import android.content.Context
import androidx.compose.runtime.Composable
import java.io.File

// quem atualiza a versão da loja é a própria loja; o que está aqui só existe na do GitHub

@Composable
fun VersaoNova() = Unit

fun versaoRecebida(contexto: Context) = File(contexto.cacheDir, "versao.apk")
fun atualizar(contexto: Context): Unit = error("Esta versão se atualiza pela Play Store.")
fun avisarCelular(contexto: Context, texto: String) = Unit
