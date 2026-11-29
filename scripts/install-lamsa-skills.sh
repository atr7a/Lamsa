#!/usr/bin/env bash
set -uo pipefail

SCRIPT_DIR="$(cd -- "$(dirname -- "${BASH_SOURCE[0]}")" && pwd)"
REPO_ROOT="$(cd -- "$SCRIPT_DIR/.." && pwd)"
cd "$REPO_ROOT"

echo "Lamsa Skills installer"

if ! command -v npx >/dev/null 2>&1; then
  echo "ERROR: Node.js/npm/npx not found. Install Node.js first." >&2
  exit 1
fi

repos=(
  "obra/superpowers"
  "mattpocock/skills"
  "anthropics/skills"
  "affaan-m/everything-claude-code"
  "trailofbits/skills"
  "GuillemRoca/agent-skills-android"
  "Drjacky/claude-android-ninja"
  "almasumdev/awesome-kotlin-android-agent-skills"
)

failures=()
for repo in "${repos[@]}"; do
  echo
  echo "Installing: $repo"
  if ! npx -y skills add "$repo" -y; then
    echo "WARNING: failed to install $repo; continuing." >&2
    failures+=("$repo")
  fi
done

for skill in \
  ".agents/skills/lamsa-android-kotlin-ui/SKILL.md" \
  ".agents/skills/lamsa-production-data-continuity/SKILL.md"; do
  if [[ ! -f "$skill" ]]; then
    echo "ERROR: required Lamsa skill missing: $skill" >&2
    exit 1
  fi
done

echo
echo "Lamsa-specific skills are present in .agents/skills."
if (( ${#failures[@]} > 0 )); then
  printf 'Some upstream collections failed: %s\n' "${failures[*]}" >&2
  exit 2
fi
echo "All requested skill sources were processed. Review third-party skills before granting tools or permissions."
