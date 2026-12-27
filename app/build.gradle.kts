import java.util.Properties

plugins {
  alias(libs.plugins.android.application)
  alias(libs.plugins.kotlin.compose)
  alias(libs.plugins.kotlin.serialization)
}

// The number of the build on GitHub, so that a newer one always installs over an older one
val build = providers.environmentVariable("GITHUB_RUN_NUMBER").orNull?.toIntOrNull() ?: 1

val signing = rootProject.file("keystore.properties").takeIf { it.exists() }?.let { file ->
  Properties().apply { file.inputStream().use(::load) }
}

android {
  namespace = "com.mira.player"
  compileSdk = 37
  // The one that GitHub's computers come with
  ndkVersion = "27.3.13750724"

  defaultConfig {
    applicationId = "com.mira.player"
    minSdk = 26
    targetSdk = 36
    versionCode = build
    versionName = "1.0.$build"
    // For finding subtitles at OpenSubtitles.com. Without one, the app asks for the user's own
    val subtitleKey = providers.environmentVariable("OPENSUBTITLES_KEY").orNull.orEmpty().filter { it.isLetterOrDigit() }
    buildConfigField("String", "SUBTITLE_KEY", "\"$subtitleKey\"")
    externalNativeBuild.cmake.abiFilters("arm64-v8a", "x86_64")
  }

  externalNativeBuild.cmake {
    path = file("src/main/cpp/CMakeLists.txt")
    version = "3.22.1+"
  }

  splits {
    abi {
      isEnable = true
      reset()
      include("arm64-v8a", "x86_64")
      isUniversalApk = false
    }
  }

  signingConfigs {
    if (signing != null) {
      create("release") {
        storeFile = rootProject.file(signing.getProperty("storeFile"))
        storePassword = signing.getProperty("storePassword")
        keyAlias = signing.getProperty("keyAlias")
        keyPassword = signing.getProperty("keyPassword")
      }
    }
  }

  buildTypes {
    release {
      isMinifyEnabled = true
      isShrinkResources = true
      proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
      signingConfig = signingConfigs.findByName("release")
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

  testOptions.unitTests.isReturnDefaultValues = true

  packaging {
    // Compressed in the APK, which makes the download much smaller
    jniLibs.useLegacyPackaging = true
    // Is built along with whisper.cpp, for another kind of model that nothing here uses
    jniLibs.excludes += "**/libparakeet.so"
    resources.excludes += "/META-INF/{AL2.0,LGPL2.1}"
    // Comes with the encryption for PCs, and is for things that aren't used
    resources.excludes += listOf("/META-INF/versions/9/OSGI-INF/MANIFEST.MF", "/org/bouncycastle/pqc/**", "/org/bouncycastle/x509/**")
  }
}

dependencies {
  implementation(platform(libs.compose.bom))
  implementation(libs.activity.compose)
  implementation(libs.appcompat)
  implementation(libs.compose.ui)
  implementation(libs.compose.material3)
  implementation(libs.serialization.json)
  implementation(libs.mpv)
  implementation(libs.media3.transformer)
  implementation(libs.media3.effect)
  implementation(libs.smbj)
  testImplementation(libs.junit)
  testImplementation(libs.zxing)
}
