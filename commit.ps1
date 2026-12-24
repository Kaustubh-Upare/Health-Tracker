# Commits and pushes this project under YOUR Git identity.
# Usage:
#   powershell -ExecutionPolicy Bypass -File .\commit.ps1 -Message "First version" -RemoteUrl https://github.com/<you>/<repo>.git
# -RemoteUrl is only needed the first time.
param(
    [Parameter(Mandatory = $true)][string]$Message,
    [string]$RemoteUrl
)
Set-Location $PSScriptRoot

Write-Host "This commit will be authored by: $(git config user.name) <$(git config user.email)>"
if ((Read-Host "Correct? (y/n)") -ne 'y') {
    Write-Host 'Set the right one for this project, then run the script again:'
    Write-Host '  git config user.name "Your Name"'
    Write-Host '  git config user.email "you@example.com"'
    exit 1
}

if ($RemoteUrl) {
    if (git remote) { git remote set-url origin $RemoteUrl } else { git remote add origin $RemoteUrl }
}
if (-not (git remote)) { Write-Host 'No remote yet. Run again with -RemoteUrl.'; exit 1 }

git add -A
git update-index --chmod=+x gradlew
git status --short
git commit -m $Message
if ($LASTEXITCODE -ne 0) { Write-Host 'Nothing new to commit, pushing existing commits.' }
git branch -M main
git push -u origin main
