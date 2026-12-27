# Draws the app icon, the o of the logo. Run from the project folder.
param($out = "$PWD\launcher\src\main\resources\flow.png")
Add-Type -AssemblyName System.Drawing
$bitmap = New-Object Drawing.Bitmap 256, 256
$g = [Drawing.Graphics]::FromImage($bitmap)
$g.SmoothingMode = 'AntiAlias'
$tile = New-Object Drawing.Drawing2D.GraphicsPath
$tile.AddArc(4, 4, 112, 112, 180, 90)
$tile.AddArc(140, 4, 112, 112, 270, 90)
$tile.AddArc(140, 140, 112, 112, 0, 90)
$tile.AddArc(4, 140, 112, 112, 90, 90)
$tile.CloseFigure()
$g.FillPath((New-Object Drawing.SolidBrush ([Drawing.ColorTranslator]::FromHtml('#1B1E22'))), $tile)
$g.TranslateTransform(128, 128)
$g.ScaleTransform(2.75, 2.75)
$g.DrawEllipse((New-Object Drawing.Pen ([Drawing.Color]::White), 13), -27.5, -27.5, 55, 55)
$wave = New-Object Drawing.Drawing2D.GraphicsPath
$wave.AddBezier(-18.5, 1, -12, -7, -6, -6, 0, -1)
$wave.AddBezier(0, -1, 6, 4, 13, 5, 18.5, -2)
$wave.AddArc(-18.6, -18.6, 37.2, 37.2, -6, 183)
$wave.CloseFigure()
$g.FillPath((New-Object Drawing.SolidBrush ([Drawing.ColorTranslator]::FromHtml('#3F7BFF'))), $wave)
$g.Dispose()
$bitmap.Save($out)
