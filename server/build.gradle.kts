plugins {
    alias(libs.plugins.kotlin.jvm)
    alias(libs.plugins.kotlin.serialization)
    alias(libs.plugins.ktor)
    application
}

group = "app.kres"
version = "0.1.0"

kotlin { jvmToolchain(17) }

application {
    mainClass.set("app.kres.server.ApplicationKt")
    // Türkçe günlük satırları Windows konsolunda da doğru görünsün.
    applicationDefaultJvmArgs = listOf("-Dfile.encoding=UTF-8", "-Dstdout.encoding=UTF-8", "-Dstderr.encoding=UTF-8")
}

ktor {
    fatJar { archiveFileName.set("kres-server.jar") }
}

dependencies {
    implementation(projects.shared)

    implementation(libs.ktor.server.core)
    implementation(libs.ktor.server.netty)
    implementation(libs.ktor.server.content.negotiation)
    implementation(libs.ktor.server.auth)
    implementation(libs.ktor.server.auth.jwt)
    implementation(libs.ktor.server.status.pages)
    implementation(libs.ktor.server.cors)
    implementation(libs.ktor.server.call.logging)
    implementation(libs.ktor.server.default.headers)
    implementation(libs.ktor.server.partial.content)
    implementation(libs.ktor.server.auto.head.response)
    implementation(libs.ktor.serialization.kotlinx.json)

    implementation(libs.exposed.core)
    implementation(libs.exposed.jdbc)
    implementation(libs.exposed.kotlin.datetime)
    implementation(libs.flyway.core)
    implementation(libs.flyway.postgresql)
    implementation(libs.hikari)
    implementation(libs.postgresql)
    // Yalnızca DATABASE_MODE=embedded (yerel geliştirme) iken kullanılır; canlıda dış PostgreSQL'e bağlanılır.
    implementation(libs.embedded.postgres)
    implementation(enforcedPlatform("io.zonky.test.postgres:embedded-postgres-binaries-bom:16.9.0"))

    implementation(libs.bcrypt)
    implementation(libs.aws.s3)
    implementation(libs.logback)

    testImplementation(libs.ktor.server.test.host)
    testImplementation(libs.ktor.client.content.negotiation)
    testImplementation(libs.kotlin.test.junit)
}

tasks.test {
    // Testler kendi geçici gömülü PostgreSQL'lerini açar.
    maxParallelForks = 1
}

/** OpenAPI şemasını web istemcisinin tip üretimi için dosyaya yazar. */
tasks.register<JavaExec>("exportOpenApi") {
    group = "kres"
    description = "OpenAPI şemasını api/openapi.json dosyasına yazar (web ve mobil istemciler buradan tip üretir)"
    classpath = sourceSets["main"].runtimeClasspath
    mainClass.set("app.kres.server.openapi.OpenApiKt")
    args(rootProject.file("api/openapi.json").absolutePath)
}

/** Platform Yönetimi'ne hesap açar (canlıda ilk yönetici için). Bkz. tools/CreatePlatformUser.kt */
tasks.register<JavaExec>("createPlatformUser") {
    group = "kres"
    description = "Platform Yönetimi hesabı açar: --args=\"e-posta 'Ad Soyad' ADMIN\""
    classpath = sourceSets["main"].runtimeClasspath
    mainClass.set("app.kres.server.tools.CreatePlatformUserKt")
}
