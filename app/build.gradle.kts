plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
}

android {
    namespace = "io.github.randomfox.bible"
    compileSdk = 36

    defaultConfig {
        applicationId = "io.github.randomfox.bible"
        minSdk = 26
        targetSdk = 36
        versionCode = 16
        versionName = "0.10.0"
        // Where the app looks for its own updates (Updater.kt). To test updating, build with
        // -PupdateBase=http://127.0.0.1:8765/ and serve app.json and the APK there (adb reverse tcp:8765 tcp:8765).
        val updateBase = (project.findProperty("updateBase") as String?) ?: "https://github.com/randomfox/bible-reader/releases/"
        buildConfigField("String", "UPDATE_BASE", "\"$updateBase\"")
        manifestPlaceholders["cleartext"] = updateBase.startsWith("http://").toString()
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"))
            signingConfig = signingConfigs.getByName("debug")
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions { jvmTarget = "17" }
    buildFeatures { compose = true; buildConfig = true }
}

// The bundled Claude Translation pack (core.db) is the latest release of the Claude Translation repository, fetched by
// scripts/fetch_ct.sh. It runs on every build and downloads only when a newer release is out.
val bibleDb = tasks.register<Exec>("bibleDb") {
    outputs.file(file("src/main/assets/core.db"))
    outputs.file(file("src/main/assets/core.version"))
    outputs.upToDateWhen { false }
    workingDir = rootProject.projectDir
    commandLine("bash", "scripts/fetch_ct.sh")
}
tasks.named("preBuild") { dependsOn(bibleDb) }

dependencies {
    val bom = platform("androidx.compose:compose-bom:2024.12.01")
    implementation(bom)
    implementation("androidx.core:core-ktx:1.15.0")
    implementation("androidx.activity:activity-compose:1.9.3")
    implementation("androidx.lifecycle:lifecycle-runtime-ktx:2.8.7")
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.foundation:foundation")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-core")
    debugImplementation("androidx.compose.ui:ui-tooling")
}
