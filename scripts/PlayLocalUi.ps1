param([string]$Serial = '192.168.1.18:5555')
. (Join-Path $PSScriptRoot 'DeviceUi.ps1') -Serial $Serial
$turns = 0
for ($attempt=0; $attempt -lt 90; $attempt++) {
    $doc = Read-Big2Ui
    $texts = @($doc.SelectNodes('//node') | ForEach-Object { $_.text })
    if ($texts -contains '再玩一局') {
        Save-Big2Screen 'm8-local-complete'
        "LOCAL_COMPLETE humanTurns=$turns"
        return
    }
    if ($texts -contains '知道了') { Tap-Big2Text '知道了'; continue }
    if ($texts -contains '輪到您出牌') {
        Tap-Big2Text '提示'
        $hint = Read-Big2Ui
        $noMove = @($hint.SelectNodes('//node') | Where-Object { $_.text -like '沒有能壓過*' }).Count -gt 0
        Tap-Big2Text '知道了'
        if ($noMove) { Tap-Big2Text 'Pass' } else { Tap-Big2Text '出牌' }
        $turns++
        "HUMAN_TURN $turns"
    } else { Start-Sleep -Milliseconds 400 }
}
throw 'Natural local game did not complete in the bounded UI run'
