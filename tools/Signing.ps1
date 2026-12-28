# Windows only. The PKCS#12 private key and DPAPI-wrapped password always stay outside the source tree.
function Initialize-QingBoSigning {
    if ($env:QINGBO_KEYSTORE -and $env:QINGBO_PASSWORD) { return }
    if ($env:QINGBO_KEYSTORE -or $env:QINGBO_PASSWORD) { throw 'Supply both QINGBO_KEYSTORE and QINGBO_PASSWORD.' }
    if (-not $env:LOCALAPPDATA) { throw 'On non-Windows systems, supply the signing variables yourself.' }
    $signing = Join-Path $env:LOCALAPPDATA 'QingBo\Signing'
    $key = Join-Path $signing 'qingbo.p12'
    $guard = Join-Path $signing 'password.dpapi'
    if (-not (Test-Path -LiteralPath $signing)) {
        New-Item -ItemType Directory -Path $signing -Force | Out-Null
    }
    if ((Test-Path -LiteralPath $key) -ne (Test-Path -LiteralPath $guard)) {
        throw "Incomplete signing material. Restore both files in $signing before building another release."
    }
    if (Test-Path -LiteralPath $key) {
        $secret = Get-Content -LiteralPath $guard -Raw | ConvertTo-SecureString
        $env:QINGBO_PASSWORD = [System.Net.NetworkCredential]::new('', $secret).Password
    } else {
        $bytes = [byte[]]::new(32)
        $rng = [System.Security.Cryptography.RandomNumberGenerator]::Create()
        try { $rng.GetBytes($bytes) } finally { $rng.Dispose() }
        $env:QINGBO_PASSWORD = [System.BitConverter]::ToString($bytes).Replace('-', '')
        $secret = ConvertTo-SecureString -String $env:QINGBO_PASSWORD -AsPlainText -Force
        $encoded = ConvertFrom-SecureString -SecureString $secret
        [System.IO.File]::WriteAllText($guard, $encoded, [System.Text.Encoding]::ASCII)
        $keytool = if ($env:JAVA_HOME) { Join-Path $env:JAVA_HOME 'bin\keytool.exe' } else { 'keytool.exe' }
        & $keytool -genkeypair -storetype PKCS12 -keystore $key -alias qingbo -keyalg RSA -keysize 3072 -sigalg SHA256withRSA -validity 10000 -dname 'CN=QingBo Android Release, O=QingBo' -storepass:env QINGBO_PASSWORD -keypass:env QINGBO_PASSWORD -noprompt
        if ($LASTEXITCODE -ne 0) { throw 'Signing key generation failed.' }
    }
    $env:QINGBO_KEYSTORE = $key
}
