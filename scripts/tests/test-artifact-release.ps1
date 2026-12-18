# Real release orchestration, permission checks and environment writes; external services are isolated fixtures.
$ErrorActionPreference = 'Stop'
$scriptsDir = Split-Path $PSScriptRoot -Parent
$root = Split-Path $scriptsDir -Parent
. (Join-Path $scriptsDir 'secure-files.ps1')
. (Join-Path $scriptsDir 'release-bundle.ps1')
. (Join-Path $PSScriptRoot 'oci-image-fixture.ps1')
$fixture = New-SecureDirectory -Path (Join-Path $root ('.local/artifact-release-test-' + [guid]::NewGuid().ToString('N')))
$fixtureScripts = New-SecureDirectory -Path (Join-Path $fixture 'scripts')
foreach ($name in @('release.ps1', 'release-bundle.ps1', 'image-identity.ps1', 'secure-files.ps1', 'operations-lock.ps1')) {
  Copy-Item -LiteralPath (Join-Path $scriptsDir $name) -Destination $fixtureScripts
}
# Only the GitHub network boundary is replaced; actual source/run/file hashes stay enforced.
Add-Content -LiteralPath (Join-Path $fixtureScripts 'release-bundle.ps1') -Value @'
function Confirm-ReleaseWorkflow {param($SourceSha,$RunId,$RunAttempt);if($SourceSha -cne ('a'*40) -or $RunId -cne '12345' -or $RunAttempt -ne 1){throw 'Unexpected workflow request.'}}
'@
@'
. (Join-Path $PSScriptRoot 'secure-files.ps1')
function Write-OperationsJson {param($Path,$Value);[void][IO.Directory]::CreateDirectory((Split-Path $Path -Parent));[IO.File]::WriteAllText($Path,($Value | ConvertTo-Json -Depth 12))}
function Read-ReleaseSchema {param($ComposeArguments);return @{version=1;fingerprint='fixture'}}
'@ | Set-Content -LiteralPath (Join-Path $fixtureScripts 'operations-support.ps1')
@'
param($ProjectName,$Destination,$EnvFile,$OperationToken)
if($global:artifactFixtureRunning.server -or $global:artifactFixtureRunning.web){throw 'Backup observed an open writer.'}
if($global:artifactFixtureCase -eq 'backup-failed'){throw 'Injected independent restore failure.'}
[void][IO.Directory]::CreateDirectory($Destination)
'{}' | Set-Content -LiteralPath (Join-Path $Destination 'verified.json')
$hash=if($Destination -like '*current-artifact-*' -and $global:artifactFixtureCase -eq 'upload-changed'){'f'*64}else{'e'*64}
@(@{path='uploads/example.png';bytes=3;sha256=$hash}) | ConvertTo-Json -AsArray | Set-Content -LiteralPath (Join-Path $Destination 'sha256.json')
'@ | Set-Content -LiteralPath (Join-Path $fixtureScripts 'safe-backup.ps1')
@'
param($ProjectName,$EnvFile,$OutputPath,$CompareManifest)
if(!$CompareManifest -and $global:artifactFixtureCase -in @('capture-failed','capture-failed-stopped')){throw 'Injected pre-migration data capture failure.'}
if($CompareManifest -and ($global:artifactFixtureRunning.web -or $global:artifactFixtureTasksEnabled)){throw 'Historical comparison observed open Web or active jobs.'}
if($CompareManifest -and $global:artifactFixtureCase -eq 'data-changed'){throw 'Injected original data change.'}
'{}' | Set-Content -LiteralPath $OutputPath
'@ | Set-Content -LiteralPath (Join-Path $fixtureScripts 'platform-data-manifest.ps1')
$migration = New-SecureDirectory -Path (Join-Path $fixture 'campuseats-server/src/main/resources/db/migration')
'-- fixture' | Set-Content -LiteralPath (Join-Path $migration 'V1__fixture.sql')
$bundle = New-SecureDirectory -Path (Join-Path $fixture '.local/bundle')
New-SecureDirectory -Path (Join-Path $bundle 'security') | Out-Null
$sha = 'a' * 40
$images = @(New-ReleaseOciFixture -Path (Join-Path $bundle 'application-images.tar') -SourceSha $sha -Services @('mysql', 'redis', 'server', 'web'))
$global:artifactFixtureImages = @{}
foreach ($image in $images) {
  $global:artifactFixtureImages[$image.service] = $image
}
@($images | ForEach-Object { @{service = $_.service; status = 'passed'; imageId = $_.sourceRuntimeId } }) | ConvertTo-Json -AsArray | Set-Content -LiteralPath (Join-Path $bundle 'security/summary.json')
'{}' | Set-Content -LiteralPath (Join-Path $bundle 'security/server-runtime-sbom.cdx.json')
$files = @(Get-ChildItem -LiteralPath $bundle -Recurse -File | ForEach-Object { @{path = [IO.Path]::GetRelativePath($bundle, $_.FullName).Replace('\', '/'); bytes = $_.Length; sha256 = (Get-FileHash -LiteralPath $_.FullName).Hash } })
$migrationHash = Get-ReleaseMigrationHash -Path (Join-Path $migration 'V1__fixture.sql')
$manifest = @{schemaVersion = 4; imageIdentityFormat = 'oci-uncompressed-v1'; repository = 'WangJinyangX/CampusEats'; sourceSha = $sha; runId = '12345'; runAttempt = 1; platform = 'linux/amd64'; archive = 'application-images.tar'; images = $images; files = $files; migrationHashFormat = 'utf8-lf-v1'; migrations = @(@{name = 'V1__fixture.sql'; version = 1; sha256 = $migrationHash }) }
$manifest | ConvertTo-Json -Depth 12 | Set-Content -LiteralPath (Join-Path $bundle 'release-manifest.json')
$hash = (Get-FileHash -LiteralPath (Join-Path $bundle 'release-manifest.json')).Hash
function global:docker {
  $global:LASTEXITCODE = 0
  $a = @($args)
  if ($a[0] -eq 'image' -and $a[1] -eq 'load') {
    $global:artifactFixtureLoads++
    return
  }
  if ($a[0] -eq 'image' -and $a[1] -eq 'inspect') {
    if ($a[2] -notmatch '^campuseats-(mysql|redis|server|web):') { throw 'Unexpected fixture image.' }
    $kind = $Matches[1]
    $image = $global:artifactFixtureImages[$kind]
    $runtimeId = if ($global:artifactFixtureCase -eq 'init-classic') {
      $image.configDigest
    } else {
      $image.platformManifestDigest
    }
    @{Id = $runtimeId; Os = 'linux'; Architecture = 'amd64'; Config = @{Labels = @{'org.opencontainers.image.revision' = ('a' * 40) } }; RootFS = @{Type = 'layers'; Layers = @($image.diffIds) } } | ConvertTo-Json -Depth 5 -AsArray
    return
  }
  if ($a[0] -eq 'volume') {
    if ($global:artifactFixtureCase -eq 'volume-exists') { return 'owned-existing-volume' }
    if ($global:artifactFixtureCase -eq 'unlabeled-volume-exists' -and $a -notcontains '--filter') {
      return 'isolated-fixture-uploads'
    }
    return
  }
  if ($a[0] -eq 'inspect') {
    $service = $a[-1] -replace '-container$', ''
    if ($a[2] -ceq '{{json .}}') {
      $image = $global:artifactFixtureImages[$service]
      $runtimeId = if ($global:artifactFixtureCase -eq 'init-classic') {
        $image.configDigest
      } else {
        $image.platformManifestDigest
      }
      $containerId = if (($global:artifactFixtureCase -eq 'container-substitution' -and $service -in @('server', 'web')) -or $global:artifactFixtureCase -eq ($service + '-substitution')) {
        'sha256:' + ('f' * 64)
      } else {
        $runtimeId
      }
      $configuredId = if ($global:artifactFixtureCase -eq 'container-tag' -and $service -in @('server', 'web')) {
        $image.reference
      } else {
        $runtimeId
      }
      @{Image = $containerId; Config = @{Image = $configuredId } } | ConvertTo-Json -Depth 4
      return
    }
    if ($a[2] -like '*TASKS_ENABLED=false*') {
      if (!$global:artifactFixtureTasksEnabled) {
        return 'disabled'
      }
      return ''
    }
    if ($a[2] -like '*Mounts*') {
      $name = if ($global:artifactFixtureCase -eq 'mount-changed' -and $global:artifactFixtureCandidateStarts -gt 0) {
        'incorrect-uploads'
      } else {
        'original-uploads'
      }
      @(@{Type = 'volume'; Name = $name; Source = ('/var/lib/docker/volumes/' + $name + '/_data'); Destination = '/app/uploads' }) | ConvertTo-Json -AsArray
      return
    }
    if ($a[2] -like '*State.Running*') {
      return $global:artifactFixtureRunning[$service].ToString().ToLowerInvariant()
    }
    if ($a[2] -like '*Image*') {
      $image = $global:artifactFixtureImages[$service]
      if ($global:artifactFixtureCase -eq 'init-classic') { return $image.configDigest }
      return $image.platformManifestDigest
    }
    throw 'Unexpected fixture inspection.'
  }
  if ($a -contains 'config') {
    if ($a -contains '--format') {
      @{volumes = @{mysql = @{name = 'isolated-fixture-mysql' }; redis = @{name = 'isolated-fixture-redis' }; uploads = @{name = 'isolated-fixture-uploads' } }; services = @{web = @{ports = @(@{published = '28087' }) } } } | ConvertTo-Json -Depth 6
    }
    return
  }
  if ($a -contains 'ps') {
    $service = $a[-1]
    if ($service -in @('mysql', 'redis', 'server', 'web')) { return $service + '-container' }
    if (!$global:artifactFixtureCase.StartsWith('init') -and $global:artifactFixtureCase -notin @('volume-exists', 'unlabeled-volume-exists')) {
      return @('mysql-container', 'redis-container', 'server-container', 'web-container')
    }
    return
  }
  if ($a -contains 'stop' -or $a -contains 'start') {
    foreach ($service in @('mysql', 'redis', 'server', 'web')) {
      if ($a -contains $service) {
        $global:artifactFixtureRunning[$service] = ($a -contains 'start')
      }
    }
    return
  }
  if ($a -contains 'up') {
    if ($a -contains '--no-deps') {
      if ($a -notcontains '--no-build') { throw 'Artifact release attempted a rebuild.' }
      $global:artifactFixtureCandidateStarts++
      $gate = @($a | Where-Object { $_ -like '*migration-gate.json' })
      if ($gate.Count) {
        $definition = Get-Content -LiteralPath $gate[0] -Raw | ConvertFrom-Json
        if ($a -contains 'web' -or $definition.services.server.environment.TASKS_ENABLED -cne 'false') {
          throw 'Migration stage enabled traffic or tasks.'
        }
        $global:artifactFixtureTasksEnabled = $false
      } else { $global:artifactFixtureTasksEnabled = $true }
      foreach ($service in @('server', 'web')) {
        if ($a -contains $service) {
          $global:artifactFixtureRunning[$service] = $true
        }
      }
    } else {
      $global:artifactFixtureRunning.mysql = $true
      $global:artifactFixtureRunning.redis = $true
    }
    return
  }
  throw 'Unexpected Docker mutation in artifact release.'
}
try {
  foreach ($case in @('init-success', 'init-classic', 'volume-exists', 'unlabeled-volume-exists', 'backup-failed', 'capture-failed', 'capture-failed-stopped', 'data-changed', 'upload-changed', 'mount-changed', 'container-substitution', 'container-tag', 'mysql-substitution', 'redis-substitution', 'daily-success')) {
    $global:artifactFixtureCase = $case
    $global:artifactFixtureLoads = 0
    $global:artifactFixtureCandidateStarts = 0
    $global:artifactFixtureRunning = @{mysql = $true; redis = $true; server = $true; web = $true }
    if ($case.StartsWith('init') -or $case -eq 'capture-failed-stopped') {
      $global:artifactFixtureRunning.server = $false
      $global:artifactFixtureRunning.web = $false
    }
    $global:artifactFixtureTasksEnabled = $true
    $envPath = Join-Path $fixture '.env'
    Write-SecureTextFile -Path $envPath -Content "MYSQL_PASSWORD=fixture-only`nWEB_PORT=28087`n"
    $originalConfig = [IO.File]::ReadAllText($envPath)
    $failed = $false
    try {
      & (Join-Path $fixtureScripts 'release.ps1') -BundleDirectory $bundle -ExpectedSourceSha $sha -ExpectedRunId '12345' -ExpectedManifestSha256 $hash -ProjectName 'campuseats-improvement-artifactfixture' -EnvFile $envPath -Initialize:($case.StartsWith('init') -or $case -in @('volume-exists', 'unlabeled-volume-exists'))
    } catch {
      $failed = $true
    }
    if ($failed -ne ($case -in @('volume-exists', 'unlabeled-volume-exists', 'backup-failed', 'capture-failed', 'capture-failed-stopped', 'data-changed', 'upload-changed', 'mount-changed', 'container-substitution', 'container-tag', 'mysql-substitution', 'redis-substitution'))) {
      throw "Unexpected artifact release result: $case"
    }
    if ($case -in @('volume-exists', 'unlabeled-volume-exists') -and ($global:artifactFixtureLoads -or $global:artifactFixtureCandidateStarts)) {
      throw 'Initialization reused old or unlabeled volumes.'
    }
    if ($case -in @('mysql-substitution', 'redis-substitution') -and ($global:artifactFixtureCandidateStarts -or !$global:artifactFixtureRunning.server -or !$global:artifactFixtureRunning.web)) {
      throw 'Dependency substitution changed the existing writer state.'
    }
    if ($case -eq 'backup-failed' -and ($global:artifactFixtureCandidateStarts -or !$global:artifactFixtureRunning.server -or !$global:artifactFixtureRunning.web)) {
      throw 'Backup failure crossed the migration gate or failed to request original writer restoration.'
    }
    if ($case -in @('capture-failed', 'capture-failed-stopped')) {
      $expectedRunning = $case -eq 'capture-failed'
      if ($global:artifactFixtureCandidateStarts -or $global:artifactFixtureRunning.server -ne $expectedRunning -or $global:artifactFixtureRunning.web -ne $expectedRunning -or [IO.File]::ReadAllText($envPath) -cne $originalConfig) {
        throw 'Pre-migration capture failure changed writer state, configuration or started a candidate.'
      }
      $records = @(Get-ChildItem -LiteralPath (Join-Path $fixture '.local/releases') -Filter release.json -Recurse | ForEach-Object { Get-Content -LiteralPath $_.FullName -Raw | ConvertFrom-Json } | Where-Object outcome -EQ 'capture_failed')
      if (!$records.Count -or @($records | Where-Object { !$_.beforeBackup -or !$_.completedAt -or !(Test-Path -LiteralPath (Join-Path $_.beforeBackup 'verified.json')) }).Count) {
        throw 'Pre-migration capture failure lost its failure receipt or verified recovery reference.'
      }
    }
    if ($case -in @('data-changed', 'upload-changed', 'mount-changed', 'container-substitution', 'container-tag') -and ($global:artifactFixtureRunning.server -or $global:artifactFixtureRunning.web -or $global:artifactFixtureCandidateStarts -ne 1)) {
      throw 'Failed post-migration data/upload/mount verification opened traffic.'
    }
    if ($case -eq 'daily-success') {
      $config = [IO.File]::ReadAllText($envPath)
      if ($config -notmatch ('SERVER_IMAGE=campuseats-server:sha-' + $sha) -or !$config.Contains('MYSQL_IMAGE=' + $global:artifactFixtureImages.mysql.platformManifestDigest) -or !$config.Contains('REDIS_IMAGE=' + $global:artifactFixtureImages.redis.platformManifestDigest) -or !(Test-Path -LiteralPath (Join-Path $fixture '.local/backups/LATEST.json')) -or $global:artifactFixtureCandidateStarts -ne 2 -or !$global:artifactFixtureTasksEnabled) {
        throw 'Successful artifact release did not persist image/recovery references and restore tasks.'
      }
    }
  }
  Write-Host 'Artifact release orchestration: fresh isolation, backup/capture gates, original writer state, failure receipts, failed-data pause and immutable references passed.'
} finally {
  Remove-Item Function:\docker -ErrorAction SilentlyContinue
  Remove-Variable artifactFixtureCase, artifactFixtureLoads, artifactFixtureCandidateStarts, artifactFixtureRunning, artifactFixtureTasksEnabled, artifactFixtureImages -Scope Global -ErrorAction SilentlyContinue
}
