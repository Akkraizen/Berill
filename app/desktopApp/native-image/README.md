# Native image metadata

`reachability-metadata.json` tells GraalVM `native-image` what the desktop app reaches through reflection, JNI,
resources and proxies, which it cannot find by itself. `:app:desktopApp:packageNative` builds with it.

It was recorded by the GraalVM tracing agent while the app ran: startup, every screen, the MCP bridge and the tray.
A path the agent never saw fails only when it runs in the native build, so record again after adding a screen, a
plugin or a dependency that uses reflection:

```powershell
& "$env:GRAALVM_HOME\bin\java.exe" "-agentlib:native-image-agent=config-merge-dir=app\desktopApp\native-image" -cp <the app's jars> dev.akkraizen.berill.MainKt
```

For the MCP bridge run a second process with `--mcp` under the agent, writing to its own directory, and merge it in
with `native-image-configure generate --input-dir=<a> --input-dir=<b> --output-dir=<c>`.
