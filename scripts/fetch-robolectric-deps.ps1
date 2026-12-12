# Downloads the two Robolectric android-all jars used by unit tests.
# They are large (~300 MB) so they are not committed to the repository.
$ErrorActionPreference = 'Stop'

$root = Split-Path -Parent $PSScriptRoot
$dest = Join-Path $root 'gradle\robolectric-deps'
New-Item -ItemType Directory -Force -Path $dest | Out-Null

$base = 'https://maven.aliyun.com/repository/public/org/robolectric'

$deps = @(
    @{
        Group   = 'android-all-instrumented'
        Version = '13-robolectric-9030017-i6'
        Sha256  = '3E2BD0BE7324958905B55658098120B461ACE976DE1AF3E242890782970E766C'
    },
    @{
        Group   = 'android-all-instrumented'
        Version = '14-robolectric-10818077-i6'
        Sha256  = '7D7C075C4194778786C3E00E7AAA4F44FEB6A5BE68C0B194F5043A762C3F0927'
    }
)

foreach ($dep in $deps) {
    $name = "$($dep.Group)-$($dep.Version).jar"
    $path = Join-Path $dest $name
    $url = "$base/$($dep.Group)/$($dep.Version)/$name"

    if ((Test-Path $path) -and ((Get-FileHash $path -Algorithm SHA256).Hash -eq $dep.Sha256)) {
        Write-Host "OK      $name"
        continue
    }

    Write-Host "Downloading $name ..."
    Invoke-WebRequest -Uri $url -OutFile $path -UseBasicParsing

    $actual = (Get-FileHash $path -Algorithm SHA256).Hash
    if ($actual -ne $dep.Sha256) {
        Remove-Item $path -Force
        throw "SHA-256 mismatch for $name (got $actual)"
    }
    Write-Host "OK      $name"
}

Write-Host ''
Write-Host "Robolectric deps are ready in $dest"
