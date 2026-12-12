$ErrorActionPreference = 'Stop'
$Root = Split-Path -Parent $PSScriptRoot
$Upstream = Join-Path $Root 'upstream'
New-Item -ItemType Directory -Force -Path $Upstream | Out-Null
$App = Join-Path $Upstream 'cleanyourtv-app'
$Core = Join-Path $Upstream 'cleanyourtv'
if (-not (Test-Path (Join-Path $App '.git'))) {
    git clone --recurse-submodules https://github.com/udhaykumarbala/cleanyourtv-app.git $App
} else {
    git -C $App submodule update --init --recursive
    git -C $App fetch --all --tags
}
if (-not (Test-Path (Join-Path $Core '.git'))) {
    git clone https://github.com/Gathin23/cleanyourtv.git $Core
} else {
    git -C $Core fetch --all --tags
}
Write-Host "`n--- upstream commit pins ---"
git -C $App rev-parse HEAD
git -C $Core rev-parse HEAD
Write-Host "`nRepositories are ready under $Upstream"
