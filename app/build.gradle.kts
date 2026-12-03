plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

fun localConfig(name: String): String {
    val value = providers.environmentVariable(name).orElse("").get()
    return "\"" + value.replace("\\", "\\\\").replace("\"", "\\\"")
        .replace("\r", "\\r").replace("\n", "\\n").replace("\t", "\\t") + "\""
}

android {
    namespace = "com.water.widget.plugin.xiqueer"
    compileSdk = 36
    buildToolsVersion = "36.0.0"

    defaultConfig {
        applicationId = "com.water.widget.plugin.xiqueer"
        minSdk = 33
        targetSdk = 35
        versionCode = 16
        versionName = "2.0.5"
        buildConfigField("String", "XQ_ENVELOPE_KEY", localConfig("XQ_ENVELOPE_KEY"))
        buildConfigField("String", "XQ_RESPONSE_KEY", localConfig("XQ_RESPONSE_KEY"))
        buildConfigField("String", "XQ_RESPONSE_IV", localConfig("XQ_RESPONSE_IV"))
        buildConfigField("String", "XQ_ENCRYPTED_SECRET", localConfig("XQ_ENCRYPTED_SECRET"))
    }

    signingConfigs {
        getByName("debug") {
            enableV1Signing = true
            enableV2Signing = true
        }
        create("release") {
            System.getenv("XQ_KEYSTORE")?.takeIf { it.isNotBlank() }?.let { storeFile = file(it) }
            storePassword = System.getenv("XQ_KEYSTORE_PASSWORD")
            keyAlias = System.getenv("XQ_KEY_ALIAS")
            keyPassword = System.getenv("XQ_KEY_PASSWORD")
            enableV1Signing = true
            enableV2Signing = true
        }
    }

    buildTypes {
        release {
            // 插件需要能被宿主按类名反射/绑定，不能混淆到改包名
            isMinifyEnabled = false
            signingConfig = signingConfigs.getByName("release")
        }
    }

    buildFeatures {
        aidl = true
        buildConfig = true
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}

kotlin {
    compilerOptions {
        jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17)
    }
}

dependencies {
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.10.2")
    testImplementation("junit:junit:4.13.2")
    testImplementation("org.json:json:20250517")
    testImplementation("org.jetbrains.kotlinx:kotlinx-coroutines-test:1.10.2")
}

tasks.withType<Test>().configureEach {
    testLogging {
        events("passed", "failed", "skipped")
    }
}
