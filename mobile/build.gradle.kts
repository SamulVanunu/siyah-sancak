import java.util.Properties

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.compose)
}

// Telefon/tablet uygulaması. TV uygulamasıyla tüm grafiği ve rota gövdesini
// :app-common üzerinden paylaşır; :app modülüne bağımlılığı yoktur.
//
// Yan yükleme için release imzası: keystore.properties varsa kullanılır,
// yoksa release derlemesi imzasız kalır (ör. CI'da yalnızca derleme).
// :app ile aynı anahtar kullanılır.
val keystoreProperties = Properties().apply {
    val file = rootProject.file("keystore.properties")
    if (file.exists()) {
        file.inputStream().use { load(it) }
    }
}
val hasReleaseSigning = keystoreProperties.getProperty("storeFile").isNullOrBlank().not()

android {
    namespace = "com.siyahsancak.player"
    compileSdk = 36

    defaultConfig {
        applicationId = "com.siyahsancak.player"
        minSdk = 23
        // Platform hedefi güncel tutulur: yeni Android sürümlerinin arka plan
        // kısıtlarına uymayan sürüm zamanla çalışmaz hâle gelir.
        targetSdk = 36
        // Yeni marka, yeni paket: sürüm sayacı baştan başlar.
        versionCode = 1
        versionName = "1.0"
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    signingConfigs {
        if (hasReleaseSigning) {
            create("release") {
                storeFile = file(keystoreProperties.getProperty("storeFile"))
                storePassword = keystoreProperties.getProperty("storePassword")
                keyAlias = keystoreProperties.getProperty("keyAlias")
                keyPassword = keystoreProperties.getProperty("keyPassword")
            }
        }
    }

    buildTypes {
        release {
            // Tek dağıtım kanalı yan yükleme: APK kullanıcıya elle iniyor, bu
            // yüzden sürüm derlemesi küçültülmüş çıkar. R8 + kullanılmayan
            // kaynakların atılması yalnızca burada; kurallar proguard-rules.pro.
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro",
            )
            if (hasReleaseSigning) {
                signingConfig = signingConfigs.getByName("release")
            }
        }
    }

    // Tek dağıtım kanalı: kendi GitHub yayınımız. Çeşni yok — mağaza billing'i,
    // Pro kapısı ve çeşni bazlı manifest farkları kod tabanından kaldırıldı.

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_21
        targetCompatibility = JavaVersion.VERSION_21
        // Rehber saatleri, kayıt zamanlayıcısı ve güncelleme denetimi java.time
        // kullanıyor; bu API 26 öncesinde yok. Bildirilen minSdk 23 olduğu için
        // eksiği L8 desugaring kapatır — aksi hâlde Android 6/7 kutularda rehber
        // açılırken uygulama çöker.
        isCoreLibraryDesugaringEnabled = true
    }

    buildFeatures {
        compose = true
    }

    packaging {
        resources.excludes += "/META-INF/{AL2.0,LGPL2.1}"
        // Derleme artıkları: çalışma zamanında okunmaz (Kotlin yansıma veri
        // dosyaları, coroutine hata ayıklama probu, sürüm etiketleri).
        resources.excludes += "/kotlin/**"
        resources.excludes += "/DebugProbesKt.bin"
        resources.excludes += "/META-INF/*.version"
    }
}

kotlin {
    jvmToolchain(21)
}

dependencies {
    coreLibraryDesugaring(libs.desugar.jdk.libs)

    implementation(project(":app-common"))
    // NavHost her özellik ekranını doğrudan bağlar (TV'deki NovaNavHost'un
    // aynısı); bu yüzden özellik modülleri tek tek listelemek yerine burada
    // açıkça duruyor.
    implementation(project(":ui"))
    implementation(project(":feature:live"))
    implementation(project(":feature:player"))
    implementation(project(":feature:epg"))
    implementation(project(":feature:library"))
    implementation(project(":feature:recordings"))
    implementation(project(":feature:multiwall"))
    implementation(project(":feature:playlists"))
    implementation(project(":feature:settings"))
    implementation(project(":core:model"))
    implementation(project(":core:player"))
    implementation(project(":core:epg"))
    implementation(project(":core:recording"))
    implementation(project(":core:settings"))
    implementation(project(":core:sync"))
    // Güncelleme akışı dağıtım kanalının kendisi: sürüm GitHub'dan denetlenir,
    // APK indirilir ve sistem kurulum ekranına verilir.
    implementation(project(":core:update"))

    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.foundation)
    implementation(libs.androidx.navigation.compose)
    implementation(libs.androidx.paging.compose)
    implementation(libs.androidx.tv.material)
    // NovaApplication, WorkManager.Configuration.Provider uygular; süper tipin
    // görünür olması için burada da gerekli.
    implementation(libs.androidx.work.runtime.ktx)

    debugImplementation(libs.androidx.compose.ui.tooling)
    debugImplementation(libs.androidx.compose.ui.test.manifest)

    testImplementation(libs.junit)
}
