import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    alias(libs.plugins.kotlinMultiplatform)
    alias(libs.plugins.androidMultiplatformLibrary)
    id("com.nexustools.knode.jest")
}

kotlin {
    android {
        namespace = "com.nexustools.genericui.mobile"
        compileSdk = libs.versions.android.compileSdk.get().toInt()
        minSdk = libs.versions.android.minSdk.get().toInt()

        withHostTestBuilder {
            sourceSetTreeName = "jest"
        }.configure {
            isIncludeAndroidResources = true
            isReturnDefaultValues = true
        }

        compilerOptions {
            jvmTarget = JvmTarget.JVM_11
        }
    }

    iosArm64()
    iosSimulatorArm64()

    sourceSets {
        val commonMain by getting {
            dependencies {
                api(project(":system"))
                api("com.nexustools.knode:mobile:0.1.0-SNAPSHOT")
                implementation(libs.kotlinx.coroutines.core)
            }
        }

        val androidMain by getting {
            dependsOn(commonMain)
            dependencies {
                api(project(":jvm"))
                api(libs.androidx.core.ktx)
                api(libs.androidx.appcompat)
                api(libs.androidx.recyclerview)
                api(libs.google.material)
                api(libs.kotlinx.coroutinesAndroid)
                implementation(libs.androidx.sqlite)
                implementation(libs.androidx.sqlite.ktx)
            }
        }

        val iosMain = maybeCreate("iosMain").apply {
            dependsOn(commonMain)
            dependencies {
                api(project(":apple"))
            }
        }

        val iosArm64Main by getting {
            dependsOn(iosMain)
        }

        val iosSimulatorArm64Main by getting {
            dependsOn(iosMain)
        }

        val commonJest = maybeCreate("commonJest").apply {
            dependencies {
                implementation("com.nexustools.knode.jest:core:0.1.0-SNAPSHOT")
            }
        }

        val androidJest = maybeCreate("androidJest").apply {
            dependsOn(commonJest)
            dependencies {
                implementation(project(":tests:android-host-harness"))
            }
        }

        val iosJest = maybeCreate("iosJest").apply {
            dependsOn(commonJest)
        }

        val iosArm64Jest = maybeCreate("iosArm64Jest").apply {
            dependsOn(iosJest)
        }

        val iosSimulatorArm64Jest = maybeCreate("iosSimulatorArm64Jest").apply {
            dependsOn(iosJest)
        }
    }
}
