plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
}

val buildNumber = (project.findProperty("versionCode") as String?)?.toInt() ?: 1
val repo = (project.findProperty("githubRepo") as String?) ?: ""

// Packt den eigenen Quellcode beim Bauen als Asset in die App, damit Claude und Gemini ihn kennen.
abstract class BundleSourceTask : DefaultTask() {
    @get:Internal abstract val rootDirProp: DirectoryProperty
    @get:OutputDirectory abstract val outDir: DirectoryProperty

    @TaskAction
    fun run() {
        val root = rootDirProp.get().asFile
        val exts = setOf("kt", "kts", "xml", "yml", "properties", "md")
        val files = root.walkTopDown()
            .filter { f ->
                val rel = f.relativeTo(root).invariantSeparatorsPath
                f.isFile && f.extension in exts && !rel.contains("/build/") && !rel.startsWith("build/") && !rel.contains("/.gradle/") &&
                    (rel.startsWith("app/src/") || rel.endsWith(".kts") || rel == "gradle.properties" || rel == "README.md" || rel.startsWith(".github/workflows/"))
            }
            .sortedBy { it.relativeTo(root).invariantSeparatorsPath }
        val out = outDir.get().asFile.apply { mkdirs() }.resolve("duo-source.txt")
        out.writeText(files.joinToString("\n\n") { "===== ${it.relativeTo(root).invariantSeparatorsPath} =====\n" + it.readText() })
    }
}

val bundleSource = tasks.register<BundleSourceTask>("bundleSource") {
    rootDirProp.set(rootProject.layout.projectDirectory)
    outputs.upToDateWhen { false }
}

androidComponents {
    onVariants { variant ->
        variant.sources.assets?.addGeneratedSourceDirectory(bundleSource, BundleSourceTask::outDir)
    }
}

android {
    namespace = "app.duo"
    compileSdk = 35
    defaultConfig {
        applicationId = "app.duo"
        minSdk = 26
        targetSdk = 35
        versionCode = buildNumber
        versionName = "1.$buildNumber"
        buildConfigField("String", "GITHUB_REPO", "\"$repo\"")
    }
    signingConfigs {
        // Fester Schlüssel: damit lassen sich neue APKs über alte installieren (Update).
        create("duo") {
            storeFile = file("duo-release.jks")
            storePassword = "duo-release"
            keyAlias = "duo"
            keyPassword = "duo-release"
        }
    }
    buildTypes {
        release {
            signingConfig = signingConfigs.getByName("duo")
            isMinifyEnabled = false
        }
        debug { signingConfig = signingConfigs.getByName("duo") }
    }
    buildFeatures { compose = true; buildConfig = true }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions { jvmTarget = "17" }
}

dependencies {
    implementation("androidx.core:core-ktx:1.15.0")
    implementation("androidx.activity:activity-compose:1.9.3")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.8.7")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.8.7")
    implementation(platform("androidx.compose:compose-bom:2024.10.01"))
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.ui:ui-tooling-preview")
    implementation("androidx.compose.material3:material3")
    implementation("com.google.mlkit:face-detection:16.1.7")
    debugImplementation("androidx.compose.ui:ui-tooling")
}
