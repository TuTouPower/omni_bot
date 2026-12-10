plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

android {
    namespace = "com.aiou.agent"
    compileSdk = 35

    defaultConfig {
        applicationId = "com.aiou.agent"
        minSdk = 30
        targetSdk = 35
        versionCode = 3
        versionName = "0.3.0"
        ndk {
            abiFilters += "arm64-v8a"
        }
    }

    androidResources {
        noCompress += "onnx"
        noCompress += "bin"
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

    testOptions {
        unitTests.isIncludeAndroidResources = true
        unitTests.all {
            it.systemProperty("robolectric.dependency.repo.url", "https://repo.maven.apache.org/maven2")
            it.jvmArgs("-Duser.home=${System.getProperty("user.home")}")
            System.getProperty("omni.screenshot.dir")?.let { dir ->
                it.systemProperty("omni.screenshot.dir", dir)
            }
        }
    }

    buildFeatures {
        viewBinding = true
    }
}

dependencies {
    implementation("androidx.core:core-ktx:1.13.1")
    implementation("androidx.appcompat:appcompat:1.7.0")
    implementation("com.google.android.material:material:1.12.0")
    implementation("androidx.activity:activity-ktx:1.9.1")
    implementation("androidx.lifecycle:lifecycle-runtime-ktx:2.8.4")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.8.1")
    implementation("com.squareup.okhttp3:okhttp:4.12.0")
    // 纯 QR 解码：无 GMS、无网络、无相机框架依赖（t0145 免口令扫码配对）。
    implementation("com.google.zxing:core:3.5.3")
    testImplementation("junit:junit:4.13.2")
    testImplementation("org.robolectric:robolectric:4.14.1")
}

// t0119: 内置离线 Paraformer 模型资产必须随 APK 打包；缺失时在打包阶段显式失败并给出拉取指引。
val asrModelAsset = layout.projectDirectory.file("src/main/assets/asr/model.int8.onnx")
val asrTokensAsset = layout.projectDirectory.file("src/main/assets/asr/tokens.txt")
val asrJniDir = layout.projectDirectory.dir("src/main/jniLibs/arm64-v8a")
val asrJniFiles = listOf(
    "libonnxruntime.so",
    "libsherpa-onnx-jni.so",
    "libsherpa-onnx-c-api.so",
    "libsherpa-onnx-cxx-api.so",
)
tasks.register("verifyAsrAssets") {
    doLast {
        val missingAssets = listOf(asrModelAsset, asrTokensAsset).filterNot { it.asFile.isFile }
        val missingJni = asrJniFiles.filterNot { asrJniDir.file(it).asFile.isFile }
        if (missingAssets.isNotEmpty() || missingJni.isNotEmpty()) {
            throw GradleException(
                "缺少内置离线语音模型资产或 JNI 库：" +
                    (missingAssets.map { it.asFile.path } + missingJni.map { asrJniDir.file(it).asFile.path })
                        .joinToString() +
                    "；请先运行 python3 scripts/fetch_asr_models.py",
            )
        }
    }
}
// 只挂在 APK 打包任务上；isIncludeAndroidResources 会让 JVM 单测依赖 merge*Assets，
// 不能把缺模型错误提前到单测门禁（AC-0004 要求未拉取模型时单测仍可通过）。
tasks.matching { it.name == "packageDebug" || it.name == "packageRelease" }.configureEach {
    dependsOn("verifyAsrAssets")
}

// t0126: APK 必须内置当前配套 ESP32-S3 合一固件；缺失或 SHA-256 不符时在打包阶段显式失败。
val bundledFirmwareDir = layout.projectDirectory.dir("src/main/assets/firmware")
val firmwareAssetScript = rootProject.projectDir.parentFile.resolve("scripts/sync_firmware_asset.py")
tasks.register("verifyBundledFirmware") {
    val outputDir = bundledFirmwareDir.asFile
    doLast {
        val execution = providers.exec {
            commandLine("python3", firmwareAssetScript.absolutePath, "--check", "--output", outputDir.absolutePath)
            isIgnoreExitValue = true
        }
        val result = execution.result.get()
        if (result.exitValue != 0) {
            val detail = execution.standardOutput.asText.get() + execution.standardError.asText.get()
            throw GradleException(
                "内置配套固件资产缺失或校验失败，已阻断 APK 打包：\n$detail\n" +
                    "请先运行 ./src/firmware/build.sh，再运行 python3 scripts/sync_firmware_asset.py",
            )
        }
    }
}
tasks.matching { it.name == "packageDebug" || it.name == "packageRelease" }.configureEach {
    dependsOn("verifyBundledFirmware")
}
