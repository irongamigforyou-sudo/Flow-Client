# Builds "dist\Flow Client\Flow Client.exe", which runs without Java being installed.
$r = $PSScriptRoot
if (-not $env:JAVA_HOME) { $env:JAVA_HOME = "$env:USERPROFILE\.jdks\openjdk-26.0.1" }
Set-Location $r
& "$r\gradlew.bat" :launcher:installDist -q --console=plain
if (-not $?) { exit 1 }

# Wraps the picture from art\icon.ps1 as a Windows icon.
$png = [IO.File]::ReadAllBytes("$r\launcher\src\main\resources\flow.png")
$icon = "$r\launcher\build\flow.ico"
$w = New-Object IO.BinaryWriter ([IO.File]::Create($icon))
$w.Write([uint16]0); $w.Write([uint16]1); $w.Write([uint16]1)
$w.Write([byte]0); $w.Write([byte]0); $w.Write([byte]0); $w.Write([byte]0)
$w.Write([uint16]1); $w.Write([uint16]32); $w.Write([uint32]$png.Length); $w.Write([uint32]22)
$w.Write($png); $w.Close()

$app = "$r\dist\Flow Client"
$fresh = "$r\launcher\build\app"
if (Test-Path $fresh) { Remove-Item $fresh -Recurse -Force -ErrorAction Stop }
& "$env:JAVA_HOME\bin\jpackage.exe" --type app-image --name 'Flow Client' --app-version 1.0 --vendor Flow --dest $fresh `
	--icon $icon --input "$r\launcher\build\install\launcher\lib" --main-jar (Get-Item "$r\launcher\build\install\launcher\lib\launcher-*.jar").Name --main-class dev.flowza.launcher.Main `
	--add-modules 'java.se,jdk.unsupported,jdk.management,jdk.crypto.mscapi,jdk.zipfs' `
	--java-options '--enable-native-access=ALL-UNNAMED' --java-options '-Xmx256m' --java-options '-XX:+UseSerialGC'
if ($LASTEXITCODE) { exit 1 }
# The app can stay open while the new one is built. It is swapped in as soon as it is closed.
while (Get-Process 'Flow Client' -ErrorAction SilentlyContinue | Where-Object { $_.Path -eq "$app\Flow Client.exe" }) { Start-Sleep -Seconds 2 }
if (Test-Path $app) { Remove-Item $app -Recurse -Force -ErrorAction Stop }
New-Item -ItemType Directory -Force "$r\dist" | Out-Null
Move-Item "$fresh\Flow Client" $app
Get-Item "$app\Flow Client.exe"
