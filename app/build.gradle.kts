import org.gradle.api.GradleException
import java.io.File

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.kapt")
}

fun releaseSigningValue(envName: String, gradleProp: String): String? =
    (System.getenv(envName) ?: project.findProperty(gradleProp)?.toString())
        ?.takeIf { it.isNotBlank() }

val releaseStoreFilePath = releaseSigningValue("DIPTYK_RELEASE_STORE_FILE", "diptyk.release.storeFile")
val releaseStorePassword = releaseSigningValue("DIPTYK_RELEASE_STORE_PASSWORD", "diptyk.release.storePassword")
val releaseKeyAlias = releaseSigningValue("DIPTYK_RELEASE_KEY_ALIAS", "diptyk.release.keyAlias")
val releaseKeyPassword = releaseSigningValue("DIPTYK_RELEASE_KEY_PASSWORD", "diptyk.release.keyPassword")

val missingReleaseSigningVars = buildList {
    if (releaseStoreFilePath == null) add("DIPTYK_RELEASE_STORE_FILE")
    if (releaseStorePassword == null) add("DIPTYK_RELEASE_STORE_PASSWORD")
    if (releaseKeyAlias == null) add("DIPTYK_RELEASE_KEY_ALIAS")
    if (releaseKeyPassword == null) add("DIPTYK_RELEASE_KEY_PASSWORD")
}
val releaseStoreFile: File? = releaseStoreFilePath?.let { File(it) }

android {
    namespace = "dev.diptyk.launcher"
    compileSdk = 34

    defaultConfig {
        applicationId = "dev.diptyk.launcher"
        minSdk = 30
        targetSdk = 34
        versionCode = 4
        versionName = "0.3.1"
    }

    signingConfigs {
        create("release") {
            enableV1Signing = false
            enableV2Signing = true
            enableV3Signing = true
            if (missingReleaseSigningVars.isEmpty() && releaseStoreFile != null && releaseStoreFile.isFile) {
                storeFile = releaseStoreFile
                storePassword = releaseStorePassword
                keyAlias = releaseKeyAlias
                keyPassword = releaseKeyPassword
            }
        }
    }

    buildTypes {
        release {
            isDebuggable = false
            isMinifyEnabled = false
            signingConfig = signingConfigs.getByName("release")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    kotlinOptions {
        jvmTarget = "17"
    }

    testOptions {
        unitTests {
            isIncludeAndroidResources = true
            all { it.useJUnitPlatform() }
        }
    }
}

kapt {
    arguments {
        arg("room.schemaLocation", "$projectDir/schemas")
    }
}

dependencies {
    implementation("androidx.room:room-runtime:2.6.1")
    kapt("androidx.room:room-compiler:2.6.1")
    implementation("androidx.core:core-ktx:1.13.1")
    implementation("androidx.appcompat:appcompat:1.7.0")
    implementation("com.google.zxing:core:3.5.3")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.8.1")

    // Google Filament (Vulkan PBR engine + glTF/GLB loader — ADR-004)
    val filamentVersion = "1.54.5"
    implementation("com.google.android.filament:filament-android:$filamentVersion")
    implementation("com.google.android.filament:filament-utils-android:$filamentVersion")
    implementation("com.google.android.filament:gltfio-android:$filamentVersion")

    testImplementation("junit:junit:4.13.2")
    testImplementation("org.junit.jupiter:junit-jupiter:5.10.2")
    testRuntimeOnly("org.junit.vintage:junit-vintage-engine:5.10.2")
    testRuntimeOnly("org.junit.platform:junit-platform-launcher:1.10.2")
    testImplementation("org.jetbrains.kotlinx:kotlinx-coroutines-test:1.8.1")
    testImplementation("org.robolectric:robolectric:4.13")
    testImplementation("androidx.test:core:1.6.1")
}

val verifyReleaseSigningConfig by tasks.registering {
    group = "verification"
    description = "Fails closed if external production release signing configuration is missing or unsafe."
    doLast {
        if (missingReleaseSigningVars.isNotEmpty()) {
            throw GradleException(
                "Production release signing is not configured. Missing required variables: " +
                    missingReleaseSigningVars.joinToString(", ") +
                    ". Refusing to build an unsigned or debug-signed release artifact.",
            )
        }
        val ks = releaseStoreFile
            ?: throw GradleException("DIPTYK_RELEASE_STORE_FILE is not set.")
        if (!ks.isFile || !ks.canRead() || ks.length() == 0L) {
            throw GradleException(
                "DIPTYK_RELEASE_STORE_FILE does not point to a readable non-empty keystore file.",
            )
        }
        val repoPrefix = rootProject.projectDir.canonicalFile.path + File.separator
        if (ks.canonicalFile.path.startsWith(repoPrefix)) {
            throw GradleException(
                "Refusing to sign with a keystore inside the repository working tree. Move the keystore outside the repo.",
            )
        }
    }
}

tasks.matching {
    it.name in setOf(
        "preReleaseBuild",
        "validateSigningRelease",
        "packageRelease",
        "assembleRelease",
        "bundleRelease",
        "signReleaseBundle",
    )
}.configureEach {
    dependsOn(verifyReleaseSigningConfig)
}
