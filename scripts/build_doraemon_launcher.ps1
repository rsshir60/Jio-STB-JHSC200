<#
.SYNOPSIS
    Compiles, packages, aligns, and signs com.jiostb.doraemonlauncher -> app\doraemon-launcher.apk
#>
[CmdletBinding()]
param()

$ErrorActionPreference = "Stop"

$SdkRoot = @($env:ANDROID_HOME, $env:ANDROID_SDK_ROOT, (Join-Path $env:LOCALAPPDATA "Android\Sdk")) |
    Where-Object { $_ -and (Test-Path $_) } |
    Select-Object -First 1
if (-not $SdkRoot) { throw "Android SDK not found. Set ANDROID_HOME / ANDROID_SDK_ROOT or install Android SDK in LocalAppData\Android\Sdk." }

$BuildTools = Get-ChildItem (Join-Path $SdkRoot "build-tools") -Directory -ErrorAction SilentlyContinue |
    Where-Object { (Test-Path (Join-Path $_.FullName "aapt2.exe")) } |
    Sort-Object { if ($_.Name -match "^(\d+(?:\.\d+)*)") { [version]$matches[1] } else { [version]"0.0" } } -Descending |
    Select-Object -First 1 -ExpandProperty FullName
$AndroidJarDir = Get-ChildItem (Join-Path $SdkRoot "platforms") -Directory -ErrorAction SilentlyContinue |
    Where-Object { $_.Name -match "^android-(\d+)" -and (Test-Path (Join-Path $_.FullName "android.jar")) } |
    Sort-Object { [int]([regex]::Match($_.Name, "^android-(\d+)").Groups[1].Value) } -Descending |
    Select-Object -First 1 -ExpandProperty FullName
if (-not $BuildTools) { throw "Android SDK build-tools with aapt2.exe missing under $SdkRoot\build-tools" }
if (-not $AndroidJarDir) { throw "Android platform android.jar missing under $SdkRoot\platforms" }
$AndroidJar = Join-Path $AndroidJarDir "android.jar"

if (-not (Get-Command javac -ErrorAction SilentlyContinue)) { throw "JDK javac not found in PATH." }
if (-not (Get-Command jar -ErrorAction SilentlyContinue)) { throw "JDK jar tool not found in PATH." }
if (-not (Get-Command keytool -ErrorAction SilentlyContinue)) { throw "JDK keytool not found in PATH." }

$Aapt2 = Join-Path $BuildTools "aapt2.exe"
$D8 = Join-Path $BuildTools "d8.bat"
$ZipAlign = Join-Path $BuildTools "zipalign.exe"
$ApkSigner = Join-Path $BuildTools "apksigner.bat"

$ProjectRoot = Split-Path -Parent $PSScriptRoot
$SrcDir = Join-Path $ProjectRoot "launcher-src"
$BuildDir = Join-Path $ProjectRoot "build_doraemon"
$OutApkDir = Join-Path $ProjectRoot "app"
$Keystore = Join-Path $SrcDir "doraemon_release.jks"

if (Test-Path $BuildDir) { Remove-Item $BuildDir -Recurse -Force }
New-Item -ItemType Directory -Path "$BuildDir\compiled_res", "$BuildDir\gen", "$BuildDir\classes", "$BuildDir\dex" -Force | Out-Null
New-Item -ItemType Directory -Path $OutApkDir -Force | Out-Null

# 1. Keystore creation if needed
if (-not (Test-Path $Keystore)) {
    Write-Host "[*] Generating persistent signing keystore..."
    keytool -genkeypair -v -keystore $Keystore -alias doraemon -keyalg RSA -keysize 2048 -validity 10000 `
        -storepass doraemon22 -keypass doraemon22 -dname "CN=JioSTB, OU=AnimeUI, O=Local, L=IN, S=IN, C=IN" | Out-Null
}

# 2. Compile resources with aapt2
Write-Host "[*] Compiling resources..."
& $Aapt2 compile --dir (Join-Path $SrcDir "res") -o (Join-Path $BuildDir "res.zip")
if ($LASTEXITCODE -ne 0) { throw "aapt2 compile failed" }

# 3. Link base APK and emit R.java
$BaseApk = Join-Path $BuildDir "base.apk"
& $Aapt2 link (Join-Path $BuildDir "res.zip") `
    -I $AndroidJar `
    --manifest (Join-Path $SrcDir "AndroidManifest.xml") `
    --java (Join-Path $BuildDir "gen") `
    --min-sdk-version 26 `
    --target-sdk-version 35 `
    -o $BaseApk
if ($LASTEXITCODE -ne 0) { throw "aapt2 link failed" }

# 4. Compile Java sources
Write-Host "[*] Compiling Java sources..."
$JavaFiles = @(
    Get-ChildItem -Path (Join-Path $BuildDir "gen") -Recurse -Filter "*.java" | Select-Object -ExpandProperty FullName
    Get-ChildItem -Path (Join-Path $SrcDir "src") -Recurse -Filter "*.java" | Select-Object -ExpandProperty FullName
)
& javac --release 11 -classpath $AndroidJar -d (Join-Path $BuildDir "classes") @JavaFiles
if ($LASTEXITCODE -ne 0) { throw "javac failed" }

# 5. Convert class files to DEX
Write-Host "[*] Dexing with d8..."
$ClassesJar = Join-Path $BuildDir "classes.jar"
& jar cf $ClassesJar -C (Join-Path $BuildDir "classes") .
if ($LASTEXITCODE -ne 0) { throw "jar failed" }
& $D8 --min-api 26 --lib $AndroidJar --output (Join-Path $BuildDir "dex") $ClassesJar
if ($LASTEXITCODE -ne 0) { throw "d8 failed" }

# 6. Inject classes.dex into APK
Write-Host "[*] Packaging DEX into APK..."
$ClassesDex = Join-Path $BuildDir "dex\classes.dex"
Add-Type -AssemblyName System.IO.Compression
Add-Type -AssemblyName System.IO.Compression.FileSystem
$zip = [System.IO.Compression.ZipFile]::Open($BaseApk, [System.IO.Compression.ZipArchiveMode]::Update)
$existing = $zip.GetEntry("classes.dex")
if ($existing) { $existing.Delete() }
[System.IO.Compression.ZipFileExtensions]::CreateEntryFromFile($zip, $ClassesDex, "classes.dex", [System.IO.Compression.CompressionLevel]::Optimal) | Out-Null
$zip.Dispose()

# 7. Zipalign and Sign
$AlignedApk = Join-Path $BuildDir "aligned.apk"
$FinalApk = Join-Path $OutApkDir "doraemon-launcher.apk"
& $ZipAlign -f -p 4 $BaseApk $AlignedApk
if ($LASTEXITCODE -ne 0) { throw "zipalign failed" }

& $ApkSigner sign --ks $Keystore --ks-key-alias doraemon --ks-pass pass:doraemon22 --key-pass pass:doraemon22 --out $FinalApk $AlignedApk
if ($LASTEXITCODE -ne 0) { throw "apksigner failed" }

& $ApkSigner verify --verbose $FinalApk
if ($LASTEXITCODE -ne 0) { throw "apksigner verify failed" }

Write-Host "[+] Built signed APK: $FinalApk ($((Get-Item $FinalApk).Length) bytes)"
