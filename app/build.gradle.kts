import javax.inject.Inject
import com.google.firebase.crashlytics.buildtools.gradle.CrashlyticsExtension

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.compose)
}

// google-services.json stays out of git (see SECURITY.md). Without it, debug
// builds can still run against the local Firebase emulators, but release
// builds are refused.
val hasGoogleServicesJson = file("google-services.json").exists()
if (hasGoogleServicesJson) {
    apply(plugin = libs.plugins.google.services.get().pluginId)
}
// The Crashlytics plugin injects the build id. Mapping upload stays off unless
// -Pdriverbreak.uploadCrashlyticsMapping=true. See SECURITY.md.
apply(plugin = libs.plugins.firebase.crashlytics.get().pluginId)

val uploadCrashlyticsMapping = providers.gradleProperty("driverbreak.uploadCrashlyticsMapping")
    .map { it.toBoolean() }
    .getOrElse(false)

val requestsReleaseBuild = gradle.startParameter.taskNames.any { taskName ->
    val name = taskName.substringAfterLast(':')
    name.contains("Release") || name in setOf("assemble", "build", "bundle")
}
if (requestsReleaseBuild && !hasGoogleServicesJson) {
    throw GradleException("Release builds need app/google-services.json from the real Firebase project.")
}

val useFirebaseEmulator = providers.gradleProperty("driverbreak.useFirebaseEmulator")
    .map { it.toBoolean() }
    .getOrElse(false)
val firebaseEmulatorHost = providers.gradleProperty("driverbreak.firebaseEmulatorHost")
    .getOrElse("10.0.2.2")

// Must match the cleartext allowlist in src/debug/res/xml/network_security_config.xml.
val allowedFirebaseEmulatorHosts = setOf("10.0.2.2", "localhost", "127.0.0.1")
if (firebaseEmulatorHost !in allowedFirebaseEmulatorHosts) {
    throw GradleException(
        "driverbreak.firebaseEmulatorHost must be one of $allowedFirebaseEmulatorHosts, " +
            "the hosts the debug network security config allows.",
    )
}

android {
    namespace = "com.elotmanik.driverbreak"
    compileSdk = 36

    defaultConfig {
        applicationId = "com.elotmanik.driverbreak"
        minSdk = 26
        targetSdk = 36
        versionCode = 1
        versionName = "0.1.0"

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    buildTypes {
        debug {
            buildConfigField("boolean", "USE_FIREBASE_EMULATOR", useFirebaseEmulator.toString())
            buildConfigField("String", "FIREBASE_EMULATOR_HOST", "\"$firebaseEmulatorHost\"")
            configure<CrashlyticsExtension> {
                mappingFileUploadEnabled = false
            }
        }
        release {
            // Release builds always use the real Firebase project.
            buildConfigField("boolean", "USE_FIREBASE_EMULATOR", "false")
            buildConfigField("String", "FIREBASE_EMULATOR_HOST", "\"\"")
            isMinifyEnabled = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            configure<CrashlyticsExtension> {
                mappingFileUploadEnabled = uploadCrashlyticsMapping
            }
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    androidResources {
        // The proof of concept ships in French only.
        localeFilters += "fr"
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }

    testOptions {
        unitTests.isReturnDefaultValues = true
    }

    sourceSets {
        // The stack-list parser is pure Kotlin. Unit tests and instrumented tests share it.
        named("test") {
            kotlin.srcDir("src/sharedTest/kotlin")
        }
        named("androidTest") {
            kotlin.srcDir("src/sharedTest/kotlin")
        }
    }
}

/**
 * Copies the Île-de-France merchants (#69) and the routes generated over them (#71) for the route
 * tests: JVM unit tests read them as resources, instrumented tests as assets of the test APK.
 * Only these two JSON files, not the avatars or the GPX tracks.
 */
abstract class SyncRouteFixtures @Inject constructor(private val fileSystem: FileSystemOperations) : DefaultTask() {
    @get:InputFiles
    @get:PathSensitive(PathSensitivity.RELATIVE)
    abstract val fixtureFiles: ConfigurableFileCollection

    @get:OutputDirectory
    abstract val outputDirectory: DirectoryProperty

    @TaskAction
    fun sync() {
        fileSystem.sync {
            from(fixtureFiles) { into("fixtures/ile-de-france") }
            into(outputDirectory)
        }
    }
}

val syncRouteFixtures by tasks.registering(SyncRouteFixtures::class) {
    val fixtures = rootProject.layout.projectDirectory.dir("fixtures")
    fixtureFiles.from(
        fixtures.file("ile-de-france-merchants/merchants.json"),
        fixtures.file("ile-de-france-routes/routes.json"),
    )
    outputDirectory.set(layout.buildDirectory.dir("generated/routeFixtures"))
}

androidComponents {
    onVariants { variant ->
        variant.unitTest?.sources?.resources?.addGeneratedSourceDirectory(syncRouteFixtures, SyncRouteFixtures::outputDirectory)
        variant.androidTest?.sources?.assets?.addGeneratedSourceDirectory(syncRouteFixtures, SyncRouteFixtures::outputDirectory)
    }
}

kotlin {
    compilerOptions {
        jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17)
    }
}

// Backstop for release builds started without a task name check, such as from the IDE.
val verifyGoogleServicesJson by tasks.registering {
    val present = hasGoogleServicesJson
    doLast {
        if (!present) {
            throw GradleException("Release builds need app/google-services.json from the real Firebase project.")
        }
    }
}
tasks.matching { it.name == "preReleaseBuild" }.configureEach {
    dependsOn(verifyGoogleServicesJson)
}

dependencies {
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.lifecycle.viewmodel.compose)

    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.tooling.preview)
    implementation(libs.androidx.compose.material3)
    implementation(libs.material)
    debugImplementation(libs.androidx.compose.ui.tooling)

    implementation(platform(libs.firebase.bom))
    implementation(libs.firebase.auth)
    implementation(libs.firebase.firestore)
    implementation(libs.firebase.functions)
    implementation(libs.firebase.crashlytics)

    implementation(libs.androidx.credentials)
    implementation(libs.androidx.credentials.play.services.auth)
    implementation(libs.googleid)
    implementation(libs.zxing.core)
    implementation(libs.androidx.camera.core)
    implementation(libs.androidx.camera.camera2)
    implementation(libs.androidx.camera.lifecycle)
    implementation(libs.androidx.camera.view)
    implementation(libs.play.services.location)

    implementation(libs.kotlinx.coroutines.android)
    implementation(libs.kotlinx.coroutines.play.services)

    testImplementation(libs.junit)
    testImplementation(libs.kotlinx.coroutines.test)
    testImplementation(libs.org.json)

    androidTestImplementation(platform(libs.androidx.compose.bom))
    androidTestImplementation(libs.androidx.test.ext.junit)
    androidTestImplementation(libs.androidx.test.runner)
    androidTestImplementation(libs.androidx.test.espresso.core)
    androidTestImplementation(libs.androidx.test.uiautomator)
    androidTestImplementation(libs.androidx.compose.ui.test.junit4)
    androidTestImplementation(libs.androidx.test.uiautomator)
    androidTestImplementation(libs.kotlinx.coroutines.test)
    debugImplementation(libs.androidx.compose.ui.test.manifest)
}
