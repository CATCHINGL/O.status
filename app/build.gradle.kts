plugins { id("com.android.application"); id("org.jetbrains.kotlin.android") }
android {
 buildFeatures { aidl = true }
 namespace="com.catch7ng.ostatus"
 androidResources { generateLocaleConfig = true }
 compileSdk=35
 defaultConfig {
  applicationId="com.catch7ng.ostatus"
  resourceConfigurations += listOf("en", "b+zh+Hans", "b+zh+Hant", "ko")
  minSdk=29
  targetSdk=35
  versionCode = 55
  versionName = "3.0.12-beta"
 }
 compileOptions {
  sourceCompatibility=JavaVersion.VERSION_17
  targetCompatibility=JavaVersion.VERSION_17
 }
 kotlinOptions { jvmTarget="17" }
 lint {
  checkReleaseBuilds = false
 }
}
dependencies {
 implementation("dev.rikka.shizuku:api:13.1.5")
 implementation("dev.rikka.shizuku:provider:13.1.5")
 implementation("androidx.core:core-ktx:1.15.0")
 implementation("androidx.appcompat:appcompat:1.7.0")
}
