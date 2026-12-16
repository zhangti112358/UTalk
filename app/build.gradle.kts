import java.util.Properties

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
}

// secrets.properties 已被 Git 忽略，其中的服务密钥仅注入 Debug APK。
val secrets = Properties().apply {
    val f = rootProject.file("secrets.properties")
    if (f.exists()) f.inputStream().use { load(it) }
}
val localConfigJson = secrets.stringPropertyNames()
    .joinToString(",", "{", "}") { name ->
        val value = secrets.getProperty(name).orEmpty()
            .replace("\\", "\\\\")
            .replace("\"", "\\\"")
        "\"$name\":\"$value\""
    }

android {
    namespace = "com.zhangti.utalk"
    compileSdk {
        version = release(36) {
            minorApiLevel = 1
        }
    }

    defaultConfig {
        applicationId = "com.zhangti.utalk"
        minSdk = 28
        targetSdk = 36
        versionCode = 1
        versionName = "1.0"

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    buildTypes {
        debug {
            // 沿用原 applicationId 和调试签名，方便覆盖安装并保留已有设置和对话。
            buildConfigField(
                "String",
                "LOCAL_CONFIG_JSON",
                "\"${localConfigJson.replace("\\", "\\\\").replace("\"", "\\\"")}\""
            )
        }
        release {
            // 后缀只改变安装包的 applicationId，源码目录和 namespace 共用。
            // 两版可同机安装，各自保存设置和历史。发布版用户在 App 设置中填写服务密钥。
            applicationIdSuffix = ".release"
            buildConfigField("String", "LOCAL_CONFIG_JSON", "\"{}\"")
            // GitHub 发布：在 Android Studio 选择 Generate Signed Bundle / APK → APK → release。
            // 首次创建并备份签名密钥库（.jks）和密码，仅上传签名后的 APK。
            // 后续更新沿用同一 applicationId 和签名密钥，并递增 versionCode。
            optimization {
                enable = false
            }
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_11
        targetCompatibility = JavaVersion.VERSION_11
    }
    packaging.resources.merges += setOf("META-INF/LICENSE.md", "META-INF/NOTICE.md")
    buildFeatures {
        compose = true
        buildConfig = true
    }
    testOptions {
        // JVM 单测里访问 android.util.Log 等 stub 时静默返回，而不是抛异常
        unitTests.isReturnDefaultValues = true
    }
    // onnx 模型不压缩，便于直接读取
    androidResources {
        noCompress += "onnx"
    }
}

dependencies {
    implementation("com.sun.mail:android-mail:1.6.7")
    implementation("com.sun.mail:android-activation:1.6.7")
    implementation("com.amap.api:3dmap-location-search:11.3.100_loc11.3.101_sea9.8.1")
    implementation(libs.camera.core)
    implementation(libs.camera.camera2)
    implementation(libs.camera.lifecycle)
    implementation(libs.camera.view)
    implementation(libs.androidx.appcompat)
    implementation(libs.androidx.core.ktx)
    implementation(libs.material)
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.activity.compose)
    // Silero VAD 推理引擎（speech/vad）
    implementation(libs.onnxruntime.android)
    // 豆包 ASR WebSocket 客户端（speech/asr）
    implementation(libs.okhttp)
    // MCP 协议类型与客户端（agent/tool 统一工具抽象 + 远程 MCP 调用）
    implementation(libs.mcp.kotlin.sdk.core)
    implementation(libs.mcp.kotlin.sdk.client)
    // OpenAI 兼容 LLM 客户端（agent/llm，DeepSeek 走 OpenAI 协议）
    implementation(libs.openai.java)
    // Ktor HTTP 引擎（MCP Streamable HTTP 传输需要，SDK 不内置引擎）
    implementation(libs.ktor.client.okhttp)
    // JVM 单测里 org.json 是 Android stub（keys() 返回 null），用真实实现替代
    testImplementation(libs.org.json)
    debugImplementation(libs.androidx.compose.ui.tooling)
    testImplementation(libs.junit)
    androidTestImplementation(libs.androidx.espresso.core)
    androidTestImplementation(libs.androidx.junit)
}
