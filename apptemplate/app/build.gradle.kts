plugins { id("com.android.application") }

// Vorlage: verpackt eine einzelne HTML-Datei (assets/index.html) als eigene Android-App.
// Wird vom GitHub-Workflow "Web-App als APK bauen" benutzt. Name und ID kommen als Gradle-Properties.
android {
    namespace = "app.duo.webapp"
    compileSdk = 35
    defaultConfig {
        applicationId = (project.findProperty("appId") as String?) ?: "app.duo.webapp"
        minSdk = 26
        targetSdk = 35
        versionCode = (project.findProperty("versionCode") as String?)?.toInt() ?: 1
        versionName = "1.$versionCode"
        resValue("string", "app_name", (project.findProperty("appName") as String?) ?: "Web-App")
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}
