group = "com.kreiseck.sumup"
version = "1.0-SNAPSHOT"

// Tap to Pay auf Android nur mit Schalter je App; ohne ihn baut alles ohne SumUp-Zugang.
val tapToPay = (findProperty("kreiseckSumupTapToPay") as String?) == "true"
val ttpBenutzer = findProperty("kreiseckSumupTtpMavenUser") as String?
val ttpPasswort = findProperty("kreiseckSumupTtpMavenPassword") as String?
if (tapToPay && (ttpBenutzer.isNullOrEmpty() || ttpPasswort.isNullOrEmpty())) {
    throw GradleException(
        "kreiseckSumupTapToPay=true braucht die Properties kreiseckSumupTtpMavenUser und kreiseckSumupTtpMavenPassword"
    )
}

buildscript {
    val kotlinVersion = "2.3.20"
    repositories {
        google()
        mavenCentral()
    }

    dependencies {
        classpath("com.android.tools.build:gradle:9.0.1")
        classpath("org.jetbrains.kotlin:kotlin-gradle-plugin:$kotlinVersion")
    }
}

allprojects {
    repositories {
        google()
        mavenCentral()
        maven { url = uri("https://maven.sumup.com/releases") }
        if (tapToPay) {
            maven {
                url = uri("https://tap-to-pay-sdk.fleet.live.sumup.net/")
                credentials {
                    username = ttpBenutzer
                    password = ttpPasswort
                }
                content {
                    includeGroup("com.sumup.tap-to-pay")
                    includeGroup("ca.amadis.agnos")
                }
            }
        }
    }
}

plugins {
    id("com.android.library")
}

android {
    namespace = "com.kreiseck.sumup"

    compileSdk = 36

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
        if (tapToPay) isCoreLibraryDesugaringEnabled = true
    }

    sourceSets {
        getByName("main") {
            java.srcDirs("src/main/kotlin", if (tapToPay) "src/mitTapToPay/kotlin" else "src/ohneTapToPay/kotlin")
            if (tapToPay) manifest.srcFile("src/mitTapToPay/AndroidManifest.xml")
        }
        getByName("test") {
            java.srcDirs("src/test/kotlin")
        }
    }

    defaultConfig {
        minSdk = 26
        if (tapToPay) consumerProguardFiles("proguard-tap-to-pay.pro")
    }

    testOptions {
        unitTests {
            isIncludeAndroidResources = true
            all {
                it.outputs.upToDateWhen { false }

                it.testLogging {
                    events("passed", "skipped", "failed", "standardOut", "standardError")
                    showStandardStreams = true
                }
            }
        }
    }
}

kotlin {
    compilerOptions {
        jvmTarget = org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17
    }
}

dependencies {
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.10.2")
    implementation("androidx.startup:startup-runtime:1.2.0")
    // Das SumUp-SDK; die App braucht dazu die Compose-BOM und Desugaring (siehe README).
    implementation(platform("androidx.compose:compose-bom:2024.09.00"))
    implementation("com.sumup:merchant-sdk:6.0.0")
    // Das SDK ruft den Standortdienst auf, bringt ihn aber nicht mit: ohne ihn
    // stürzt das Anmeldefenster ab, sobald die App die Standortfreigabe hat.
    implementation("com.google.android.gms:play-services-location:21.3.0")
    if (tapToPay) {
        // Tap to Pay; Fassung nur mit Gerätetest heben.
        implementation("com.sumup.tap-to-pay:utopia-sdk:1.1.7")
        coreLibraryDesugaring("com.android.tools:desugar_jdk_libs:2.1.5")
    }
    testImplementation("junit:junit:4.13.2")
    testImplementation("org.robolectric:robolectric:4.14.1")
    testImplementation("androidx.test:core:1.6.1")
    testImplementation("org.jetbrains.kotlinx:kotlinx-coroutines-test:1.10.2")
    testImplementation("org.mockito:mockito-core:5.0.0")
}
