package dev.negri.mostrador.celular

import dev.negri.mostrador.Diario
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class DiarioTest {
    @Test fun guardaSoOMaisNovo() {
        val pasta = File.createTempFile("diario", "").apply { delete(); mkdirs() }
        val diario = Diario(File(pasta, "registro.txt"), 1000)
        repeat(1000) { diario.escrever("h", "linha $it") }
        val linhas = diario.ler().trimEnd().lines()
        assertEquals("h linha 999", linhas.last())
        assertEquals((1000 - linhas.size..999).map { "h linha $it" }, linhas)  // em ordem e sem buraco
        assertTrue(diario.ler().length in 1000..2100)
        pasta.deleteRecursively()
        pasta.mkdirs()
        listOf("a", "b", "b", "b", "c", "c").forEach { diario.escrever("h", it) }
        assertEquals("h a\nh b\n   (repetiu +2)\nh c\n   (repetiu +1)\n", diario.ler())
        pasta.deleteRecursively()
    }
}
