param(
    [string]$Sdk,
    [string]$BuildTools,
    [string]$Platform
)

$ErrorActionPreference = "Stop"

$Root = Resolve-Path (Join-Path $PSScriptRoot "..")
$App = Join-Path $Root "app\src\main"
$Build = Join-Path $Root "build"

function Get-AndroidSdk {
    if ($Sdk) {
        return $Sdk
    }

    if ($env:ANDROID_HOME) {
        return $env:ANDROID_HOME
    }

    if ($env:ANDROID_SDK_ROOT) {
        return $env:ANDROID_SDK_ROOT
    }

    if ($env:LOCALAPPDATA) {
        $defaultSdk = Join-Path $env:LOCALAPPDATA "Android\Sdk"
        if (Test-Path -LiteralPath $defaultSdk) {
            return $defaultSdk
        }
    }

    throw "Android SDK not found. Pass -Sdk or set ANDROID_HOME / ANDROID_SDK_ROOT."
}

function Get-VersionFromName {
    param([string]$Name)
    $match = [regex]::Match($Name, "\d+(\.\d+)*")
    if (-not $match.Success) {
        return [version]"0.0"
    }
    $value = $match.Value
    if ($value -notmatch "\.") {
        $value = "$value.0"
    }
    return [version]$value
}

function Get-LatestDirectoryName {
    param(
        [string]$Path,
        [string]$ErrorMessage
    )

    $item = Get-ChildItem -LiteralPath $Path -Directory -ErrorAction SilentlyContinue |
        Sort-Object @{ Expression = { Get-VersionFromName $_.Name }; Descending = $true }, Name -Descending |
        Select-Object -First 1

    if (-not $item) {
        throw $ErrorMessage
    }

    return $item.Name
}

$Sdk = Get-AndroidSdk
if (-not $BuildTools) {
    $BuildTools = Get-LatestDirectoryName `
        -Path (Join-Path $Sdk "build-tools") `
        -ErrorMessage "No Android build-tools found under SDK. Install build-tools with sdkmanager."
}

if (-not $Platform) {
    $Platform = Get-LatestDirectoryName `
        -Path (Join-Path $Sdk "platforms") `
        -ErrorMessage "No Android platforms found under SDK. Install a platform with sdkmanager."
}

$Bt = Join-Path $Sdk "build-tools\$BuildTools"
$AndroidJar = Join-Path $Sdk "platforms\$Platform\android.jar"
$Aapt2 = Join-Path $Bt "aapt2.exe"
$D8 = Join-Path $Bt "d8.bat"
$Zipalign = Join-Path $Bt "zipalign.exe"
$Apksigner = Join-Path $Bt "apksigner.bat"
$Keystore = Join-Path $Root "debug.keystore"

function Assert-LastExit {
    param([string]$Step)
    if ($LASTEXITCODE -ne 0) {
        throw "$Step failed with exit code $LASTEXITCODE"
    }
}

foreach ($tool in @($AndroidJar, $Aapt2, $D8, $Zipalign, $Apksigner)) {
    if (-not (Test-Path -LiteralPath $tool)) {
        throw "Missing required Android build tool: $tool"
    }
}

Remove-Item -LiteralPath $Build -Recurse -Force -ErrorAction SilentlyContinue
New-Item -ItemType Directory -Force -Path `
    (Join-Path $Build "compiled"), `
    (Join-Path $Build "gen"), `
    (Join-Path $Build "classes"), `
    (Join-Path $Build "dex") | Out-Null

& $Aapt2 compile --dir (Join-Path $App "res") -o (Join-Path $Build "compiled\resources.zip")
Assert-LastExit "aapt2 compile"
& $Aapt2 link `
    -o (Join-Path $Build "gesture-rescue-unsigned.apk") `
    -I $AndroidJar `
    --manifest (Join-Path $App "AndroidManifest.xml") `
    -R (Join-Path $Build "compiled\resources.zip") `
    --java (Join-Path $Build "gen") `
    --min-sdk-version 26 `
    --target-sdk-version 37 `
    --auto-add-overlay
Assert-LastExit "aapt2 link"

$JavaFiles = @()
$JavaFiles += Get-ChildItem -Path (Join-Path $App "java") -Recurse -Filter *.java | ForEach-Object FullName
$JavaFiles += Get-ChildItem -Path (Join-Path $Build "gen") -Recurse -Filter *.java | ForEach-Object FullName

& javac -encoding UTF-8 -source 1.8 -target 1.8 -classpath $AndroidJar -d (Join-Path $Build "classes") $JavaFiles
Assert-LastExit "javac"

Push-Location (Join-Path $Build "classes")
try {
    & jar cf (Join-Path $Build "classes.jar") .
    Assert-LastExit "jar classes"
} finally {
    Pop-Location
}

& $D8 --min-api 26 --output (Join-Path $Build "dex") (Join-Path $Build "classes.jar")
Assert-LastExit "d8"

Push-Location (Join-Path $Build "dex")
try {
    & jar uf (Join-Path $Build "gesture-rescue-unsigned.apk") classes.dex
    Assert-LastExit "jar apk"
} finally {
    Pop-Location
}

& $Zipalign -f 4 `
    (Join-Path $Build "gesture-rescue-unsigned.apk") `
    (Join-Path $Build "gesture-rescue-aligned.apk")
Assert-LastExit "zipalign"

if (-not (Test-Path -LiteralPath $Keystore)) {
    & keytool -genkeypair `
        -keystore $Keystore `
        -storepass android `
        -keypass android `
        -alias androiddebugkey `
        -keyalg RSA `
        -keysize 2048 `
        -validity 10000 `
        -dname "CN=Android Debug,O=Android,C=US"
    Assert-LastExit "keytool"
}

& $Apksigner sign `
    --ks $Keystore `
    --ks-pass pass:android `
    --key-pass pass:android `
    --out (Join-Path $Build "gesture-rescue.apk") `
    (Join-Path $Build "gesture-rescue-aligned.apk")
Assert-LastExit "apksigner sign"

& $Apksigner verify --verbose (Join-Path $Build "gesture-rescue.apk")
Assert-LastExit "apksigner verify"
Write-Host "Built $Build\gesture-rescue.apk"
