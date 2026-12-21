param(
    [Parameter(Mandatory)] [string] $UpstreamCheckout,
    [Parameter(Mandatory)] [string] $AndroidSdk,
    [Parameter(Mandatory)] [string] $OutputApk,
    [Parameter(Mandatory)] [string] $ReleaseKeystore,
    [Parameter(Mandatory)] [string] $ReleaseKeyAlias
)

$ErrorActionPreference = 'Stop'
$commit = '1c3254d68d3f0e530de8d31e0076d179cd578ab9'
$expectedSigner = '6d0eb3f943f34037df3316cbb5ce640ffc29797d42caf343c28d4a8a8c86fe61'
if (-not $env:TVC_RELEASE_STORE_PASS) { throw 'Set TVC_RELEASE_STORE_PASS in the current session.' }
$keystore = (Resolve-Path -LiteralPath $ReleaseKeystore).Path
$checkout = (Resolve-Path -LiteralPath $UpstreamCheckout).Path
$sdkPath = (Resolve-Path -LiteralPath $AndroidSdk).Path
$output = $ExecutionContext.SessionState.Path.GetUnresolvedProviderPathFromPSPath($OutputApk)
$signer = Join-Path $sdkPath 'build-tools/35.0.0/apksigner.bat'
$stage = Join-Path ([IO.Path]::GetTempPath()) "tvhome-$([Guid]::NewGuid().ToString('N'))"

# Use the pinned commit even if the upstream checkout has moved or contains local edits.
git clone --quiet --no-hardlinks --no-checkout -- $checkout $stage
if ($LASTEXITCODE -ne 0) { throw 'Could not copy the CleanYourTV checkout.' }
git -C $stage checkout --quiet --detach $commit
if ($LASTEXITCODE -ne 0) { throw "The upstream checkout does not contain $commit." }
git -C $stage apply --ignore-whitespace (Join-Path $PSScriptRoot 'managed-grid.patch')
if ($LASTEXITCODE -ne 0) { throw 'The managed-grid patch did not apply to the pinned launcher.' }

$launcher = Join-Path $stage 'launcher'
$properties = "sdk.dir=$($sdkPath.Replace('\', '/'))"
[IO.File]::WriteAllText((Join-Path $launcher 'local.properties'), $properties)
Push-Location -LiteralPath $launcher
try {
    & '.\gradlew.bat' assembleRelease testReleaseUnitTest --console=plain
    if ($LASTEXITCODE -ne 0) { throw 'Launcher build or tests failed.' }
    $apk = Join-Path $launcher 'app/build/outputs/apk/release/app-release.apk'
    $signed = Join-Path $stage 'tv-launcher-signed.apk'
    & $signer sign --ks $keystore --ks-key-alias $ReleaseKeyAlias --ks-pass env:TVC_RELEASE_STORE_PASS --out $signed $apk
    if ($LASTEXITCODE -ne 0) { throw 'Launcher release signing failed.' }
    $verification = & $signer verify --print-certs $signed
    if ($LASTEXITCODE -ne 0 -or $verification -notcontains "Signer #1 certificate SHA-256 digest: $expectedSigner") {
        throw "Signing key does not match the one used for the bundled launcher. See $apk for the staged output."
    }
    Copy-Item -LiteralPath $signed -Destination $output
    Get-FileHash -LiteralPath $output
} finally {
    Pop-Location
}
