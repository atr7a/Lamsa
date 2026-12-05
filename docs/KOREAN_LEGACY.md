# Korean Legacy Localization Audit (`docs/KOREAN_LEGACY.md`)

## Policy
- **Primary Languages:** English (codebase & default UI) + Arabic (full RTL support).
- **Android Namespace & App ID:** `namespace = "com.lamsa.agent"`, `applicationId = "com.lamsa.mobile"`.

## Three-Case Handling Record
1. **Case A — Unused Strings:** Legacy Korean fallback arguments in `tr("English", "Korean")` and `values-ko` / `KoreanStrings.kt` are stripped by `scripts/sovereign_sprint0.py` during migration without breaking callers.
2. **Case B — Security / Validation Logic:** Any legacy risk or prompt rules are translated to English + Arabic (`LamsaRiskGuardTest.kt`) rather than blindly deleted, preserving full risk classification coverage.
3. **Case C — Build-Breaking Remnants:** If any remaining third-party or upstream reference cannot be removed without breaking compilation, it is left intact and tracked here rather than breaking CI.

## Verification Command
```bash
grep -rn "[가-힣]" app/src/
```
