<#
.SYNOPSIS
    One-way sync from Shri7ul/BD-Quickmart- (main) to the four mirror repositories.

.DESCRIPTION
    Targets:
      customer-app/   -> Shri7ul/BD-QuickMart-Customer   (subtree split + merge)
      rider-app/      -> Shri7ul/BD-QuickMart-Rider      (subtree split + merge)
      admin-web/      -> Shri7ul/BD-QuickMart-Admin      (subtree split + merge)
      everything else -> Shri7ul/BD-Quickmart-Backend    (filter-repo rewrite)

    Never force-pushes. Skips targets with no new changes. The three app mirrors
    keep their own README.md and .gitignore (never overwritten from the monorepo).

    Auth: set SYNC_TOKEN (fine-grained PAT with Contents: read/write on the mirror
    repos). It is handed to git through a temporary GIT_ASKPASS helper, never
    printed and never placed in a URL. With SYNC_TOKEN unset, the configured git
    credential helper (e.g. Windows Credential Manager) is used.

.PARAMETER DryRun
    Show what would be pushed for each target; push nothing.

.PARAMETER Only
    Subset of targets: customer, rider, admin, backend (or all).

.PARAMETER Source
    Local git repo (default: repo containing this script) or URL.

.PARAMETER AllowUnpushed
    With a local source, sync local main even if origin/main differs.

.EXAMPLE
    scripts\sync-repos.ps1 -DryRun
    scripts\sync-repos.ps1
    scripts\sync-repos.ps1 -Only customer,backend
#>
[CmdletBinding()]
param(
    [switch]$DryRun,
    [string[]]$Only = @(),
    [string]$Source = '',
    [switch]$AllowUnpushed
)

$Org = 'Shri7ul'
$MainSlug = "$Org/BD-Quickmart-"
$Branch = 'main'
$AllTargets = @('customer', 'rider', 'admin', 'backend')

# Paths that must never appear in any mirror (the *.example templates are fine).
$ForbiddenRe = '(^|/)\.env($|\.)|(^|/)key\.properties$|\.jks$|\.keystore$|\.apk$|\.aab$|(^|/)id_rsa$|\.p12$|(^|/)service[-_]?account[^/]*\.json$'
$SecretRe = '-----BEGIN [A-Z ]*PRIVATE KEY-----|ghp_[A-Za-z0-9]{36}|github_pat_[A-Za-z0-9_]{20,}|AKIA[0-9A-Z]{16}|sk-[A-Za-z0-9]{32,}|xox[baprs]-[A-Za-z0-9-]{10,}|AIza[0-9A-Za-z_-]{35}|postgres(ql)?://[^:[:space:]]+:[^@[:space:]]+@'
$MaxBlobBytes = 52428800

# git-subtree is a POSIX shell script; when this script runs under PowerShell
# (not Git Bash) make sure Git's usr\bin (sh.exe) is on PATH and remember the
# Git root so git subtree can be invoked through Git's bash if needed.
$gitRoot = ''
$gitExecPath = (& git --exec-path 2>$null | Select-Object -First 1)
if ($gitExecPath) {
    $gitExecPath = $gitExecPath.ToString().Trim()
    $gitRoot = Split-Path -Parent (Split-Path -Parent (Split-Path -Parent $gitExecPath))
    foreach ($candidate in @((Join-Path $gitRoot 'usr\bin'), (Join-Path $gitRoot 'mingw64\bin'), (Join-Path $gitRoot 'bin'))) {
        if ((Test-Path -LiteralPath $candidate) -and (($env:PATH -split ';') -notcontains $candidate)) {
            $env:PATH = "$candidate;$env:PATH"
        }
    }
}

function Write-Log { param([string]$Message) Write-Host $Message }
function Write-Info { param([string]$Message) Write-Host "  $Message" }
function Write-WarnMsg { param([string]$Message) Write-Host "  WARNING: $Message" -ForegroundColor Yellow }
function Write-ErrMsg { param([string]$Message) Write-Host "ERROR: $Message" -ForegroundColor Red }

function Invoke-Git {
    param(
        [Parameter(Mandatory = $true)][string]$Dir,
        [Parameter(Mandatory = $true)][string[]]$GitArgs,
        [switch]$AllowFail
    )
    Push-Location -LiteralPath $Dir
    try {
        $out = & git @GitArgs 2>&1
        $code = $LASTEXITCODE
    }
    finally {
        Pop-Location
    }
    $lines = @()
    if ($null -ne $out) {
        $lines = @($out | ForEach-Object { $_.ToString() })
    }
    if (-not $AllowFail -and $code -ne 0) {
        throw ("git {0} failed (exit {1}): {2}" -f ($GitArgs -join ' '), $code, ($lines -join "`n"))
    }
    return [pscustomobject]@{
        ExitCode = $code
        Lines    = $lines
        Text     = ($lines -join "`n")
    }
}

function Get-TargetRepo {
    param([string]$Name)
    switch ($Name) {
        'customer' { return 'BD-QuickMart-Customer' }
        'rider' { return 'BD-QuickMart-Rider' }
        'admin' { return 'BD-QuickMart-Admin' }
        'backend' { return 'BD-Quickmart-Backend' }
    }
}

function Get-TargetFolder {
    param([string]$Name)
    switch ($Name) {
        'customer' { return 'customer-app' }
        'rider' { return 'rider-app' }
        'admin' { return 'admin-web' }
        default { return '' }
    }
}

function Get-TargetUrl {
    param([string]$Name)
    return "https://github.com/$Org/$(Get-TargetRepo $Name).git"
}

# Scans the complete history that would exist on the mirror after the push.
function Test-PrePush {
    param([string]$Dir, [string]$Tip)
    $problems = 0

    $logRes = Invoke-Git -Dir $Dir -GitArgs @('log', '--pretty=format:', '--name-only', $Tip) -AllowFail
    $allPaths = @($logRes.Lines | Where-Object { $_ -and $_.Trim() } | Sort-Object -Unique)
    $forbidden = @($allPaths | Where-Object { $_ -match $ForbiddenRe -and $_ -notmatch '\.example$' })
    if ($forbidden.Count -gt 0) {
        Write-ErrMsg "forbidden files found in history (secrets/keystores/build artifacts):"
        foreach ($p in $forbidden) { Write-Host "      $p" }
        $problems = 1
    }

    $revRes = Invoke-Git -Dir $Dir -GitArgs @('rev-list', '--objects', $Tip) -AllowFail
    $objects = @($revRes.Lines | Where-Object { $_ -and $_.Trim() })
    $big = @()
    if ($objects.Count -gt 0) {
        $catOut = @($objects | & git -C $Dir cat-file '--batch-check=%(objecttype) %(objectsize) %(rest)' 2>$null)
        foreach ($line in $catOut) {
            $s = $line.ToString()
            if ($s -match '^blob (\d+) (.*)$') {
                $size = [int64]$Matches[1]
                if ($size -gt $MaxBlobBytes) {
                    $big += ("{0} ({1} bytes)" -f $Matches[2], $size)
                }
            }
        }
        $big = @($big | Sort-Object -Unique)
    }
    if ($big.Count -gt 0) {
        Write-ErrMsg "files larger than 50 MB found in history:"
        foreach ($b in $big) { Write-Host "      $b" }
        $problems = 1
    }

    $commits = @((Invoke-Git -Dir $Dir -GitArgs @('rev-list', $Tip) -AllowFail).Lines | Where-Object { $_ -and $_.Trim() })
    $hits = @()
    if ($commits.Count -gt 0) {
        $grepOut = @(& git -C $Dir grep -I -l -E $SecretRe @commits 2>$null)
        foreach ($line in $grepOut) {
            $s = $line.ToString() -replace '^[0-9a-f]{7,}:', ''
            if ($s) { $hits += $s }
        }
        $hits = @($hits | Sort-Object -Unique)
    }
    if ($hits.Count -gt 0) {
        Write-ErrMsg "secret-like content found in history (private keys / tokens / credentialed URLs):"
        foreach ($h in $hits) { Write-Host "      $h" }
        $problems = 1
    }

    if ($problems -ne 0) {
        Write-ErrMsg "pre-push checks FAILED for $Tip"
        return $false
    }
    Write-Info "pre-push checks OK: no forbidden files, no blobs > 50 MB, no secret patterns"
    return $true
}

function Push-Tip {
    param(
        [string]$Dir,
        [string]$Url,
        [string]$Repo,
        [string]$OldTip,
        [string]$NewTip
    )
    if ($OldTip) { $rangeDesc = "$OldTip..$NewTip" } else { $rangeDesc = "<empty>..$NewTip" }
    # Clear credential helpers and use the temporary GIT_ASKPASS helper instead:
    # spawning git's credential-helper shell command is unreliable from PowerShell.
    $pushArgs = @('-c', 'credential.helper=', 'push')
    if ($DryRun) { $pushArgs += '--dry-run' }
    $pushArgs += @($Url, 'HEAD:main')

    $res = Invoke-Git -Dir $Dir -GitArgs $pushArgs -AllowFail
    if ($res.ExitCode -eq 0) {
        if ($DryRun) {
            Write-Info "DRY-RUN: would push $rangeDesc to $Org/$Repo main"
        }
        else {
            Write-Info "PUSHED: $rangeDesc to $Org/$Repo main"
        }
        return
    }

    if ($DryRun) {
        Write-ErrMsg "dry-run push rejected for $Org/$Repo (nothing was pushed):"
    }
    else {
        Write-ErrMsg "PUSH REJECTED for $Org/$Repo - not forcing. Resolve divergence manually (see docs/development/REPO_SYNC.md):"
    }
    foreach ($l in $res.Lines) { Write-Host "      $l" }
    throw "Push failed for $Org/$Repo"
}

# git subtree split is a POSIX shell script. Native PowerShell launches it in a
# way that makes its self-check fail on Git for Windows, so run it through Git's
# bash.exe when available (falls back to direct git subtree elsewhere).
function Invoke-SubtreeSplit {
    param([string]$Dir, [string]$Prefix, [string]$BranchName)
    $bashPath = ''
    if ($gitRoot) {
        $candidate = Join-Path $gitRoot 'bin\bash.exe'
        if (Test-Path -LiteralPath $candidate) { $bashPath = $candidate }
    }
    if ($bashPath) {
        Push-Location -LiteralPath $Dir
        try {
            $out = & $bashPath -c "git subtree split --prefix=$Prefix -b $BranchName" 2>&1
            $code = $LASTEXITCODE
        }
        finally {
            Pop-Location
        }
        $lines = @()
        if ($null -ne $out) { $lines = @($out | ForEach-Object { $_.ToString() }) }
        return [pscustomobject]@{ ExitCode = $code; Lines = $lines; Text = ($lines -join "`n") }
    }
    return Invoke-Git -Dir $Dir -GitArgs @('subtree', 'split', "--prefix=$Prefix", '-b', $BranchName) -AllowFail
}

# Snapshot fallback for app mirrors: replaces the whole tree with the folder
# snapshot while keeping the target's README.md and .gitignore.
function New-SubtreeSnapshot {
    param([string]$TargetDir, [string]$SplitTip, [string]$Base)
    Invoke-Git -Dir $TargetDir -GitArgs @('reset', '-q', '--hard', $Base) | Out-Null
    Invoke-Git -Dir $TargetDir -GitArgs @('rm', '-r', '-q', '--ignore-unmatch', '.') | Out-Null
    Invoke-Git -Dir $TargetDir -GitArgs @('checkout', $SplitTip, '--', '.') | Out-Null
    Invoke-Git -Dir $TargetDir -GitArgs @('checkout', $Base, '--', 'README.md', '.gitignore') | Out-Null
    Invoke-Git -Dir $TargetDir -GitArgs @('add', '-A') | Out-Null
    Invoke-Git -Dir $TargetDir -GitArgs @('commit', '-q', '-m', "Sync from $MainSlug @ $SourceSha") | Out-Null
    $newSha = (Invoke-Git -Dir $TargetDir -GitArgs @('rev-parse', '--short', 'HEAD')).Text.Trim()
    Write-Info "snapshot commit created: $newSha"
}

function Invoke-AppTarget {
    param([string]$Name)
    $Folder = Get-TargetFolder $Name
    $Repo = Get-TargetRepo $Name
    $Url = Get-TargetUrl $Name

    Write-Log "== $Folder/ -> $Org/$Repo =="

    # 1. Deterministic subtree split from the source clone.
    $splitRes = Invoke-SubtreeSplit -Dir "$Work/source" -Prefix $Folder -BranchName "split-$Name"
    if ($splitRes.ExitCode -ne 0) {
        Write-ErrMsg "git subtree split failed for ${Folder}:"
        foreach ($l in ($splitRes.Lines | Select-Object -Last 5)) { Write-Host "      $l" }
        throw "subtree split failed for $Folder"
    }
    $SplitTip = (Invoke-Git -Dir "$Work/source" -GitArgs @('rev-parse', "refs/heads/split-$Name")).Text.Trim()
    Write-Info "subtree split:  $SplitTip (history-preserving, deterministic)"

    # 2. Fresh clone of the target.
    $TargetDir = Join-Path $Work "target-$Name"
    $cloneRes = Invoke-Git -Dir $Work -GitArgs @('clone', '-q', $Url, $TargetDir) -AllowFail
    if ($cloneRes.ExitCode -ne 0) {
        Write-ErrMsg "Could not clone target $Url :"
        foreach ($l in $cloneRes.Lines) { Write-Host "      $l" }
        throw "clone failed for $Url"
    }
    Invoke-Git -Dir $TargetDir -GitArgs @('config', 'user.name', $env:GIT_AUTHOR_NAME) | Out-Null
    Invoke-Git -Dir $TargetDir -GitArgs @('config', 'user.email', $env:GIT_AUTHOR_EMAIL) | Out-Null

    $hadCommits = $true
    $TargetMain = ''
    $checkMain = Invoke-Git -Dir $TargetDir -GitArgs @('rev-parse', '--verify', '--quiet', 'refs/remotes/origin/main') -AllowFail
    if ($checkMain.ExitCode -eq 0) {
        Invoke-Git -Dir $TargetDir -GitArgs @('checkout', '-q', '-B', 'main', 'refs/remotes/origin/main') | Out-Null
        $TargetMain = (Invoke-Git -Dir $TargetDir -GitArgs @('rev-parse', 'HEAD')).Text.Trim()
        Write-Info "target main:    $TargetMain"
    }
    else {
        $hadCommits = $false
        Write-Info "target is empty (first sync)"
    }

    Invoke-Git -Dir $TargetDir -GitArgs @('fetch', '-q', "$Work/source", "refs/heads/split-${Name}:refs/remotes/sync/split") | Out-Null

    if (-not $hadCommits) {
        Invoke-Git -Dir $TargetDir -GitArgs @('checkout', '-q', '-B', 'main', $SplitTip) | Out-Null
    }
    else {
        # 3. Merge the split history into target main.
        $ancestor = Invoke-Git -Dir $TargetDir -GitArgs @('merge-base', '--is-ancestor', $SplitTip, $TargetMain) -AllowFail
        if ($ancestor.ExitCode -eq 0) {
            Write-Info "merge:          split history already contained in target main"
        }
        else {
            $preMerge = $TargetMain
            $mergeArgs = @('merge')
            $related = Invoke-Git -Dir $TargetDir -GitArgs @('merge-base', $SplitTip, $TargetMain) -AllowFail
            if ($related.ExitCode -ne 0) { $mergeArgs += '--allow-unrelated-histories' }
            $mergeArgs += @('-X', 'ours', '--no-edit', '-m', "Sync $Folder from $MainSlug @ $SourceSha", $SplitTip)

            $mergeRes = Invoke-Git -Dir $TargetDir -GitArgs $mergeArgs -AllowFail
            if ($mergeRes.ExitCode -eq 0) {
                Write-Info "merge:          history-preserving merge commit created"
            }
            else {
                Invoke-Git -Dir $TargetDir -GitArgs @('merge', '--abort') -AllowFail | Out-Null
                Write-WarnMsg "history-preserving merge failed; falling back to snapshot commit"
                New-SubtreeSnapshot -TargetDir $TargetDir -SplitTip $SplitTip -Base $preMerge
            }

            # Never let the monorepo folder's README.md / .gitignore overwrite the target's.
            $protectedDiff = Invoke-Git -Dir $TargetDir -GitArgs @('diff', '--quiet', $preMerge, 'HEAD', '--', 'README.md', '.gitignore') -AllowFail
            if ($protectedDiff.ExitCode -ne 0) {
                Invoke-Git -Dir $TargetDir -GitArgs @('checkout', $preMerge, '--', 'README.md', '.gitignore') | Out-Null
                Invoke-Git -Dir $TargetDir -GitArgs @('commit', '-q', '--amend', '--no-edit') | Out-Null
                Write-Info "protected:      README.md and .gitignore restored from target main"
            }
            else {
                Write-Info "protected:      README.md and .gitignore untouched"
            }

            # Drop a merge that produced no content change (do not create empty commits).
            $headAfter = (Invoke-Git -Dir $TargetDir -GitArgs @('rev-parse', 'HEAD')).Text.Trim()
            if ($headAfter -ne $preMerge) {
                $noDiff = Invoke-Git -Dir $TargetDir -GitArgs @('diff', '--quiet', $preMerge, 'HEAD') -AllowFail
                if ($noDiff.ExitCode -eq 0) {
                    Invoke-Git -Dir $TargetDir -GitArgs @('reset', '-q', '--hard', $preMerge) | Out-Null
                    Write-Info "merge:          no content change after protected files; dropped empty merge"
                }
            }
        }
    }

    # 4. Mirror banner in README.md (once, idempotent).
    $marker = 'Mirror of `' + $Folder + '` in ' + $MainSlug + '.'
    $readmePath = Join-Path $TargetDir 'README.md'
    if (Test-Path -LiteralPath $readmePath) {
        $readmeText = [System.IO.File]::ReadAllText($readmePath)
        if ($readmeText.Contains($marker)) {
            Write-Info "banner:         already present in README.md"
        }
        else {
            if ($readmeText.Contains("`r`n")) { $nl = "`r`n" } else { $nl = "`n" }
            $banner = "> $marker Do not edit here; changes are synced from the main repo.$nl$nl"
            $utf8NoBom = New-Object System.Text.UTF8Encoding($false)
            [System.IO.File]::WriteAllText($readmePath, $banner + $readmeText, $utf8NoBom)
            Invoke-Git -Dir $TargetDir -GitArgs @('add', 'README.md') | Out-Null
            Invoke-Git -Dir $TargetDir -GitArgs @('commit', '-q', '-m', 'docs: add mirror banner to README') | Out-Null
            Write-Info "banner:         added to README.md"
        }
    }
    else {
        Write-WarnMsg "target has no README.md; banner skipped"
    }

    # 5. Skip if nothing changed.
    $NewTip = (Invoke-Git -Dir $TargetDir -GitArgs @('rev-parse', 'HEAD')).Text.Trim()
    if ($hadCommits -and $NewTip -eq $TargetMain) {
        Write-Info "SKIP: no new changes to push"
        Write-Log ""
        return
    }

    # 6. Pre-push checks + push.
    if (-not (Test-PrePush -Dir $TargetDir -Tip $NewTip)) {
        throw "pre-push checks failed for $Folder"
    }
    Push-Tip -Dir $TargetDir -Url $Url -Repo $Repo -OldTip $TargetMain -NewTip $NewTip
    Write-Log ""
}

function New-BackendSnapshot {
    $Repo = Get-TargetRepo 'backend'
    $Url = Get-TargetUrl 'backend'
    $TargetDir = Join-Path $Work 'target-backend'
    $cloneRes = Invoke-Git -Dir $Work -GitArgs @('clone', '-q', $Url, $TargetDir) -AllowFail
    if ($cloneRes.ExitCode -ne 0) {
        Write-ErrMsg "Could not clone target $Url :"
        foreach ($l in $cloneRes.Lines) { Write-Host "      $l" }
        throw "clone failed for $Url"
    }
    Invoke-Git -Dir $TargetDir -GitArgs @('config', 'user.name', $env:GIT_AUTHOR_NAME) | Out-Null
    Invoke-Git -Dir $TargetDir -GitArgs @('config', 'user.email', $env:GIT_AUTHOR_EMAIL) | Out-Null

    $Base = ''
    $checkMain = Invoke-Git -Dir $TargetDir -GitArgs @('rev-parse', '--verify', '--quiet', 'refs/remotes/origin/main') -AllowFail
    if ($checkMain.ExitCode -eq 0) {
        $Base = (Invoke-Git -Dir $TargetDir -GitArgs @('rev-parse', 'refs/remotes/origin/main')).Text.Trim()
        Invoke-Git -Dir $TargetDir -GitArgs @('checkout', '-q', '-B', 'main', $Base) | Out-Null
    }
    else {
        Invoke-Git -Dir $TargetDir -GitArgs @('checkout', '-q', '-B', 'main') | Out-Null
    }

    Invoke-Git -Dir $TargetDir -GitArgs @('rm', '-r', '-q', '--ignore-unmatch', '.') | Out-Null
    $srcDir = Join-Path $Work 'source'
    $files = @((Invoke-Git -Dir $srcDir -GitArgs @('ls-files')).Lines | Where-Object { $_ -and $_.Trim() })
    foreach ($f in $files) {
        if ($f -match '^(customer-app|rider-app|admin-web)/') { continue }
        $srcFile = Join-Path $srcDir ($f -replace '/', '\')
        $dstFile = Join-Path $TargetDir ($f -replace '/', '\')
        $parent = Split-Path -Parent $dstFile
        if (-not (Test-Path -LiteralPath $parent)) {
            New-Item -ItemType Directory -Path $parent -Force | Out-Null
        }
        Copy-Item -LiteralPath $srcFile -Destination $dstFile -Force
    }
    Invoke-Git -Dir $TargetDir -GitArgs @('add', '-A') | Out-Null

    if ($Base) {
        $stagedDiff = Invoke-Git -Dir $TargetDir -GitArgs @('diff', '--cached', '--quiet') -AllowFail
        if ($stagedDiff.ExitCode -eq 0) {
            Write-Info "SKIP: target content already matches main"
            Write-Log ""
            return
        }
    }

    Invoke-Git -Dir $TargetDir -GitArgs @('commit', '-q', '-m', "Sync from $MainSlug @ $SourceSha") | Out-Null
    $NewTip = (Invoke-Git -Dir $TargetDir -GitArgs @('rev-parse', 'HEAD')).Text.Trim()
    $shortTip = (Invoke-Git -Dir $TargetDir -GitArgs @('rev-parse', '--short', 'HEAD')).Text.Trim()
    Write-Info "snapshot commit created: $shortTip"
    if (-not (Test-PrePush -Dir $TargetDir -Tip $NewTip)) {
        throw "pre-push checks failed for backend mirror"
    }
    Push-Tip -Dir $TargetDir -Url $Url -Repo $Repo -OldTip $Base -NewTip $NewTip
    Write-Log ""
}

function Invoke-BackendTarget {
    $Repo = Get-TargetRepo 'backend'
    $Url = Get-TargetUrl 'backend'

    Write-Log "== (everything except customer-app/, rider-app/, admin-web/) -> $Org/$Repo =="

    $FrDir = Join-Path $Work 'backend-filter'
    $cloneRes = Invoke-Git -Dir $Work -GitArgs @('clone', '-q', '--no-hardlinks', '--single-branch', '--branch', $Branch, "$Work/source", $FrDir) -AllowFail
    if ($cloneRes.ExitCode -ne 0) {
        Write-WarnMsg "could not clone source for filter-repo; falling back to snapshot commit"
        New-BackendSnapshot
        return
    }

    $frRes = Invoke-Git -Dir $FrDir -GitArgs @('filter-repo', '--invert-paths', '--path', 'customer-app', '--path', 'rider-app', '--path', 'admin-web', '--force') -AllowFail
    if ($frRes.ExitCode -ne 0) {
        Write-WarnMsg "git filter-repo unavailable or failed; falling back to snapshot commit"
        New-BackendSnapshot
        return
    }

    $Filtered = (Invoke-Git -Dir $FrDir -GitArgs @('rev-parse', 'HEAD')).Text.Trim()
    Invoke-Git -Dir $FrDir -GitArgs @('checkout', '-q', '-B', 'main', $Filtered) | Out-Null
    Write-Info "filter-repo:    $Filtered (history preserved, 3 app folders removed)"

    $TargetMain = ''
    $lsRes = Invoke-Git -Dir $FrDir -GitArgs @('ls-remote', '--exit-code', '--heads', $Url, 'main') -AllowFail
    if ($lsRes.ExitCode -eq 0) {
        Invoke-Git -Dir $FrDir -GitArgs @('fetch', '-q', $Url, 'refs/heads/main:refs/remotes/target/main') | Out-Null
        $TargetMain = (Invoke-Git -Dir $FrDir -GitArgs @('rev-parse', 'refs/remotes/target/main')).Text.Trim()
        Write-Info "target main:    $TargetMain"

        $sameContent = Invoke-Git -Dir $FrDir -GitArgs @('diff', '--quiet', 'refs/remotes/target/main', 'HEAD') -AllowFail
        if ($sameContent.ExitCode -eq 0) {
            Write-Info "SKIP: target content already matches main"
            Write-Log ""
            return
        }

        $ancestor = Invoke-Git -Dir $FrDir -GitArgs @('merge-base', '--is-ancestor', 'refs/remotes/target/main', 'HEAD') -AllowFail
        if ($ancestor.ExitCode -eq 0) {
            Write-Info "merge:          fast-forward (target main is an ancestor of filtered main)"
        }
        else {
            # Target has diverged: merge filtered history into target main.
            Invoke-Git -Dir $FrDir -GitArgs @('branch', '-f', 'sync-merge', 'refs/remotes/target/main') | Out-Null
            Invoke-Git -Dir $FrDir -GitArgs @('checkout', '-q', 'sync-merge') | Out-Null
            $mergeArgs = @('merge')
            $related = Invoke-Git -Dir $FrDir -GitArgs @('merge-base', 'HEAD', $Filtered) -AllowFail
            if ($related.ExitCode -ne 0) { $mergeArgs += '--allow-unrelated-histories' }
            $mergeArgs += @('-X', 'ours', '--no-edit', '-m', "Sync backend mirror from $MainSlug @ $SourceSha", $Filtered)

            $mergeRes = Invoke-Git -Dir $FrDir -GitArgs $mergeArgs -AllowFail
            if ($mergeRes.ExitCode -eq 0) {
                Write-Info "merge:          history-preserving merge commit created"
            }
            else {
                Invoke-Git -Dir $FrDir -GitArgs @('merge', '--abort') -AllowFail | Out-Null
                Write-WarnMsg "merge into diverged backend mirror failed; falling back to snapshot commit"
                Invoke-Git -Dir $FrDir -GitArgs @('reset', '-q', '--hard', 'refs/remotes/target/main') | Out-Null
                Invoke-Git -Dir $FrDir -GitArgs @('rm', '-r', '-q', '--ignore-unmatch', '.') | Out-Null
                Invoke-Git -Dir $FrDir -GitArgs @('checkout', $Filtered, '--', '.') | Out-Null
                Invoke-Git -Dir $FrDir -GitArgs @('add', '-A') | Out-Null
                Invoke-Git -Dir $FrDir -GitArgs @('commit', '-q', '-m', "Sync from $MainSlug @ $SourceSha") | Out-Null
                $snapShort = (Invoke-Git -Dir $FrDir -GitArgs @('rev-parse', '--short', 'HEAD')).Text.Trim()
                Write-Info "snapshot commit created: $snapShort"
            }
        }
    }
    else {
        Write-Info "target is empty (first sync)"
    }

    $NewTip = (Invoke-Git -Dir $FrDir -GitArgs @('rev-parse', 'HEAD')).Text.Trim()
    if ($TargetMain -and $NewTip -eq $TargetMain) {
        Write-Info "SKIP: no new changes to push"
        Write-Log ""
        return
    }

    if (-not (Test-PrePush -Dir $FrDir -Tip $NewTip)) {
        throw "pre-push checks failed for backend mirror"
    }
    Push-Tip -Dir $FrDir -Url $Url -Repo $Repo -OldTip $TargetMain -NewTip $NewTip
    Write-Log ""
}

# --- Main -------------------------------------------------------------------
$script:ExitCode = 0
$Work = Join-Path ([System.IO.Path]::GetTempPath()) ("sync-repos-" + [guid]::NewGuid().ToString('N'))
$SourceSha = ''

try {
    New-Item -ItemType Directory -Path $Work -Force | Out-Null

    # Resolve targets.
    $Targets = @()
    if ($Only.Count -eq 0 -or ($Only -contains 'all')) {
        $Targets = $AllTargets
    }
    else {
        foreach ($t in $Only) {
            $item = $t.Trim().ToLowerInvariant()
            if ($item -eq 'all') { $Targets = $AllTargets; break }
            if ($AllTargets -notcontains $item) {
                throw "Unknown target '$t' (expected customer, rider, admin, backend or all)"
            }
            if ($Targets -notcontains $item) { $Targets += $item }
        }
    }

    # Default source: the repo containing this script (scripts\..).
    if (-not $Source) {
        $Source = Split-Path -Parent $PSScriptRoot
    }

    # Auth: hand credentials to git through a temporary GIT_ASKPASS helper.
    # With SYNC_TOKEN set, use it directly; otherwise read the local git
    # credential helper once (git credential fill) and feed git push from there.
    $askpass = Join-Path $Work 'askpass.cmd'
    if ($env:SYNC_TOKEN) {
        $askLines = @(
            '@echo off',
            'setlocal',
            'set "prompt=%~1"',
            'if "%prompt:Username=%"=="%prompt%" (',
            '  echo %SYNC_TOKEN%',
            ') else (',
            '  echo x-access-token',
            ')'
        )
        $authDesc = 'SYNC_TOKEN environment variable'
    }
    else {
        $fillOut = @("protocol=https`nhost=github.com`n`n" | & git credential fill 2>$null)
        $fillCode = $LASTEXITCODE
        $credUser = ''
        $credPass = ''
        foreach ($line in $fillOut) {
            $s = $line.ToString()
            if ($s -match '^username=(.*)$') { $credUser = $Matches[1] }
            if ($s -match '^password=(.*)$') { $credPass = $Matches[1] }
        }
        if ($fillCode -ne 0 -or -not $credUser -or -not $credPass) {
            throw 'Could not obtain GitHub credentials. Set SYNC_TOKEN or sign in with your git credential manager (e.g. git credential-manager login).'
        }
        $env:GIT_SYNC_USER = $credUser
        $env:GIT_SYNC_PASS = $credPass
        $askLines = @(
            '@echo off',
            'setlocal',
            'set "prompt=%~1"',
            'if "%prompt:Username=%"=="%prompt%" (',
            '  echo %GIT_SYNC_PASS%',
            ') else (',
            '  echo %GIT_SYNC_USER%',
            ')'
        )
        $authDesc = 'local git credential helper'
    }
    [System.IO.File]::WriteAllLines($askpass, $askLines, (New-Object System.Text.ASCIIEncoding))
    $env:GIT_ASKPASS = $askpass
    $env:GIT_TERMINAL_PROMPT = '0'

    if (-not $env:SYNC_COMMIT_NAME) { $env:SYNC_COMMIT_NAME = 'BD QuickMart Sync' }
    if (-not $env:SYNC_COMMIT_EMAIL) { $env:SYNC_COMMIT_EMAIL = 'sync@bdquickmart.local' }
    $env:GIT_AUTHOR_NAME = $env:SYNC_COMMIT_NAME
    $env:GIT_AUTHOR_EMAIL = $env:SYNC_COMMIT_EMAIL
    $env:GIT_COMMITTER_NAME = $env:SYNC_COMMIT_NAME
    $env:GIT_COMMITTER_EMAIL = $env:SYNC_COMMIT_EMAIL

    if ($DryRun) { $modeLabel = 'DRY-RUN (nothing will be pushed)' } else { $modeLabel = 'LIVE' }
    Write-Log "BD QuickMart repo sync - $modeLabel"
    Write-Log "Source: $Source (branch $Branch)"
    Write-Log "Auth:   $authDesc"
    Write-Log ""

    # Source clone.
    $srcCloneDir = Join-Path $Work 'source'
    if ($Source -match '^(https?://|git@|ssh://)') {
        $srcRes = Invoke-Git -Dir $Work -GitArgs @('clone', '-q', '--no-hardlinks', '--single-branch', '--branch', $Branch, $Source, $srcCloneDir) -AllowFail
        if ($srcRes.ExitCode -ne 0) {
            foreach ($l in $srcRes.Lines) { Write-Host "      $l" }
            throw "Could not clone source $Source"
        }
    }
    else {
        if (-not (Test-Path -LiteralPath $Source)) { throw "Source directory does not exist: $Source" }
        $srcFull = (Resolve-Path -LiteralPath $Source).Path
        $headCheck = Invoke-Git -Dir $srcFull -GitArgs @('rev-parse', '--git-dir') -AllowFail
        if ($headCheck.ExitCode -ne 0) { throw "Source is not a git repository: $srcFull" }
        $localCheck = Invoke-Git -Dir $srcFull -GitArgs @('rev-parse', '--verify', "refs/heads/$Branch") -AllowFail
        if ($localCheck.ExitCode -ne 0) { throw "Local source has no branch '$Branch'" }
        $localMain = $localCheck.Text.Trim()
        $originCheck = Invoke-Git -Dir $srcFull -GitArgs @('rev-parse', '--verify', "refs/remotes/origin/$Branch") -AllowFail
        if ($originCheck.ExitCode -eq 0 -and -not $AllowUnpushed) {
            $originMain = $originCheck.Text.Trim()
            if ($localMain -ne $originMain) {
                throw ("Local '$Branch' ({0}) differs from origin/$Branch ({1}). Push/pull first, or pass -AllowUnpushed." -f $localMain.Substring(0, 7), $originMain.Substring(0, 7))
            }
        }
        $srcRes = Invoke-Git -Dir $Work -GitArgs @('clone', '-q', '--no-hardlinks', '--single-branch', '--branch', $Branch, $srcFull, $srcCloneDir) -AllowFail
        if ($srcRes.ExitCode -ne 0) {
            foreach ($l in $srcRes.Lines) { Write-Host "      $l" }
            throw "Could not clone local source $srcFull"
        }
    }

    $SourceSha = (Invoke-Git -Dir $srcCloneDir -GitArgs @('rev-parse', '--short', 'HEAD')).Text.Trim()
    Write-Log "Syncing main @ $SourceSha"
    Write-Log ""

    foreach ($name in $Targets) {
        if ($name -eq 'backend') {
            Invoke-BackendTarget
        }
        else {
            Invoke-AppTarget -Name $name
        }
    }

    if ($DryRun) {
        Write-Log "Dry-run complete. Nothing was pushed."
    }
    else {
        Write-Log "Sync complete."
    }
}
catch {
    Write-ErrMsg $_.Exception.Message
    $script:ExitCode = 1
}
finally {
    Remove-Item -LiteralPath $Work -Recurse -Force -ErrorAction SilentlyContinue
}

exit $script:ExitCode
