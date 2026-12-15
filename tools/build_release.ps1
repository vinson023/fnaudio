[CmdletBinding()]
param(
    [string]$OutputRoot,
    [string]$FnpackPath,
    [switch]$KeepStage,
    [switch]$AllowExistingArtifact,
    # Signing policy (fnOS 2026-12-14 <app-signing>): a package submitted to the
    # developer center must carry a developer-signature under META-INF/.  Release
    # mode is the default and hard-fails when the output is not signed.  -Unsigned
    # is the explicit local-debug escape hatch: it passes --nosign to fnpack, marks
    # the provenance as not publishable, and must never be used for a submission.
    # Credentials come from -SigningKey/-SigningCert or, for CI, from the
    # FNAUDIO_FNPACK_KEY / FNAUDIO_FNPACK_CERT environment variables.
    [switch]$Unsigned,
    [string]$SigningKey,
    [string]$SigningCert
)

$ErrorActionPreference = "Stop"
Set-StrictMode -Version Latest

function Get-Sha256Hex {
    param([Parameter(Mandatory = $true)][string]$Path)
    $getFileHash = Get-Command -Name Get-FileHash -ErrorAction SilentlyContinue
    if ($getFileHash) {
        return (Get-FileHash -LiteralPath $Path -Algorithm SHA256).Hash.ToUpperInvariant()
    }
    $stream = [IO.File]::OpenRead($Path)
    $algorithm = [Security.Cryptography.SHA256]::Create()
    try {
        return ([BitConverter]::ToString($algorithm.ComputeHash($stream))).Replace("-", "").ToUpperInvariant()
    } finally {
        $algorithm.Dispose()
        $stream.Dispose()
    }
}

$repoRoot = (Resolve-Path (Join-Path $PSScriptRoot "..")).Path
$sourceRoot = Join-Path $repoRoot "src"
$version = (Get-Content -LiteralPath (Join-Path $repoRoot "VERSION") -Raw -Encoding UTF8).Trim()

if ($version -notmatch '^\d+\.\d+\.\d+$') {
    throw "VERSION must be a numeric semantic version; got '$version'."
}
if (-not $OutputRoot) {
    $OutputRoot = Join-Path $repoRoot "artifacts"
}
if (-not $FnpackPath) {
    $FnpackPath = Join-Path $repoRoot "tools\fnpack.exe"
}
$FnpackPath = (Resolve-Path -LiteralPath $FnpackPath).Path
$fnpackSha256 = Get-Sha256Hex -Path $FnpackPath

function Get-ManifestKeyPattern([string]$Name) {
    # The one key shape every reader below shares. Two rules are baked in here, and
    # both come from a build that broke:
    #  * [ \t] rather than \s, because \s also matches newlines: a blank-valued key
    #    made the old match resume on the NEXT line and answer with that neighbour
    #    (build_beta_fpk.ps1 lost this in R177).
    #  * whitespace on BOTH sides of the equals sign, because fnpack rewrites every
    #    manifest it packs with column-aligned keys ("install_type          = root").
    #    A compact "key=" pattern matches the source tree and never finds the key in
    #    the package, which is what killed the 0.2.35 release build.
    return "(?m)^[ \t]*$([regex]::Escape($Name))[ \t]*="
}

function Find-ManifestValue([string]$Text, [string]$Name) {
    # Extends the shared key shape with a value group that cannot cross the line.
    # The value stops at the line, and the optional carriage return lets it stop
    # cleanly there: the manifest inside a packed FPK ends its lines with CRLF, so a
    # bare end-of-line assertion matched nothing and the build reported a missing
    # version key it could plainly see in the package.
    return [regex]::Match($Text, ((Get-ManifestKeyPattern $Name) + "[ \t]*([^\r\n]*?)[ \t]*\r?$"))
}

function Get-ManifestValue([string]$Text, [string]$Name) {
    $match = Find-ManifestValue $Text $Name
    if (-not $match.Success -or $match.Groups[1].Value.Trim() -eq '') {
        throw "Missing '$Name' in src/manifest."
    }
    return $match.Groups[1].Value.Trim()
}

function Test-ManifestKey([string]$Text, [string]$Name) {
    # A key line counts even when its value is blank: padding a blank value with the
    # spaces fnpack aligns with must not turn a declaration into an absence.
    return [regex]::IsMatch($Text, (Get-ManifestKeyPattern $Name))
}

function Assert-PackagedInstallTarget([string]$SourceText, [string]$PackagedText) {
    # install_type decides which partition fnOS puts the app on, so a package that
    # quietly loses or gains it is not the application the source tree describes.
    $sourceDeclared = Test-ManifestKey $SourceText "install_type"
    $packagedDeclared = Test-ManifestKey $PackagedText "install_type"
    if ($sourceDeclared -ne $packagedDeclared) {
        throw "Packaged manifest install_type presence differs from src/manifest."
    }
    # The value is only compared once both sides have a key line, and it is read with
    # the blank-tolerant finder: Get-ManifestValue would throw for a legitimate unset
    # or blank-valued build (R177 lesson).
    if ($sourceDeclared) {
        $sourceTarget = (Find-ManifestValue $SourceText "install_type").Groups[1].Value.Trim()
        $packagedTarget = (Find-ManifestValue $PackagedText "install_type").Groups[1].Value.Trim()
        if ($packagedTarget -ne $sourceTarget) {
            throw "Packaged manifest install_type differs from src/manifest."
        }
    }
}

function Get-ElfArchitecture([string]$Path) {
    # Reads the fixed 20-byte ELF identification header and names the machine the
    # file was built for.  Packaging needs this to check a manifest that claims
    # multi-architecture support against the binaries that actually ship.
    $header = New-Object byte[] 20
    $stream = [IO.File]::OpenRead($Path)
    try {
        $read = $stream.Read($header, 0, $header.Length)
    }
    finally {
        $stream.Dispose()
    }
    if ($read -lt 20 -or $header[0] -ne 0x7F -or $header[1] -ne 0x45 -or $header[2] -ne 0x4C -or $header[3] -ne 0x46) {
        return $null
    }
    if ($header[5] -eq 1) {
        $machine = [int]$header[18] + ([int]$header[19] * 256)
    }
    elseif ($header[5] -eq 2) {
        $machine = ([int]$header[18] * 256) + [int]$header[19]
    }
    else {
        return ("elf-unknown-data-0x{0:X2}" -f [int]$header[5])
    }
    switch ($machine) {
        0x3E { return "x86_64" }
        0x03 { return "x86" }
        0xB7 { return "aarch64" }
        0x28 { return "arm" }
        0xF3 { return "riscv32" }
        0xE3 { return "riscv64" }
        default { return ("elf-machine-0x{0:X2}" -f $machine) }
    }
}

function Assert-StagedPlatformArchitectures([string]$Root, [string]$Platform) {
    # fnOS uses manifest platform to decide which devices may install the package.
    # "all" promises both x86_64 and aarch64; a payload whose ELF files only cover
    # one architecture would be installed on the other and then fail when mpd is
    # executed there.  Fail the build instead of shipping that mismatch.
    if (@("x86", "arm", "all") -notcontains $Platform) {
        throw "src/manifest platform must be x86, arm or all; got '$Platform'."
    }
    if ($Platform -ne "all") {
        return
    }
    $architectures = @()
    $elfCount = 0
    foreach ($file in Get-ChildItem -LiteralPath $Root -Recurse -File -Force) {
        $architecture = Get-ElfArchitecture $file.FullName
        if ($null -eq $architecture) {
            continue
        }
        $elfCount++
        if ($architectures -notcontains $architecture) {
            $architectures += $architecture
        }
    }
    # A package with no architecture-specific binaries at all is what platform=all
    # is documented for, so an empty ELF set stays valid.
    if ($elfCount -eq 0) {
        return
    }
    $missing = @()
    foreach ($required in @("x86_64", "aarch64")) {
        if ($architectures -notcontains $required) {
            $missing += $required
        }
    }
    if ($missing.Count -gt 0) {
        $found = ($architectures | Sort-Object) -join ", "
        throw ("src/manifest platform=all promises both x86_64 and aarch64, but the staged ELF payload ({0} files) only covers [{1}]; missing {2}. Declare platform=x86 or platform=arm, or ship both architectures." -f $elfCount, $found, ($missing -join ", "))
    }
}

function Get-GradleVersionCodePattern() {
    # Gradle spells the key "versionCode 303" with a space rather than an equals sign,
    # so its shape differs from Get-ManifestKeyPattern -- its line rule does not.  This
    # one matched with \s on both sides of the number, and \s covers newlines: a
    # versionCode key that had lost its number still "matched", by resuming on the NEXT
    # line and handing the gate that neighbour's integer, so a build.gradle declaring
    # nothing at all cleared the android version check.  The number has to sit on the
    # key's own line.  The optional carriage return is the packaged-manifest lesson
    # recorded below: this assertion is about the end of the line only, and a CRLF
    # checkout must not be failed by it.
    return '(?m)^[ \t]*versionCode[ \t]+([0-9]+)[ \t]*\r?$'
}

function Assert-Contains([string]$Text, [string]$Expected, [string]$File) {
    if (-not $Text.Contains($Expected)) {
        throw "$File does not contain expected value '$Expected'."
    }
}

function Assert-NonEmptyFile([string]$Path, [string]$Label) {
    if (-not (Test-Path -LiteralPath $Path -PathType Leaf)) {
        throw "$Label is missing: $Path"
    }
    if ((Get-Item -LiteralPath $Path).Length -le 0) {
        throw "$Label is empty: $Path"
    }
}

function Read-JsonFile([string]$Path, [string]$Label) {
    Assert-NonEmptyFile $Path $Label
    try {
        return Get-Content -LiteralPath $Path -Raw -Encoding UTF8 | ConvertFrom-Json
    }
    catch {
        throw "$Label is not valid JSON: $Path ($($_.Exception.Message))"
    }
}

function Get-PemCertificateSha256([string]$Path) {
    # fnpack records the certificate digest in META-INF/signature.json as the
    # SHA-256 of the DER certificate.  Hashing the PEM file bytes instead would
    # never match, so decode the base64 body first.
    $text = Get-Content -LiteralPath $Path -Raw -Encoding ASCII
    $match = [regex]::Match($text, '-----BEGIN CERTIFICATE-----([\s\S]*?)-----END CERTIFICATE-----')
    if (-not $match.Success) {
        throw "Developer certificate is not a PEM certificate: $Path"
    }
    $base64 = ($match.Groups[1].Value -replace '\s', '')
    try {
        $der = [Convert]::FromBase64String($base64)
    }
    catch {
        throw "Developer certificate has an invalid base64 body: $Path"
    }
    $algorithm = [Security.Cryptography.SHA256]::Create()
    try {
        return ([BitConverter]::ToString($algorithm.ComputeHash($der))).Replace("-", "").ToUpperInvariant()
    }
    finally {
        $algorithm.Dispose()
    }
}

function Assert-FnpackSigningReady([string]$FnpackPath) {
    # In release mode the default credential source is the certificate imported by
    # `fnpack cert import`.  `fnpack cert status` exits non-zero when no usable
    # certificate is present; catching it here fails the build before staging with
    # an actionable message instead of letting fnpack emit an unsigned package.
    $previous = $ErrorActionPreference
    $ErrorActionPreference = "Continue"
    try {
        $statusOutput = (& $FnpackPath cert status 2>&1 | Out-String)
        $statusExit = $LASTEXITCODE
    }
    finally {
        $ErrorActionPreference = $previous
    }
    if ($statusExit -ne 0) {
        $detail = ($statusOutput -replace '\s+', ' ').Trim()
        throw ("No usable fnOS developer certificate is imported for release signing (fnpack cert status exit ${statusExit}: $detail). Import one with 'fnpack cert import -key <key> -crt <crt>', pass -SigningKey/-SigningCert or set FNAUDIO_FNPACK_KEY/FNAUDIO_FNPACK_CERT, or pass -Unsigned for a local debug build." )
    }
    return $statusOutput
}

function Assert-PackagedSignature([string]$InspectionRoot, [string]$ExpectedCertSha256 = "") {
    # The release gate for an unpacked FPK: META-INF/{signature.json,checksums.json,
    # developer.crt} must all be present, the certificate digest must match the one
    # in signature.json (and the configured certificate when known), and every file
    # in the package must be covered by checksums.json with a matching SHA-256.
    # Returns the signing certificate's SHA-256 (uppercase hex).
    $metaRoot = Join-Path $InspectionRoot "META-INF"
    foreach ($required in @("signature.json", "checksums.json", "developer.crt")) {
        Assert-NonEmptyFile (Join-Path $metaRoot $required) "Packaged signature file 'META-INF/$required'"
    }
    $certSha256 = Get-PemCertificateSha256 (Join-Path $metaRoot "developer.crt")
    $signature = Read-JsonFile (Join-Path $metaRoot "signature.json") "Packaged signature.json"
    if ([int]$signature.version -ne 1) {
        throw "Packaged signature.json has an unsupported version."
    }
    if ([string]$signature.algorithm -ne "RSA-SHA256") {
        throw "Packaged signature.json algorithm must be RSA-SHA256; got '$($signature.algorithm)'."
    }
    if ([string]$signature.signature -notmatch '^[A-Za-z0-9+/]+=*$') {
        throw "Packaged signature.json has no valid RSA signature."
    }
    $declaredCertSha = ([string]$signature.certificate_sha256).ToUpperInvariant()
    if ($declaredCertSha -notmatch '^[A-F0-9]{64}$') {
        throw "Packaged signature.json has an invalid certificate_sha256."
    }
    if ($declaredCertSha -ne $certSha256) {
        throw "Packaged signature.json certificate_sha256 does not match META-INF/developer.crt."
    }
    if ($ExpectedCertSha256 -and $certSha256 -ne $ExpectedCertSha256.ToUpperInvariant()) {
        throw "Packaged FPK was signed by a different developer certificate than the configured one."
    }
    $checksums = Read-JsonFile (Join-Path $metaRoot "checksums.json") "Packaged checksums.json"
    if ([int]$checksums.version -ne 1 -or [string]$checksums.hash -ne "sha256") {
        throw "Packaged checksums.json has an unsupported version or hash algorithm."
    }
    $entries = @($checksums.files)
    if ($entries.Count -eq 0) {
        throw "Packaged checksums.json has no file entries."
    }
    # Get-Item resolves 8.3 short components (ADMINI~1) to the long spelling that
    # Get-ChildItem FullName uses, so both sides of the slice agree.
    $inspectionRootLeaf = (Get-Item -LiteralPath $InspectionRoot).FullName
    $baseRoot = $inspectionRootLeaf.TrimEnd([char]'\', [char]'/') + '\'
    $recorded = @{}
    foreach ($entry in $entries) {
        $relative = ([string]$entry.path).Replace('\', '/')
        if (-not $relative -or $relative.StartsWith('/') -or $relative -match '(^|/)\.\.(/|$)' -or $relative.StartsWith('META-INF/')) {
            throw "Packaged checksums.json has an invalid file path: '$relative'."
        }
        if ($recorded.ContainsKey($relative)) {
            throw "Packaged checksums.json lists '$relative' more than once."
        }
        $expectedHash = ([string]$entry.sha256).ToUpperInvariant()
        if ($expectedHash -notmatch '^[A-F0-9]{64}$') {
            throw "Packaged checksums.json has an invalid sha256 for '$relative'."
        }
        $filePath = Join-Path $InspectionRoot ($relative.Replace('/', '\'))
        Assert-NonEmptyFile $filePath "Packaged file '$relative' listed in checksums.json"
        $fullPath = (Get-Item -LiteralPath $filePath).FullName
        if (-not $fullPath.StartsWith($baseRoot, [System.StringComparison]::OrdinalIgnoreCase)) {
            throw "Packaged checksums.json path escapes the package root: '$relative'."
        }
        $actualHash = Get-Sha256Hex -Path $fullPath
        if ($actualHash -ne $expectedHash) {
            throw "Packaged file '$relative' does not match its checksums.json SHA-256."
        }
        $recorded[$relative] = $true
    }
    foreach ($file in Get-ChildItem -LiteralPath $inspectionRootLeaf -Recurse -File -Force) {
        $relative = $file.FullName.Substring($baseRoot.Length).Replace('\', '/')
        if ($relative.StartsWith('META-INF/')) { continue }
        if (-not $recorded.ContainsKey($relative)) {
            throw "Packaged file '$relative' is not covered by META-INF/checksums.json."
        }
    }
    return $certSha256
}

function Assert-PackagedUnsigned([string]$InspectionRoot) {
    # --nosign is only for local debugging.  If fnpack still emits META-INF the
    # artifact is signed, and recording it as unsigned would misstate provenance.
    $metaRoot = Join-Path $InspectionRoot "META-INF"
    if (Test-Path -LiteralPath $metaRoot) {
        throw "Packaged FPK unexpectedly contains META-INF although --nosign was requested."
    }
}

function Assert-PackagedPrivilege([string]$PrivilegePath) {
    # fnOS 2026-12-14 privilege page and FAQ: root-mode packages and Web
    # services running as root are not publishable.  The packaged privilege
    # config must run the whole app as its dedicated package user and join only
    # the audio group (ALSA /dev/snd/* is root:audio 0660).
    $privilege = Get-Content -LiteralPath $PrivilegePath -Raw -Encoding UTF8 | ConvertFrom-Json
    $propertyNames = @($privilege.PSObject.Properties | ForEach-Object { $_.Name })
    $runAs = $null
    if ($propertyNames -contains "defaults") {
        $defaultProperties = @($privilege.defaults.PSObject.Properties | ForEach-Object { $_.Name })
        if ($defaultProperties -contains "run-as") {
            $runAs = $privilege.defaults.'run-as'
        }
    }
    if ($runAs -cne "package") {
        throw "Packaged config/privilege must declare defaults.run-as=package (root mode is not publishable)."
    }
    foreach ($key in @("username", "groupname")) {
        if ($propertyNames -notcontains $key -or $privilege.$key -cne "fnaudio") {
            throw "Packaged config/privilege must pin $key to fnaudio."
        }
    }
    $joinGroups = @()
    if ($propertyNames -contains "join-groups") {
        $joinGroups = @($privilege.'join-groups')
    }
    if ($joinGroups -notcontains "audio") {
        throw "Packaged config/privilege must join the audio group for ALSA playback."
    }
    foreach ($group in $joinGroups) {
        if (@("audio") -notcontains $group) {
            throw "Packaged config/privilege joins unexpected group '$group'."
        }
    }
}

function Get-SourceManifestLines([string]$Root) {
    $baseLength = $Root.TrimEnd([char]'\', [char]'/' ).Length + 1
    return @(
        Get-ChildItem -LiteralPath $Root -Recurse -File -Force |
            Where-Object { $_.Name -ne "fnaudio.fpk" } |
            Sort-Object FullName |
            ForEach-Object {
                $relative = $_.FullName.Substring($baseLength).Replace("\", "/")
                $hash = Get-Sha256Hex -Path $_.FullName
                "$hash  $relative"
            }
    )
}

function Get-StampedUiAssetPaths([string]$IndexText, [string]$UiRoot) {
    # The HTML template is the source of truth for hashed local CSS/JS.
    # Keeping this discovery dynamic prevents a newly split presentation
    # module from silently escaping a same-version cache-busting build.
    $root = (Resolve-Path -LiteralPath $UiRoot).Path
    $assets = [System.Collections.Generic.List[string]]::new()
    foreach ($match in [regex]::Matches($IndexText, '(?i)(?:src|href)="([^"]+)\?v=__FNAUDIO_ASSET_BUILD__"')) {
        $relative = $match.Groups[1].Value.Replace("\", "/")
        if ($relative -notmatch '^[A-Za-z0-9][A-Za-z0-9._/-]*\.(?:css|js)$' -or $relative.Split("/") -contains "..") {
            throw "Invalid stamped UI asset path in index.html: $relative"
        }
        $path = Join-Path $root ($relative.Replace("/", "\"))
        Assert-NonEmptyFile $path "Stamped UI asset '$relative'"
        $assets.Add($relative)
    }
    $result = @($assets | Sort-Object -Unique)
    if ($result.Count -eq 0) {
        throw "src/app/ui/index.html has no stamped local CSS/JS assets."
    }
    # A local stylesheet or script referenced without the asset-build stamp keeps
    # a stable URL across releases, so an in-place upgrade can serve cached, stale
    # JS/CSS. Staging copies the whole UI tree, so packaging alone cannot notice
    # the omission; fail the build here instead.
    foreach ($reference in [regex]::Matches($IndexText, '(?i)(?:src|href)="([^"?#]+\.(?:css|js))"')) {
        $relative = $reference.Groups[1].Value.Replace("\", "/")
        if ($relative -match '^(?:[A-Za-z][A-Za-z0-9+.-]*:)?//') { continue }
        throw "index.html references local UI asset without the build stamp: $relative"
    }

    return $result
}

function Get-GitProvenance([string]$Root, [string[]]$Scope = @('src', 'android-client')) {
    # Keep the release recovery record explicit when an exported source tree
    # is built outside a Git checkout.  An empty commit plus a null boolean
    # was technically sufficient, but indistinguishable from an interrupted
    # Git probe once the original build session had been deleted.
    #
    # The probe used to count whole-repository untracked lines, and in this tree
    # that count is a constant: hundreds of paths are intentionally untracked
    # (artifacts/, _external/, music/, references/, cached toolchains under
    # tools/), so every release ever built read "dirty" and the field stopped
    # carrying information.  Only dirt that can travel into the package counts
    # now, which means the release input scopes: the staged payload tree and the
    # Android side whose versionCode this build gates.
    $result = [ordered]@{ commit = ""; worktree_dirty = $null; status = "unavailable"; tracked_edits = $null; untracked_inputs = $null; scope = @() }
    try {
        $commit = (& git -C $Root rev-parse HEAD 2>$null).Trim()
        if ($LASTEXITCODE -eq 0 -and $commit) {
            $result.commit = $commit
            $result.status = "commit_only"
        }
        $edits = @(& git -C $Root status --porcelain=v1 --untracked-files=no -- $Scope 2>$null)
        $edit_probe_ok = ($LASTEXITCODE -eq 0)
        $strays = @(& git -C $Root ls-files --others --exclude-standard -- $Scope 2>$null)
        $stray_probe_ok = ($LASTEXITCODE -eq 0)
        if ($edit_probe_ok -and $stray_probe_ok) {
            $result.scope = $Scope
            $result.tracked_edits = $edits.Count
            $result.untracked_inputs = $strays.Count
            $result.worktree_dirty = ($edits.Count -gt 0) -or ($strays.Count -gt 0)
            $result.status = if ($result.worktree_dirty) { "dirty" } else { "clean" }
        }
    }
    catch {
        # A source export can be packaged outside Git. The staged manifest
        # remains authoritative even when commit metadata is unavailable.
    }
    return $result
}

$manifestPath = Join-Path $sourceRoot "manifest"
$serverPath = Join-Path $sourceRoot "app\server\server.py"
$versionModulePath = Join-Path $sourceRoot "app\server\version.py"
$indexPath = Join-Path $sourceRoot "app\ui\index.html"
$gradlePath = Join-Path $repoRoot "android-client\app\build.gradle"
foreach ($path in @($sourceRoot, $manifestPath, $serverPath, $versionModulePath, $indexPath, $gradlePath)) {
    if (-not (Test-Path -LiteralPath $path)) {
        throw "Required release input is missing: $path"
    }
}

$signingMode = if ($Unsigned) { "debug" } else { "release" }
$signingKeyPath = $SigningKey
if (-not $signingKeyPath) { $signingKeyPath = [Environment]::GetEnvironmentVariable("FNAUDIO_FNPACK_KEY") }
$signingCertPath = $SigningCert
if (-not $signingCertPath) { $signingCertPath = [Environment]::GetEnvironmentVariable("FNAUDIO_FNPACK_CERT") }
if ($signingKeyPath -and -not $signingCertPath) {
    throw "-SigningKey/FNAUDIO_FNPACK_KEY requires -SigningCert/FNAUDIO_FNPACK_CERT; signing credentials must be provided together."
}
if ($signingCertPath -and -not $signingKeyPath) {
    throw "-SigningCert/FNAUDIO_FNPACK_CERT requires -SigningKey/FNAUDIO_FNPACK_KEY; signing credentials must be provided together."
}
if ($signingKeyPath) {
    $signingKeyPath = (Resolve-Path -LiteralPath $signingKeyPath).Path
    $signingCertPath = (Resolve-Path -LiteralPath $signingCertPath).Path
    Assert-NonEmptyFile $signingKeyPath "Developer signing key"
    Assert-NonEmptyFile $signingCertPath "Developer certificate"
    if ($Unsigned) {
        throw "-Unsigned cannot be combined with -SigningKey/-SigningCert (or FNAUDIO_FNPACK_KEY/FNAUDIO_FNPACK_CERT)."
    }
}
$expectedSigningCertSha256 = ""
if (-not $Unsigned) {
    if ($signingCertPath) {
        $expectedSigningCertSha256 = Get-PemCertificateSha256 $signingCertPath
    }
    else {
        $importedCertPath = Join-Path ([Environment]::GetFolderPath("ApplicationData")) "fnpack\certificates\developer.crt"
        if (Test-Path -LiteralPath $importedCertPath -PathType Leaf) {
            $expectedSigningCertSha256 = Get-PemCertificateSha256 $importedCertPath
        }
    }
}



$manifest = Get-Content -LiteralPath $manifestPath -Raw -Encoding UTF8
if ((Get-ManifestValue $manifest "appname") -ne "fnaudio") {
    throw "src/manifest appname must be fnaudio."
}
if ((Get-ManifestValue $manifest "version") -ne $version) {
    throw "VERSION and src/manifest version differ."
}
$platform = Get-ManifestValue $manifest "platform"
if (@("x86", "arm", "all") -notcontains $platform) {
    throw "src/manifest platform must be x86, arm or all; got '$platform'."
}
$serverSource = Get-Content -LiteralPath $serverPath -Raw -Encoding UTF8
Assert-Contains $serverSource "from version import APP_USER_AGENT" "src/app/server/server.py"
Assert-Contains $serverSource "server_version = APP_USER_AGENT" "src/app/server/server.py"
Assert-Contains (Get-Content -LiteralPath $versionModulePath -Raw -Encoding UTF8) 'APP_USER_AGENT = "fnAudio/%s" % APP_VERSION' "src/app/server/version.py"
$index = Get-Content -LiteralPath $indexPath -Raw -Encoding UTF8
$sourceStampedAssets = Get-StampedUiAssetPaths $index (Join-Path $sourceRoot "app\ui")

$gradle = Get-Content -LiteralPath $gradlePath -Raw -Encoding UTF8
if ($gradle -notmatch (Get-GradleVersionCodePattern)) {
    throw "android-client/app/build.gradle must define a positive integer versionCode."
}
$versionCode = [int]$Matches[1]
if ($versionCode -lt 1) {
    throw "android-client/app/build.gradle versionCode must be positive."
}
Assert-Contains $gradle "versionName `"$version`"" "android-client/app/build.gradle"

$destination = Join-Path $OutputRoot $version
New-Item -ItemType Directory -Force -Path $destination | Out-Null
$artifactName = "fnaudio-$version-fnpack.fpk"
$artifactPath = Join-Path $destination $artifactName
$publicationNames = @(
    $artifactName,
    "SHA256SUMS",
    "SOURCE_MANIFEST.sha256",
    "SOURCE_PROVENANCE.json"
)
if (-not $AllowExistingArtifact) {
    foreach ($publicationName in $publicationNames) {
        $publicationPath = Join-Path $destination $publicationName
        # A sidecar without its artifact is still a release collision. Allowing
        # the build to proceed would publish a misleading half-old/half-new
        # evidence set if a later Move-Item happened to succeed.
        if (Test-Path -LiteralPath $publicationPath) {
            throw "Release output already exists: $publicationPath. Refusing to overwrite; pass -AllowExistingArtifact only for an intentional rebuild."
        }
    }
}
# Fail before staging when release mode has no usable signing credential.
if (-not $Unsigned -and -not $signingKeyPath) {
    Assert-FnpackSigningReady $FnpackPath | Out-Null
}
if ($Unsigned) {
    Write-Warning "Unsigned debug build: the FPK will not be accepted for submission (debug only)."
}
$temporaryRoot = Join-Path ([System.IO.Path]::GetTempPath()) ("fnaudio-release-" + [guid]::NewGuid().ToString("N"))
$stageRoot = Join-Path $temporaryRoot "src"
$inspectionRoot = Join-Path $temporaryRoot "inspect"
$publishRoot = Join-Path $temporaryRoot "publish"
$publishedPaths = [System.Collections.Generic.List[string]]::new()
$publicationBackups = [System.Collections.Generic.List[object]]::new()

try {
    New-Item -ItemType Directory -Force -Path $stageRoot | Out-Null
    # Build only from the authoritative source tree, omitting local bytecode, tests, and prior packages.
    & robocopy $sourceRoot $stageRoot /E /XD tests __pycache__ /XF fnaudio.fpk *.pyc | Out-Null
    if ($LASTEXITCODE -ge 8) {
        throw "Failed to stage release source; robocopy exit code $LASTEXITCODE."
    }
    # Check the staged payload, not the source tree: only what is staged is packed.
    Assert-StagedPlatformArchitectures $stageRoot $platform

    # Stamp the staged UI with a content-derived cache key. The authoritative
    # source retains a marker so a same-version rebuild cannot ship stale JS.
    $stageUiRoot = Join-Path $stageRoot "app\ui"
    $stageIndexPath = Join-Path $stageRoot "app\ui\index.html"
    $stageIndex = Get-Content -LiteralPath $stageIndexPath -Raw -Encoding UTF8
    $stagedStampedAssets = Get-StampedUiAssetPaths $stageIndex $stageUiRoot
    if ((@($sourceStampedAssets) -join "`n") -ne (@($stagedStampedAssets) -join "`n")) {
        throw "Staged UI asset set differs from the authoritative index.html."
    }
    $assetHashInput = @($stagedStampedAssets | ForEach-Object {
        Get-Sha256Hex -Path (Join-Path $stageUiRoot ($_.Replace("/", "\")))
    }) -join ""
    # The 64-character digests above are hashed again as one string before the
    # prefix is taken. Cutting the prefix straight off the concatenation returns
    # the FIRST asset's prefix only — access_profile_loader.js — so the key stayed
    # 58a38563247b from 0.2.130 through 0.2.137 while app.css and app.js changed
    # underneath it, and a same-version rebuild could not bust a browser cache.
    $assetHashAlgorithm = [Security.Cryptography.SHA256]::Create()
    try {
        $assetHashDigest = $assetHashAlgorithm.ComputeHash([Text.Encoding]::UTF8.GetBytes($assetHashInput))
    }
    finally {
        $assetHashAlgorithm.Dispose()
    }
    $assetHash = ([BitConverter]::ToString($assetHashDigest)).Replace("-", "").Substring(0, 12).ToLowerInvariant()
    $assetBuild = "$version-$assetHash"
    $stageIndex = $stageIndex.Replace("__FNAUDIO_ASSET_BUILD__", $assetBuild)
    if ($stageIndex.Contains("__FNAUDIO_ASSET_BUILD__")) {
        throw "Unable to stamp the staged UI asset build identifier."
    }
    Set-Content -LiteralPath $stageIndexPath -Value $stageIndex -Encoding UTF8 -NoNewline
    # The FPK is built from this temporary staged tree, not directly from the
    # developer worktree. Record exact staged inputs beside the release so a
    # deleted session or an old NAS artifact can be reproduced without
    # guessing which uncommitted source files participated in the build.
    $sourceManifestLines = Get-SourceManifestLines $stageRoot
    $sourceManifestText = (($sourceManifestLines -join "`n") + "`n")
    # Keep all evidence and the package outside the final version directory
    # until every inspection below has succeeded. A failed build must not
    # leave an unvalidated artifact that blocks or misleads a later retry.
    New-Item -ItemType Directory -Force -Path $publishRoot | Out-Null
    $sourceManifestPath = Join-Path $publishRoot "SOURCE_MANIFEST.sha256"
    Set-Content -LiteralPath $sourceManifestPath -Value $sourceManifestText -Encoding ASCII -NoNewline
    $sourceManifestSha256 = Get-Sha256Hex -Path $sourceManifestPath
    $gitProvenance = Get-GitProvenance $repoRoot
    $provenancePath = Join-Path $publishRoot "SOURCE_PROVENANCE.json"
    [ordered]@{
        schema = 1
        version = $version
        generated_utc = [DateTime]::UtcNow.ToString("o")
        asset_build = $assetBuild
        staged_file_count = $sourceManifestLines.Count
        source_manifest_sha256 = $sourceManifestSha256
        fnpack_sha256 = $fnpackSha256
        signing_mode = $signingMode
        signature_status = if ($Unsigned) { "unsigned" } else { "signed" }
        signature_certificate_sha256 = ""
        publishable = (-not $Unsigned)
        signing_note = if ($Unsigned) { "UNSIGNED DEBUG BUILD - NOT FOR SUBMISSION" } else { "" }
        artifact_sha256 = ""
        git_commit = $gitProvenance.commit
        git_worktree_dirty = $gitProvenance.worktree_dirty
        git_provenance_status = $gitProvenance.status
        git_provenance_scope = ($gitProvenance.scope -join ",")
        git_tracked_edits = $gitProvenance.tracked_edits
        git_untracked_inputs = $gitProvenance.untracked_inputs
    } | ConvertTo-Json | Set-Content -LiteralPath $provenancePath -Encoding UTF8

    $fnpackBuildArgs = @("build", "--directory", $stageRoot)
    if ($Unsigned) {
        $fnpackBuildArgs += "--nosign"
    }
    elseif ($signingKeyPath) {
        $fnpackBuildArgs += @("--key", $signingKeyPath, "--cert", $signingCertPath)
    }
    Push-Location -LiteralPath $stageRoot
    try {
        & $FnpackPath @fnpackBuildArgs
        if ($LASTEXITCODE -ne 0) {
            throw "fnpack build failed with exit code $LASTEXITCODE."
        }
    }
    finally {
        Pop-Location
    }
    $builtPackage = Join-Path $stageRoot "fnaudio.fpk"
    if (-not (Test-Path -LiteralPath $builtPackage)) {
        throw "fnpack completed without producing $builtPackage."
    }
    # Keep generated packages within the App Center remote-package limit
    # before copying, unpacking, or hashing the artifact for provenance.
    if ((Get-Item -LiteralPath $builtPackage).Length -gt 10GB) {
        throw "Built FPK exceeds the 10 GiB artifact limit."
    }
    # Keep fnpack as the sole FPK producer. fnOS validates details of its
    # gzip container that must not be changed by a secondary archiver.
    $temporaryArtifactPath = Join-Path $publishRoot $artifactName
    Copy-Item -LiteralPath $builtPackage -Destination $temporaryArtifactPath

    New-Item -ItemType Directory -Force -Path $inspectionRoot | Out-Null
    tar -xf $temporaryArtifactPath -C $inspectionRoot
    if ($LASTEXITCODE -ne 0) {
        throw "Unable to inspect the built FPK with tar; exit code $LASTEXITCODE."
    }
    $requiredCommands = @(
        "config_callback",
        "config_init",
        "install_callback",
        "install_init",
        "main",
        "uninstall_callback",
        "uninstall_init",
        "upgrade_callback",
        "upgrade_init"
    )
    foreach ($commandName in $requiredCommands) {
        $commandPath = Join-Path $inspectionRoot "cmd\$commandName"
        Assert-NonEmptyFile $commandPath "Packaged lifecycle command '$commandName'"
        $commandText = Get-Content -LiteralPath $commandPath -Raw -Encoding UTF8
        if (-not $commandText.StartsWith("#!/bin/bash")) {
            throw "Packaged lifecycle command '$commandName' does not start with #!/bin/bash."
        }
    }
    $packageHeader = New-Object byte[] 2
    $packageStream = [System.IO.File]::OpenRead($temporaryArtifactPath)
    try {
        $packageHeaderRead = $packageStream.Read($packageHeader, 0, $packageHeader.Length)
    }
    finally {
        $packageStream.Dispose()
    }
    if ($packageHeaderRead -lt 2 -or $packageHeader[0] -ne 0x1f -or $packageHeader[1] -ne 0x8b) {
        throw "Packaged FPK must retain the gzip container required by fnOS."
    }

    if ($Unsigned) {
        Assert-PackagedUnsigned $inspectionRoot
    }
    else {
        $packagedCertSha256 = Assert-PackagedSignature $inspectionRoot $expectedSigningCertSha256
    }
    $privilegePath = Join-Path $inspectionRoot "config\privilege"
    Read-JsonFile $privilegePath "Packaged privilege config" | Out-Null
    Assert-PackagedPrivilege $privilegePath
    $resourcePath = Join-Path $inspectionRoot "config\resource"
    $resource = Read-JsonFile $resourcePath "Packaged resource config"
    $shareNames = @($resource.'data-share'.shares | ForEach-Object { $_.name })
    foreach ($requiredShare in @("fnaudio/music", "fnaudio/data")) {
        if ($shareNames -notcontains $requiredShare) {
            throw "Packaged config/resource is missing data share '$requiredShare'."
        }
    }

    $wizardRequirements = @{
        "install" = @("wizard_server_port")
        "config" = @("wizard_server_port")
        "uninstall" = @("wizard_uninstall_mode")
    }
    foreach ($wizardName in $wizardRequirements.Keys) {
        $wizardPath = Join-Path $inspectionRoot "wizard\$wizardName"
        $wizard = Read-JsonFile $wizardPath "Packaged '$wizardName' wizard"
        if ($wizardName -ne "config" -and @($wizard).Count -eq 0) {
            throw "Packaged '$wizardName' wizard has no steps."
        }
        $wizardFields = @($wizard | ForEach-Object { $_.items } | ForEach-Object { $_.field })
        if ($wizardName -eq "install" -and $wizardFields -contains "wizard_library_path") {
            throw "Packaged install wizard must configure music directories after installation."
        }
        foreach ($requiredField in $wizardRequirements[$wizardName]) {
            if ($wizardFields -notcontains $requiredField) {
                throw "Packaged '$wizardName' wizard is missing field '$requiredField'."
            }
        }
    }

    $packagedManifest = Get-Content -LiteralPath (Join-Path $inspectionRoot "manifest") -Raw -Encoding UTF8
    if ((Get-ManifestValue $packagedManifest "version") -ne $version) {
        throw "Packaged manifest version differs from VERSION."
    }

    # The package must carry the identity the source declares.  Comparing against
    # $manifest instead of literals keeps src/manifest the single source of truth, so
    # an identity change is made in exactly one place and every tree is still pinned.
    foreach ($identityKey in @("appname", "platform", "developer", "publisher", "maintainer", "distributor")) {
        if ((Get-ManifestValue $packagedManifest $identityKey) -ne (Get-ManifestValue $manifest $identityKey)) {
            throw "Packaged manifest '$identityKey' differs from src/manifest."
        }
    }
    # install_type decides the install partition, so the package has to carry the same
    # declaration the source tree makes, in whichever shape the packager rewrites it to.
    Assert-PackagedInstallTarget $manifest $packagedManifest
    $payload = Join-Path $inspectionRoot "app.tgz"
    if (-not (Test-Path -LiteralPath $payload)) {
        throw "FPK payload app.tgz is missing."
    }
    $payloadRoot = Join-Path $inspectionRoot "app"
    New-Item -ItemType Directory -Force -Path $payloadRoot | Out-Null
    tar -xf $payload -C $payloadRoot
    if ($LASTEXITCODE -ne 0) {
        throw "Unable to inspect the packaged app payload with tar; exit code $LASTEXITCODE."
    }
    foreach ($payloadRelativePath in @(
        "server\server.py",
        "server\version.py",
        "ui\index.html",
        "ui\index.cgi",
        "ui\cgi_proxy.py",
        "ui\config",
        "ui\service_port.json",
        "target\bin\mpd"
    )) {
        Assert-NonEmptyFile (Join-Path $payloadRoot $payloadRelativePath) "Packaged app payload"
    }
    $packagedServer = Get-Content -LiteralPath (Join-Path $payloadRoot "server\server.py") -Raw -Encoding UTF8
    Assert-Contains $packagedServer "server_version = APP_USER_AGENT" "packaged server/server.py"
    Assert-Contains (Get-Content -LiteralPath (Join-Path $payloadRoot "server\version.py") -Raw -Encoding UTF8) 'APP_USER_AGENT = "fnAudio/%s" % APP_VERSION' "packaged server/version.py"
    $packagedIndex = Get-Content -LiteralPath (Join-Path $payloadRoot "ui\index.html") -Raw -Encoding UTF8
    foreach ($assetRelativePath in $stagedStampedAssets) {
        Assert-NonEmptyFile (Join-Path $payloadRoot ("ui\" + $assetRelativePath.Replace("/", "\"))) "Packaged stamped UI asset '$assetRelativePath'"
        Assert-Contains $packagedIndex "${assetRelativePath}?v=$assetBuild" "packaged ui/index.html"
    }
    if (Test-Path -LiteralPath (Join-Path $payloadRoot "tests")) {
        throw "FPK payload unexpectedly contains test sources."
    }
    if (Get-ChildItem -LiteralPath $payloadRoot -Recurse -Filter "*.pyc" -Force | Select-Object -First 1) {
        throw "FPK payload unexpectedly contains Python bytecode."
    }

    $sha256 = Get-Sha256Hex -Path $temporaryArtifactPath
    $shaPath = Join-Path $publishRoot "SHA256SUMS"
    "$sha256  $artifactName" | Set-Content -LiteralPath $shaPath -Encoding ASCII
    if ((Get-Content -LiteralPath $shaPath -Raw -Encoding ASCII).Trim() -ne "$sha256  $artifactName") {
        throw "Release SHA256SUMS does not match the final FPK."
    }
    $provenance = Read-JsonFile $provenancePath "Release source provenance"
    $provenance.artifact_sha256 = $sha256
    if (-not $Unsigned) {
        $provenance.signature_certificate_sha256 = $packagedCertSha256
    }
    $provenance | ConvertTo-Json | Set-Content -LiteralPath $provenancePath -Encoding UTF8
    Assert-NonEmptyFile $sourceManifestPath "Release source manifest"
    $provenance = Read-JsonFile $provenancePath "Release source provenance"
    if ([int]$provenance.schema -ne 1 -or $provenance.version -ne $version -or [int]$provenance.staged_file_count -lt 1) {
        throw "Release source provenance is incomplete or has the wrong version."
    }
    if ($provenance.source_manifest_sha256 -ne $sourceManifestSha256) {
        throw "Release source provenance does not match the staged source manifest."
    }
    if ([string]$provenance.fnpack_sha256 -notmatch '^[A-F0-9]{64}$') {
        throw "Release source provenance is missing a valid fnpack SHA-256."
    }
    $expectedSignatureStatus = if ($Unsigned) { "unsigned" } else { "signed" }
    if ([string]$provenance.signing_mode -ne $signingMode -or [string]$provenance.signature_status -ne $expectedSignatureStatus) {
        throw "Release source provenance signing fields do not match the build mode."
    }
    if ($Unsigned) {
        if ($provenance.publishable -eq $true -or [string]$provenance.signing_note -ne "UNSIGNED DEBUG BUILD - NOT FOR SUBMISSION") {
            throw "Unsigned debug provenance must be marked not publishable."
        }
    }
    elseif ([string]$provenance.signature_certificate_sha256 -notmatch '^[A-F0-9]{64}$' -or [string]$provenance.publishable -ne $true) {
        throw "Signed release provenance is missing its signature certificate digest."
    }
    if ([string]$provenance.artifact_sha256 -notmatch '^[A-F0-9]{64}$' -or $provenance.artifact_sha256 -ne $sha256) {
        throw "Release source provenance does not match the final FPK SHA-256."
    }
    if ([string]$provenance.git_provenance_status -notin @("clean", "dirty", "commit_only", "unavailable")) {
        throw "Release source provenance has an invalid Git provenance status."
    }
    # Publish only after package structure, payload, checksum, and provenance
    # have all been verified in the isolated temporary directory.
    if ($AllowExistingArtifact) {
        $backupRoot = Join-Path $temporaryRoot "previous-publication"
        New-Item -ItemType Directory -Force -Path $backupRoot | Out-Null
        foreach ($publicationName in $publicationNames) {
            $existingPath = Join-Path $destination $publicationName
            if (Test-Path -LiteralPath $existingPath) {
                $backupPath = Join-Path $backupRoot $publicationName
                Copy-Item -LiteralPath $existingPath -Destination $backupPath -Force
                $publicationBackups.Add([pscustomobject]@{
                    Original = $existingPath
                    Backup = $backupPath
                })
            }
        }
    }
    Move-Item -LiteralPath $temporaryArtifactPath -Destination $artifactPath -Force
    $publishedPaths.Add($artifactPath)
    $publishedManifestPath = Join-Path $destination "SOURCE_MANIFEST.sha256"
    $publishedShaPath = Join-Path $destination "SHA256SUMS"
    $publishedProvenancePath = Join-Path $destination "SOURCE_PROVENANCE.json"
    Move-Item -LiteralPath $sourceManifestPath -Destination $publishedManifestPath -Force
    $publishedPaths.Add($publishedManifestPath)
    Move-Item -LiteralPath $shaPath -Destination $publishedShaPath -Force
    $publishedPaths.Add($publishedShaPath)
    Move-Item -LiteralPath $provenancePath -Destination $publishedProvenancePath -Force
    $publishedPaths.Add($publishedProvenancePath)
    [pscustomobject]@{
        Version = $version
        Artifact = $artifactPath
        SHA256 = $sha256
        SigningMode = $signingMode
        SignatureStatus = if ($Unsigned) { "unsigned-debug-only" } else { "signed" }
        SourceManifest = $publishedManifestPath
        Provenance = $publishedProvenancePath
        Validated = $true
    } | Format-List
}
catch {
    # With the normal collision policy these paths did not exist before this
    # build. Remove only files moved by this invocation so a failed publish
    # cannot leave an artifact that blocks a clean retry or misleads recovery.
    if ($publishedPaths) {
        foreach ($publishedPath in $publishedPaths) {
            Remove-Item -LiteralPath $publishedPath -Force -ErrorAction SilentlyContinue
        }
    }
    if ($publicationBackups) {
        foreach ($publicationBackup in $publicationBackups) {
            Copy-Item -LiteralPath $publicationBackup.Backup -Destination $publicationBackup.Original -Force -ErrorAction SilentlyContinue
        }
    }
    throw
}
finally {
    if ($KeepStage) {
        Write-Host "Retained temporary release stage: $temporaryRoot"
    }
    elseif (Test-Path -LiteralPath $temporaryRoot) {
        Remove-Item -LiteralPath $temporaryRoot -Recurse -Force
    }
}
