plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
}

val appVersion = "1.8.0"
val appVersionCode = 10009

android {
    namespace = "com.polemarxos.nightframe"
    compileSdk = 36

    defaultConfig {
        applicationId = "com.polemarxos.nightframe"
        minSdk = 29
        targetSdk = 36
        versionCode = appVersionCode
        versionName = appVersion
    }

    signingConfigs {
        create("release") {
            storeFile = rootProject.file("keystore/release.jks")
            storePassword = "nightframe"
            keyAlias = "nightframe"
            keyPassword = "nightframe"
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            signingConfig = signingConfigs.getByName("release")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    buildFeatures {
        compose = true
        buildConfig = true
    }
    testOptions {
        unitTests.isReturnDefaultValues = true
        unitTests.isIncludeAndroidResources = true
    }
    lint {
        // Astronomy Engine (vendored, MIT) is a third-party file: don't lint it
        ignoreTestSources = true
    }
}

kotlin {
    compilerOptions { jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17) }
}

base.archivesName.set("NightFrame-$appVersion")

dependencies {
    val bom = platform("androidx.compose:compose-bom:2025.09.00")
    implementation(bom)
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-extended")
    implementation("androidx.activity:activity-compose:1.10.1")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.9.2")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.9.2")
    implementation("androidx.core:core-ktx:1.16.0")
    implementation("androidx.work:work-runtime-ktx:2.10.3")
    // Map planner (OpenStreetMap tiles)
    implementation("org.osmdroid:osmdroid-android:6.1.20")
    // AR sky view
    val camerax = "1.4.2"
    implementation("androidx.camera:camera-camera2:$camerax")
    implementation("androidx.camera:camera-lifecycle:$camerax")
    implementation("androidx.camera:camera-view:$camerax")
    testImplementation("junit:junit:4.13.2")
    testImplementation("org.json:json:20250517")
    // Store screenshots and the layout check: only loaded with -Pscreenshots
    if (project.hasProperty("screenshots")) {
        testImplementation("org.robolectric:robolectric:4.18.1")
        testImplementation("io.github.takahirom.roborazzi:roborazzi:1.81.0")
        testImplementation("io.github.takahirom.roborazzi:roborazzi-compose:1.81.0")
        testImplementation("androidx.compose.ui:ui-test-junit4")
        debugImplementation("androidx.compose.ui:ui-test-manifest")
    }
}

// Screens.kt (src/screens) needs the screenshot libraries: compile it only when they are there.
if (project.hasProperty("screenshots")) {
    android.sourceSets.getByName("test").kotlin.srcDir("src/screens/java")
}

tasks.withType<Test>().configureEach {
    if (!project.hasProperty("screenshots")) exclude("**/Screens*") else systemProperty("roborazzi.test.record", "true")
    systemProperty("screenshots.dir", rootProject.file("store/screenshots").absolutePath)
    // Where Robolectric downloads its Android jars (a Maven Central mirror can be set with ROBOLECTRIC_REPO)
    System.getenv("ROBOLECTRIC_REPO")?.let { systemProperty("robolectric.dependency.repo.url", it) }
}
