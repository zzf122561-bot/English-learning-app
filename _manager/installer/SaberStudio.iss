; Manager-owned installer for the existing, verified Studio 0.1.0 directory.
; Compile with Inno Setup 7.1.1 x64. All binary/private inputs stay outside Git.
#ifndef PayloadRoot
  #error PayloadRoot must identify the prepared, locally verified input directory.
#endif
#ifndef ProgramRoot
  #error ProgramRoot must identify the archived SaberStudio directory.
#endif
#ifndef OutputRoot
  #error OutputRoot is required.
#endif
#ifndef SharedRoot
  #define SharedRoot "D:\CodexData"
#endif
#ifndef InstallerAppId
  #define InstallerAppId "saber.Studio.Windows.Personal"
#endif
#ifndef SetupNumber
  #error A numeric setup revision is required
#endif
#ifndef SetupLabel
  #error A three digit setup label is required
#endif
#ifndef OutputName
  #define OutputName "SaberStudio-0.1.0-Setup." + SetupLabel + "-x64"
#endif

[Setup]
AppId={#InstallerAppId}
AppName=saber Studio
AppVersion=0.1.0
AppVerName=saber Studio 0.1.0 · 安装包 {#SetupLabel}
AppPublisher=saber 个人学习工作台
VersionInfoVersion=0.1.0.{#SetupNumber}
VersionInfoDescription=saber Studio 离线安装包
DefaultDirName={localappdata}\Programs\saber Studio
DefaultGroupName=saber Studio
DisableDirPage=no
AlwaysShowDirOnReadyPage=yes
DisableProgramGroupPage=yes
UsePreviousAppDir=yes
PrivilegesRequired=lowest
ArchitecturesAllowed=x64compatible
ArchitecturesInstallIn64BitMode=x64compatible
MinVersion=10.0.17763
WizardStyle=modern
WizardSizePercent=115
SetupLogging=yes
OutputDir={#OutputRoot}
OutputBaseFilename={#OutputName}
Compression=lzma2/normal
SolidCompression=yes
LZMAUseSeparateProcess=yes
DiskSpanning=no
UninstallDisplayIcon={app}\SaberStudio.exe
CloseApplications=yes
RestartApplications=no
AllowNoIcons=yes
InfoBeforeFile={#PayloadRoot}\INSTALL-NOTES.txt

[Languages]
Name: "chinesesimp"; MessagesFile: "compiler:Languages\ChineseSimplified.isl"

[Tasks]
Name: "desktopicon"; Description: "创建桌面快捷方式"; GroupDescription: "启动入口："

[Files]
#include AddBackslash(PayloadRoot) + "program-files.iss"
Source: "{#PayloadRoot}\docs\*"; DestDir: "{app}\docs"; Flags: ignoreversion recursesubdirs createallsubdirs
Source: "{#PayloadRoot}\saber-installation.json"; DestDir: "{app}"; Flags: ignoreversion
; Provision the SAME canonical shared paths. These are not copies inside {app}.
; Existing shared installations are never patched or removed by this installer.
Source: "{#PayloadRoot}\skill\*"; DestDir: "{#SharedRoot}\skills\english-vocabulary-story"; Check: NeedsSkill; Flags: onlyifdoesntexist uninsneveruninstall recursesubdirs createallsubdirs
Source: "{#PayloadRoot}\seed\vocabulary.sqlite3"; DestDir: "{#SharedRoot}\skills-data\english-vocabulary-story"; Check: NeedsVocabulary; Flags: onlyifdoesntexist uninsneveruninstall

[Icons]
Name: "{group}\saber Studio"; Filename: "{app}\SaberStudio.exe"; WorkingDir: "{app}"
Name: "{group}\使用教程"; Filename: "{app}\docs\saber-Studio-Windows-使用教程.pdf"
Name: "{group}\AI 交接说明"; Filename: "{app}\docs\英语语境短文生成器-交接说明.md"
Name: "{group}\卸载 saber Studio"; Filename: "{uninstallexe}"
Name: "{autodesktop}\saber Studio"; Filename: "{app}\SaberStudio.exe"; WorkingDir: "{app}"; Tasks: desktopicon

[Run]
Filename: "{app}\SaberStudio.exe"; Description: "启动 saber Studio"; Flags: nowait postinstall skipifsilent unchecked
Filename: "{app}\docs\saber-Studio-Windows-使用教程.pdf"; Description: "打开使用教程"; Flags: shellexec postinstall skipifsilent unchecked

[Code]
var
  AddSharedSkill, AddVocabulary: Boolean;

function NeedsSkill: Boolean;
begin
  Result := AddSharedSkill;
end;

function NeedsVocabulary: Boolean;
begin
  Result := AddVocabulary;
end;

function IsInside(const ChildPath, ParentPath: String): Boolean;
var C, P: String;
begin
  C := Lowercase(AddBackslash(ExpandFileName(ChildPath)));
  P := Lowercase(AddBackslash(ExpandFileName(ParentPath)));
  Result := Pos(P, C) = 1;
end;

function InitializeSetup: Boolean;
var SkillDir, DbPath: String;
begin
  Result := False;
  if not DirExists(ExtractFileDrive('{#SharedRoot}') + '\') then begin
    MsgBox('当前版本的共享词库固定使用 {#SharedRoot}。请先准备该盘符，再安装。程序本身可安装到其他位置；本安装包不会另建一套词号。', mbError, MB_OK);
    Exit;
  end;
  SkillDir := '{#SharedRoot}\skills\english-vocabulary-story';
  DbPath := '{#SharedRoot}\skills-data\english-vocabulary-story\vocabulary.sqlite3';
  AddSharedSkill := not DirExists(SkillDir);
  if not AddSharedSkill and
     (not FileExists(SkillDir + '\SKILL.md') or
      not FileExists(SkillDir + '\scripts\vocab_story.py')) then begin
    MsgBox('共享 Skill 目录已存在但不完整。为避免覆盖已有维护内容，安装停止。请让总控修复：' + SkillDir, mbError, MB_OK);
    Exit;
  end;
  AddVocabulary := not FileExists(DbPath);
  if AddVocabulary and (FileExists(DbPath + '-wal') or FileExists(DbPath + '-journal')) then begin
    MsgBox('发现词库残留日志，但主文件缺失。请先恢复现有词库；本次不写入安装包中的快照。', mbError, MB_OK);
    Exit;
  end;
  Log('Canonical shared Skill first installation: ' + IntToStr(Ord(AddSharedSkill)));
  Log('Vocabulary snapshot first installation: ' + IntToStr(Ord(AddVocabulary)));
  Result := True;
end;

function PrepareToInstall(var NeedsRestart: Boolean): String;
var AppPath, SkillDir, DbPath: String;
begin
  Result := '';
  AppPath := ExpandConstant('{app}');
  SkillDir := '{#SharedRoot}\skills\english-vocabulary-story';
  DbPath := '{#SharedRoot}\skills-data\english-vocabulary-story\vocabulary.sqlite3';
  if (CompareText(AddBackslash(AppPath), AddBackslash(ExtractFileDrive(AppPath))) = 0) or
     IsInside(AppPath, '{#SharedRoot}') or IsInside('{#SharedRoot}', AppPath) or
     IsInside(AppPath, ExpandConstant('{localappdata}\saber\Studio')) or
     IsInside(ExpandConstant('{localappdata}\saber\Studio'), AppPath) then begin
    Result := '请选择独立的程序文件夹；不能选择盘符根目录、共享词库目录或工作数据目录。';
    Exit;
  end;
  if DirExists(AppPath) and not FileExists(AppPath + '\saber-installation.json') and
     (FileExists(AppPath + '\SaberStudio.exe') or DirExists(AppPath + '\_internal')) then begin
    Result := '这个目录已有未经本安装器登记的程序。请选择新的安装文件夹，保留旧目录及发布归档。';
    Exit;
  end;
  // Re-check after wizard interaction, before any files are installed.
  if AddSharedSkill and DirExists(SkillDir) then begin
    Result := '选择目录期间共享 Skill 状态发生变化。请关闭安装器并重新打开。';
    Exit;
  end;
  if AddVocabulary and (FileExists(DbPath) or FileExists(DbPath + '-wal') or FileExists(DbPath + '-journal')) then begin
    Result := '选择目录期间词库状态发生变化。请关闭安装器并重新打开；已有数据不会覆盖。';
    Exit;
  end;
end;

function UpdateReadyMemo(Space, NewLine, MemoUserInfoInfo, MemoDirInfo,
  MemoTypeInfo, MemoComponentsInfo, MemoGroupInfo, MemoTasksInfo: String): String;
var SharedInfo: String;
begin
  SharedInfo := '共享资源：{#SharedRoot}' + NewLine;
  if AddSharedSkill then SharedInfo := SharedInfo + Space + '首次部署共享 Skill。' + NewLine
  else SharedInfo := SharedInfo + Space + '保留现有共享 Skill。' + NewLine;
  if AddVocabulary then SharedInfo := SharedInfo + Space + '首次恢复安装包内词库快照；沿用既有编号和历史。'
  else SharedInfo := SharedInfo + Space + '保留现有词库，不用快照覆盖。';
  Result := MemoDirInfo + NewLine + NewLine + SharedInfo + NewLine + NewLine + MemoTasksInfo;
end;
