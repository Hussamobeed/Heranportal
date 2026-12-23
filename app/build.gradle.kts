plugins {
  alias(libs.plugins.android.application)
  alias(libs.plugins.google.devtools.ksp)
}

android {
  namespace = "com.saba.portal"
  compileSdk { version = release(36) { minorApiLevel = 1 } }

  defaultConfig {
    applicationId = "com.saba.portal"
    minSdk = 26
    targetSdk = 36
    versionCode = (project.findProperty("appVersionCode") as String?)?.toIntOrNull() ?: 1
    versionName = (project.findProperty("appVersionName") as String?)?.takeIf { it.isNotBlank() } ?: "1.0.0"
    testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
  }

  val releaseStoreFile = project.findProperty("android.injected.signing.store.file") as String?
  signingConfigs {
    if (!releaseStoreFile.isNullOrBlank()) {
      create("release") {
        storeFile = file(releaseStoreFile)
        storePassword = project.findProperty("android.injected.signing.store.password") as String? ?: ""
        keyAlias = project.findProperty("android.injected.signing.key.alias") as String? ?: ""
        keyPassword = project.findProperty("android.injected.signing.key.password") as String? ?: ""
      }
    }
  }

  buildTypes {
    release {
      isCrunchPngs = true
      isMinifyEnabled = false
      isShrinkResources = false
      proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
      if (!releaseStoreFile.isNullOrBlank()) {
        signingConfig = signingConfigs.getByName("release")
      }
    }
    debug {
      applicationIdSuffix = ".debug"
    }
  }

  compileOptions {
    sourceCompatibility = JavaVersion.VERSION_11
    targetCompatibility = JavaVersion.VERSION_11
  }
  testOptions {
    unitTests {
      isIncludeAndroidResources = true
      all {
        it.systemProperty("robolectric.dependency.repo.id", "maven-central-gcs")
        it.systemProperty(
          "robolectric.dependency.repo.url",
          "https://maven-central.storage-download.googleapis.com/maven2"
        )
        it.testLogging {
          events("failed")
          exceptionFormat = org.gradle.api.tasks.testing.logging.TestExceptionFormat.FULL
          showCauses = true
          showStackTraces = true
        }
      }
    }
  }
  buildFeatures {
    buildConfig = true
    viewBinding = true
  }
  packaging {
    resources.excludes.add("META-INF/DEPENDENCIES")
    resources.excludes.add("META-INF/INDEX.LIST")
    resources.excludes.add("META-INF/LICENSE")
    resources.excludes.add("META-INF/LICENSE.txt")
    resources.excludes.add("META-INF/NOTICE")
    resources.excludes.add("META-INF/NOTICE.txt")
  }
}

dependencies {
  implementation(libs.androidx.core.ktx)
  implementation(libs.androidx.appcompat)
  implementation(libs.androidx.activity.ktx)
  implementation(libs.androidx.lifecycle.runtime.ktx)
  implementation(libs.androidx.lifecycle.viewmodel.ktx)
  implementation(libs.com.google.android.material)
  implementation(libs.androidx.constraintlayout)
  implementation(libs.androidx.recyclerview)
  implementation(libs.androidx.room.runtime)
  implementation(libs.androidx.room.ktx)
  implementation(libs.androidx.work.runtime.ktx)
  implementation(libs.kotlinx.coroutines.android)
  implementation(libs.kotlinx.coroutines.core)

  "ksp"(libs.androidx.room.compiler)

  testImplementation(libs.junit)
  testImplementation(libs.androidx.junit)
  testImplementation(libs.androidx.core)
  testImplementation(libs.androidx.runner)
  testImplementation(libs.robolectric)
  testImplementation(libs.kotlinx.coroutines.test)
}
