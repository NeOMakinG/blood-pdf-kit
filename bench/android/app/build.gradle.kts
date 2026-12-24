plugins { id("com.android.application"); id("org.jetbrains.kotlin.android") }
android {
    namespace = "dev.bloodkit.bench"
    compileSdk = 35
    defaultConfig { applicationId = "dev.bloodkit.bench"; minSdk = 26; targetSdk = 35; testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner" }
    flavorDimensions += "engine"
    productFlavors { create("platform") { dimension = "engine" }; create("pdfium") { dimension = "engine" } }
    buildTypes { release { isMinifyEnabled = true; signingConfig = signingConfigs.getByName("debug") } }
    compileOptions { sourceCompatibility = JavaVersion.VERSION_17; targetCompatibility = JavaVersion.VERSION_17 }
    kotlinOptions { jvmTarget = "17" }

}
dependencies {
    "pdfiumImplementation"("io.legere:pdfiumandroid:1.0.32")
    androidTestImplementation("androidx.test.ext:junit:1.2.1")
    androidTestImplementation("androidx.test:runner:1.6.2")
}
