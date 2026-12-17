import java.util.Properties

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

android {
    namespace = "de.denn.manager"
    compileSdk = 34

    defaultConfig {
        applicationId = "de.denn.manager"
        minSdk = 24
        targetSdk = 30       // bewusst 30: keine Scoped-Storage-Hürden auf Fire OS 7/8
        versionCode = 4
        versionName = "1.3.0"
    }

    // Eigener Signaturschlüssel: ../signing/keystore.properties (siehe signing/LIES-MICH.txt)
    val ksProps = Properties()
    val ksFile = rootProject.file("../signing/keystore.properties")
    if (ksFile.exists()) ksFile.inputStream().use { ksProps.load(it) }

    signingConfigs {
        if (ksFile.exists()) {
            create("release") {
                storeFile = rootProject.file("../signing/" + ksProps.getProperty("storeFile").substringAfterLast('/'))
                storePassword = ksProps.getProperty("storePassword")
                keyAlias = ksProps.getProperty("keyAlias")
                keyPassword = ksProps.getProperty("keyPassword")
            }
        }
    }

    sourceSets["main"].java.srcDir("../../shared/java")   // Selbst-Update für beide Apps

    buildTypes {
        release {
            isMinifyEnabled = false
            signingConfig = if (ksFile.exists()) signingConfigs.getByName("release")
                            else signingConfigs.getByName("debug")
        }
    }
    lint {
        // targetSdk 30 ist bewusst gewählt (Fire OS); die Play-Store-Mindestvorgabe gilt hier nicht
        disable += "ExpiredTargetSdkVersion"
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions { jvmTarget = "17" }
}

dependencies {
    implementation("dev.mobile:dadb:1.2.10")
    implementation("androidx.core:core:1.12.0")
    implementation("androidx.recyclerview:recyclerview:1.3.2")
}
