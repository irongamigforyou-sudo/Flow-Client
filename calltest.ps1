# Plays a real call between two copies of the game on this PC, using a local call server.
# With "-Test shop" it plays through the cosmetics shop instead, and with "-Test social" through friends, trades, emotes and the owner's page. "-Test features" needs only one copy: map, zoom, HUD and Boost. So does "-Test look", which only takes pictures, and "-Test rec" for the recorder. Run "-Test rescue" after that one, to see the recording it cut off being saved.
param([string]$Test = 'call')
$r = $PSScriptRoot
if (-not $env:JAVA_HOME) { $env:JAVA_HOME = "$env:USERPROFILE\.jdks\openjdk-26.0.1" }
Set-Location $r
& "$r\gradlew.bat" :relay:installDist :mod:compileCalltestJava -q --console=plain
if (-not $?) { exit 1 }
$old = "$r\relay\build\test-data.json", "$r\relay\build\test-data-board.json", "$r\relay\build\test-shop", "$r\mod\run\a\home", "$r\mod\run\b\home"
if ($Test -eq 'rec') { $old += "$r\mod\run\a\videos" }
foreach ($o in $old) { if (Test-Path $o) { Remove-Item $o -Recurse -Force } }
$relay = Start-Process "$env:JAVA_HOME\bin\java.exe" -ArgumentList '-cp', "`"$r\relay\build\install\relay\lib\*`"", 'dev.flowza.relay.Relay', '--dev', '--port', '8799', '--data', "`"$r\relay\build\test-data.json`"", '--shop', "`"$r\relay\build\test-shop`"", '--owner', 'd66b9e36-7b33-32d9-8fc7-eddeca87be35' -PassThru -WindowStyle Hidden -RedirectStandardOutput "$r\relay\build\relay.log" -RedirectStandardError "$r\relay\build\relay.err"
$a = Start-Process "$r\gradlew.bat" -ArgumentList ':mod:runCallTestA', "-PflowTest=$Test", '--console=plain' -PassThru -WindowStyle Hidden -RedirectStandardOutput "$r\mod\run\A.log" -RedirectStandardError "$r\mod\run\A.err"
# The second copy reuses the first one's command line. A second Gradle would recompile classes the first copy is using.
$b = $null
$game = $null
if ($Test -notin 'features', 'look', 'rec', 'rescue') {
for ($i = 0; $i -lt 60 -and -not $game; $i++) {
	Start-Sleep -Milliseconds 500
	$game = Get-CimInstance Win32_Process -Filter "Name='java.exe'" | Where-Object { $_.CommandLine -match 'flow\.testRole=a' } | Select-Object -First 1
}
$line = $game.CommandLine.Replace('flow.testRole=a', 'flow.testRole=b').Replace('FlowTestA', 'FlowTestB')
$arguments = $line.Substring($line.IndexOf('java.exe') + 8).TrimStart('"', ' ')
$b = Start-Process $game.ExecutablePath -ArgumentList $arguments -WorkingDirectory "$r\mod\run\b" -PassThru -WindowStyle Hidden -RedirectStandardOutput "$r\mod\run\B.log" -RedirectStandardError "$r\mod\run\B.err"
}
$games = @($a, $b) | Where-Object { $_ }
$limit = (Get-Date).AddSeconds($(if ($Test -eq 'rec') { 125 } else { 95 }))
foreach ($g in $games) { $g.WaitForExit([int][Math]::Max(1, ($limit - (Get-Date)).TotalMilliseconds)) | Out-Null }
foreach ($p in @($relay) + $games) { if (-not $p.HasExited) { taskkill /PID $p.Id /T /F | Out-Null } }
foreach ($x in @('A', 'B')[0..($games.Count - 1)]) {
	"--- $x"
	Select-String "$r\mod\run\$x.log" -Pattern 'CALLTEST|\(Flow Client\)|What went wrong|Reported exception' | ForEach-Object Line
	Get-Content "$r\mod\run\$x.err" -TotalCount 8
}
Get-Content "$r\relay\build\relay.err"