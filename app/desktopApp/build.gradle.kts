import org.gradle.api.file.DirectoryProperty
import org.gradle.api.provider.ValueSource
import org.gradle.api.provider.ValueSourceParameters
import org.jetbrains.compose.desktop.application.dsl.TargetFormat
import org.jetbrains.compose.desktop.application.tasks.AbstractJLinkTask
import org.jetbrains.compose.desktop.application.tasks.AbstractJPackageTask
import java.util.UUID
import java.util.zip.ZipFile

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

// The app compiled ahead of time by GraalVM native-image: it is ready in about a second, against three to four on the
// JVM, and uses less memory. It runs from build/native/Berill:
// - Berill.exe and the JDK libraries native-image puts beside it, with copies in bin/ and the font settings in lib/,
//   where AWT looks for them under java.home;
// - Skiko's library, its ICU data and the app's resources/, from the JVM distributable;
// - runtime/ and app/: the JVM distributable's Java runtime and jars, only for external plugins, whose code the
//   native build cannot load, so it starts them on the JVM.
// Needs GraalVM 25 (GRAALVM_HOME or -Pgraalvm.home) and the MSVC build tools, which native-image finds by itself.
// Windows only for now. What the app reaches by reflection is listed in native-image/; see its README.
tasks.register("packageNative") {
  group = "compose desktop"
  description = "Builds the app with GraalVM native-image into build/native/Berill."
  val distributable = tasks.named<AbstractJPackageTask>("createDistributable")
  dependsOn(distributable)
  val app = distributable.flatMap { it.destinationDir }.map { it.dir("Berill") }
  val jdk = tasks.named<AbstractJLinkTask>("createRuntimeImage").flatMap { it.javaHome }
  val graal = providers.gradleProperty("graalvm.home").orElse(providers.environmentVariable("GRAALVM_HOME"))
  val metadata = layout.projectDirectory.dir("native-image")
  val icon = rootProject.layout.projectDirectory.file("scripts/windows-installer/assets/Berill.ico")
  val version = rootProject.extra["appVersionName"] as String
  val output = layout.buildDirectory.dir("native/Berill")
  val work = layout.buildDirectory.dir("native/tmp")
  inputs.dir(app)
  inputs.dir(metadata)
  inputs.property("graalvm", graal.orElse(""))
  inputs.file(icon)
  inputs.property("version", version)
  outputs.dir(output)
  doLast {
    check(System.getProperty("os.name").startsWith("Windows")) { "packageNative builds the Windows app only." }
    val graalHome = File(graal.orNull ?: error("Set GRAALVM_HOME or -Pgraalvm.home to a GraalVM 25 JDK."))
    val nativeImage = graalHome.resolve("bin/native-image.cmd")
    check(nativeImage.isFile) { "native-image not found in $graalHome." }
    val source = app.get().asFile
    val target = output.get().asFile
    val tmp = work.get().asFile
    target.deleteRecursively()
    target.mkdirs()
    tmp.mkdirs()
    val jars = source.resolve("app").listFiles { file -> file.name.endsWith(".jar") }.orEmpty().sortedBy { it.name }
    fun path(file: File) = file.absolutePath.replace('\\', '/')
    fun run(vararg command: String, configure: ProcessBuilder.() -> Unit = {}) {
      val builder = ProcessBuilder(*command).directory(tmp).redirectErrorStream(true).apply(configure)
      val process = builder.start()
      process.inputStream.bufferedReader().forEachLine { println(it) }
      check(process.waitFor() == 0) { "${File(command.first()).name} failed." }
    }
    // The icon and the version Explorer and Task Manager show for Berill.exe, compiled by the Windows SDK's rc.
    val rc = File(System.getenv("ProgramFiles(x86)") ?: "C:\\Program Files (x86)", "Windows Kits/10/bin")
      .listFiles { file -> file.isDirectory && file.name.startsWith("10.") }.orEmpty()
      .sortedByDescending { it.name }
      .map { it.resolve("x64/rc.exe") }
      .firstOrNull { it.isFile } ?: error("rc.exe from the Windows SDK not found.")
    val numbers = (version.split('.').mapNotNull { it.toIntOrNull() } + listOf(0, 0, 0, 0)).take(4).joinToString(",")
    val resource = tmp.resolve("berill.rc")
    resource.writeText(
      """
      1 ICON "${icon.asFile.absolutePath.replace("\\", "\\\\")}"
      1 VERSIONINFO
      FILEVERSION $numbers
      PRODUCTVERSION $numbers
      BEGIN
        BLOCK "StringFileInfo"
        BEGIN
          BLOCK "040904B0"
          BEGIN
            VALUE "CompanyName", "Akkraizen"
            VALUE "FileDescription", "Berill"
            VALUE "FileVersion", "$version"
            VALUE "InternalName", "Berill"
            VALUE "OriginalFilename", "Berill.exe"
            VALUE "ProductName", "Berill"
            VALUE "ProductVersion", "$version"
            VALUE "LegalCopyright", "© 2026 Akkraizen"
          END
        END
        BLOCK "VarFileInfo"
        BEGIN
          VALUE "Translation", 0x409, 1200
        END
      END
      """.trimIndent(),
      Charsets.UTF_16LE,
    )
    run(rc.absolutePath, "/nologo", "/fo", tmp.resolve("berill.res").absolutePath, resource.absolutePath)
    // Ktor and other code look up the serializer of a @Serializable class by reflection: through its Companion, its
    // generated $serializer or the object itself. The agent records only the classes it saw, so every one in the
    // jars is opened for that lookup; sync, updates and accounts would otherwise fail in the native build.
    val serializable = "Lkotlinx/serialization/Serializable;"
    val names = jars.flatMap { jar ->
      ZipFile(jar).use { zip ->
        zip.entries().asSequence()
          .filter { it.name.endsWith(".class") && !it.name.startsWith("META-INF/") }
          .map { it.name.removeSuffix(".class").replace('/', '.') to it }
          .toList()
          .let { classes ->
            val all = classes.map { it.first }.toSet()
            classes.filter { (_, entry) ->
              String(zip.getInputStream(entry).use { it.readBytes() }, Charsets.ISO_8859_1).contains(serializable)
            }
              .map { it.first }
              .filter { !it.endsWith("\$\$serializer") && !it.endsWith("\$Companion") }
              .flatMap { name ->
                listOfNotNull(
                  name,
                  "$name\$Companion".takeIf { it in all },
                  "$name\$\$serializer".takeIf { it in all },
                )
              }
          }
      }
    }.distinct().sorted()
    val serializationMetadata = tmp.resolve("serialization")
    serializationMetadata.mkdirs()
    serializationMetadata.resolve("reachability-metadata.json").writeText(
      names.joinToString(",\n", "{\n\"reflection\": [\n", "\n]\n}\n") { name ->
        "{\"type\": \"$name\", \"allDeclaredFields\": true, \"allPublicMethods\": true, \"allDeclaredClasses\": true}"
      },
    )
    println("Serializable classes opened for reflection: ${names.size}")
    val args = listOf(
      "--no-fallback",
      "-H:+UnlockExperimentalVMOptions",
      "-H:ConfigurationFileDirectories=${path(metadata.asFile)},${path(serializationMetadata)}",
      "-H:+ReportExceptionStackTraces",
      // A window app: no console window opens with it. Its standard streams still work when piped, as the MCP
      // bridge needs.
      "-H:NativeLinkerOption=/SUBSYSTEM:WINDOWS",
      "-H:NativeLinkerOption=/ENTRY:mainCRTStartup",
      "-H:NativeLinkerOption=${path(tmp.resolve("berill.res"))}",
      "-cp",
      "\"${jars.joinToString(";") { path(it) }}\"",
      "-o",
      path(target.resolve("Berill")),
      "dev.akkraizen.berill.MainKt",
    )
    val argFile = tmp.resolve("native-image.args")
    argFile.writeText(args.joinToString("\n"), Charsets.UTF_8)
    run(nativeImage.absolutePath, "@${argFile.absolutePath}") {
      // native-image sets up MSVC with Visual Studio's own scripts, which fail on some PATH entries, so it gets a
      // plain one.
      val windows = System.getenv("SystemRoot") ?: "C:\\Windows"
      environment().keys.removeAll { it.equals("PATH", ignoreCase = true) || it == "INCLUDE" || it == "LIB" }
      environment()["PATH"] =
        listOf("$windows\\System32", windows, "$windows\\System32\\WindowsPowerShell\\v1.0").joinToString(";")
    }
    val runtimeLibraries = listOf("vcruntime140.dll", "vcruntime140_1.dll", "msvcp140.dll")
      .map { graalHome.resolve("bin/$it") }
    runtimeLibraries.forEach { it.copyTo(target.resolve(it.name), overwrite = true) }
    val bin = target.resolve("bin")
    target.listFiles { file -> file.name.endsWith(".dll") }.orEmpty().forEach { it.copyTo(bin.resolve(it.name)) }
    listOf("fontconfig.bfc", "fontconfig.properties.src", "psfont.properties.ja", "psfontj2d.properties")
      .forEach { graalHome.resolve("lib/$it").copyTo(target.resolve("lib/$it")) }
    source.resolve("app").listFiles { file ->
      file.isFile && !file.name.endsWith(".jar") && !file.name.endsWith(".cfg")
    }
      .orEmpty()
      .forEach { it.copyTo(target.resolve(it.name)) }
    source.resolve("app/resources").takeIf { it.isDirectory }?.copyRecursively(target.resolve("resources"))
    source.resolve("runtime").copyRecursively(target.resolve("runtime"))
    // Compose leaves the java launcher out of the runtime; plugins need it.
    File(jdk.get(), "bin/java.exe").copyTo(target.resolve("runtime/bin/java.exe"))
    jars.forEach { it.copyTo(target.resolve("app/${it.name}")) }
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
