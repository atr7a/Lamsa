# Lamsa agent-skill sources

The project includes two maintained Lamsa-specific skills under `.agents/skills/`.

The installer bundle also references these public repositories:

1. `obra/superpowers`
2. `mattpocock/skills`
3. `anthropics/skills`
4. `affaan-m/everything-claude-code`
5. `trailofbits/skills`
6. `GuillemRoca/agent-skills-android`
7. `Drjacky/claude-android-ninja`
8. `almasumdev/awesome-kotlin-android-agent-skills`

Repository trees can use different default branches and skill directory conventions. The installer should let the Skills CLI resolve the repository default branch rather than assuming `main`. Review third-party skills before enabling scripts or granting access to secrets and device-control tools.

## Lamsa-specific skills
- `lamsa-android-kotlin-ui`: Kotlin, Compose, RTL, navigation, accessibility and tests.
- `lamsa-production-data-continuity`: local persistence, release signing, backups, data lifecycle and truthful recovery guarantees.

The application does not execute imported skill scripts automatically. Skill text is advisory context only and cannot grant tools, MCP access, Android permissions or shell authorization.
