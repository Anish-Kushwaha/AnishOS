plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}
android {
    namespace = "com.anishexperiments.anishos.phone"
    compileSdk = 35
    defaultConfig {
        applicationId = "com.anishexperiments.anishos"
        minSdk = 26
        targetSdk = 35
        versionCode = 21
        versionName = "2.1.0"
        buildConfigField("String", "SUPABASE_URL", "\"https://nueripsuvrfhylenqumi.supabase.co\"")
        buildConfigField("String", "SUPABASE_PUBLISHABLE_KEY", "\"sb_publishable_u0cOgR-3RY00zTnLrzuhEQ_ocVurxcV\"")
    }
    buildFeatures { buildConfig = true }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions { jvmTarget = "17" }
}
dependencies {
    implementation(project(":core-protocol"))
    implementation(project(":core-kernel"))
    implementation(project(":core-secops"))
    implementation("com.google.android.gms:play-services-wearable:20.0.1")
}
