param([switch]$Release,[switch]$Offline,[switch]$SkipChecks)
$ErrorActionPreference = 'Stop'
Push-Location -LiteralPath $PSScriptRoot
$existingKey = $env:QINGBO_KEYSTORE
$existingPass = $env:QINGBO_PASSWORD
try {
    $sdk = $env:ANDROID_HOME
    if (-not $sdk) { $sdk = $env:ANDROID_SDK_ROOT }
    if (-not $sdk) { $sdk = Join-Path $env:LOCALAPPDATA 'Android\Sdk' }
    if (-not (Test-Path -LiteralPath (Join-Path $sdk 'platforms\android-35\android.jar'))) { throw 'Android SDK platform 35 is required.' }
    if (-not (Test-Path -LiteralPath 'local.properties')) {
        $path = $sdk.Replace('\','/').Replace(':','\:')
        [IO.File]::WriteAllText((Join-Path $PSScriptRoot 'local.properties'), "sdk.dir=$path", [Text.UTF8Encoding]::new($false))
    }
    $variant = 'Debug'
    if ($Release) {
        . (Join-Path $PSScriptRoot 'tools\Signing.ps1')
        Initialize-QingBoSigning
        $variant = 'Release'
    }
    $tasks = @()
    if (-not $SkipChecks) {
        $tasks += @(':phone:testDebugUnitTest', ':watch:testWearDebugUnitTest', ':watch:testClassicDebugUnitTest', ':phone:lintDebug', ':watch:lintWearDebug', ':watch:lintClassicDebug')
    }
    $tasks += @(":phone:assemble$variant", ":watch:assembleWear$variant", ":watch:assembleClassic$variant", '--console=plain')
    if ($Offline) { $tasks += '--offline' }
    & (Join-Path $PSScriptRoot 'gradlew.bat') @tasks
    if ($LASTEXITCODE -ne 0) { throw 'Gradle build or tests failed.' }
    $kind = $variant.ToLowerInvariant()
    $dest = if ($Release) { 'APK' } else { 'APK\debug' }
    New-Item -ItemType Directory -Path $dest -Force | Out-Null
    $items = @(
        @{File="phone\build\outputs\apk\$kind\phone-$kind.apk"; Name='手机端'},
        @{File="watch\build\outputs\apk\wear\$kind\watch-wear-$kind.apk"; Name='手表端-WearOS'},
        @{File="watch\build\outputs\apk\classic\$kind\watch-classic-$kind.apk"; Name='手表端-全安卓'}
    )
    $signer = Join-Path $sdk 'build-tools\34.0.0\apksigner.bat'
    $certificate = ''
    $records = @()
    foreach ($item in $items) {
        $manifest = Join-Path (Split-Path $item.File) 'output-metadata.json'
        $version = (Get-Content -Raw -LiteralPath $manifest | ConvertFrom-Json).elements[0].versionName
        $tag = if ($Release) { '' } else { '-debug' }
        $fileName = '轻拨-' + $item.Name + '-v' + $version + $tag + '.apk'
        $verify = & $signer verify --verbose --print-certs $item.File
        if ($LASTEXITCODE -ne 0) { throw "Signature verification failed on $fileName" }
        $digest = [regex]::Match(($verify -join [Environment]::NewLine),'certificate SHA-256 digest:\s*([0-9a-fA-F]{64})').Groups[1].Value
        if (-not $digest -or ($certificate -and ($certificate -ne $digest))) { throw "Unexpected or mismatched certificate on $fileName" }
        $certificate = $digest
        $file = Join-Path $dest $fileName
        Copy-Item -LiteralPath $item.File -Destination $file -Force
        $sum = (Get-FileHash -Algorithm SHA256 -LiteralPath $file).Hash.ToLowerInvariant()
        $records += "$sum  $fileName"
        Write-Output $file
    }
    Set-Content -LiteralPath (Join-Path $dest 'SHA256.txt') -Value $records -Encoding utf8
    Set-Content -LiteralPath (Join-Path $dest 'CERTIFICATE-SHA256.txt') -Value $certificate -Encoding ascii
    if ($Release) {
        Copy-Item -LiteralPath 'tools\Install.ps1','tools\Install.cmd','tools\先读我.txt','安装说明.md','第三方许可.txt' -Destination $dest -Force
    }
} finally {
    $env:QINGBO_PASSWORD = $existingPass
    $env:QINGBO_KEYSTORE = $existingKey
    Pop-Location
}
