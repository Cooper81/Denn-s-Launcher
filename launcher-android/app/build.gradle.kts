import java.util.Properties

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

android {
    namespace = "de.denn.launcher"
    compileSdk = 34

    defaultConfig {
        applicationId = "de.denn.launcher"
        minSdk = 22          // Fire OS 5+
        targetSdk = 30       // bewusst 30: keine Scoped-Storage-Hürden auf Fire OS 7/8
        versionCode = 6
        versionName = "1.5.0"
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
    implementation("androidx.recyclerview:recyclerview:1.3.2")
}
