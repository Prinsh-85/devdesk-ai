param(
    [switch]$SkipInfra,
    [switch]$SkipBuild,
    [switch]$Rebuild,
    [switch]$NoFrontend
)

$ErrorActionPreference = "Stop"

$repoRoot = (Resolve-Path (Join-Path $PSScriptRoot "..")).Path
$infraDir = Join-Path $repoRoot "infrastructure"
$composeFile = Join-Path $infraDir "docker-compose.yml"
$envFile = Join-Path $infraDir ".env"
$logsDir = Join-Path $repoRoot ".logs"
$pidsFile = Join-Path $logsDir "pids.json"

if (-not (Test-Path $envFile)) {
    throw "Missing $envFile. Copy infrastructure\.env.example to infrastructure\.env and fill in your credentials first."
}

New-Item -ItemType Directory -Path $logsDir -Force | Out-Null

function Resolve-JavaExe {
    if ($env:JAVA_HOME -and (Test-Path (Join-Path $env:JAVA_HOME "bin\java.exe"))) {
        return (Join-Path $env:JAVA_HOME "bin\java.exe")
    }
    $cmd = Get-Command java -ErrorAction SilentlyContinue
    if ($cmd) {
        return $cmd.Source
    }
    throw "Java 21 not found. Set JAVA_HOME or add java.exe to PATH."
}

function Test-TcpPort {
    param([string]$HostName = "127.0.0.1", [int]$Port)
    $client = New-Object System.Net.Sockets.TcpClient
    try {
        $iar = $client.BeginConnect($HostName, $Port, $null, $null)
        $connected = $iar.AsyncWaitHandle.WaitOne(1000, $false)
        if (-not $connected) { return $false }
        $client.EndConnect($iar)
        return $true
    } catch {
        return $false
    } finally {
        $client.Dispose()
    }
}

function Wait-HttpReady {
    param([string]$Url, [string]$Name, [int]$TimeoutSeconds = 90)
    $deadline = (Get-Date).AddSeconds($TimeoutSeconds)
    Write-Host "Waiting for $Name ($Url)..." -ForegroundColor Cyan
    while ((Get-Date) -lt $deadline) {
        try {
            $resp = Invoke-WebRequest -Uri $Url -UseBasicParsing -TimeoutSec 3
            if ($resp.StatusCode -ge 200 -and $resp.StatusCode -lt 500) {
                Write-Host "  [OK] $Name is ready." -ForegroundColor Green
                return
            }
        } catch {
            # Not ready yet
        }
        Start-Sleep -Seconds 2
    }
    throw "$Name did not become ready within ${TimeoutSeconds}s. Check logs in $logsDir."
}

function Wait-ContainerCommand {
    param([string]$Container, [string[]]$Cmd, [string]$Label, [int]$TimeoutSeconds = 60)
    $deadline = (Get-Date).AddSeconds($TimeoutSeconds)
    Write-Host "Waiting for $Label..." -ForegroundColor Cyan
    while ((Get-Date) -lt $deadline) {
        & docker exec $Container @Cmd *> $null
        if ($LASTEXITCODE -eq 0) {
            Write-Host "  [OK] $Label is ready." -ForegroundColor Green
            return
        }
        Start-Sleep -Seconds 2
    }
    throw "$Label did not become ready within ${TimeoutSeconds}s."
}

function Get-ServiceJar {
    param([string]$ServiceName)
    $serviceDir = Join-Path $repoRoot ("backend\" + $ServiceName)
    $targetDir = Join-Path $serviceDir "target"
    $existingJar = Get-ChildItem -Path $targetDir -Filter "*.jar" -ErrorAction SilentlyContinue |
        Where-Object { $_.Name -notlike "*.original" } |
        Select-Object -First 1

    $needsBuild = $false
    if ($Rebuild) {
        $needsBuild = $true
    } elseif (-not $SkipBuild) {
        if (-not $existingJar) {
            $needsBuild = $true
        } else {
            $srcDir = Join-Path $serviceDir "src"
            $pomFile = Join-Path $serviceDir "pom.xml"
            $latestSource = Get-ChildItem -Path $srcDir -Recurse -File -ErrorAction SilentlyContinue |
                Sort-Object LastWriteTimeUtc -Descending | Select-Object -First 1
            $pomTime = (Get-Item $pomFile).LastWriteTimeUtc
            if (($latestSource -and $latestSource.LastWriteTimeUtc -gt $existingJar.LastWriteTimeUtc) -or ($pomTime -gt $existingJar.LastWriteTimeUtc)) {
                $needsBuild = $true
            }
        }
    }

    if ($needsBuild) {
        Write-Host "Building $ServiceName..." -ForegroundColor Yellow
        $mvnw = Join-Path $serviceDir "mvnw.cmd"
        Push-Location $serviceDir
        try {
            & $mvnw -B -DskipTests package
            if ($LASTEXITCODE -ne 0) {
                throw "Maven build failed for $ServiceName"
            }
        } finally {
            Pop-Location
        }
        $existingJar = Get-ChildItem -Path $targetDir -Filter "*.jar" -ErrorAction SilentlyContinue |
            Where-Object { $_.Name -notlike "*.original" } |
            Select-Object -First 1
    }

    if (-not $existingJar) {
        throw "No executable jar found for $ServiceName in $targetDir. Run without -SkipBuild."
    }
    return $existingJar.FullName
}

$javaExe = Resolve-JavaExe

if (-not $SkipInfra) {
    Write-Host "Starting infrastructure containers (postgres, kafka, minio, redis)..." -ForegroundColor Cyan
    & docker compose --env-file $envFile -f $composeFile up -d postgres kafka minio redis
    if ($LASTEXITCODE -ne 0) {
        throw "Failed to start Docker infrastructure."
    }

    Wait-ContainerCommand -Container "devdesk-postgres" -Cmd @("pg_isready", "-U", "devdesk_user", "-d", "devdesk_db") -Label "PostgreSQL (5432)"
    Wait-ContainerCommand -Container "devdesk-redis" -Cmd @("redis-cli", "ping") -Label "Redis (6379)"
}

$startedProcesses = New-Object System.Collections.Generic.List[object]

function Start-ManagedService {
    param([string]$Name, [int]$Port)

    if (Test-TcpPort -Port $Port) {
        Write-Host "  [SKIP] $Name already listening on port $Port." -ForegroundColor DarkYellow
        return
    }

    $jarPath = Get-ServiceJar -ServiceName $Name
    $outLog = Join-Path $logsDir "$Name.out.log"
    $errLog = Join-Path $logsDir "$Name.err.log"
    "" | Set-Content -Path $outLog
    "" | Set-Content -Path $errLog

    Write-Host "Starting $Name on port $Port..." -ForegroundColor Cyan
    $proc = Start-Process -FilePath $javaExe `
        -ArgumentList @("-Duser.timezone=Asia/Kolkata", "-jar", $jarPath) `
        -WorkingDirectory $repoRoot `
        -RedirectStandardOutput $outLog `
        -RedirectStandardError $errLog `
        -WindowStyle Hidden `
        -PassThru

    $startedProcesses.Add([pscustomobject]@{
        name = $Name
        port = $Port
        pid  = $proc.Id
    })
}

# 1. Start Eureka Discovery Server first
Start-ManagedService -Name "discovery-server" -Port 8761
Wait-HttpReady -Url "http://127.0.0.1:8761/" -Name "discovery-server" -TimeoutSeconds 90

# 2. Start Auth Service next so JWKS endpoint is ready before resource servers fetch keys
Start-ManagedService -Name "auth-service" -Port 8081
Wait-HttpReady -Url "http://127.0.0.1:8081/api/auth/.well-known/jwks.json" -Name "auth-service JWKS" -TimeoutSeconds 90

# 3. Start remaining domain services + API Gateway
$domainServices = @(
    @{ Name = "document-service"; Port = 8082 },
    @{ Name = "rag-service"; Port = 8083 },
    @{ Name = "ticket-service"; Port = 8084 },
    @{ Name = "analytics-service"; Port = 8085 },
    @{ Name = "notification-service"; Port = 8086 },
    @{ Name = "api-gateway"; Port = 8080 }
)

foreach ($svc in $domainServices) {
    Start-ManagedService -Name $svc.Name -Port $svc.Port
}

Wait-HttpReady -Url "http://127.0.0.1:8080/api/auth/.well-known/jwks.json" -Name "api-gateway" -TimeoutSeconds 90

# 4. Start Frontend dev server
if (-not $NoFrontend) {
    if (Test-TcpPort -Port 5173) {
        Write-Host "  [SKIP] frontend already listening on port 5173." -ForegroundColor DarkYellow
    } else {
        $frontendDir = Join-Path $repoRoot "frontend"
        if (-not (Test-Path (Join-Path $frontendDir "node_modules"))) {
            Write-Host "Installing frontend dependencies..." -ForegroundColor Yellow
            Push-Location $frontendDir
            try {
                & npm ci
                if ($LASTEXITCODE -ne 0) { throw "npm ci failed in frontend" }
            } finally {
                Pop-Location
            }
        }
        $outLog = Join-Path $logsDir "frontend.out.log"
        $errLog = Join-Path $logsDir "frontend.err.log"
        "" | Set-Content -Path $outLog
        "" | Set-Content -Path $errLog

        Write-Host "Starting frontend on port 5173..." -ForegroundColor Cyan
        $feProc = Start-Process -FilePath "cmd.exe" `
            -ArgumentList @("/c", "npm run dev -- --port 5173") `
            -WorkingDirectory $frontendDir `
            -RedirectStandardOutput $outLog `
            -RedirectStandardError $errLog `
            -WindowStyle Hidden `
            -PassThru

        $startedProcesses.Add([pscustomobject]@{
            name = "frontend"
            port = 5173
            pid  = $feProc.Id
        })
        Wait-HttpReady -Url "http://127.0.0.1:5173/" -Name "frontend" -TimeoutSeconds 45
    }
}

if ($startedProcesses.Count -gt 0) {
    ConvertTo-Json -InputObject ($startedProcesses.ToArray()) -Depth 3 | Set-Content -Path $pidsFile
}

Write-Host ""
Write-Host "DevDesk AI is running:" -ForegroundColor Green
Write-Host "  Frontend:      http://localhost:5173"
Write-Host "  API Gateway:   http://localhost:8080"
Write-Host "  Eureka UI:     http://localhost:8761"
Write-Host "  SILO Console:  http://localhost:9001"
Write-Host "  Logs folder:   $logsDir"
Write-Host "  Stop command:  .\scripts\stop-devdesk.ps1"
