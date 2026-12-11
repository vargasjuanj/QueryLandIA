$ErrorActionPreference = 'Stop'
$root = Split-Path -Parent $PSScriptRoot

Write-Host '=== [1/4] Backend Spotless Check ==='
Push-Location "$root\backend"
try {
    .\mvnw.cmd spotless:check
    if ($LASTEXITCODE -ne 0) { throw 'Backend spotless:check failed. Run .\mvnw.cmd spotless:apply' }

    Write-Host '=== [2/4] Backend Unit + Slice + ArchUnit Tests ==='
    .\mvnw.cmd test
    if ($LASTEXITCODE -ne 0) { throw 'Backend tests failed' }
}
finally {
    Pop-Location
}

Write-Host '=== [3/4] Frontend Vitest Unit Tests ==='
Push-Location "$root\frontend"
try {
    npm.cmd test
    if ($LASTEXITCODE -ne 0) { throw 'Frontend tests failed' }

    Write-Host '=== [4/4] Frontend Production Build ==='
    npm.cmd run build
    if ($LASTEXITCODE -ne 0) { throw 'Frontend build failed' }
}
finally {
    Pop-Location
}

Write-Host 'ALL VERIFY CHECKS PASSED (0 FAILURES)'
