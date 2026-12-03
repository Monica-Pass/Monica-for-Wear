param([string]$Device='', [string]$GradleExecutable='')
$ErrorActionPreference='Stop'
$wearRoot=Split-Path $PSScriptRoot -Parent
Set-Location -LiteralPath $wearRoot
$env:GRADLE_USER_HOME=Join-Path $wearRoot '.gradle-home'
$env:ANDROID_USER_HOME=Join-Path $wearRoot '.local/android'
$env:ANDROID_EMULATOR_HOME=$env:ANDROID_USER_HOME
$env:ANDROID_AVD_HOME=Join-Path $wearRoot '.local/avd'
$env:CARGO_HOME=Join-Path $wearRoot 'native/.cargo-home'
$env:CARGO_TARGET_DIR=Join-Path $wearRoot 'native/target'
$env:TEMP=Join-Path $wearRoot '.local/tmp'
$env:TMP=$env:TEMP
New-Item -ItemType Directory -Force $env:TEMP | Out-Null
& cargo test --manifest-path native/transport/Cargo.toml -- --test-threads=1
if($LASTEXITCODE -ne 0) { throw 'Native tests failed' }
$wearGradle=if($GradleExecutable) { $GradleExecutable } else { Join-Path $wearRoot 'gradlew.bat' }
& $wearGradle :app:testDebugUnitTest :app:lintDebug :app:assembleDebug :app:assembleRelease :app:assembleDebugAndroidTest --console=plain
if($LASTEXITCODE -ne 0) { throw 'Android checks failed' }
if($Device) {
    $sdkLine=Get-Content -LiteralPath 'local.properties' | Where-Object { $_.StartsWith('sdk.dir=') } | Select-Object -First 1
    $sdkPath=$sdkLine.Substring(8).Replace('\\','\').Replace('\:',':')
    $adb=Join-Path $sdkPath 'platform-tools/adb.exe'
    & $adb -s $Device install -r app/build/outputs/apk/debug/app-debug.apk
    if($LASTEXITCODE -ne 0) { throw 'App install failed' }
    & $adb -s $Device install -r app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk
    if($LASTEXITCODE -ne 0) { throw 'Test install failed' }
    $wearResult=& $adb -s $Device shell am instrument -w ru.monica.wear.test/androidx.test.runner.AndroidJUnitRunner
    $wearResult
    if(($wearResult -join "`n") -notmatch 'OK \(\d+ tests\)') { throw 'Device tests failed' }
}
