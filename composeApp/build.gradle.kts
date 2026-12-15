import org.jetbrains.compose.desktop.application.dsl.TargetFormat
import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    alias(libs.plugins.kotlin.multiplatform)
    alias(libs.plugins.kotlin.serialization)
    alias(libs.plugins.compose.compiler)
    alias(libs.plugins.compose.multiplatform)
    alias(libs.plugins.android.application)
}

/*
 * ---- Derleme ortamı ----
 * Uygulamanın hangi sunucuya bağlanacağı ve hangi markayla açılacağı derleme sırasında belirlenir;
 * kodda adres yazılmaz. Değerler gradle.properties dosyasından ya da komut satırından gelir:
 *
 *   .\gradlew.bat :composeApp:run                                                   (yerel sunucu)
 *   .\gradlew.bat :composeApp:assembleRelease -Pkres.apiBaseUrl=https://api.ornek.com
 *
 * Bu değerlerden build/generated altında `BuildEnvironment.kt` üretilir (bkz. generateBuildEnvironment).
 */
val apiBaseUrl: String = providers.gradleProperty("kres.apiBaseUrl").getOrElse("http://localhost:8080").trimEnd('/')

/** Boş ise ortak uygulama: kullanıcı hangi kurumdansa onun markası. Dolu ise kuruma özel (white label) derleme. */
val brandOrganizationId: String = providers.gradleProperty("kres.brandOrganizationId").getOrElse("")
val appDisplayName: String = providers.gradleProperty("kres.appName").getOrElse("Kreş")

val generateBuildEnvironment by tasks.registering {
    val outputDir = layout.buildDirectory.dir("generated/buildEnvironment/kotlin")
    inputs.property("apiBaseUrl", apiBaseUrl)
    inputs.property("brandOrganizationId", brandOrganizationId)
    inputs.property("appDisplayName", appDisplayName)
    outputs.dir(outputDir)
    doLast {
        val file = outputDir.get().file("app/kres/app/config/BuildEnvironment.kt").asFile
        file.parentFile.mkdirs()
        file.writeText(
            """
            |// Bu dosya composeApp/build.gradle.kts tarafından üretilir. Elle düzenleme.
            |package app.kres.app.config
            |
            |internal object BuildEnvironment {
            |    const val API_BASE_URL: String = "$apiBaseUrl"
            |    const val BRAND_ORGANIZATION_ID: String = "$brandOrganizationId"
            |    const val APP_DISPLAY_NAME: String = "$appDisplayName"
            |}
            |""".trimMargin(),
        )
    }
}

/*
 * Canlı derleme koruması: dağıtılacak bir paket (Android release, masaüstü kurulum paketi,
 * iOS release framework) yalnızca https adresine bağlanabilir. Yerel adresle canlı paket üretilemez.
 */
gradle.taskGraph.whenReady {
    val releaseTasks = allTasks.filter { task ->
        task.project == project && (
            task.name.contains("Release") ||
                task.name.startsWith("packageDistribution") ||
                task.name.matches(Regex("package(Msi|Exe|Dmg|Pkg|Deb|Rpm)"))
            )
    }
    if (releaseTasks.isNotEmpty()) {
        check(apiBaseUrl.startsWith("https://")) {
            "Canlı paket için -Pkres.apiBaseUrl=https://... verilmeli (şu an: $apiBaseUrl). " +
                "Görev: ${releaseTasks.first().path}"
        }
    }
}

kotlin {
    jvmToolchain(17)

    androidTarget {
        compilerOptions { jvmTarget.set(JvmTarget.JVM_17) }
    }

    jvm("desktop")

    // iOS hedefleri Windows'ta derlenmez (kotlin.native.ignoreDisabledTargets=true); Mac'te Xcode bu framework'ü kullanır.
    listOf(iosX64(), iosArm64(), iosSimulatorArm64()).forEach { target ->
        target.binaries.framework {
            baseName = "ComposeApp"
            isStatic = true
        }
    }

    sourceSets {
        val desktopMain by getting

        commonMain {
            kotlin.srcDir(generateBuildEnvironment)
            dependencies {
                implementation(projects.shared)

                implementation(compose.runtime)
                implementation(compose.foundation)
                implementation(compose.material3)
                implementation(compose.ui)
                implementation(compose.components.resources)
                implementation(libs.compose.material.icons.core)
                // Sistem geri hareketi (Android geri, iOS kenardan kaydırma, masaüstü Esc) için ortak BackHandler.
                implementation(libs.compose.ui.backhandler)

                implementation(libs.androidx.lifecycle.viewmodel.compose)
                implementation(libs.androidx.lifecycle.runtime.compose)
                implementation(libs.androidx.navigation.compose)

                implementation(libs.kotlinx.coroutines.core)
                implementation(libs.ktor.client.core)
                implementation(libs.coil.compose)
                implementation(libs.coil.network.ktor3)
            }
        }
        commonTest.dependencies {
            implementation(libs.kotlin.test)
            implementation(libs.kotlinx.coroutines.test)
            implementation(libs.ktor.client.mock)
        }
        androidMain.dependencies {
            implementation(libs.androidx.activity.compose)
            implementation(libs.ktor.client.okhttp)
            implementation(libs.androidx.media3.exoplayer)
            implementation(libs.androidx.media3.ui)
        }
        desktopMain.dependencies {
            implementation(compose.desktop.currentOs)
            implementation(libs.kotlinx.coroutines.swing)
            implementation(libs.ktor.client.java)
            // Uygulama içi video oynatıcı (JavaFX Media). Sınıflandırıcı derleyen makinenin işletim sistemine göre seçilir.
            listOf(libs.javafx.base, libs.javafx.graphics, libs.javafx.media, libs.javafx.swing).forEach { lib ->
                val dependency = lib.get()
                implementation("${dependency.module}:${dependency.version}:${javaFxClassifier()}")
            }
        }
        // Compose arayüz testleri (runComposeUiTest): masaüstü JVM'de, ekran açmadan Skia ile çizilir.
        val desktopTest by getting {
            dependencies {
                @OptIn(org.jetbrains.compose.ExperimentalComposeLibrary::class)
                implementation(compose.uiTest)
                implementation(compose.desktop.currentOs)
            }
        }
        iosMain.dependencies {
            implementation(libs.ktor.client.darwin)
        }
    }
}

android {
    namespace = "app.kres.app"
    compileSdk = 35

    defaultConfig {
        applicationId = "app.kres.app"
        minSdk = 26
        targetSdk = 35
        versionCode = 1
        versionName = "0.1.0"
    }
    buildTypes {
        debug {
            // Yerel sunucu http:// ile çalışır; düz HTTP yalnızca debug derlemede açıktır.
            manifestPlaceholders["usesCleartextTraffic"] = "true"
        }
        release {
            manifestPlaceholders["usesCleartextTraffic"] = "false"
            isMinifyEnabled = false
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}

// Yazı tipleri (Baloo 2, Nunito) composeResources/font altında; Res sınıfı bu pakette üretilir.
compose.resources {
    packageOfResClass = "app.kres.app.resources"
    publicResClass = false
}

compose.desktop {
    application {
        mainClass = "app.kres.app.MainKt"
        jvmArgs += listOf("-Dfile.encoding=UTF-8")
        nativeDistributions {
            targetFormats(TargetFormat.Msi, TargetFormat.Dmg, TargetFormat.Deb)
            packageName = "Kres"
            packageVersion = "1.0.0"
            modules("java.net.http", "jdk.unsupported", "java.naming")
        }
    }
}

/** JavaFX yerel kütüphanelerinin hangi işletim sistemi için indirileceği. */
fun javaFxClassifier(): String {
    val os = System.getProperty("os.name").lowercase()
    val arm = System.getProperty("os.arch").lowercase().let { it == "aarch64" || it == "arm64" }
    return when {
        os.contains("win") -> "win"
        os.contains("mac") -> if (arm) "mac-aarch64" else "mac"
        else -> if (arm) "linux-aarch64" else "linux"
    }
}

// Ekran görüntüsü turu (bkz. desktopTest › ScreenshotTour): yalnızca -Pkres.screenshots.dir verilince çalışır.
tasks.withType<Test>().configureEach {
    listOf("kres.screenshots.dir", "kres.screenshots.devices", "kres.screenshots.theme", "kres.apiBaseUrl").forEach { key ->
        providers.gradleProperty(key).orNull?.let { value ->
            systemProperty(key, if (key.endsWith(".dir")) rootProject.file(value).absolutePath else value)
        }
    }
}
