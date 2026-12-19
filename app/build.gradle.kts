import com.google.gms.googleservices.GoogleServicesPlugin.MissingGoogleServicesStrategy
import java.io.File
import java.util.Base64
import java.util.Properties

val versionPropsText =
    providers.fileContents(rootProject.layout.projectDirectory.file("version.properties")).asText.orNull
val versionProps = Properties().apply {
  if (!versionPropsText.isNullOrBlank()) {
    load(versionPropsText.reader())
  }
}
val appVersionCode = versionProps.getProperty("VERSION_CODE")?.trim()?.toIntOrNull() ?: 2
val appVersionName =
    versionProps.getProperty("VERSION_NAME")?.trim()?.takeIf { it.isNotEmpty() } ?: "0.0.2"

plugins {
  alias(libs.plugins.android.application)
  alias(libs.plugins.kotlin.compose)
  alias(libs.plugins.google.devtools.ksp)
  alias(libs.plugins.secrets)
  alias(libs.plugins.google.services)
}

android {
  namespace = "com.example"
  compileSdk { version = release(36) { minorApiLevel = 1 } }

  defaultConfig {
    applicationId = "com.towatch.videoplayer"
    minSdk = 24
    targetSdk = 36
    versionCode = appVersionCode
    versionName = appVersionName

    testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
  }

  // Do not remove or modify these signingConfigs. They are necessary for building, installing,
  // and updating Android apps in AI Studio.
  signingConfigs {
    create("release") {
      val keystorePath = System.getenv("KEYSTORE_PATH") ?: "${rootDir}/my-upload-key.jks"
      storeFile = file(keystorePath)
      storePassword = System.getenv("STORE_PASSWORD")
      keyAlias = "upload"
      keyPassword = System.getenv("KEY_PASSWORD")
    }
    create("debugConfig") {
      storeFile = file("${rootDir}/debug.keystore")
      storePassword = "android"
      keyAlias = "androiddebugkey"
      keyPassword = "android"
    }
  }

  buildTypes {
    release {
      isCrunchPngs = false
      isMinifyEnabled = true
      isShrinkResources = true
      proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
      // Do not remove or modify this signingConfig assignment. It is necessary for Android apps in
      // AI Studio.
      signingConfig = signingConfigs.getByName("release")
    }
    debug {
      applicationIdSuffix = ".debug"
      // Do not remove or modify this signingConfig assignment. It is necessary for Android apps in
      // AI Studio.
      signingConfig = signingConfigs.getByName("debugConfig")
    }
  }
  compileOptions {
    sourceCompatibility = JavaVersion.VERSION_11
    targetCompatibility = JavaVersion.VERSION_11
  }
  buildFeatures {
    compose = true
    buildConfig = true
  }
  testOptions {
    unitTests {
      isIncludeAndroidResources = true
      all {
        it.maxHeapSize = "1536m"
        it.maxParallelForks = (Runtime.getRuntime().availableProcessors() / 2).coerceIn(1, 2)
        it.systemProperty(
          "robolectric.dependency.repo.url",
          "https://maven-central.storage-download.googleapis.com/maven2"
        )
        it.systemProperty("robolectric.dependency.repo.id", "maven-central-mirror")
      }
    }
  }
  dependenciesInfo {
    includeInApk = false
    includeInBundle = true
  }
}

// Configure the Secrets Gradle Plugin to use .env and .env.example files
// to match the convention used in Web projects.
secrets {
  propertiesFileName = ".env"
  defaultPropertiesFileName = ".env.example"
  ignoreList.add("FIREBASE_APPCHECK_DEBUG_TOKEN")
  ignoreList.add("STORE_PASSWORD")
  ignoreList.add("KEY_PASSWORD")
  ignoreList.add("KEYSTORE_PATH")
  ignoreList.add("RELEASE_KEYSTORE_BASE64")
}

googleServices { missingGoogleServicesStrategy = MissingGoogleServicesStrategy.WARN }

// Some unused dependencies are commented out below instead of being removed.
// This makes it easy to add them back in the future if needed.
dependencies {
  implementation(platform(libs.androidx.compose.bom))
  // implementation(platform(libs.firebase.bom))
  // implementation(libs.accompanist.permissions)
  implementation(libs.androidx.activity.compose)
  implementation(libs.androidx.compose.material.icons.core)
  implementation(libs.androidx.compose.material.icons.extended)
  implementation(libs.androidx.compose.material3)
  implementation(libs.androidx.compose.ui)
  implementation(libs.androidx.compose.ui.graphics)
  implementation(libs.androidx.compose.ui.tooling.preview)
  implementation(libs.androidx.core.ktx)
  implementation(libs.androidx.biometric)
  implementation(libs.androidx.datastore.preferences)
  implementation(libs.androidx.lifecycle.runtime.compose)
  implementation(libs.androidx.lifecycle.runtime.ktx)
  implementation(libs.androidx.lifecycle.viewmodel.compose)
  implementation(libs.androidx.navigation.compose)
  implementation(libs.androidx.room.ktx)
  implementation(libs.androidx.room.runtime)
  implementation(libs.coil.compose)

  // Media3 ExoPlayer Suite
  implementation(libs.androidx.media3.exoplayer)
  implementation(libs.androidx.media3.exoplayer.hls)
  implementation(libs.androidx.media3.exoplayer.dash)
  implementation(libs.androidx.media3.exoplayer.rtsp)
  implementation(libs.androidx.media3.datasource.okhttp)
  implementation(libs.androidx.media3.ui)
  implementation(libs.androidx.media3.session)
  implementation(libs.androidx.media3.common)

  // implementation(libs.converter.moshi)
  // implementation(libs.firebase.ai)
  // implementation(libs.firebase.appcheck.recaptcha)
  // implementation(libs.firebase.appcheck.debug)
  implementation(libs.kotlinx.coroutines.android)
  implementation(libs.kotlinx.coroutines.core)
  // implementation(libs.logging.interceptor)
  // implementation(libs.moshi.kotlin)
  implementation(libs.okhttp)
  implementation(libs.zxing.core)

  // CameraX for live QR scanning in To Watch Share
  implementation(libs.androidx.camera.core)
  implementation(libs.androidx.camera.camera2)
  implementation(libs.androidx.camera.lifecycle)
  implementation(libs.androidx.camera.view)
  // implementation(libs.retrofit)

  testImplementation(libs.androidx.compose.ui.test.junit4)
  testImplementation(libs.androidx.core)
  testImplementation(libs.androidx.junit)
  testImplementation(libs.junit)
  testImplementation(libs.kotlinx.coroutines.test)
  testImplementation(libs.robolectric)
  androidTestImplementation(platform(libs.androidx.compose.bom))
  androidTestImplementation(libs.androidx.compose.ui.test.junit4)
  androidTestImplementation(libs.androidx.espresso.core)
  androidTestImplementation(libs.androidx.junit)
  androidTestImplementation(libs.androidx.runner)
  debugImplementation(libs.androidx.compose.ui.test.manifest)
  debugImplementation(libs.androidx.compose.ui.tooling)
  "ksp"(libs.androidx.room.compiler)
  // "ksp"(libs.moshi.kotlin.codegen)
}

abstract class CopyApkToRootTask : DefaultTask() {
  @get:Optional
  @get:InputFile
  @get:PathSensitive(PathSensitivity.NAME_ONLY)
  abstract val sourceApk: RegularFileProperty

  @get:OutputFile
  abstract val targetApk: RegularFileProperty

  @TaskAction
  fun copyApk() {
    val src = sourceApk.orNull?.asFile ?: return
    if (!src.exists()) return
    val dst = targetApk.get().asFile
    dst.parentFile?.mkdirs()
    src.copyTo(dst, overwrite = true)
  }
}

val rootProjectDir = rootProject.layout.projectDirectory

val syncRootDebugApk =
    tasks.register<CopyApkToRootTask>("syncRootDebugApk") {
      sourceApk.set(layout.buildDirectory.file("outputs/apk/debug/app-debug.apk"))
      targetApk.set(rootProjectDir.file("app-debug.apk"))
      mustRunAfter("packageDebug")
      onlyIf { sourceApk.orNull?.asFile?.exists() == true }
    }

val syncBuildOutputsDebugApk =
    tasks.register<CopyApkToRootTask>("syncBuildOutputsDebugApk") {
      sourceApk.set(layout.buildDirectory.file("outputs/apk/debug/app-debug.apk"))
      targetApk.set(rootProjectDir.file(".build-outputs/app-debug.apk"))
      mustRunAfter("packageDebug")
      onlyIf { sourceApk.orNull?.asFile?.exists() == true }
    }

val syncRootReleaseApk =
    tasks.register<CopyApkToRootTask>("syncRootReleaseApk") {
      sourceApk.set(layout.buildDirectory.file("outputs/apk/release/app-release.apk"))
      targetApk.set(rootProjectDir.file("app-release.apk"))
      mustRunAfter("packageRelease", "assembleRelease")
      onlyIf { sourceApk.orNull?.asFile?.exists() == true }
    }

val syncBuildOutputsReleaseApk =
    tasks.register<CopyApkToRootTask>("syncBuildOutputsReleaseApk") {
      sourceApk.set(layout.buildDirectory.file("outputs/apk/release/app-release.apk"))
      targetApk.set(rootProjectDir.file(".build-outputs/app-release.apk"))
      mustRunAfter("packageRelease", "assembleRelease")
      onlyIf { sourceApk.orNull?.asFile?.exists() == true }
    }

abstract class RestoreReleaseKeystoreTask : DefaultTask() {
  @get:Optional
  @get:Input
  abstract val keystorePathEnv: Property<String>

  @get:Optional
  @get:Input
  abstract val keystoreBase64Env: Property<String>

  @get:Optional
  @get:InputFile
  @get:PathSensitive(PathSensitivity.NAME_ONLY)
  abstract val dotEnvFile: RegularFileProperty

  @get:Optional
  @get:InputFile
  @get:PathSensitive(PathSensitivity.NAME_ONLY)
  abstract val releaseSigningEnvFile: RegularFileProperty

  @get:OutputFile
  abstract val targetKeystore: RegularFileProperty

  @TaskAction
  fun restoreIfNeeded() {
    val customPath = keystorePathEnv.orNull?.trim().orEmpty()
    if (customPath.isNotEmpty() && File(customPath).exists()) return

    val dst = targetKeystore.get().asFile
    if (dst.exists() && dst.length() > 0L) return

    var b64 = keystoreBase64Env.orNull?.trim().orEmpty()
    if (b64.isEmpty()) {
      listOfNotNull(releaseSigningEnvFile.orNull?.asFile, dotEnvFile.orNull?.asFile).forEach { envFile ->
        if (b64.isEmpty() && envFile.exists()) {
          val line = envFile.readLines().firstOrNull {
            it.trimStart().startsWith("RELEASE_KEYSTORE_BASE64=")
          }
          if (line != null) {
            b64 = line.substringAfter("=", "").trim().trim('"', '\'')
          }
        }
      }
    }

    if (b64.isNotEmpty() && !b64.startsWith("PASTE_") && !b64.startsWith("YOUR_")) {
      dst.parentFile?.mkdirs()
      val decoded = Base64.getMimeDecoder().decode(b64)
      dst.writeBytes(decoded)
    }
  }
}

val restoreReleaseKeystoreFromSecret =
    tasks.register<RestoreReleaseKeystoreTask>("restoreReleaseKeystoreFromSecret") {
      keystorePathEnv.set(providers.environmentVariable("KEYSTORE_PATH"))
      keystoreBase64Env.set(providers.environmentVariable("RELEASE_KEYSTORE_BASE64"))
      val envCandidate = rootProjectDir.file(".env")
      if (envCandidate.asFile.exists()) {
        dotEnvFile.set(envCandidate)
      }
      val releaseEnvCandidate = rootProjectDir.file(".release-signing.env")
      if (releaseEnvCandidate.asFile.exists()) {
        releaseSigningEnvFile.set(releaseEnvCandidate)
      }
      targetKeystore.set(rootProjectDir.file("my-upload-key.jks"))
      onlyIf {
        val customPath = keystorePathEnv.orNull?.trim().orEmpty()
        val hasCustom = customPath.isNotEmpty() && File(customPath).exists()
        val hasDefault = targetKeystore.get().asFile.exists()
        !hasCustom && !hasDefault
      }
    }

abstract class VerifyReleaseSigningTask : DefaultTask() {
  @get:Optional
  @get:Input
  abstract val injectedStoreFileProp: Property<String>

  @get:Optional
  @get:Input
  abstract val storePasswordEnv: Property<String>

  @get:Optional
  @get:Input
  abstract val keyPasswordEnv: Property<String>

  @get:Optional
  @get:Input
  abstract val keystorePathEnv: Property<String>

  @get:Input
  abstract val defaultKeystorePath: Property<String>

  @TaskAction
  fun verify() {
    val injectedStore = injectedStoreFileProp.orNull?.trim().orEmpty()
    if (injectedStore.isNotEmpty() && File(injectedStore).exists()) return

    val missing = mutableListOf<String>()
    val customPath = keystorePathEnv.orNull?.trim().orEmpty()
    val resolvedKeystore =
        if (customPath.isNotEmpty()) File(customPath) else File(defaultKeystorePath.get())
    if (!resolvedKeystore.exists() || resolvedKeystore.length() == 0L) {
      missing +=
          "Upload keystore (${resolvedKeystore.name} in project root, KEYSTORE_PATH, or RELEASE_KEYSTORE_BASE64)"
    }
    if (storePasswordEnv.orNull?.trim().isNullOrEmpty()) {
      missing += "STORE_PASSWORD"
    }
    if (keyPasswordEnv.orNull?.trim().isNullOrEmpty()) {
      missing += "KEY_PASSWORD"
    }
    if (missing.isNotEmpty()) {
      throw GradleException(
          "Release signing inputs missing: ${missing.joinToString(", ")}. " +
              "Provide STORE_PASSWORD, KEY_PASSWORD, and KEYSTORE_PATH/RELEASE_KEYSTORE_BASE64 in the build environment " +
              "(or generate the signed APK via AI Studio Settings)."
      )
    }
  }
}

val verifyReleaseSigningInputs =
    tasks.register<VerifyReleaseSigningTask>("verifyReleaseSigningInputs") {
      group = "verification"
      description = "Fails fast when release keystore or signing password secrets are missing."
      dependsOn(restoreReleaseKeystoreFromSecret)
      injectedStoreFileProp.set(providers.gradleProperty("android.injected.signing.store.file"))
      storePasswordEnv.set(providers.environmentVariable("STORE_PASSWORD"))
      keyPasswordEnv.set(providers.environmentVariable("KEY_PASSWORD"))
      keystorePathEnv.set(providers.environmentVariable("KEYSTORE_PATH"))
      defaultKeystorePath.set(rootProjectDir.file("my-upload-key.jks").asFile.absolutePath)
      outputs.upToDateWhen { false }
    }

abstract class BumpAppVersionTask : DefaultTask() {
  @get:Internal
  abstract val versionFile: RegularFileProperty

  @TaskAction
  fun bump() {
    val file = versionFile.get().asFile
    val props = Properties()
    if (file.exists()) {
      file.inputStream().use { props.load(it) }
    }
    val currentCode = props.getProperty("VERSION_CODE")?.trim()?.toIntOrNull() ?: 2
    val currentName =
        props.getProperty("VERSION_NAME")?.trim()?.takeIf { it.isNotEmpty() } ?: "0.0.2"
    val parts = currentName.split(".").toMutableList()
    while (parts.size < 3) parts.add("0")
    val nextPatch = (parts.last().toIntOrNull() ?: 0) + 1
    parts[parts.lastIndex] = nextPatch.toString()
    val nextCode = currentCode + 1
    val nextName = parts.joinToString(".")
    file.writeText("VERSION_CODE=$nextCode\nVERSION_NAME=$nextName\n")
    logger.lifecycle("Bumped app version: $currentName (Build $currentCode) -> $nextName (Build $nextCode)")
  }
}

val bumpAppVersion =
    tasks.register<BumpAppVersionTask>("bumpAppVersion") {
      group = "versioning"
      description = "Increments VERSION_CODE and patch VERSION_NAME in version.properties."
      versionFile.set(rootProjectDir.file("version.properties"))
      outputs.upToDateWhen { false }
    }

tasks.matching { it.name == "packageDebug" || it.name == "assembleDebug" }.configureEach {
  finalizedBy(syncRootDebugApk, syncBuildOutputsDebugApk)
}

tasks.matching {
  it.name in
      setOf(
          "preReleaseBuild",
          "validateSigningRelease",
          "packageRelease",
          "minifyReleaseWithR8",
          "lintVitalAnalyzeRelease",
          "lintVitalRelease",
          "assembleRelease"
      )
}.configureEach {
  dependsOn(verifyReleaseSigningInputs)
}

tasks.matching { it.name == "packageRelease" || it.name == "assembleRelease" }.configureEach {
  finalizedBy(syncRootReleaseApk, syncBuildOutputsReleaseApk)
}

tasks.register("updateRootReleaseApk") {
  group = "build"
  description = "Builds the signed release APK and updates app-release.apk in the project root."
  dependsOn(verifyReleaseSigningInputs, "assembleRelease", syncRootReleaseApk, syncBuildOutputsReleaseApk)
}


