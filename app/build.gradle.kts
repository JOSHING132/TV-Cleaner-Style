plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.compose)
}

android {
    namespace = "ru.tvCleaner.style"
    compileSdk = 35

    defaultConfig {
        applicationId = "ru.tvCleaner.style"
        minSdk = 28
        targetSdk = 35
        versionCode = 3
        versionName = "0.2.0-beta.2"
    }

    buildTypes {
        release {
            isMinifyEnabled = false
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions {
        jvmTarget = "17"
    }
    buildFeatures {
        compose = true
    }
    packaging {
        resources {
            excludes += "/META-INF/{AL2.0,LGPL2.1}"
        }
    }
}

dependencies {
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.graphics)
    implementation(libs.androidx.compose.ui.tooling.preview)
    implementation(libs.androidx.compose.material3)
    implementation(libs.dadb)
    constraints {
        implementation("com.squareup.okio:okio:3.4.0") {
            because("Okio versions before 3.4.0 in the 3.x line are affected by CVE-2023-3635")
        }
    }
    implementation(libs.kotlinx.coroutines.android)
    testImplementation(libs.junit)
    // JVM-С‚РµСЃС‚С‹ РІС‹Р·С‹РІР°СЋС‚ org.json РёР· CatalogUpdater; РІ unit-С‚РµСЃС‚Р°С… android.jar вЂ” Р·Р°РіР»СѓС€РєР°
    // (В«not mockedВ»), РїРѕСЌС‚РѕРјСѓ РЅСѓР¶РЅР° РЅР°СЃС‚РѕСЏС‰Р°СЏ СЂРµР°Р»РёР·Р°С†РёСЏ С‚РѕР»СЊРєРѕ РґР»СЏ С‚РµСЃС‚РѕРІРѕРіРѕ classpath.
    testImplementation("org.json:json:20240303")
    debugImplementation(libs.androidx.compose.ui.tooling)
}

// AGP 8.5 + Kotlin 2.0.20 РЅР° РїСѓС‚Рё РїСЂРѕРµРєС‚Р° СЃ РєРёСЂРёР»Р»РёС†РµР№ РЅРµ РґРѕР±Р°РІР»СЏРµС‚
// kotlin-classes РІ classpath С‚РµСЃС‚РѕРІРѕРіРѕ РІРѕСЂРєРµСЂР° (ClassNotFoundException
// РїСЂРё РёРЅРёС†РёР°Р»РёР·Р°С†РёРё С‚РµСЃС‚Р°). Р”РѕР±Р°РІР»СЏРµРј РєР°С‚Р°Р»РѕРі СЏРІРЅРѕ.
tasks.withType<Test>().configureEach {
    val testClassesDir = layout.buildDirectory.dir("tmp/kotlin-classes/debugUnitTest").get().asFile
    classpath = classpath.plus(files(testClassesDir))
}
