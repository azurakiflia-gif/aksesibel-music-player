param(
    [switch]$InstallInno = $false
)

$ErrorActionPreference = "Stop"
$RepoRoot = Resolve-Path (Join-Path $PSScriptRoot "..")
$VenvPy = Join-Path $PSScriptRoot ".venv\Scripts\python.exe"

if (-not (Test-Path $VenvPy)) {
    throw "Virtual environment windows\.venv tidak ditemukan."
}

$DllPath = Join-Path $PSScriptRoot "bin\libmpv-2.dll"
if (-not (Test-Path $DllPath)) {
    throw "windows\bin\libmpv-2.dll tidak ditemukan."
}

$ffmpegCmd = Get-Command ffmpeg -ErrorAction SilentlyContinue
$addBinArgs = @("--add-binary", "$DllPath;.")
if ($ffmpegCmd) {
    $addBinArgs += @("--add-binary", "$($ffmpegCmd.Source);.")
}

# Ensure gitignored windows\local_secrets.json holds MVSEP_API_TOKEN for packaged Windows builds
$SecretsJson = Join-Path $PSScriptRoot "local_secrets.json"
$LocalProps = Join-Path $RepoRoot "android\local.properties"
if (-not (Test-Path $SecretsJson)) {
    $tok = ($env:MVSEP_API_TOKEN | Out-String).Trim()
    if (-not $tok -and (Test-Path $LocalProps)) {
        $line = Get-Content $LocalProps | Where-Object { $_ -match "^\s*MVSEP_API_TOKEN=" } | Select-Object -First 1
        if ($line) {
            $tok = ($line -split "=", 2)[1].Trim()
        }
    }
    if ($tok) {
        $jsonStr = (@{ MVSEP_API_TOKEN = $tok } | ConvertTo-Json)
        [System.IO.File]::WriteAllText($SecretsJson, $jsonStr, [System.Text.UTF8Encoding]::new($false))
    }
}
if (Test-Path $SecretsJson) {
    $addBinArgs += @("--add-data", "$SecretsJson;windows", "--add-data", "$SecretsJson;.")
}

Push-Location $RepoRoot
try {
    & $VenvPy -m PyInstaller `
        --noconfirm `
        --clean `
        --windowed `
        --name "AksesibelMusicPlayer" `
        --distpath "windows\dist" `
        --workpath "windows\build" `
        --specpath "windows\build" `
        --paths "$RepoRoot" `
        --hidden-import "wx" `
        --hidden-import "mpv" `
        --hidden-import "yt_dlp" `
        --hidden-import "accessible_output2" `
        --hidden-import "webview" `
        --hidden-import "mutagen" `
        @addBinArgs `
        "windows\main.py"

    Write-Output "Build selesai: windows\dist\AksesibelMusicPlayer\AksesibelMusicPlayer.exe"

    if ($InstallInno) {
        $isccCandidates = @(
            "${env:ProgramFiles(x86)}\Inno Setup 6\ISCC.exe",
            "${env:ProgramFiles}\Inno Setup 6\ISCC.exe",
            "${env:LOCALAPPDATA}\Programs\Inno Setup 6\ISCC.exe"
        )
        $iscc = $isccCandidates | Where-Object { Test-Path $_ } | Select-Object -First 1
        if (-not $iscc) {
            $cmd = Get-Command iscc -ErrorAction SilentlyContinue
            if ($cmd) { $iscc = $cmd.Source }
        }
        if (-not $iscc) {
            throw "ISCC.exe (Inno Setup 6) tidak ditemukan."
        }
        & $iscc (Join-Path $PSScriptRoot "installer.iss")
        if ($LASTEXITCODE -ne 0) {
            throw "Kompilasi Inno Setup gagal dengan kode keluar $LASTEXITCODE"
        }
        Write-Output "Installer selesai: windows\dist\Setup_Aksesibel_Music_Player_v1.0.0.exe"
    }
}
finally {
    Pop-Location
}
