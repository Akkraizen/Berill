param(
  [string]$Compiler,
  [string]$OutputDirectory,
  [string]$SourceDir,
  [switch]$SkipNativeBuild,
  [switch]$Preview,
  [switch]$CheckUpgrade,
  [switch]$TestInstall
)
$ErrorActionPreference = 'Stop'
$projectRoot = (Resolve-Path (Join-Path $PSScriptRoot '..\..')).Path
if (-not $OutputDirectory) {
  $OutputDirectory = Join-Path $projectRoot 'app\desktopApp\build\compose\binaries\main-release\branded-exe'
}
if (-not $Compiler) {
  $command = Get-Command ISCC.exe -ErrorAction SilentlyContinue
  if ($command) { $Compiler = $command.Source }
  foreach ($candidate in @(
    "${env:ProgramFiles}\Inno Setup 7\ISCC.exe",
    "${env:ProgramFiles(x86)}\Inno Setup 6\ISCC.exe",
    "$env:LOCALAPPDATA\Programs\Inno Setup 7\ISCC.exe"
  )) {
    if (-not $Compiler -and (Test-Path -LiteralPath $candidate)) { $Compiler = $candidate }
  }
}
if (-not $Compiler -or -not (Test-Path -LiteralPath $Compiler)) {
  throw 'Install Inno Setup 7.1 or newer, or pass -Compiler with the path to ISCC.exe.'
}
Push-Location $projectRoot
try {
  $release = & (Join-Path $PSScriptRoot "..\release\version.ps1")
  & (Join-Path $PSScriptRoot 'generate-assets.ps1')
  if (-not $SourceDir) {
    $SourceDir = Join-Path $projectRoot 'app\desktopApp\build\native\Berill'
    if (-not $SkipNativeBuild) {
      if (-not $env:GRAALVM_HOME) { throw 'Set GRAALVM_HOME to a GraalVM 25 JDK.' }
      & .\gradlew.bat :app:desktopApp:packageNative --no-configuration-cache --console=plain
      if ($LASTEXITCODE -ne 0) { throw "Native build failed: $LASTEXITCODE" }
    }
  }
  $SourceDir = (Resolve-Path -LiteralPath $SourceDir).Path
  if (-not (Test-Path -LiteralPath (Join-Path $SourceDir 'Berill.exe'))) { throw "Berill.exe not found in $SourceDir." }
  $exeVersion = (Get-Item -LiteralPath (Join-Path $SourceDir 'Berill.exe')).VersionInfo.ProductVersion
  if ($exeVersion -ne $release.Name) { throw "Berill.exe version $exeVersion does not match version.properties ($($release.Name))." }
  $version = $release.Name
  # The upgrade code of the Windows Installer packages older setups installed; this setup removes them.
  $upgradeCode = '{037C9DEC-C551-3B2F-B65E-D0959A559736}'
  New-Item -ItemType Directory -Force -Path $OutputDirectory | Out-Null
  $compilerArgs = @("/DAppVersion=$version", "/DSourceDir=$SourceDir", "/DUpgradeCode=$upgradeCode", "/DOutputPath=$OutputDirectory")
  if ($Preview) { $compilerArgs += '/DPreview=1' }
  if ($CheckUpgrade) { $compilerArgs += '/DUpgradeCheck=1'; $compilerArgs += '/DPreview=1' }
  if ($TestInstall) { $compilerArgs += '/DTestInstall=1' }
  & $Compiler @compilerArgs (Join-Path $PSScriptRoot 'Berill.iss')
  if ($LASTEXITCODE -ne 0) { throw "EXE build failed: $LASTEXITCODE" }
  Get-Item (Join-Path $OutputDirectory "Berill-$version-windows.exe")
} finally {
  Pop-Location
}
