import org.jetbrains.kotlin.gradle.dsl.JvmTarget
import java.util.Properties

/** Published values (support email, privacy policy URL…), kept in one file at the project root. */
val releaseProps = Properties().apply { rootProject.file("release.properties").takeIf { it.exists() }?.inputStream()?.use { load(it) } }
fun releaseValue(key: String): String = releaseProps.getProperty(key, "").trim()

/** Upload key for Google Play; keystore.properties is git-ignored and points at a keystore outside the repo. */
val keystoreProps = rootProject.file("keystore.properties").takeIf { it.exists() }?.let { f -> Properties().apply { f.inputStream().use { load(it) } } }

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.kotlin.serialization)
    alias(libs.plugins.ksp)
}

android {
    namespace = "com.fittrack"
    compileSdk = 36

    defaultConfig {
        applicationId = "com.fitniti.personal"
        minSdk = 28
        targetSdk = 36
        // Bump versionCode for every upload to Google Play.
        versionCode = 1
        versionName = "1.0.0"
        buildConfigField("String", "SUPPORT_EMAIL", "\"${releaseValue("supportEmail")}\"")
        buildConfigField("String", "PRIVACY_POLICY_URL", "\"${releaseValue("privacyPolicyUrl")}\"")
        buildConfigField("String", "REPORT_FORM_URL", "\"${releaseValue("reportFormUrl")}\"")
        buildConfigField("String", "REPORT_FORM_FIELDS", "\"${releaseValue("reportFormFields")}\"")
    }

    signingConfigs {
        if (keystoreProps != null) {
            create("upload") {
                storeFile = file(keystoreProps.getProperty("storeFile"))
                storePassword = keystoreProps.getProperty("storePassword")
                keyAlias = keystoreProps.getProperty("keyAlias")
                keyPassword = keystoreProps.getProperty("keyPassword")
            }
        }
    }

    buildTypes {
        debug {
            applicationIdSuffix = ".debug"
        }
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            // Signed with the Play upload key when keystore.properties exists; otherwise with the debug key for local installs.
            signingConfig = if (keystoreProps != null) signingConfigs.getByName("upload") else signingConfigs.getByName("debug")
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

    testOptions {
        unitTests.isReturnDefaultValues = true
    }
}

kotlin {
    compilerOptions {
        jvmTarget.set(JvmTarget.JVM_17)
        optIn.add("androidx.compose.material3.ExperimentalMaterial3Api")
        optIn.add("androidx.compose.foundation.layout.ExperimentalLayoutApi")
    }
}

ksp {
    arg("room.schemaLocation", "$projectDir/schemas")
}

dependencies {
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.navigation.compose)

    implementation(libs.compose.ui)
    implementation(libs.compose.ui.graphics)
    implementation(libs.compose.ui.tooling.preview)
    implementation(libs.compose.foundation)
    implementation(libs.compose.material3)
    implementation(libs.compose.material.icons)
    debugImplementation(libs.compose.ui.tooling)

    implementation(libs.room.runtime)
    implementation(libs.room.ktx)
    ksp(libs.room.compiler)

    implementation(libs.datastore.preferences)
    implementation(libs.kotlinx.serialization.json)
    implementation(libs.kotlinx.coroutines.android)
    implementation(libs.health.connect)
    implementation(libs.anthropic.java)
    implementation(libs.okhttp)
    implementation(libs.work.runtime)
    implementation(libs.kotlin.reflect)

    testImplementation(libs.junit)
    testImplementation(libs.kotlinx.coroutines.test)
}
