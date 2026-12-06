param(
    [string]$ServerRoot = "C:\Users\Aleksandr\PycharmProjects\ChessGameServerPy",
    [int]$Port = 8765,
    [switch]$NoClient,
    [switch]$OpenSandbox
)
$ErrorActionPreference = 'Stop'
$clientRoot = Split-Path -Parent $PSScriptRoot
$serverPath = (Resolve-Path -LiteralPath $ServerRoot).Path
$python = Join-Path $serverPath '.venv\Scripts\python.exe'
$certificate = Join-Path $serverPath '.local\tls\localhost.crt'
$truststore = Join-Path $serverPath '.local\tls\truststore.p12'
foreach ($required in @($python,$certificate,$truststore)) {
    if (-not (Test-Path -LiteralPath $required)) { throw "Не найден файл: $required" }
}
$data = Join-Path $serverPath '.local\sandbox-dev'
New-Item -ItemType Directory -Force -Path $data | Out-Null
$ready = "https://localhost:$Port/health/ready"
& curl.exe --silent --fail --cacert $certificate --connect-timeout 2 --max-time 3 $ready 2>$null | Out-Null
if ($LASTEXITCODE -ne 0) {
    $runner = Join-Path $PSScriptRoot 'run_local_sandbox_server.py'
    # Кавычки нужны Windows Start-Process для каталогов с пробелами.
    $arguments = '"{0}" "{1}" {2}' -f $runner,$serverPath,$Port
    $process = Start-Process -FilePath $python -ArgumentList $arguments -WorkingDirectory $serverPath `
        -WindowStyle Hidden -PassThru -RedirectStandardOutput (Join-Path $data 'server.stdout.log') `
        -RedirectStandardError (Join-Path $data 'server.stderr.log')
    $process.Id | Set-Content -LiteralPath (Join-Path $data 'server.pid')
    $deadline = (Get-Date).AddSeconds(30)
    do {
        Start-Sleep -Milliseconds 250
        & curl.exe --silent --fail --cacert $certificate --connect-timeout 2 --max-time 3 $ready 2>$null | Out-Null
        if ($LASTEXITCODE -eq 0) { break }
        if ($process.HasExited) { throw "Сервер остановился. Проверь $data\server.stderr.log" }
    } while ((Get-Date) -lt $deadline)
    if ($LASTEXITCODE -ne 0) { throw "Сервер не запустился. Проверь $data\server.stderr.log" }
}
Write-Host "Локальная песочница: wss://localhost:$Port/ws/sandbox"
Write-Host "Логи сервера: $data"
if ($NoClient) { return }
if (-not $env:JAVA_HOME) {
    $candidate = Join-Path $env:USERPROFILE '.jdks\ms-21.0.11'
    if (Test-Path -LiteralPath $candidate) { $env:JAVA_HOME = $candidate }
}
$gradleArgs = @('--offline','--console=plain',':client-libgdx:run',"-PsandboxUrl=wss://localhost:$Port/ws/sandbox","-PtrustStore=$truststore")
if ($OpenSandbox) { $gradleArgs += '-PsandboxSmoke=true' }
Push-Location -LiteralPath $clientRoot
try {
    & .\gradlew.bat @gradleArgs
    if ($LASTEXITCODE -ne 0) { throw "Клиент завершился с кодом $LASTEXITCODE" }
} finally { Pop-Location }
