plugins {
  alias(libs.plugins.android.application)
  alias(libs.plugins.kotlin.android)
  alias(libs.plugins.kotlin.compose)
}

android {
  namespace = "com.avijeet.healthtracker.quest"
  compileSdk = 36

  defaultConfig {
    applicationId = "com.avijeet.healthtracker.quest"
    // Horizon OS is Android 14 (API 34).
    minSdk = 34
    //noinspection OldTargetApi,ExpiredTargetSdkVersion
    targetSdk = 34
    versionCode = 1
    versionName = "0.1.0"
  }

  packaging { resources.excludes.add("META-INF/LICENSE") }

  // The 3D trainer model (trainer.glb, from Mixamo) is licensed for use inside the app only, so it
  // lives outside this public repo and is added to the APK's assets at build time. Build it with
  // tools/build_trainer_glb.py. Override the folder with -PtrainerAssetsDir=<path>. If the folder
  // or file is missing, the app builds and runs without the trainer.
  val trainerAssetsDir =
      (findProperty("trainerAssetsDir") as String?) ?: rootProject.file("../quest-assets").path
  sourceSets.getByName("main").assets.srcDir(trainerAssetsDir)
  // The coach's recorded voice (voice/*.wav, made by tools/generate_voice.py) lives there too.
  // Stored uncompressed so it can be played straight from the APK.
  androidResources { noCompress += "wav" }

  buildTypes {
    release {
      isMinifyEnabled = false
      proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
    }
  }
  buildFeatures {
    buildConfig = true
    compose = true
  }
  compileOptions {
    sourceCompatibility = JavaVersion.VERSION_17
    targetCompatibility = JavaVersion.VERSION_17
  }
  kotlin { compilerOptions { jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17) } }
}

dependencies {
  // Meta Spatial SDK, licensed under the Meta Platforms Technologies SDK License Agreement:
  // https://developers.meta.com/vr/licenses/oculussdk/
  implementation(libs.meta.spatial.sdk.base)
  implementation(libs.meta.spatial.sdk.toolkit)
  implementation(libs.meta.spatial.sdk.vr)
  implementation(libs.meta.spatial.sdk.isdk)
  implementation(libs.meta.spatial.sdk.compose)
  debugImplementation(libs.meta.spatial.sdk.castinputforward)

  implementation(libs.androidx.core.ktx)
  implementation(libs.androidx.activity.compose)
  implementation(libs.androidx.lifecycle.runtime.ktx)
  implementation(platform(libs.androidx.compose.bom))
  implementation(libs.androidx.compose.ui)
  implementation(libs.androidx.compose.ui.graphics)
  implementation(libs.androidx.compose.material3)

  testImplementation(libs.junit)
}

// Lets CoachLinesTest.exportSentences write the coach's sentences for tools/generate_voice.py.
tasks.withType<Test>().configureEach {
  (findProperty("coachLinesOut") as String?)?.let { systemProperty("coachLinesOut", it) }
}
