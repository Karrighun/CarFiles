plugins { id("com.android.application"); id("org.jetbrains.kotlin.android") }

// Постоянный ключ подписи. Без него каждая сборка в CI подписывалась новым случайным debug-ключом,
// и новый APK не устанавливался поверх предыдущего («Приложение не установлено»).
// Если заданы переменные окружения (в CI — GitHub Secrets), используется личный ключ; иначе — общий
// отладочный ключ carfiles-debug.p12 из репозитория (пароль «android», как у стандартного debug-ключа Android).
// Он публичный и годится только для тестовых сборок.
val stableKeystore = System.getenv("CARFILES_KEYSTORE")?.let(::file)?.takeIf { it.exists() }
val repoDebugKeystore = file("carfiles-debug.p12")

android {
    namespace = "dev.carfiles"
    compileSdk = 35
    defaultConfig { applicationId = "dev.carfiles"; minSdk = 30; targetSdk = 35; versionCode = 10; versionName = "0.7.0" }
    signingConfigs {
        if (stableKeystore != null) create("stable") {
            storeFile = stableKeystore
            storePassword = System.getenv("CARFILES_KEYSTORE_PASSWORD")
            keyAlias = System.getenv("CARFILES_KEY_ALIAS")
            keyPassword = System.getenv("CARFILES_KEY_PASSWORD")
        } else if (repoDebugKeystore.exists()) create("stable") {
            storeFile = repoDebugKeystore
            storeType = "pkcs12"
            storePassword = "android"
            keyAlias = "carfiles-debug"
            keyPassword = "android"
        }
    }
    buildTypes {
        getByName("debug") { signingConfigs.findByName("stable")?.let { signingConfig = it } }
    }
    compileOptions { sourceCompatibility = JavaVersion.VERSION_17; targetCompatibility = JavaVersion.VERSION_17 }
    kotlinOptions { jvmTarget = "17" }
}
dependencies {
    implementation("androidx.activity:activity-ktx:1.10.1")
    implementation("androidx.car.app:app:1.7.0")
    implementation("androidx.lifecycle:lifecycle-common:2.8.7")
    implementation("androidx.media3:media3-exoplayer:1.6.1")
    implementation("androidx.media3:media3-session:1.6.1")
    implementation("androidx.media3:media3-ui:1.6.1")
    testImplementation("junit:junit:4.13.2")
}
