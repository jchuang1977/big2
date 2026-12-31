param([string]$Sdk='E:\Android\SDK',[string]$JavaHome='C:\Program Files\Eclipse Adoptium\jdk-17.0.16.8-hotspot')
$ErrorActionPreference='Stop'
$root=(Resolve-Path (Join-Path $PSScriptRoot '..')).Path
$out=Join-Path $root '.android-local'
$junit=(Get-ChildItem "$env:USERPROFILE\.gradle\caches\modules-2\files-2.1\junit\junit\4.13.2" -Recurse -Filter '*.jar' | Select-Object -First 1).FullName
if(-not $junit){throw 'Run :app:testDebugUnitTest first to cache JUnit.'}
$android=Join-Path $Sdk 'platforms\android-35\android.jar'
$uia=Join-Path $Sdk 'platforms\android-35\uiautomator.jar'
$d8=(Get-ChildItem (Join-Path $Sdk 'build-tools') -Filter d8.bat -Recurse | Sort-Object FullName -Descending | Select-Object -First 1).FullName
New-Item -ItemType Directory -Force "$out\uia-classes","$out\uia-dex" | Out-Null
& "$JavaHome\bin\javac.exe" -encoding UTF-8 -source 8 -target 8 -cp "$android;$uia;$junit" -d "$out\uia-classes" "$PSScriptRoot\device-tests\TeaUiTest.java"
if($LASTEXITCODE -ne 0){throw 'Device test compilation failed'}
& $d8 --min-api 26 --lib $android --lib $uia --lib $junit --output "$out\uia-dex" "$out\uia-classes\com\jchuang\big2\tools\TeaUiTest.class"
if($LASTEXITCODE -ne 0){throw 'Device test dex failed'}
& "$JavaHome\bin\jar.exe" cf "$out\tea-ui-tests.jar" -C "$out\uia-dex" classes.dex
if($LASTEXITCODE -ne 0){throw 'Device test packaging failed'}
Write-Output "$out\tea-ui-tests.jar"
