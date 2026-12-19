# Baut DennLauncherManager.exe und den Installer DennLauncher-Setup.exe
#   .\build.ps1                      -> nutzt launcher.apk / iptv.apk, falls im Ordner "apk" vorhanden
#   .\build.ps1 -IncludeAdb          -> lädt Google platform-tools und packt sie in den Installer
param([switch]$IncludeAdb)
$ErrorActionPreference = 'Stop'
$root = $PSScriptRoot
$csc  = "$env:WINDIR\Microsoft.NET\Framework64\v4.0.30319\csc.exe"
$out  = Join-Path $root 'dist'
$stage = Join-Path $out 'payload'
Remove-Item $out -Recurse -Force -ErrorAction SilentlyContinue
New-Item -ItemType Directory -Force $stage | Out-Null

& $csc /nologo /target:winexe /out:"$stage\DennLauncherManager.exe" `
  /win32icon:"$root\windows\app.ico" /resource:"$root\windows\logo.png,logo.png" `
  /r:System.Windows.Forms.dll /r:System.Drawing.dll /r:System.IO.Compression.dll /r:System.IO.Compression.FileSystem.dll /r:System.Web.Extensions.dll `
  "$root\windows\Manager.cs" "$root\windows\SelfUpdate.cs" "$root\windows\LiveForm.cs" "$root\windows\StyleForm.cs"
if ($LASTEXITCODE) { throw 'Manager-Build fehlgeschlagen' }

$p = Join-Path $root 'apk\launcher.apk'
if (Test-Path $p) { Copy-Item $p $stage } else { Write-Warning 'apk\launcher.apk fehlt - wird nicht eingebettet.' }
# iptv.apk ist optional: nur Offline-Reserve. Normalerweise lädt der Manager das aktuelle Release von GitHub.
$p = Join-Path $root 'apk\iptv.apk'
if (Test-Path $p) { Copy-Item $p $stage }

if ($IncludeAdb) {
  $zip = Join-Path $out 'pt.zip'
  Invoke-WebRequest 'https://dl.google.com/android/repository/platform-tools-latest-windows.zip' -OutFile $zip
  Expand-Archive $zip $stage; Remove-Item $zip
}

Add-Type -AssemblyName System.IO.Compression.FileSystem
$payload = Join-Path $out 'payload.zip'
[IO.Compression.ZipFile]::CreateFromDirectory($stage, $payload)

& $csc /nologo /target:winexe /out:"$out\DennLauncher-Setup.exe" `
  /win32icon:"$root\windows\app.ico" `
  /r:System.Windows.Forms.dll /r:System.Drawing.dll /r:System.IO.Compression.dll /r:System.IO.Compression.FileSystem.dll `
  /resource:"$payload,payload.zip" "$root\windows\Setup.cs"
if ($LASTEXITCODE) { throw 'Setup-Build fehlgeschlagen' }
Write-Host "Fertig: $out\DennLauncher-Setup.exe"
