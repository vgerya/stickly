import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    alias(libs.plugins.androidApplication)
    alias(libs.plugins.kotlinAndroid)
    alias(libs.plugins.composeMultiplatform)
    alias(libs.plugins.composeCompiler)
    alias(libs.plugins.roborazzi)
}

// Подпись release берётся только из окружения: ключей и паролей в репозитории нет.
val releaseKeystore: String? = providers.environmentVariable("STICKLY_KEYSTORE").orNull?.takeIf { it.isNotBlank() }

android {
    namespace = "com.stickly.app"
    compileSdk = 36
    defaultConfig {
        applicationId = "com.stickly.app"
        minSdk = 26
        targetSdk = 36
        versionCode = providers.gradleProperty("stickly.versionCode").orNull?.toInt() ?: 10101
        versionName = providers.gradleProperty("stickly.versionName").orNull ?: "1.1.1"
    }
    signingConfigs {
        if (releaseKeystore != null) create("release") {
            fun env(name: String) = providers.environmentVariable(name).orNull
                ?: throw GradleException("STICKLY_KEYSTORE задан, но нет переменной $name")
            storeFile = file(releaseKeystore)
            storePassword = env("STICKLY_KEYSTORE_PASSWORD")
            keyAlias = env("STICKLY_KEY_ALIAS")
            keyPassword = env("STICKLY_KEY_PASSWORD")
        }
    }
    buildTypes {
        release {
            // Без ключа остаётся null, и release собирается неподписанным.
            signingConfig = signingConfigs.findByName("release")
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
        }
    }
    compileOptions { sourceCompatibility = JavaVersion.VERSION_17; targetCompatibility = JavaVersion.VERSION_17 }
    testOptions { unitTests { isIncludeAndroidResources = true; all {
        it.maxHeapSize = "1600m"
        // Необязательное зеркало Maven Central для артефактов Robolectric.
        providers.gradleProperty("robolectric.repo").orNull?.let { url -> it.systemProperty("robolectric.dependency.repo.url", url) }
    } } }
}

kotlin {
    compilerOptions {
        jvmTarget.set(JvmTarget.JVM_17)
        optIn.addAll("kotlin.time.ExperimentalTime", "androidx.compose.material3.ExperimentalMaterial3Api")
    }
}

dependencies {
    implementation(project(":shared"))
    implementation(compose.runtime)
    implementation(compose.foundation)
    implementation(compose.material3)
    implementation(compose.ui)
    implementation(compose.components.resources)
    implementation(libs.activity.compose)
    implementation(libs.androidx.core)
    implementation(libs.core.remoteviews)
    implementation(libs.maplibre)
    implementation(libs.coroutines.android)
    testImplementation(compose.materialIconsExtended)
    testImplementation(libs.junit)
    testImplementation(kotlin("test"))
    testImplementation(libs.robolectric)
    testImplementation(libs.roborazzi)
    testImplementation(libs.roborazzi.compose)
    testImplementation(libs.androidx.test.core)
    testImplementation(libs.coroutines.test)
    testImplementation(libs.compose.ui.test.junit4)
    debugImplementation(libs.compose.ui.test.manifest)
}
