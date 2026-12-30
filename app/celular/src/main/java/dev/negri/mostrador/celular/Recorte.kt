package dev.negri.mostrador.celular

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import com.google.android.gms.common.moduleinstall.ModuleInstall
import com.google.android.gms.common.moduleinstall.ModuleInstallRequest
import com.google.mlkit.common.MlKitException
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.segmentation.subject.SubjectSegmentation
import com.google.mlkit.vision.segmentation.subject.SubjectSegmentationResult
import com.google.mlkit.vision.segmentation.subject.SubjectSegmenterOptions
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext

/** Recorte do assunto no próprio aparelho (ML Kit). Grava a máscara e diz se achou alguma coisa. */
suspend fun recortar(contexto: Context, foto: Bitmap, destino: File): Boolean {
    val recortador = SubjectSegmentation.getClient(
        SubjectSegmenterOptions.Builder().enableForegroundConfidenceMask().build()
    )
    try {
        ModuleInstall.getClient(contexto)
            .installModules(ModuleInstallRequest.newBuilder().addApi(recortador).build()).await()
        var tentativas = 0
        var resultado: SubjectSegmentationResult? = null
        while (resultado == null) {
            try {
                resultado = recortador.process(InputImage.fromBitmap(foto, 0)).await()
            } catch (e: MlKitException) {
                // o modelo é baixado pelo Google Play na primeira vez
                if (e.errorCode != MlKitException.UNAVAILABLE) throw e
                check(++tentativas <= 10) { "o Google Play ainda está baixando o recurso de recorte" }
                delay(3000)
            }
        }
        val confianca = resultado.foregroundConfidenceMask ?: return false
        return withContext(Dispatchers.Default) {
            var dentro = 0
            val pontos = IntArray(foto.width * foto.height) { i ->
                val v = (confianca.get(i) * 255).toInt().coerceIn(0, 255)
                if (v > 127) dentro++
                Color.rgb(v, v, v)
            }
            // quase nada ou quase tudo: não há assunto separado do fundo
            if (dentro < pontos.size / 100 || dentro > pontos.size * 9L / 10) return@withContext false
            val mascara = Bitmap.createBitmap(pontos, foto.width, foto.height, Bitmap.Config.ARGB_8888)
            destino.outputStream().use { mascara.compress(Bitmap.CompressFormat.PNG, 100, it) }
            true
        }
    } finally {
        recortador.close()
    }
}
