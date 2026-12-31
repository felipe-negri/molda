package dev.negri.mostrador

import android.app.ActivityManager
import android.app.ApplicationExitInfo
import android.content.Context
import android.os.Build
import android.util.Log
import java.io.File
import java.io.IOException
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Um arquivo de texto que só cresce até [limite]: aí vira o "antes" e começa outro. Repetições viram uma linha só. */
internal class Diario(private val arquivo: File, private val limite: Long) {
    private val antes = File(arquivo.path + ".antes")

    private var ultimo = ""
    private var repetidas = 0

    @Synchronized fun escrever(hora: String, texto: String) {
        if (texto == ultimo) {
            repetidas++
            return
        }
        if (arquivo.length() > limite) arquivo.renameTo(antes)
        arquivo.appendText(repeticoes() + "$hora $texto\n")
        ultimo = texto
        repetidas = 0
    }

    private fun repeticoes() = if (repetidas > 0) "   (repetiu +$repetidas)\n" else ""

    @Synchronized fun ler() = listOf(antes, arquivo).filter { it.exists() }.joinToString("") { it.readText() } + repeticoes()
}

/** O que o app fez e o que deu errado, para diagnosticar depois. Fica no aparelho; só sai se o usuário compartilhar. */
object Registro {
    private lateinit var diario: Diario

    fun abrir(contexto: Context) {
        diario = Diario(File(contexto.filesDir, "registro.txt"), 200_000)
        val versao = contexto.packageManager.getPackageInfo(contexto.packageName, 0).versionName
        anotar("== Molda $versao aberto. ${Build.MANUFACTURER} ${Build.MODEL}, Android ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})")
        contexto.getSystemService(ActivityManager::class.java).getHistoricalProcessExitReasons(null, 0, 1)
            .firstOrNull()?.let { fim -> porQueFechou(fim.reason)?.let { anotar("da última vez, $it. ${fim.description.orEmpty()}".trimEnd()) } }
        val padrao = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { linha, erro ->
            anotar("o app parou de funcionar (${linha.name})", erro)
            padrao?.uncaughtException(linha, erro)
        }
    }

    fun anotar(texto: String, erro: Throwable? = null) {
        // a mensagem primeiro, para ler; depois por onde o erro passou no código
        val tudo = if (erro == null) texto else "ERRO $texto: ${erro.message ?: "sem mensagem"} [${erro.javaClass.simpleName}]" +
            erro.stackTraceToString().removePrefix(erro.toString()).trimEnd()
        Log.println(if (erro == null) Log.INFO else Log.ERROR, "Mostrador", tudo)
        try {
            diario.escrever(SimpleDateFormat("dd/MM HH:mm:ss.SSS", Locale.ROOT).format(Date()), tudo)
        } catch (e: IOException) {
            Log.w("Mostrador", "sem espaço para o registro", e)  // o registro nunca derruba o app
        }
    }

    fun ler() = diario.ler()

    /** Nulo se fechou do jeito normal (o usuário fechou, o app foi atualizado). */
    private fun porQueFechou(motivo: Int) = when (motivo) {
        ApplicationExitInfo.REASON_CRASH, ApplicationExitInfo.REASON_CRASH_NATIVE -> "o app parou de funcionar"
        ApplicationExitInfo.REASON_ANR -> "o app travou e foi fechado"
        ApplicationExitInfo.REASON_LOW_MEMORY -> "o sistema fechou o app por falta de memória"
        ApplicationExitInfo.REASON_SIGNALED -> "o sistema fechou o app"
        else -> null
    }
}
