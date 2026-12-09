import java.util.Properties

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

val ksFile = rootProject.file("keystore.properties")
val ks = Properties().apply {
    if (ksFile.exists()) ksFile.inputStream().use { load(it) }
}

android {
    namespace = "pt.graveto.calc"
    compileSdk = 36

    defaultConfig {
        applicationId = "pt.graveto.calc"
        minSdk = 24
        targetSdk = 36
        versionCode = 100
        versionName = "0.9.0-beta.1"
    }

    signingConfigs {
        // Chave de UPLOAD da Play Store (fora do git): upload-keystore.properties na raiz.
        val upFile = rootProject.file("upload-keystore.properties")
        if (upFile.exists()) {
            val up = Properties().apply { upFile.inputStream().use { load(it) } }
            create("release") {
                storeFile = rootProject.file(up.getProperty("storeFile"))
                storePassword = up.getProperty("storePassword")
                keyAlias = up.getProperty("keyAlias")
                keyPassword = up.getProperty("keyPassword")
            }
        }
        // Chave debug FIXA do Calc (Paulo, 9 Dez 2026: "mesma chave debug sempre").
        // debug.keystore e keystore.properties ficam FORA do git: copias na pasta
        // Ficam fora do git (cofre privado do autor). Se faltarem, o build FALHA.
        named("debug") {
            storeFile = rootProject.file(ks.getProperty("storeFile", "debug.keystore"))
            storePassword = ks.getProperty("storePassword", "android")
            keyAlias = ks.getProperty("keyAlias", "androiddebugkey")
            keyPassword = ks.getProperty("keyPassword", "android")
        }
    }

    buildTypes {
        debug {
            applicationIdSuffix = ".debug"
        }
        release {
            if (rootProject.file("upload-keystore.properties").exists()) signingConfig = signingConfigs.getByName("release")
            isMinifyEnabled = false
        }
    }

    testOptions { unitTests.isIncludeAndroidResources = true }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions { jvmTarget = "17" }

    buildFeatures { buildConfig = true }   // BuildConfig.VERSION_NAME (rodapé do menu lateral)
}

dependencies {
    implementation("androidx.recyclerview:recyclerview:1.3.2")
    implementation("com.google.android.material:material:1.12.0")
    testImplementation("junit:junit:4.13.2")
    testImplementation("org.robolectric:robolectric:4.11.1")
}

// Chave debug fixa (Paulo, 9 Dez 2026): falhar cedo e com mensagem clara se faltar.
tasks.register("checkDebugKeystore") {
    doLast {
        if (!rootProject.file("debug.keystore").exists()) {
            throw GradleException(
                "debug.keystore missing in the project root / em falta na raiz do projecto. " +
                "The Calc debug key is fixed / a chave debug do Calc e fixa: copy / copiar " +
                "debug.keystore + keystore.properties into the project root / para a raiz " +
                "(see / ver CONTRIBUTING.md) before building / antes de compilar."
            )
        }
    }
}
tasks.named("preBuild") { dependsOn("checkDebugKeystore") }
