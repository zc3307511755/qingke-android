#Requires -Version 7.0
param(
    [Parameter(Mandatory=$true)][string]$Apk,
    [Parameter(Mandatory=$true)][ValidateLength(1,2000)][string]$Notes
)
$ErrorActionPreference = 'Stop'
$file = Get-Item -LiteralPath $Apk
if ($file.Name -cnotmatch '^QingKe-((?:0|[1-9]\d{0,5})\.(?:0|[1-9]\d{0,5})\.(?:0|[1-9]\d{0,5}))\.apk$') {
    throw '文件名应为 QingKe-主版本.次版本.修订号.apk'
}
$version = $Matches[1]
if ($file.Length -le 0 -or $file.Length -gt 220000000) { throw '安装包大小超出范围' }
$manifest = [ordered]@{
    version = $version
    notes = $Notes
    size = $file.Length
    sha256 = (Get-FileHash -LiteralPath $file.FullName -Algorithm SHA256).Hash.ToLowerInvariant()
}
$path = Join-Path $file.DirectoryName 'qingke-update.json'
$manifest | ConvertTo-Json | Set-Content -LiteralPath $path -Encoding utf8NoBOM
Get-Item -LiteralPath $path
