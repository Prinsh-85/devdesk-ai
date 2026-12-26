param(
    [switch]$StopInfra
)

$ErrorActionPreference = "Continue"

$repoRoot = (Resolve-Path (Join-Path $PSScriptRoot "..")).Path
$composeFile = Join-Path $repoRoot "infrastructure\docker-compose.yml"
$envFile = Join-Path $repoRoot "infrastructure\.env"
$pidsFile = Join-Path $repoRoot ".logs\pids.json"

if (Test-Path $pidsFile) {
    $raw = Get-Content -Path $pidsFile -Raw
    if ($raw -and $raw.Trim()) {
        $entries = $raw | ConvertFrom-Json
        if ($entries -isnot [System.Array]) {
            $entries = @($entries)
        }
        foreach ($entry in $entries) {
            if ($entry.pid) {
                $proc = Get-Process -Id $entry.pid -ErrorAction SilentlyContinue
                if ($proc) {
                    Write-Host "Stopping $($entry.name) (PID $($entry.pid))..." -ForegroundColor Yellow
                    & taskkill /PID $entry.pid /T /F *> $null
                }
            }
        }
    }
    Remove-Item -Path $pidsFile -Force -ErrorAction SilentlyContinue
    Write-Host "All managed DevDesk application processes stopped." -ForegroundColor Green
} else {
    Write-Host "No .logs\pids.json file found; no tracked local processes to stop." -ForegroundColor DarkYellow
}

if ($StopInfra) {
    Write-Host "Stopping Docker infrastructure containers..." -ForegroundColor Cyan
    & docker compose --env-file $envFile -f $composeFile stop postgres kafka minio redis
}
