param(
    [string]$SdkRoot = $env:ANDROID_HOME,
    [string]$JavaHome = $env:JAVA_HOME,
    [string]$KeyStore = "$env:LOCALAPPDATA/PalimpsestTools/palimpsest-debug.keystore"
)

$ErrorActionPreference = 'Stop'
$source = $PSScriptRoot
$toolCache = "$env:LOCALAPPDATA/PalimpsestTools"
if (!$SdkRoot) { $SdkRoot = $env:ANDROID_SDK_ROOT }
if (!$SdkRoot) { $SdkRoot = "$toolCache/sdk" }
if (!$JavaHome) {
    $JavaHome = (Get-ChildItem "$toolCache/jdk" -Directory | Select-Object -First 1).FullName
}
$tools = "$SdkRoot/build-tools/37.0.0"
$android = "$SdkRoot/platforms/android-37.0/android.jar"
if (!(Test-Path $tools)) { $tools = "$SdkRoot/build-tools_r37_windows/android-37.0" }
if (!(Test-Path $android)) { $android = "$SdkRoot/platform-37.0_r02/android-37.0/android.jar" }
$env:JAVA_HOME = $JavaHome

function Invoke-Tool($Path, $Arguments) {
    & $Path @Arguments
    if ($LASTEXITCODE -ne 0) { throw "$Path returned exit code $LASTEXITCODE" }
}

$work = "$source/.build"
$classes = "$work/classes"
$dex = "$work/dex"
$dist = "$source/dist"
New-Item -ItemType Directory -Force $classes, $dex, $dist, (Split-Path -Parent $KeyStore) | Out-Null
$javaFiles = @(Get-ChildItem "$source/src" -Recurse -Filter '*.java' | ForEach-Object FullName)
Invoke-Tool "$JavaHome/bin/javac.exe" (@('-encoding', 'UTF-8', '--release', '17', '-classpath', $android,
    '-d', $classes, "$source/tests/SignalCheck.java") + $javaFiles)
Invoke-Tool "$JavaHome/bin/java.exe" @('-ea', '-classpath', $classes, 'studio.palimpsest.instrument.SignalCheck')

$appClasses = @(Get-ChildItem $classes -Recurse -Filter '*.class' |
    Where-Object Name -NotLike 'SignalCheck*' | ForEach-Object FullName)
Invoke-Tool "$tools/d8.bat" (@('--release', '--min-api', '30', '--lib', $android, '--output', $dex) + $appClasses)
Invoke-Tool "$tools/aapt2.exe" @('compile', '--dir', "$source/res", '-o', "$work/resources.zip")
Invoke-Tool "$tools/aapt2.exe" @('link', '-I', $android, '--manifest', "$source/AndroidManifest.xml",
    '--version-code', '1', '--version-name', '1.0', '-o', "$work/unsigned.apk", "$work/resources.zip")
Push-Location $dex
try {
    Invoke-Tool "$JavaHome/bin/jar.exe" @('uf', "$work/unsigned.apk", 'classes.dex')
} finally {
    Pop-Location
}
Invoke-Tool "$tools/zipalign.exe" @('-f', '4', "$work/unsigned.apk", "$work/aligned.apk")
if (!(Test-Path $KeyStore)) {
    Invoke-Tool "$JavaHome/bin/keytool.exe" @('-genkeypair', '-keystore', $KeyStore, '-storepass', 'android',
        '-keypass', 'android', '-alias', 'androiddebugkey', '-keyalg', 'RSA', '-keysize', '2048', '-validity',
        '10000', '-dname', 'CN=Android Debug,O=Android,C=US')
}
Invoke-Tool "$tools/apksigner.bat" @('sign', '--ks', $KeyStore, '--ks-key-alias', 'androiddebugkey',
    '--ks-pass', 'pass:android', '--key-pass', 'pass:android', '--v4-signing-enabled', 'false',
    '--out', "$dist/Palimpsest.apk", "$work/aligned.apk")
Invoke-Tool "$tools/apksigner.bat" @('verify', '--verbose', "$dist/Palimpsest.apk")
Get-Item "$dist/Palimpsest.apk" | Select-Object FullName, Length
