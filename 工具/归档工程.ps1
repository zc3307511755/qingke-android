param([Parameter(Mandatory=$true)][string]$Destination)
$ErrorActionPreference = 'Stop'
$root = (Resolve-Path -LiteralPath (Split-Path -Parent $PSScriptRoot)).Path
$target = [IO.Path]::GetFullPath($Destination)
[IO.Directory]::CreateDirectory([IO.Path]::GetDirectoryName($target)) | Out-Null
$paths = @('.gitignore','gradlew','gradlew.bat','gradle.properties','settings.gradle','build.gradle','app/build.gradle','app/proguard-rules.pro','README.md','gradle/wrapper','app/src','app/schemas','工具','说明','样本')
$files = foreach ($name in $paths) {
    $full=Join-Path $root $name
    if (Test-Path -LiteralPath $full -PathType Leaf) {Get-Item -Force -LiteralPath $full}
    elseif (Test-Path -LiteralPath $full -PathType Container) {Get-ChildItem -LiteralPath $full -File -Recurse}
}
$zip=[IO.Compression.ZipFile]::Open($target,[IO.Compression.ZipArchiveMode]::Create)
try {
    foreach ($file in $files) {
        $rel=[IO.Path]::GetRelativePath($root,$file.FullName).Replace('\','/')
        if ($rel -match '(^\.\.|\.signing|local\.properties|\.jks$|\.p12$|\.keystore$|\.log$|\.env$)'){throw "无法归档 $rel"}
        [IO.Compression.ZipFileExtensions]::CreateEntryFromFile($zip,$file.FullName,"QingKe/$rel",[IO.Compression.CompressionLevel]::Optimal) | Out-Null
    }
    Write-Output "已归档 $($files.Count) 个工程文件。"
} finally { $zip.Dispose() }
