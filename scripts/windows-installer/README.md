# Windows EXE installer

The branded Inno Setup wizard installs the desktop app compiled by GraalVM native-image
(`:app:desktopApp:packageNative`, see `app/desktopApp/native-image/README.md`). Inno Setup owns the
application files, shortcuts and the uninstall entry (`Berill.Setup_is1`, shown as "Berill").

Requirements: the project's JDK/Gradle toolchain, GraalVM 25 in `GRAALVM_HOME`, the MSVC build tools
with the Windows SDK, and Inno Setup 7.1 or newer.

From the repository root:

```powershell
$env:GRAALVM_HOME = '<GraalVM 25>'
.\scripts\windows-installer\build.ps1 -Compiler 'C:\Program Files\Inno Setup 7\ISCC.exe'
```

The application version comes from `version.properties` in the repository root.
Automated releases and Android signing are documented in [docs/RELEASES.md](../../docs/RELEASES.md).

The script builds the native app, checks that the version of `Berill.exe` matches `version.properties`,
and compiles `Berill-<version>-windows.exe` into `app/desktopApp/build/compose/binaries/main-release/branded-exe`.
Pass `-SkipNativeBuild` to package the native app already built, `-SourceDir` to package another folder, or
`-OutputDirectory` to change the output folder.

Older installers wrapped a Windows Installer (MSI) package made by jpackage. The wizard finds such an
installation by its upgrade code, keeps its folder, removes the package silently (the user's data in their
profile stays) and then installs the files. Berill moved into the Windows folder by a very old installer moves
to `Program Files\Berill`. A newer installed version stops the wizard. The removal log stays in
`%LOCALAPPDATA%\Berill\Installer Logs`. Exit Berill through its tray menu before updating.

`build.ps1` regenerates assets on every run. `generate-assets.ps1` reads the paths and colors from the current Compose `BerillIcon.kt`, clips all layers to the rounded silhouette, and produces a transparent PNG plus an ICO with nine sizes (16 through 256 pixels). The same ICO is used by the Windows application package. No banner assets are generated.

For UI-only checks, `-Preview` compiles a separate test build that supports
`/CURRENTUSER` and blocks the Install button. `-CheckUpgrade` only logs which installed Berill it finds
(`UPGRADE_CHECK_PASS` in the `/LOG` file). `-TestInstall` installs with `/CURRENTUSER` into the `/DIR` given and
leaves an installed Berill alone. Never distribute these builds.
The normal build requires administrator rights and enables installation.

The EXE is currently unsigned. Production signing requires the publisher's
code-signing certificate and must be added separately.

Validation: release MSI and production EXE compile successfully. A preview
was opened on Windows; full installation/upgrade/uninstall testing remains
to be done on a disposable Windows machine. The visual inspection was
interrupted before all wizard pages were reviewed.

The wizard supports English and Russian, detects the Windows UI language, and offers a language selector. All custom labels, progress text, and error messages use translated messages. Welcome and completion pages use the full width without a side banner.

The English welcome page was visually checked. Further UI inspection was stopped by the user with Escape. Full installation, update, and removal remain to be checked on a disposable Windows machine.

Updates retain the original Windows UpgradeCode `037C9DEC-C551-3B2F-B65E-D0959A559736`.
Release 1.0.1 upgrades existing 1.0.0 installations through the MSI major-upgrade
transaction. The wrapper discovers installed versions by UpgradeCode rather than
only the new ProductCode, keeps the existing installation directory, and uses
REINSTALL=ALL/REINSTALLMODE=vomus only when the same ProductCode is already installed.
It does not uninstall the old package in a separate step or touch user databases.
A newer installed version blocks a downgrade with a localized message.
Increment packageVersion for future releases while keeping upgradeUuid unchanged.

`-CheckUpgrade` creates a non-installing diagnostic build. Running it with
`/VERYSILENT /CURRENTUSER /LOG=...` checks install/repair/upgrade/downgrade decisions,
queries the existing Berill installation, logs UPGRADE_CHECK_PASS, and exits before
showing the wizard. Exit code 1 is expected because setup is intentionally aborted.
Never distribute that diagnostic build. Full update/rollback validation should be
performed on a disposable Windows machine; the read-only check preserves the
user's running installation.
The EXE embeds a separate MSI prepared by prepare-msi.ps1. RemoveExistingProducts is scheduled immediately after InstallInitialize and before ProcessComponents, so MSI can roll back removal if the update fails. The raw jpackage MSI is preserved unchanged. Each build uses a unique staging folder under app/desktopApp/build/windows-installer-msi to avoid file locks across builds. Sign the prepared package only after this step.
