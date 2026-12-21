import java.util.Properties

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
}

android {
    namespace = "pk.aqibmediacentre"
    compileSdk = 35
    defaultConfig {
        applicationId = "pk.aqibmediacentre"
        minSdk = 26
        targetSdk = 35
        versionCode = 10
        versionName = "5.5.0"

        val props = Properties()
        val localProps = rootProject.file("local.properties")
        if (localProps.exists()) localProps.inputStream().use { stream -> props.load(stream) }

        val supabaseUrl = props.getProperty("SUPABASE_URL", System.getenv("SUPABASE_URL") ?: "https://gzmriloxmeyatzvappdm.supabase.co")
        val supabaseKey = props.getProperty("SUPABASE_ANON_KEY", System.getenv("SUPABASE_PUBLISHABLE_KEY") ?: "sb_publishable_jENm5elNLMFtOSg7-OmSug_s7fY6VDB")
        fun quoted(value: String) = "\"" + value.replace("\\", "\\\\").replace("\"", "\\\"") + "\""
        buildConfigField("String", "SUPABASE_URL", quoted(supabaseUrl))
        buildConfigField("String", "SUPABASE_ANON_KEY", quoted(supabaseKey))
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions { jvmTarget = "17" }
    buildFeatures { compose = true; buildConfig = true }
}
dependencies {
    implementation(platform("androidx.compose:compose-bom:2024.12.01"))
    implementation("androidx.activity:activity-compose:1.10.0")
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.ui:ui-tooling-preview")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.8.7")
    debugImplementation("androidx.compose.ui:ui-tooling")
}
