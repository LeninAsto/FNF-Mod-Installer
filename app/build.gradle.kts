plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.compose)
}

android {
    namespace = "com.leninasto.fnfmodinstaler"
    compileSdk = 37

    defaultConfig {
        applicationId = "com.leninasto.fnfmodinstaler"
        minSdk = 29
        targetSdk = 36
        versionCode = 6
        versionName = "1.0.1"

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
        manifestPlaceholders["admobAppId"] = providers.gradleProperty("admobAppId").orElse("ca-app-pub-3940256099942544~3347511713").get()
        buildConfigField("String", "ADMOB_BANNER_ID", "\"${providers.gradleProperty("admobBannerId").orElse("").get()}\"")
        buildConfigField("boolean", "ADMOB_CONFIGURED", (providers.gradleProperty("admobAppId").isPresent && providers.gradleProperty("admobBannerId").isPresent).toString())
    }

    signingConfigs {
        create("release") {
            storeFile = file(System.getenv("FNF_RELEASE_STORE_FILE") ?: "../keystore.jks")
            storePassword = System.getenv("FNF_RELEASE_STORE_PASSWORD")
            keyAlias = System.getenv("FNF_RELEASE_KEY_ALIAS")
            keyPassword = System.getenv("FNF_RELEASE_KEY_PASSWORD")
        }
    }

    buildTypes {
        debug {
            if (providers.gradleProperty("isolatedPreview").orNull == "true") {
                applicationIdSuffix = ".preview"
                versionNameSuffix = "-preview"
                resValue("string", "app_name", "FNF Installer Preview")
            }
        }
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
            // Esto soluciona la advertencia de "Símbolos de depuración"
            ndk {
                debugSymbolLevel = "full"
            }
            signingConfig = signingConfigs.getByName("release")
        }
        create("preview") {
            initWith(getByName("release"))
            signingConfig = signingConfigs.getByName("debug")
            applicationIdSuffix = ".preview"
            versionNameSuffix = "-preview"
            resValue("string", "app_name", "FNF Installer Preview")
            matchingFallbacks += listOf("release")
        }
    }

    // Mejora la compatibilidad de recursos para el Play Store
    androidResources {
        generateLocaleConfig = true
    }

    packaging {
        resources {
            excludes += "/META-INF/{AL2.0,LGPL2.1}"
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_11
        targetCompatibility = JavaVersion.VERSION_11
    }
    kotlinOptions {
        jvmTarget = "11"
    }
    buildFeatures {
        compose = true
        buildConfig = true
    }
}

dependencies {
    implementation("io.coil-kt:coil-compose:2.7.0")
    implementation("com.google.android.gms:play-services-ads:25.5.0")
    implementation("com.google.android.ump:user-messaging-platform:4.0.0")
    implementation("com.android.billingclient:billing:9.1.0")
    implementation("com.google.android.play:app-update:2.1.0")
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    implementation(libs.androidx.activity.compose)
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.graphics)
    implementation(libs.androidx.compose.ui.tooling.preview)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.compose.material.icons.extended)
    implementation(libs.androidx.compose.material3.adaptive.navigation.suite)
    implementation(libs.androidx.documentfile)
    testImplementation(libs.junit)
    androidTestImplementation(libs.androidx.junit)
    androidTestImplementation(libs.androidx.espresso.core)
    androidTestImplementation(platform(libs.androidx.compose.bom))
    androidTestImplementation(libs.androidx.compose.ui.test.junit4)
    debugImplementation(libs.androidx.compose.ui.tooling)
    debugImplementation(libs.androidx.compose.ui.test.manifest)
}
