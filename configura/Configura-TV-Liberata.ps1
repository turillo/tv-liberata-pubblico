# Configura TV Liberata - programma per PC Windows (si lancia con Configura-TV-Liberata.bat).
#
# Configura UNA VOLTA una Fire TV (o una TV Android TV) con TV Liberata dalla rete di casa: dopo, il PC non serve piu'.
# Serve su Fire OS 7.7, dove Amazon non permette alle app di configurare la TV da sole.
#
# Cosa fa:
#   1. scarica gli strumenti ADB ufficiali di Google accanto allo script (solo la prima volta);
#   2. cerca da solo le TV sulla rete (porta 5555 del debug ADB, mDNS) o usa l'IP che gli dai; abbina con il codice
#      di 6 cifre le TV con il "Debug wireless";
#   3. aspetta il "Consenti sempre" sulla TV;
#   4. menu: [1] Configura  [2] Controlla dopo un aggiornamento  [3] Extra TV  [4] Rapporto per Syntax
#            [5] Annulla tutto  [6] Script di ripristino  [0] Esci;
#   5. fa tutte le domande SUBITO, mostra il piano ("Cosa faro' su questa TV"), poi lavora da solo con un cruscotto.
# La pulizia usa le liste per modello di cleanyourtv (Gathin23, MIT), fissate a un commit e controllate con SHA-256.
# Prima di cambiare qualsiasi cosa salva un backup in backup\<nome-tv>-<data> accanto allo script; il backup
# riconosce la TV dal numero di serie, non dall'IP (tv-ricordate.json).
# Niente root, niente app di sistema disinstallate (solo disattivate, e riattivabili). Il debug ADB resta acceso.
#
# Uso avanzato:  Configura-TV-Liberata.ps1 [-Ip 192.168.1.60] [-Nome Salotto] [-Canale produzione|test]
#                                          [-Azione configura|annulla] [-Cartolina si|no] [-Prova] [-Ascii]
#   -Cartolina  la risposta alla domanda "Vuoi far sapere a Syntax che usi TV Liberata?" (senza: la chiede).
#   -Prova  mostra cosa farebbe, senza cambiare niente sulla TV (legge soltanto).
#   -Liste  cartella con pacchetto-app.json e pulizia-fireos.json da usare al posto di quelli del repository.
#   -Ascii  barra del progresso con # e . (se il terminale non mostra bene i blocchi pieni).
param(
    [string]$Ip = '',
    [string]$Nome = '',
    [ValidateSet('produzione', 'test')][string]$Canale = 'produzione',
    [ValidateSet('', 'configura', 'annulla', 'controlla', 'rapporto')][string]$Azione = '',
    [ValidateSet('', 'si', 'no')][string]$Cartolina = '',
    [string]$Liste = '',
    [switch]$Prova,
    [switch]$Ascii
)

$ErrorActionPreference = 'Continue'
$ProgressPreference = 'SilentlyContinue'
[Net.ServicePointManager]::SecurityProtocol = [Net.SecurityProtocolType]::Tls12
$Here = $PSScriptRoot
$Versione = '2.1'
$Repo = 'turillo/tv-liberata-pubblico'
$Raw = "https://raw.githubusercontent.com/$Repo/main"
$ApkUrl = "https://github.com/$Repo/releases/latest/download/tv-liberata.apk"
$Pkg = 'com.gathin.tvhome.liberata'
$Guard = "$Pkg/com.gathin.tvhome.FireHomeGuard"
$Dream = "$Pkg/com.gathin.tvhome.ClockDream"
$Log = Join-Path $Here ("Configura-TV-Liberata-{0}.log" -f (Get-Date -Format 'yyyyMMdd-HHmmss'))
function Log([string]$t) { try { Add-Content -Path $Log -Value ("{0}  {1}" -f (Get-Date -Format 'HH:mm:ss'), $t) -Encoding UTF8 } catch { } }

# =================================================================================================================
#  ASPETTO: terminale verde su nero
# =================================================================================================================
try {
    $ui = $Host.UI.RawUI
    $ui.BackgroundColor = 'Black'
    $ui.ForegroundColor = 'Green'
    $ui.WindowTitle = 'TV Liberata - Configurazione'
} catch { }
Clear-Host

function Batti([string]$t, [int]$ms = 4, [string]$c = 'Green') {
    # Effetto telescrivente: una lettera alla volta.
    foreach ($ch in $t.ToCharArray()) { Write-Host -NoNewline $ch -ForegroundColor $c; if ($ms -gt 0) { Start-Sleep -Milliseconds $ms } }
    Write-Host ''
}
function Linea([string]$ch = '=', [string]$c = 'DarkGreen') { Write-Host ('  ' + ($ch * 64)) -ForegroundColor $c }

$Banner = @'
 _______     __  _     ___ ____  _____ ____      _  _____  _
|_   _\ \   / / | |   |_ _| __ )| ____|  _ \    / \|_   _|/ \
  | |  \ \ / /  | |    | ||  _ \|  _| | |_) |  / _ \ | | / _ \
  | |   \ V /   | |___ | || |_) | |___|  _ <  / ___ \| |/ ___ \
  |_|    \_/    |_____|___|____/|_____|_| \_\/_/   \_\_/_/   \_\
'@
$ScrittaFatto = @'
 _____ _  _____ _____ ___  _
|  ___/ \|_   _|_   _/ _ \| |
| |_ / _ \ | |   | || | | | |
|  _/ ___ \| |   | || |_| |_|
|_|/_/   \_\_|   |_| \___/(_)
'@
$ScrittaAnnullato = @'
    _    _   _ _   _ _   _ _     _        _  _____ ___
   / \  | \ | | \ | | | | | |   | |      / \|_   _/ _ \
  / _ \ |  \| |  \| | | | | |   | |     / _ \ | || | | |
 / ___ \| |\  | |\  | |_| | |___| |___ / ___ \| || |_| |
/_/   \_\_| \_|_| \_|\___/|_____|_____/_/   \_\_| \___/
'@

Write-Host ''
foreach ($riga in ($Banner -split "`r?`n")) { Write-Host ("  " + $riga) -ForegroundColor Green; Start-Sleep -Milliseconds 120 }
Write-Host -NoNewline (' ' * 57)
Batti 'by Syntax' 90
Write-Host ((' ' * 57) + "versione $Versione") -ForegroundColor DarkGreen
Linea
Batti '  Configurazione dal PC  -  una volta sola, poi il PC non serve piu''.' 8
Linea

# =================================================================================================================
#  CRUSCOTTO: checklist in alto, registro che scorre in mezzo, barra del progresso in basso
# =================================================================================================================
$Script:Cruscotto = $false      # true mentre il cruscotto e' sullo schermo
$Script:Semplice = $false       # true se il terminale non permette di riposizionare il cursore
$Script:Titolo = ''
$Script:Passi = @()
$Script:StatoPassi = @()        # ' ' da fare, '>' in corso, 'x' fatto, '!' con avvisi
$Script:Corrente = -1
$Script:Sub = 0.0               # avanzamento dentro il passo in corso (0..1)
$Script:Voci = New-Object System.Collections.ArrayList
$Script:T0 = Get-Date
$Script:InizioPasso = Get-Date
$Script:Giro = 0
$Spin = @('|', '/', '-', '\')
$Pieno = if ($Ascii) { '#' } else { [string][char]0x2588 }
$Vuoto = if ($Ascii) { '.' } else { [string][char]0x2591 }

$Fatto = New-Object System.Collections.ArrayList
$NonRiuscito = New-Object System.Collections.ArrayList

function Larg { try { return [Math]::Max(60, [Math]::Min([Console]::WindowWidth - 1, 90)) } catch { return 78 } }
function Alt { try { return [Math]::Max(22, [Console]::WindowHeight) } catch { return 30 } }
function Pad([string]$t, [int]$w) { if ($t.Length -gt $w) { return $t.Substring(0, $w) }; return $t.PadRight($w) }

function Disegna {
    if (-not $Script:Cruscotto -or $Script:Semplice) { return }
    try {
        $w = Larg; $h = Alt
        $n = [Math]::Max(5, $h - 11)
        [Console]::CursorVisible = $false
        [Console]::SetCursorPosition(0, 0)
        # riga 1-2: titolo
        Write-Host -NoNewline (Pad ("  TV LIBERATA  -  $($Script:Titolo)") ($w - 10)) -ForegroundColor Green
        Write-Host (Pad 'by Syntax' 10) -ForegroundColor DarkGreen
        Write-Host (Pad ('  ' + ('=' * ($w - 4))) $w) -ForegroundColor DarkGreen
        # riga 3: checklist compatta
        $len = 2
        Write-Host -NoNewline '  '
        $lampeggia = ((Get-Date).Millisecond -lt 500)
        for ($i = 0; $i -lt $Script:Passi.Count; $i++) {
            $s = $Script:StatoPassi[$i]
            switch ($s) {
                'x' { Write-Host -NoNewline '[x]' -ForegroundColor Green }
                '!' { Write-Host -NoNewline '[!]' -ForegroundColor Yellow }
                '>' { if ($lampeggia) { Write-Host -NoNewline '[>]' -ForegroundColor White } else { Write-Host -NoNewline '[ ]' -ForegroundColor Green } }
                default { Write-Host -NoNewline '[ ]' -ForegroundColor DarkGreen }
            }
            $len += 3
        }
        $fatti = @($Script:StatoPassi | Where-Object { $_ -eq 'x' -or $_ -eq '!' }).Count
        $coda = "   $fatti/$($Script:Passi.Count) passi"
        Write-Host (Pad $coda ($w - $len)) -ForegroundColor DarkGreen
        Write-Host (Pad '' $w)
        # riga 5-6: passo in corso
        $tit = if ($Script:Corrente -ge 0 -and $Script:Corrente -lt $Script:Passi.Count) { "  [{0:D2}/{1:D2}] {2}" -f ($Script:Corrente + 1), $Script:Passi.Count, $Script:Passi[$Script:Corrente].ToUpper() } else { '' }
        Write-Host (Pad $tit $w) -ForegroundColor Green
        Write-Host (Pad ('  ' + ('-' * ($w - 4))) $w) -ForegroundColor DarkGreen
        # registro: le ultime n voci
        $da = [Math]::Max(0, $Script:Voci.Count - $n)
        for ($r = 0; $r -lt $n; $r++) {
            $k = $da + $r
            if ($k -lt $Script:Voci.Count) {
                $v = $Script:Voci[$k]
                $es = $v.Esito
                if ($es -eq '') { $es = $Spin[$Script:Giro % 4] }
                $posto = $w - 7 - $es.Length
                $testo = $v.Testo
                if ($testo.Length -gt $posto - 2) { $testo = $testo.Substring(0, [Math]::Max(0, $posto - 5)) + '...' }
                $resto = [Math]::Max(1, $posto - $testo.Length)
                $riemp = if ($v.Puntini -and $resto -gt 2) { ' ' + ('.' * ($resto - 1)) } else { ' ' * $resto }
                Write-Host -NoNewline '    > ' -ForegroundColor DarkGreen
                Write-Host -NoNewline $testo -ForegroundColor $v.Colore
                Write-Host -NoNewline $riemp -ForegroundColor DarkGreen
                Write-Host (' ' + $es) -ForegroundColor $v.ColoreEsito
            } else { Write-Host (Pad '' $w) }
        }
        # barra
        $tot = [Math]::Max(1, $Script:Passi.Count)
        $avanz = $fatti
        if ($Script:Corrente -ge 0 -and $Script:Corrente -lt $Script:Passi.Count -and $Script:StatoPassi[$Script:Corrente] -eq '>') { $avanz += [Math]::Min(0.99, [Math]::Max(0, $Script:Sub)) }
        $perc = [int][Math]::Floor(100 * $avanz / $tot)
        $tempo = (Get-Date) - $Script:T0
        $orologio = '{0:D2}:{1:D2}' -f [int][Math]::Floor($tempo.TotalMinutes), $tempo.Seconds
        $bw = $w - 22
        $pieni = [int][Math]::Floor($bw * $avanz / $tot)
        Write-Host (Pad '' $w)
        Write-Host (Pad ('  ' + ('=' * ($w - 4))) $w) -ForegroundColor DarkGreen
        Write-Host -NoNewline '  [' -ForegroundColor DarkGreen
        Write-Host -NoNewline ($Pieno * $pieni) -ForegroundColor Green
        Write-Host -NoNewline ($Vuoto * ($bw - $pieni)) -ForegroundColor DarkGreen
        Write-Host -NoNewline ']' -ForegroundColor DarkGreen
        Write-Host (Pad ("{0,5}%   {1}" -f $perc, $orologio) ($w - $bw - 3)) -ForegroundColor Green
        Write-Host -NoNewline (Pad ('  ' + ('=' * ($w - 4))) $w) -ForegroundColor DarkGreen
    } catch {
        $Script:Semplice = $true
    }
}

# Fa girare la rotellina per $ms millisecondi (ridisegnando il cruscotto).
function Gira([int]$ms = 250) {
    if (-not $Script:Cruscotto -or $Script:Semplice) { if ($ms -ge 1000) { Start-Sleep -Milliseconds $ms } elseif ($ms -gt 0) { Start-Sleep -Milliseconds ([Math]::Min($ms, 150)) }; return }
    $fine = (Get-Date).AddMilliseconds($ms)
    do { $Script:Giro++; Disegna; Start-Sleep -Milliseconds 90 } while ((Get-Date) -lt $fine)
}

# Aggiunge una riga al registro, con la rotellina accesa. Restituisce la riga.
function Voce([string]$t, [string]$c = 'Green', [bool]$puntini = $true) {
    $v = [pscustomobject]@{ Testo = $t; Esito = ''; Colore = $c; ColoreEsito = 'Green'; Puntini = $puntini }
    [void]$Script:Voci.Add($v)
    Log "  > $t"
    if ($Script:Cruscotto -and -not $Script:Semplice) { Disegna }
    return $v
}
function Chiudi($v, [string]$esito = 'OK', [string]$c = 'Green') {
    if ($Script:Cruscotto -and -not $Script:Semplice) { Gira 220 }
    $v.Esito = $esito; $v.ColoreEsito = $c
    Log "    = $esito  ($($v.Testo))"
    if ($Script:Cruscotto -and -not $Script:Semplice) { Disegna }
    else {
        Write-Host "    > $($v.Testo) ... $esito" -ForegroundColor $c
    }
}
function Nota([string]$t, [string]$c = 'DarkGreen') {
    $v = Voce $t $c $false
    $v.Esito = ' '
    if ($Script:Cruscotto -and -not $Script:Semplice) { Disegna } else { Write-Host "    $t" -ForegroundColor $c }
}

function Ok([string]$t) {
    [void]$Fatto.Add($t)
    if ($Script:Cruscotto) { $v = Voce $t; Chiudi $v 'OK' 'Green' }
    else { Write-Host '  [ ' -NoNewline -ForegroundColor DarkGreen; Write-Host 'OK' -NoNewline -ForegroundColor Green; Write-Host " ] $t" -ForegroundColor Green; Log "OK  $t" }
}
function Ko([string]$t) {
    [void]$NonRiuscito.Add($t)
    if ($Script:Cruscotto) {
        $Script:PassoConAvvisi = $true
        $v = Voce $t 'Yellow'; Chiudi $v '!!' 'Yellow'
    } else { Write-Host '  [ ' -NoNewline -ForegroundColor DarkGreen; Write-Host '!!' -NoNewline -ForegroundColor Yellow; Write-Host " ] $t" -ForegroundColor Yellow; Log "!!  $t" }
}

# Avviso senza riga nuova nel registro (la riga col '!!' c'e' gia').
function Avviso([string]$t) { [void]$NonRiuscito.Add($t); $Script:PassoConAvvisi = $true; Log "!!  $t" }

# Titolo di una fase prima del cruscotto.
function Passo([string]$t) {
    Write-Host ''
    Write-Host '  >> ' -NoNewline -ForegroundColor Green
    Batti $t.ToUpper() 6
    Linea '-'
    Log "== $t"
}

# Apre il cruscotto con l'elenco dei passi.
function ApriCruscotto([string]$titolo, [string[]]$passi) {
    $Script:Titolo = $titolo
    $Script:Passi = $passi
    $Script:StatoPassi = @($passi | ForEach-Object { ' ' })
    $Script:Corrente = -1
    $Script:Voci.Clear()
    $Script:T0 = Get-Date
    Clear-Host
    $Script:Cruscotto = $true
    Disegna
    if ($Script:Semplice) { Write-Host "`n  $titolo" -ForegroundColor Green }
}
# Passa al passo successivo (ogni passo dura almeno 1,5 secondi, cosi' niente sfarfalla).
$Script:PassoConAvvisi = $false
function ProssimoPasso {
    if ($Script:Corrente -ge 0) {
        $durata = ((Get-Date) - $Script:InizioPasso).TotalMilliseconds
        if ($durata -lt 1500) { $Script:Sub = 0.99; Gira ([int](1500 - $durata)) }
        $Script:StatoPassi[$Script:Corrente] = if ($Script:PassoConAvvisi) { '!' } else { 'x' }
    }
    $Script:PassoConAvvisi = $false
    $Script:Corrente++
    $Script:Sub = 0.0
    $Script:InizioPasso = Get-Date
    if ($Script:Corrente -lt $Script:Passi.Count) {
        $Script:StatoPassi[$Script:Corrente] = '>'
        Log "== $($Script:Passi[$Script:Corrente])"
        if ($Script:Semplice) { Write-Host ''; Write-Host ("  [{0:D2}/{1:D2}] {2}" -f ($Script:Corrente + 1), $Script:Passi.Count, $Script:Passi[$Script:Corrente].ToUpper()) -ForegroundColor Green }
    }
    Disegna
}
function ChiudiCruscotto {
    ProssimoPasso   # chiude l'ultimo passo
    Gira 600
    $Script:Cruscotto = $false
    try { [Console]::CursorVisible = $true } catch { }
}

function Chiedi([string]$domanda) {
    Write-Host ''
    Write-Host "  $domanda" -ForegroundColor Green
    Write-Host '  > ' -NoNewline -ForegroundColor Green
    $r = [Console]::ReadLine()
    if ($null -eq $r) { return '' }; return $r.Trim()
}
function SiNo([string]$domanda) {
    while ($true) {
        $r = (Chiedi "$domanda (S/N)").ToUpper()
        if ($r -eq 'S') { return $true }
        if ($r -eq 'N') { return $false }
    }
}
function Esci([string]$msg) {
    Write-Host ''
    Write-Host "  $msg" -ForegroundColor Red
    Log "ERRORE: $msg"
    [void](Chiedi 'Premi Invio per chiudere')
    exit 1
}
# Rotellina "in linea" (prima del cruscotto): mostra il testo e gira finche' $test non e' vero o scade il tempo.
function AspettaInLinea([string]$testo, [scriptblock]$test, [int]$secondi) {
    $fine = (Get-Date).AddSeconds($secondi); $i = 0
    while ((Get-Date) -lt $fine) {
        if (& $test) { Write-Host ("`r    > $testo ... OK   ") -ForegroundColor Green; return $true }
        for ($k = 0; $k -lt 10; $k++) { Write-Host -NoNewline ("`r    > $testo ... " + $Spin[$i % 4] + ' ') -ForegroundColor Green; $i++; Start-Sleep -Milliseconds 100 }
    }
    Write-Host ("`r    > $testo ... scaduto") -ForegroundColor Yellow
    return $false
}

# =================================================================================================================
#  1. STRUMENTI ADB UFFICIALI
# =================================================================================================================
Passo 'Strumenti ADB'
$Adb = Join-Path $Here 'platform-tools\adb.exe'
if (-not (Test-Path $Adb)) {
    Write-Host '    > Scarico da Google gli strumenti per parlare con la TV (una volta sola)...' -ForegroundColor Green
    $zip = Join-Path $Here 'platform-tools.zip'
    try {
        Invoke-WebRequest -Uri 'https://dl.google.com/android/repository/platform-tools-latest-windows.zip' -OutFile $zip -UseBasicParsing
        Expand-Archive -Path $zip -DestinationPath $Here -Force
        Remove-Item $zip -Force
    } catch {
        Esci "Download non riuscito: $($_.Exception.Message). Controlla la connessione internet del PC e riprova."
    }
}
if (-not (Test-Path $Adb)) { Esci 'ADB non trovato dopo il download.' }
Ok 'strumenti ADB pronti'

function AdbRun([string[]]$a) {
    $eap = $ErrorActionPreference; $ErrorActionPreference = 'SilentlyContinue'
    try { return ((& $Adb @a 2>&1 | ForEach-Object { $_.ToString() }) | Out-String).Trim() }
    finally { $ErrorActionPreference = $eap }
}
$Script:Tv = ''
# I messaggi di errore di adb diventano testo normale (niente scritte rosse a schermo).
function Sh([string]$cmd) {
    $eap = $ErrorActionPreference; $ErrorActionPreference = 'SilentlyContinue'
    try { return ((& $Adb -s $Script:Tv shell $cmd 2>&1 | ForEach-Object { $_.ToString() }) | Out-String).Trim() }
    finally { $ErrorActionPreference = $eap }
}
# Fai: un comando che CAMBIA la TV. In prova viene solo mostrato.
function Fai([string]$cmd) {
    if ($Prova) { Log "[prova] $cmd"; return '' }
    $out = Sh $cmd
    Log "adb shell $cmd => $out"
    return $out
}
function Stato([string]$serial) { return (AdbRun @('-s', $serial, 'get-state')) }

# =================================================================================================================
#  2. TROVA LA TV
# =================================================================================================================
function Sottoreti {
    $out = @()
    try {
        $ips = Get-NetIPAddress -AddressFamily IPv4 -ErrorAction Stop | Where-Object {
            $_.IPAddress -notmatch '^(127\.|169\.254\.)' -and $_.PrefixOrigin -ne 'WellKnown' }
        foreach ($i in $ips) { $p = $i.IPAddress -split '\.'; $out += "$($p[0]).$($p[1]).$($p[2])" }
    } catch {
        foreach ($l in (ipconfig | Select-String 'IPv4')) {
            if ($l -match '(\d+)\.(\d+)\.(\d+)\.(\d+)\s*$' -and $Matches[1] -ne '127' -and $Matches[1] -ne '169') {
                $out += "$($Matches[1]).$($Matches[2]).$($Matches[3])"
            }
        }
    }
    return $out | Select-Object -Unique
}

function Scansiona {
    $trovati = @()
    foreach ($net in Sottoreti) {
        $prove = @()
        for ($h = 1; $h -le 254; $h++) {
            $c = New-Object System.Net.Sockets.TcpClient
            $prove += [pscustomobject]@{ Ip = "$net.$h"; Client = $c; Task = $c.ConnectAsync("$net.$h", 5555) }
        }
        # rotellina mentre aspetta le risposte (circa 3 secondi)
        $i = 0
        for ($k = 0; $k -lt 30; $k++) { Write-Host -NoNewline ("`r    > Cerco TV su $net.1-254 ... " + $Spin[$i % 4] + ' ') -ForegroundColor Green; $i++; Start-Sleep -Milliseconds 100 }
        $n = 0
        foreach ($p in $prove) {
            if ($p.Task.Status -eq 'RanToCompletion' -and $p.Client.Connected) { $trovati += $p.Ip; $n++ }
            try { $p.Client.Close() } catch { }
        }
        Write-Host ("`r    > Cerco TV su $net.1-254 ... {0} trovate   " -f $n) -ForegroundColor Green
    }
    return $trovati
}

function Descrivi([string]$ip) {
    $s = if ($ip -match ':') { $ip } else { "${ip}:5555" }
    AdbRun @('connect', $s) | Out-Null
    Start-Sleep -Milliseconds 800
    $st = Stato $s
    if ($st -ne 'device') { return [pscustomobject]@{ Ip = $ip; Testo = "$ip  (aspetta il consenso sulla TV)" } }
    $Script:Tv = $s
    $mod = Sh 'getprop ro.product.model'; $man = Sh 'getprop ro.product.manufacturer'
    $nomeTv = Sh 'settings get global device_name'
    $os = if ($man -eq 'Amazon') { Sh 'getprop ro.build.version.name' } else { "Android $(Sh 'getprop ro.build.version.release')" }
    $sdk = Sh 'getprop ro.build.version.sdk'
    $vecchia = if ($sdk -match '^\d+$' -and [int]$sdk -lt 26) { '  << TROPPO VECCHIA per TV Liberata' } else { '' }
    $ric = RicordataDa (IdTv)
    $gia = if ($ric) { "  [$($ric.nome), configurata il $($ric.configurata)]" } else { '' }
    return [pscustomobject]@{ Ip = $ip; Testo = "$ip  $man $mod  ($nomeTv)  $os$vecchia$gia" }
}


# =================================================================================================================
#  TV TROPPO VECCHIE (1.1.0): TV Liberata vuole Android 8 (SDK 26), cioe' Fire OS 7 o Android TV 8.
# =================================================================================================================
# Nome e anno dei modelli Amazon piu' comuni, dal codice di ro.product.model.
$ModelliAmazon = @{
    'AFTB' = 'Fire TV (1a generazione, 2014)'; 'AFTM' = 'Fire TV Stick (1a generazione, 2014)'
    'AFTS' = 'Fire TV (2a generazione, 2015)'; 'AFTT' = 'Fire TV Stick (2a generazione, 2016)'
    'AFTN' = 'Fire TV (3a generazione, 2017)'; 'AFTMM' = 'Fire TV Stick 4K (2018)'
    'AFTR' = 'Fire TV Cube (1a generazione, 2018)'; 'AFTA' = 'Fire TV Cube (2a generazione, 2019)'
    'AFTSS' = 'Fire TV Stick Lite (2020)'; 'AFTSSS' = 'Fire TV Stick (3a generazione, 2020)'
    'AFTKA' = 'Fire TV Stick 4K Max (2021)'; 'AFTGAZL' = 'Fire TV Cube (3a generazione, 2022)'
    'AFTKM' = 'Fire TV Stick 4K (2a generazione, 2023)'; 'AFTKRT' = 'Fire TV Stick 4K Max (2a generazione, 2023)'
}
# "Fire OS 5" da "Fire OS 5.2.9.5 (...)", oppure "Android 5.1".
function SistemaBreve([bool]$fire, [string]$nomeVersione, [string]$release) {
    if ($fire -and $nomeVersione -match 'Fire OS (\d+)') { return "Fire OS $($Matches[1])" }
    return "Android $release"
}
function NomeTv([string]$man, [string]$mod) {
    if ($man -eq 'Amazon' -and $ModelliAmazon.ContainsKey($mod)) { return "Questa $($ModelliAmazon[$mod])" }
    if ($man -eq 'Amazon') { return 'Questa Fire TV' }
    return 'Questa TV'
}
# Riquadro giallo e uscita: niente altre domande, niente cambiato sulla TV.
function TroppoVecchia([string]$man, [string]$mod, [string]$sistema) {
    $chi = NomeTv $man $mod
    # "Fire TV Stick (2a generazione, 2016)" + "Fire OS 5" -> "Fire TV Stick (2a generazione, 2016, Fire OS 5)"
    $chi = if ($chi.EndsWith(')')) { $chi.Substring(0, $chi.Length - 1) + ", $sistema)" } else { "$chi ($sistema)" }
    $righe = @(
        "$chi e' troppo vecchia per TV Liberata.",
        '',
        'Serve una Fire TV con Fire OS 7 o piu'' recente (es. Fire TV Stick 4K / 4K Max),',
        'oppure un dispositivo Google TV / Android TV (Android 8 o piu'' recente).',
        '',
        'Attenzione: i modelli nuovi con Vega OS non permettono di installare app.',
        '',
        'Sulla TV non ho cambiato niente.'
    )
    $w = ($righe | Measure-Object -Property Length -Maximum).Maximum + 4
    Write-Host ''
    Write-Host ('  +' + ('-' * $w) + '+') -ForegroundColor Yellow
    foreach ($r in $righe) { Write-Host ('  |  ' + $r.PadRight($w - 2) + '|') -ForegroundColor Yellow }
    Write-Host ('  +' + ('-' * $w) + '+') -ForegroundColor Yellow
    Log "TV troppo vecchia: $man $mod, $sistema"
    [void](Chiedi 'Premi Invio per chiudere')
    exit 1
}
# Se la TV e' gia' autorizzata: il controllo subito, prima del consenso e di ogni domanda.
function ControllaEta([string]$serial) {
    if ((Stato $serial) -ne 'device') { return }
    $sdk = (AdbRun @('-s', $serial, 'shell', 'getprop ro.build.version.sdk')).Trim()
    if ($sdk -match '^\d+$' -and [int]$sdk -ge 26) { return }
    $man = (AdbRun @('-s', $serial, 'shell', 'getprop ro.product.manufacturer')).Trim()
    $mod = (AdbRun @('-s', $serial, 'shell', 'getprop ro.product.model')).Trim()
    $sys = SistemaBreve ($man -eq 'Amazon') (AdbRun @('-s', $serial, 'shell', 'getprop ro.build.version.name')).Trim() `
        (AdbRun @('-s', $serial, 'shell', 'getprop ro.build.version.release')).Trim()
    TroppoVecchia $man $mod $sys
}

# =================================================================================================================
#  2.0: TV RICORDATE, IDENTITA' DELLA TV, LISTE PER MODELLO, PIANO, PROTEZIONI
# =================================================================================================================
# L'identita' della TV: il numero di serie (o l'android_id), non l'indirizzo, cosi' backup e "TV ricordate" la
# ritrovano anche se l'IP cambia.
function IdTv {
    $s = (Sh 'getprop ro.serialno').Trim()
    if (-not $s -or $s -match '^(unknown|0+|null)$') { $s = (Sh 'settings get secure android_id').Trim() }
    return ($s -replace '[^A-Za-z0-9_-]', '')
}
$RicordateFile = Join-Path $Here 'tv-ricordate.json'
function Ricordate {
    if (-not (Test-Path $RicordateFile)) { return @() }
    try { return @(Get-Content $RicordateFile -Raw -Encoding UTF8 | ConvertFrom-Json) } catch { return @() }
}
function Ricorda([string]$id, [string]$nome, [string]$modello, [string]$sistema, [string]$ip, [string]$canale) {
    if ($Prova -or -not $id) { return }
    $l = @(Ricordate | Where-Object { $_.id -ne $id })
    $l += [pscustomobject]@{ id = $id; nome = $nome; modello = $modello; sistema = $sistema; ip = $ip
        configurata = (Get-Date -Format 'yyyy-MM-dd'); canale = $canale }
    try { ConvertTo-Json @($l) -Depth 3 | Out-File -Encoding utf8 $RicordateFile } catch { Log "tv-ricordate.json non scritto: $_" }
}
function RicordataDa([string]$id) { return (Ricordate | Where-Object { $_.id -eq $id } | Select-Object -First 1) }

# Componenti mai toccati: il nucleo di Android (stessa regola di tools/disable.sh di cleanyourtv) e i nostri
# (rete, store, telecomando e Bluetooth, ingressi e sintonizzatore, impostazioni, tastiera, setup, Home).
$CoreRe = '^(android|android\.ext\.(services|shared)|com\.(google\.)?android\.sdksandbox|com\.android\.location\.fused|com\.android\.systemui|com\.android\.shell|com\.android\.phone|com\.android\.settings|com\.android\.tv\.settings|com\.(google\.)?android\.(permissioncontroller|packageinstaller|ext\.services|ext\.shared|modulemetadata)|com\.google\.android\.overlay\.modules.*|com\.android\.providers\..*|com\.cltv\.mal|com\.mediatek\.(tis|tv\.service|tv\.agent))$'
$CoreOk = '^com\.android\.providers\.(calendar|contacts|userdictionary|blockednumber)$'
$NostriProtetti = '(wifi|wlan|network|connectivity|bluetooth|\.bt\.|remote|\.rcu|rcuservice|tvinput|tv\.input|inputservice|tuner|\.tis\b|livetv|tvsettings|tv\.settings|\.settings$|keyboard|\.ime\b|inputmethod|latin|com\.android\.vending|com\.google\.android\.gms|com\.google\.android\.gsf|com\.amazon\.venezia|com\.amazon\.tv\.launcher|com\.amazon\.tv\.settings|com\.amazon\.device\.software\.ota|com\.gathin\.|tungsten\.setupwraith|com\.amazon\.tv\.oobe|webview)'
function Protetto([string]$p, $homeApps) {
    if ($p -eq $Pkg) { return $true }
    if ($p -match $CoreRe -and $p -notmatch $CoreOk) { return $true }
    if ($p -match $NostriProtetti) { return $true }
    # Le app che rispondono a Home: le gestisce il passo "TV Liberata come Home" (mai la pulizia).
    if ($homeApps -contains $p) { return $true }
    return $false
}

# Le liste per modello (cleanyourtv di Gathin23, MIT), preparate da tools/liste-tv.py in liste-tv.json, fissate a un
# commit e con questa impronta: se il file non torna, non si usa.
$ListeSha256 = '1000dc04af2bf75e3c6142be366acde6171072eaa6b7cb61da37bcedb5d17a9c'
function LeggiListeTv {
    $locale = Join-Path $Here 'liste-tv.json'
    $f = if (Test-Path $locale) { $locale } else { Join-Path $env:TEMP 'tvliberata-liste-tv.json' }
    if (-not (Test-Path $locale)) {
        try { Invoke-WebRequest -Uri "$Raw/liste-tv.json" -OutFile $f -UseBasicParsing } catch { Log "liste-tv.json non scaricato: $_"; return $null }
    }
    $h = (Get-FileHash $f -Algorithm SHA256).Hash.ToLower()
    if ($ListeSha256 -and $h -ne $ListeSha256) { Log "liste-tv.json: impronta diversa ($h), non usato"; return $null }
    try { return (Get-Content $f -Raw -Encoding UTF8 | ConvertFrom-Json) } catch { Log "liste-tv.json illeggibile: $_"; return $null }
}

# La lista per questa TV: quella del modello esatto (nome prodotto, device o modello scritti nella lista), a pari
# merito quella con piu' pacchetti presenti sulla TV; altrimenti la "lista di marca prudente": i pacchetti che TUTTE
# le liste di quella marca compatibili con questa TV (almeno 60% dei loro pacchetti installati) spengono.
function ScegliListaTv($dati, [string]$marca, [string]$modello, [string]$device, [string]$prodotto, [int]$sdk, $installati) {
    if (-not $dati) { return $null }
    $set = @{}; foreach ($p in $installati) { $set[$p] = $true }
    $chiavi = @($prodotto, $device, $modello) | Where-Object { $_ } | ForEach-Object { $_.ToLower() }
    $migliore = $null; $punti = -1; $presenti = -1
    foreach ($l in $dati.liste) {
        $k = @($l.chiavi | ForEach-Object { "$_".ToLower() })
        $s = 0
        if ($prodotto -and $k -contains $prodotto.ToLower()) { $s = 4 }
        elseif (($device -and $k -contains $device.ToLower()) -or ($modello -and $k -contains $modello.ToLower())) { $s = 3 }
        if ($s -eq 0) { continue }
        if ($l.sdk -and $sdk -and [int]$l.sdk -eq $sdk) { $s++ }
        $n = @($l.pacchetti | Where-Object { $set.ContainsKey($_.p) }).Count
        if ($s -gt $punti -or ($s -eq $punti -and $n -gt $presenti)) { $migliore = $l; $punti = $s; $presenti = $n }
    }
    if ($migliore) {
        return [pscustomobject]@{ Tipo = 'esatta'; Id = $migliore.id; Titolo = $migliore.titolo; Pacchetti = @($migliore.pacchetti) }
    }
    $b = $marca.ToLower() -replace '[^a-z]', ''
    $compat = @($dati.liste | Where-Object { $_.marca -eq $b } | Where-Object {
        $tot = @($_.pacchetti).Count
        $tot -gt 0 -and (@($_.pacchetti | Where-Object { $set.ContainsKey($_.p) }).Count / $tot) -ge 0.6 })
    if ($compat.Count -eq 0) { return $null }
    $comuni = $null; $info = @{}
    foreach ($l in $compat) {
        $qui = @($l.pacchetti | Where-Object { $_.c -ne 'chiedi' -and $set.ContainsKey($_.p) } | ForEach-Object { $info[$_.p] = $_; $_.p })
        $comuni = if ($null -eq $comuni) { $qui } else { @($comuni | Where-Object { $qui -contains $_ }) }
    }
    return [pscustomobject]@{ Tipo = 'prudente'; Id = "marca $b ($($compat.Count) liste compatibili)"; Titolo = ''
        Pacchetti = @($comuni | ForEach-Object { $info[$_] }) }
}

$NomiCategorie = [ordered]@{ pubblicita = 'Pubblicita'''; tracciamento = 'Tracciamento'; app = 'App non richieste'; marca = 'Extra della marca' }
# Le categorie della nostra pulizia-fireos.json.
function CategoriaDaGruppo([string]$g) {
    $t = $g.ToLower()
    if ($t -match 'telemetr|metric|log|tracc') { return 'tracciamento' }
    if ($t -match 'pubblic|promo|ads') { return 'pubblicita' }
    if ($t -match 'app|tutorial|kids|giochi|musica|foto') { return 'app' }
    return 'marca'
}

# Il piano: cosa verra' spento, raggruppato, con i numeri per togliere voci. Nulla parte prima della conferma.
function MostraPiano($voci, [string]$descrLista) {
    Write-Host ''
    Write-Host '  +--------------------------------------------------------------+' -ForegroundColor DarkGreen
    Write-Host ('  |  ' + (Pad 'COSA FARO'' SU QUESTA TV' 58) + '  |') -ForegroundColor Green
    Write-Host '  +--------------------------------------------------------------+' -ForegroundColor DarkGreen
    Write-Host "  $descrLista" -ForegroundColor DarkGreen
    $n = 0
    foreach ($cat in $NomiCategorie.Keys) {
        $qui = @($voci | Where-Object { $_.c -eq $cat })
        if ($qui.Count -eq 0) { continue }
        Write-Host ("  {0} ({1})" -f $NomiCategorie[$cat], $qui.Count) -ForegroundColor Green
        foreach ($v in $qui) {
            $n++
            $v | Add-Member -NotePropertyName Num -NotePropertyValue $n -Force
            $nome = if ($v.n) { "  - $($v.n)" } else { '' }
            Write-Host ("    [{0,2}] {1}{2}" -f $n, $v.p, $nome) -ForegroundColor DarkGreen
        }
    }
    if ($n -eq 0) { Write-Host '  Niente da spegnere: questa TV e'' gia'' pulita (o non ho una lista sicura).' -ForegroundColor Green }
    Write-Host '  Spengo soltanto (pm disable-user): niente viene cancellato, "Annulla tutto" riaccende tutto.' -ForegroundColor DarkGreen
}

# Android TV: la Home originale torna se TV Liberata non e' diventata la Home (subito o dopo il riavvio).
function RiaccendiHomeOriginali([string]$dir, [string]$quando) {
    $f = Join-Path $dir 'home-spente.txt'
    if (-not (Test-Path $f)) { return }
    $hs = @(Get-Content $f | Where-Object { $_ })
    foreach ($p in $hs) { Fai "pm enable $p" | Out-Null }
    if ($hs.Count) { Avviso "TV Liberata non e' la Home $quando`: riaccesa la Home originale ($($hs -join ', '))" }
}

# Uno screenshot piccolo della Home a fine configurazione (anteprima per il rapporto).
function Anteprima([string]$dir) {
    try {
        Sh 'screencap -p /sdcard/tvl-anteprima.png' | Out-Null
        AdbRun @('-s', $Script:Tv, 'pull', '/sdcard/tvl-anteprima.png', (Join-Path $dir 'anteprima-home.png')) | Out-Null
        Sh 'rm -f /sdcard/tvl-anteprima.png' | Out-Null
    } catch { }
}

# I backup di questa TV: per numero di serie; i vecchi (2.0 in poi) ritrovati per IP o dal getprop e aggiornati.
function BackupDellaTv([string]$id) {
    $tutti = @(Get-ChildItem -Directory (Join-Path $Here 'backup') -ErrorAction SilentlyContinue | Where-Object { Test-Path "$($_.FullName)\tv.txt" })
    $miei = @()
    foreach ($d in $tutti) {
        $t = Get-Content "$($d.FullName)\tv.txt"
        $suo = ($t -contains "id=$id")
        if (-not $suo -and $id) {
            $gp = "$($d.FullName)\getprop.txt"
            $vecchio = ($t -contains "tv=$($Script:Tv)") -or ((Test-Path $gp) -and ((Get-Content $gp -Raw) -match "\[ro\.serialno\]: \[$([regex]::Escape($id))\]"))
            if ($vecchio -and -not ($t -match '^id=')) { if (-not $Prova) { Add-Content "$($d.FullName)\tv.txt" "id=$id" -Encoding ascii }; $suo = $true }
        }
        if ($suo) { $miei += $d }
    }
    return @($miei | Sort-Object { $_.CreationTime })
}

# Sicurezza: ro.adb.secure=0 (o vuoto) = la TV accetta chiunque sulla rete senza chiedere.
function AvvisoAdbAperto {
    $s = (Sh 'getprop ro.adb.secure').Trim()
    if ($s -ne '1') {
        Write-Host ''
        Write-Host '  +--------------------------------------------------------------+' -ForegroundColor Yellow
        Write-Host '  |  ATTENZIONE: questa TV accetta connessioni ADB SENZA chiedere  |' -ForegroundColor Yellow
        Write-Host '  |  il permesso (ro.adb.secure non e'' 1). Chiunque sulla tua rete |' -ForegroundColor Yellow
        Write-Host '  |  puo'' collegarsi: usa questa TV solo sulla rete di casa.       |' -ForegroundColor Yellow
        Write-Host '  +--------------------------------------------------------------+' -ForegroundColor Yellow
        Log "ro.adb.secure=$s"
    }
}

# Ricerca via mDNS: le TV col debug wireless (adb) e quelle accese ma senza debug (telecomando Android TV, Chromecast).
function MdnsAdb {
    $out = @()
    foreach ($r in ((AdbRun @('mdns', 'services')) -split "`r?`n")) {
        if ($r -match '^(\S+)\s+(_adb[\w-]*\._tcp)\.?\s+([\d.]+):(\d+)') { $out += [pscustomobject]@{ Nome = $Matches[1]; Tipo = $Matches[2]; Ip = $Matches[3]; Porta = $Matches[4] } }
    }
    return $out
}
function MdnsTv {
    # Le TV accese si annunciano in rete anche col debug spento: Android TV (telecomando), Google Cast, Fire TV.
    # Si ascolta sulla porta 5353 (come fa Windows) da ogni scheda di rete: con una VPN accesa la domanda uscirebbe
    # dalla VPN e la TV non la sentirebbe. Risultato: IP -> "tipo  nome".
    $trovate = @{}
    $servizi = [ordered]@{ '_androidtvremote2._tcp.local' = 'Android TV'; '_googlecast._tcp.local' = 'Google Cast'; '_amzn-wplay._tcp.local' = 'Fire TV' }
    $q = New-Object System.Collections.Generic.List[byte]
    $q.AddRange([byte[]](0, 0, 0, 0, 0, $servizi.Count, 0, 0, 0, 0, 0, 0))
    foreach ($nome in $servizi.Keys) {
        foreach ($l in $nome.Split('.')) { $q.Add([byte]$l.Length); $q.AddRange([Text.Encoding]::ASCII.GetBytes($l)) }
        $q.AddRange([byte[]](0, 0, 12, 0, 1))
    }
    $gruppo = [Net.IPAddress]::Parse('224.0.0.251')
    $dest = New-Object System.Net.IPEndPoint($gruppo, 5353)
    $miei = @()
    try { $miei = @(Get-NetIPAddress -AddressFamily IPv4 -ErrorAction Stop | Where-Object { $_.IPAddress -notmatch '^(127\.|169\.254\.)' } | ForEach-Object { $_.IPAddress }) } catch { }
    $u = $null
    try {
        $u = New-Object System.Net.Sockets.UdpClient
        $u.Client.SetSocketOption([Net.Sockets.SocketOptionLevel]::Socket, [Net.Sockets.SocketOptionName]::ReuseAddress, $true)
        $u.Client.Bind((New-Object System.Net.IPEndPoint([Net.IPAddress]::Any, 5353)))
        foreach ($a in $miei) {
            try {
                $ia = [Net.IPAddress]::Parse($a)
                $u.JoinMulticastGroup($gruppo, $ia)
                $u.Client.SetSocketOption([Net.Sockets.SocketOptionLevel]::IP, [Net.Sockets.SocketOptionName]::MulticastInterface, $ia.GetAddressBytes())
                [void]$u.Send($q.ToArray(), $q.Count, $dest)
            } catch { Log "mDNS da $a non riuscito: $($_.Exception.Message)" }
        }
        $latin = [Text.Encoding]::GetEncoding(28591)
        $fine = (Get-Date).AddSeconds(3)
        while ((Get-Date) -lt $fine) {
            if ($u.Available -le 0) { Start-Sleep -Milliseconds 50; continue }
            $ep = New-Object System.Net.IPEndPoint([Net.IPAddress]::Any, 0)
            $b = $u.Receive([ref]$ep)
            $txt = $latin.GetString($b)
            $tipo = ''
            foreach ($k in $servizi.Keys) { if ($txt.Contains($k.Split('.')[0])) { $tipo = $servizi[$k]; break } }
            if (-not $tipo) { continue }
            $nome = ''
            if ($txt -match '[\x00-\x1f](?:fn|n)=([^\x00-\x1f]{1,60})') { $nome = [Text.Encoding]::UTF8.GetString($latin.GetBytes($Matches[1])) }
            $ip = $ep.Address.ToString()
            if (-not $trovate.ContainsKey($ip) -or ($nome -and $trovate[$ip] -notmatch '  ')) { $trovate[$ip] = $(if ($nome) { "$tipo  $nome" } else { $tipo }) }
        }
    } catch { Log "mDNS non disponibile: $($_.Exception.Message)" }
    finally { if ($u) { try { $u.Close() } catch { } } }
    return $trovate
}

# Abbinamento con codice ("Debug wireless": Google TV recenti; Fire OS 8 da verificare quando capita).
function Abbina {
    Write-Host ''
    Write-Host '  ABBINAMENTO CON CODICE (debug wireless)' -ForegroundColor Green
    Write-Host '  Sulla TV: Impostazioni > Sistema (o Preferenze dispositivo) > Opzioni sviluppatore >' -ForegroundColor Green
    Write-Host '  "Debug wireless" (attivo) > "Associa dispositivo con codice di associazione".' -ForegroundColor Green
    Write-Host '  Sulla TV compaiono un codice di 6 cifre e un indirizzo con la porta.' -ForegroundColor Green
    $pair = $null
    $ok = AspettaInLinea 'Cerco la TV che aspetta l''abbinamento' { $script:mdnsPair = @(MdnsAdb | Where-Object { $_.Tipo -like '_adb-tls-pairing*' }); $script:mdnsPair.Count -gt 0 } 60
    if ($ok) { $pair = "$($script:mdnsPair[0].Ip):$($script:mdnsPair[0].Porta)" }
    else { $pair = Chiedi 'Non la trovo da solo: scrivi l''indirizzo:porta mostrato sulla TV (es. 192.168.1.60:37123)' }
    if (-not $pair) { return $null }
    $codice = ''
    while ($codice -notmatch '^\d{6}$') { $codice = Chiedi 'Scrivi il codice di 6 cifre mostrato sulla TV' }
    $r = AdbRun @('pair', $pair, $codice)
    Log "adb pair $pair => $r"
    if ($r -notmatch 'Successfully paired') { Write-Host "  Abbinamento non riuscito: $r" -ForegroundColor Yellow; return $null }
    Ok 'abbinata'
    $ip = ($pair -split ':')[0]
    $conn = $null
    $okc = AspettaInLinea 'Cerco la porta di collegamento' { $script:mdnsConn = @(MdnsAdb | Where-Object { $_.Tipo -like '_adb-tls-connect*' -and $_.Ip -eq $ip }); $script:mdnsConn.Count -gt 0 } 30
    if ($okc) { $conn = "$ip`:$($script:mdnsConn[0].Porta)" }
    else { $conn = Chiedi 'Scrivi l''indirizzo:porta della schermata "Debug wireless" (non quello del codice)' }
    $r = AdbRun @('connect', $conn); Log "adb connect $conn => $r"
    if ((Stato $conn) -ne 'device') { Write-Host "  Collegamento non riuscito: $r" -ForegroundColor Yellow; return $null }
    # Anche la porta 5555 (serve a TV Liberata e alle prossime volte): dove la TV lo permette.
    if ($Prova) { Log "[prova] adb tcpip 5555"; return $conn }
    $t = AdbRun @('-s', $conn, 'tcpip', '5555'); Log "adb tcpip 5555 => $t"
    Start-Sleep -Seconds 3
    AdbRun @('connect', "$ip`:5555") | Out-Null
    if ((Stato "$ip`:5555") -eq 'device') { Ok 'porta 5555 attiva'; return "$ip`:5555" }
    Nota 'la TV non ha aperto la porta 5555: continuo con il collegamento wireless'
    return $conn
}

Passo 'Ricerca della TV'
if (-not $Ip) {
    $ips = @(Scansiona)
    $lista = @($ips | ForEach-Object { Descrivi $_ })
    # Le TV con il "Debug wireless" gia' abbinate a questo PC: una porta loro, annunciata via mDNS.
    foreach ($m in @(MdnsAdb | Where-Object { $_.Tipo -like '_adb-tls-connect*' -and $ips -notcontains $_.Ip })) {
        $lista += Descrivi "$($m.Ip):$($m.Porta)"
    }
    # Le TV accese ma senza debug (si annunciano come telecomando Android TV o Chromecast).
    $conDebug = @($lista | ForEach-Object { ($_.Ip -split ':')[0] })
    $senza = MdnsTv
    Write-Host ''
    if ($lista.Count -eq 0) { Write-Host '  Nessuna TV trovata con il debug ADB acceso.' -ForegroundColor Yellow }
    for ($i = 0; $i -lt $lista.Count; $i++) { Write-Host ("  [{0}] {1}" -f ($i + 1), $lista[$i].Testo) -ForegroundColor Green }
    foreach ($k in @($senza.Keys | Where-Object { $conDebug -notcontains $_ })) {
        Write-Host ("  [-] {0}  {1}  - trovata, ma il debug ADB e' spento" -f $k, $senza[$k]) -ForegroundColor DarkGreen
    }
    if ($lista.Count -eq 0) {
        Write-Host '  Sulla TV: Impostazioni > La mia Fire TV > Opzioni sviluppatore > Debug ADB: attivo.' -ForegroundColor Green
        Write-Host '  (L''indirizzo IP e'' sulla schermata di TV Liberata, o in Impostazioni > La mia Fire TV > Informazioni > Rete.)' -ForegroundColor Green
    }
    $n = if ($lista.Count -eq 1) { Chiedi 'Invio = questa TV,  A = abbina un''altra TV con codice,  0 = scrivo io l''IP' }
         elseif ($lista.Count -gt 1) { Chiedi 'Numero della TV da configurare (A = abbina con codice, 0 = scrivo io l''IP)' }
         else { Chiedi 'Scrivi l''indirizzo IP della TV (oppure A per abbinarla con il codice di 6 cifre)' }
    if ($n.ToUpper() -eq 'A') { $Ip = Abbina }
    elseif ($lista.Count -eq 1 -and $n -eq '') { $Ip = $lista[0].Ip }
    elseif ($lista.Count -gt 0 -and $n -match '^\d+$' -and [int]$n -ge 1 -and [int]$n -le $lista.Count) { $Ip = $lista[[int]$n - 1].Ip }
    elseif ($lista.Count -eq 0) { $Ip = $n }
    else { $Ip = Chiedi 'Scrivi l''indirizzo IP della TV' }
}
if (-not $Ip) { Esci 'Nessun indirizzo IP: mi fermo.' }
$Script:Tv = if ($Ip -match ':') { $Ip } else { "${Ip}:5555" }

# =================================================================================================================
#  3. CONSENSO SULLA TV
# =================================================================================================================
Passo 'Collegamento'
AdbRun @('connect', $Script:Tv) | Out-Null
ControllaEta $Script:Tv
if ((Stato $Script:Tv) -ne 'device') {
    Write-Host ''
    Write-Host '  GUARDA LA TV: compare "Consentire il debug USB?".' -ForegroundColor Yellow
    Write-Host '  Spunta "Consenti sempre da questo computer" e premi OK.' -ForegroundColor Yellow
    Write-Host ''
    $ok = AspettaInLinea 'Aspetto il consenso sulla TV' { AdbRun @('connect', $Script:Tv) | Out-Null; (Stato $Script:Tv) -eq 'device' } 180
    if (-not $ok) { Esci 'Nessun consenso in 3 minuti. Controlla che la TV sia accesa e riprova.' }
}
$FireOs = (Sh 'getprop ro.product.manufacturer') -eq 'Amazon'
$Sdk = Sh 'getprop ro.build.version.sdk'
Ok ("collegato: {0} {1}, {2}" -f (Sh 'getprop ro.product.manufacturer'), (Sh 'getprop ro.product.model'),
    $(if ($FireOs) { Sh 'getprop ro.build.version.name' } else { "Android $(Sh 'getprop ro.build.version.release')" }))
if (-not ($Sdk -match '^\d+$') -or [int]$Sdk -lt 26) {
    TroppoVecchia (Sh 'getprop ro.product.manufacturer') (Sh 'getprop ro.product.model') `
        (SistemaBreve $FireOs (Sh 'getprop ro.build.version.name') (Sh 'getprop ro.build.version.release'))
}
AvvisoAdbAperto
if ($Prova) { Write-Host ''; Write-Host '  MODALITA'' PROVA: non cambio niente sulla TV.' -ForegroundColor Yellow }

# =================================================================================================================
#  UTILITA'
# =================================================================================================================
function Scarica([string]$url, [string]$dest) {
    try { Invoke-WebRequest -Uri $url -OutFile $dest -UseBasicParsing } catch { return $false }
    return (Test-Path $dest) -and ((Get-Item $dest).Length -gt 0)
}
function LeggiJson([string]$nome) {
    if ($Liste) { return (Get-Content (Join-Path $Liste $nome) -Raw -Encoding UTF8 | ConvertFrom-Json) }
    $f = Join-Path $env:TEMP "tvliberata-$nome"
    try { Invoke-WebRequest -Uri "$Raw/$nome" -OutFile $f -UseBasicParsing; return (Get-Content $f -Raw -Encoding UTF8 | ConvertFrom-Json) }
    catch { Log "Non riesco a leggere $nome dal repository: $($_.Exception.Message)"; return $null }
}
function Pacchetti([string]$opz) {
    return @(((Sh "pm list packages $opz") -split "`r?`n") | ForEach-Object { ($_ -replace '^package:', '').Trim() } | Where-Object { $_ -and $_ -notmatch '\s' })
}
function Installata([string]$p) { return (Sh "pm path $p") -match 'package:' }
# True se l'app ha un'icona avviabile (Home TV o telefono).
function Avviabile([string]$p) {
    foreach ($cat in 'android.intent.category.LEANBACK_LAUNCHER', 'android.intent.category.LAUNCHER') {
        if ((Sh "cmd package resolve-activity --brief -a android.intent.action.MAIN -c $cat $p") -match "$([regex]::Escape($p))/") { return $true }
    }
    return $false
}
function ServiziConGuard([string]$lista) {
    $l = if ($lista -eq 'null' -or -not $lista) { @() } else { @($lista -split ':' | Where-Object { $_ }) }
    # Un solo servizio Home: via quello di TV Liberata gia' presente, quello della vecchia app (com.gathin.tvhome) e
    # la Guard di dumbtv home. Due servizi che si contendono la Home vanno in conflitto. Gli altri servizi restano.
    $l = @($l | Where-Object { $_ -notmatch 'FireHomeGuard$' -and $_ -ne 'tv.dumbtv.home/tv.dumbtv.home.Guard' -and $_ -ne 'tv.dumbtv.home/.Guard' })
    return (@($l) + $Guard) -join ':'
}
function ServiziSenzaGuard([string]$lista) {
    $l = if ($lista -eq 'null' -or -not $lista) { @() } else { @($lista -split ':' | Where-Object { $_ }) }
    return (@($l | Where-Object { $_ -notmatch [regex]::Escape("$Pkg/") })) -join ':'
}
# Android TV: le Home installate (pacchetti) e quella che il sistema usa davvero.
# Solo i launcher veri vengono spenti: niente Impostazioni, configurazione iniziale o app del televisore.
$HomeDaSpegnere = '^(com\.google\.android\.tvlauncher|com\.google\.android\.apps\.tv\.launcherx|com\.google\.android\.leanbacklauncher|com\.android\.launcher3?|.*launcher.*)$'
$HomeProtette = 'settings|setup|provision|tungsten|fallback|^android$|^com\.gathin\.'
# Google TV (2.1): la sua Home risponde al tasto Home qualunque sia la Home predefinita, e alcuni firmware la
# riaccendono a ogni avvio (Thomson/Expressluck, Android 14). Quindi non si spegne: il tasto Home lo prende il servizio
# tasti di TV Liberata (dalla 1.3.2) e il controllo e' "premo Home: si apre TV Liberata?".
$GoogleHome = 'com.google.android.apps.tv.launcherx'
$Script:GoogleTv = $false
$VersioneTastoHome = 132   # TV Liberata 1.3.2
function TastoHomeNostro {
    Sh 'input keyevent KEYCODE_WAKEUP' | Out-Null
    Sh 'am start -a android.settings.SETTINGS' | Out-Null
    Gira 3000
    for ($i = 0; $i -lt 3; $i++) {
        Sh 'input keyevent KEYCODE_HOME' | Out-Null; Gira 4000
        if ((Sh 'dumpsys window windows 2>/dev/null | grep mCurrentFocus') -match [regex]::Escape("$Pkg/")) { return $true }
    }
    return $false
}
# Android TV: la Home e' TV Liberata? Su Google TV si prova il tasto, sulle altre conta la Home predefinita.
function HomeNostra {
    if ($Script:GoogleTv) { return (TastoHomeNostro) }
    return ((HomePredefinita) -eq $Pkg)
}
function HomeInstallate {
    $out = Sh 'cmd package query-activities --brief -a android.intent.action.MAIN -c android.intent.category.HOME'
    $l = @()
    foreach ($r in ($out -split "`r?`n")) { if ($r -match '^\s*([A-Za-z0-9_.]+)/') { $l += $Matches[1] } }
    return @($l | Select-Object -Unique)
}
function HomePredefinita {
    $out = Sh 'cmd package resolve-activity --brief -a android.intent.action.MAIN -c android.intent.category.HOME'
    $ultima = (($out -split "`r?`n") | Where-Object { $_ -match '/' } | Select-Object -Last 1)
    if ($ultima -match '^\s*([A-Za-z0-9_.]+)/') { return $Matches[1] }
    return ''
}
# Android TV: il servizio di accessibilita' che serve al pulsante "Spegni" della Home (PowerOff). HomeKeyService
# e non InputKeyService: con le impostazioni di base intercetta solo il tasto "Tutte le app" (che la Sony non ha),
# mentre InputKeyService si prenderebbe il tasto Ingressi del telecomando. Le copie della vecchia app vanno via.
$TastiTv = "$Pkg/com.gathin.tvhome.HomeKeyService"
# Stato del servizio tasti: 'legato' (attivo e collegato), 'abilitato' (acceso nelle impostazioni ma Android non
# l'ha ancora collegato: succede sulla Sony, si collega al primo uso o al riavvio e Spegni funziona), 'spento'.
function StatoTasti {
    if ((Sh 'dumpsys accessibility') -match 'HomeKeyService') { return 'legato' }
    $lista = Sh 'settings get secure enabled_accessibility_services'
    $on = Sh 'settings get secure accessibility_enabled'
    if (($lista -split ':') -contains $TastiTv -and $on -eq '1') { return 'abilitato' }
    return 'spento'
}
function ServiziConTasti([string]$lista) {
    $l = if ($lista -eq 'null' -or -not $lista) { @() } else { @($lista -split ':' | Where-Object { $_ }) }
    $l = @($l | Where-Object { $_ -ne $TastiTv -and $_ -notmatch '^com\.gathin\.tvhome/' })
    return (@($l) + $TastiTv) -join ':'
}
function NomeApp([string]$p) {
    $l = Sh "dumpsys package $p 2>/dev/null | grep -m1 'versionName'"
    return "$p  $($l.Trim())"
}
# Scelta da un elenco numerato: T = tutte, N = nessuna, oppure numeri separati da virgola.
function Scegli($elenco, [string]$domanda) {
    $r = Chiedi "$domanda`n  T = tutte, N = nessuna, oppure i numeri separati da virgola (es. 1,3)"
    if ($r.ToUpper() -eq 'T') { return @($elenco) }
    $out = @()
    if ($r -and $r.ToUpper() -ne 'N') {
        foreach ($n in ($r -split '[,; ]+')) { if ($n -match '^\d+$' -and [int]$n -ge 1 -and [int]$n -le $elenco.Count) { $out += $elenco[[int]$n - 1] } }
    }
    return @($out | Select-Object -Unique)
}

# =================================================================================================================
#  SCHERMATA FINALE
# =================================================================================================================
function Riepilogo([string]$scritta, [string[]]$extra = @()) {
    Clear-Host
    Write-Host ''
    foreach ($riga in ($scritta -split "`r?`n")) { Write-Host ("  " + $riga) -ForegroundColor Green; Start-Sleep -Milliseconds 120 }
    Write-Host ''
    $tempo = (Get-Date) - $Script:T0
    Linea
    Write-Host ("  Tempo totale: {0:D2}:{1:D2}     Fatto: {2}     Avvisi: {3}" -f [int][Math]::Floor($tempo.TotalMinutes), $tempo.Seconds, $Fatto.Count, $NonRiuscito.Count) -ForegroundColor Green
    Linea
    Write-Host ''
    Write-Host '  +--------------------------------------------------------------+' -ForegroundColor DarkGreen
    foreach ($f in $Fatto) { Write-Host ('  |  ' + (Pad "[ OK ] $f" 58) + '  |') -ForegroundColor Green; Start-Sleep -Milliseconds 40 }
    foreach ($f in $NonRiuscito) { Write-Host ('  |  ' + (Pad "[ !! ] $f" 58) + '  |') -ForegroundColor Yellow; Start-Sleep -Milliseconds 40 }
    Write-Host '  +--------------------------------------------------------------+' -ForegroundColor DarkGreen
    foreach ($e in $extra) { Write-Host "  $e" -ForegroundColor Green }
    Write-Host ''
    if ($NonRiuscito.Count -eq 0) { Batti '  TUTTO A POSTO. Il debug ADB resta acceso.' 15 }
    else { Batti ("  FINITO CON {0} AVVISI: leggili qui sopra." -f $NonRiuscito.Count) 15 'Yellow' }
    Write-Host "  Registro completo: $Log" -ForegroundColor DarkGreen
    try { [Console]::Beep(880, 120); [Console]::Beep(1320, 180) } catch { }
}

# =================================================================================================================
#  CONFIGURA
# =================================================================================================================
function Configura {
    # ---------- tutte le domande SUBITO ----------
    Passo 'Domande (poi faccio tutto da solo)'
    if (-not $Nome) { $Nome = Chiedi 'Nome di questa TV (es. Salotto)' }
    if (-not $Nome) { $Nome = 'TV' }
    $nomeFile = ($Nome -replace '[^A-Za-z0-9_-]', '-')
    # La "cartolina" (1.1.0): la risposta passa all'app con la configurazione del dispositivo.
    if (-not $Cartolina) {
        Write-Host ''
        Write-Host '  Vuoi far sapere a Syntax che usi TV Liberata?' -ForegroundColor Green
        Write-Host '  A ogni aggiornamento viene inviato solo il nome di questa TV, la versione e il modello.' -ForegroundColor DarkGreen
        Write-Host '  Puoi cambiare idea in Sistema.' -ForegroundColor DarkGreen
        Write-Host '  La cartolina serve anche per le funzioni riservate agli amici di Syntax.' -ForegroundColor DarkGreen
        while (-not $Cartolina) {
            $r = (Chiedi 'S = Si'', N = No  (Invio = Si'')').ToUpper()
            if ($r -eq '' -or $r -eq 'S') { $Cartolina = 'si' } elseif ($r -eq 'N') { $Cartolina = 'no' }
        }
    }

    Write-Host ''
    Write-Host '    > Leggo le liste aggiornate dal repository...' -ForegroundColor Green
    $pacchetto = LeggiJson 'pacchetto-app.json'
    $pulizia = if ($FireOs) { LeggiJson 'pulizia-fireos.json' } else { $null }
    if (-not $pacchetto) { Esci 'Non riesco a leggere pacchetto-app.json dal repository: controlla internet e riprova.' }
    $mai = if ($pulizia) { @($pulizia.mai) } else { @($Pkg) }
    $tenere = @($pacchetto.app | ForEach-Object { $_.pacchetto })
    $piattaforma = if ($FireOs) { 'fireos' } else { 'androidtv' }
    $mie = @($pacchetto.app | Where-Object { -not $_.solo -or $_.solo -eq $piattaforma })

    Write-Host '    > Guardo quali app ci sono sulla TV...' -ForegroundColor Green
    $terze = @(Pacchetti '-3' | Where-Object { $tenere -notcontains $_ -and $mai -notcontains $_ -and $_ -ne $Pkg -and
        $_ -notmatch '\.overlay\.' -and (Avviabile $_) })
    $daTogliere = @()
    $Script:Nascoste = @()
    if ($terze.Count -gt 0) {
        Write-Host ''
        Write-Host '  Queste app non fanno parte di TV Liberata:' -ForegroundColor Green
        for ($i = 0; $i -lt $terze.Count; $i++) { Write-Host ("    [{0}] {1}" -f ($i + 1), (NomeApp $terze[$i])) -ForegroundColor Green }
        $daTogliere = @(Scegli $terze 'Quali DISINSTALLARE?')
        $restano = @($terze | Where-Object { $daTogliere -notcontains $_ })
        if ($restano.Count -gt 0) {
            Write-Host ''
            Write-Host '  Restano installate:' -ForegroundColor Green
            for ($i = 0; $i -lt $restano.Count; $i++) { Write-Host ("    [{0}] {1}" -f ($i + 1), (NomeApp $restano[$i])) -ForegroundColor Green }
            $Script:Nascoste = @(Scegli $restano 'Quali NASCONDERE dalla Home di TV Liberata? (si rimettono da Impostazioni TV Liberata)')
        }
    } else { Write-Host '    > Nessuna app da togliere.' -ForegroundColor Green }

    # ---------- il piano della pulizia (2.0): lista del modello, protezioni, conferma ----------
    Write-Host '    > Cerco la lista per questo modello...' -ForegroundColor Green
    $tutti = Pacchetti ''
    $giaOff = Pacchetti '-d'
    $homeApps = @(HomeInstallate)
    $marca = Sh 'getprop ro.product.manufacturer'; $modello = Sh 'getprop ro.product.model'
    $scelta = ScegliListaTv (LeggiListeTv) $marca $modello (Sh 'getprop ro.product.device') (Sh 'getprop ro.product.name') ([int]$Sdk) $tutti
    $voci = @(); $visti = @{}
    if ($pulizia) {
        # Fire TV: prima la nostra pulizia-fireos.json, che vince sui conflitti; poi quella di cleanyourtv.
        foreach ($e in $pulizia.disattiva) { $visti[$e.pacchetto] = $true; $voci += [pscustomobject]@{ p = $e.pacchetto; c = (CategoriaDaGruppo $e.gruppo); n = '' } }
    }
    if ($scelta) {
        foreach ($e in $scelta.Pacchetti) {
            if ($e.c -eq 'chiedi' -or $visti.ContainsKey($e.p)) { continue }
            $visti[$e.p] = $true; $voci += [pscustomobject]@{ p = $e.p; c = $e.c; n = "$($e.n)" }
        }
    }
    $voci = @($voci | Where-Object { $tutti -contains $_.p -and $giaOff -notcontains $_.p -and $mai -notcontains $_.p -and
        $tenere -notcontains $_.p -and $daTogliere -notcontains $_.p -and -not (Protetto $_.p $homeApps) })
    $fonte = if (-not $scelta) { '' } elseif ($scelta.Tipo -eq 'esatta') { "cleanyourtv $($scelta.Id)" } else { "cleanyourtv, lista prudente $($scelta.Id)" }
    $descr = if ($pulizia -and $fonte) { "Liste: pulizia Fire TV + $fonte" } elseif ($pulizia) { 'Lista: pulizia Fire TV di TV Liberata' }
             elseif ($fonte) { "Lista: $fonte" } else { 'Nessuna lista sicura per questo modello' }
    Log "piano: $descr, $($voci.Count) voci"
    while ($true) {
        MostraPiano $voci $descr
        if ($Azione -or $voci.Count -eq 0) { break }
        $r = Chiedi 'Numeri da TOGLIERE dal piano (es. 3,7)  -  Invio = va bene cosi'''
        if (-not $r) { break }
        $via = @($r -split '[,; ]+' | Where-Object { $_ -match '^\d+$' } | ForEach-Object { [int]$_ })
        $voci = @($voci | Where-Object { $via -notcontains $_.Num })
    }

    $store =@($mie | Where-Object { $_.tipo -eq 'store' -and $_.pacchetto -ne $Pkg -and -not (Installata $_.pacchetto) })
    Write-Host ''
    Linea
    Write-Host "  Nome TV:          $Nome" -ForegroundColor Green
    Write-Host ("  Da disinstallare: {0}" -f $(if ($daTogliere.Count) { $daTogliere -join ', ' } else { 'nessuna' })) -ForegroundColor Green
    Write-Host ("  Da nascondere:    {0}" -f $(if ($Script:Nascoste.Count) { $Script:Nascoste -join ', ' } else { 'nessuna' })) -ForegroundColor Green
    Write-Host ("  Da spegnere:      {0} app (il piano qui sopra)" -f $voci.Count) -ForegroundColor Green
    if ($store.Count -gt 0) { Write-Host ("  Dall'Appstore:    {0}  (premerai Scarica sulla TV)" -f (($store | ForEach-Object { $_.nome }) -join ', ')) -ForegroundColor Green }
    Linea
    if (-not $Azione) { [void](Chiedi 'Tutto pronto. Premi Invio per iniziare (da qui faccio tutto da solo)') }

    # ---------- da qui: automatico ----------
    ApriCruscotto $(if ($Prova) { 'configurazione (PROVA)' } else { 'configurazione in corso' }) @(
        'Backup delle impostazioni', 'TV Liberata', 'Disinstallo le app scelte', 'Pulizia (il piano)', 'Pacchetto app',
        'Permessi', 'TV Liberata come Home', 'Screensaver e filtro DNS', 'Riavvio e verifica')

    # 1. Backup
    ProssimoPasso
    $dir = Join-Path $Here ("backup\{0}-{1}" -f $nomeFile, (Get-Date -Format 'yyyyMMdd-HHmmss'))
    New-Item -ItemType Directory -Force $dir | Out-Null
    $v = Voce 'elenco delle app'
    (Pacchetti '') | Out-File -Encoding ascii "$dir\pacchetti.txt"
    (Pacchetti '-d') | Out-File -Encoding ascii "$dir\pacchetti-disattivati.txt"
    (Pacchetti '-3') | Out-File -Encoding ascii "$dir\pacchetti-terze-parti.txt"
    Chiudi $v; $Script:Sub = 0.3
    $v = Voce 'impostazioni di sistema'
    foreach ($ns in 'secure', 'global', 'system') { Sh "settings list $ns" | Out-File -Encoding utf8 "$dir\settings-$ns.txt" }
    Sh 'getprop' | Out-File -Encoding utf8 "$dir\getprop.txt"
    Chiudi $v; $Script:Sub = 0.6
    $v = Voce 'impostazioni che cambio'
    $toccate = 'secure enabled_accessibility_services', 'secure accessibility_enabled', 'secure always_on_vpn_app',
        'secure screensaver_components', 'system screen_off_timeout', 'global alarm_manager_constants'
    $toccate | ForEach-Object { "$_=$(Sh "settings get $_")" } | Out-File -Encoding ascii "$dir\impostazioni-toccate.txt"
    $idTv = IdTv
    "tv=$($Script:Tv)", "id=$idTv", "nome=$Nome", "modello=$marca $modello", "fireos=$FireOs", "lista=$descr",
        "data=$(Get-Date -Format s)" | Out-File -Encoding ascii "$dir\tv.txt"
    Chiudi $v
    if ((Get-Item "$dir\pacchetti.txt").Length -lt 100 -or (Get-Item "$dir\settings-secure.txt").Length -lt 100) {
        Ko 'backup incompleto: mi fermo senza cambiare niente'
        ChiudiCruscotto; Riepilogo $ScrittaAnnullato; return
    }
    Ok "backup salvato"
    Nota $dir

    # 2. TV Liberata
    ProssimoPasso
    if (Installata $Pkg) { Ok ("gia' installata ({0})" -f ((Sh "dumpsys package $Pkg 2>/dev/null | grep -m1 versionName") -replace '\s+', ' ').Trim()) }
    else {
        $apk = Join-Path $env:TEMP 'tv-liberata.apk'
        $v = Voce 'scarico TV Liberata dalla Release'
        if ($Prova) { Chiudi $v 'prova' 'DarkGreen' }
        elseif (Scarica $ApkUrl $apk) {
            Chiudi $v; $Script:Sub = 0.5
            $v = Voce 'installo TV Liberata'
            $r = AdbRun @('-s', $Script:Tv, 'install', '-r', $apk)
            if ($r -match 'Success') { Chiudi $v; [void]$Fatto.Add('TV Liberata installata') }
            else { Chiudi $v '!!' 'Yellow'; Avviso "TV Liberata non installata: $r"; ChiudiCruscotto; Riepilogo $ScrittaAnnullato; return }
        } else { Chiudi $v '!!' 'Yellow'; Avviso 'TV Liberata non scaricata'; ChiudiCruscotto; Riepilogo $ScrittaAnnullato; return }
    }

    # 3. Disinstallo le app scelte
    ProssimoPasso
    $tolte = @()
    if ($daTogliere.Count -eq 0) { Nota 'nessuna app da disinstallare' }
    $i = 0
    foreach ($p in $daTogliere) {
        $i++; $Script:Sub = $i / [Math]::Max(1, $daTogliere.Count)
        $v = Voce "disinstallo $p"
        if ($Prova) { Chiudi $v 'prova' 'DarkGreen'; continue }
        $o = AdbRun @('-s', $Script:Tv, 'uninstall', $p)
        if ($o -match 'Success') { $tolte += $p; Chiudi $v 'tolta'; [void]$Fatto.Add("disinstallata $p") }
        else { Chiudi $v '!!' 'Yellow'; Avviso "non disinstallata $p" }
    }
    if (-not $Prova) { $tolte | Out-File -Encoding ascii "$dir\app-disinstallate.txt" }

    # 4. Pulizia: il piano confermato, un pacchetto per comando (pm disable-user, mai disinstallato)
    ProssimoPasso
    $applicate = @()
    if ($FireOs -and -not $pulizia) { Ko 'pulizia-fireos.json non letto: uso solo la lista di cleanyourtv' }
    if ($voci.Count -eq 0) { Nota 'niente da spegnere' }
    Nota $descr
    $i = 0
    foreach ($e in $voci) {
        $i++; $Script:Sub = $i / [Math]::Max(1, $voci.Count)
        $p = $e.p
        if (Protetto $p $homeApps) { continue }   # doppio controllo: mai i componenti che servono alla TV
        $v = Voce $p
        $o = Fai "pm disable-user --user 0 $p"
        if ($Prova) { $applicate += $p; Chiudi $v 'prova' 'DarkGreen' }
        elseif ($o -match 'disabled-user') { $applicate += $p; Chiudi $v 'disattivata' }
        else { Chiudi $v 'non toccata' 'DarkGreen' }
    }
    [void]$Fatto.Add(("{0} app spente" -f $applicate.Count))
    # Un pacchetto per riga: lo legge anche tools/restore.sh di cleanyourtv.
    if (-not $Prova) { $applicate | Out-File -Encoding ascii "$dir\pulizia-applicata.txt" }

    # 5. Pacchetto app
    ProssimoPasso
    $lista = @($mie | Where-Object { $_.pacchetto -ne $Pkg })
    $i = 0
    foreach ($a in $lista) {
        $i++; $Script:Sub = ($i - 1) / [Math]::Max(1, $lista.Count)
        if (Installata $a.pacchetto) { $v = Voce "$($a.nome)"; Chiudi $v "c'e' gia'"; continue }
        if ($a.tipo -eq 'sistema') { Ko "$($a.nome) non c'e' su questa TV"; continue }
        if ($a.tipo -eq 'libera') {
            $f = Join-Path $env:TEMP "$($a.pacchetto).apk"
            $v = Voce "$($a.nome): scarico e installo"
            if ($Prova) { Chiudi $v 'prova' 'DarkGreen'; continue }
            if (-not (Scarica $a.apk $f)) { Chiudi $v '!!' 'Yellow'; Avviso "$($a.nome): download non riuscito"; continue }
            if ($a.sha256 -and ((Get-FileHash $f -Algorithm SHA256).Hash.ToLower() -ne $a.sha256.ToLower())) { Chiudi $v '!!' 'Yellow'; Avviso "$($a.nome): impronta SHA-256 diversa, non installata"; continue }
            $o = AdbRun @('-s', $Script:Tv, 'install', '-r', $f)
            if ($o -match 'Success') { Chiudi $v 'installata'; [void]$Fatto.Add("$($a.nome) installata") } else { Chiudi $v '!!' 'Yellow'; Avviso "$($a.nome) non installata" }
        } elseif ($a.tipo -eq 'store') {
            $url = if ($FireOs) { "amzn://apps/android?p=$($a.pacchetto)" } else { "market://details?id=$($a.pacchetto)" }
            $v = Voce "$($a.nome): sulla TV premi SCARICA" 'Yellow'
            if ($Prova) { Chiudi $v 'prova' 'DarkGreen'; continue }
            Sh "am start -a android.intent.action.VIEW -d $url" | Out-Null
            # aspetta da solo che l'app risulti installata (massimo 3 minuti)
            $fine = (Get-Date).AddMinutes(3); $preso = $false
            while ((Get-Date) -lt $fine) {
                Gira 2000
                if (Installata $a.pacchetto) { $preso = $true; break }
            }
            if ($preso) { Chiudi $v 'installata'; [void]$Fatto.Add("$($a.nome) installata dall'Appstore") }
            else { Chiudi $v 'saltata' 'Yellow'; Avviso "$($a.nome) non installata (puoi farlo dopo dall'Appstore)" }
            Sh 'input keyevent KEYCODE_BACK' | Out-Null
        }
    }

    # 6. Permessi
    ProssimoPasso
    $v = Voce 'permesso impostazioni di sistema'
    Fai "pm grant $Pkg android.permission.WRITE_SECURE_SETTINGS" | Out-Null
    Chiudi $v $(if ($Prova) { 'prova' } else { 'OK' })
    $Script:Sub = 0.3
    foreach ($op in 'REQUEST_INSTALL_PACKAGES', 'ACTIVATE_VPN', 'GET_USAGE_STATS', 'WRITE_SETTINGS') {
        $v = Voce "permesso $op"; Fai "appops set $Pkg $op allow" | Out-Null; Chiudi $v $(if ($Prova) { 'prova' } else { 'OK' })
    }
    $Script:Sub = 0.7
    $nl = (@($Script:Nascoste) | ForEach-Object { '"' + $_ + '"' }) -join ','
    $cart = if ($Cartolina -eq 'si') { 'true' } else { 'false' }
    # Il nome senza virgolette ne' apici: viaggia tra apici nella shell della TV.
    $json = '{{"nome":"{0}","canale":"{1}","nascondi":[{2}],"cartolina":{3}}}' -f ($Nome -replace '["''\\]', ''), $Canale, $nl, $cart
    $v = Voce "nome $Nome, canale $Canale"
    if ($Prova) { Chiudi $v 'prova' 'DarkGreen' }
    else {
        # 2.1: la configurazione va nel comando (--es json). Prima si copiava dispositivo.json in Android/data, che da
        # Android 11 la shell non puo' piu' scrivere: la TV restava senza nome, canale e cartolina. Si controlla la
        # risposta vera ("caricata: ..."), non solo che il comando sia partito.
        # PowerShell 5.1 passa le virgolette interne ad adb solo scritte \" ; dalla 7.3 le passa da solo.
        $passa = if ($PSVersionTable.PSVersion -ge [version]'7.3' -and $PSNativeCommandArgumentPassing -ne 'Legacy') { $json } else { $json -replace '"', '\"' }
        $o = Sh "am broadcast -f 0x20 -n $Pkg/com.gathin.tvhome.DeviceConfig -a com.gathin.tvhome.DEVICE_CONFIG --es json '$passa'"
        Log "configurazione: $o"
        if ($o -match 'caricata:') { Chiudi $v; [void]$Fatto.Add("nome $Nome, canale $Canale") } else { Chiudi $v '!!' 'Yellow'; Avviso "configurazione del dispositivo non riuscita: $o" }
        if ((Sh "dumpsys package $Pkg 2>/dev/null | grep 'WRITE_SECURE_SETTINGS: granted=true'")) { [void]$Fatto.Add('permessi concessi') } else { Ko 'permesso WRITE_SECURE_SETTINGS non concesso' }
    }

    # 7. Home
    ProssimoPasso
    if ($FireOs) {
        # La Home Amazon resta installata e attiva: il servizio di TV Liberata la sostituisce quando compare.
        $v = Voce 'sveglie puntuali e niente risparmio energetico'
        $alarm = Sh 'settings get global alarm_manager_constants'
        if ($alarm -notmatch 'min_futurity=0') {
            $rest = (($alarm -replace '^null$', '') -split ',' | Where-Object { $_ -and $_ -notmatch '^min_futurity=' }) -join ','
            Fai ("settings put global alarm_manager_constants " + $(if ($rest) { "$rest,min_futurity=0" } else { 'min_futurity=0' })) | Out-Null
        }
        Fai "dumpsys deviceidle whitelist +$Pkg" | Out-Null
        Chiudi $v $(if ($Prova) { 'prova' } else { 'OK' })
        $Script:Sub = 0.2
        $v = Voce 'attivo il servizio Home di TV Liberata'
        $nuova = ServiziConGuard (Sh 'settings get secure enabled_accessibility_services')
        $legato = $false
        for ($t = 0; $t -lt 2 -and -not $legato; $t++) {
            Fai 'settings delete secure enabled_accessibility_services' | Out-Null
            if (-not $Prova) { Gira 2000 }
            Fai "settings put secure enabled_accessibility_services $nuova" | Out-Null
            Fai 'settings put secure accessibility_enabled 1' | Out-Null
            if ($Prova) { break }
            for ($i = 0; $i -lt 15; $i++) { if ((Sh 'dumpsys accessibility') -match 'FireHomeGuard|Home Fire TV|Fire TV home') { $legato = $true; break }; Gira 1000 }
        }
        if ($Prova) { Chiudi $v 'prova' 'DarkGreen' } elseif ($legato) { Chiudi $v } else { Chiudi $v '!!' 'Yellow' }
        $Script:Sub = 0.6
        if (-not $Prova) {
            $v = Voce 'provo il tasto Home'
            Sh 'input keyevent KEYCODE_WAKEUP' | Out-Null
            Sh "am start -n $Pkg/com.gathin.tvhome.MainActivity" | Out-Null
            Gira 3000
            $davanti = ''
            for ($i = 0; $i -lt 3; $i++) {
                Sh 'input keyevent KEYCODE_HOME' | Out-Null; Gira 4000
                $davanti = Sh 'dumpsys window windows 2>/dev/null | grep mCurrentFocus'
                if ($davanti -match [regex]::Escape("$Pkg/")) { break }
            }
            if ($legato -and $davanti -match [regex]::Escape("$Pkg/")) { Chiudi $v; [void]$Fatto.Add('Home = TV Liberata (servizio Home attivo)') }
            else {
                Chiudi $v '!!' 'Yellow'
                Avviso "Home non presa: rimessa la Home Amazon"
                $senza = ServiziSenzaGuard (Sh 'settings get secure enabled_accessibility_services')
                Sh 'settings delete secure enabled_accessibility_services' | Out-Null
                if ($senza) { Sh "settings put secure enabled_accessibility_services $senza" | Out-Null }
                Sh 'input keyevent KEYCODE_HOME' | Out-Null
            }
        }
    } else {
        # Il servizio tasti (pulsante Spegni; su Google TV anche il tasto Home).
        function AttivaTasti {
            $v = Voce 'attivo il servizio tasti (pulsante Spegni)'
            $nuova = ServiziConTasti (Sh 'settings get secure enabled_accessibility_services')
            Fai "settings put secure enabled_accessibility_services $nuova" | Out-Null
            Fai 'settings put secure accessibility_enabled 1' | Out-Null
            if ($Prova) { Chiudi $v 'prova' 'DarkGreen'; Nota "servizi: $nuova" }
            else {
                $st = 'spento'
                for ($i = 0; $i -lt 15; $i++) { $st = StatoTasti; if ($st -eq 'legato') { break }; Gira 1000 }
                if ($st -ne 'spento') { Chiudi $v; [void]$Fatto.Add('servizio tasti attivo (Spegni)') }
                else { Chiudi $v '!!' 'Yellow'; Avviso 'servizio tasti non attivo: il pulsante Spegni non funzionera''' }
            }
        }
        $v = Voce 'imposto la Home'
        $o = Fai "cmd package set-home-activity $Pkg/com.gathin.tvhome.MainActivity"
        if ($Prova) { Chiudi $v 'prova' 'DarkGreen' } elseif ($o -match 'Success') { Chiudi $v } else { Chiudi $v '!!' 'Yellow'; Avviso "Home: $o" }
        $Script:Sub = 0.3
        $Script:GoogleTv = (HomeInstallate) -contains $GoogleHome
        # Android TV torna alla sua Home (Google/Sony) anche dopo set-home-activity: la spengo (pm disable-user,
        # riattivabile; il nome finisce nel backup e "Annulla tutto" la riaccende). Google TV no: vedi $GoogleHome.
        $altre = @(HomeInstallate | Where-Object { $_ -ne $Pkg -and $_ -notmatch $HomeProtette })
        $spente = @()
        if ($Script:GoogleTv) {
            $altre = @()
            Nota 'Google TV: la Home di Google resta accesa, il tasto Home lo prende TV Liberata'
            $vc = Sh "dumpsys package $Pkg 2>/dev/null | grep -m1 versionCode"
            if ($vc -match 'versionCode=(\d+)' -and [int]$Matches[1] -lt $VersioneTastoHome) {
                Avviso 'Google TV: serve TV Liberata 1.3.2 o piu'' recente per il tasto Home'
            }
        } elseif ($altre.Count -eq 0) { Nota 'nessun''altra Home da spegnere' }
        foreach ($p in $altre) {
            if ($p -notmatch $HomeDaSpegnere) { Nota "Home $p lasciata accesa (non e' un launcher conosciuto)"; continue }
            $v = Voce "spengo la Home originale $p"
            $o = Fai "pm disable-user --user 0 $p"
            if ($Prova) { Chiudi $v 'prova' 'DarkGreen'; $spente += $p }
            elseif ($o -match 'disabled') { Chiudi $v 'spenta'; $spente += $p }
            else { Chiudi $v '!!' 'Yellow'; Avviso "Home originale $p non spenta: $o" }
        }
        if (-not $Prova) { $spente | Out-File -Encoding ascii "$dir\home-spente.txt" }
        # Con meno Home installate la scelta di prima puo' non valere piu': la rifaccio.
        if ($spente.Count) { Fai "cmd package set-home-activity $Pkg/com.gathin.tvhome.MainActivity" | Out-Null }
        # Google TV: il servizio tasti serve PRIMA del controllo (e' lui che porta il tasto Home a TV Liberata).
        if ($Script:GoogleTv) { AttivaTasti }
        $Script:Sub = 0.7
        $v = Voce $(if ($Script:GoogleTv) { 'provo il tasto Home' } else { 'controllo la Home predefinita' })
        if ($Prova) { Chiudi $v 'prova' 'DarkGreen' }
        else {
            if (HomeNostra) { Chiudi $v; [void]$Fatto.Add('Home = TV Liberata') }
            elseif ($Script:GoogleTv) { Chiudi $v '!!' 'Yellow'; Avviso 'Google TV: il tasto Home apre ancora la Home di Google' }
            else { Chiudi $v '!!' 'Yellow'; Avviso "la Home predefinita e' ancora $(HomePredefinita)"; RiaccendiHomeOriginali $dir 'subito' }
        }
        $Script:Sub = 0.85
        if (-not $Script:GoogleTv) { AttivaTasti }
    }

    # 8. Screensaver e filtro
    ProssimoPasso
    $v = Voce 'screensaver TV Liberata'
    Fai "settings put secure screensaver_components $Dream" | Out-Null
    $timeout = Sh 'settings get system screen_off_timeout'
    if ($timeout -notmatch '^\d+$' -or [long]$timeout -gt 1800000) { Fai 'settings put system screen_off_timeout 300000' | Out-Null }
    Chiudi $v $(if ($Prova) { 'prova' } else { 'OK' }); [void]$Fatto.Add('screensaver = TV Liberata')
    $Script:Sub = 0.5
    $v = Voce 'filtro DNS con blocco aggiornamenti di sistema'
    Fai "am broadcast -f 0x20 -n $Pkg/com.gathin.tvhome.FilterReceiver -a com.gathin.tvhome.FILTER --ez on true --ez ota true" | Out-Null
    Fai "settings put secure always_on_vpn_app $Pkg" | Out-Null
    Chiudi $v $(if ($Prova) { 'prova' } else { 'OK' }); [void]$Fatto.Add('filtro DNS acceso')

    # 9. Riavvio e verifica
    ProssimoPasso
    if ($Prova) { Nota 'in prova la TV non viene riavviata'; ChiudiCruscotto; Riepilogo $ScrittaFatto @('MODALITA'' PROVA: sulla TV non e'' stato cambiato niente.'); return }
    $v = Voce 'riavvio la TV (1-2 minuti)'
    # "adb reboot", non "shell reboot": su Fire OS 7.7 la shell non ha il permesso e la TV non si riavvia.
    AdbRun @('-s', $Script:Tv, 'reboot') | Out-Null
    Gira 40000
    $t0 = Get-Date
    while ((Stato $Script:Tv) -ne 'device' -and ((Get-Date) - $t0).TotalSeconds -lt 180) {
        $Script:Sub = [Math]::Min(0.6, ((Get-Date) - $t0).TotalSeconds / 180)
        Gira 5000; AdbRun @('connect', $Script:Tv) | Out-Null
    }
    if ((Stato $Script:Tv) -ne 'device') { Chiudi $v '!!' 'Yellow'; Avviso 'dopo il riavvio la TV non risponde: controlla a mano'; ChiudiCruscotto; Riepilogo $ScrittaFatto; return }
    $uptime = 0.0
    [void][double]::TryParse((((Sh 'cat /proc/uptime') -split ' ')[0]), [Globalization.NumberStyles]::Float, [Globalization.CultureInfo]::InvariantCulture, [ref]$uptime)
    if ($uptime -gt 600) { Chiudi $v '!!' 'Yellow'; Avviso 'la TV non si e'' riavviata: riavviala a mano e ricontrolla' } else { Chiudi $v 'riaccesa' }
    $Script:Sub = 0.7
    $v = Voce 'aspetto che si sistemi'
    Gira 20000
    Chiudi $v
    Sh 'input keyevent KEYCODE_WAKEUP' | Out-Null
    Sh 'input keyevent KEYCODE_HOME' | Out-Null
    $v = Voce 'controllo la Home'
    Gira 5000
    $davanti = Sh 'dumpsys window windows 2>/dev/null | grep mCurrentFocus'
    # Android TV: conta la Home predefinita (all'accensione la Sony puo' partire sull'ingresso TV/HDMI).
    $okHome = if ($FireOs) { $davanti -match [regex]::Escape("$Pkg/") } else { HomeNostra }
    if ($okHome) { Chiudi $v; [void]$Fatto.Add('dopo il riavvio la Home e'' TV Liberata') }
    else {
        Chiudi $v '!!' 'Yellow'; Avviso "dopo il riavvio la Home non e' TV Liberata"
        if (-not $FireOs) { RiaccendiHomeOriginali $dir 'dopo il riavvio' }
    }
    $Script:Sub = 0.85
    $v = Voce 'controllo il filtro DNS'
    # Il filtro riparte dopo l'avvio, anche qualche decina di secondi dopo: lo aspetto fino a un minuto.
    # (always_on_vpn_app su Fire OS resta vuoto: non e' un buon segnale.)
    $vpn = $false
    for ($k = 0; $k -lt 12 -and -not $vpn; $k++) {
        $vpn = (Sh 'dumpsys connectivity') -match 'type: VPN\[\], state: CONNECTED'
        if (-not $vpn) { Gira 5000 }
    }
    if ($vpn) { Chiudi $v } else { Chiudi $v '!!' 'Yellow'; Avviso 'filtro DNS non attivo dopo un minuto' }
    if ($FireOs) {
        $v = Voce 'controllo il servizio Home'
        if ((Sh 'dumpsys accessibility') -match 'FireHomeGuard|Home Fire TV') { Chiudi $v } else { Chiudi $v '!!' 'Yellow'; Avviso 'servizio Home non attivo' }
    } else {
        $v = Voce 'controllo il servizio tasti'
        if ((StatoTasti) -ne 'spento') { Chiudi $v } else { Chiudi $v '!!' 'Yellow'; Avviso 'servizio tasti non attivo dopo il riavvio' }
    }
    $v = Voce 'foto della Home e TV ricordata'
    Anteprima $dir
    Ricorda $idTv $Nome "$marca $modello" $(if ($FireOs) { Sh 'getprop ro.build.version.name' } else { "Android $(Sh 'getprop ro.build.version.release')" }) `
        ($Script:Tv -split ':')[0] $Canale
    Chiudi $v
    ChiudiCruscotto
    Riepilogo $ScrittaFatto @('Sulla TV premi OK su "Fatto!".')
}

# =================================================================================================================
#  ANNULLA
# =================================================================================================================
function Annulla {
    # La TV si riconosce dal numero di serie: il backup si trova anche se l'IP e' cambiato.
    $dirs = @(BackupDellaTv (IdTv))
    if ($dirs.Count -eq 0) { Esci "Nessun backup di questa TV accanto allo script: non so cosa rimettere." }
    $dir = $dirs[0].FullName   # il primo backup: lo stato di prima di TV Liberata
    Passo 'Annulla tutto'
    Write-Host "  Torno allo stato del backup:  $dir" -ForegroundColor Green
    if (-not (SiNo 'Procedo?')) { return }

    ApriCruscotto $(if ($Prova) { 'annullamento (PROVA)' } else { 'annullamento in corso' }) @('Riattivo le app', 'Tolgo Home, filtro e permessi', 'Impostazioni di prima')

    ProssimoPasso
    $daRiattivare = @()
    foreach ($d in ($dirs | ForEach-Object { "$($_.FullName)\pulizia-applicata.txt"; "$($_.FullName)\home-spente.txt" })) {
        if (Test-Path $d) { $daRiattivare += @(Get-Content $d | Where-Object { $_ }) }
    }
    $prima = Get-Content "$dir\pacchetti-disattivati.txt"
    $daRiattivare += @(Pacchetti '-d' | Where-Object { $prima -notcontains $_ -and $_ -notmatch '^com\.gathin\.' })
    $daRiattivare = @($daRiattivare | Select-Object -Unique)
    if ($daRiattivare.Count -eq 0) { Nota 'nessuna app da riattivare' }
    $i = 0
    foreach ($p in $daRiattivare) {
        $i++; $Script:Sub = $i / [Math]::Max(1, $daRiattivare.Count)
        $v = Voce $p; Fai "pm enable $p" | Out-Null; Chiudi $v $(if ($Prova) { 'prova' } else { 'riattivata' })
    }
    [void]$Fatto.Add(("{0} app riattivate" -f $daRiattivare.Count))

    ProssimoPasso
    $v = Voce 'servizio Home'
    $senza = ServiziSenzaGuard (Sh 'settings get secure enabled_accessibility_services')
    Fai 'settings delete secure enabled_accessibility_services' | Out-Null
    if ($senza) { Fai "settings put secure enabled_accessibility_services $senza" | Out-Null }
    Chiudi $v $(if ($Prova) { 'prova' } else { 'tolto' }); $Script:Sub = 0.3
    $v = Voce 'filtro DNS'
    Fai "am broadcast -f 0x20 -n $Pkg/com.gathin.tvhome.FilterReceiver -a com.gathin.tvhome.FILTER --ez on false" | Out-Null
    Chiudi $v $(if ($Prova) { 'prova' } else { 'spento' }); $Script:Sub = 0.6
    $v = Voce 'permessi di TV Liberata'
    Fai "pm revoke $Pkg android.permission.WRITE_SECURE_SETTINGS" | Out-Null
    foreach ($op in 'REQUEST_INSTALL_PACKAGES', 'ACTIVATE_VPN', 'GET_USAGE_STATS', 'WRITE_SETTINGS') { Fai "appops set $Pkg $op default" | Out-Null }
    Fai "dumpsys deviceidle whitelist -$Pkg" | Out-Null
    Chiudi $v $(if ($Prova) { 'prova' } else { 'tolti' })
    [void]$Fatto.Add('Home, filtro e permessi di TV Liberata tolti')

    ProssimoPasso
    foreach ($l in Get-Content "$dir\impostazioni-toccate.txt") {
        $k, $val = $l -split '=', 2; $ns, $name = $k -split ' ', 2
        if ($name -eq 'enabled_accessibility_services' -or $name -eq 'accessibility_enabled') { continue }
        $v = Voce "$name"
        if ($val -eq 'null' -or -not $val) { Fai "settings delete $ns $name" | Out-Null } else { Fai "settings put $ns $name $val" | Out-Null }
        Chiudi $v $(if ($Prova) { 'prova' } else { 'come prima' })
    }
    Fai 'input keyevent KEYCODE_HOME' | Out-Null
    [void]$Fatto.Add('screensaver, tempo dello schermo e filtro come prima; Home originale')

    $extra = @()
    $tolte = @()
    foreach ($d in $dirs) { if (Test-Path "$($d.FullName)\app-disinstallate.txt") { $tolte += Get-Content "$($d.FullName)\app-disinstallate.txt" } }
    $tolte = @($tolte | Where-Object { $_ } | Select-Object -Unique)
    if ($tolte.Count -gt 0) {
        $extra += 'Queste app erano state disinstallate e NON vengono reinstallate (riscaricale dall''Appstore se servono):'
        $extra += @($tolte | ForEach-Object { "    $_" })
    }
    if (-not $FireOs) { $extra += 'Sulla TV Android scegli di nuovo la Home originale quando te lo chiede (tasto Home).' }
    $extra += 'TV Liberata resta installata: per toglierla, Impostazioni > Applicazioni > TV Liberata > Disinstalla.'
    ChiudiCruscotto
    Riepilogo $ScrittaAnnullato $extra
}

# =================================================================================================================
#  2.0: CONTROLLA DOPO UN AGGIORNAMENTO DELLA TV
# =================================================================================================================
function Controlla {
    $id = IdTv
    $dirs = @(BackupDellaTv $id)
    if ($dirs.Count -eq 0) { Esci 'Nessun backup di questa TV: prima va configurata (scelta 1).' }
    Passo 'Controllo dopo un aggiornamento'
    ApriCruscotto $(if ($Prova) { 'controllo (PROVA)' } else { 'controllo in corso' }) @('App riaccese', 'Home e servizi', 'Filtro e screensaver')
    ProssimoPasso
    $spente = @()
    foreach ($d in $dirs) { if (Test-Path "$($d.FullName)\pulizia-applicata.txt") { $spente += Get-Content "$($d.FullName)\pulizia-applicata.txt" } }
    $spente = @($spente | Where-Object { $_ } | Select-Object -Unique)
    $tutti = Pacchetti ''; $giaOff = Pacchetti '-d'
    $riaccese = @($spente | Where-Object { $tutti -contains $_ -and $giaOff -notcontains $_ })
    if ($riaccese.Count -eq 0) { Nota 'nessuna app riaccesa dall''aggiornamento' }
    $i = 0
    foreach ($p in $riaccese) {
        $i++; $Script:Sub = $i / [Math]::Max(1, $riaccese.Count)
        $v = Voce "rispengo $p"; $o = Fai "pm disable-user --user 0 $p"
        if ($Prova) { Chiudi $v 'prova' 'DarkGreen' } elseif ($o -match 'disabled') { Chiudi $v 'spenta' } else { Chiudi $v 'non toccata' 'DarkGreen' }
    }
    [void]$Fatto.Add(("{0} app riaccese dall'aggiornamento e rispente" -f $riaccese.Count))
    ProssimoPasso
    $v = Voce 'Home'
    if ($FireOs) {
        if ((Sh 'dumpsys accessibility') -match 'FireHomeGuard|Home Fire TV') { Chiudi $v; [void]$Fatto.Add('servizio Home attivo') }
        else {
            $nuova = ServiziConGuard (Sh 'settings get secure enabled_accessibility_services')
            Fai "settings put secure enabled_accessibility_services $nuova" | Out-Null; Fai 'settings put secure accessibility_enabled 1' | Out-Null
            Chiudi $v $(if ($Prova) { 'prova' } else { 'riattivata' }) 'Yellow'; Avviso 'il servizio Home era spento: riattivato'
        }
    } else {
        $Script:GoogleTv = (HomeInstallate) -contains $GoogleHome
        if (HomeNostra) { Chiudi $v; [void]$Fatto.Add('Home = TV Liberata') }
        elseif ($Script:GoogleTv) { Chiudi $v '!!' 'Yellow'; Avviso 'Google TV: il tasto Home non apre TV Liberata (serve la 1.3.2 e il servizio tasti)' }
        else { Fai "cmd package set-home-activity $Pkg/com.gathin.tvhome.MainActivity" | Out-Null; Chiudi $v $(if ($Prova) { 'prova' } else { 'rimessa' }) 'Yellow'; Avviso 'la Home non era TV Liberata: rimessa' }
        $v = Voce 'servizio tasti'
        if ((StatoTasti) -ne 'spento') { Chiudi $v }
        else { Fai "settings put secure enabled_accessibility_services $(ServiziConTasti (Sh 'settings get secure enabled_accessibility_services'))" | Out-Null; Chiudi $v $(if ($Prova) { 'prova' } else { 'riattivato' }) 'Yellow' }
    }
    ProssimoPasso
    $v = Voce 'filtro DNS'
    if ((Sh 'dumpsys connectivity') -match 'type: VPN\[\], state: CONNECTED') { Chiudi $v; [void]$Fatto.Add('filtro DNS attivo') }
    else { Fai "am broadcast -f 0x20 -n $Pkg/com.gathin.tvhome.FilterReceiver -a com.gathin.tvhome.FILTER --ez on true --ez ota true" | Out-Null; Chiudi $v $(if ($Prova) { 'prova' } else { 'riacceso' }) 'Yellow'; Avviso 'il filtro DNS era spento: riacceso' }
    $v = Voce 'screensaver'
    $ss = Sh 'settings get secure screensaver_components'
    if ($ss -match 'aerialviews|ClockDream') { Chiudi $v } else { Chiudi $v "$ss" 'Yellow'; Avviso "screensaver di sistema: $ss" }
    ChiudiCruscotto
    Riepilogo $ScrittaFatto
}

# =================================================================================================================
#  2.0: EXTRA TV (animazioni, telecomando da PC, riavvio)
# =================================================================================================================
function Telecomando {
    Write-Host ''
    Write-Host '  TELECOMANDO DA PC:  frecce = muovi   Invio = OK   Esc = Indietro   H = Home   M = Menu' -ForegroundColor Green
    Write-Host '                      + / - = volume   P = accendi/spegni schermo   Q = esci' -ForegroundColor Green
    $tasti = @{ 'UpArrow' = 'KEYCODE_DPAD_UP'; 'DownArrow' = 'KEYCODE_DPAD_DOWN'; 'LeftArrow' = 'KEYCODE_DPAD_LEFT'
        'RightArrow' = 'KEYCODE_DPAD_RIGHT'; 'Enter' = 'KEYCODE_DPAD_CENTER'; 'Escape' = 'KEYCODE_BACK'; 'H' = 'KEYCODE_HOME'
        'M' = 'KEYCODE_MENU'; 'OemPlus' = 'KEYCODE_VOLUME_UP'; 'Add' = 'KEYCODE_VOLUME_UP'; 'OemMinus' = 'KEYCODE_VOLUME_DOWN'
        'Subtract' = 'KEYCODE_VOLUME_DOWN'; 'P' = 'KEYCODE_POWER' }   # mai KEYCODE_SLEEP
    while ($true) {
        $k = [Console]::ReadKey($true)
        if ($k.Key -eq 'Q') { break }
        $code = $tasti["$($k.Key)"]
        if (-not $code) { continue }
        if ($Prova) { Log "[prova] input keyevent $code"; continue }
        Sh "input keyevent $code" | Out-Null
    }
}
function ExtraTv {
    Write-Host ''
    Write-Host '  +--------------------------------------------+' -ForegroundColor DarkGreen
    Write-Host '  |  [1]  Animazioni: normali                  |' -ForegroundColor Green
    Write-Host '  |  [2]  Animazioni: 0,5x (piu'' veloce)       |' -ForegroundColor Green
    Write-Host '  |  [3]  Animazioni: spente                   |' -ForegroundColor Green
    Write-Host '  |  [4]  Telecomando da PC                    |' -ForegroundColor Green
    Write-Host '  |  [5]  Riavvia la TV                        |' -ForegroundColor Green
    Write-Host '  |  [0]  Indietro                             |' -ForegroundColor Green
    Write-Host '  +--------------------------------------------+' -ForegroundColor DarkGreen
    $s = Chiedi 'Scelta'
    $scala = @{ '1' = '1.0'; '2' = '0.5'; '3' = '0' }
    if ($scala.ContainsKey($s)) {
        foreach ($k in 'window_animation_scale', 'transition_animation_scale', 'animator_duration_scale') { Fai "settings put global $k $($scala[$s])" | Out-Null }
        Ok ("animazioni: {0}" -f @{ '1' = 'normali'; '2' = '0,5x'; '3' = 'spente' }[$s])
    } elseif ($s -eq '4') { Telecomando }
    elseif ($s -eq '5') { if (SiNo 'Riavvio la TV?') { if ($Prova) { Log '[prova] adb reboot' } else { AdbRun @('-s', $Script:Tv, 'reboot') | Out-Null; Ok 'la TV si sta riavviando' } } }
}

# =================================================================================================================
#  2.0: RAPPORTO PER SYNTAX (senza IP, numeri di serie, reti, percorsi)
# =================================================================================================================
function Ripulisci([string]$t, [string]$id) {
    # Indirizzi di casa (10.x, 172.16-31.x, 192.168.x, 169.254.x) e qualsiasi indirizzo con la porta; non le versioni (Fire OS 7.7.1.7).
    $t = $t -replace '\b(?:10|169\.254|172\.(?:1[6-9]|2\d|3[01])|192\.168)(?:\.\d{1,3}){2,3}(?::\d+)?\b', '<ip>'
    $t = $t -replace '\b\d{1,3}(?:\.\d{1,3}){3}:\d+\b', '<ip>'
    if ($id) { $t = $t -replace [regex]::Escape($id), '<serial>' }
    $t = $t -replace '(?i)(ssid|wifi|rete)\s*[:=]\s*\S+', '$1=<rete>'
    $t = $t -replace '(?i)\b([0-9a-f]{2}:){5}[0-9a-f]{2}\b', '<mac>'
    $t = $t -replace '(?i)[A-Z]:\\Users\\[^\\\s]+', '~'
    return $t
}
function Rapporto {
    $id = IdTv
    $r = New-Object System.Collections.ArrayList
    [void]$r.Add("RAPPORTO TV LIBERATA - $(Get-Date -Format 'yyyy-MM-dd HH:mm')")
    [void]$r.Add("Programma: Configura TV Liberata $Versione")
    [void]$r.Add(("TV: {0} {1} - {2}" -f (Sh 'getprop ro.product.manufacturer'), (Sh 'getprop ro.product.model'),
        $(if ($FireOs) { Sh 'getprop ro.build.version.name' } else { "Android $(Sh 'getprop ro.build.version.release')" })))
    [void]$r.Add("TV Liberata: " + ((Sh "dumpsys package $Pkg 2>/dev/null | grep -m1 versionName") -replace '\s+', ' ').Trim())
    $ric = RicordataDa $id
    if ($ric) { [void]$r.Add("Canale: $($ric.canale) - configurata il $($ric.configurata)") }
    [void]$r.Add("Home: $(if ($FireOs) { if ((Sh 'dumpsys accessibility') -match 'FireHomeGuard|Home Fire TV') { 'servizio Home attivo' } else { 'servizio Home SPENTO' } } else { HomePredefinita })")
    [void]$r.Add("Filtro DNS: $(if ((Sh 'dumpsys connectivity') -match 'type: VPN\[\], state: CONNECTED') { 'attivo' } else { 'spento' })")
    [void]$r.Add("Screensaver: $(Sh 'settings get secure screensaver_components')")
    # L'ultima configurazione fatta da questo PC (il registro che contiene le domande).
    $logs = @(Get-ChildItem $Here -Filter 'Configura-TV-Liberata-*.log' | Sort-Object LastWriteTime -Descending | Where-Object { Select-String -Path $_.FullName -Pattern '== Domande' -Quiet } | Select-Object -First 1)
    if ($logs.Count) {
        [void]$r.Add(''); [void]$r.Add('Ultima configurazione (registro):')
        foreach ($l in (Get-Content $logs[0].FullName | Where-Object { $_ -match '!!|ERRORE|=> .*(Failure|Error|refused)|== |piano:' } | Select-Object -Last 40)) { [void]$r.Add("  $l") }
    }
    $testo = Ripulisci (($r -join "`r`n")) $id
    $nome = if ($ric) { $ric.nome -replace '[^A-Za-z0-9_-]', '-' } else { 'tv' }
    $f = Join-Path $Here ("rapporto-{0}-{1}.txt" -f $nome, (Get-Date -Format 'yyyyMMdd-HHmm'))
    $testo | Out-File -Encoding utf8 $f
    if ($Prova) { $app = 'in prova non copiato negli appunti' }
    else { try { Set-Clipboard -Value $testo; $app = 'copiato negli appunti' } catch { $app = 'non copiato negli appunti' } }
    Write-Host ''
    Write-Host $testo -ForegroundColor DarkGreen
    Ok "rapporto salvato in $f ($app): mandalo a Syntax su WhatsApp"
}

# =================================================================================================================
#  2.0: SCRIPT DI RIPRISTINO (funziona anche senza questo programma)
# =================================================================================================================
function ScriptRipristino {
    $id = IdTv
    $dirs = @(BackupDellaTv $id)
    if ($dirs.Count -eq 0) { Esci 'Nessun backup di questa TV: prima va configurata (scelta 1).' }
    $dir = $dirs[0].FullName
    $nome = ((Get-Content "$dir\tv.txt" | Where-Object { $_ -like 'nome=*' }) -replace '^nome=', '') -replace '[^A-Za-z0-9_-]', '-'
    if (-not $nome) { $nome = 'TV' }
    $app = @()
    foreach ($d in $dirs) { foreach ($f in 'pulizia-applicata.txt', 'home-spente.txt') { if (Test-Path "$($d.FullName)\$f") { $app += Get-Content "$($d.FullName)\$f" } } }
    $app = @($app | Where-Object { $_ } | Select-Object -Unique)
    $ip = ($Script:Tv -split ':')[0]
    $b = New-Object System.Collections.ArrayList
    [void]$b.Add('@echo off')
    [void]$b.Add("rem Ripristina $nome come prima di TV Liberata. Creato da Configura TV Liberata $Versione il $(Get-Date -Format 'yyyy-MM-dd').")
    [void]$b.Add('rem Uso: Ripristina-' + $nome + '.bat [indirizzo IP della TV]   (serve platform-tools\adb.exe accanto al programma)')
    [void]$b.Add('setlocal')
    [void]$b.Add('set ADB=%~dp0..\..\platform-tools\adb.exe')
    [void]$b.Add('if not exist "%ADB%" set ADB=adb')
    [void]$b.Add("set TV=$ip")
    [void]$b.Add('if not "%~1"=="" set TV=%~1')
    [void]$b.Add('"%ADB%" connect %TV%:5555')
    [void]$b.Add('set S="%ADB%" -s %TV%:5555 shell')
    foreach ($p in $app) { [void]$b.Add("%S% pm enable $p") }
    $orig = ''
    foreach ($l in Get-Content "$dir\impostazioni-toccate.txt") {
        $k, $val = $l -split '=', 2; $ns, $nm = $k -split ' ', 2
        if ($val -eq 'null' -or -not $val) { [void]$b.Add("%S% settings delete $ns $nm") } else { [void]$b.Add("%S% settings put $ns $nm $val") }
    }
    [void]$b.Add("%S% am broadcast -f 0x20 -n $Pkg/com.gathin.tvhome.FilterReceiver -a com.gathin.tvhome.FILTER --ez on false")
    [void]$b.Add("%S% pm revoke $Pkg android.permission.WRITE_SECURE_SETTINGS")
    [void]$b.Add('%S% input keyevent KEYCODE_HOME')
    [void]$b.Add('echo Fatto. TV Liberata resta installata: si toglie da Impostazioni, Applicazioni.')
    [void]$b.Add('pause')
    $f = Join-Path $dir "Ripristina-$nome.bat"
    $b | Out-File -Encoding ascii $f
    Ok "script di ripristino: $f"
    Nota ("{0} app da riaccendere, impostazioni di prima, filtro e permessi tolti" -f $app.Count)
}

# =================================================================================================================
#  MENU
# =================================================================================================================
if ($Azione -eq 'configura') { Configura }
elseif ($Azione -eq 'annulla') { Annulla }
elseif ($Azione -eq 'controlla') { Controlla }
elseif ($Azione -eq 'rapporto') { Rapporto }
else {
    Write-Host ''
    Write-Host '  +--------------------------------------------+' -ForegroundColor DarkGreen
    Write-Host '  |  [1]  Configura TV Liberata                |' -ForegroundColor Green
    Write-Host '  |  [2]  Controlla dopo un aggiornamento TV   |' -ForegroundColor Green
    Write-Host '  |  [3]  Extra TV (animazioni, telecomando)   |' -ForegroundColor Green
    Write-Host '  |  [4]  Rapporto per Syntax                  |' -ForegroundColor Green
    Write-Host '  |  [5]  Annulla tutto e torna come prima     |' -ForegroundColor Green
    Write-Host '  |  [6]  Salva lo script di ripristino        |' -ForegroundColor Green
    Write-Host '  |  [0]  Esci                                 |' -ForegroundColor Green
    Write-Host '  +--------------------------------------------+' -ForegroundColor DarkGreen
    switch (Chiedi 'Scelta') {
        '1' { Configura }
        '2' { Controlla }
        '3' { ExtraTv }
        '4' { Rapporto }
        '5' { Annulla }
        '6' { ScriptRipristino }
        default { }
    }
}
try { [Console]::CursorVisible = $true } catch { }
if (-not $Azione) { [void](Chiedi 'Premi Invio per chiudere') }
