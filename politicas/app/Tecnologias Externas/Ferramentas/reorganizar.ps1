param([switch]$RemoveOldDirectory)

$ErrorActionPreference = 'Stop'
Add-Type -AssemblyName System.IO.Compression.FileSystem
$project = [IO.Path]::GetFullPath((Join-Path $PSScriptRoot '../../../..'))
$source = [IO.Path]::GetFullPath((Join-Path $project 'credito'))
$policies = [IO.Path]::GetFullPath((Join-Path $project 'politicas'))
if ($source -ne (Join-Path $project 'credito') -or $policies -ne (Join-Path $project 'politicas')) {
    throw 'Unexpected migration paths.'
}
if (-not (Test-Path -LiteralPath (Join-Path $project 'mobile/android/app/src/main/AndroidManifest.xml'))) {
    throw 'The resolved project is not the BioVision Android workspace.'
}
if (-not (Test-Path -LiteralPath $source)) {
    Write-Output 'The old directory is already reorganized; no files were changed.'
    exit 0
}
if (-not (Test-Path -LiteralPath (Join-Path $policies 'app/POLITICA.md'))) {
    throw 'Create and review the consolidated policy before migration.'
}
$archivePath = Join-Path $policies 'historico-local.zip'
if (Test-Path -LiteralPath $archivePath) {
    throw 'An archive already exists. Verify it manually; never overwrite historical evidence.'
}
$files = @(Get-ChildItem -LiteralPath $source -File -Recurse -Force)
Compress-Archive -LiteralPath $source -DestinationPath $archivePath
$archive = [IO.Compression.ZipFile]::OpenRead($archivePath)
$hashRecords = @()
try {
    foreach ($file in $files) {
        $relative = [IO.Path]::GetRelativePath($source, $file.FullName).Replace('\', '/')
        $entry = $archive.GetEntry('credito/' + $relative)
        if ($null -eq $entry) { throw "Missing archive entry: $relative" }
        $stream = $entry.Open()
        $hasher = [Security.Cryptography.SHA256]::Create()
        try { $archiveHash = [Convert]::ToHexString($hasher.ComputeHash($stream)) }
        finally { $stream.Dispose(); $hasher.Dispose() }
        $sourceHash = (Get-FileHash -LiteralPath $file.FullName -Algorithm SHA256).Hash
        if ($archiveHash -ne $sourceHash) { throw "Archive hash mismatch: $relative" }
        $hashRecords += [pscustomobject]@{ file = $relative; sha256 = $sourceHash }
    }
} finally { $archive.Dispose() }

$audit = Join-Path $source 'auditoria-2026-10-02'
$appPhotos = Join-Path $policies 'app/Fotos'
$sitePhotos = Join-Path $policies 'Site/Fotos'
$appTech = Join-Path $policies 'app/Tecnologias Externas'
$siteTech = Join-Path $policies 'Site/Tecnologias Externas'
$publication = Join-Path $policies 'app/Publicacao'
foreach ($directory in @($appPhotos, $sitePhotos, $appTech, $siteTech, $publication)) {
    if (-not $directory.StartsWith($policies + [IO.Path]::DirectorySeparatorChar)) { throw 'Unsafe destination.' }
    [void](New-Item -ItemType Directory -Path $directory -Force)
}
$references = @(Import-Csv -LiteralPath (Join-Path $audit 'catalogo_todas_referencias.csv'))
$unique = @(Import-Csv -LiteralPath (Join-Path $audit 'catalogo_imagens_unicas.csv'))
$assets = @(Import-Csv -LiteralPath (Join-Path $audit 'assets_app_e_site.csv'))
$wiki = @(Import-Csv -LiteralPath (Join-Path $audit 'verificacao_fontes_wikiaves.csv'))
$byUrl = @{}
foreach ($sourcePage in $wiki) { $byUrl[$sourcePage.source_url] = $sourcePage }

foreach ($target in @(@{ label = 'android'; folder = $appPhotos }, @{ label = 'github_site'; folder = $sitePhotos })) {
    $catalogReferences = @($references | Where-Object catalog -eq $target.label)
    $catalogReferences | Export-Csv -LiteralPath (Join-Path $target.folder 'referencias.csv') -NoTypeInformation -Encoding utf8
    $inventory = foreach ($image in ($unique | Where-Object catalog -eq $target.label)) {
        $credit = ($image.credit_variants | ConvertFrom-Json) -join ' | '
        $wikiMatch = [regex]::Match($credit, '\bWA\s*(\d+)\b')
        $url = if ($wikiMatch.Success) { 'https://www.wikiaves.com.br/' + $wikiMatch.Groups[1].Value } else { '' }
        $known = if ($url -and $byUrl.ContainsKey($url)) { $byUrl[$url] } else { $null }
        $urlHash = [Security.Cryptography.SHA256]::HashData([Text.Encoding]::UTF8.GetBytes($image.public_url))
        [pscustomobject]@{
            image_id = [Convert]::ToHexString($urlHash).ToLowerInvariant()
            public_url = $image.public_url
            occurrences = $image.occurrences
            fields = $image.fields
            species = $image.species
            existing_credit = $credit
            source_type = if ($wikiMatch.Success) { 'WikiAves' } else { 'not_identified' }
            source_url_candidate = $url
            author_from_source_page = if ($known) { $known.source_page_author } else { '' }
            file_author_confirmed = 'false'
            file_identity_confirmed = 'false'
            license_id = ''
            license_url = ''
            file_sha256 = ''
            changes = ''
            permission_evidence = ''
            verified_at = ''
            status = if ($known) { 'fonte_localizada' } else { 'pendente' }
        }
    }
    $inventory | Export-Csv -LiteralPath (Join-Path $target.folder 'inventario.csv') -NoTypeInformation -Encoding utf8
    if (@($inventory).Count -ne 1752 -or $catalogReferences.Count -ne 4537) { throw 'Unexpected catalog counts.' }
}
$assets | Where-Object { $_.file -like '*biovision-app*' } | Export-Csv -LiteralPath (Join-Path $appPhotos 'assets.csv') -NoTypeInformation -Encoding utf8
$assets | Where-Object { $_.file -like '*biovision-iffar-source*' } | Export-Csv -LiteralPath (Join-Path $sitePhotos 'assets.csv') -NoTypeInformation -Encoding utf8
Copy-Item -LiteralPath (Join-Path $audit 'verificacao_fontes_wikiaves.csv') -Destination (Join-Path $appPhotos 'fontes_wikiaves.csv')
Copy-Item -LiteralPath (Join-Path $audit 'dependencias_android.csv') -Destination $appTech
Copy-Item -LiteralPath (Join-Path $audit 'dependencias_site.csv') -Destination $siteTech
Copy-Item -LiteralPath (Join-Path $audit 'resumo_acervo.json') -Destination (Join-Path $publication 'auditoria_catalogo.json')
Copy-Item -LiteralPath (Join-Path $audit 'proveniencia_modelos_e_abertura.json') -Destination (Join-Path $publication 'auditoria_modelos_e_abertura.json')
$hashRecords | Export-Csv -LiteralPath (Join-Path $publication 'historico_hashes.csv') -NoTypeInformation -Encoding utf8

if ($RemoveOldDirectory) {
    $resolved = (Resolve-Path -LiteralPath $source).Path
    $expected = Join-Path $project 'credito'
    if ($resolved -ne $expected -or -not $resolved.StartsWith($project + [IO.Path]::DirectorySeparatorChar)) {
        throw 'The final deletion target is outside the explicitly migrated directory.'
    }
    if ($hashRecords.Count -ne $files.Count) { throw 'Incomplete archive verification.' }
    Remove-Item -LiteralPath $resolved -Recurse
}
Write-Output "Reorganized $($files.Count) archived files, verified all hashes, and preserved 1752 images per catalog."
