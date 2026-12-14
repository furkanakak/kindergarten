plugins {
    alias(libs.plugins.kotlin.multiplatform)
    alias(libs.plugins.kotlin.serialization)
    alias(libs.plugins.android.library) apply false
}

/**
 * Sunucu imajı (server/Dockerfile) Android SDK ve Xcode olmadan derlenir: `-Pkres.jvmOnly=true` verilince
 * yalnızca sunucunun kullandığı JVM hedefi kurulur. Uygulama derlemeleri bu ayarı vermez.
 */
val jvmOnly = providers.gradleProperty("kres.jvmOnly").map(String::toBoolean).getOrElse(false)
if (!jvmOnly) apply(plugin = "com.android.library")

kotlin {
    jvmToolchain(17)

    jvm()
    if (!jvmOnly) {
        androidTarget()
        iosX64()
        iosArm64()
        iosSimulatorArm64()
    }

    sourceSets {
        commonMain.dependencies {
            api(libs.kotlinx.serialization.json)
            api(libs.kotlinx.datetime)
        }
        commonTest.dependencies {
            implementation(libs.kotlin.test)
        }
    }
}

if (!jvmOnly) extensions.configure<com.android.build.api.dsl.LibraryExtension> {
    namespace = "app.kres.shared"
    compileSdk = 35
    defaultConfig { minSdk = 26 }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}
