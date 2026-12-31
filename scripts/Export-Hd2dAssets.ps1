$ErrorActionPreference='Stop'
Add-Type -AssemblyName System.Drawing
$projectRoot=(Resolve-Path (Join-Path $PSScriptRoot '..')).Path
$sourceRoot=Join-Path $projectRoot 'assets/hd2d'
$resourceRoot=Join-Path $projectRoot 'app/src/main/res/drawable-nodpi'
function Export-TeaImage([string]$Source,[string]$Destination,[int]$Width,[int]$Height,[bool]$Pixel=$false) {
    $image=[Drawing.Bitmap]::new($Source)
    $output=[Drawing.Bitmap]::new($Width,$Height,[Drawing.Imaging.PixelFormat]::Format32bppArgb)
    $graphics=[Drawing.Graphics]::FromImage($output)
    try {
        $graphics.CompositingMode=[Drawing.Drawing2D.CompositingMode]::SourceCopy
        $graphics.InterpolationMode=if($Pixel){[Drawing.Drawing2D.InterpolationMode]::NearestNeighbor}else{[Drawing.Drawing2D.InterpolationMode]::HighQualityBicubic}
        $graphics.PixelOffsetMode=[Drawing.Drawing2D.PixelOffsetMode]::Half
        $graphics.DrawImage($image,0,0,$Width,$Height)
        $format=if($Destination.EndsWith('.jpg')){[Drawing.Imaging.ImageFormat]::Jpeg}else{[Drawing.Imaging.ImageFormat]::Png}
        $output.Save($Destination,$format)
    } finally {$graphics.Dispose();$output.Dispose();$image.Dispose()}
}
foreach($id in 0..8){
    $source=Join-Path $sourceRoot "actor_$id.png"
    Export-TeaImage $source (Join-Path $resourceRoot "hd_actor_$id.png") 640 320 $true
    $atlas=[Drawing.Bitmap]::new($source)
    $cellWidth=$atlas.Width/4.0;$cellHeight=$atlas.Height/2.0
    $portrait=[Drawing.Bitmap]::new(160,160,[Drawing.Imaging.PixelFormat]::Format32bppArgb)
    $graphics=[Drawing.Graphics]::FromImage($portrait)
    try {
        $graphics.InterpolationMode=[Drawing.Drawing2D.InterpolationMode]::NearestNeighbor
        $graphics.PixelOffsetMode=[Drawing.Drawing2D.PixelOffsetMode]::Half
        $crop=[Drawing.RectangleF]::new([single]($cellWidth*.16),0,[single]($cellWidth*.68),[single]($cellHeight*.68))
        $graphics.DrawImage($atlas,[Drawing.RectangleF]::new(0,0,160,160),$crop,[Drawing.GraphicsUnit]::Pixel)
        $portrait.Save((Join-Path $resourceRoot "hd_portrait_$id.png"),[Drawing.Imaging.ImageFormat]::Png)
    } finally {$graphics.Dispose();$portrait.Dispose();$atlas.Dispose()}
}
Export-TeaImage (Join-Path $sourceRoot 'tea_room.png') (Join-Path $resourceRoot 'hd_room.jpg') 1280 720
Export-TeaImage (Join-Path $sourceRoot 'tea_foyer.png') (Join-Path $resourceRoot 'hd_foyer.jpg') 600 1066
Export-TeaImage (Join-Path $sourceRoot 'tea_back.png') (Join-Path $resourceRoot 'hd_back.jpg') 256 384 $true
Export-TeaImage (Join-Path $sourceRoot 'tea_icon.png') (Join-Path $resourceRoot 'hd_icon.png') 512 512 $true
Export-TeaImage (Join-Path $sourceRoot 'tea_icon.png') (Join-Path $projectRoot 'app/src/main/res/mipmap-xxxhdpi/ic_launcher.png') 192 192 $true
