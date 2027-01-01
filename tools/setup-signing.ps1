# Run once on your own Windows account, with gh authenticated to github.com.
# Never print the key, password or secret. This script cannot publish an APK.
$ErrorActionPreference = 'Stop'
$repo = 'liuminxin45/worddrill'
$name = 'WORDDRILL_SIGNING'
$owner = gh api --hostname github.com user --jq .login
if ($LASTEXITCODE -ne 0 -or $owner -ne 'liuminxin45') { throw 'Sign into GitHub CLI as liuminxin45 first.' }
$secrets = gh secret list --repo "github.com/$repo" --json name --jq '.[].name'
if ($LASTEXITCODE -ne 0) { throw 'Cannot check repository secrets.' }
if ($secrets -contains $name) { throw 'Signing secret already exists. Nothing changed.' }
$tags = gh api --hostname github.com "repos/$repo/releases" --jq '.[].tag_name'
if ($LASTEXITCODE -ne 0 -or $tags) { throw 'Cannot verify an empty release history. Restore the original key instead.' }
$path = Join-Path $env:LOCALAPPDATA 'WordDrillSigning'
if (!(Test-Path $path)) { New-Item -ItemType Directory -Path $path | Out-Null }
$file = Join-Path $path 'worddrill.p12'
$secure = Read-Host 'Backup password (16+ ASCII letters/digits, save it in your password manager)' -AsSecureString
$pass = [System.Net.NetworkCredential]::new('', $secure).Password
if ($pass -cnotmatch '^[A-Za-z0-9]{16,80}$') { throw 'Use 16-80 ASCII letters/digits.' }
try {
    if (!(Test-Path $file)) {
        $repeat = Read-Host 'Repeat backup password' -AsSecureString
        if ([System.Net.NetworkCredential]::new('', $repeat).Password -cne $pass) { throw 'Passwords differ.' }
        $rsa = [System.Security.Cryptography.RSA]::Create()
        try {
            $rsa.KeySize = 3072
            $req = [System.Security.Cryptography.X509Certificates.CertificateRequest]::new(
                'CN=WordDrill Stable', $rsa, [System.Security.Cryptography.HashAlgorithmName]::SHA256,
                [System.Security.Cryptography.RSASignaturePadding]::Pkcs1)
            $cert = $req.CreateSelfSigned([DateTimeOffset]::UtcNow.AddDays(-1), [DateTimeOffset]::UtcNow.AddYears(40))
            $bytes = $cert.Export([System.Security.Cryptography.X509Certificates.X509ContentType]::Pkcs12, $pass)
            $out = [IO.File]::Open($file, [IO.FileMode]::CreateNew, [IO.FileAccess]::Write)
            try { $out.Write($bytes, 0, $bytes.Length) } finally { $out.Dispose() }
            $cert.Dispose()
        } finally { $rsa.Dispose() }
    }
    $bytes = [IO.File]::ReadAllBytes($file)
    $verify = [System.Security.Cryptography.X509Certificates.X509Certificate2]::new(
        $bytes, $pass, [System.Security.Cryptography.X509Certificates.X509KeyStorageFlags]::EphemeralKeySet)
    if (!$verify.HasPrivateKey) { throw 'Missing private key.' }
    $verify.Dispose()
    $payload = @{password=$pass; p12=[Convert]::ToBase64String($bytes)} | ConvertTo-Json -Compress
    $payload | gh secret set $name --repo "github.com/$repo"
    if ($LASTEXITCODE -ne 0) { throw "Could not set secret. Keep $file and retry with the same password." }
    Write-Host "Signing configured. Back up $file securely. Keep your password separately."
} finally {
    $pass = $payload = $bytes = $null
    $secure.Dispose()
    if ($repeat) { $repeat.Dispose() }
}
