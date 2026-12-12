import org.jetbrains.kotlin.gradle.dsl.JvmTarget
import java.util.Properties
import java.util.zip.ZipInputStream

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.ksp)
}

// Firebase is enabled only when app/google-services.json is present
// (download it from the Firebase console, see README).
if (file("google-services.json").exists()) {
    apply(plugin = "com.google.gms.google-services")
}

val localProps = Properties().apply {
    val f = rootProject.file("local.properties")
    if (f.exists()) f.inputStream().use { load(it) }
}

android {
    namespace = "it.uniroma1.edgelens"
    compileSdk = 36

    defaultConfig {
        applicationId = "it.uniroma1.edgelens"
        minSdk = 26
        targetSdk = 36
        versionCode = 1
        versionName = "1.0"
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
        buildConfigField("String", "DEFAULT_EDGE_URL",
            "\"${localProps.getProperty("edgelens.edgeUrl", "http://10.0.2.2:5000/")}\"")
        buildConfigField("String", "DEFAULT_CLOUD_URL",
            "\"${localProps.getProperty("edgelens.cloudUrl", "http://10.0.2.2:8080/")}\"")
    }

    buildTypes {
        release {
            isMinifyEnabled = false
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    buildFeatures {
        compose = true
        buildConfig = true
    }
    // .tflite models must not be compressed to be memory-mapped by LiteRT
    androidResources { noCompress += "tflite" }
    testOptions { unitTests.isReturnDefaultValues = true }
}

kotlin { compilerOptions { jvmTarget.set(JvmTarget.JVM_17) } }

ksp { arg("room.schemaLocation", "$projectDir/schemas") }

// ---------------------------------------------------------------------------
// Downloads the MobileNet v1 (quantized) model + labels into assets at build time
// ---------------------------------------------------------------------------
val modelUrl = "https://storage.googleapis.com/download.tensorflow.org/models/tflite/mobilenet_v1_1.0_224_quant_and_labels.zip"
val assetsDir = layout.projectDirectory.dir("src/main/assets").asFile
val downloadModel by tasks.registering {
    description = "Download MobileNet .tflite model for on-device inference (LiteRT)"
    val target = File(assetsDir, "mobilenet_v1_1.0_224_quant.tflite")
    outputs.file(target)
    doLast {
        if (target.exists()) return@doLast
        assetsDir.mkdirs()
        try {
            ZipInputStream(uri(modelUrl).toURL().openStream()).use { zip ->
                var entry = zip.nextEntry
                while (entry != null) {
                    if (!entry.isDirectory) File(assetsDir, File(entry.name).name).outputStream().use { zip.copyTo(it) }
                    entry = zip.nextEntry
                }
            }
            logger.lifecycle("Model downloaded into $assetsDir")
        } catch (e: Exception) {
            logger.warn("Model download failed (${e.message}): on-device NN classification disabled")
        }
    }
}
tasks.named("preBuild") { dependsOn(downloadModel) }

dependencies {
    // Core + lifecycle + Compose
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.activity.compose)
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.ui)
    implementation(libs.androidx.ui.graphics)
    implementation(libs.androidx.ui.tooling.preview)
    implementation(libs.androidx.material3)
    implementation(libs.androidx.material.icons.extended)
    implementation(libs.androidx.navigation.compose)
    debugImplementation(libs.androidx.ui.tooling)

    // Storage: Room (local DB) + DataStore (settings)
    implementation(libs.androidx.room.runtime)
    implementation(libs.androidx.room.ktx)
    ksp(libs.androidx.room.compiler)
    implementation(libs.androidx.datastore.preferences)

    // Background sync
    implementation(libs.androidx.work.runtime.ktx)

    // CameraX
    implementation(libs.androidx.camera.core)
    implementation(libs.androidx.camera.camera2)
    implementation(libs.androidx.camera.lifecycle)
    implementation(libs.androidx.camera.view)
    implementation(libs.androidx.exifinterface)
    // ListenableFuture returned by ProcessCameraProvider.getInstance()
    implementation(libs.guava)

    // On-device processing: ML Kit, LiteRT (NN), OpenCV
    implementation(libs.mlkit.objectdetection)
    implementation(libs.mlkit.image.labeling)
    implementation(libs.litert)
    implementation(libs.opencv)

    // GPS
    implementation(libs.play.services.location)

    // Cloud: Firebase Auth / Firestore / Storage
    implementation(platform(libs.firebase.bom))
    implementation(libs.firebase.auth)
    implementation(libs.firebase.firestore)
    implementation(libs.firebase.storage)

    // REST
    implementation(libs.retrofit)
    implementation(libs.retrofit.gson)
    implementation(libs.okhttp.logging)
    implementation(libs.kotlinx.coroutines.play.services)

    // Tests
    testImplementation(libs.junit)
    testImplementation(libs.kotlinx.coroutines.test)
    androidTestImplementation(libs.androidx.junit)
}
