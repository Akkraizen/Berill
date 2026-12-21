import org.gradle.api.file.DirectoryProperty
import org.gradle.api.provider.ValueSource
import org.gradle.api.provider.ValueSourceParameters
import org.jetbrains.compose.desktop.application.dsl.TargetFormat
import org.jetbrains.compose.desktop.application.tasks.AbstractJLinkTask
import org.jetbrains.compose.desktop.application.tasks.AbstractJPackageTask
import java.util.UUID
import java.util.concurrent.TimeUnit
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

// The JVM build (Linux and macOS; Windows ships the native one) runs on JDK 25 with an AOT cache of the classes the
// first screen needs, which the build records by starting the app once (see trainAotCache). The cache, unlike JDK
// 21's CDS archive of app classes, still works once the app is installed at another path. -Pberill.runtimeJdk names
// the JDK to use instead, and turns this on for a Windows build too.
val windowsHost = System.getProperty("os.name").startsWith("Windows")
val runtimeJdk = providers.gradleProperty("berill.runtimeJdk")
val aotCache = runtimeJdk.isPresent || !windowsHost
val AOT_JDK = 25
val AOT_CACHE_FILE = "berill.aot"
val AOT_TRAINING_EXTRA_MS = 4_000L
val AOT_TRAINING_TIMEOUT_MIN = 5L

compose.desktop {
  application {
    mainClass = "dev.akkraizen.berill.MainKt"
    if (aotCache) {
      // JetBrains Runtime: Temurin 24 and later ship without jmods, and ProGuard reads the JDK's classes from them.
      val jdk = runtimeJdk.orElse(
        javaToolchains.launcherFor {
          languageVersion.set(JavaLanguageVersion.of(AOT_JDK))
          vendor.set(JvmVendorSpec.JETBRAINS)
        }
          .map { it.metadata.installationPath.asFile.absolutePath },
      ).get()
      check(File(jdk, "jmods/java.base.jmod").isFile) {
        "$jdk has no jmods, which the release build's ProGuard needs: use a JDK that ships them, such as JetBrains Runtime."
      }
      javaHome = jdk
      // A cache that is missing or does not fit the runtime is skipped: the app then starts as without one.
      jvmArgs += "-XX:AOTCache=\$APPDIR/$AOT_CACHE_FILE"
    }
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
/** The JDK modules and jars external plugins run with in the native build; see packageNative. */
val PLUGIN_MODULES = listOf("java.base", "java.logging", "jdk.unsupported")
val PLUGIN_JAR_NAMES = listOf(
  "kotlin-stdlib",
  "kotlin-reflect",
  "kotlinx-serialization-core-jvm",
  "kotlinx-serialization-json-jvm",
  "plugin-sdk-jvm",
  "core-jvm",
  "core-api-jvm",
  // I18n keeps the language in Compose state and reads the system locale through Compose.
  "runtime-desktop",
  "ui-text-desktop",
  "collection-jvm",
  "annotation-jvm",
  "kotlinx-coroutines-core-jvm",
  "atomicfu-jvm",
)
val PLUGIN_JARS = Regex("(${PLUGIN_JAR_NAMES.joinToString("|") { Regex.escape(it) }})-\\d.*\\.jar")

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
  val pluginModules = PLUGIN_MODULES
  val pluginJarNames = PLUGIN_JAR_NAMES
  val pluginJarPattern = PLUGIN_JARS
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
      // An MSVC environment set up beforehand (vcvarsall.bat, as graalvm/setup-graalvm does in the release workflow)
      // is used as it is.
      // Otherwise native-image sets one up with Visual Studio's own scripts, which fail on some PATH entries, so it
      // gets a plain one.
      if (System.getenv("VCINSTALLDIR") == null) {
        val windows = System.getenv("SystemRoot") ?: "C:\\Windows"
        environment().keys.removeAll { it.equals("PATH", ignoreCase = true) || it == "INCLUDE" || it == "LIB" }
        environment()["PATH"] =
          listOf("$windows\\System32", windows, "$windows\\System32\\WindowsPowerShell\\v1.0").joinToString(";")
      }
    }
    // awt.dll and the other JDK libraries import java.dll and jvm.dll, which native-image writes as shims from the
    // static libraries in GraalVM's lib/static. A GraalVM missing those still builds, but the app then fails to
    // load AWT whenever it starts from another folder than its own.
    val shims = listOf("java.dll", "jvm.dll").filterNot { target.resolve(it).isFile }
    check(shims.isEmpty()) { "native-image wrote no $shims: is $graalHome complete?" }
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
    // External plugins get a Java runtime and jars of their own, cut down to what the plugin runner loads: plugin
    // code may only use Kotlin, kotlinx.serialization and the plugin SDK (PluginClassRules), and the runner itself
    // needs the SDK protocol and, to word a rejection, the app's I18n. Traced with -Xlog:class+load on a plugin that
    // runs and on one the bytecode check rejects; the release smoke test runs both again on the finished folder.
    run(
      File(jdk.get(), "bin/jlink.exe").absolutePath,
      "--add-modules", pluginModules.joinToString(","),
      "--strip-debug", "--no-header-files", "--no-man-pages", "--compress=zip-6",
      "--generate-cds-archive",
      "--output", target.resolve("runtime").absolutePath,
    )
    val pluginJars = jars.filter { jar -> pluginJarPattern.matches(jar.name) }
    val missing = pluginJarNames.filter { name -> pluginJars.none { it.name.startsWith("$name-") } }
    check(missing.isEmpty()) { "Jars the plugin runner needs are missing: $missing" }
    pluginJars.forEach { it.copyTo(target.resolve("app/${it.name}")) }
  }
}

if (aotCache) {
  tasks.withType<AbstractJPackageTask>()
    .matching { it.name == "createDistributable" || it.name == "createReleaseDistributable" }
    .configureEach {
      val image = destinationDir
      val jdk = compose.desktop.application.javaHome
      val training = temporaryDir
      val cacheFile = AOT_CACHE_FILE
      val extraMs = AOT_TRAINING_EXTRA_MS
      val timeoutMin = AOT_TRAINING_TIMEOUT_MIN
      doLast {
        val size = AotTraining.train(image.get().asFile, File(jdk), training, cacheFile, extraMs, timeoutMin)
        logger.lifecycle("AOT cache: ${size / 1_048_576} MiB")
      }
    }
}

/**
 * Starts the app in [image] once on a throwaway profile, with sample data, until shortly after its first screen,
 * and saves the classes it loaded and linked as `app/berill.aot`. Like the CDS dump above it needs the runtime's own
 * java launcher, which Compose strips: it is copied in from [jdk] for the run and removed again.
 */
object AotTraining {
  fun train(image: File, jdk: File, work: File, cacheFile: String, extraMs: Long, timeoutMin: Long): Long {
  val windows = System.getProperty("os.name").startsWith("Windows")
  val config = image.walkTopDown().first { it.isFile && it.extension == "cfg" && it.parentFile.name == "app" }
  val appDir = config.parentFile
  val runtime = image.walkTopDown()
    .first { it.isFile && it.name == "modules" && it.parentFile.name == "lib" && "runtime" in it.path }
    .parentFile.parentFile
  val values = config.readLines().mapNotNull { line ->
    line.split('=', limit = 2).takeIf { it.size == 2 }?.let { (key, value) -> key.trim() to value.trim() }
  }
  fun expand(value: String) = value.replace("\$APPDIR", appDir.absolutePath)
  val classpath = values.filter { it.first == "app.classpath" }.joinToString(File.pathSeparator) { expand(it.second) }
  val mainClass = values.first { it.first == "app.mainclass" }.second
  val options = values.filter { it.first == "java-options" }.map { expand(it.second) }
    .filterNot { it.startsWith("-XX:AOTCache=") }
  val java = runtime.resolve(if (windows) "bin/java.exe" else "bin/java")
  val copied = !java.isFile
  if (copied) {
    jdk.resolve(java.relativeTo(runtime).path).copyTo(java)
    java.setExecutable(true)
  }
  val cache = appDir.resolve(cacheFile)
  val home = work.resolve("home")
  home.deleteRecursively()
  home.mkdirs()
  try {
    val command = mutableListOf<String>()
    // The app needs a display; a Linux build machine without one gets a virtual one.
    if (!windows && System.getenv("DISPLAY").isNullOrEmpty() &&
      !System.getProperty("os.name").startsWith("Mac") && File("/usr/bin/xvfb-run").isFile
    )
      command += listOf("/usr/bin/xvfb-run", "-a")
    command += listOf(java.absolutePath, "-XX:AOTCacheOutput=${cache.absolutePath}", "-Duser.home=${home.absolutePath}",
      "-Dberill.trainingExitMs=$extraMs")
    command += options
    command += listOf("-cp", classpath, mainClass)
    val log = work.resolve("training.log")
    val process = ProcessBuilder(command).redirectErrorStream(true).redirectOutput(log).start()
    if (!process.waitFor(timeoutMin, TimeUnit.MINUTES)) {
      process.destroyForcibly()
      error("The AOT cache training run did not finish; see ${log.absolutePath}")
    }
    check(process.exitValue() == 0 && cache.isFile) {
      "The AOT cache training run failed (${process.exitValue()}):\n${log.readText().takeLast(4000)}"
    }
    return cache.length()
  } finally {
    if (copied)
      java.delete()
    home.deleteRecursively()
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
