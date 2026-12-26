; Script generated for Inno Setup 6 - Aksesibel Music Player (Windows)
#ifndef AppVersion
  #define AppVersion "1.0.0"
#endif

[Setup]
AppId={{8D6B4F7A-9C3E-4B1E-A2E1-95F7A3E10100}
AppName=Aksesibel Music Player
AppVersion={#AppVersion}
AppVerName=Aksesibel Music Player v{#AppVersion}
AppPublisher=Kiflly Lombok
AppPublisherURL=mailto:zulkifli94@gmail.com
AppSupportURL=mailto:zulkifli94@gmail.com
AppSupportPhone=081917256151
DefaultDirName={autopf}\Aksesibel Music Player
DefaultGroupName=Aksesibel Music Player
AllowNoIcons=yes
PrivilegesRequired=admin
PrivilegesRequiredOverridesAllowed=dialog
OutputDir=..\windows\dist
OutputBaseFilename=Setup_Aksesibel_Music_Player_v{#AppVersion}
Compression=lzma2
SolidCompression=yes
WizardStyle=modern
ChangesAssociations=yes
UninstallDisplayIcon={app}\AksesibelMusicPlayer.exe
UninstallDisplayName=Aksesibel Music Player

[Languages]
Name: "english"; MessagesFile: "compiler:Default.isl"

[Messages]
WelcomeLabel1=Selamat Datang di Aplikasi Aksesibel Music Player by Kiflly Lombok
WelcomeLabel2=Selamat datang di aplikasi Aksesibel Music Player by Kiflly Lombok.%n%nProgram ini akan menginstal Aksesibel Music Player v{#AppVersion} secara permanen di komputer Anda (beserta Uninstaller dan dukungan Open With / Pemutar Bawaan).%n%nKontak Developer (Kiflly Lombok):%n- WhatsApp: 081917256151%n- Email: zulkifli94@gmail.com%n%nTekan Lanjut (Next / Enter) untuk memulai penginstalan.
FinishedHeadingLabel=Penginstalan Selesai - Aksesibel Music Player
FinishedLabel=Aksesibel Music Player by Kiflly Lombok telah berhasil diinstal di komputer Anda.%n%nKontak Developer:%nWhatsApp: 081917256151 | Email: zulkifli94@gmail.com

[Tasks]
Name: "desktopicon"; Description: "Buat pintasan di Desktop (Create a &desktop shortcut)"; GroupDescription: "Pintasan Tambahan:"
Name: "fileassoc"; Description: "Daftarkan ke menu Open With & Pemutar Bawaan Windows (.mp3, .wav, .flac, .m4a, .mp4, dll.)"; GroupDescription: "Asosiasi File Media:"

[Files]
Source: "..\windows\dist\AksesibelMusicPlayer\*"; DestDir: "{app}"; Flags: ignoreversion recursesubdirs createallsubdirs

[Icons]
Name: "{group}\Aksesibel Music Player"; Filename: "{app}\AksesibelMusicPlayer.exe"
Name: "{group}\Uninstall Aksesibel Music Player"; Filename: "{uninstallexe}"
Name: "{autodesktop}\Aksesibel Music Player"; Filename: "{app}\AksesibelMusicPlayer.exe"; Tasks: desktopicon

[Registry]
; Explorer Open With (Applications\AksesibelMusicPlayer.exe)
Root: HKA; Subkey: "Software\Classes\Applications\AksesibelMusicPlayer.exe"; ValueType: string; ValueName: "FriendlyAppName"; ValueData: "Aksesibel Music Player"; Tasks: fileassoc; Flags: uninsdeletekey
Root: HKA; Subkey: "Software\Classes\Applications\AksesibelMusicPlayer.exe\DefaultIcon"; ValueType: string; ValueName: ""; ValueData: """{app}\AksesibelMusicPlayer.exe"",0"; Tasks: fileassoc
Root: HKA; Subkey: "Software\Classes\Applications\AksesibelMusicPlayer.exe\shell\open\command"; ValueType: string; ValueName: ""; ValueData: """{app}\AksesibelMusicPlayer.exe"" ""%1"""; Tasks: fileassoc
Root: HKA; Subkey: "Software\Classes\Applications\AksesibelMusicPlayer.exe\SupportedTypes"; ValueType: string; ValueName: ".mp3"; ValueData: ""; Tasks: fileassoc
Root: HKA; Subkey: "Software\Classes\Applications\AksesibelMusicPlayer.exe\SupportedTypes"; ValueType: string; ValueName: ".m4a"; ValueData: ""; Tasks: fileassoc
Root: HKA; Subkey: "Software\Classes\Applications\AksesibelMusicPlayer.exe\SupportedTypes"; ValueType: string; ValueName: ".flac"; ValueData: ""; Tasks: fileassoc
Root: HKA; Subkey: "Software\Classes\Applications\AksesibelMusicPlayer.exe\SupportedTypes"; ValueType: string; ValueName: ".wav"; ValueData: ""; Tasks: fileassoc
Root: HKA; Subkey: "Software\Classes\Applications\AksesibelMusicPlayer.exe\SupportedTypes"; ValueType: string; ValueName: ".ogg"; ValueData: ""; Tasks: fileassoc
Root: HKA; Subkey: "Software\Classes\Applications\AksesibelMusicPlayer.exe\SupportedTypes"; ValueType: string; ValueName: ".opus"; ValueData: ""; Tasks: fileassoc
Root: HKA; Subkey: "Software\Classes\Applications\AksesibelMusicPlayer.exe\SupportedTypes"; ValueType: string; ValueName: ".aac"; ValueData: ""; Tasks: fileassoc
Root: HKA; Subkey: "Software\Classes\Applications\AksesibelMusicPlayer.exe\SupportedTypes"; ValueType: string; ValueName: ".wma"; ValueData: ""; Tasks: fileassoc
Root: HKA; Subkey: "Software\Classes\Applications\AksesibelMusicPlayer.exe\SupportedTypes"; ValueType: string; ValueName: ".mp4"; ValueData: ""; Tasks: fileassoc
Root: HKA; Subkey: "Software\Classes\Applications\AksesibelMusicPlayer.exe\SupportedTypes"; ValueType: string; ValueName: ".mkv"; ValueData: ""; Tasks: fileassoc
Root: HKA; Subkey: "Software\Classes\Applications\AksesibelMusicPlayer.exe\SupportedTypes"; ValueType: string; ValueName: ".webm"; ValueData: ""; Tasks: fileassoc
Root: HKA; Subkey: "Software\Classes\Applications\AksesibelMusicPlayer.exe\SupportedTypes"; ValueType: string; ValueName: ".mov"; ValueData: ""; Tasks: fileassoc
Root: HKA; Subkey: "Software\Classes\Applications\AksesibelMusicPlayer.exe\SupportedTypes"; ValueType: string; ValueName: ".avi"; ValueData: ""; Tasks: fileassoc

; ProgID AksesibelMusicPlayer.Media
Root: HKA; Subkey: "Software\Classes\AksesibelMusicPlayer.Media"; ValueType: string; ValueName: ""; ValueData: "Aksesibel Music Player Media"; Tasks: fileassoc; Flags: uninsdeletekey
Root: HKA; Subkey: "Software\Classes\AksesibelMusicPlayer.Media"; ValueType: string; ValueName: "FriendlyTypeName"; ValueData: "Aksesibel Music Player Media"; Tasks: fileassoc
Root: HKA; Subkey: "Software\Classes\AksesibelMusicPlayer.Media\DefaultIcon"; ValueType: string; ValueName: ""; ValueData: """{app}\AksesibelMusicPlayer.exe"",0"; Tasks: fileassoc
Root: HKA; Subkey: "Software\Classes\AksesibelMusicPlayer.Media\shell\open\command"; ValueType: string; ValueName: ""; ValueData: """{app}\AksesibelMusicPlayer.exe"" ""%1"""; Tasks: fileassoc

; OpenWithProgids
Root: HKA; Subkey: "Software\Classes\.mp3\OpenWithProgids"; ValueType: string; ValueName: "AksesibelMusicPlayer.Media"; ValueData: ""; Tasks: fileassoc; Flags: uninsdeletevalue
Root: HKA; Subkey: "Software\Classes\.m4a\OpenWithProgids"; ValueType: string; ValueName: "AksesibelMusicPlayer.Media"; ValueData: ""; Tasks: fileassoc; Flags: uninsdeletevalue
Root: HKA; Subkey: "Software\Classes\.flac\OpenWithProgids"; ValueType: string; ValueName: "AksesibelMusicPlayer.Media"; ValueData: ""; Tasks: fileassoc; Flags: uninsdeletevalue
Root: HKA; Subkey: "Software\Classes\.wav\OpenWithProgids"; ValueType: string; ValueName: "AksesibelMusicPlayer.Media"; ValueData: ""; Tasks: fileassoc; Flags: uninsdeletevalue
Root: HKA; Subkey: "Software\Classes\.ogg\OpenWithProgids"; ValueType: string; ValueName: "AksesibelMusicPlayer.Media"; ValueData: ""; Tasks: fileassoc; Flags: uninsdeletevalue
Root: HKA; Subkey: "Software\Classes\.opus\OpenWithProgids"; ValueType: string; ValueName: "AksesibelMusicPlayer.Media"; ValueData: ""; Tasks: fileassoc; Flags: uninsdeletevalue
Root: HKA; Subkey: "Software\Classes\.aac\OpenWithProgids"; ValueType: string; ValueName: "AksesibelMusicPlayer.Media"; ValueData: ""; Tasks: fileassoc; Flags: uninsdeletevalue
Root: HKA; Subkey: "Software\Classes\.wma\OpenWithProgids"; ValueType: string; ValueName: "AksesibelMusicPlayer.Media"; ValueData: ""; Tasks: fileassoc; Flags: uninsdeletevalue
Root: HKA; Subkey: "Software\Classes\.mp4\OpenWithProgids"; ValueType: string; ValueName: "AksesibelMusicPlayer.Media"; ValueData: ""; Tasks: fileassoc; Flags: uninsdeletevalue
Root: HKA; Subkey: "Software\Classes\.mkv\OpenWithProgids"; ValueType: string; ValueName: "AksesibelMusicPlayer.Media"; ValueData: ""; Tasks: fileassoc; Flags: uninsdeletevalue
Root: HKA; Subkey: "Software\Classes\.webm\OpenWithProgids"; ValueType: string; ValueName: "AksesibelMusicPlayer.Media"; ValueData: ""; Tasks: fileassoc; Flags: uninsdeletevalue
Root: HKA; Subkey: "Software\Classes\.mov\OpenWithProgids"; ValueType: string; ValueName: "AksesibelMusicPlayer.Media"; ValueData: ""; Tasks: fileassoc; Flags: uninsdeletevalue
Root: HKA; Subkey: "Software\Classes\.avi\OpenWithProgids"; ValueType: string; ValueName: "AksesibelMusicPlayer.Media"; ValueData: ""; Tasks: fileassoc; Flags: uninsdeletevalue

; Windows Default Apps / Capabilities
Root: HKA; Subkey: "Software\AksesibelMusicPlayer\Capabilities"; ValueType: string; ValueName: "ApplicationName"; ValueData: "Aksesibel Music Player"; Tasks: fileassoc; Flags: uninsdeletekey
Root: HKA; Subkey: "Software\AksesibelMusicPlayer\Capabilities"; ValueType: string; ValueName: "ApplicationDescription"; ValueData: "Pemutar musik dan video aksesibel ramah pembaca layar (NVDA/JAWS) by Kiflly Lombok."; Tasks: fileassoc
Root: HKA; Subkey: "Software\AksesibelMusicPlayer\Capabilities\FileAssociations"; ValueType: string; ValueName: ".mp3"; ValueData: "AksesibelMusicPlayer.Media"; Tasks: fileassoc
Root: HKA; Subkey: "Software\AksesibelMusicPlayer\Capabilities\FileAssociations"; ValueType: string; ValueName: ".m4a"; ValueData: "AksesibelMusicPlayer.Media"; Tasks: fileassoc
Root: HKA; Subkey: "Software\AksesibelMusicPlayer\Capabilities\FileAssociations"; ValueType: string; ValueName: ".flac"; ValueData: "AksesibelMusicPlayer.Media"; Tasks: fileassoc
Root: HKA; Subkey: "Software\AksesibelMusicPlayer\Capabilities\FileAssociations"; ValueType: string; ValueName: ".wav"; ValueData: "AksesibelMusicPlayer.Media"; Tasks: fileassoc
Root: HKA; Subkey: "Software\AksesibelMusicPlayer\Capabilities\FileAssociations"; ValueType: string; ValueName: ".ogg"; ValueData: "AksesibelMusicPlayer.Media"; Tasks: fileassoc
Root: HKA; Subkey: "Software\AksesibelMusicPlayer\Capabilities\FileAssociations"; ValueType: string; ValueName: ".opus"; ValueData: "AksesibelMusicPlayer.Media"; Tasks: fileassoc
Root: HKA; Subkey: "Software\AksesibelMusicPlayer\Capabilities\FileAssociations"; ValueType: string; ValueName: ".aac"; ValueData: "AksesibelMusicPlayer.Media"; Tasks: fileassoc
Root: HKA; Subkey: "Software\AksesibelMusicPlayer\Capabilities\FileAssociations"; ValueType: string; ValueName: ".wma"; ValueData: "AksesibelMusicPlayer.Media"; Tasks: fileassoc
Root: HKA; Subkey: "Software\AksesibelMusicPlayer\Capabilities\FileAssociations"; ValueType: string; ValueName: ".mp4"; ValueData: "AksesibelMusicPlayer.Media"; Tasks: fileassoc
Root: HKA; Subkey: "Software\AksesibelMusicPlayer\Capabilities\FileAssociations"; ValueType: string; ValueName: ".mkv"; ValueData: "AksesibelMusicPlayer.Media"; Tasks: fileassoc
Root: HKA; Subkey: "Software\AksesibelMusicPlayer\Capabilities\FileAssociations"; ValueType: string; ValueName: ".webm"; ValueData: "AksesibelMusicPlayer.Media"; Tasks: fileassoc
Root: HKA; Subkey: "Software\AksesibelMusicPlayer\Capabilities\FileAssociations"; ValueType: string; ValueName: ".mov"; ValueData: "AksesibelMusicPlayer.Media"; Tasks: fileassoc
Root: HKA; Subkey: "Software\AksesibelMusicPlayer\Capabilities\FileAssociations"; ValueType: string; ValueName: ".avi"; ValueData: "AksesibelMusicPlayer.Media"; Tasks: fileassoc
Root: HKA; Subkey: "Software\RegisteredApplications"; ValueType: string; ValueName: "Aksesibel Music Player"; ValueData: "Software\AksesibelMusicPlayer\Capabilities"; Tasks: fileassoc; Flags: uninsdeletevalue

[Run]
Filename: "{app}\AksesibelMusicPlayer.exe"; Description: "Jalankan Aksesibel Music Player sekarang"; Flags: nowait postinstall skipifsilent
