<#
.SYNOPSIS
    Breaks one part of DropZone in the middle of a sale and checks that nothing is lost or sold twice.

.DESCRIPTION
    Simulated buyers queue, buy and pay. Once a fifth of the pairs is sold, the chosen container is killed without
    warning, and started again later. At the end every pair must be sold and paid, and stock and orders must add up.

    Needs the complete system (see "Run the complete system" in the README). Run it from any folder:
        .\scripts\chaos.ps1 -Kill kafka
        .\scripts\chaos.ps1 -Kill all

    Exits with 0 if every test passed.
#>
[CmdletBinding()]
param(
    [Parameter(Mandatory)]
    [ValidateSet('kafka', 'redis', 'worker', 'api', 'postgres', 'all')]
    [string] $Kill,
    [int] $DownSeconds = 15,
    [int] $Buyers = 1200,
    [int] $Stock = 1000
)

$ErrorActionPreference = 'Stop'
$root = Split-Path $PSScriptRoot -Parent
$settings = @{}
Get-Content "$root/.env" | Where-Object { $_ -match '^(\w+)=(.*)$' } | ForEach-Object { $settings[$Matches[1]] = $Matches[2] }
$port = if ($settings.WEB_PORT) { $settings.WEB_PORT } else { 8088 }
$base = "http://localhost:$port/api"

function Invoke-Admin([string] $path) {
    $body = @{ email = $settings.DEV_ADMIN_EMAIL; password = $settings.DEV_ADMIN_PASSWORD } | ConvertTo-Json
    if (-not $script:token) {
        $login = Invoke-RestMethod "$base/auth/login" -Method Post -Body $body -ContentType 'application/json'
        $script:token = $login.accessToken
    }
    Invoke-RestMethod "$base$path" -Headers @{ Authorization = "Bearer $script:token" }
}

# Waits until the check returns something, and returns that. Errors count as "not yet", because parts of the system are
# down on purpose.
function Wait-For([string] $what, [int] $seconds, [scriptblock] $check) {
    $deadline = (Get-Date).AddSeconds($seconds)
    while ((Get-Date) -lt $deadline) {
        try { $result = & $check } catch { $result = $null }
        if ($result) { return $result }
        Start-Sleep -Seconds 1
    }
    throw "Gave up after $seconds seconds: $what"
}

function Test-Failure([string] $service) {
    $container = "dropzone-$service-1"
    $buyersContainer = "dropzone-chaos-$service"
    Write-Host "`n== $service down for $DownSeconds seconds, $Buyers buyers, $Stock pairs"
    $known = @((Invoke-Admin '/admin/stats').sales.saleId)

    docker run -d --name $buyersContainer --network dropzone_default -v "$root/load-tests:/load-tests:ro" `
        -e BASE_URL=http://nginx -e "BUYERS=$Buyers" -e "STOCK=$Stock" -e PATIENCE_SECONDS=120 `
        grafana/k6:2.4.0 run --quiet /load-tests/scripts/waiting-room.js | Out-Null
    if ($LASTEXITCODE -ne 0) { throw 'Could not start the buyers' }
    try {
        $sale = Wait-For 'a fifth of the pairs is sold' 300 {
            (Invoke-Admin '/admin/stats').sales | Where-Object { $_.saleId -notin $known -and $_.reserved -ge $Stock / 5 }
        }
        # kill and not stop: a crash gives no chance to finish anything.
        docker kill $container | Out-Null
        Write-Host "   killed after $($sale.reserved) pairs"
        Start-Sleep -Seconds $DownSeconds
        docker start $container | Out-Null
        Write-Host '   started again'

        $exitCode = docker wait $buyersContainer
    }
    finally {
        if ((docker inspect $container --format '{{.State.Running}}') -ne 'true') { docker start $container | Out-Null }
        if ($exitCode -ne '0') { docker logs --tail 5 $buyersContainer }
        docker rm -f $buyersContainer | Out-Null
    }

    $final = Wait-For 'the worker has caught up' 120 {
        $stats = Invoke-Admin '/admin/stats'
        $stats.sales | Where-Object { $_.saleId -eq $sale.saleId -and $_.inFlight -eq 0 -and $stats.outboxPending -eq 0 }
    }
    $check = (Invoke-Admin '/admin/reconciliation').sales | Where-Object { $_.saleId -eq $sale.saleId }
    $passed = $exitCode -eq '0' -and $final.orders.PAID -eq $Stock -and $check.result -eq 'BALANCED'
    Write-Host ("   {0}: {1} paid, {2} left, stock check {3}, buyers' script exit code {4}" -f `
        $(if ($passed) { 'PASSED' } else { 'FAILED' }), $final.orders.PAID, $final.stock, $check.result, $exitCode)
    return $passed
}

$services = if ($Kill -eq 'all') { 'kafka', 'redis', 'worker', 'api', 'postgres' } else { $Kill }
$failed = @($services | Where-Object { -not (Test-Failure $_) })
if ($failed) {
    Write-Host "`nFailed: $($failed -join ', ')"
    exit 1
}
Write-Host "`nAll passed"
