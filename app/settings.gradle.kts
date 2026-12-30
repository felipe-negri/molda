pluginManagement { repositories { google(); mavenCentral(); gradlePluginPortal() } }
dependencyResolutionManagement {
    repositories {
        google()
        mavenCentral()
        // só duas dependências vêm daqui: do validador de envio do Google e do Kadb
        maven { url = uri("https://jitpack.io"); content { includeGroup("com.github.xgouchet"); includeGroup("com.github.Flyfish233") } }
    }
}
rootProject.name = "mostrador-app"
include(":celular", ":relogio")
