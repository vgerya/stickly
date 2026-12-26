import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    alias(libs.plugins.kotlinMultiplatform)
    alias(libs.plugins.androidLibrary)
    alias(libs.plugins.composeMultiplatform)
    alias(libs.plugins.composeCompiler)
    alias(libs.plugins.sqldelight)
}

kotlin {
    androidTarget { compilerOptions { jvmTarget.set(JvmTarget.JVM_17) } }
    // iOS-цели включаются на macOS (или флагом -Pstickly.ios=true), чтобы Android-сборка оставалась лёгкой.
    val ios = System.getProperty("os.name").startsWith("Mac") || providers.gradleProperty("stickly.ios").orNull == "true"
    if (ios) {
        listOf(iosArm64(), iosSimulatorArm64()).forEach {
            it.binaries.framework { baseName = "Shared"; isStatic = true }
        }
    }
    compilerOptions {
        optIn.addAll("kotlin.time.ExperimentalTime", "androidx.compose.material3.ExperimentalMaterial3Api")
        freeCompilerArgs.add("-Xexpect-actual-classes")
    }
    sourceSets {
        commonMain.dependencies {
            implementation(compose.runtime)
            implementation(compose.foundation)
            implementation(compose.material3)
            implementation(compose.materialIconsExtended)
            implementation(compose.ui)
            implementation(compose.components.resources)
            implementation(libs.backhandler)
            implementation(libs.lifecycle.viewmodel)
            implementation(libs.lifecycle.runtime)
            implementation(libs.sqldelight.coroutines)
            api(libs.coroutines.core)
            api(libs.datetime)
        }
        commonTest.dependencies {
            implementation(kotlin("test"))
            implementation(libs.coroutines.test)
        }
        androidMain.dependencies {
            implementation(libs.sqldelight.android)
            implementation(libs.coroutines.android)
        }
        val androidUnitTest by getting { dependencies { implementation(libs.sqldelight.jvm) } }
        if (ios) iosMain.dependencies { implementation(libs.sqldelight.native) }
    }
}

android {
    namespace = "com.stickly.shared"
    compileSdk = 36
    defaultConfig { minSdk = 26 }
    compileOptions { sourceCompatibility = JavaVersion.VERSION_17; targetCompatibility = JavaVersion.VERSION_17 }
}

compose.resources { packageOfResClass = "com.stickly.res"; publicResClass = true }

sqldelight { databases { create("SticklyDb") {
    packageName.set("com.stickly.db")
    // databases/N.db — схема выпущенной версии N: сборка сверяет, что миграции приводят её к текущей.
    schemaOutputDirectory.set(file("src/commonMain/sqldelight/databases"))
    verifyMigrations.set(true)
} } }
