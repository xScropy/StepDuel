plugins {
    alias(libs.plugins.android.application) apply false
    alias(libs.plugins.kotlin.android) apply false
    alias(libs.plugins.kotlin.compose) apply false
    alias(libs.plugins.ksp) apply false
    alias(libs.plugins.google.services) apply false
}
// Android build tools break on very long Windows paths, so build output can be redirected (see local.properties).
// It must be on the same drive as the project: KSP fails across drives.
val shortBuildRoot = java.util.Properties().apply {
    val f = rootProject.file("local.properties"); if (f.exists()) f.inputStream().use(::load)
}.getProperty("stepduel.buildRoot")
if (shortBuildRoot != null) allprojects {
    layout.buildDirectory.set(file("$shortBuildRoot/${if (path == ":") "root" else name}"))
}
