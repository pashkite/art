import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.ksp)
    alias(libs.plugins.hilt)
}

android {
    namespace = "com.pashkite.artium"
    compileSdk = 35
    buildToolsVersion = "35.0.0"

    defaultConfig {
        applicationId = "com.pashkite.artium"
        minSdk = 29
        targetSdk = 35
        versionCode = 3
        versionName = "1.0.0-rc3"

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    // Fixed debug key (test builds only, never for store release) so each CI APK installs over the
    // previous one instead of requiring an uninstall that would delete the user's artworks.
    // The password is Android's public default debug password; this is not a secret.
    signingConfigs {
        getByName("debug") {
            storeFile = file("debug.keystore")
            storePassword = "android"
            keyAlias = "androiddebugkey"
            keyPassword = "android"
        }
    }

    // Store release key (docs/RELEASE.md): never in the repository. CI passes it through secrets as
    // environment variables; without them the release build is produced unsigned (for checks only).
    val releaseStoreFile = System.getenv("ARTIUM_RELEASE_STORE_FILE")?.takeIf { it.isNotBlank() }?.let { file(it) }
    if (releaseStoreFile != null && releaseStoreFile.exists()) {
        signingConfigs {
            create("release") {
                storeFile = releaseStoreFile
                storePassword = System.getenv("ARTIUM_RELEASE_STORE_PASSWORD")
                keyAlias = System.getenv("ARTIUM_RELEASE_KEY_ALIAS")
                keyPassword = System.getenv("ARTIUM_RELEASE_KEY_PASSWORD")
            }
        }
    }

    buildTypes {
        debug {
            signingConfig = signingConfigs.getByName("debug")
        }
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            isDebuggable = false
            signingConfig = signingConfigs.findByName("release")
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
        }
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    testOptions {
        unitTests {
            isIncludeAndroidResources = true
            isReturnDefaultValues = true
        }
    }

    lint {
        abortOnError = true
        warningsAsErrors = false
        checkReleaseBuilds = true
    }
}

kotlin {
    compilerOptions {
        jvmTarget.set(JvmTarget.JVM_17)
    }
}

dependencies {
    implementation(project(":core:model"))
    implementation(project(":core:data"))
    implementation(project(":core:drawing"))
    implementation(project(":core:content"))
    implementation(project(":feature:learning"))
    implementation(project(":feature:practice"))
    implementation(project(":feature:library"))
    implementation(project(":feature:studio"))
    implementation(project(":feature:review"))
    implementation(project(":feature:settings"))

    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.navigation.compose)

    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.graphics)
    implementation(libs.androidx.compose.ui.tooling.preview)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.compose.material3.window.size)
    implementation(libs.androidx.compose.material.icons.extended)

    implementation(libs.hilt.android)
    ksp(libs.hilt.android.compiler)
    implementation(libs.androidx.hilt.navigation.compose)

    debugImplementation(libs.androidx.compose.ui.tooling)
    debugImplementation(libs.androidx.compose.ui.test.manifest)

    testImplementation(libs.junit)
    testImplementation(libs.truth)
    testImplementation(libs.robolectric)
    testImplementation(libs.androidx.test.core.ktx)
    testImplementation(platform(libs.androidx.compose.bom))
    testImplementation(libs.androidx.compose.ui.test.junit4)
}

// ADR-0005: reference images marked personalUseOnly may only live in the private repository's own
// test builds. A release (distributable) build must not contain any of them.
val checkNoPersonalUseMaterials by tasks.registering {
    val manifest = rootProject.file("core/content/src/main/assets/references/images.json")
    inputs.file(manifest)
    doLast {
        @Suppress("UNCHECKED_CAST")
        val images = groovy.json.JsonSlurper().parse(manifest) as List<Map<String, Any?>>
        val personal = images.filter { it["personalUseOnly"] == true }.map { it["id"] }
        if (personal.isNotEmpty()) {
            throw GradleException(
                "배포용 빌드에 개인 학습용(personalUseOnly) 자료 ${personal.size}개가 들어 있습니다: $personal. " +
                    "ADR-0005에 따라 빼고 다시 빌드하세요.",
            )
        }
    }
}
tasks.matching { it.name == "preReleaseBuild" }.configureEach { dependsOn(checkNoPersonalUseMaterials) }
