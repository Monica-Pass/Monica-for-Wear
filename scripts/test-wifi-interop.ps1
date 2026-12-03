param(
    [string]$Adb = 'D:/AndroidSDK/platform-tools/adb.exe',
    [string]$Phone = 'emulator-5554',
    [string]$Watch = 'emulator-5560',
    [ValidateSet('WatchConnects','PhoneConnects')][string]$ConnectionRole = 'WatchConnects',
    [ValidatePattern('^[a-z0-9-]+$')][string]$EvidenceName = 'wifi-interop'
)
$ErrorActionPreference = 'Stop'
$taskRoot = Split-Path $PSScriptRoot -Parent
Set-Location -LiteralPath $taskRoot
$evidence = Join-Path $taskRoot ".local/$EvidenceName"
New-Item -ItemType Directory -Force -Path $evidence | Out-Null
function Read-TestFile($serial,$package,$name) {
    $taskText = & $Adb -s $serial shell run-as $package cat "cache/wear-wifi-interop/$name" 2>$null
    if ($LASTEXITCODE -eq 0) { return ($taskText -join "`n").Trim() }
    return ''
}
foreach ($taskDevice in @(@($Phone,'takagi.ru.monica'),@($Watch,'ru.monica.wear'))) {
    # Only this harness's named cache directory; no app data reset.
    & $Adb -s $taskDevice[0] shell run-as $taskDevice[1] rm -rf cache/wear-wifi-interop
}
& $Adb -s $Phone install -r phone-interop/build/outputs/apk/debug/phone-interop-debug.apk
if ($LASTEXITCODE) { throw 'Phone test harness install failed' }
& $Adb -s $Watch install -r app/build/outputs/apk/debug/app-debug.apk
if ($LASTEXITCODE) { throw 'Wear app install failed' }
& $Adb -s $Watch install -r app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk
if ($LASTEXITCODE) { throw 'Wear test harness install failed' }
$taskPhoneId=if($ConnectionRole -eq 'WatchConnects') {'z-phone-wifi'} else {'a-phone-wifi'}
$taskWatchId=if($ConnectionRole -eq 'WatchConnects') {'a-wear-wifi'} else {'z-wear-wifi'}
$phoneProcess = Start-Process -FilePath $Adb -ArgumentList "-s $Phone shell am instrument -w -r -e phoneDeviceId $taskPhoneId -e preparationDelayMs 2500 -e class ru.monica.wear.phoneinterop.PhoneWifiInteropTest ru.monica.wear.phoneinterop/androidx.test.runner.AndroidJUnitRunner" -WindowStyle Hidden -PassThru -RedirectStandardOutput "$evidence/phone.txt" -RedirectStandardError "$evidence/phone-error.txt"
$watchProcess = $null
$deadline = [DateTime]::UtcNow.AddMinutes(12)
$lastCommand = ''
try {
    while ((Read-TestFile $Phone 'takagi.ru.monica' 'status') -ne 'ready') {
        if ($phoneProcess.HasExited -or [DateTime]::UtcNow -gt $deadline) { throw 'Android harness did not become ready; see phone.txt' }
        Start-Sleep -Milliseconds 500
    }
    $watchProcess = Start-Process -FilePath $Adb -ArgumentList "-s $Watch shell am instrument -w -r -e watchDeviceId $taskWatchId -e crossDeviceWifi true -e class ru.monica.wear.CrossDeviceWifiTest ru.monica.wear.test/androidx.test.runner.AndroidJUnitRunner" -WindowStyle Hidden -PassThru -RedirectStandardOutput "$evidence/watch.txt" -RedirectStandardError "$evidence/watch-error.txt"
    while (-not $watchProcess.HasExited) {
        if ([DateTime]::UtcNow -gt $deadline) { throw 'Two-device test timed out' }
        if ($phoneProcess.HasExited -and (Get-Content "$evidence/phone.txt" -Raw) -notmatch 'OK \(1 test\)') {
            throw 'Android harness failed during transfer; see phone.txt'
        }
        $taskCommand = Read-TestFile $Watch 'ru.monica.wear' 'command'
        if ($taskCommand -and $taskCommand -ne $lastCommand) {
            if ($taskCommand -notmatch '^[A-Za-z0-9:,._/-]+$') { throw 'Unexpected control command' }
            if ($taskCommand -eq 'network-off' -or $taskCommand -eq 'network-on') {
                $taskWifiAction=if($taskCommand -eq 'network-off') {'disable'} else {'enable'}
                & $Adb -s $Watch shell svc wifi $taskWifiAction
                if ($taskWifiAction -eq 'enable') {
                    $taskWifiDeadline=[DateTime]::UtcNow.AddSeconds(15)
                    do {
                        Start-Sleep -Milliseconds 500
                        $taskWifiStatus=& $Adb -s $Watch shell cmd wifi status
                    } until (($taskWifiStatus -join "`n") -match 'Wifi is connected' -or [DateTime]::UtcNow -gt $taskWifiDeadline)
                    if (($taskWifiStatus -join "`n") -notmatch 'Wifi is connected') { throw 'Wear WiFi did not reconnect' }
                }
                & $Adb -s $Watch shell "run-as ru.monica.wear sh -c 'echo $taskCommand > cache/wear-wifi-interop/network-ready'"
            }
            # Pairing invitation / scenario command only. No payload or forwarding tunnel.
            & $Adb -s $Phone shell "run-as takagi.ru.monica sh -c 'echo $taskCommand > cache/wear-wifi-interop/command'"
            $lastCommand=$taskCommand
            $taskSafeLabel=if($taskCommand.StartsWith('monica-lan:')) {'pair-invitation'} else {$taskCommand}
            Write-Output "Scenario: $taskSafeLabel"
        }
        Start-Sleep -Milliseconds 200
    }
    $taskWatchOutput=Get-Content "$evidence/watch.txt" -Raw
    if ($taskWatchOutput -notmatch 'OK \(1 test\)') { throw 'Wear interop failed; see watch.txt and phases' }
    $phoneProcess.WaitForExit(15000) | Out-Null
    if ((Get-Content "$evidence/phone.txt" -Raw) -notmatch 'OK \(1 test\)') { throw 'Android interop failed; see phone.txt' }
    Write-Output 'PASS: Android and Wear production controllers across direct emulator WiFi'
} finally {
    if ($lastCommand -eq 'network-off') { & $Adb -s $Watch shell svc wifi enable }
    foreach ($taskSpec in @(@($Phone,'takagi.ru.monica','phone'),@($Watch,'ru.monica.wear','watch'))) {
        foreach ($taskFile in @('phases','checks','result')) {
            $taskContent=Read-TestFile $taskSpec[0] $taskSpec[1] $taskFile
            if ($taskContent) { [IO.File]::WriteAllText("$evidence/$($taskSpec[2])-$taskFile.txt",$taskContent) }
        }
    }
    if (-not $phoneProcess.HasExited) {
        & $Adb -s $Phone shell "run-as takagi.ru.monica sh -c 'echo stop > cache/wear-wifi-interop/command'"
        $phoneProcess.WaitForExit(15000) | Out-Null
    }
    if ($watchProcess -and -not $watchProcess.HasExited) {
        & $Adb -s $Watch shell am force-stop ru.monica.wear
        $watchProcess.WaitForExit(5000) | Out-Null
    }
    foreach ($taskSpec in @(@($Phone,'takagi.ru.monica'),@($Watch,'ru.monica.wear'))) {
        & $Adb -s $taskSpec[0] shell run-as $taskSpec[1] rm -f cache/wear-wifi-interop/command cache/wear-wifi-interop/network-ready
    }
}
