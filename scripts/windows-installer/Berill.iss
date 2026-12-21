#ifndef AppVersion
  #error AppVersion must come from version.properties
#endif
#ifndef SourceDir
  #error SourceDir must point to the native app folder built by :app:desktopApp:packageNative
#endif
#ifndef UpgradeCode
  #error UpgradeCode must be the MSI upgrade code of older installers
#endif
#ifndef OutputPath
  #define OutputPath "output"
#endif

[Setup]
AppId=Berill.Setup
AppName=Berill
AppVersion={#AppVersion}
AppPublisher=Akkraizen
DefaultDirName={autopf}\Berill
DefaultGroupName=Berill
OutputDir={#OutputPath}
OutputBaseFilename=Berill-{#AppVersion}-windows
SetupIconFile=assets\Berill.ico
WizardStyle=modern dark includetitlebar
WizardSizePercent=120,120
WizardImageFile=
WizardSmallImageFile=assets\mark.png
ShowLanguageDialog=yes
LanguageDetectionMethod=uilanguage
UsePreviousLanguage=no
DisableWelcomePage=no
DisableDirPage=no
DisableProgramGroupPage=yes
DisableReadyPage=no
Uninstallable=yes
UninstallDisplayName=Berill
UninstallDisplayIcon={app}\Berill.exe
VersionInfoVersion={#AppVersion}
UsePreviousAppDir=yes
UsePreviousTasks=no
PrivilegesRequired=admin
ArchitecturesAllowed=x64compatible
ArchitecturesInstallIn64BitMode=x64compatible
Compression=lzma2/fast
SolidCompression=yes
DiskSpanning=no
CloseApplications=no
RestartApplications=no
SetupLogging=yes
#if defined(Preview) || defined(TestInstall)
PrivilegesRequiredOverridesAllowed=commandline
#endif

[Languages]
Name: "english"; MessagesFile: "compiler:Default.isl"
Name: "russian"; MessagesFile: "compiler:Languages\Russian.isl"

[Messages]
english.WelcomeLabel1=Your space.%nEverything at hand.
english.WelcomeLabel2=Berill brings together notes, plans, habits and personal collections.%n%nThis wizard will install the app and help you create a shortcut.%n%nBefore updating, close Berill using Exit in its tray menu.
english.SelectDirLabel3=Choose where Berill will be installed.
english.ReadyLabel1=Everything is ready to install Berill.
english.FinishedHeadingLabel=Berill is ready
english.FinishedLabelNoIcons=The app has been installed.%n%nClosing the window keeps Berill in the system tray for quick access. To close the app completely, choose Exit in the tray menu.
english.BeveledLabel=BERILL  /  WINDOWS
russian.WelcomeLabel1=Ваше пространство.%nВсё под рукой.
russian.WelcomeLabel2=Berill объединяет заметки, планы, привычки и личные коллекции.%n%nМастер поможет установить приложение и создать ярлык.%n%nПеред обновлением завершите Berill через пункт «Выход» в трее.
russian.SelectDirLabel3=Выберите, где будет установлен Berill.
russian.ReadyLabel1=Всё готово к установке Berill.
russian.FinishedHeadingLabel=Berill готов к работе
russian.FinishedLabelNoIcons=Приложение установлено.%n%nКрестик окна скрывает Berill в трей для быстрого возвращения. Для полного завершения выберите «Выход» в меню значка.
russian.BeveledLabel=BERILL  /  WINDOWS

[CustomMessages]
english.DesktopShortcut=Create a desktop shortcut
english.QuickAccess=Quick access:
english.LaunchApp=Launch Berill
english.InstallTitle=Installing Berill
english.InstallDescription=Setting up the app on your computer.
english.InstallFiles=Installing application files
english.InstallWait=This may take a few minutes. Please wait for installation to finish.
english.ExistingInstallation=An existing Berill installation was found. Files will be updated in the current folder.
english.MovedInstallation=Berill was installed into the Windows folder by an older installer. Choose a new folder; the update moves it there.
english.RemovingPrevious=Removing the previous version
english.CloseRunning=Berill is running, maybe also as a connector of an AI assistant. Setup closes it to replace its files.%n%nClose Berill now?
english.StillRunning=Berill is still running. Close it through Exit in its tray menu and try again.
english.RemovingPreviousWait=Your notes and settings stay in place.
english.StartFailed=Could not start installation: %1
english.InstallBusy=Windows is already installing another application. Wait for it to finish and try again.
english.InstallCancelled=Removing the previous version was cancelled. Berill was not updated.
english.RemoveFailed=Could not remove the previous version of Berill. Windows Installer code: %1. Log: %2
english.PreviewOnly=This is a visual preview. Installation is disabled in this build.
english.UpdateButton=Update
english.RepairButton=Reinstall
english.NewerInstalled=A newer version of Berill (%1) is already installed. Use the same or a newer installer.
english.DetectionFailed=Could not check the existing Berill installation: %1
russian.DesktopShortcut=Создать ярлык на рабочем столе
russian.QuickAccess=Быстрый доступ:
russian.LaunchApp=Запустить Berill
russian.InstallTitle=Устанавливаем Berill
russian.InstallDescription=Настраиваем приложение на вашем компьютере.
russian.InstallFiles=Устанавливаем файлы приложения
russian.InstallWait=Это может занять несколько минут. Дождитесь завершения установки.
russian.ExistingInstallation=Обнаружена установленная версия Berill. Файлы будут обновлены в существующей папке.
russian.MovedInstallation=Старый установщик поместил Berill в папку Windows. Выберите новую папку — при обновлении приложение будет перенесено туда.
russian.RemovingPrevious=Удаляем предыдущую версию
russian.CloseRunning=Berill запущен — возможно, и как коннектор ИИ-ассистента. Чтобы заменить файлы, установщик закроет его.%n%nЗакрыть Berill сейчас?
russian.StillRunning=Berill всё ещё работает. Закройте его через «Выход» в трее и повторите попытку.
russian.RemovingPreviousWait=Заметки и настройки останутся на месте.
russian.StartFailed=Не удалось запустить установку: %1
russian.InstallBusy=Windows уже выполняет другую установку. Дождитесь её завершения и повторите попытку.
russian.InstallCancelled=Удаление предыдущей версии отменено. Berill не обновлён.
russian.RemoveFailed=Не удалось удалить предыдущую версию Berill. Код Windows Installer: %1. Журнал: %2
russian.PreviewOnly=Предпросмотр оформления. Установка в этой сборке отключена.
russian.UpdateButton=Обновить
russian.RepairButton=Переустановить
russian.NewerInstalled=Уже установлена более новая версия Berill (%1). Используйте установщик той же или более новой версии.
russian.DetectionFailed=Не удалось проверить существующую установку Berill: %1

[Tasks]
Name: "desktopicon"; Description: "{cm:DesktopShortcut}"; GroupDescription: "{cm:QuickAccess}";

[InstallDelete]
; Folders a newer version may change completely: files an older one left there must not stay behind.
Type: filesandordirs; Name: "{app}\app"
Type: filesandordirs; Name: "{app}\runtime"
Type: filesandordirs; Name: "{app}\bin"
Type: filesandordirs; Name: "{app}\lib"
Type: filesandordirs; Name: "{app}\resources"

[Files]
Source: "{#SourceDir}\*"; DestDir: "{app}"; Flags: ignoreversion recursesubdirs createallsubdirs

[Icons]
Name: "{group}\Berill"; Filename: "{app}\Berill.exe"; WorkingDir: "{app}"
Name: "{autodesktop}\Berill"; Filename: "{app}\Berill.exe"; WorkingDir: "{app}"; Tasks: desktopicon

[Run]
Filename: "{app}\Berill.exe"; Description: "{cm:LaunchApp}"; Flags: nowait postinstall skipifsilent runasoriginaluser; Check: CanLaunch

[Code]
var
  RemovePage: TOutputMarqueeProgressWizardPage;
  PreviousRemoved: Boolean;
  RestartRequired: Boolean;

#include "upgrade.iss"

{ Older installers put Berill straight into the Windows folder: the update moves it to a folder of its own. }
function KeepExistingDirectory: Boolean;
begin
  Result := (ExistingDirectory <> '') and
    (CompareText(RemoveBackslash(ExistingDirectory), RemoveBackslash(ExpandConstant('{win}'))) <> 0);
end;

function CanLaunch: Boolean;
begin
  Result := not RestartRequired and FileExists(ExpandConstant('{app}\Berill.exe'));
end;

procedure InitializeWizard;
begin
  RemovePage := CreateOutputMarqueeProgressPage(CustomMessage('InstallTitle'),
    CustomMessage('InstallDescription'));
  WizardForm.WizardBitmapImage.Visible := False;
  WizardForm.WizardBitmapImage2.Visible := False;
  WizardForm.WelcomeLabel1.Font.Size := 23;
  WizardForm.WelcomeLabel1.SetBounds(ScaleX(24), ScaleY(24),
    WizardForm.WelcomePage.ClientWidth - ScaleX(48), ScaleY(100));
  WizardForm.WelcomeLabel2.Left := WizardForm.WelcomeLabel1.Left;
  WizardForm.WelcomeLabel2.Width := WizardForm.WelcomeLabel1.Width;
  WizardForm.WelcomeLabel2.Top := WizardForm.WelcomeLabel1.Top + WizardForm.WelcomeLabel1.Height + ScaleY(12);
  WizardForm.WelcomeLabel2.Height := WizardForm.WelcomePage.Height - WizardForm.WelcomeLabel2.Top - ScaleY(20);
  WizardForm.FinishedHeadingLabel.Left := ScaleX(24);
  WizardForm.FinishedHeadingLabel.Width := WizardForm.FinishedPage.ClientWidth - ScaleX(48);
  WizardForm.FinishedLabel.Left := ScaleX(24);
  WizardForm.FinishedLabel.Width := WizardForm.FinishedHeadingLabel.Width;
  WizardForm.RunList.Left := ScaleX(24);
  WizardForm.RunList.Width := WizardForm.FinishedHeadingLabel.Width;
  WizardForm.YesRadio.Left := ScaleX(24);
  WizardForm.YesRadio.Width := WizardForm.FinishedHeadingLabel.Width;
  WizardForm.NoRadio.Left := ScaleX(24);
  WizardForm.NoRadio.Width := WizardForm.FinishedHeadingLabel.Width;
  FindInstalledBerill;
#ifdef TestInstall
  { A test installation goes where /DIR says, never over the installed Berill. }
  ExistingDirectory := '';
#endif
  if (ExistingDirectory <> '') and not KeepExistingDirectory then begin
    WizardForm.DirEdit.Text := ExpandConstant('{autopf}\Berill');
    WizardForm.SelectDirLabel.Caption := CustomMessage('MovedInstallation');
  end else if ExistingDirectory <> '' then begin
    WizardForm.DirEdit.Text := ExistingDirectory;
    WizardForm.DirEdit.Enabled := False;
    WizardForm.DirBrowseButton.Enabled := False;
    WizardForm.SelectDirLabel.Caption := CustomMessage('ExistingInstallation');
  end;
end;

procedure CurPageChanged(CurPageID: Integer);
var
  Mode: Integer;
begin
  if CurPageID = wpReady then begin
    Mode := UpdateMode(ExistingVersion, '{#AppVersion}');
    if Mode = 1 then WizardForm.NextButton.Caption := CustomMessage('RepairButton')
    else if Mode = 2 then WizardForm.NextButton.Caption := CustomMessage('UpdateButton');
  end;
end;

{ An installation by an older, Windows Installer based setup is removed before the files are copied: its package
  owns the same folder and shortcuts. The user's data lives in their profile and stays. }
function RemoveMsiInstallation: String;
var
  ExitCode: Integer;
  LogFile: String;
begin
  Result := '';
  ForceDirectories(ExpandConstant('{localappdata}\Berill\Installer Logs'));
  LogFile := ExpandConstant('{localappdata}\Berill\Installer Logs\remove-') +
    GetDateTimeString('yyyymmdd-hhnnss', '-', ':') + '.log';
  RemovePage.SetText(CustomMessage('RemovingPrevious'), CustomMessage('RemovingPreviousWait'));
  RemovePage.Show;
  RemovePage.Animate;
  try
    if not Exec(ExpandConstant('{sys}\msiexec.exe'), '/x ' + ExistingProduct + ' /qn /norestart /L*v "' + LogFile + '"',
      '', SW_HIDE, ewWaitUntilTerminated, ExitCode) then
      Result := FmtMessage(CustomMessage('StartFailed'), [SysErrorMessage(ExitCode)])
    else if (ExitCode = 0) or (ExitCode = 3010) then begin
      PreviousRemoved := True;
      RestartRequired := ExitCode = 3010;
    end else if ExitCode = 1618 then
      Result := CustomMessage('InstallBusy')
    else if ExitCode = 1602 then
      Result := CustomMessage('InstallCancelled')
    else
      Result := FmtMessage(CustomMessage('RemoveFailed'), [IntToStr(ExitCode), LogFile]);
    Log('Windows Installer removal exit code: ' + IntToStr(ExitCode));
  finally
    RemovePage.Hide;
  end;
end;

{ Every Berill.exe started from Folder: the app and the MCP bridges AI assistants start, which Restart Manager does
  not close. A file one of them holds could only be replaced, or deleted, after a restart. }
function BerillProcesses(Folder: String): Variant;
var
  Wmi: Variant;
begin
  Wmi := CreateOleObject('WbemScripting.SWbemLocator');
  Result := Wmi.ConnectServer('.', 'root\CIMV2').ExecQuery(
    'SELECT ProcessId, ExecutablePath FROM Win32_Process WHERE Name = ''Berill.exe''');
end;

function InFolder(Process: Variant; Prefix: String): Boolean;
var
  Path: Variant;
begin
  Path := Process.ExecutablePath;
  Result := not VarIsNull(Path) and (CompareText(Copy(String(Path), 1, Length(Prefix)), Prefix) = 0);
end;

function CountBerill(Folder: String): Integer;
var
  Processes, Process: Variant;
  Index: Integer;
  Prefix: String;
begin
  Result := 0;
  Prefix := AddBackslash(Folder);
  Processes := BerillProcesses(Folder);
  for Index := 0 to Processes.Count - 1 do begin
    Process := Processes.ItemIndex(Index);
    if InFolder(Process, Prefix) then
      Result := Result + 1;
  end;
end;

procedure StopBerill(Folder: String);
var
  Processes, Process: Variant;
  Index, Code: Integer;
  Prefix: String;
begin
  Prefix := AddBackslash(Folder);
  Processes := BerillProcesses(Folder);
  for Index := 0 to Processes.Count - 1 do begin
    Process := Processes.ItemIndex(Index);
    if InFolder(Process, Prefix) then begin
      Code := Process.Terminate(0);
      Log('Stopped Berill process ' + IntToStr(Process.ProcessId) + ': ' + IntToStr(Code));
    end;
  end;
end;

{ Closes Berill running from Folder; asks first, unless setup runs silently (an update started by the app itself). }
function CloseBerill(Folder: String): String;
var
  Attempt: Integer;
begin
  Result := '';
  if (Folder = '') or (CountBerill(Folder) = 0) then Exit;
  if not WizardSilent and
    (MsgBox(CustomMessage('CloseRunning'), mbConfirmation, MB_YESNO) <> IDYES) then begin
    Result := CustomMessage('StillRunning');
    Exit;
  end;
  StopBerill(Folder);
  for Attempt := 1 to 50 do begin
    if CountBerill(Folder) = 0 then Exit;
    Sleep(100);
  end;
  Result := CustomMessage('StillRunning');
end;

function PrepareToInstall(var NeedsRestart: Boolean): String;
begin
  Result := '';
  if PreviousRemoved then Exit;
  FindInstalledBerill;
  if DetectionError <> '' then begin
    Result := FmtMessage(CustomMessage('DetectionFailed'), [DetectionError]);
    Exit;
  end;
  if UpdateMode(ExistingVersion, '{#AppVersion}') = -1 then begin
    Result := FmtMessage(CustomMessage('NewerInstalled'), [ExistingVersion]);
    Exit;
  end;
  try
    Result := CloseBerill(WizardDirValue);
#ifndef TestInstall
    if (Result = '') and (ExistingDirectory <> '') then
      Result := CloseBerill(ExistingDirectory);
#endif
  except
    Log('Could not check running Berill: ' + GetExceptionMessage);
  end;
  if Result <> '' then Exit;
#ifndef TestInstall
  if ExistingProduct <> '' then
    Result := RemoveMsiInstallation;
#endif
end;

function NeedRestart: Boolean;
begin
  Result := RestartRequired;
end;

#ifdef Preview
function NextButtonClick(CurPageID: Integer): Boolean;
begin
  Result := CurPageID <> wpReady;
  if not Result then
    MsgBox(CustomMessage('PreviewOnly'), mbInformation, MB_OK);
end;
#endif
