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
        versionCode = 1
        versionName = "0.1.0"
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
    implementation(libs.kotlinx.coroutines.android)
    testImplementation(libs.junit)
    // JVM-тесты вызывают org.json из CatalogUpdater; в unit-тестах android.jar — заглушка
    // («not mocked»), поэтому нужна настоящая реализация только для тестового classpath.
    testImplementation("org.json:json:20240303")
    debugImplementation(libs.androidx.compose.ui.tooling)
}

// AGP 8.5 + Kotlin 2.0.20 на пути проекта с кириллицей не добавляет
// kotlin-classes в classpath тестового воркера (ClassNotFoundException
// при инициализации теста). Добавляем каталог явно.
tasks.withType<Test>().configureEach {
    val testClassesDir = layout.buildDirectory.dir("tmp/kotlin-classes/debugUnitTest").get().asFile
    classpath = classpath.plus(files(testClassesDir))
}
