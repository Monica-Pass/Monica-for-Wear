param([string[]]$Targets = @('aarch64-linux-android','x86_64-linux-android'))
$ErrorActionPreference = 'Stop'
$wearRoot = Split-Path $PSScriptRoot -Parent
$env:CARGO_HOME = Join-Path $wearRoot 'native/.cargo-home'
$env:CARGO_TARGET_DIR = Join-Path $wearRoot 'native/target'
$env:TEMP = Join-Path $wearRoot '.local/tmp'
$env:TMP = $env:TEMP
New-Item -ItemType Directory -Force $env:TEMP | Out-Null
$ndkRoot = 'D:/AndroidSDK/ndk/28.2.13676358/toolchains/llvm/prebuilt/windows-x86_64/bin'
foreach ($wearTarget in $Targets) {
    $wearAbi = if ($wearTarget -eq 'aarch64-linux-android') { 'arm64-v8a' } else { 'x86_64' }
    $wearCompiler = if ($wearAbi -eq 'arm64-v8a') { 'aarch64-linux-android30-clang.cmd' } else { 'x86_64-linux-android30-clang.cmd' }
    $wearEnvName = 'CARGO_TARGET_' + $wearTarget.Replace('-','_').ToUpper() + '_LINKER'
    [Environment]::SetEnvironmentVariable($wearEnvName,(Join-Path $ndkRoot $wearCompiler),'Process')
    & cargo build --manifest-path (Join-Path $wearRoot 'native/bridge/Cargo.toml') --target $wearTarget --release
    if ($LASTEXITCODE -ne 0) { throw "Native build failed for $wearTarget" }
    $wearOutput = Join-Path $wearRoot "app/src/main/jniLibs/$wearAbi"
    New-Item -ItemType Directory -Force $wearOutput | Out-Null
    Copy-Item -LiteralPath (Join-Path $env:CARGO_TARGET_DIR "$wearTarget/release/libmonica_wear_sync.so") -Destination $wearOutput
}
