plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.google.services)
    alias(libs.plugins.ksp)
}

android {
    sourceSets.getByName("test").kotlin.srcDir("src/sharedTest/java")
    sourceSets.getByName("androidTest").kotlin.srcDir("src/sharedTest/java")
    namespace = "com.smartcart.app"
    compileSdk {
        version = release(37)
    }

    defaultConfig {
        applicationId = "com.smartcart.app"
        val firebaseConfig = file("google-services.json").readText()
        val project = Regex(""""project_id"\s*:\s*"([a-z0-9-]+)"""").find(firebaseConfig)
            ?.groupValues?.get(1) ?: error("Missing Firebase project_id")
        manifestPlaceholders["inviteHost"] = "$project.web.app"
        minSdk = 26
        targetSdk = 37
        versionCode = 1
        versionName = "1.0"

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    buildTypes {
        release {
            optimization {
                enable = true
                packageScope = setOf("androidx.**", "kotlin.**", "kotlinx.**")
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
    implementation(libs.material)
    implementation(libs.androidx.navigation.fragment.ktx)
    implementation(libs.androidx.navigation.ui.ktx)
    implementation(libs.androidx.lifecycle.viewmodel.ktx)
    implementation(libs.androidx.lifecycle.livedata.ktx)
    implementation(libs.androidx.fragment.ktx)
    implementation(libs.kotlinx.coroutines.android)
    implementation(libs.kotlinx.coroutines.play.services)
    implementation(platform(libs.firebase.bom))
    implementation(libs.firebase.auth)
    implementation(libs.firebase.firestore)
    // משימה 40: קריאה לפונקציות הענן (compareBasket)
    implementation(libs.firebase.functions)
    implementation(libs.androidx.room.runtime)
    implementation(libs.androidx.room.ktx)
    ksp(libs.androidx.room.compiler)
    testImplementation(libs.junit)
    testImplementation(libs.kotlinx.coroutines.test)
    testImplementation(libs.androidx.arch.core.testing)
    androidTestImplementation(libs.androidx.espresso.core)
    androidTestImplementation(libs.androidx.junit)

    constraints {
        // Guava מגיעה דרך Firestore (gRPC) בגרסה 32.1.3, שיש בה פרצה ידועה.
        // מכריחים את הגרסה המתוקנת.
        implementation(libs.guava) {
            because("SNYK-JAVA-COMGOOGLEGUAVA-20825054 is fixed in Guava 33.7.2")
        }
    }
}