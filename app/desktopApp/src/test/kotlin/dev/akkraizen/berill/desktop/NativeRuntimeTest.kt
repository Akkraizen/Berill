package dev.akkraizen.berill.desktop

import java.nio.file.Files
import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class NativeRuntimeTest {
  @Test
  fun onlyACopyWithTheUninstallerCountsAsInstalled() {
    val build = Files.createTempDirectory("native-build").toFile()
    val installed = Files.createTempDirectory("native-installed").toFile()
    installed.resolve("unins000.exe").writeText("")
    assertFalse(NativeRuntime.installed(build))
    assertTrue(NativeRuntime.installed(installed))
  }
}
