# Publishes the signed release APK to the live website, so every phone is offered the update.
#   .\tools\publish-apk.ps1 -Notes "What changed"            (uses the last release build)
#   .\tools\publish-apk.ps1 -Build -Notes "What changed"     (builds first)
# Raise versionCode (and versionName) in android\app\build.gradle.kts for every release.
# Adapted from the Load and Loan Recorder (same Hostinger account and SSH key).
param(
    [string]$Notes = '',
    [switch]$Build,
    [string]$SshHost = 'u525234982@147.93.80.31',
    [int]$Port = 65002,
    [string]$Key = "$HOME\.ssh\hostinger_loans_ed25519",
    [string]$SiteDir = 'domains/strucexpro.com/public_html/3jdcs'
)
$ErrorActionPreference = 'Stop'
$root = Split-Path $PSScriptRoot -Parent
$out = Join-Path $root 'android\app\build\outputs\apk\release'

if (-not (Test-Path (Join-Path $root 'android\keystore.properties'))) {
    throw 'android\keystore.properties is missing: release APKs must be signed with the app''s own key.'
}
if ($Build) {
    Push-Location (Join-Path $root 'android')
    try { .\gradlew.bat assembleRelease --console=plain -q; if ($LASTEXITCODE -ne 0) { throw 'Build failed.' } } finally { Pop-Location }
}
$meta = Get-Content (Join-Path $out 'output-metadata.json') -Raw | ConvertFrom-Json
$el = $meta.elements[0]
$apk = Join-Path $out $el.outputFile
if (-not (Test-Path $apk)) { throw "APK not found: $apk" }
Write-Host "Publishing version $($el.versionName) (code $($el.versionCode)) ..."

$remote = "~/3jd-upload-$($el.versionCode).apk"
scp -i $Key -P $Port -q $apk "${SshHost}:$remote"
if ($LASTEXITCODE -ne 0) { throw 'Upload failed.' }
$notesB64 = [Convert]::ToBase64String([Text.Encoding]::UTF8.GetBytes($Notes))
ssh -i $Key -p $Port $SshHost "cd ~/$SiteDir && php bin/publish-apk.php $remote $($el.versionCode) '$($el.versionName)' `"`$(echo $notesB64 | base64 -d)`"; rc=`$?; rm -f $remote; exit `$rc"
if ($LASTEXITCODE -ne 0) { throw 'Publishing failed on the server (see message above).' }
