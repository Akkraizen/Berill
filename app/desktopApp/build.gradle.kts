import org.gradle.api.file.DirectoryProperty
import org.gradle.api.provider.ValueSource
import org.gradle.api.provider.ValueSourceParameters
import org.jetbrains.compose.desktop.application.dsl.TargetFormat
import org.jetbrains.compose.desktop.application.tasks.AbstractJLinkTask
import java.util.UUID

plugins {
  alias(libs.plugins.kotlinJvm)
  alias(libs.plugins.composeMultiplatform)
  alias(libs.plugins.composeCompiler)
}

dependencies {
  implementation(project(":app:shared"))
  implementation(project(":mcp"))

  implementation(compose.desktop.currentOs)
  implementation(libs.kotlinx.coroutinesSwing)
  implementation(libs.jna)
  implementation(libs.jna.platform)
  testImplementation(project(":plugins:recipes"))
  testImplementation(project(":plugins:workouts"))
  testImplementation(project(":plugins:health"))
  testImplementation(project(":plugins:books"))
  testImplementation(project(":plugins:projects"))
  testImplementation(libs.kotlin.testJunit)
  testImplementation(libs.sqldelight.sqliteDriver)

  implementation(libs.compose.uiToolingPreview)
}

compose.desktop {
  application {
    mainClass = "dev.akkraizen.berill.MainKt"
    // Skiko calls System.gc() every 30 s while frames are drawn; run it as a concurrent cycle, not a stop-the-world full GC.
    jvmArgs += listOf("-XX:+ExplicitGCInvokesConcurrent")

    nativeDistributions {
      targetFormats(
        TargetFormat.Msi,
        TargetFormat.Exe,
        TargetFormat.Dmg,
        TargetFormat.Deb,
        TargetFormat.Rpm,
        TargetFormat.AppImage,
      )
      packageName = "Berill"
      packageVersion = rootProject.extra["appVersionName"] as String
      // jdk.jfr lets `jcmd <pid> JFR.start` profile an installed copy; it costs nothing until a recording starts.
      modules("java.sql", "java.naming", "java.net.http", "jdk.unsupported", "jdk.crypto.ec", "jdk.jfr")
      vendor = "Akkraizen"
      copyright = "© 2026 Akkraizen"
      windows {
        upgradeUuid = "037c9dec-c551-3b2f-b65e-d0959a559736"
        menuGroup = "Berill"
        shortcut = true
        iconFile.set(rootProject.file("scripts/windows-installer/assets/Berill.ico"))
      }
      macOS {
        bundleID = "dev.akkraizen.berill"
        dockName = "Berill"
        appCategory = "public.app-category.productivity"
        minimumSystemVersion = "12.0"
        iconFile.set(rootProject.file("scripts/macos/Berill.icns"))
      }
      linux {
        packageName = "berill"
        appCategory = "Office;Productivity;"
        shortcut = true
        menuGroup = "Berill"
        iconFile.set(rootProject.file("scripts/linux/Berill.png"))
      }
    }

    buildTypes.release.proguard {
      configurationFiles.from(project.file("proguard-rules.pro"))
      obfuscate.set(false)
    }
  }
}

// jlink leaves out the JDK's default CDS archive, so every start (the app's and each MCP bridge's) parsed the JDK
// classes from scratch. An archive of the app's own classes cannot ship: JDK 21 rejects it once the app is installed
// at another path than the one it was built at.
// jlink's own --generate-cds-archive needs bin/java, which Compose strips from the runtime, so the archive is dumped
// here with the java launcher of the JDK the runtime was linked from, then that launcher is removed again.
tasks.withType<AbstractJLinkTask>().configureEach {
  val runtime = destinationDir
  val jdk = javaHome
  doLast {
    val windows = System.getProperty("os.name").startsWith("Windows")
    val name = if (windows) "java.exe" else "java"
    val java = runtime.get().asFile.resolve("bin/$name")
    File(jdk.get(), "bin/$name").copyTo(java, overwrite = true)
    java.setExecutable(true)
    try {
      val process = ProcessBuilder(java.absolutePath, "-Xshare:dump").redirectErrorStream(true).start()
      val output = process.inputStream.bufferedReader().readText()
      check(process.waitFor() == 0) { "Dumping the CDS archive failed:\n$output" }
    } finally {
      java.delete()
    }
  }
}

tasks.withType<Test>().configureEach {
  systemProperty(
    "berill.uiEvidenceDir",
    layout.buildDirectory.dir("test-evidence").get().asFile.absolutePath,
  )
}

// Hot Reload 1.2 deletes its startup JAR directory when refreshing dependencies.
// Windows keeps these JARs locked while the previous JVM is alive (including tray instances).
// Track a launch ID so configuration-cache reuse cannot point a new launch at locked JARs.
abstract class HotReloadLaunchId : ValueSource<String, ValueSourceParameters.None> {
  override fun obtain(): String = UUID.randomUUID().toString()
}

if (System.getProperty("os.name").startsWith("Windows")) {
  plugins.withId("org.jetbrains.compose.hot-reload") {
    afterEvaluate {
      afterEvaluate {
        // Hot Reload 1.2 defers its setup by two evaluation stages. Resolve its lazy
        // task wiring first, under this project's Gradle lock, before overriding the directory.
        (tasks.findByName("hotRun") as? JavaExec)?.classpath?.files
        tasks.matching { it.name.startsWith("sync") && it.name.endsWith("StartupLibs") }.forEach { task ->
          // The sync task's type is private; preserve its original copy action and classpath wiring.
          val getter = task.javaClass.getMethod("getDestinationDir").apply { isAccessible = true }
          val destination = getter.invoke(task) as DirectoryProperty
          val launchId = providers.of(HotReloadLaunchId::class.java) {}.get()
          destination.set(layout.buildDirectory.dir("run/startup-libs/${task.name}/$launchId"))
        }
        // @Classpath ignores location-only changes; the argfile must still use the new paths.
        tasks.matching { it.name.startsWith("hot") && it.name.endsWith("Argfile") }.configureEach {
          outputs.upToDateWhen { false }
        }
      }
    }
  }
}
