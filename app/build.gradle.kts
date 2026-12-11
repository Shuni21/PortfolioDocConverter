plugins {
    alias(libs.plugins.android.application)
}

android {
    namespace = "ru.pdc.app"
    compileSdk {
        version = release(37)
    }

    defaultConfig {
        applicationId = "ru.pdc.app"
        minSdk = 28
        targetSdk = 37
        versionCode = 2
        versionName = "1.0"

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    buildTypes {
        release {
            optimization {
                enable = false
            }
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_11
        targetCompatibility = JavaVersion.VERSION_11
    }
}

dependencies {
    implementation(libs.androidx.activity.ktx)
    implementation(libs.androidx.appcompat)
    implementation(libs.androidx.constraintlayout)
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.core.splashscreen)
    implementation(libs.material)

    // Локальная конвертация DOCX -> PDF (Apache POI + iText, офлайн)
    implementation(libs.poi.ooxml)
    implementation(libs.itext.kernel) {
        exclude(group = "xml-apis", module = "xml-apis")
    }
    implementation(libs.itext.io) {
        exclude(group = "xml-apis", module = "xml-apis")
    }
    implementation(libs.itext.layout) {
        exclude(group = "xml-apis", module = "xml-apis")
    }
    // Страховка: на Android нет javax.xml.stream (нужен XmlBeans/POI)
    implementation(libs.stax.api)

    testImplementation(libs.junit)
    androidTestImplementation(libs.androidx.espresso.core)
    androidTestImplementation(libs.androidx.junit)
}
