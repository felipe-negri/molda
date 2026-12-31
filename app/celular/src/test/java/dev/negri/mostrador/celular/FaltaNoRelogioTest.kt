package dev.negri.mostrador.celular

import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class FaltaNoRelogioTest {
    @Test fun `so avisa quando ha o que fazer`() {
        assertNull(faltaNoRelogio(achou = true, atual = true, ligado = true))
        assertNull(faltaNoRelogio(achou = false, atual = false, ligado = false))
        assertTrue("atualizado" in faltaNoRelogio(achou = true, atual = false, ligado = true)!!)
        assertTrue("instale de novo" in faltaNoRelogio(achou = false, atual = false, ligado = true)!!)
    }
}
