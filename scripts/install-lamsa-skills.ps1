$ErrorActionPreference = "Stop"

# Resolve the repository from this script, not from the caller's current directory.
$RepoRoot = Split-Path -Parent $PSScriptRoot
Set-Location $RepoRoot

Write-Host "Lamsa Skills installer"
if (-not (Get-Command npx -ErrorAction SilentlyContinue)) {
    throw "Node.js/npm/npx not found. Install Node.js first."
}

$Repos = @(
    "obra/superpowers",
    "mattpocock/skills",
    "anthropics/skills",
    "affaan-m/everything-claude-code",
    "trailofbits/skills",
    "GuillemRoca/agent-skills-android",
    "Drjacky/claude-android-ninja",
    "almasumdev/awesome-kotlin-android-agent-skills"
)

$Failures = [System.Collections.Generic.List[string]]::new()
foreach ($Repo in $Repos) {
    Write-Host "`nInstalling $Repo"
    & npx -y skills add $Repo -y
    if ($LASTEXITCODE -ne 0) {
        Write-Warning "Installation failed for $Repo; continuing with remaining sources."
        $Failures.Add($Repo)
    }
}

$CustomSkills = @(
    ".agents/skills/lamsa-android-kotlin-ui/SKILL.md",
    ".agents/skills/lamsa-production-data-continuity/SKILL.md"
)
foreach ($Skill in $CustomSkills) {
    if (-not (Test-Path (Join-Path $RepoRoot $Skill))) {
        throw "Required Lamsa skill missing from repository: $Skill"
    }
}

Write-Host "`nLamsa-specific skills are present in .agents/skills."
if ($Failures.Count -gt 0) {
    Write-Warning ("Some upstream collections could not be installed: " + ($Failures -join ", "))
    exit 2
}
Write-Host "All requested skill sources were processed. Review third-party skills before granting them tools or permissions."
