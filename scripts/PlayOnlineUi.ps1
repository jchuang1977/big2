param([string]$Serial = '192.168.1.18:5555', [string]$Tag = 'online')
. (Join-Path $PSScriptRoot 'DeviceUi.ps1') -Serial $Serial
$rankNames=@('3','4','5','6','7','8','9','10','J','Q','K','A','2')
$suits=@('♣','♦','♥','♠')
for($attempt=0;$attempt -lt 75;$attempt++) {
    $doc=Read-Big2Ui
    $nodes=@($doc.SelectNodes('//node'))
    $texts=@($nodes | ForEach-Object {$_.text})
    if($texts -contains '再玩一局') {
        Save-Big2Screen "$Tag-complete"
        "ONLINE_UI_COMPLETE $Serial"
        return
    }
    if($texts -contains '知道了') { Tap-Big2Text '知道了';continue }
    if($texts -notcontains '輪到您出牌') { Start-Sleep -Milliseconds 500;continue }
    $hand=@();$table=@()
    foreach($node in $nodes) {
        if($node.'content-desc' -notlike '選牌 *') {continue}
        $label=$node.'content-desc'.Substring(3)
        $rank=$label.Substring(0,$label.Length-1)
        $suit=$label.Substring($label.Length-1)
        $value=[array]::IndexOf($rankNames,$rank)*4+[array]::IndexOf($suits,$suit)
        $bounds=[regex]::Match($node.bounds,'\[(\d+),(\d+)\]')
        $item=[pscustomobject]@{Text=$node.'content-desc';Value=$value}
        if([int]$bounds.Groups[2].Value -ge 650) {$hand+=$item}else{$table+=$item}
    }
    $choice=$null
    if($table.Count -eq 0) {$choice=$hand | Sort-Object Value | Select-Object -First 1}
    if($table.Count -eq 1) {$choice=$hand | Where-Object Value -gt $table[0].Value | Sort-Object Value | Select-Object -First 1}
    if($choice) {Tap-Big2Text $choice.Text;Tap-Big2Text '出牌';"VISIBLE_SINGLE $Serial"}
    else {Tap-Big2Text 'Pass';"VISIBLE_PASS $Serial"}
}
throw 'Online UI game did not finish in the bounded run'
