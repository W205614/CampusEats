$ErrorActionPreference = 'Stop'
$root = (Resolve-Path (Join-Path $PSScriptRoot '../..')).Path
$compose = Get-Content -LiteralPath (Join-Path $root 'compose.production.yaml') -Raw
$image = [regex]::Match($compose, '\$\{PROMETHEUS_IMAGE:-([^}]+)\}').Groups[1].Value
if ($image -notmatch '@sha256:[a-f0-9]{64}$') { throw 'Production Prometheus image must be pinned.' }
$rules = Join-Path $root 'deploy/production/monitoring'
$dockerArgs = @('run', '--rm', '--network', 'none', '--mount', "type=bind,src=$rules,dst=/rules,readonly", '--workdir', '/rules', '--entrypoint', '/bin/promtool', $image)
& docker @dockerArgs check rules alerts.yml
if ($LASTEXITCODE -ne 0) { throw 'Prometheus rules failed validation.' }
& docker @dockerArgs test rules alerts.test.yml
if ($LASTEXITCODE -ne 0) { throw 'Prometheus rule behavior regression failed.' }
