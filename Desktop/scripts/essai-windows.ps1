param([Parameter(Mandatory)][string]$Application)
# Ouvre l'application installée comme le ferait une personne, puis photographie sa fenêtre à 100, 125 et 150 %.
$ErrorActionPreference = 'Stop'
Add-Type -AssemblyName System.Drawing, System.Windows.Forms
Add-Type @'
using System;
using System.Runtime.InteropServices;
public static class Fenetre {
  public struct Cadre { public int Left, Top, Right, Bottom; }
  [DllImport("user32.dll")] public static extern bool GetWindowRect(IntPtr window, out Cadre cadre);
  [DllImport("user32.dll")] public static extern bool SetForegroundWindow(IntPtr window);
  [DllImport("user32.dll")] public static extern bool SetProcessDPIAware();
}
'@
[Fenetre]::SetProcessDPIAware() | Out-Null
try { Set-DisplayResolution -Width 1920 -Height 1080 -Force | Out-Null; Start-Sleep 2 } catch { Write-Output "Taille d'écran inchangée." }
$sortie = Join-Path (Get-Location) 'target/essai-windows'
New-Item -ItemType Directory -Force -Path $sortie | Out-Null
$nom = [IO.Path]::GetFileNameWithoutExtension($Application)
foreach ($zoom in 100, 125, 150) {
    $env:JAVA_TOOL_OPTIONS = "-Dglass.win.uiScale=$zoom%"
    $depart = Get-Date
    Start-Process -FilePath $Application -WorkingDirectory (Split-Path $Application)
    $fenetre = $null
    while (-not $fenetre -and ((Get-Date) - $depart).TotalSeconds -lt 60) {
        Start-Sleep -Milliseconds 250
        $fenetre = Get-Process -Name $nom -ErrorAction SilentlyContinue | Where-Object { $_.MainWindowHandle -ne 0 -and $_.MainWindowTitle } | Select-Object -First 1
    }
    if (-not $fenetre) { throw "La fenêtre ne s'est pas ouverte à $zoom %." }
    $attente = [math]::Round(((Get-Date) - $depart).TotalSeconds, 1)
    Start-Sleep 3
    [Fenetre]::SetForegroundWindow($fenetre.MainWindowHandle) | Out-Null
    $cadre = New-Object Fenetre+Cadre
    [Fenetre]::GetWindowRect($fenetre.MainWindowHandle, [ref]$cadre) | Out-Null
    $ecran = [System.Windows.Forms.Screen]::PrimaryScreen.WorkingArea
    $largeur = $cadre.Right - $cadre.Left; $hauteur = $cadre.Bottom - $cadre.Top
    $image = New-Object System.Drawing.Bitmap $largeur, $hauteur
    $dessin = [System.Drawing.Graphics]::FromImage($image)
    $dessin.CopyFromScreen($cadre.Left, $cadre.Top, 0, 0, $image.Size)
    $image.Save((Join-Path $sortie "fenetre-$zoom.png"))
    $couleurs = New-Object 'System.Collections.Generic.HashSet[int]'
    for ($x = 0; $x -lt $largeur; $x += 5) { for ($y = 0; $y -lt $hauteur; $y += 5) { [void]$couleurs.Add($image.GetPixel($x, $y).ToArgb()) } }
    $dessin.Dispose(); $image.Dispose()
    Write-Output "::notice title=Windows $zoom %::« $($fenetre.MainWindowTitle) » ouverte en $attente s, fenêtre $largeur x $hauteur, écran $($ecran.Width) x $($ecran.Height), $($couleurs.Count) couleurs"
    Get-Process -Name $nom -ErrorAction SilentlyContinue | Stop-Process -Force
    Start-Sleep 1
    if ($couleurs.Count -lt 20) { throw "La fenêtre est vide à $zoom %." }
    # Windows ajoute quelques pixels invisibles autour d'une fenêtre.
    if ($largeur -gt $ecran.Width + 20 -or $hauteur -gt $ecran.Height + 20) { throw "La fenêtre dépasse l'écran à $zoom %." }
}
Remove-Item Env:JAVA_TOOL_OPTIONS
