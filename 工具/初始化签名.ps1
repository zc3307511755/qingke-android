# Requires PowerShell 7 and a JDK. Never print or package the password.
$ErrorActionPreference = 'Stop'
$root = Split-Path -Parent $PSScriptRoot
$directory = Join-Path $root '.signing'
$key = Join-Path $directory 'qingke.p12'
$config = Join-Path $directory 'release.properties'
if ((Test-Path -LiteralPath $key) -or (Test-Path -LiteralPath $config)) {
    throw '检测到现有签名材料。为保留升级能力，请继续使用原签名。'
}
$tool = Join-Path $env:JAVA_HOME 'bin/keytool.exe'
if (-not (Test-Path -LiteralPath $tool)) {throw '请将 JAVA_HOME 指向 JDK 17 或 21。'}
New-Item -ItemType Directory -Path $directory -Force | Out-Null
$env:QINGKE_LOCAL_SIGNING_PASS = [Convert]::ToBase64String([Security.Cryptography.RandomNumberGenerator]::GetBytes(36))
try {
    & $tool -genkeypair -storetype PKCS12 -keystore $key -alias qingke -keyalg RSA -keysize 3072 -validity 15000 -dname 'CN=QingKe Android, OU=Independent, O=QingKe' -storepass:env QINGKE_LOCAL_SIGNING_PASS -keypass:env QINGKE_LOCAL_SIGNING_PASS
    if ($LASTEXITCODE -ne 0) {throw '签名生成未完成。'}
    [IO.File]::WriteAllText($config,"password=$env:QINGKE_LOCAL_SIGNING_PASS",[Text.Encoding]::ASCII)
    Write-Output '本地签名已生成，请把 .signing 文件夹作为私密资料保管。'
} finally {
    Remove-Item Env:QINGKE_LOCAL_SIGNING_PASS -ErrorAction SilentlyContinue
}
