import java.util.Properties

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.compose.compiler)
}

val signingPropertiesFile = rootProject.file("_manager/local/signing.properties")
// Only isolated JVM/module checks opt out of manager custody. Never package an unsigned build.
val isolatedChecks = gradle.startParameter.taskNames.let { names ->
    names.isNotEmpty() && names.all {
        it.matches(Regex(""":(app|feature-[a-z0-9-]+|study-contracts):(test(Debug|Release)UnitTest|compileDebugAndroidTestKotlin)""")) ||
            it.matches(Regex(""":(feature-[a-z0-9-]+|study-contracts):(assembleDebug|bundleReleaseAar)"""))
    }
}
check(isolatedChecks || signingPropertiesFile.isFile) {
    "Missing manager-owned signing configuration: ${signingPropertiesFile.absolutePath}"
}
val signingProperties = Properties().apply {
    if (!isolatedChecks) signingPropertiesFile.inputStream().use(::load)
}

android {
    namespace = "com.xuesui.englishapp"
    compileSdk = 36

    defaultConfig {
        applicationId = "com.xuesui.englishapp"
        minSdk = 29
        targetSdk = 36
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
        versionCode = 11
        versionName = "2.1.0"
    }

    if (!isolatedChecks) signingConfigs {
        create("personal") {
            storeFile = file(signingProperties.getProperty("storeFile"))
            storePassword = signingProperties.getProperty("storePassword")
            keyAlias = signingProperties.getProperty("keyAlias")
            keyPassword = signingProperties.getProperty("keyPassword")
        }
    }

    buildTypes {
        debug {
            if (!isolatedChecks) signingConfig = signingConfigs.getByName("personal")
        }
        release {
            isMinifyEnabled = false
            if (!isolatedChecks) signingConfig = signingConfigs.getByName("personal")
        }
    }

    buildFeatures {
        compose = true
    }
    androidResources {
        ignoreAssetsPattern = listOfNotNull(ignoreAssetsPattern, "models", "LICENSE-Qwen-Apache-2.0.txt", "MODEL-NOTICE.txt").joinToString(":")
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    packaging {
        resources.excludes += "/META-INF/{AL2.0,LGPL2.1}"
    }
}

check(!file("src/main/assets/models").exists()) {
    "Retired speech-model assets must not be present in the pure playback app."
}

dependencies {
    implementation(project(":feature-01-word-memory"))
    implementation(project(":feature-02-dictionary"))
    implementation(project(":feature-03-media"))
    implementation(project(":study-contracts"))
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.foundation)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.compose.material.icons.extended)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.kotlinx.coroutines.android)
    testImplementation(libs.junit)
    androidTestImplementation(platform(libs.androidx.compose.bom))
    androidTestImplementation("androidx.compose.ui:ui-test-junit4")
    androidTestImplementation(libs.androidx.test.ext.junit)
    androidTestImplementation(libs.androidx.test.runner)
}
