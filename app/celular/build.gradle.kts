import java.util.Properties
import java.util.zip.ZipFile

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.plugin.compose")
    id("com.chaquo.python")
}

android {
    namespace = "dev.negri.mostrador.celular"
    compileSdk { version = release(37) { minorApiLevel = 1 } }
    defaultConfig {
        // igual ao do relógio: a Data Layer só conversa entre apps de mesmo nome e assinatura
        applicationId = "dev.negri.mostrador"
        minSdk = 31
        targetSdk = 37
        versionCode = 13
        versionName = "2.11"
        // -PsoArm deixa o APK de entrega com metade do tamanho; x86_64 é só para o emulador
        ndk { abiFilters += if (project.hasProperty("soArm")) listOf("arm64-v8a") else listOf("arm64-v8a", "x86_64") }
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
            versionCode = 500_000 + defaultConfig.versionCode!!  // maior que o do GitHub, para a loja atualizar quem veio de lá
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
    packaging {
        resources.excludes += "META-INF/versions/9/OSGI-INF/MANIFEST.MF"
        // tabelas de idioma do ICU, que vem com o validador: ele só confere XML, não ordena nem traduz texto
        listOf("translit", "curr", "brkitr", "coll/zh*", "coll/ja*", "coll/ko*", "coll/invuca.icu", "unames.icu").forEach {
            resources.excludes += "com/ibm/icu/impl/data/icudt46b/$it" + if ('.' in it || '*' in it) "" else "/**"
        }
        resources.merges += "META-INF/LICENSE.md"  // Bouncy Castle, que o Kadb traz
    }
}

chaquopy {
    defaultConfig {
        version = "3.13"
        pip { install("numpy"); install("pillow") }
        extractPackages("mostrador")  // a fonte dos dígitos precisa existir como arquivo
    }
}

dependencies {
    implementation(platform("androidx.compose:compose-bom:2026.12.00"))
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-core")
    implementation("androidx.activity:activity-compose:1.13.0")
    implementation("androidx.core:core-ktx:1.19.1")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.11.0")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-play-services:1.11.0")
    implementation("com.google.android.gms:play-services-mlkit-subject-segmentation:16.0.0-beta1")
    implementation("com.google.android.gms:play-services-wearable:20.0.1")
    implementation("com.android.tools.build:apksig:9.2.1")
    "githubImplementation"("com.flyfishxu:kadb:2.2.0")       // ADB por Wi-Fi: instala o app no relógio
    "githubImplementation"("com.flyfishxu:kadb-mdns:2.1.4")  // acha o relógio na rede
    implementation("com.google.android.wearable.watchface.validator:validator-push-android:1.0.0-alpha09")
    "lojaImplementation"("androidx.wear:wear-remote-interactions:1.2.0")  // abre a Play Store no relógio
    "lojaImplementation"("org.jetbrains.kotlinx:kotlinx-coroutines-guava:1.11.0")
    testImplementation("junit:junit:4.13.2")
}

// o Guava que o validador traz já tem essa classe
configurations.configureEach { exclude(group = "com.google.guava", module = "listenablefuture") }

// na versão do GitHub, o app do relógio viaja dentro do app do celular, que o instala
val levarRelogio = tasks.register<Copy>("levarRelogio") {
    dependsOn(":relogio:assembleGithubRelease")
    from(project(":relogio").layout.buildDirectory.file("outputs/apk/github/release/relogio-github-release.apk"))
    into("src/github/assets")
    rename { "relogio.apk" }
    doLast {
        // sem este anúncio o celular nunca acha o relógio, e quem enxuga os recursos já o jogou fora uma vez (2.2 a 2.5)
        val recursos = ZipFile(outputs.files.asFileTree.first { it.name == "relogio.apk" })
            .use { it.getInputStream(it.getEntry("resources.arsc")).readBytes().toString(Charsets.ISO_8859_1) }
        listOf("android_wear_capabilities", "mostrador_relogio", "mostrador_indicadores", "mostrador_registro", "mostrador_acordado", "mostrador_atualiza", "mostrador_chave").forEach {
            check(it in recursos) { "O app do relógio saiu sem $it" }
        }
    }
}
tasks.matching { it.name.matches(Regex("preGithub(Debug|Release)Build")) }.configureEach { dependsOn(levarRelogio) }

// o NumPy traz os próprios testes e as ferramentas de Fortran, que o app nunca usa
tasks.matching { it.name.matches(Regex("install.*PythonRequirements")) }.configureEach {
    doLast {
        delete(outputs.files.asFileTree.matching { include("**/numpy/**/tests/**", "**/numpy/f2py/**", "**/numpy/**/*.pyi") })
    }
}
