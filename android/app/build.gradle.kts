plugins { id("com.android.application") version "9.5.3" }

val arte = providers.gradleProperty("arte").get()

android {
    namespace = "dev.negri.mostrador"
    compileSdk { version = release(37) { minorApiLevel = 1 } }
    defaultConfig {
        // v2: identidade nova para o relógio esquecer os apps presos nos arcos da primeira versão
        // -Pmodelo: o APK que o app do celular usa de molde e envia ao relógio (Watch Face Push exige este nome)
        applicationId = if (providers.gradleProperty("modelo").isPresent) "dev.negri.mostrador.watchfacepush.foto"
            else "dev.negri.mostrador.v2.${arte.replace("-", "")}"
        minSdk = 36
        targetSdk = 37
        versionCode = 1
        versionName = "1"
    }
    buildTypes {
        // minify tira o código gerado; sem shrink de recursos porque o XML referencia por nome
        getByName("debug") { isMinifyEnabled = true; isShrinkResources = false }
    }
}
