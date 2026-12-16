$root=(Get-Location).Path   # im Projektordner ausführen
$env:JAVA_HOME="$root\tools\jdkx\jdk-17.0.21.1+2"; $env:ANDROID_HOME="$root\tools\sdk"
foreach($p in 'launcher-android','manager-android'){
  cd "$root\$p"; & "$root\tools\gradle-8.2\bin\gradle.bat" assembleRelease --no-daemon -q 2>&1 | Select-Object -Last 20
  if($LASTEXITCODE){ throw "$p Build fehlgeschlagen" }
  if($p -eq 'launcher-android'){
    Copy-Item app\build\outputs\apk\release\app-release.apk "$root\apk\launcher.apk" -Force
    Copy-Item "$root\apk\launcher.apk" "$root\manager-android\app\src\main\assets\launcher.apk" -Force
  }
}
cd $root
Copy-Item apk\launcher.apk zum-weitergeben\DennsLauncher.apk -Force
Copy-Item manager-android\app\build\outputs\apk\release\app-release.apk zum-weitergeben\DennLauncherManager-Handy.apk -Force
.\build.ps1
Copy-Item dist\DennLauncher-Setup.exe zum-weitergeben\ -Force
Get-ChildItem zum-weitergeben | Select Name,Length,LastWriteTime
