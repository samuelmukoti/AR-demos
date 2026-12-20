import org.jetbrains.kotlin.gradle.dsl.JvmTarget
plugins { alias(libs.plugins.kotlin.jvm); application }
java { sourceCompatibility = JavaVersion.VERSION_17; targetCompatibility = JavaVersion.VERSION_17 }
kotlin { compilerOptions { jvmTarget.set(JvmTarget.JVM_17) } }
application { mainClass.set("probe.relay.MainKt") }
dependencies {
    implementation(project(":engine"))
    implementation(libs.ktor.server.core); implementation(libs.ktor.server.cio); implementation(libs.ktor.server.websockets)
    testImplementation(libs.ktor.server.test.host); testImplementation(libs.ktor.client.websockets); testImplementation(libs.junit)
    testImplementation(libs.kotlinx.coroutines.test)
}
