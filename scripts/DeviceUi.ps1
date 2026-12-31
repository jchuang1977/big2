param([string]$Serial = '192.168.1.18:5555')
$script:Big2Adb = 'E:\Android\SDK\platform-tools\adb.exe'
$script:Big2Serial = $Serial
$script:Big2Artifacts = Join-Path $PSScriptRoot '..\.android-local\artifacts'
New-Item -ItemType Directory -Force -Path $script:Big2Artifacts | Out-Null
function Read-Big2Ui {
    & $script:Big2Adb -s $script:Big2Serial shell input keyevent 224
    $success = $false
    for ($attempt=0; $attempt -lt 3; $attempt++) {
        $output = & $script:Big2Adb -s $script:Big2Serial shell uiautomator dump /sdcard/big2-ui.xml 2>&1
        if (($output -join '') -match 'dumped to:') { $success = $true; break }
        Start-Sleep -Milliseconds 250
    }
    if (-not $success) { throw 'Fresh UI dump failed; refusing stale coordinates' }
    $file = Join-Path $script:Big2Artifacts ($script:Big2Serial.Replace(':','_') + '-ui.xml')
    & $script:Big2Adb -s $script:Big2Serial pull /sdcard/big2-ui.xml $file 2>&1 | Out-Null
    if ($LASTEXITCODE -ne 0) { throw 'Fresh UI pull failed' }
    [xml](Get-Content -LiteralPath $file -Raw)
}
function Show-Big2Ui {
    $doc = Read-Big2Ui
    $doc.SelectNodes('//node') | Where-Object { $_.text -or $_.'content-desc' } | ForEach-Object { '{0} | {1} | {2} | enabled={3}' -f $_.text,$_.'content-desc',$_.bounds,$_.enabled }
}
function Tap-Big2Text([string]$Text) {
    $doc = Read-Big2Ui
    $node = @($doc.SelectNodes('//node') | Where-Object { $_.text -eq $Text -or $_.'content-desc' -eq $Text }) | Select-Object -First 1
    if (-not $node) { throw "UI target not found: $Text" }
    $original = $node
    while ($node -and $node.clickable -ne 'true') {
        if ($node.enabled -eq 'false') { throw "UI target disabled: $Text" }
        $node = $node.ParentNode
    }
    if (-not $node) { $node = $original }
    if (-not $node -or $node.enabled -ne 'true') { throw "UI target disabled: $Text" }
    $match = [regex]::Match($node.bounds,'\[(\d+),(\d+)\]\[(\d+),(\d+)\]')
    if (-not $match.Success) { throw 'No bounds' }
    $x = [int]( ([int]$match.Groups[1].Value + [int]$match.Groups[3].Value) / 2 )
    $y = [int]( ([int]$match.Groups[2].Value + [int]$match.Groups[4].Value) / 2 )
    & $script:Big2Adb -s $script:Big2Serial shell input tap $x $y
}
function Save-Big2Screen([string]$Name) {
    & $script:Big2Adb -s $script:Big2Serial shell screencap -p /sdcard/big2-screen.png
    $path = Join-Path $script:Big2Artifacts "$Name.png"
    & $script:Big2Adb -s $script:Big2Serial pull /sdcard/big2-screen.png $path 2>&1 | Out-Null
    $path
}
function Scroll-Big2To([string]$Text) {
    for($attempt=0;$attempt -lt 5;$attempt++) {
        $doc=Read-Big2Ui
        if(@($doc.SelectNodes('//node') | Where-Object {$_.text -eq $Text -or $_.'content-desc' -eq $Text}).Count -gt 0){return}
        $scroll=$doc.SelectNodes('//node') | Where-Object {$_.scrollable -eq 'true' -and $_.class -ne 'android.widget.HorizontalScrollView'} | Select-Object -First 1
        if(-not $scroll){throw "No vertical scroll container for: $Text"}
        $bounds=[regex]::Match($scroll.bounds,'\[(\d+),(\d+)\]\[(\d+),(\d+)\]')
        if(-not $bounds.Success){throw 'No scroll bounds'}
        $x=([int]$bounds.Groups[1].Value+[int]$bounds.Groups[3].Value)/2
        $top=[int]$bounds.Groups[2].Value;$bottom=[int]$bounds.Groups[4].Value
        & $script:Big2Adb -s $script:Big2Serial shell input swipe ([int]$x) ([int]($bottom-($bottom-$top)*.15)) ([int]$x) ([int]($top+($bottom-$top)*.15)) 350
    }
    throw "UI target not found after bounded scrolling: $Text"
}
