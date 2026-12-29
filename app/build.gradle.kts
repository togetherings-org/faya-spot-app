plugins {
    id("com.android.application")
}

// VERSION holds the version, as in our other repositories. 1.2.3 becomes version code 10203: each release's
// must be higher than the last one's, so the second and third numbers stop at 99.
val appVersion = rootProject.file("VERSION").readText().trim()
val appVersionCode = appVersion.split(".").map { it.toInt() }.let { (major, minor, patch) ->
    require(minor in 0..99 && patch in 0..99) { "VERSION's second and third numbers stop at 99: $appVersion" }
    major * 10000 + minor * 100 + patch
}

android {
    namespace = "spot.faya.app"
    compileSdk = 36
    // Named, so that everyone who builds a release gets the same file (docs/releases.md).
    buildToolsVersion = "36.0.0"
    // The app is plain Java with no libraries, which keeps it small and quick on old phones.
    enableKotlin = false
    buildFeatures {
        resValues = true
    }

    defaultConfig {
        // The app's permanent ID. It can't change once people have the app (docs/releases.md).
        applicationId = "spot.faya.app"
        minSdk = 24
        // 37 needs the "local network" permission first (docs/design.md).
        targetSdk = 36
        versionCode = appVersionCode
        versionName = appVersion
    }

    signingConfigs {
        // For test builds only. This key is public on purpose, and its password is in this file, so that every
        // test build can update the last one. Releases have their own key, which is never in this repository.
        getByName("debug") {
            storeFile = rootProject.file("signing/test-builds.p12")
            storeType = "pkcs12"
            storePassword = "public-test-key"
            keyAlias = "test"
            keyPassword = "public-test-key"
        }
    }

    buildTypes {
        debug {
            // Its own ID and name, so a test build and the real app can be on one phone.
            applicationIdSuffix = ".test"
            versionNameSuffix = "-test"
            // The emulators' Wi-Fi has a name of its own, which the Connect button must look for there (check.yml).
            providers.gradleProperty("wifiName").orNull?.let { resValue("string", "wifi_name", it) }
        }
        release {
            // Not signed here: the Release workflow signs it (docs/releases.md).
            isMinifyEnabled = false
            // Keeps the file the same whichever copy of the repository it's built from.
            vcsInfo.include = false
        }
    }

    // A list of the build's parts that only Google can read. F-Droid doesn't take apps that have it.
    dependenciesInfo {
        includeInApk = false
        includeInBundle = false
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    lint {
        warningsAsErrors = true
        textReport = true
        // Newer versions are Dependabot's job, and the newest targetSdk is a decision (above).
        // The screens' own backgrounds follow a change of theme while the app is open, so they stay (Overdraw).
        disable += setOf("Overdraw", "OldTargetApi", "GradleDependency", "AndroidGradlePluginVersion", "NewerVersionAvailable")
    }
}

dependencies {
    testImplementation("junit:junit:4.13.2")
}
