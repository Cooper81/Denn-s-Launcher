# Veröffentlicht die Dateien aus zum-weitergeben als GitHub-Release. Version und Text: oberster Abschnitt in CHANGELOG.md
# Aufruf im Projektordner nach art\build-all.ps1
$ErrorActionPreference = 'Stop'
$log = Get-Content -Raw -Encoding UTF8 CHANGELOG.md
$m = [regex]::Match($log, '(?ms)^## (\S+)\s*\r?\n(.*?)(?=^## |\z)')
$version = $m.Groups[1].Value
$files = 'DennLauncherManager-Handy.apk', 'DennLauncher-Setup.exe', 'DennsLauncher.apk' | ForEach-Object { "zum-weitergeben\$_" }
$sums = $files | ForEach-Object { '{0}  {1}' -f (Get-FileHash $_ -Algorithm SHA256).Hash.ToLower(), (Split-Path $_ -Leaf) }
[IO.File]::WriteAllText("$PWD\zum-weitergeben\SHA256SUMS.txt", ($sums -join "`n") + "`n")
$notes = "$PWD\zum-weitergeben\notes.md"
[IO.File]::WriteAllText($notes, $m.Groups[2].Value.Trim())
gh release create "v$version" @files zum-weitergeben\SHA256SUMS.txt --repo Cooper81/Denn-s-Launcher --title "Denn's Launcher $version" --notes-file $notes
Remove-Item $notes
