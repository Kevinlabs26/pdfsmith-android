plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.ksp)
}

android {
    namespace = "com.pdfsmith.app"
    compileSdk = 35

    defaultConfig {
        applicationId = "com.pdfsmith.app"
        minSdk = 24
        targetSdk = 35
        versionCode = 1
        versionName = "1.0.0"
    }

    buildTypes {
        debug {
            applicationIdSuffix = ""
            // 第一版：全功能免费，没有任何付费墙
            buildConfigField("boolean", "BILLING_ENABLED", "false")
            buildConfigField("boolean", "LIMITS_ENABLED", "false")
        }
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            buildConfigField("boolean", "BILLING_ENABLED", "false")
            buildConfigField("boolean", "LIMITS_ENABLED", "false")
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
        buildConfig = true
    }

    packaging {
        resources {
            excludes += "/META-INF/{AL2.0,LGPL2.1}"
            excludes += "/META-INF/DEPENDENCIES"
        }
    }
}

dependencies {
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.activity.compose)

    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.ui)
    implementation(libs.androidx.ui.graphics)
    implementation(libs.androidx.ui.tooling.preview)
    implementation(libs.androidx.material3)
    implementation(libs.androidx.material.icons.core)
    // 完整图标集。release 构建里 R8 会把没用到的一百多个图标裁掉，
    // debug 包会大一些，这是可接受的代价。
    implementation(libs.androidx.material.icons.extended)
    implementation(libs.androidx.navigation.compose)
    debugImplementation(libs.androidx.ui.tooling)

    implementation(libs.androidx.room.runtime)
    implementation(libs.androidx.room.ktx)
    ksp(libs.androidx.room.compiler)

    implementation(libs.androidx.work.runtime.ktx)

    // PDF 引擎（合流/拆分/表单/加密）
    implementation(libs.pdfbox.android)

    // OCR：bundled 版，模型内置在 APK 里（≈ +4MB），不依赖 Play 服务，全程端上。
    // 选它而不是 Tesseract：竞品 PDF Toolkit 用 Tesseract 付了 15.8MB/4ABI 的代价，
    // ML Kit 只要 1/7 的体积且精度更高（见 recon 报告）。
    implementation(libs.mlkit.text.recognition)
    // ML Kit 的 Task<T> 需要这个才能 .await()
    implementation(libs.kotlinx.coroutines.play.services)

    // 付费打开时再放开（只在 BILLING_ENABLED=true 时需要）：
    // implementation("com.android.billingclient:billing-ktx:7.1.1")

    testImplementation("junit:junit:4.13.2")
}
