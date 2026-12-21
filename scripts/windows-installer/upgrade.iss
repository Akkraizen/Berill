var
  ExistingProduct: String;
  ExistingVersion: String;
  ExistingDirectory: String;
  DetectionError: String;

const
  SetupUninstallKey = 'Software\Microsoft\Windows\CurrentVersion\Uninstall\Berill.Setup_is1';

{ 0: nothing installed; 1: the same version (reinstall); 2: an older one (update); -1: a newer one. }
function UpdateMode(Version, TargetVersion: String): Integer;
var
  Current, Target: Int64;
begin
  Result := 0;
  if Version = '' then Exit;
  if not StrToVersion(Version, Current) or not StrToVersion(TargetVersion, Target) then
    RaiseException('Invalid version: ' + Version);
  if ComparePackedVersion(Current, Target) > 0 then
    Result := -1
  else if ComparePackedVersion(Current, Target) = 0 then
    Result := 1
  else
    Result := 2;
end;

{ Berill installed by this setup, or by the older one that wrapped a Windows Installer package: that one is found by
  its upgrade code, and ExistingProduct names it so that it can be removed. }
procedure FindInstalledBerill;
var
  Installer, Products: Variant;
  Index: Integer;
  Product, Version: String;
  Candidate, Selected: Int64;
begin
  ExistingProduct := '';
  ExistingVersion := '';
  ExistingDirectory := '';
  DetectionError := '';
  Selected := 0;
  try
    if RegQueryStringValue(HKA, SetupUninstallKey, 'DisplayVersion', Version) then begin
      ExistingVersion := Version;
      RegQueryStringValue(HKA, SetupUninstallKey, 'InstallLocation', ExistingDirectory);
      ExistingDirectory := RemoveBackslashUnlessRoot(ExistingDirectory);
      if not StrToVersion(Version, Selected) then RaiseException('Invalid installed version');
    end;
    Installer := CreateOleObject('WindowsInstaller.Installer');
    Products := Installer.RelatedProducts('{#UpgradeCode}');
    for Index := 0 to Products.Count - 1 do begin
      Product := Products.Item(Index);
      if Installer.ProductState(Product) = 5 then begin
        Version := Installer.ProductInfo(Product, 'VersionString');
        if not StrToVersion(Version, Candidate) then RaiseException('Invalid installed MSI version');
        if (ExistingProduct = '') or (ComparePackedVersion(Candidate, Selected) > 0) then begin
          ExistingProduct := Product;
          if (ExistingVersion = '') or (ComparePackedVersion(Candidate, Selected) > 0) then begin
            ExistingVersion := Version;
            Selected := Candidate;
          end;
          if ExistingDirectory = '' then
            ExistingDirectory := RemoveBackslashUnlessRoot(Installer.ProductInfo(Product, 'InstallLocation'));
        end;
      end;
    end;
    Log('Installed Berill: version ' + ExistingVersion + '; Windows Installer product: ' + ExistingProduct +
      '; folder: ' + ExistingDirectory);
  except
    DetectionError := GetExceptionMessage;
    Log('Installed product detection failed: ' + DetectionError);
  end;
end;

#ifdef UpgradeCheck
function InitializeSetup: Boolean;
begin
  if UpdateMode('', '{#AppVersion}') <> 0 then RaiseException('Fresh install check failed');
  if UpdateMode('{#AppVersion}', '{#AppVersion}') <> 1 then RaiseException('Reinstall check failed');
  if UpdateMode('1.0.0', '1.0.1') <> 2 then RaiseException('Upgrade check failed');
  if UpdateMode('1.0.2', '1.0.1') <> -1 then RaiseException('Downgrade check failed');
  FindInstalledBerill;
  if DetectionError <> '' then RaiseException(DetectionError);
  if ExistingVersion = '' then RaiseException('Expected existing Berill installation was not detected');
  if ExistingDirectory = '' then RaiseException('Existing installation directory is missing');
  Log('UPGRADE_CHECK_PASS mode=' + IntToStr(UpdateMode(ExistingVersion, '{#AppVersion}')) +
    '; msi=' + ExistingProduct + '; directory=' + ExistingDirectory);
  Result := False;
end;
#endif
