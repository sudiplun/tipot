#define Version GetEnv("VERSION_NAME")

[Setup]
AppId={{6E0B7C52-3E0C-4B0B-9C39-6A2F7E1D5A84}
AppName=Tipot
AppVersion={#Version}
AppPublisher=Tipot
AppPublisherURL=https://github.com/sudiplun/tipot
DefaultDirName={autopf}\Tipot
DisableProgramGroupPage=yes
PrivilegesRequired=lowest
ArchitecturesAllowed=x64compatible
ArchitecturesInstallIn64BitMode=x64compatible
MinVersion=10.0.17763
CloseApplications=force
SetupIconFile=tipot.ico
UninstallDisplayIcon={app}\tipot-desktop.exe
OutputDir=..\..\..\build\packages
OutputBaseFilename=Tipot-desktop-windows-x86_64-v{#Version}
SolidCompression=yes
WizardStyle=modern

[Tasks]
Name: desktopicon; Description: "{cm:CreateDesktopIcon}"; Flags: unchecked

[Files]
Source: "..\..\target\release\tipot-desktop.exe"; DestDir: "{app}"; Flags: ignoreversion
Source: "..\..\..\build\tipot-core.exe"; DestDir: "{app}"; Flags: ignoreversion

[Icons]
Name: "{autoprograms}\Tipot"; Filename: "{app}\tipot-desktop.exe"
Name: "{autodesktop}\Tipot"; Filename: "{app}\tipot-desktop.exe"; Tasks: desktopicon

[Run]
Filename: "{app}\tipot-desktop.exe"; Description: "{cm:LaunchProgram,Tipot}"; Flags: nowait postinstall skipifsilent
