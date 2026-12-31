package dev.negri.mostrador.relogio

import android.app.Application
import dev.negri.mostrador.Registro

class Aplicativo : Application() {
    override fun onCreate() {
        super.onCreate()
        Registro.abrir(this)
    }
}
