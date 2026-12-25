#!/usr/bin/env bash
# sync-repos.sh - one-way sync from Shri7ul/BD-Quickmart- (main) to mirror repos.
#
# Targets:
#   customer-app/   -> Shri7ul/BD-QuickMart-Customer   (subtree split + merge)
#   rider-app/      -> Shri7ul/BD-QuickMart-Rider      (subtree split + merge)
#   admin-web/      -> Shri7ul/BD-QuickMart-Admin      (subtree split + merge)
#   everything else -> Shri7ul/BD-Quickmart-Backend    (filter-repo rewrite)
#
# Never force-pushes. Skips targets with no new changes. The three app mirrors
# keep their own README.md and .gitignore (never overwritten from the monorepo).
#
# Usage:
#   scripts/sync-repos.sh [--dry-run] [--only customer|rider|admin|backend|all]
#                         [--source <path-or-url>] [--allow-unpushed]
#
# Auth:
#   - CI: export SYNC_TOKEN (fine-grained PAT with Contents: read/write on the
#     mirror repos). It is handed to git through a temporary GIT_ASKPASS
#     helper, never printed and never placed in a URL.
#   - Local: with SYNC_TOKEN unset, the configured git credential helper
#     (e.g. Windows Credential Manager) is used.

set -uo pipefail

ORG="Shri7ul"
MAIN_SLUG="$ORG/BD-Quickmart-"
BRANCH="main"
ALL_TARGETS="customer rider admin backend"

SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
DEFAULT_SOURCE="$(cd "$SCRIPT_DIR/.." && pwd)"

DRY_RUN=0
ALLOW_UNPUSHED=0
ONLY=""
SOURCE="$DEFAULT_SOURCE"

# Paths that must never appear in any mirror (the *.example templates are fine).
FORBIDDEN_RE='(^|/)\.env($|\.)|(^|/)key\.properties$|\.jks$|\.keystore$|\.apk$|\.aab$|(^|/)id_rsa$|\.p12$|(^|/)service[-_]?account[^/]*\.json$'
SECRET_RE='-----BEGIN [A-Z ]*PRIVATE KEY-----|ghp_[A-Za-z0-9]{36}|github_pat_[A-Za-z0-9_]{20,}|AKIA[0-9A-Z]{16}|sk-[A-Za-z0-9]{32,}|xox[baprs]-[A-Za-z0-9-]{10,}|AIza[0-9A-Za-z_-]{35}|postgres(ql)?://[^:[:space:]]+:[^@[:space:]]+@'
MAX_BLOB_BYTES=52428800

usage() {
  cat <<'EOF'
Usage: scripts/sync-repos.sh [options]

Options:
  --dry-run          Show what would be pushed for each target; push nothing.
  --only <list>      Comma-separated subset of: customer, rider, admin, backend.
  --source <path>    Local git repo (default: repo containing this script) or URL.
  --allow-unpushed   With a local source, sync local main even if origin/main differs.
  -h, --help         Show this help.

Environment:
  SYNC_TOKEN         GitHub token used for pushes (else git credential helper).
  SYNC_COMMIT_NAME   Commit author/committer name for sync commits.
  SYNC_COMMIT_EMAIL  Commit author/committer email for sync commits.
EOF
}

log()  { printf '%s\n' "$*"; }
info() { printf '  %s\n' "$*"; }
warn() { printf '  WARNING: %s\n' "$*" >&2; }
err()  { printf 'ERROR: %s\n' "$*" >&2; }
fail() {
  if [ "${GITHUB_ACTIONS:-}" = "true" ]; then printf '::error::%s\n' "$*" >&2; fi
  err "$*"
  exit 1
}

while [ $# -gt 0 ]; do
  case "$1" in
    --dry-run|-DryRun) DRY_RUN=1 ;;
    --only) shift; [ $# -gt 0 ] || fail "--only needs a value"; ONLY="${ONLY:+$ONLY,}$1" ;;
    --only=*) ONLY="${ONLY:+$ONLY,}${1#*=}" ;;
    --source) shift; [ $# -gt 0 ] || fail "--source needs a value"; SOURCE="$1" ;;
    --source=*) SOURCE="${1#*=}" ;;
    --allow-unpushed) ALLOW_UNPUSHED=1 ;;
    -h|--help) usage; exit 0 ;;
    *) usage >&2; fail "Unknown argument: $1" ;;
  esac
  shift
done

# Resolve the selected targets.
if [ -z "$ONLY" ] || [ "$ONLY" = "all" ]; then
  TARGETS="$ALL_TARGETS"
else
  TARGETS=""
  old_ifs="$IFS"; IFS=','
  for t in $ONLY; do
    case "$t" in
      customer|rider|admin|backend) TARGETS="${TARGETS:+$TARGETS }$t" ;;
      all) TARGETS="$ALL_TARGETS" ;;
      *) IFS="$old_ifs"; fail "Unknown target '$t' (expected customer, rider, admin, backend or all)" ;;
    esac
  done
  IFS="$old_ifs"
fi

target_repo() {
  case "$1" in
    customer) echo "BD-QuickMart-Customer" ;;
    rider)    echo "BD-QuickMart-Rider" ;;
    admin)    echo "BD-QuickMart-Admin" ;;
    backend)  echo "BD-Quickmart-Backend" ;;
  esac
}
target_folder() {
  case "$1" in
    customer) echo "customer-app" ;;
    rider)    echo "rider-app" ;;
    admin)    echo "admin-web" ;;
    *)        echo "" ;;
  esac
}
target_url() { echo "https://github.com/$ORG/$(target_repo "$1").git"; }

WORK="$(mktemp -d "${TMPDIR:-/tmp}/sync-repos.XXXXXX")" || fail "Could not create temp directory"
cleanup() { rm -rf "$WORK"; }
trap cleanup EXIT

# --- Auth -------------------------------------------------------------------
if [ -n "${SYNC_TOKEN:-}" ]; then
  ASKPASS="$WORK/askpass.sh"
  cat > "$ASKPASS" <<'ASKPASS_EOF'
#!/bin/sh
case "$1" in
  *Username*) printf '%s\n' "x-access-token" ;;
  *) printf '%s\n' "$SYNC_TOKEN" ;;
esac
ASKPASS_EOF
  chmod +x "$ASKPASS"
  export GIT_ASKPASS="$ASKPASS"
  export GIT_TERMINAL_PROMPT=0
  # Ignore any stored credential helpers so SYNC_TOKEN is always used.
  export GIT_CONFIG_COUNT=1
  export GIT_CONFIG_KEY_0="credential.helper"
  export GIT_CONFIG_VALUE_0=""
  AUTH_DESC="SYNC_TOKEN environment variable"
else
  export GIT_TERMINAL_PROMPT=0
  AUTH_DESC="local git credential helper"
fi

export GIT_AUTHOR_NAME="${SYNC_COMMIT_NAME:-BD QuickMart Sync}"
export GIT_AUTHOR_EMAIL="${SYNC_COMMIT_EMAIL:-sync@bdquickmart.local}"
export GIT_COMMITTER_NAME="$GIT_AUTHOR_NAME"
export GIT_COMMITTER_EMAIL="$GIT_AUTHOR_EMAIL"

if [ "$DRY_RUN" = "1" ]; then MODE_LABEL="DRY-RUN (nothing will be pushed)"; else MODE_LABEL="LIVE"; fi
log "BD QuickMart repo sync - $MODE_LABEL"
log "Source: $SOURCE (branch $BRANCH)"
log "Auth:   $AUTH_DESC"
log ""

# --- Source clone -----------------------------------------------------------
case "$SOURCE" in
  http://*|https://*|git@*|ssh://*)
    SOURCE_IS_URL=1
    git clone -q --no-hardlinks --single-branch --branch "$BRANCH" "$SOURCE" "$WORK/source" \
      || fail "Could not clone source $SOURCE"
    ;;
  *)
    SOURCE_IS_URL=0
    [ -d "$SOURCE" ] || fail "Source directory does not exist: $SOURCE"
    git -C "$SOURCE" rev-parse --git-dir >/dev/null 2>&1 || fail "Source is not a git repository: $SOURCE"
    local_main="$(git -C "$SOURCE" rev-parse --verify "refs/heads/$BRANCH" 2>/dev/null)" \
      || fail "Local source has no branch '$BRANCH'"
    if origin_main="$(git -C "$SOURCE" rev-parse --verify "refs/remotes/origin/$BRANCH" 2>/dev/null)"; then
      if [ "$local_main" != "$origin_main" ] && [ "$ALLOW_UNPUSHED" != "1" ]; then
        fail "Local '$BRANCH' ($(git -C "$SOURCE" rev-parse --short "$local_main")) differs from origin/$BRANCH ($(git -C "$SOURCE" rev-parse --short "$origin_main")). Push/pull first, or pass --allow-unpushed to sync local $BRANCH anyway."
      fi
    fi
    git clone -q --no-hardlinks --single-branch --branch "$BRANCH" "$SOURCE" "$WORK/source" \
      || fail "Could not clone local source $SOURCE"
    ;;
esac

SOURCE_SHA="$(git -C "$WORK/source" rev-parse --short HEAD)" || fail "Could not read source HEAD"
log "Syncing main @ $SOURCE_SHA"
log ""

# --- Pre-push safety checks -------------------------------------------------
# Scans the complete history that would exist on the mirror after the push.
precheck() {
  local dir="$1" tip="$2" problems=0

  local paths
  paths="$(git -C "$dir" log --pretty=format: --name-only "$tip" 2>/dev/null \
    | sort -u | grep -Ei "$FORBIDDEN_RE" | grep -vE '\.example$' || true)"
  if [ -n "$paths" ]; then
    err "forbidden files found in history (secrets/keystores/build artifacts):"
    printf '%s\n' "$paths" | sed 's/^/      /' >&2
    problems=1
  fi

  local big
  big="$(git -C "$dir" rev-list --objects "$tip" 2>/dev/null \
    | git -C "$dir" cat-file --batch-check='%(objecttype) %(objectsize) %(rest)' 2>/dev/null \
    | awk -v max="$MAX_BLOB_BYTES" '$1 == "blob" && ($2 + 0) > max { path=$0; sub(/^[^ ]+ [^ ]+ /, "", path); printf "      %s (%d bytes)\n", path, $2 }' \
    | sort -u)"
  if [ -n "$big" ]; then
    err "files larger than 50 MB found in history:"
    printf '%s\n' "$big" >&2
    problems=1
  fi

  local hits
  hits="$(git -C "$dir" grep -I -l -E "$SECRET_RE" $(git -C "$dir" rev-list "$tip" 2>/dev/null) 2>/dev/null \
    | sed -E 's/^[0-9a-f]{7,}://' | sort -u || true)"
  if [ -n "$hits" ]; then
    err "secret-like content found in history (private keys / tokens / credentialed URLs):"
    printf '%s\n' "$hits" | sed 's/^/      /' >&2
    problems=1
  fi

  if [ "$problems" -ne 0 ]; then
    err "pre-push checks FAILED for $tip"
    return 1
  fi
  info "pre-push checks OK: no forbidden files, no blobs > 50 MB, no secret patterns"
  return 0
}

# --- Push helper ------------------------------------------------------------
# push_tip <repo-dir> <url> <repo-slug> <old-tip-or-empty> <new-tip> <log-file>
push_tip() {
  local dir="$1" url="$2" repo="$3" old_tip="$4" new_tip="$5" log_file="$6"
  local range_desc
  if [ -z "$old_tip" ]; then range_desc="<empty>..$new_tip"; else range_desc="$old_tip..$new_tip"; fi

  if [ "$DRY_RUN" = "1" ]; then
    if git -C "$dir" push --dry-run "$url" "HEAD:main" >"$log_file" 2>&1; then
      info "DRY-RUN: would push $range_desc to $ORG/$repo main"
    else
      err "dry-run push rejected for $ORG/$repo (nothing was pushed):"
      sed 's/^/      /' "$log_file" >&2
      return 1
    fi
  else
    if git -C "$dir" push "$url" "HEAD:main" >"$log_file" 2>&1; then
      info "PUSHED: $range_desc to $ORG/$repo main"
    else
      err "PUSH REJECTED for $ORG/$repo - not forcing. Resolve divergence manually (see docs/development/REPO_SYNC.md):"
      sed 's/^/      /' "$log_file" >&2
      if [ "${GITHUB_ACTIONS:-}" = "true" ]; then
        printf '::error::Push to %s/%s was rejected; no force-push performed.\n' "$ORG" "$repo" >&2
      fi
      return 1
    fi
  fi
  return 0
}

# --- Snapshot fallback for app mirrors --------------------------------------
# Replaces the whole tree with the folder snapshot while keeping the target's
# README.md and .gitignore.
snapshot_subtree() {
  local tdir="$1" split_tip="$2" base="$3"
  git -C "$tdir" reset -q --hard "$base" || return 1
  git -C "$tdir" rm -r -q --ignore-unmatch . || return 1
  git -C "$tdir" checkout "$split_tip" -- . || return 1
  git -C "$tdir" checkout "$base" -- README.md .gitignore || return 1
  git -C "$tdir" add -A || return 1
  git -C "$tdir" commit -q -m "Sync from $MAIN_SLUG @ $SOURCE_SHA" || return 1
  info "snapshot commit created: $(git -C "$tdir" rev-parse --short HEAD)"
  return 0
}

# --- App mirror sync (targets 1-3) ------------------------------------------
sync_app_target() {
  local name="$1" folder repo url
  folder="$(target_folder "$name")"
  repo="$(target_repo "$name")"
  url="$(target_url "$name")"

  log "== $folder/ -> $ORG/$repo =="

  # 1. Deterministic subtree split from the source clone.
  if ! git -C "$WORK/source" subtree split --prefix="$folder" -b "split-$name" >"$WORK/subtree-$name.log" 2>&1; then
    err "git subtree split failed for $folder:"
    tail -5 "$WORK/subtree-$name.log" | sed 's/^/      /' >&2
    return 1
  fi
  local split_tip
  split_tip="$(git -C "$WORK/source" rev-parse "refs/heads/split-$name")" || return 1
  info "subtree split:  $split_tip (history-preserving, deterministic)"

  # 2. Fresh clone of the target.
  local tdir="$WORK/target-$name"
  if ! git clone -q "$url" "$tdir" 2>"$WORK/clone-$name.log"; then
    err "Could not clone target $url:"
    sed 's/^/      /' "$WORK/clone-$name.log" >&2
    return 1
  fi
  git -C "$tdir" config user.name "$GIT_AUTHOR_NAME"
  git -C "$tdir" config user.email "$GIT_AUTHOR_EMAIL"

  local had_commits=1 target_main=""
  if git -C "$tdir" rev-parse --verify --quiet refs/remotes/origin/main >/dev/null; then
    git -C "$tdir" checkout -q -B main refs/remotes/origin/main || return 1
    target_main="$(git -C "$tdir" rev-parse HEAD)" || return 1
    info "target main:    $target_main"
  else
    had_commits=0
    info "target is empty (first sync)"
  fi

  git -C "$tdir" fetch -q "$WORK/source" "refs/heads/split-$name:refs/remotes/sync/split" \
    || { err "Could not fetch split commit into target clone"; return 1; }

  if [ "$had_commits" = "0" ]; then
    git -C "$tdir" checkout -q -B main "$split_tip" || return 1
  else
    # 3. Merge the split history into target main.
    if git -C "$tdir" merge-base --is-ancestor "$split_tip" "$target_main"; then
      info "merge:          split history already contained in target main"
    else
      local pre_merge="$target_main"
      local merge_args=()
      if ! git -C "$tdir" merge-base "$split_tip" "$target_main" >/dev/null 2>&1; then
        merge_args+=(--allow-unrelated-histories)
      fi
      if git -C "$tdir" merge "${merge_args[@]}" -X ours --no-edit \
           -m "Sync $folder from $MAIN_SLUG @ $SOURCE_SHA" "$split_tip" >"$WORK/merge-$name.log" 2>&1; then
        info "merge:          history-preserving merge commit created"
      else
        git -C "$tdir" merge --abort >/dev/null 2>&1 || true
        warn "history-preserving merge failed; falling back to snapshot commit"
        if ! snapshot_subtree "$tdir" "$split_tip" "$pre_merge"; then
          err "snapshot fallback failed for $folder"
          return 1
        fi
      fi

      # Never let the monorepo folder's README.md / .gitignore overwrite the target's.
      if ! git -C "$tdir" diff --quiet "$pre_merge" HEAD -- README.md .gitignore; then
        git -C "$tdir" checkout "$pre_merge" -- README.md .gitignore || return 1
        git -C "$tdir" commit -q --amend --no-edit || return 1
        info "protected:      README.md and .gitignore restored from target main"
      else
        info "protected:      README.md and .gitignore untouched"
      fi

      # Drop a merge that produced no content change (do not create empty commits).
      if [ "$(git -C "$tdir" rev-parse HEAD)" != "$pre_merge" ] && git -C "$tdir" diff --quiet "$pre_merge" HEAD; then
        git -C "$tdir" reset -q --hard "$pre_merge" || return 1
        info "merge:          no content change after protected files; dropped empty merge"
      fi
    fi
  fi

  # 4. Mirror banner in README.md (once, idempotent).
  local marker="Mirror of \`$folder\` in $MAIN_SLUG."
  if [ -f "$tdir/README.md" ]; then
    if grep -qF "$marker" "$tdir/README.md"; then
      info "banner:         already present in README.md"
    else
      if grep -q $'\r' "$tdir/README.md" 2>/dev/null; then
        { printf '> %s Do not edit here; changes are synced from the main repo.\r\n\r\n' "$marker"; cat "$tdir/README.md"; } > "$WORK/README-$name.tmp" || return 1
      else
        { printf '> %s Do not edit here; changes are synced from the main repo.\n\n' "$marker"; cat "$tdir/README.md"; } > "$WORK/README-$name.tmp" || return 1
      fi
      mv "$WORK/README-$name.tmp" "$tdir/README.md" || return 1
      git -C "$tdir" add README.md || return 1
      git -C "$tdir" commit -q -m "docs: add mirror banner to README" || return 1
      info "banner:         added to README.md"
    fi
  else
    warn "target has no README.md; banner skipped"
  fi

  # 5. Skip if nothing changed.
  local new_tip
  new_tip="$(git -C "$tdir" rev-parse HEAD)" || return 1
  if [ "$had_commits" = "1" ] && [ "$new_tip" = "$target_main" ]; then
    info "SKIP: no new changes to push"
    log ""
    return 0
  fi

  # 6. Pre-push checks + push.
  precheck "$tdir" "$new_tip" || return 1
  push_tip "$tdir" "$url" "$repo" "$target_main" "$new_tip" "$WORK/push-$name.log" || return 1
  log ""
  return 0
}

# --- Backend mirror sync (target 4) -----------------------------------------
sync_backend_target() {
  local repo url
  repo="$(target_repo backend)"
  url="$(target_url backend)"

  log "== (everything except customer-app/, rider-app/, admin-web/) -> $ORG/$repo =="

  local fr="$WORK/backend-filter"
  local filtered=""
  if git clone -q --no-hardlinks --single-branch --branch "$BRANCH" "$WORK/source" "$fr" 2>"$WORK/fr-clone.log" \
     && git -C "$fr" filter-repo --invert-paths --path customer-app --path rider-app --path admin-web --force >"$WORK/filter.log" 2>&1; then
    filtered="$(git -C "$fr" rev-parse HEAD)" || return 1
    git -C "$fr" checkout -q -B main "$filtered" || return 1
    info "filter-repo:    $filtered (history preserved, 3 app folders removed)"
  else
    warn "git filter-repo unavailable or failed; falling back to snapshot commit"
    sync_backend_snapshot
    return $?
  fi

  local target_main=""
  if git -C "$fr" ls-remote --exit-code --heads "$url" main >"$WORK/lsremote.log" 2>&1; then
    git -C "$fr" fetch -q "$url" "refs/heads/main:refs/remotes/target/main" \
      || { err "Could not fetch target main from $url"; return 1; }
    target_main="$(git -C "$fr" rev-parse refs/remotes/target/main)" || return 1
    info "target main:    $target_main"

    if git -C "$fr" diff --quiet refs/remotes/target/main HEAD; then
      info "SKIP: target content already matches main"
      log ""
      return 0
    fi

    if git -C "$fr" merge-base --is-ancestor refs/remotes/target/main HEAD; then
      info "merge:          fast-forward (target main is an ancestor of filtered main)"
    else
      # Target has diverged: merge filtered history into target main.
      git -C "$fr" branch -f sync-merge refs/remotes/target/main || return 1
      git -C "$fr" checkout -q sync-merge || return 1
      local merge_args=()
      if ! git -C "$fr" merge-base HEAD "$filtered" >/dev/null 2>&1; then
        merge_args+=(--allow-unrelated-histories)
      fi
      if git -C "$fr" merge "${merge_args[@]}" -X ours --no-edit \
           -m "Sync backend mirror from $MAIN_SLUG @ $SOURCE_SHA" "$filtered" >"$WORK/merge-backend.log" 2>&1; then
        info "merge:          history-preserving merge commit created"
      else
        git -C "$fr" merge --abort >/dev/null 2>&1 || true
        warn "merge into diverged backend mirror failed; falling back to snapshot commit"
        git -C "$fr" reset -q --hard refs/remotes/target/main || return 1
        git -C "$fr" rm -r -q --ignore-unmatch . || return 1
        git -C "$fr" checkout "$filtered" -- . || return 1
        git -C "$fr" add -A || return 1
        git -C "$fr" commit -q -m "Sync from $MAIN_SLUG @ $SOURCE_SHA" || return 1
        info "snapshot commit created: $(git -C "$fr" rev-parse --short HEAD)"
      fi
    fi
  else
    info "target is empty (first sync)"
  fi

  local new_tip
  new_tip="$(git -C "$fr" rev-parse HEAD)" || return 1
  if [ -n "$target_main" ] && [ "$new_tip" = "$target_main" ]; then
    info "SKIP: no new changes to push"
    log ""
    return 0
  fi

  precheck "$fr" "$new_tip" || return 1
  push_tip "$fr" "$url" "$repo" "$target_main" "$new_tip" "$WORK/push-backend.log" || return 1
  log ""
  return 0
}

# Snapshot fallback for the backend mirror (used only if filter-repo is missing).
sync_backend_snapshot() {
  local tdir="$WORK/target-backend" repo url
  repo="$(target_repo backend)"
  url="$(target_url backend)"
  git clone -q "$url" "$tdir" 2>"$WORK/clone-backend.log" || { err "Could not clone target $url"; return 1; }
  git -C "$tdir" config user.name "$GIT_AUTHOR_NAME"
  git -C "$tdir" config user.email "$GIT_AUTHOR_EMAIL"

  local base=""
  if git -C "$tdir" rev-parse --verify --quiet refs/remotes/origin/main >/dev/null; then
    base="$(git -C "$tdir" rev-parse refs/remotes/origin/main)" || return 1
    git -C "$tdir" checkout -q -B main "$base" || return 1
  else
    git -C "$tdir" checkout -q -B main || return 1
  fi

  git -C "$tdir" rm -r -q --ignore-unmatch . || return 1
  local f
  while IFS= read -r -d '' f; do
    mkdir -p "$(dirname "$tdir/$f")" || return 1
    cp "$WORK/source/$f" "$tdir/$f" || return 1
  done < <(git -C "$WORK/source" ls-files -z | grep -zvE '^(customer-app|rider-app|admin-web)/')
  git -C "$tdir" add -A || return 1

  if [ -n "$base" ] && git -C "$tdir" diff --cached --quiet; then
    info "SKIP: target content already matches main"
    log ""
    return 0
  fi

  git -C "$tdir" commit -q -m "Sync from $MAIN_SLUG @ $SOURCE_SHA" || return 1
  local new_tip
  new_tip="$(git -C "$tdir" rev-parse HEAD)" || return 1
  info "snapshot commit created: $(git -C "$tdir" rev-parse --short HEAD)"
  precheck "$tdir" "$new_tip" || return 1
  push_tip "$tdir" "$url" "$repo" "$base" "$new_tip" "$WORK/push-backend.log" || return 1
  log ""
  return 0
}

# --- Run --------------------------------------------------------------------
for name in $TARGETS; do
  if [ "$name" = "backend" ]; then
    sync_backend_target || { err "Sync aborted (backend mirror)."; exit 1; }
  else
    sync_app_target "$name" || { err "Sync aborted ($name mirror)."; exit 1; }
  fi
done

if [ "$DRY_RUN" = "1" ]; then
  log "Dry-run complete. Nothing was pushed."
else
  log "Sync complete."
fi
