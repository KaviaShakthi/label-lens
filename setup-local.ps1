<#
  Label Lens - one-time local setup (Windows). Run it with setup-local.cmd (double-click) or:
      powershell -ExecutionPolicy Bypass -File .\setup-local.ps1

  1. Stores your Groq API key in label-lens-backend\.env (typing is hidden; the key is never printed).
  2. Creates the MySQL database and an application user with a generated password (saved only in .env).
  3. Optionally copies your old H2 data into MySQL (see docs\MYSQL_MIGRATION.md).

  Safe to run again: it never deletes data and keeps an existing database password.
#>
param(
    [string]$MySqlBin = "C:\Program Files\MySQL\MySQL Server 8.0\bin",
    [int]$Port = 3306,
    [string]$Database = "labellens",
    [string]$AppUser = "labellens",
    [string]$EnvFile = (Join-Path $PSScriptRoot "label-lens-backend\.env")
)

$ErrorActionPreference = "Stop"
$backend = Join-Path $PSScriptRoot "label-lens-backend"
$mysql = Join-Path $MySqlBin "mysql.exe"

function Read-Secret([string]$prompt) {
    $secure = Read-Host -Prompt $prompt -AsSecureString
    $pointer = [Runtime.InteropServices.Marshal]::SecureStringToBSTR($secure)
    try {
        return [Runtime.InteropServices.Marshal]::PtrToStringBSTR($pointer)
    } finally {
        [Runtime.InteropServices.Marshal]::ZeroFreeBSTR($pointer)
    }
}

function Get-EnvValue([string]$name) {
    foreach ($line in @(Get-Content -LiteralPath $EnvFile -Encoding UTF8)) {
        if ($line -match "^\s*$name\s*=(.*)$") {
            return $Matches[1].Trim()
        }
    }
    return ""
}

function Set-EnvValue([string]$name, [string]$value) {
    $lines = @(Get-Content -LiteralPath $EnvFile -Encoding UTF8)
    $found = $false
    for ($i = 0; $i -lt $lines.Count; $i++) {
        if ($lines[$i] -match "^\s*$name\s*=") {
            $lines[$i] = "$name=$value"
            $found = $true
        }
    }
    if (-not $found) {
        $lines += "$name=$value"
    }
    [IO.File]::WriteAllLines($EnvFile, [string[]]$lines, (New-Object Text.UTF8Encoding $false))
}

function Invoke-MySql([string]$user, [string]$password, [string]$sql) {
    # The password goes into a temporary option file (deleted right after), never onto the command line.
    $optionFile = [IO.Path]::GetTempFileName()
    try {
        $escaped = $password.Replace('\', '\\').Replace('"', '\"')
        $options = "[client]`r`nuser=$user`r`npassword=`"$escaped`"`r`nhost=127.0.0.1`r`nport=$Port`r`nprotocol=TCP`r`n"
        [IO.File]::WriteAllText($optionFile, $options, (New-Object Text.UTF8Encoding $false))
        $previousPreference = $ErrorActionPreference
        $ErrorActionPreference = "Continue"
        $output = $sql | & $mysql "--defaults-extra-file=$optionFile" --batch --skip-column-names 2>&1
        $exitCode = $LASTEXITCODE
        $ErrorActionPreference = $previousPreference
        if ($exitCode -ne 0) {
            throw (($output | ForEach-Object { "$_" }) -join " ").Trim()
        }
        return @($output | ForEach-Object { "$_" })
    } finally {
        Remove-Item -LiteralPath $optionFile -Force -ErrorAction SilentlyContinue
    }
}

function New-AppPassword {
    $letters = [char[]]"ABCDEFGHJKLMNPQRSTUVWXYZabcdefghijkmnopqrstuvwxyz23456789"
    $random = [Security.Cryptography.RandomNumberGenerator]::Create()
    do {
        $bytes = New-Object byte[] 24
        $random.GetBytes($bytes)
        $password = -join ($bytes | ForEach-Object { $letters[$_ % $letters.Length] })
        $password = $password.Substring(0, 12) + "-" + $password.Substring(12, 6) + "_" + $password.Substring(18)
    } until ($password -cmatch "[A-Z]" -and $password -cmatch "[a-z]" -and $password -match "[0-9]")
    return $password
}

Write-Host ""
Write-Host "Label Lens - local setup" -ForegroundColor Cyan
Write-Host "========================"

if (-not (Test-Path -LiteralPath $EnvFile)) {
    Copy-Item -LiteralPath (Join-Path $backend ".env.example") -Destination $EnvFile
    Write-Host "Created $EnvFile from .env.example"
}
if (-not (Test-Path -LiteralPath $mysql)) {
    throw "mysql.exe was not found in '$MySqlBin'. Run again with -MySqlBin '<your MySQL bin folder>'."
}

# ---- 1. Groq API key ----
Write-Host ""
Write-Host "[1/3] Groq API key" -ForegroundColor Yellow
$existingKey = Get-EnvValue "GROQ_API_KEY"
$hint = if ($existingKey) { " (press Enter to keep the saved key)" } else { "" }
$groqKey = (Read-Secret "Paste your NEW Groq API key$hint").Trim()
if (-not $groqKey) {
    $groqKey = $existingKey
}
if ($groqKey) {
    Set-EnvValue "GROQ_API_KEY" $groqKey
    $model = Get-EnvValue "GROQ_MODEL"
    try {
        [Net.ServicePointManager]::SecurityProtocol = [Net.SecurityProtocolType]::Tls12
        $models = Invoke-RestMethod -Uri "https://api.groq.com/openai/v1/models" -Headers @{ Authorization = "Bearer $groqKey" } -TimeoutSec 20
        $ids = @($models.data | ForEach-Object { $_.id })
        if ($model -and ($ids -notcontains $model)) {
            Write-Warning "The key works, but model '$model' is not available to it. Set GROQ_MODEL / GROQ_VISION_MODEL in .env to one of: $($ids -join ', ')"
        } else {
            Write-Host "  Key saved and accepted by Groq (model $model is available)." -ForegroundColor Green
        }
    } catch {
        Write-Warning "Key saved, but Groq did not accept it or could not be reached: $($_.Exception.Message)"
    }
} else {
    Write-Warning "No Groq key saved. The app will run, but AI analysis stays off until GROQ_API_KEY is set in .env."
}

# ---- 2. MySQL database and user ----
Write-Host ""
Write-Host "[2/3] MySQL database" -ForegroundColor Yellow
$rootPassword = $null
for ($attempt = 1; $attempt -le 3 -and $null -eq $rootPassword; $attempt++) {
    $candidate = Read-Secret "MySQL root password (the one chosen when MySQL was installed)"
    try {
        $info = @(Invoke-MySql "root" $candidate "SELECT VERSION(), @@skip_name_resolve;")
        $rootPassword = $candidate
        Write-Host "  Connected to MySQL $(($info[0] -split "`t")[0])." -ForegroundColor Green
    } catch {
        Write-Warning "Could not sign in as root: $($_.Exception.Message)"
    }
}
if ($null -eq $rootPassword) {
    throw "MySQL sign-in failed 3 times. Check the root password (or that the MySQL80 service is running) and run setup again."
}
$skipNameResolve = (($info[0] -split "`t")[1]).Trim() -eq "1"

$appPassword = Get-EnvValue "DB_PASSWORD"
if (-not $appPassword) {
    $appPassword = New-AppPassword
}
$sqlPassword = $appPassword.Replace('\', '\\').Replace("'", "''")
$hosts = @("localhost")
if ($skipNameResolve) {
    $hosts += @("127.0.0.1", "::1")
}
$statements = @("CREATE DATABASE IF NOT EXISTS ``$Database`` CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci;")
foreach ($hostName in $hosts) {
    $statements += "CREATE USER IF NOT EXISTS '$AppUser'@'$hostName' IDENTIFIED BY '$sqlPassword';"
    $statements += "ALTER USER '$AppUser'@'$hostName' IDENTIFIED BY '$sqlPassword';"
    $statements += "GRANT ALL PRIVILEGES ON ``$Database``.* TO '$AppUser'@'$hostName';"
}
Invoke-MySql "root" $rootPassword ($statements -join "`n") | Out-Null
$rootPassword = $null

$dbUrl = "jdbc:mysql://localhost:$Port/$Database" + "?useSSL=false&allowPublicKeyRetrieval=true&connectionTimeZone=UTC&characterEncoding=UTF-8"
Set-EnvValue "DB_URL" $dbUrl
Set-EnvValue "DB_USERNAME" $AppUser
Set-EnvValue "DB_PASSWORD" $appPassword

$check = @(Invoke-MySql $AppUser $appPassword "SELECT COUNT(*) FROM information_schema.tables WHERE table_schema = '$Database' AND table_name = 'app_users';")
$hasUsersTable = ($check[0].Trim() -eq "1")
$existingUsers = 0
if ($hasUsersTable) {
    $existingUsers = [int](@(Invoke-MySql $AppUser $appPassword "SELECT COUNT(*) FROM ``$Database``.app_users;")[0].Trim())
}
Write-Host "  Database '$Database' and user '$AppUser' are ready; the password is stored only in .env." -ForegroundColor Green

# ---- 3. Copy the old H2 data ----
Write-Host ""
Write-Host "[3/3] Old data" -ForegroundColor Yellow
$h2File = Join-Path $backend "data\labellens.mv.db"
if ($existingUsers -gt 0) {
    Write-Host "  MySQL already contains $existingUsers user(s); nothing to copy."
} elseif (-not (Test-Path -LiteralPath $h2File)) {
    Write-Host "  No old H2 database found; starting with an empty database."
} else {
    $answer = Read-Host "Copy your existing accounts, profiles and scan history from the old H2 database into MySQL? [Y/n]"
    if ($answer -notmatch "^(n|no)$") {
        Write-Host "  Copying (the first run compiles the project, about 1-2 minutes)..."
        $env:DB_URL = $dbUrl
        $env:DB_USERNAME = $AppUser
        $env:DB_PASSWORD = $appPassword
        Push-Location $backend
        try {
            & .\mvnw.cmd -q test-compile exec:java "-Dexec.mainClass=com.labellens.label_lens_backend.migration.H2ToMySqlMigrator" "-Dexec.args=--h2-file=./data/labellens"
            if ($LASTEXITCODE -ne 0) {
                Write-Warning "The copy did not finish (see the messages above). Your H2 file is unchanged; you can run setup again."
            }
        } finally {
            Pop-Location
            Remove-Item Env:DB_URL, Env:DB_USERNAME, Env:DB_PASSWORD -ErrorAction SilentlyContinue
        }
    } else {
        Write-Host "  Skipped. The H2 file is kept unchanged in label-lens-backend\data."
    }
}

Write-Host ""
Write-Host "Setup complete. Next: double-click start-dev.cmd to start Label Lens." -ForegroundColor Cyan
