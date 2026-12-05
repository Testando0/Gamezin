// Top-level build file where you can add configuration options common to all sub-projects/modules.
plugins {
  alias(libs.plugins.android.application) apply false
  alias(libs.plugins.kotlin.compose) apply false
  alias(libs.plugins.google.devtools.ksp) apply false
  alias(libs.plugins.secrets) apply false
  alias(libs.plugins.google.services) apply false
}

val ensureDebugKeystore = tasks.register("ensureDebugKeystore") {
  val keystoreFile = layout.projectDirectory.file("debug.keystore").asFile
  val base64File = layout.projectDirectory.file("debug.keystore.base64").asFile
  onlyIf { !keystoreFile.exists() || keystoreFile.length() == 0L }
  doLast {
    if (keystoreFile.exists() && keystoreFile.length() > 0L) return@doLast
    if (base64File.exists() && base64File.length() > 0L) {
      runCatching {
        val decoded = java.util.Base64.getMimeDecoder().decode(base64File.readText())
        if (decoded.isNotEmpty()) {
          keystoreFile.writeBytes(decoded)
        }
      }
    }
    if (!keystoreFile.exists() || keystoreFile.length() == 0L) {
      keystoreFile.delete()
      val javaHome = System.getProperty("java.home")
      val keytoolBin = listOf(
        java.io.File(javaHome, "bin/keytool"),
        java.io.File(javaHome, "bin/keytool.exe"),
      ).firstOrNull { it.exists() }?.absolutePath ?: "keytool"

      val proc = ProcessBuilder(
        keytoolBin,
        "-genkeypair",
        "-noprompt",
        "-keystore", keystoreFile.absolutePath,
        "-storepass", "android",
        "-alias", "androiddebugkey",
        "-keypass", "android",
        "-keyalg", "RSA",
        "-keysize", "2048",
        "-validity", "10000",
        "-dname", "CN=Android Debug,O=Android,C=US",
      ).redirectErrorStream(true).start()
      val output = proc.inputStream.bufferedReader().readText()
      val exit = proc.waitFor()
      if (exit != 0 || !keystoreFile.exists() || keystoreFile.length() == 0L) {
        throw GradleException("Failed to generate debug.keystore (exit=$exit): $output")
      }
    }
  }
}

subprojects {
  tasks.matching { it.name == "validateSigningDebug" }.configureEach {
    dependsOn(ensureDebugKeystore)
  }
}

