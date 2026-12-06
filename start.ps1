param(
    [int]$Port = 8080,
    [string]$BindHost = "127.0.0.1",
    [string]$UsageFile = "",
    [switch]$Clean,
    [switch]$Test,
    [switch]$NoBrowser,
    [switch]$Rebuild,
    [switch]$DemoAuth,
    [ValidateSet("memory", "localstack", "aws")]
    [string]$Backend = "memory"
)

$ErrorActionPreference = "Stop"
$Root = Split-Path -Parent $MyInvocation.MyCommand.Path
Set-Location $Root

function Find-Jdk25 {
    if ($env:JAVA_HOME -and (Test-Path "$env:JAVA_HOME\bin\java.exe")) {
        return $env:JAVA_HOME
    }
    $roots = @(
        "$env:USERPROFILE\.jdks",
        "C:\Program Files\Java",
        "C:\Program Files\Eclipse Adoptium",
        "C:\Program Files\Microsoft"
    )
    foreach ($dir in $roots) {
        if (-not (Test-Path $dir)) { continue }
        $candidates = Get-ChildItem -Path $dir -Directory -ErrorAction SilentlyContinue |
            Where-Object { $_.Name -match '25' } |
            Sort-Object Name -Descending
        foreach ($c in $candidates) {
            if (Test-Path "$($c.FullName)\bin\java.exe") {
                return $c.FullName
            }
        }
    }
    $cmd = Get-Command java -ErrorAction SilentlyContinue
    if ($cmd) {
        return Split-Path (Split-Path $cmd.Source -Parent) -Parent
    }
    throw "JDK 25 not found. Install JDK 25 or set JAVA_HOME."
}

function Needs-Build([string]$JarPath) {
    if ($Rebuild -or $Test -or -not (Test-Path $JarPath)) { return $true }
    $jarTime = (Get-Item $JarPath).LastWriteTimeUtc
    $watchPaths = @("build.gradle.kts", "settings.gradle.kts", "gradle.properties", "core\src", "core\build.gradle.kts", "app\src", "app\build.gradle.kts")
    foreach ($p in $watchPaths) {
        if (-not (Test-Path $p)) { continue }
        $newer = Get-ChildItem -Path $p -Recurse -File -ErrorAction SilentlyContinue |
            Where-Object { $_.LastWriteTimeUtc -gt $jarTime } |
            Select-Object -First 1
        if ($newer) { return $true }
    }
    return $false
}

$jdk = Find-Jdk25
$url = "http://$BindHost`:$Port"

try {
    $null = Invoke-RestMethod -Uri "$url/api/health" -TimeoutSec 1
    Write-Host "KoshKavach is already running at $url"
    if (-not $NoBrowser) { Start-Process $url }
    exit 0
} catch {
}

$jar = Join-Path $Root "app\build\quarkus-app\quarkus-run.jar"
if (Needs-Build $jar) {
    $prevJavaHome = $env:JAVA_HOME
    $prevPath = $env:Path
    try {
        $env:JAVA_HOME = $jdk
        $env:Path = "$jdk\bin;$env:Path"
        if ($Test) {
            Write-Host "Building KoshKavach (test + packageApp)..."
            & "$Root\gradlew.bat" test packageApp --console=plain
        } else {
            Write-Host "Building KoshKavach (packageApp)..."
            & "$Root\gradlew.bat" packageApp --console=plain
        }
        if ($LASTEXITCODE -ne 0) { exit $LASTEXITCODE }
    } finally {
        $env:JAVA_HOME = $prevJavaHome
        $env:Path = $prevPath
    }
}

$jvmArgs = "-Xms256m -Xmx1g -XX:+UseZGC -XX:+UseCompactObjectHeaders -XX:+AlwaysPreTouch -jar `"$jar`""
$psi = [System.Diagnostics.ProcessStartInfo]::new("$jdk\bin\java.exe", $jvmArgs)
$psi.WorkingDirectory = $Root
$psi.UseShellExecute = $false
$psi.Environment["KAVACH_HOST"] = $BindHost
$psi.Environment["KAVACH_BACKEND"] = $Backend
$psi.Environment["QUARKUS_PROFILE"] = $Backend
if ($Backend -eq "memory") { [void]$psi.Environment.Remove("KAVACH_AWS_ENDPOINT") }
if ($Backend -eq "aws") { $psi.Environment["AWS_IGNORE_CONFIGURED_ENDPOINT_URLS"] = "true" }
if ($DemoAuth) { $psi.Environment["KAVACH_DEMO_AUTH"] = "true" }
$psi.Environment["KAVACH_PORT"] = "$Port"
$psi.Environment["KAVACH_AUTO_DEMO"] = if ($Clean -or $UsageFile -or $Backend -ne "memory") { "false" } else { "true" }
if ($UsageFile) {
    $psi.Environment["KAVACH_USAGE_FILE"] = $UsageFile
} else {
    [void]$psi.Environment.Remove("KAVACH_USAGE_FILE")
}

Write-Host "Starting KoshKavach at $url ..."
$proc = [System.Diagnostics.Process]::Start($psi)

try {
    $ready = $false
    for ($i = 0; $i -lt 80; $i++) {
        if ($proc.HasExited) {
            throw "Server exited early with code $($proc.ExitCode)"
        }
        try {
            $null = Invoke-RestMethod -Uri "$url/api/health" -TimeoutSec 1
            $ready = $true
            break
        } catch {
            Start-Sleep -Milliseconds 250
        }
    }

    if (-not $ready) {
        throw "Timed out waiting for $url/api/health"
    }

    if (-not $NoBrowser) {
        Start-Process $url
    }

    Write-Host "KoshKavach is live at $url (Ctrl+C to stop)."
    $proc.WaitForExit()
} finally {
    if ($proc -and -not $proc.HasExited) {
        $proc.Kill()
    }
}
