plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.kotlin.serialization)
    alias(libs.plugins.ksp)
}

// Version lue dans VERSION (racine). versionCode croissant avec la version
// (2.0.0 -> 2000000), toujours au-dessus des codes de la v1 : la mise à jour
// s'installe par-dessus. Jamais le numéro de run de la CI.
val appVersion = rootProject.file("VERSION").readText().trim()
val versionParts = Regex("""(\d+)\.(\d+)\.(\d+)""").matchEntire(appVersion)?.destructured?.toList()
    ?.map { it.toInt() }
    ?: throw GradleException("VERSION « $appVersion » invalide : format attendu X.Y.Z")
val (versionMajor, versionMinor, versionPatch) = versionParts
if (versionMajor > 2100 || versionMinor > 999 || versionPatch > 999) {
    throw GradleException("VERSION $appVersion : versionCode impossible (majeur ≤ 2100, mineur et patch ≤ 999)")
}
val appVersionCode = versionMajor * 1_000_000 + versionMinor * 1_000 + versionPatch

// Signature release depuis l'environnement (CI : secret ANDROID_KEYSTORE_BASE64
// décodé en fichier). Sans keystore ou variables, assembleRelease produit un
// APK non signé (normal en local).
val releaseKeystore = file(System.getenv("ANDROID_KEYSTORE_PATH") ?: "release.keystore")
val envStorePassword: String? = System.getenv("ANDROID_KEYSTORE_PASSWORD")
val envKeyAlias: String? = System.getenv("ANDROID_KEY_ALIAS")
val envKeyPassword: String? = System.getenv("ANDROID_KEY_PASSWORD")
val hasReleaseSigning = releaseKeystore.isFile &&
    !envStorePassword.isNullOrEmpty() && !envKeyAlias.isNullOrEmpty() && !envKeyPassword.isNullOrEmpty()

// Push FCM seulement si google-services.json est fourni (secret en CI).
val googleServicesJson = file("google-services.json")
val fcmEnabled = googleServicesJson.isFile && googleServicesJson.readText().isNotBlank()
if (fcmEnabled) {
    apply(plugin = libs.plugins.google.services.get().pluginId)
}

android {
    namespace = "io.karelisio.wenn"
    compileSdk = 37

    defaultConfig {
        // Même identifiant que la v1 : la v2 la remplace sans réinstallation.
        applicationId = "io.karelisio.wenn"
        minSdk = 26
        targetSdk = 37
        versionCode = appVersionCode
        versionName = appVersion

        buildConfigField("String", "API_URL", "\"https://wenn-api.karelisio.workers.dev\"")
        buildConfigField("boolean", "FCM_ENABLED", fcmEnabled.toString())
    }

    signingConfigs {
        if (hasReleaseSigning) {
            create("release") {
                // Noms distincts des propriétés du DSL (keyAlias…) : sinon
                // `keyAlias = keyAlias` s'affecte à lui-même et la signature échoue.
                storeFile = releaseKeystore
                storePassword = envStorePassword
                keyAlias = envKeyAlias
                keyPassword = envKeyPassword
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = false
            if (hasReleaseSigning) {
                signingConfig = signingConfigs.getByName("release")
            }
        }
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }

    testOptions {
        // android.util.Log (routes et statuts seulement) appelé depuis la
        // logique testée sur JVM : no-op au lieu de lever.
        unitTests.isReturnDefaultValues = true
    }

    lint {
        abortOnError = true
        warningsAsErrors = false
    }
}

kotlin {
    jvmToolchain(21)
}

// Schéma Room exporté (à commiter) : sert à écrire les migrations futures.
ksp {
    arg("room.schemaLocation", "$projectDir/schemas")
}

dependencies {
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.core.splashscreen)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.navigation.compose)
    implementation(libs.androidx.lifecycle.runtime.compose)

    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.compose.ui.tooling.preview)
    debugImplementation(libs.androidx.compose.ui.tooling)

    implementation(libs.androidx.room.runtime)
    implementation(libs.androidx.room.ktx)
    ksp(libs.androidx.room.compiler)
    implementation(libs.androidx.datastore.preferences)
    implementation(libs.kotlinx.serialization.json)
    implementation(libs.kotlinx.coroutines.android)
    implementation(libs.androidx.lifecycle.process)
    implementation(libs.androidx.work.runtime.ktx)
    implementation(libs.okhttp)
    // Push FCM (sans analytics). Appelé seulement si BuildConfig.FCM_ENABLED.
    implementation(platform(libs.firebase.bom))
    implementation(libs.firebase.messaging)
    // Widgets (Glance) : jours restants et Orbite.
    implementation(libs.androidx.glance.appwidget)
    implementation(libs.androidx.glance.material3)

    testImplementation(libs.junit)
    testImplementation(libs.kotlinx.coroutines.test)
    testImplementation(libs.okhttp.mockwebserver)
}
