package dev.negri.mostrador.relogio

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ResolveInfo
import android.graphics.Bitmap
import android.graphics.drawable.AdaptiveIconDrawable
import android.util.Base64
import androidx.core.graphics.drawable.toBitmap
import androidx.wear.watchface.complications.ComplicationDataSourceInfoRetriever
import androidx.wear.watchface.complications.data.ComplicationText
import androidx.wear.watchface.complications.data.ComplicationType
import androidx.wear.watchface.complications.data.GoalProgressComplicationData
import androidx.wear.watchface.complications.data.LongTextComplicationData
import androidx.wear.watchface.complications.data.RangedValueComplicationData
import androidx.wear.watchface.complications.data.ShortTextComplicationData
import dev.negri.mostrador.Registro
import java.io.ByteArrayOutputStream
import java.time.Instant
import java.util.zip.GZIPOutputStream
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONArray
import org.json.JSONObject

private const val ACAO = "android.support.wearable.complications.ACTION_COMPLICATION_UPDATE_REQUEST"
private const val META = "android.support.wearable.complications."
private const val CONFIGURACAO_OPCIONAL = "androidx.watchface.complications.datasource.DEFAULT_CONFIG_SUPPORTED"
const val LIMITE = 95_000  // uma mensagem da Data Layer leva até 100 KB
private const val ICONE = 48

/** Os que o mostrador sabe desenhar, na ordem de preferência de mostrador/indicadores.py. */
private val TIPOS = mapOf(
    "RANGED_VALUE" to ComplicationType.RANGED_VALUE,
    "GOAL_PROGRESS" to ComplicationType.GOAL_PROGRESS,
    "SHORT_TEXT" to ComplicationType.SHORT_TEXT,
    "MONOCHROMATIC_IMAGE" to ComplicationType.MONOCHROMATIC_IMAGE,
    "SMALL_IMAGE" to ComplicationType.SMALL_IMAGE,
    "LONG_TEXT" to ComplicationType.LONG_TEXT,
)

/** Tudo que os apps instalados oferecem de indicador: um JSON comprimido, com ícones se couberem na mensagem. */
suspend fun indicadores(contexto: Context): ByteArray {
    val achados = contexto.packageManager.queryIntentServices(Intent(ACAO), PackageManager.GET_META_DATA)
    val itens = ComplicationDataSourceInfoRetriever(contexto).use { exemplos ->
        achados.mapNotNull { ler(contexto, it, exemplos) }
    }
    val inteira = comprimir(itens)
    if (inteira.size <= LIMITE) return inteira
    return comprimir(itens.onEach { it.remove("icone") })
}

private fun comprimir(itens: List<JSONObject>) = ByteArrayOutputStream().also { saida ->
    GZIPOutputStream(saida).use { it.write(JSONArray(itens).toString().toByteArray()) }
}.toByteArray()

private suspend fun ler(contexto: Context, achado: ResolveInfo, exemplos: ComplicationDataSourceInfoRetriever): JSONObject? {
    val pacotes = contexto.packageManager
    val servico = achado.serviceInfo
    val meta = servico.metaData ?: return null
    val aceitos = meta.getString(META + "SUPPORTED_TYPES").orEmpty().split(",")
        .map { it.trim().uppercase().let { t -> if (t == "ICON") "MONOCHROMATIC_IMAGE" else t } }
    val tipos = TIPOS.keys.filter { it in aceitos }
    if (tipos.isEmpty()) return null
    val componente = ComponentName(servico.packageName, servico.name)
    return JSONObject()
        .put("app", componente.flattenToString())
        .put("nome", servico.loadLabel(pacotes).toString())
        .put("de", servico.applicationInfo.loadLabel(pacotes).toString())
        .put("tipos", JSONArray(tipos))
        // quem exige configuração pode ficar vazio, porque o mostrador não abre a tela dela
        .put("configurar", meta.containsKey(META + "PROVIDER_CONFIG_ACTION") && !meta.getBoolean(CONFIGURACAO_OPCIONAL))
        .putOpt("exemplo", exemplo(contexto, exemplos, componente, TIPOS.getValue(tipos[0])))
        .putOpt("icone", icone(contexto, achado))
}

/** O texto que o próprio app dá como amostra, ou nulo. */
private suspend fun exemplo(
    contexto: Context,
    exemplos: ComplicationDataSourceInfoRetriever,
    componente: ComponentName,
    tipo: ComplicationType,
): String? = try {
    val texto: ComplicationText? = when (val d = withTimeoutOrNull(2_000) {
        exemplos.retrievePreviewComplicationData(componente, tipo)
    }) {
        is ShortTextComplicationData -> d.text
        is RangedValueComplicationData -> d.text
        is GoalProgressComplicationData -> d.text
        is LongTextComplicationData -> d.text
        else -> null
    }
    texto?.getTextAt(contexto.resources, Instant.now())?.toString()?.takeIf { it.isNotBlank() }
} catch (e: CancellationException) {
    throw e
} catch (e: Exception) {
    Registro.anotar("sem exemplo de $componente", e)
    null
}

/** O desenho do indicador; o ícone colorido do app não serve, porque o mostrador o pinta de uma cor só. */
private fun icone(contexto: Context, achado: ResolveInfo): String? {
    if (achado.serviceInfo.icon == 0) return null
    val desenho = achado.serviceInfo.loadIcon(contexto.packageManager)
    if (desenho is AdaptiveIconDrawable) return null
    val png = ByteArrayOutputStream()
    desenho.toBitmap(ICONE, ICONE).compress(Bitmap.CompressFormat.PNG, 100, png)
    return Base64.encodeToString(png.toByteArray(), Base64.NO_WRAP)
}
