# Build, sign and publish a new version.
#   .\release.ps1 -Version 1.0.1 -Notes "what changed"
# Pushing the tag makes GitHub Actions create the release; the app then finds it by itself.
param(
    [Parameter(Mandatory)][ValidatePattern('^\d+\.\d{1,2}\.\d{1,2}$')][string]$Version,
    [Parameter(Mandatory)][string]$Notes
)
$ErrorActionPreference = 'Stop'
Set-Location $PSScriptRoot

function Assert-Ok([string]$step) { if ($LASTEXITCODE -ne 0) { throw "$step failed" } }

if (-not (Test-Path 'keystore\release.jks')) { throw 'keystore\release.jks is missing: updates must be signed with the original key.' }
if (git tag --list "v$Version") { throw "v$Version already exists" }

$utf8 = New-Object System.Text.UTF8Encoding $false
[IO.File]::WriteAllText("$PSScriptRoot\version.properties", "versionName=$Version`n", $utf8)
[IO.File]::WriteAllText("$PSScriptRoot\dist\NOTES.md", "$Notes`n", $utf8)

& .\gradlew.bat :app:testDebugUnitTest :app:assembleRelease
Assert-Ok 'build'
Copy-Item 'app\build\outputs\apk\release\app-release.apk' 'dist\album_app.apk' -Force

git add -A;                          Assert-Ok 'git add'
git diff --cached --quiet
if ($LASTEXITCODE -ne 0) { git commit -m "Release v$Version"; Assert-Ok 'git commit' }
git tag "v$Version";                 Assert-Ok 'git tag'
git push origin HEAD "v$Version";    Assert-Ok 'git push'
Write-Host "Pushed v$Version. The release appears in about a minute:"
Write-Host "https://github.com/even99322/album_app/releases/latest"
