param(
    [string]$AndroidReference = $(if ($env:MONICA_ANDROID_REF) { $env:MONICA_ANDROID_REF } else { (Join-Path (Split-Path -Parent $PSScriptRoot) '../Monica-main/Monica for Android') }),
    [string]$JavaHome = $(if ($env:JAVA_HOME) { $env:JAVA_HOME } else { 'C:/jdk-17.0.1' }),
    [string]$GradleExecutable = $(if ($env:GRADLE_BIN) { $env:GRADLE_BIN } else { 'gradle' })
)
$ErrorActionPreference='Stop'
$taskRoot=Split-Path $PSScriptRoot -Parent
Set-Location -LiteralPath $taskRoot
$taskClasses=Join-Path $AndroidReference 'app/build/tmp/kotlin-classes/debug'
if (-not (Test-Path -LiteralPath $taskClasses)) {
    throw 'Matching prebuilt Android debug classes are required. This script never builds or writes in the reference.'
}
$env:JAVA_HOME=$JavaHome
$env:GRADLE_USER_HOME=Join-Path $taskRoot '.gradle-home'
$env:ANDROID_USER_HOME=Join-Path $taskRoot '.local/android'
$env:TEMP=Join-Path $taskRoot '.local/tmp'
$env:TMP=$env:TEMP
New-Item -ItemType Directory -Force $env:TEMP | Out-Null
& (Join-Path $JavaHome 'bin/jar.exe') cf .local/phone-reference-classes.jar -C $taskClasses .
if ($LASTEXITCODE) { throw 'Could not prepare compile-only reference ABI' }
& $GradleExecutable -PphoneInterop=true :phone-interop:assembleDebug :app:assembleDebug :app:assembleDebugAndroidTest
if ($LASTEXITCODE) { throw 'Interop build failed' }
