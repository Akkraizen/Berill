import org.gradle.api.DefaultTask
import org.gradle.api.file.ConfigurableFileCollection
import org.gradle.api.file.DirectoryProperty
import org.gradle.api.provider.Property
import org.gradle.api.tasks.CacheableTask
import org.gradle.api.tasks.Input
import org.gradle.api.tasks.InputFiles
import org.gradle.api.tasks.OutputDirectory
import org.gradle.api.tasks.PathSensitive
import org.gradle.api.tasks.PathSensitivity
import org.gradle.api.tasks.TaskAction
import org.jetbrains.kotlin.compose.compiler.gradle.ComposeCompilerGradlePluginExtension
import org.jetbrains.kotlin.gradle.dsl.KotlinJvmCompilerOptions
import org.jetbrains.kotlin.gradle.dsl.KotlinMultiplatformExtension
import org.jetbrains.kotlin.gradle.tasks.KotlinCompilationTask
import java.util.Properties

plugins {
  alias(libs.plugins.androidApplication) apply false
  alias(libs.plugins.androidMultiplatformLibrary) apply false
  alias(libs.plugins.composeMultiplatform) apply false
  alias(libs.plugins.composeCompiler) apply false
  alias(libs.plugins.kotlinJvm) apply false
  alias(libs.plugins.kotlinMultiplatform) apply false
  alias(libs.plugins.ktor) apply false
  alias(libs.plugins.kotlinSerialization) apply false
  alias(libs.plugins.sqldelight) apply false
  alias(libs.plugins.spotless)
}

// Kept in step with .editorconfig, which IDEs read; Spotless needs the rules passed explicitly.
val ktlintRules =
  mapOf(
    "indent_size" to 2,
    "max_line_length" to 120,
    "ktlint_code_style" to "intellij_idea",
    "ktlint_standard_multiline-if-else" to "disabled",
    "ktlint_standard_no-wildcard-imports" to "disabled",
    "ktlint_function_naming_ignore_when_annotated_with" to "Composable",
  )

// One code style for the whole repository: `./gradlew spotlessApply` formats, `spotlessCheck` verifies.
spotless {
  kotlin {
    target("**/src/**/*.kt")
    targetExclude("**/build/**")
    ktlint(libs.versions.ktlint.get()).editorConfigOverride(ktlintRules)
    // Only what ktlint can fix itself is enforced; the rest (e.g. long string literals) is left to review.
    suppressLintsFor { step = "ktlint" }
  }
  kotlinGradle {
    target("*.gradle.kts", "*/*.gradle.kts", "*/*/*.gradle.kts")
    targetExclude("**/build/**")
    ktlint(libs.versions.ktlint.get()).editorConfigOverride(ktlintRules)
    suppressLintsFor { step = "ktlint" }
  }
}

val releaseVersion = Properties().apply {
  rootProject.file("version.properties").inputStream().use { load(it) }
}
val appVersionName = releaseVersion.getProperty("versionName")
val appVersionCode = releaseVersion.getProperty("versionCode")?.toIntOrNull()
require(
  appVersionName != null && Regex("(0|[1-9][0-9]*)\\.(0|[1-9][0-9]*)\\.(0|[1-9][0-9]*)").matches(appVersionName),
) {
  "versionName must be MAJOR.MINOR.PATCH in version.properties"
}
val versionParts = appVersionName.split('.').map { it.toLong() }
require(versionParts[0] <= 255 && versionParts[1] <= 255 && versionParts[2] <= 65535) {
  "versionName exceeds Windows Installer limits"
}
require(appVersionCode != null && appVersionCode in 1..2100000000) {
  "versionCode must be between 1 and 2100000000 in version.properties"
}
extra["appVersionName"] = appVersionName
extra["appVersionCode"] = appVersionCode

allprojects {
  version = appVersionName
  dependencyLocking {
    lockAllConfigurations()
  }
}

tasks.register("resolveAndLockAll") {
  group = "verification"
  description =
    "Resolves all configurations of all modules — for --write-locks and --write-verification-metadata"
  notCompatibleWithConfigurationCache("iterates over configurations of all modules")
  doLast {
    allprojects.forEach { p ->
      p.configurations
        .filter { it.isCanBeResolved }
        .forEach { c ->
          runCatching { c.resolve() }
        }
    }
  }
}

@CacheableTask
abstract class GenerateLocaleCatalog : DefaultTask() {
  @get:InputFiles
  @get:PathSensitive(PathSensitivity.RELATIVE)
  abstract val localeFiles: ConfigurableFileCollection

  @get:Input
  abstract val catalogName: Property<String>

  @get:OutputDirectory
  abstract val outputDirectory: DirectoryProperty

  @TaskAction
  fun generate() {
    fun literal(text: String): String = buildString {
      append('"')
      text.forEach { char ->
        append(
          when (char) {
            '\\' -> "\\\\"
            '"' -> "\\\""
            '$' -> "\\\$"
            '\n' -> "\\n"
            '\r' -> "\\r"
            '\t' -> "\\t"
            else -> char.toString()
          },
        )
      }
      append('"')
    }
    val name = catalogName.get()
    val target = outputDirectory.file("berill/generated/localization/$name.kt").get().asFile
    target.parentFile.mkdirs()
    val files = localeFiles.files.sortedBy { it.name }.map { file ->
      file.readText(Charsets.UTF_8).chunked(8000)
        .joinToString(", ", "listOf(", ").joinToString(\"\")", transform = ::literal)
    }
    target.writeText(
      "package berill.generated.localization\n\n" +
        "internal object $name {\n  val files: List<String> = listOf(\n" +
        files.joinToString(",\n") { "    $it" } + "\n  )\n}\n",
      Charsets.UTF_8,
    )
  }
}

allprojects {
  pluginManager.withPlugin("org.jetbrains.kotlin.multiplatform") {
    val locales = layout.projectDirectory.dir("src/commonMain/localization")
    if (locales.asFile.isDirectory) {
      val objectName = project.name.split('-', '_').joinToString("") { part ->
        part.replaceFirstChar { it.uppercaseChar() }
      } + "CatalogData"
      val generate = tasks.register<GenerateLocaleCatalog>("generateLocalization") {
        group = "build"
        description = "Packages locale JSON files for common Kotlin code"
        localeFiles.from(fileTree(locales) { include("*.json") })
        catalogName.set(objectName)
        outputDirectory.set(layout.buildDirectory.dir("generated/localization"))
      }
      extensions.configure<KotlinMultiplatformExtension> {
        sourceSets.named("commonMain") {
          kotlin.srcDir(generate.flatMap { it.outputDirectory })
        }
      }
    }
  }
}

// `./gradlew <compile task> -Pberill.composeReports` writes Compose compiler reports (which composables cannot be
// skipped, which classes are unstable) to build/compose-reports of each module. Off by default: it slows the build.
if (providers.gradleProperty("berill.composeReports").isPresent) {
  allprojects {
    pluginManager.withPlugin("org.jetbrains.kotlin.plugin.compose") {
      extensions.configure<ComposeCompilerGradlePluginExtension> {
        reportsDestination.set(layout.buildDirectory.dir("compose-reports"))
        metricsDestination.set(layout.buildDirectory.dir("compose-reports"))
      }
      // Report files are named after the Kotlin module ("Berill_plugins:workouts"); on Windows the colon turns the
      // name into a hidden NTFS stream, so report builds use a module name without one.
      val module = path.trim(':').replace(':', '-')
      tasks.withType<KotlinCompilationTask<*>>().configureEach {
        (compilerOptions as? KotlinJvmCompilerOptions)?.moduleName?.set("$module-$name")
      }
    }
  }
}

// UI and diagnostic text belongs in locale catalogs; legacy values belong in resource-backed enum codecs.
tasks.register("verifySourceLocalization") {
  group = "verification"
  description = "Rejects hardcoded Cyrillic in production Kotlin and Android layouts"
  val repositoryRoot = layout.projectDirectory.asFile
  val sources = fileTree(repositoryRoot) {
    include("**/src/*Main/**/*.kt", "**/src/main/**/*.kt", "**/src/main/res/layout/*.xml")
    exclude("**/build/**")
    // Values stored in records by older versions are data, not interface text.
    exclude("**/data/LegacyValues.kt")
  }
  inputs.files(sources)
  doLast {
    val cyrillic = Regex("""\p{IsCyrillic}""")
    val violations = sources.files.sorted().flatMap { file ->
      file.readLines(Charsets.UTF_8).mapIndexedNotNull { index, line ->
        if (cyrillic.containsMatchIn(line)) "${file.relativeTo(repositoryRoot)}:${index + 1}" else null
      }
    }
    check(violations.isEmpty()) {
      "Hardcoded Cyrillic must be moved to localization resources:\n${violations.joinToString("\n")}"
    }
  }
}
