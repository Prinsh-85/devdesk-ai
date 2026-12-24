$ErrorActionPreference = "Stop"

$repoRoot = Resolve-Path (Join-Path $PSScriptRoot "..\..")
$envFile = Join-Path $repoRoot "infrastructure\.env"
$user = ((Get-Content $envFile | Where-Object { $_ -match '^POSTGRES_USER=' } | Select-Object -First 1) -replace '^POSTGRES_USER=', '').Trim()
if (-not $user) { $user = "devdesk_user" }

Write-Host "1/3 Initializing schemas and extensions in devdesk_db..."
Get-Content (Join-Path $PSScriptRoot "01_init_devdesk_db_schemas.sql") -Raw |
    docker exec -i devdesk-postgres psql -v ON_ERROR_STOP=1 -U $user -d devdesk_db
if ($LASTEXITCODE -ne 0) { throw "Failed to initialize devdesk_db schemas." }

function Copy-PgTable {
    param(
        [string]$SourceDb,
        [string]$TableName,
        [string]$TargetSchema
    )
    Write-Host "Migrating $SourceDb.public.$TableName -> devdesk_db.$TargetSchema.$TableName..."
    $dumpSql = (docker exec devdesk-postgres pg_dump -U $user -d $SourceDb --data-only -t "public.$TableName") -join "`n"
    if ($LASTEXITCODE -ne 0) { throw "pg_dump failed for $SourceDb.public.$TableName." }

    $stagedSql = $dumpSql -replace "(?m)^COPY public\.$TableName\b", "COPY pg_temp.staging_$TableName"
    $script = @"
BEGIN;
CREATE TEMP TABLE staging_$TableName (LIKE $TargetSchema.$TableName) ON COMMIT DROP;
$stagedSql
INSERT INTO $TargetSchema.$TableName SELECT * FROM pg_temp.staging_$TableName ON CONFLICT DO NOTHING;
COMMIT;
"@
    $script | docker exec -i devdesk-postgres psql -v ON_ERROR_STOP=1 -U $user -d devdesk_db | Out-Null
    if ($LASTEXITCODE -ne 0) { throw "Migration failed for $TargetSchema.$TableName." }
}

Write-Host "2/3 Copying existing rows from document_db and rag_db (source DBs kept intact)..."
Copy-PgTable -SourceDb "document_db" -TableName "documents" -TargetSchema "document_schema"
Copy-PgTable -SourceDb "rag_db" -TableName "document_chunks" -TargetSchema "rag_schema"
Copy-PgTable -SourceDb "rag_db" -TableName "vector_store" -TargetSchema "rag_schema"
Copy-PgTable -SourceDb "rag_db" -TableName "chat_sessions" -TargetSchema "rag_schema"
Copy-PgTable -SourceDb "rag_db" -TableName "chat_messages" -TargetSchema "rag_schema"
Copy-PgTable -SourceDb "rag_db" -TableName "chat_message_citations" -TargetSchema "rag_schema"

Write-Host "3/3 Verifying migrated tables and counts in devdesk_db..."
Get-Content (Join-Path $PSScriptRoot "02_verify_devdesk_db.sql") -Raw |
    docker exec -i devdesk-postgres psql -v ON_ERROR_STOP=1 -U $user -d devdesk_db
if ($LASTEXITCODE -ne 0) { throw "Verification query failed." }
