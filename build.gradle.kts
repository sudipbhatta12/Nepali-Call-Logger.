// Top-level build file where you can add configuration options common to all sub-projects/modules.
// Top-level build file where you can add configuration options common to all sub-projects/modules.
plugins {
    id("com.android.application") version "8.2.0" apply false
    id("org.jetbrains.kotlin.android") version "1.9.20" apply false
    id("com.google.devtools.ksp") version "1.9.20-1.0.14" apply false
}

// Move build directory outside of OneDrive to prevent file locking issues
allprojects {
    val nonSyncedDir = File(System.getProperty("user.home"), "AndroidBuilds/${rootProject.name}/${project.name}/build")
    layout.buildDirectory.set(nonSyncedDir)
}

tasks.register("clean", Delete::class) {
    delete(rootProject.layout.buildDirectory)
}
