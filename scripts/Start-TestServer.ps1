param([string]$Bind = '127.0.0.1', [int]$Port = 8787)
$root = (Resolve-Path (Join-Path $PSScriptRoot '..')).Path
$libs = Join-Path $root 'server\build\install\server\lib\*'
if (-not (Test-Path (Join-Path $root 'server\build\install\server\bin\server.bat'))) { throw 'Run gradlew :server:installDist first.' }
if ($Bind -notin @('127.0.0.1','0.0.0.0') -or $Port -lt 1024 -or $Port -gt 65535) { throw 'Invalid test listener.' }
$artifacts = Join-Path $root '.android-local'
New-Item -ItemType Directory -Force -Path $artifacts | Out-Null
$previousBind = $env:BIG2_BIND
$previousPort = $env:PORT
try {
    $env:BIG2_BIND = $Bind
    $env:PORT = $Port.ToString()
    $java = (Get-Command java.exe).Source
    $process = Start-Process -FilePath $java -ArgumentList @('-classpath',('"' + $libs + '"'),'com.jchuang.big2.server.ServerKt') -WorkingDirectory $root -WindowStyle Hidden -PassThru -RedirectStandardOutput (Join-Path $artifacts 'server.stdout.log') -RedirectStandardError (Join-Path $artifacts 'server.stderr.log')
    $process.Id | Set-Content -LiteralPath (Join-Path $artifacts 'server.pid')
    "Test server PID=$($process.Id), bind=$Bind, port=$Port"
} finally { $env:BIG2_BIND=$previousBind; $env:PORT=$previousPort }
