import java.util.Properties

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.plugin.compose")
}

android {
    namespace = "dev.negri.mostrador.relogio"
    compileSdk { version = release(37) { minorApiLevel = 1 } }
    defaultConfig {
        applicationId = "dev.negri.mostrador"
        minSdk = 36  // Watch Face Push
        targetSdk = 37
        versionCode = 13
        versionName = "2.11"
    }
    signingConfigs {
        // a chave de publicação fica fora do repositório: moldaChave, no gradle.properties do usuário, aponta para os dados dela
        providers.gradleProperty("moldaChave").orNull?.let { caminho ->
            val dados = Properties().apply { file(caminho).inputStream().use(::load) }
            create("loja") {
                storeFile = file(dados.getProperty("arquivo"))
                storePassword = dados.getProperty("senha")
                keyAlias = "molda"
                keyPassword = dados.getProperty("senha")
            }
        }
    }
    // github: se atualiza sozinho e instala o app do relógio; loja: deixa isso com a Play Store, que proíbe as duas coisas
    flavorDimensions += "canal"
    productFlavors {
        create("github") {
            isDefault = true
            signingConfig = signingConfigs["debug"]  // os dois apps precisam da mesma chave, e esta toda máquina já tem
        }
        create("loja") {
            versionCode = 1_000_000 + defaultConfig.versionCode!!  // na loja, o do relógio não pode repetir o do celular
            signingConfig = signingConfigs.findByName("loja")
        }
    }
    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "regras.pro")
        }
    }
    buildFeatures { compose = true }
    sourceSets["main"].kotlin.directories.add("../comum")  // o registro é igual nos dois apps
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}

dependencies {
    implementation(platform("androidx.compose:compose-bom:2026.12.00"))
    implementation("androidx.wear.compose:compose-material3:1.7.2")
    implementation("androidx.wear.compose:compose-foundation:1.7.2")
    implementation("androidx.activity:activity-compose:1.13.0")
    implementation("androidx.wear.watchfacepush:watchfacepush:1.0.0")
    implementation("androidx.wear.watchface:watchface-complications:1.3.0")  // o exemplo de cada indicador
    implementation("com.google.android.gms:play-services-wearable:20.0.1")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.11.0")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-play-services:1.11.0")
}
