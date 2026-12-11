import java.util.Properties

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

/**
 * t0150：`bridge`（电脑控制极简端）与 `standalone`（独立语音助手）双构建变体。
 * 资产与 JNI 分别放在 `src/<flavor>/assets|jniLibs`，由源集天然物理隔离：
 * bridge 不打包离线 ASR 模型与 sherpa-onnx/onnxruntime，也不声明麦克风权限。
 */
android {
    namespace = "com.obot.app"
    compileSdk = 35

    defaultConfig {
        applicationId = "com.obot.app"
        minSdk = 30
        targetSdk = 35
        versionCode = 3
        versionName = "0.3.0"
        ndk {
            abiFilters += "arm64-v8a"
        }
    }

    flavorDimensions += "edition"
    productFlavors {
        create("bridge") {
            dimension = "edition"
            buildConfigField("String", "EDITION", "\"bridge\"")
        }
        create("standalone") {
            dimension = "edition"
            buildConfigField("String", "EDITION", "\"standalone\"")
        }
    }

    androidResources {
        noCompress += "onnx"
        noCompress += "bin"
    }





    /**
     * 正式签名仅从环境变量或 `local.properties` 注入，密钥永不入库。
     * 四项缺任意一项即保持未签名 Release 产出，并打印明确的注入方式。
     */
    val localProperties = Properties().apply {
        val file = rootProject.file("local.properties")
        if (file.isFile) {
            file.inputStream().use { load(it) }
        }
    }
    fun releaseValue(envName: String, propertyName: String): String? =
        System.getenv(envName)?.trim()?.takeIf { it.isNotEmpty() }
            ?: localProperties.getProperty(propertyName)?.trim()?.takeIf { it.isNotEmpty() }

    val releaseStoreFileRaw = releaseValue("OBOT_RELEASE_STORE_FILE", "obot.release.storeFile")
    val releaseStorePassword = releaseValue("OBOT_RELEASE_STORE_PASSWORD", "obot.release.storePassword")
    val releaseKeyAlias = releaseValue("OBOT_RELEASE_KEY_ALIAS", "obot.release.keyAlias")
    val releaseKeyPassword = releaseValue("OBOT_RELEASE_KEY_PASSWORD", "obot.release.keyPassword")
    val releaseStoreFile = releaseStoreFileRaw?.let { raw ->
        val candidate = file(raw)
        if (candidate.isAbsolute) candidate else rootProject.projectDir.parentFile.resolve(raw)
    }
    val releaseSigningReady = releaseStoreFile?.isFile == true &&
        !releaseStorePassword.isNullOrBlank() &&
        !releaseKeyAlias.isNullOrBlank() &&
        !releaseKeyPassword.isNullOrBlank()

    signingConfigs {
        if (releaseSigningReady) {
            create("release") {
                storeFile = releaseStoreFile
                storePassword = releaseStorePassword
                keyAlias = releaseKeyAlias
                keyPassword = releaseKeyPassword
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = false
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
            if (releaseSigningReady) {
                signingConfig = signingConfigs.getByName("release")
            } else {
                logger.lifecycle(
                    "未提供 Release 签名材料：产出未签名 APK。请用环境变量 " +
                        "OBOT_RELEASE_STORE_FILE / OBOT_RELEASE_STORE_PASSWORD / " +
                        "OBOT_RELEASE_KEY_ALIAS / OBOT_RELEASE_KEY_PASSWORD，或 local.properties 的 " +
                        "obot.release.storeFile / storePassword / keyAlias / keyPassword 注入。",
                )
            }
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
            it.jvmArgs("-Duser.home=${System.getProperty("user.home")}", "--add-opens", "java.base/java.io=ALL-UNNAMED")
            System.getProperty("obot.screenshot.dir")?.let { dir ->
                it.systemProperty("obot.screenshot.dir", dir)
            }
        }
    }

    buildFeatures {
        viewBinding = true
        buildConfig = true
    }
}

// Android 11+ 默认把 dex 原样存储。只给 bridge 开压缩打包以守住 < 15 MiB 发布体积；
// standalone 保持 AGP 默认，避免本 task 无关地改变 117.89 MiB 既有包的安装/启动特性。
androidComponents {
    onVariants { variant ->
        if (variant.productFlavors.any { (_, flavorName) -> flavorName == "bridge" }) {
            variant.packaging.dex.useLegacyPackaging.set(true)
        }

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

// t0119 / t0150: 离线 ASR 模型与 sherpa-onnx JNI 只属于 standalone 源集；
// bridge 不引用也不校验它们，APK 内自然不含这些字节。
val standaloneAsrDir = layout.projectDirectory.dir("src/standalone/assets/asr")
val standaloneJniDir = layout.projectDirectory.dir("src/standalone/jniLibs/arm64-v8a")
val asrJniFiles = listOf(
    "libonnxruntime.so",
    "libsherpa-onnx-jni.so",
    "libsherpa-onnx-c-api.so",
    "libsherpa-onnx-cxx-api.so",
)
tasks.register("verifyAsrAssets") {
    doLast {
        // t0176 起模型不随包（运行时下载），构建期只校验仍内置的 tokens 与 JNI。
        val missingAssets = listOf("tokens.txt")
            .map { standaloneAsrDir.file(it).asFile }
            .filterNot { it.isFile }
        val missingJni = asrJniFiles.map { standaloneJniDir.file(it).asFile }.filterNot { it.isFile }
        if (missingAssets.isNotEmpty() || missingJni.isNotEmpty()) {
            throw GradleException(
                "缺少 standalone 内置 tokens 资产或 JNI 库：" +
                    (missingAssets.map { it.path } + missingJni.map { it.path }).joinToString() +
                    "；请先运行 python3 scripts/fetch_asr_models.py",
            )
        }
    }
}

// t0126 / t0150: 每个变体只内置自己的配套固件；bridge 要求 t0144 的无麦 4MB 通用镜像。
val firmwareAssetScript = rootProject.projectDir.parentFile.resolve("scripts/sync_firmware_asset.py")
val bridgeFirmwareDir = layout.projectDirectory.dir("src/bridge/assets/firmware")
val standaloneFirmwareDir = layout.projectDirectory.dir("src/standalone/assets/firmware")
fun registerFirmwareVerification(taskName: String, outputDir: org.gradle.api.file.Directory, flashSize: String) {
    tasks.register(taskName) {
        val outputPath = outputDir.asFile.absolutePath
        doLast {
            val execution = providers.exec {
                commandLine(
                    "python3",
                    firmwareAssetScript.absolutePath,
                    "--check",
                    "--output",
                    outputPath,
                    "--flash-size",
                    flashSize,
                )
                isIgnoreExitValue = true
            }
            val result = execution.result.get()
            if (result.exitValue != 0) {
                val detail = execution.standardOutput.asText.get() + execution.standardError.asText.get()
                throw GradleException(
                    "内置配套固件资产缺失或校验失败（$taskName），已阻断 APK 打包：\n$detail\n" +
                        "请先运行 ./src/firmware/build.sh，再运行 python3 scripts/sync_firmware_asset.py " +
                        "--flash-size $flashSize --output $outputPath",
                )
            }
        }
    }
}
registerFirmwareVerification("verifyStandaloneBundledFirmware", standaloneFirmwareDir, "16M")
registerFirmwareVerification("verifyBridgeBundledFirmware", bridgeFirmwareDir, "4M")

fun registerApkArtifactsVerification(taskName: String, variant: String, edition: String) =
    tasks.register(taskName) {
        doLast {
            val projectRoot = rootProject.projectDir.parentFile
            val execution = providers.exec {
                commandLine(
                    "python3",
                    projectRoot.resolve("scripts/verify_apk_flavors.py").absolutePath,
                    "--build-dir",
                    layout.buildDirectory.get().asFile.absolutePath,
                    "--variant",
                    variant,
                    "--edition",
                    edition,
                )
                isIgnoreExitValue = true
            }
            val result = execution.result.get()
            val detail = execution.standardOutput.asText.get() + execution.standardError.asText.get()
            if (result.exitValue != 0) {
                throw GradleException("$edition APK 结构/体积门禁未通过（$variant）：\n$detail")
            }
            logger.lifecycle(detail.trim())
        }
    }

val verifyBridgeDebugArtifacts = registerApkArtifactsVerification(
    "verifyBridgeDebugArtifacts",
    "bridgeDebug",
    "bridge",
)
val verifyBridgeReleaseArtifacts = registerApkArtifactsVerification(
    "verifyBridgeReleaseArtifacts",
    "bridgeRelease",
    "bridge",
)
val verifyStandaloneDebugArtifacts = registerApkArtifactsVerification(
    "verifyStandaloneDebugArtifacts",
    "standaloneDebug",
    "standalone",
)

tasks.matching {
    it.name in setOf(
        "packageStandaloneDebug",
        "packageStandaloneRelease",
    )
}.configureEach {
    dependsOn("verifyAsrAssets", "verifyStandaloneBundledFirmware")
}
tasks.matching { it.name == "packageStandaloneDebug" }.configureEach {
    finalizedBy(verifyStandaloneDebugArtifacts)
}

val verifyStandaloneReleaseArtifacts = registerApkArtifactsVerification(
    "verifyStandaloneReleaseArtifacts",
    "standaloneRelease",
    "standalone",
)
tasks.matching { it.name == "packageStandaloneRelease" }.configureEach {
    finalizedBy(verifyStandaloneReleaseArtifacts)
}

// t0176：模型不进包的强制层——合并产物中删除模型文件（fetch 落点 modelsrc 为第一层，产物门禁为第三层），
// 残留/软链进 assets 的模型文件也不能进 APK；bridge 无此文件、无操作。
tasks.matching { it.name == "mergeStandaloneDebugAssets" || it.name == "mergeStandaloneReleaseAssets" }
    .configureEach {
        doLast {
            val variantDir = name.removePrefix("merge").removeSuffix("Assets")
                .replaceFirstChar { it.lowercase() }
            val modelFile = layout.buildDirectory
                .file("intermediates/assets/$variantDir/$name/asr/model.int8.onnx").get().asFile
            if (modelFile.exists()) {
                modelFile.delete()
            }
        }
    }

tasks.matching { it.name == "packageBridgeDebug" }.configureEach {
    dependsOn("verifyBridgeBundledFirmware")
    finalizedBy(verifyBridgeDebugArtifacts)
}

tasks.matching { it.name == "packageBridgeRelease" }.configureEach {
    dependsOn("verifyBridgeBundledFirmware")
    finalizedBy(verifyBridgeReleaseArtifacts)
}
