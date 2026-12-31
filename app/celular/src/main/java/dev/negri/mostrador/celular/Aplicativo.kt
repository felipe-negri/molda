package dev.negri.mostrador.celular

import com.chaquo.python.android.PyApplication
import dev.negri.mostrador.Registro

class Aplicativo : PyApplication() {
    override fun onCreate() {
        Registro.abrir(this)  // antes do Python, para pegar uma falha dele
        super.onCreate()
    }
}
