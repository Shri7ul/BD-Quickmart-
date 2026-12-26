# check-code-guide.ps1 - validate the five CODE_GUIDE.md files.
#
# Checks:
#   1. every backticked repository path exists
#   2. every controller endpoint is documented in docs/CODE_GUIDE.md and backend/CODE_GUIDE.md
#   3. every ```mermaid block is structurally valid
#
# Usage: powershell -ExecutionPolicy Bypass -File scripts/check-code-guide.ps1
$ErrorActionPreference = "Stop"

$ScriptDir = Split-Path -Parent $MyInvocation.MyCommand.Path
$RepoRoot = (Resolve-Path (Join-Path $ScriptDir "..")).Path
$Checker = Join-Path $ScriptDir "check_code_guide.py"

$python = $null
foreach ($candidate in @("python3", "python", "py")) {
    $cmd = Get-Command $candidate -ErrorAction SilentlyContinue
    if ($cmd) { $python = $candidate; break }
}
if (-not $python) {
    Write-Error "python3/python is required to run the CODE_GUIDE checker"
    exit 1
}

& $python $Checker $RepoRoot
exit $LASTEXITCODE
