$ErrorActionPreference='Stop'
$root=(Resolve-Path (Join-Path $PSScriptRoot '..')).Path
$target=Join-Path $root 'app/src/main/res/raw'
New-Item -ItemType Directory -Force $target | Out-Null
$rate=22050
function Write-Wav([string]$name,[double]$duration,[scriptblock]$sample) {
    $count=[int]($rate*$duration)
    $path=Join-Path $target "$name.wav"
    $stream=[IO.File]::Create($path);$writer=[IO.BinaryWriter]::new($stream)
    try {
        $writer.Write([Text.Encoding]::ASCII.GetBytes('RIFF'));$writer.Write([int](36+$count*2))
        $writer.Write([Text.Encoding]::ASCII.GetBytes('WAVEfmt '));$writer.Write([int]16)
        $writer.Write([short]1);$writer.Write([short]1);$writer.Write([int]$rate);$writer.Write([int]($rate*2))
        $writer.Write([short]2);$writer.Write([short]16);$writer.Write([Text.Encoding]::ASCII.GetBytes('data'));$writer.Write([int]($count*2))
        for($i=0;$i -lt $count;$i++){$t=$i/[double]$rate;$v=& $sample $t $duration;$writer.Write([short][math]::Round([math]::Max(-1,[math]::Min(1,$v))*32767))}
    } finally {$writer.Dispose();$stream.Dispose()}
}
Write-Wav 'sfx_card' .36 {
    param($t,$d)
    $noise=[math]::Sin(2*[math]::PI*(837*$t+0.13))*[math]::Sin(2*[math]::PI*(1379*$t+0.41))
    $swish=if($t -lt .17){$noise*.11*[math]::Sin([math]::PI*$t/.17)}else{0}
    $tap=if($t -lt .11){.22*[math]::Exp(-$t*35)*[math]::Sin(2*[math]::PI*(112-240*$t)*$t)}else{0}
    $swish+$tap
}
Write-Wav 'sfx_win' 1.25 {
    param($t,$d)
    $notes=@(@(.00,587.33,.15),@(.19,739.99,.14),@(.38,880.00,.26))
    $sum=0.0
    foreach($n in $notes){$age=$t-$n[0];if($age -ge 0 -and $age -lt .68){$env=[math]::Exp(-$age*5.2)*(1-[math]::Exp(-$age*70));$sum+=$n[2]*$env*([math]::Sin(2*[math]::PI*$n[1]*$age)+.22*[math]::Sin(2*[math]::PI*$n[1]*2.76*$age))}}
    $sum
}
Write-Wav 'sfx_loss' .9 {
    param($t,$d)
    $notes=@(@(.00,392.00,.105),@(.22,293.66,.12))
    $sum=0.0
    foreach($n in $notes){$age=$t-$n[0];if($age -ge 0 -and $age -lt .58){$env=[math]::Exp(-$age*6)*(1-[math]::Exp(-$age*60));$sum+=$n[2]*$env*([math]::Sin(2*[math]::PI*$n[1]*$age)+.14*[math]::Sin(2*[math]::PI*$n[1]*3.4*$age))}}
    $sum
}
Get-ChildItem $target -Filter 'sfx_*.wav' | Select-Object Name,Length
