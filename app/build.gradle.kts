plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}
android {
    namespace = "xyz.aevorin.faridtili"
    compileSdk = 35
    defaultConfig {
        applicationId = "xyz.aevorin.faridtili"
        minSdk = 24
        targetSdk = 35
        versionCode = System.getenv("VERSION")?.toInt() ?: 5
        versionName = versionCode.toString()
        val config = mapOf(
            "SUPABASE_URL" to "https://qxyrvtenyngnvqtssdvb.supabase.co",
            "SUPABASE_KEY" to "sb_publishable_MOjd_QlnsvEdisj5SOLsKA_leDyjf70",
            "TURNSTILE_SITE_KEY" to "0x4AAAAAAHDBvXXjwofEq9PO"
        )
        for ((key, fallback) in config) {
            val value = System.getenv(key).takeUnless { it.isNullOrBlank() }
                ?: providers.gradleProperty(key).orNull ?: fallback
            buildConfigField("String", key, "\"${value.trim().trimEnd('/')}\"")
        }
        buildConfigField("String", "REPO", "\"${System.getenv("GITHUB_REPOSITORY") ?: ""}\"")
    }
    buildFeatures { buildConfig = true }
    signingConfigs {
        create("release") {
            System.getenv("KEYSTORE_FILE")?.let { storeFile = file(it) }
            storePassword = System.getenv("KEYSTORE_PASSWORD")
            keyAlias = System.getenv("KEY_ALIAS")
            keyPassword = System.getenv("KEYSTORE_PASSWORD")
        }
    }
    buildTypes { getByName("release") { signingConfig = signingConfigs.getByName("release") } }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions { jvmTarget = "17" }
}
