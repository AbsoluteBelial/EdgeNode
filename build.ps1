param(
    [switch]$TestOnly,
    [switch]$Install,
    [switch]$Launch,
    [switch]$RequireExistingKeystore,
    [string]$JdkHome = '',
    [string]$SdkHome = '',
    [string]$BuildToolsVer = '36.0.0',
    [string]$PlatformApi = 'android-36'
)

$ErrorActionPreference = 'Stop'

$ROOT = Split-Path -Parent $MyInvocation.MyCommand.Path
$localCfg = Join-Path $ROOT 'build.local.ps1'
if (Test-Path $localCfg) { . $localCfg }

if (-not $JdkHome) {
    if ($env:JAVA_HOME) { $JdkHome = $env:JAVA_HOME }
    elseif (Get-Command javac -ErrorAction SilentlyContinue) {
        $JdkHome = Split-Path -Parent (Split-Path -Parent (Get-Command javac).Source)
    }
}
if (-not $SdkHome) {
    if ($env:ANDROID_HOME) { $SdkHome = $env:ANDROID_HOME }
    elseif ($env:ANDROID_SDK_ROOT) { $SdkHome = $env:ANDROID_SDK_ROOT }
    elseif (Test-Path "$env:LOCALAPPDATA\Android\Sdk") { $SdkHome = "$env:LOCALAPPDATA\Android\Sdk" }
}
if (-not $JdkHome -or -not (Test-Path (Join-Path $JdkHome 'bin\javac.exe'))) {
    throw 'JDK 17+ not found. Set $env:JAVA_HOME or pass -JdkHome <path>.'
}

$JDK = Join-Path $JdkHome 'bin'
$JAVAC = Join-Path $JDK 'javac.exe'
$JAVA = Join-Path $JDK 'java.exe'
$KEYTOOL = Join-Path $JDK 'keytool.exe'

$env:JAVA_HOME = $JdkHome
$env:PATH = "$JDK;$env:PATH"

$BUILD = Join-Path $ROOT 'build'
$TEST_CLASSES = Join-Path $BUILD 'test-classes'
$GEN_DIR = Join-Path $BUILD 'gen'
$OBJ_DIR = Join-Path $BUILD 'obj'
$DEX_DIR = Join-Path $BUILD 'dex'
$RES_FLAT = Join-Path $BUILD 'res-flat'
$KEYSTORE = if ($KeystorePath) { $KeystorePath } else { Join-Path $BUILD 'edgenode-debug.keystore' }
$KS_ALIAS = if ($KeystoreAlias) { $KeystoreAlias } else { 'edgenode' }
$KS_PASS  = if ($KeystorePass) { $KeystorePass } elseif ($env:EDGENODE_KS_PASS) { $env:EDGENODE_KS_PASS } else { 'edgenode-dev-key' }
$APK_UNALIGNED = Join-Path $BUILD 'app-unaligned.apk'
$APK_ALIGNED = Join-Path $BUILD 'app-aligned.apk'
$APK_SIGNED = Join-Path $BUILD 'edgenode-console.apk'

New-Item -ItemType Directory -Force $BUILD, $TEST_CLASSES, $GEN_DIR, $OBJ_DIR, $DEX_DIR, $RES_FLAT | Out-Null

Write-Host '[1/5] Running JDK 17 Unit Tests...'
$modelAndData = @(
    Get-ChildItem (Join-Path $ROOT 'src\com\op12\workstation\util') -Filter '*.java' | ForEach-Object { $_.FullName }
    Get-ChildItem (Join-Path $ROOT 'src\com\op12\workstation\model') -Filter '*.java' | ForEach-Object { $_.FullName }
    Get-ChildItem (Join-Path $ROOT 'src\com\op12\workstation\domain') -Filter '*.java' | ForEach-Object { $_.FullName }
    (Join-Path $ROOT 'src\com\op12\workstation\data\TelemetryParser.java')
    (Join-Path $ROOT 'src\com\op12\workstation\data\AlertEvaluator.java')
    (Join-Path $ROOT 'src\com\op12\workstation\data\RuntimeLocator.java')
)
$testFiles = Get-ChildItem (Join-Path $ROOT 'test') -Recurse -Filter '*.java' | ForEach-Object { $_.FullName }
& $JAVAC -encoding UTF-8 -Xlint:all -Werror -d $TEST_CLASSES @($modelAndData + $testFiles)
if ($LASTEXITCODE -ne 0) { throw "Unit test compilation failed ($LASTEXITCODE)" }
& $JAVA -cp $TEST_CLASSES com.op12.workstation.TestRunner
if ($LASTEXITCODE -ne 0) { throw "Unit tests failed ($LASTEXITCODE)" }

if ($TestOnly) {
    Write-Host '[OK] Unit tests passed.'
    exit 0
}

if (-not $SdkHome -or -not (Test-Path $SdkHome)) {
    throw 'Android SDK not found. Set $env:ANDROID_HOME or pass -SdkHome <path>.'
}
$BT = Join-Path $SdkHome "build-tools\$BuildToolsVer"
$AAPT2 = Join-Path $BT 'aapt2.exe'
$D8 = Join-Path $BT 'd8.bat'
$ZIPALIGN = Join-Path $BT 'zipalign.exe'
$APKSIGNER = Join-Path $BT 'apksigner.bat'
$ANDROID_JAR = Join-Path $SdkHome "platforms\$PlatformApi\android.jar"
$ADB = Join-Path $SdkHome 'platform-tools\adb.exe'

Write-Host '[2/5] Compiling Android resources (aapt2)...'
Remove-Item -Force -Recurse -ErrorAction SilentlyContinue $RES_FLAT, $GEN_DIR, $OBJ_DIR, $DEX_DIR
New-Item -ItemType Directory -Force $RES_FLAT, $GEN_DIR, $OBJ_DIR, $DEX_DIR | Out-Null

$resFiles = Get-ChildItem (Join-Path $ROOT 'res') -Recurse -File
foreach ($rf in $resFiles) {
    & $AAPT2 compile $rf.FullName -o $RES_FLAT
    if ($LASTEXITCODE -ne 0) { throw "aapt2 compile failed on $($rf.FullName)" }
}
$flatFiles = Get-ChildItem $RES_FLAT -Filter '*.flat' | ForEach-Object { $_.FullName }
& $AAPT2 link -o $APK_UNALIGNED --manifest (Join-Path $ROOT 'AndroidManifest.xml') -I $ANDROID_JAR --java $GEN_DIR --min-sdk-version 31 --target-sdk-version 36 @flatFiles
if ($LASTEXITCODE -ne 0) { throw "aapt2 link failed ($LASTEXITCODE)" }

Write-Host '[3/5] Compiling Java 17 sources -> DEX (d8)...'
$srcFiles = Get-ChildItem (Join-Path $ROOT 'src') -Recurse -Filter '*.java' | ForEach-Object { $_.FullName }
$genFiles = Get-ChildItem $GEN_DIR -Recurse -Filter '*.java' | ForEach-Object { $_.FullName }
& $JAVAC -encoding UTF-8 -source 17 -target 17 -Xlint:all -Werror -classpath $ANDROID_JAR -d $OBJ_DIR @($srcFiles + $genFiles)
if ($LASTEXITCODE -ne 0) { throw "Android javac failed ($LASTEXITCODE)" }

$JAR_TOOL = Join-Path $JDK 'jar.exe'
$CLASSES_JAR = Join-Path $BUILD 'classes.jar'
& $JAR_TOOL cf $CLASSES_JAR -C $OBJ_DIR .
if ($LASTEXITCODE -ne 0) { throw "jar packaging failed ($LASTEXITCODE)" }
& $D8 --min-api 31 --lib $ANDROID_JAR --output $DEX_DIR $CLASSES_JAR
if ($LASTEXITCODE -ne 0) { throw "d8 failed ($LASTEXITCODE)" }

Write-Host '[4/5] Packaging, aligning, and signing APK...'
Add-Type -AssemblyName System.IO.Compression
Add-Type -AssemblyName System.IO.Compression.FileSystem
$zip = [System.IO.Compression.ZipFile]::Open($APK_UNALIGNED, [System.IO.Compression.ZipArchiveMode]::Update)
try {
    $existing = $zip.GetEntry('classes.dex')
    if ($existing) { $existing.Delete() }
    [System.IO.Compression.ZipFileExtensions]::CreateEntryFromFile($zip, (Join-Path $DEX_DIR 'classes.dex'), 'classes.dex', [System.IO.Compression.CompressionLevel]::Optimal) | Out-Null

    $ASSETS_DIR = Join-Path $ROOT 'assets'
    if (Test-Path $ASSETS_DIR) {
        $assetFiles = Get-ChildItem -Recurse $ASSETS_DIR -File
        foreach ($af in $assetFiles) {
            $rel = $af.FullName.Substring($ASSETS_DIR.Length + 1).Replace('\', '/')
            $entryName = "assets/$rel"
            $old = $zip.GetEntry($entryName)
            if ($old) { $old.Delete() }
            [System.IO.Compression.ZipFileExtensions]::CreateEntryFromFile($zip, $af.FullName, $entryName, [System.IO.Compression.CompressionLevel]::Optimal) | Out-Null
        }
    }
} finally {
    $zip.Dispose()
}

& $ZIPALIGN -f -p 4 $APK_UNALIGNED $APK_ALIGNED
if ($LASTEXITCODE -ne 0) { throw "zipalign failed ($LASTEXITCODE)" }

if (-not (Test-Path $KEYSTORE)) {
    if ($RequireExistingKeystore) {
        throw "Required existing signing keystore missing: $KEYSTORE (refusing to generate replacement key)"
    }
    & $KEYTOOL -genkeypair -v -keystore $KEYSTORE -storepass $KS_PASS -keypass $KS_PASS -alias $KS_ALIAS -keyalg RSA -keysize 2048 -validity 10000 -dname "CN=EdgeNode,O=OpenSource,C=US" | Out-Null
    if ($LASTEXITCODE -ne 0) { throw "keytool failed ($LASTEXITCODE)" }
}

& cmd.exe /c "`"$APKSIGNER`" sign --ks `"$KEYSTORE`" --ks-key-alias $KS_ALIAS --ks-pass pass:$KS_PASS --key-pass pass:$KS_PASS --out `"$APK_SIGNED`" `"$APK_ALIGNED`""
if ($LASTEXITCODE -ne 0) { throw "apksigner failed ($LASTEXITCODE)" }
& cmd.exe /c "`"$APKSIGNER`" verify `"$APK_SIGNED`""
if ($LASTEXITCODE -ne 0) { throw "apksigner verify failed ($LASTEXITCODE)" }

$apkSizeKb = [math]::Round((Get-Item $APK_SIGNED).Length / 1KB, 1)
Write-Host "[5/5] Built signed APK: $APK_SIGNED ($apkSizeKb KB)"

if ($Install) {
    Write-Host '[ADB] Installing APK (--user 0 for dual-space compatibility)...'
    & $ADB install -r --user 0 $APK_SIGNED
    if ($LASTEXITCODE -ne 0) { throw "adb install failed ($LASTEXITCODE)" }
}
if ($Launch) {
    Write-Host '[ADB] Launching com.op12.workstation/.MainActivity...'
    & $ADB shell am start -n com.op12.workstation/.MainActivity
    if ($LASTEXITCODE -ne 0) { throw "adb am start failed ($LASTEXITCODE)" }
}
