plugins {
    id("org.jetbrains.kotlin.jvm")
    id("org.jetbrains.kotlin.plugin.serialization")
}

java {
    sourceCompatibility = JavaVersion.VERSION_17
    targetCompatibility = JavaVersion.VERSION_17
}

kotlin {
    compilerOptions {
        jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17)
    }
}

// 獨立 `cli` sourceSet：確保開發者終端機工具 NaviCli 與桌面端 sqlite-jdbc 絕不進入 Android `:app` 依賴圖
val cli by sourceSets.creating {
    kotlin.srcDir("src/cli/kotlin")
    compileClasspath += sourceSets.main.get().output + configurations.compileClasspath.get()
    runtimeClasspath += output + compileClasspath + sourceSets.main.get().runtimeClasspath
}

val cliRuntimeOnly by configurations.getting {
    extendsFrom(configurations.runtimeOnly.get())
}

dependencies {
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-core:1.8.1")
    implementation("org.jetbrains.kotlinx:kotlinx-serialization-json:1.7.1")
    implementation("com.squareup.okhttp3:okhttp:4.12.0")

    // 僅供 JVM 編譯期、單元測試與獨立 CLI 使用；Android 端由 AndroidSQLiteDatabase 實作，絕不打包桌面 .dll/.dylib
    compileOnly("org.xerial:sqlite-jdbc:3.46.1.0")
    cliRuntimeOnly("org.xerial:sqlite-jdbc:3.46.1.0")

    testImplementation("org.xerial:sqlite-jdbc:3.46.1.0")
    testImplementation(kotlin("test"))
    testImplementation("org.junit.jupiter:junit-jupiter:5.10.3")
    testImplementation("org.jetbrains.kotlinx:kotlinx-coroutines-test:1.8.1")
}

tasks.register<JavaExec>("run") {
    group = "application"
    description = "執行開發者終端機查詞驗證工具 (NaviCli)"
    classpath = cli.runtimeClasspath
    mainClass.set("org.noadiah.navi.open.core.cli.NaviCliKt")
}

tasks.test {
    useJUnitPlatform()
}
