@echo off
chcp 65001 >nul
setlocal
chcp 65001 >nul
cd /d "%~dp0"
set "BCD_DIR=%~dp0"
set "SELF_BAT=%~f0"

echo =====================================================================
echo   BCD EXPRESS - Mise a jour automatique en 1 clic (Windows)
echo =====================================================================
echo.
echo   Source   : github.com/aigletable/BCD-Albert-Camus (latest-windows)
echo   Dossier  : %BCD_DIR%
echo   Securite : bcd.db, covers\ et runtime\ ne sont JAMAIS modifies.
echo.

powershell -NoProfile -ExecutionPolicy Bypass -Command ^
  "$ErrorActionPreference = 'Stop'; ^
   $dir = $env:BCD_DIR.TrimEnd('\', '/'); ^
   $jar = Join-Path $dir 'BCD-Express.jar'; ^
   $newJar = Join-Path $dir 'BCD-Express.jar.new'; ^
   $bakJar = Join-Path $dir 'BCD-Express.jar.bak'; ^
   $verFile = Join-Path $dir 'version.txt.tmp'; ^
   $jarUrl = 'https://github.com/aigletable/BCD-Albert-Camus/releases/download/latest-windows/BCD-Express.jar'; ^
   $verUrl = 'https://github.com/aigletable/BCD-Albert-Camus/releases/download/latest-windows/version.txt'; ^
   if (Test-Path $jar) { ^
     try { ^
       $fs = [System.IO.File]::Open($jar, [System.IO.FileMode]::Open, [System.IO.FileAccess]::ReadWrite, [System.IO.FileShare]::None); ^
       $fs.Close(); ^
     } catch { ^
       Write-Host 'ERREUR : BCD-Express.jar est actuellement en cours d''utilisation.' -ForegroundColor Red; ^
       Write-Host 'Fermez completement BCD Express puis relancez Mettre_a_jour_BCD.bat.' -ForegroundColor Yellow; ^
       exit 2; ^
     } ^
   } ^
   [Net.ServicePointManager]::SecurityProtocol = [Net.SecurityProtocolType]::Tls12; ^
   if ([System.Net.WebRequest]::DefaultWebProxy) { ^
     [System.Net.WebRequest]::DefaultWebProxy.Credentials = [System.Net.CredentialCache]::DefaultNetworkCredentials; ^
   } ^
   $wc = New-Object System.Net.WebClient; ^
   $wc.Headers.Add('User-Agent', 'BCD-Express-Updater/1.0'); ^
   try { ^
     Write-Host '[1/3] Telechargement de la derniere version depuis GitHub...' -ForegroundColor Cyan; ^
     if (Test-Path $newJar) { Remove-Item $newJar -Force; } ^
     $wc.DownloadFile($jarUrl, $newJar); ^
   } catch { ^
     if (Test-Path $newJar) { Remove-Item $newJar -Force; } ^
     Write-Host ''; ^
     Write-Host ('ECHEC du telechargement : ' + $_.Exception.Message) -ForegroundColor Red; ^
     Write-Host 'Verifiez votre connexion Internet (ou si la premiere release GitHub a bien ete publiee).' -ForegroundColor Yellow; ^
     Write-Host 'Votre ancien BCD-Express.jar n''a pas ete modifie.' -ForegroundColor Green; ^
     exit 1; ^
   } ^
   try { $wc.DownloadFile($verUrl, $verFile); } catch {} ^
   Write-Host '[2/3] Verification d''integrite du fichier telecharge...' -ForegroundColor Cyan; ^
   $item = Get-Item $newJar; ^
   $bytes = [byte[]]::new(2); ^
   $rs = [System.IO.File]::OpenRead($newJar); ^
   $read = $rs.Read($bytes, 0, 2); ^
   $rs.Close(); ^
   if ($item.Length -le 5242880 -or $read -lt 2 -or $bytes[0] -ne 0x50 -or $bytes[1] -ne 0x4B) { ^
     Remove-Item $newJar -Force; ^
     if (Test-Path $verFile) { Remove-Item $verFile -Force; } ^
     Write-Host 'ERREUR : le fichier telecharge est invalide ou incomplet (attendu JAR > 5 Mo).' -ForegroundColor Red; ^
     Write-Host 'Votre ancien BCD-Express.jar est conserve intact.' -ForegroundColor Green; ^
     exit 1; ^
   } ^
   Write-Host '[3/3] Installation avec sauvegarde automatique...' -ForegroundColor Cyan; ^
   if (Test-Path $jar) { Copy-Item $jar $bakJar -Force; } ^
   Move-Item $newJar $jar -Force; ^
   $mb = [Math]::Round($item.Length / 1MB, 1); ^
   Write-Host ''; ^
   Write-Host ('SUCCES : BCD-Express.jar mis a jour (' + $mb + ' Mo).') -ForegroundColor Green; ^
   if (Test-Path $verFile) { ^
     Get-Content $verFile -Encoding UTF8 | ForEach-Object { Write-Host ('   ' + $_) }; ^
     Remove-Item $verFile -Force; ^
   } ^
   Write-Host '   Base bcd.db et couvertures covers\ conservees intactes.' -ForegroundColor Green"
powershell -NoProfile -ExecutionPolicy Bypass -Command "$m = '#__PS_' + 'START__'; $c = [System.IO.File]::ReadAllText($env:SELF_BAT, [System.Text.Encoding]::UTF8); $i = $c.LastIndexOf($m); if ($i -lt 0) { exit 9 }; Invoke-Expression $c.Substring($i + $m.Length)"
set "EXIT_CODE=%ERRORLEVEL%"
if not "%EXIT_CODE%"=="0" goto :fail

if not "%ERRORLEVEL%"=="0" (
    echo.
    pause
    exit /b %ERRORLEVEL%
)
echo.
choice /c ON /n /m "Lancer BCD Express maintenant ? [O/N] "
if errorlevel 2 goto :done
if errorlevel 1 start "" "%~dp0Lancer_BCD_Express.bat"
goto :done

:fail
echo.
choice /c ON /n /m "Lancer BCD Express maintenant ? [O/N] "
if "%ERRORLEVEL%"=="1" (
    start "" "%~dp0Lancer_BCD_Express.bat"
)
echo Appuyez sur une touche pour fermer cette fenetre...
pause >nul
exit /b %EXIT_CODE%

:done
exit /b 0

#__PS_START__
try {
    $ErrorActionPreference = 'Stop'
    $dir = $env:BCD_DIR.TrimEnd('\', '/')
    $jar = Join-Path $dir 'BCD-Express.jar'
    $newJar = Join-Path $dir 'BCD-Express.jar.new'
    $bakJar = Join-Path $dir 'BCD-Express.jar.bak'
    $installedVerFile = Join-Path $dir 'version_installee.txt'
    $jarUrl = 'https://github.com/aigletable/BCD-Albert-Camus/releases/download/latest-windows/BCD-Express.jar'
    $verUrl = 'https://github.com/aigletable/BCD-Albert-Camus/releases/download/latest-windows/version.txt'

    if (Test-Path $jar) {
        try {
            $fs = [System.IO.File]::Open($jar, [System.IO.FileMode]::Open, [System.IO.FileAccess]::ReadWrite, [System.IO.FileShare]::None)
            $fs.Close()
        } catch {
            Write-Host "ERREUR : BCD-Express.jar est actuellement en cours d'utilisation." -ForegroundColor Red
            Write-Host "Fermez completement BCD Express puis relancez Mettre_a_jour_BCD.bat." -ForegroundColor Yellow
            exit 2
        }
    }

    [Net.ServicePointManager]::SecurityProtocol = [Net.SecurityProtocolType]::Tls12
    if ([System.Net.WebRequest]::DefaultWebProxy) {
        [System.Net.WebRequest]::DefaultWebProxy.Credentials = [System.Net.CredentialCache]::DefaultNetworkCredentials
    }

    $wc = New-Object System.Net.WebClient
    $wc.Encoding = [System.Text.Encoding]::UTF8
    $wc.Headers.Add('User-Agent', 'BCD-Express-Updater/1.0')

    Write-Host "[1/3] Verification de la version disponible sur GitHub..." -ForegroundColor Cyan
    $remoteVer = $null
    try {
        $remoteVer = $wc.DownloadString($verUrl).Trim()
    } catch {
        $statusCode = $null
        if ($_.Exception -is [System.Net.WebException] -and $_.Exception.Response) {
            try { $statusCode = [int]$_.Exception.Response.StatusCode } catch {}
        }
        Write-Host ""
        if ($statusCode -eq 404) {
            Write-Host "ERREUR (404) : Aucune mise a jour Windows n'est encore publiee sur GitHub." -ForegroundColor Red
            Write-Host "Faites d'abord un 'git push' depuis votre Mac (et attendez ~1 min que GitHub compile la release)." -ForegroundColor Yellow
        } else {
            Write-Host ("ERREUR reseau lors de la verification : " + $_.Exception.Message) -ForegroundColor Red
            Write-Host "Verifiez la connexion Internet / le proxy de l'ecole." -ForegroundColor Yellow
        }
        Write-Host "Votre ancien BCD-Express.jar n'a pas ete modifie." -ForegroundColor Green
        exit 1
    }

    $localVer = $null
    if (Test-Path $installedVerFile) {
        $localVer = ([System.IO.File]::ReadAllText($installedVerFile, [System.Text.Encoding]::UTF8)).Trim()
    }

    if ((Test-Path $jar) -and $localVer -and ($localVer -eq $remoteVer)) {
        Write-Host ""
        Write-Host "SUCCES : BCD Express est deja a jour !" -ForegroundColor Green
        $remoteVer -split "`r?`n" | ForEach-Object { Write-Host ("   " + $_) }
        Write-Host "   Base bcd.db et couvertures covers\ conservees intactes." -ForegroundColor Green
        exit 0
    }

    if ($localVer) {
        Write-Host "   Version actuelle :" -ForegroundColor DarkGray
        $localVer -split "`r?`n" | ForEach-Object { Write-Host ("     " + $_) -ForegroundColor DarkGray }
    }
    Write-Host "   Nouvelle version disponible :" -ForegroundColor White
    $remoteVer -split "`r?`n" | ForEach-Object { Write-Host ("     " + $_) -ForegroundColor White }

    Write-Host "[2/3] Telechargement et verification du nouveau BCD-Express.jar..." -ForegroundColor Cyan
    if (Test-Path $newJar) { Remove-Item $newJar -Force }
    try {
        $wc.DownloadFile($jarUrl, $newJar)
    } catch {
        if (Test-Path $newJar) { Remove-Item $newJar -Force }
        Write-Host ""
        Write-Host ("ECHEC du telechargement : " + $_.Exception.Message) -ForegroundColor Red
        Write-Host "Votre ancien BCD-Express.jar n'a pas ete modifie." -ForegroundColor Green
        exit 1
    }

    $item = Get-Item $newJar
    $bytes = New-Object byte[] 2
    $rs = [System.IO.File]::OpenRead($newJar)
    $read = $rs.Read($bytes, 0, 2)
    $rs.Close()
    if ($item.Length -le 5242880 -or $read -lt 2 -or $bytes[0] -ne 0x50 -or $bytes[1] -ne 0x4B) {
        Remove-Item $newJar -Force
        Write-Host "ERREUR : le fichier telecharge est invalide ou incomplet (attendu JAR > 5 Mo)." -ForegroundColor Red
        Write-Host "Votre ancien BCD-Express.jar est conserve intact." -ForegroundColor Green
        exit 1
    }

    Write-Host "[3/3] Installation avec sauvegarde automatique..." -ForegroundColor Cyan
    if (Test-Path $jar) { Copy-Item $jar $bakJar -Force }
    Move-Item $newJar $jar -Force
    [System.IO.File]::WriteAllText($installedVerFile, $remoteVer + "`r`n", [System.Text.Encoding]::UTF8)

    $mb = [Math]::Round($item.Length / 1MB, 1)
    Write-Host ""
    Write-Host ("SUCCES : BCD-Express.jar mis a jour (" + $mb + " Mo).") -ForegroundColor Green
    $remoteVer -split "`r?`n" | ForEach-Object { Write-Host ("   " + $_) }
    Write-Host "   Base bcd.db et couvertures covers\ conservees intactes." -ForegroundColor Green
    exit 0
} catch {
    Write-Host ""
    Write-Host ("ERREUR INATTENDUE : " + $_.Exception.Message) -ForegroundColor Red
    exit 1
}
