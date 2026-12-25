# Repository mirror sync (main -> 4 mirrors)

`Shri7ul/BD-Quickmart-` (branch `main`) is the **single source of truth** and is
what Render and Vercel deploy. The four mirror repositories are read-only copies
that exist so each part of the project can be cloned, browsed and built on its
own. Sync is strictly one-way: **main -> mirrors**. Mirrors never push back.

| # | Main repo path | Mirror repository | Method | Protected files |
|---|---|---|---|---|
| 1 | `customer-app/` | `Shri7ul/BD-QuickMart-Customer` | `git subtree split --prefix=customer-app` + merge | `README.md`, `.gitignore` |
| 2 | `rider-app/` | `Shri7ul/BD-QuickMart-Rider` | `git subtree split --prefix=rider-app` + merge | `README.md`, `.gitignore` |
| 3 | `admin-web/` | `Shri7ul/BD-QuickMart-Admin` | `git subtree split --prefix=admin-web` + merge | `README.md`, `.gitignore` |
| 4 | Everything else (`backend/`, `ai/`, `docs/`, `infrastructure/`, `render.yaml`, `plan.md`, root docs, `scripts/`, ...) | `Shri7ul/BD-Quickmart-Backend` | `git filter-repo --invert-paths --path customer-app --path rider-app --path admin-web` | none (mirror is a pure subset of main) |

## Edit only in main

- **Never commit directly to a mirror.** Any change made in a mirror is either
  overwritten on the next sync or causes a merge/rejection that has to be fixed
  by hand.
- Make every change in `Shri7ul/BD-Quickmart-` (`main`) and let the workflow
  (or a manual sync) copy it out.
- In the three app mirrors, `README.md` and `.gitignore` belong to the mirror
  and are never overwritten by the monorepo folder's versions. Each app mirror
  `README.md` starts with a one-line mirror banner (added once, idempotent).
- Secrets, `key.properties`, `*.jks`, `*.keystore`, `*.apk`, `*.aab`, `.env`
  files (other than `.env.example`) and service-account JSON files must never
  be committed anywhere. The sync script refuses to push if any of these (or a
  blob > 50 MB, or a private key / token pattern) is found in the history it
  would publish.

## How the sync works

Script: `scripts/sync-repos.sh` (CI + Git Bash) / `scripts/sync-repos.ps1`
(Windows PowerShell). Both implement the same steps per target:

1. Clone `main` into a temp directory (`--no-hardlinks --single-branch`).
2. **App mirrors (1-3):** run a deterministic `git subtree split --prefix=<folder>`
   (same source commits always produce the same split commit IDs), clone the
   mirror, and merge the split branch into the mirror's `main`:
   - first sync: `git merge --allow-unrelated-histories -X ours`
   - later syncs: normal merge (the previous split tip is already an ancestor).
   - `-X ours` plus an explicit restore keeps the mirror's `README.md` and
     `.gitignore`; if the merge changes only protected files, the empty merge
     commit is dropped.
   - The mirror banner is prepended to `README.md` once.
3. **Backend mirror (4):** rewrite a fresh clone with
   `git filter-repo --invert-paths --path customer-app --path rider-app --path admin-web --force`
   and push the filtered `main` (fast-forward on later runs; merge if the
   mirror diverged).
4. **Fallback:** if history-preserving sync fails (e.g. `git filter-repo` is
   not installed or a merge cannot be completed), the script creates a snapshot
   commit `Sync from BD-Quickmart- @ <short-sha>` that copies the files and
   deletes removed ones (keeping `README.md` / `.gitignore` for app mirrors).
5. **No empty commits:** if a target already contains the new changes (or the
   folder did not change since the last sync), it is skipped.
6. **Pre-push checks** scan the complete history that would exist on the mirror
   for forbidden paths, blobs > 50 MB and secret-like content. Any finding
   aborts the sync before pushing.
7. **No force-push.** If a push is rejected (non-fast-forward), the script
   stops with an error and leaves the mirror untouched.
8. Pushes authenticate with `SYNC_TOKEN` (CI) or the local git credential
   helper (Windows Credential Manager). The token is passed to git through a
   temporary `GIT_ASKPASS` helper and is never printed or embedded in a URL.

### GitHub Actions workflow

`.github/workflows/sync-repos.yml` runs on every push to `main` and on manual
`workflow_dispatch`:

- Checks that the `SYNC_TOKEN` secret is configured (fails with instructions if
  not).
- Checks out `main` with `fetch-depth: 0` (full history is required for
  deterministic split/filter).
- Computes which areas changed (`customer-app/*`, `rider-app/*`, `admin-web/*`,
  everything else) and runs **one step per affected target**, each invoking
  `bash scripts/sync-repos.sh --only <target>`. A push that only touches one app
  only syncs that app's mirror (plus the backend mirror for non-app paths).
- `workflow_dispatch` syncs all four targets (targets with no changes are
  skipped by the script).
- `concurrency` prevents two sync runs from overlapping.
- The job is guarded with `if: github.repository == 'Shri7ul/BD-Quickmart-'`.
  The workflow file is part of "everything else", so a copy also lands in the
  backend mirror, but it is skipped there and can never create a sync loop.

> Do not add the workflow to the three split app repos. They only receive the
> contents of their folder, so `.github/` never appears in them.

## One-time setup: add `SYNC_TOKEN`

Create a GitHub token that can push to the four mirror repos:

- **Fine-grained PAT (recommended):** GitHub -> Settings -> Developer settings
  -> Personal access tokens -> Fine-grained tokens -> Generate new token.
  Repository access: select the four mirror repos (`BD-QuickMart-Customer`,
  `BD-QuickMart-Rider`, `BD-QuickMart-Admin`, `BD-Quickmart-Backend`).
  Repository permissions: **Contents: Read and write**. (The main repo is read
  with the workflow's built-in `GITHUB_TOKEN` during checkout, so it does not
  need to be in the token; add it with Contents: Read if you prefer one token
  for everything.)
- **Classic PAT (alternative):** scope `repo`.

Then add it to the main repository:

1. Open `https://github.com/Shri7ul/BD-Quickmart-`.
2. **Settings -> Secrets and variables -> Actions -> New repository secret**.
3. Name: `SYNC_TOKEN`; Value: the token. Save.

Until this secret exists, the `Sync mirrors` workflow fails on its first step
with an `::error::` annotation explaining exactly this. After adding it, run the
workflow once manually (Actions -> Sync mirrors -> Run workflow) or simply push
to `main`.

## Manual sync

### GitHub Actions (recommended)

Actions -> **Sync mirrors** -> **Run workflow** (branch `main`). All four
targets are checked; targets without new changes are skipped.

### Locally

Prerequisites: Git (with `git subtree`; `git filter-repo` is only needed for the
backend mirror - the script falls back to a snapshot commit if it is missing).
Authentication uses `SYNC_TOKEN` if set, otherwise the configured git
credential helper (Windows Credential Manager).

```powershell
# Windows PowerShell: preview only (no pushes)
.\scripts\sync-repos.ps1 -DryRun

# Windows PowerShell: real sync of all targets
.\scripts\sync-repos.ps1

# one target only
.\scripts\sync-repos.ps1 -Only customer
```

```bash
# Git Bash / macOS / Linux: preview only
bash scripts/sync-repos.sh --dry-run

# real sync of all targets
bash scripts/sync-repos.sh

# one target only
bash scripts/sync-repos.sh --only rider
```

Options (both scripts):

| Option | Meaning |
|---|---|
| `-DryRun` / `--dry-run` | Build the merge/snapshot commits in temp clones and run `git push --dry-run`; show what would be pushed, push nothing. |
| `-Only <list>` / `--only <list>` | Comma-separated subset of `customer`, `rider`, `admin`, `backend`, `all`. |
| `-Source <path\|url>` / `--source <path\|url>` | Source repo or URL. Default: the repo containing the script. |
| `-AllowUnpushed` / `--allow-unpushed` | With a local source, allow syncing local `main` even if it differs from `origin/main` (the script refuses by default so unpushed commits are not mirrored). |

The script prints, per target: split/filter commit, target `main`, merge result,
protected-file handling, banner status, pre-push check result and the pushed
range (or `SKIP: no new changes`).

## Recovering if a target diverges

A push is rejected when the mirror's `main` contains commits that are not in the
synced history (for example someone edited a mirror directly). The script stops
and reports `PUSH REJECTED ... not forcing`. To recover:

1. **Inspect the mirror:** clone it and run
   `git log --oneline --graph --decorate -10` and
   `git fetch origin && git log --oneline origin/main..main` to see the extra
   commits.
2. **Normal case - extra README/.gitignore edit or other manual commit:**
   re-run the sync. If the histories are related, the script merges the filtered
   history into the mirror's `main` (preserving mirror changes on conflicts); if
   they are unrelated it uses `--allow-unrelated-histories`. If that fails, it
   falls back to a snapshot commit.
3. **If the merge/snapshot still cannot be pushed** (e.g. a target was recreated
   or its history was rewritten):
   - Preferred: open a PR or revert the offending commit on the mirror so its
     `main` is an ancestor of the synced history again, then re-run the sync.
   - Last resort (manual, deliberate): delete/recreate the mirror from `main`
     using the same history-preserving commands the script runs, or push a
     snapshot commit created with
     `git commit -m "Sync from BD-Quickmart- @ <short-sha>"`. A force-push is
     never performed by the workflow or scripts; if you decide to reset a mirror
     by hand, treat it as a separate, explicit maintenance action.
4. **Never force-push the main repo**, and do not edit mirrors to "fix" them;
   fix the source in main and re-sync.

### If `SYNC_TOKEN` is missing or invalid

- Workflow log shows `SYNC_TOKEN secret is not configured` -> add the secret as
  described above.
- `remote: Invalid username or token` / `Authentication failed` -> the token
  expired or lacks **Contents: Read and write** on the target repo; regenerate
  it and update the `SYNC_TOKEN` secret.

### If `git filter-repo` or `git subtree` is missing locally

- The script falls back to a snapshot commit for the backend mirror when
  `git filter-repo` is unavailable.
- `git subtree` is required for the three app mirrors; install it (it ships with
  Git for Windows and most Git packages) or run the sync through the GitHub
  Actions workflow instead.
