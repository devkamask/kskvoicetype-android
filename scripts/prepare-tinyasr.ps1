#Requires -Version 7.4
param([string] $SourceRepo)

# Export the pinned tinyasr sources and verify the two model assets before staging them.
$ErrorActionPreference = 'Stop'
$revision = 'e4faba513ab85def7327b09df39feb0edb06e3d6'
$root = Split-Path $PSScriptRoot -Parent
$local = Join-Path $root '.local'
$source = Join-Path $local 'tinyasr'
$assets = Join-Path $local 'stand-assets'
New-Item -ItemType Directory -Force $local, $source, $assets | Out-Null

function Invoke-Checked([string] $Program, [string[]] $Arguments) {
    & $Program @Arguments
    if ($LASTEXITCODE -ne 0) { throw "$Program exited with code $LASTEXITCODE" }
}

if (!$SourceRepo) {
    $SourceRepo = Join-Path $local 'tinyasr-repo'
    if (!(Test-Path $SourceRepo)) {
        Invoke-Checked git @('init', '--bare', $SourceRepo)
        Invoke-Checked git @('-C', $SourceRepo, 'remote', 'add',
            'origin', 'https://github.com/dkaraush/tinyasr.git')
    }
    Invoke-Checked git @('-C', $SourceRepo, 'fetch', '--depth=1', '--filter=blob:none',
        'origin', $revision)
}

$models = @{
    'en-ru-uk.tzf.gz' = '5215d4e6c90b9c119f1267862d83833ba5b6ea9c28c5df4ebefe4265e26f2f53'
    'silero_vad.onnx.gz' = '4f4fd094f7d05a852d037c5c190c91fd2c0b87047f4f788da63ad7322e7fbc13'
}
$paths = @('Cargo.toml', 'LICENSE', 'src') + @($models.Keys | ForEach-Object { "models/$_" })
$entries = & git -C $SourceRepo ls-tree -r $revision -- @paths
if ($LASTEXITCODE -ne 0) { throw "Cannot list tinyasr commit $revision" }
foreach ($entry in $entries) {
    if ($entry -notmatch '^100644 blob ([0-9a-f]+)\t([a-zA-Z0-9_./-]+)$') {
        throw "Unexpected tree entry: $entry"
    }
    $object = $Matches[1]
    $target = Join-Path $source $Matches[2]
    New-Item -ItemType Directory -Force (Split-Path $target -Parent) | Out-Null
    # PowerShell 7.4 preserves the native byte stream, including gzip data.
    & git -C $SourceRepo cat-file blob $object > $target
    if ($LASTEXITCODE -ne 0) { throw "Cannot read tinyasr blob $object" }
}
foreach ($name in $models.Keys) {
    $model = Join-Path $source "models/$name"
    if ((Get-FileHash -LiteralPath $model).Hash -ne $models[$name]) {
        throw "SHA-256 mismatch: $model"
    }
}
foreach ($name in $models.Keys) {
    # Android's asset packager expands files ending in .gz. Keep the archives intact.
    $assetName = [IO.Path]::ChangeExtension($name, '.gzip')
    Copy-Item -LiteralPath (Join-Path $source "models/$name") -Destination (Join-Path $assets $assetName)
}
Copy-Item -LiteralPath (Join-Path $source 'LICENSE') -Destination (Join-Path $assets 'tinyasr-LICENSE.txt')
Write-Output "Prepared tinyasr $revision"
