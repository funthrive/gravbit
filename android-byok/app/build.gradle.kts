plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.compose)
}

android {
    namespace = "cn.funthrive.gravbit"
    compileSdk = 35
    sourceSets["main"].apply {
        java.srcDir("../../android-shared/src/main/java")
        res.srcDir("../../android-shared/src/main/res")
        assets.srcDir("../../android-shared/src/main/assets")
        jniLibs.srcDir("../../android-shared/src/main/jniLibs")
    }
    sourceSets["test"].apply {
        java.srcDir("../../android-shared/src/test/java")
        resources.srcDir("../../android-shared/src/test/resources")
    }

    defaultConfig {
        applicationId = "cn.funthrive.gravbit.byok"
        buildConfigField("boolean", "STANDALONE", "true")
        minSdk = 24
        targetSdk = 35
        versionCode = 22
        versionName = "1.3.2-byok"
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
        }
    }
    compileOptions {
        isCoreLibraryDesugaringEnabled = true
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
        }
    }
}

dependencies {
    coreLibraryDesugaring("com.android.tools:desugar_jdk_libs:2.0.3")
    // #272：本地 PDF 分片（Apache-2.0，#238/#259 基准：私有目录解析 3s 级/峰值 64.8MiB）
    implementation("com.tom-roush:pdfbox-android:2.0.27.0")
    // #289：增量更新 bspatch 的 bzip2 解压（Apache-2.0；许可字面达标，零 NDK 依赖）
    implementation("org.apache.commons:commons-compress:1.27.1")
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.activity.compose)
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.tooling.preview)
    implementation(libs.androidx.compose.material3)
    // 相机与设备端公式的 SVG 光栅化
    implementation("androidx.camera:camera-core:1.4.1")
    implementation("androidx.exifinterface:exifinterface:1.3.2")
    implementation("androidx.camera:camera-camera2:1.4.1")
    implementation("androidx.camera:camera-lifecycle:1.4.1")
    implementation("androidx.camera:camera-view:1.4.1")
    implementation("com.caverock:androidsvg-aar:1.4")
    implementation("com.google.zxing:core:3.5.3")
    testImplementation("junit:junit:4.13.2")
    testImplementation("org.json:json:20240303")
}
