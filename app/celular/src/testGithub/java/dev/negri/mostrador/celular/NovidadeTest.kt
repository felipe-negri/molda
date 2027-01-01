package dev.negri.mostrador.celular

import org.junit.Assert.assertEquals
import org.junit.Test

class NovidadeTest {
    @Test fun versoesEmOrdem() {
        val certa = listOf("", "2.3", "2.3.1", "2.4", "2.10", "3.0")
        assertEquals(certa, certa.shuffled().sortedBy(::ordem))
        assertEquals(ordem("2.4"), ordem("2.4.0"))
    }
}
