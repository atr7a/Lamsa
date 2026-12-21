# Lamsa Agent Growth Audit & 10-Step Execution Plan

**Audit date:** 2026-12-21  
**Repository baseline:** `atr7a/Lamsa`, default branch `main`  
**Base commit:** `9bc791b9e04f3b7c600eae44c8e9808aa45c06e6`  
**Scope:** public discoverability, GitHub conversion, search/GEO, Android distribution, community readiness. This is an evidence snapshot, not a claim of completed campaign execution.

## Executive findings

Lamsa already has substantial discoverability foundations: bilingual landing pages, technical documentation, topic-specific guides, comparison pages, `robots.txt`, `sitemap.xml`, `llms.txt`, `llms-full.txt`, JSON-LD, GitHub release APK, and a detailed README. The highest-value next move is not another broad SEO page batch. It is validating the funnel and making the existing assets more measurable and trustworthy.

The clearest public baseline gap is GitHub conversion: the repository currently shows **1 star, 0 forks, and 3 open issues**. The latest observed release is **v0.2.8**, published 2026-12-19; its APK asset is 62,417,520 bytes and had 76 downloads at the time of this API snapshot. These are point-in-time public counters, not unique installs or active users.

## Baseline snapshot

| Area | Observed state | Evidence / limitation |
|---|---|---|
| GitHub repository | Public, MIT, Kotlin, default branch `main`, not archived | GitHub repository API, 2026-12-21 |
| Stars / forks / issues | 1 star / 0 forks / 3 open issues | Public repository API snapshot; recheck before comparing later |
| Repository topics | `ai-agent`, `android-ai-agent`, `arabic-ai`, `composio`, `jetpack-compose`, `kotlin`, `lamsa`, `mcp`, `mobile-coding-agent`, `shizuku` | Current repository metadata |
| Latest release | v0.2.8, published 2026-12-19 | GitHub Releases API |
| Latest APK | 62,417,520 bytes; 76 downloads in the observed snapshot | Release asset count is not unique installs |
| Open pull request | PR #46, “Install Vercel Web Analytics integration”, open at audit time | Do not duplicate or overwrite this work |
| Website | Arabic root and English `/en/`; feature, architecture, build, docs, guide and comparison navigation | Live English landing page and repository files |
| Search foundations | Canonical, hreflang, robots meta, Open Graph, Twitter metadata, JSON-LD SoftwareApplication/Organization/WebSite/FAQPage | Inspected Arabic and English landing page source |
| Crawl resources | `robots.txt`, `sitemap.xml`, `llms.txt`, `llms-full.txt` exist in repository | File presence verified; successful fetch/indexing is a separate check |
| Content | Bilingual guides, FAQ, alternatives and Android-agent comparison pages already exist | Sitemap and `llms.txt` resource map |
| Search Console / analytics | Not verified in this audit | No authenticated GSC/analytics performance export available |
| App-store listing | No Google Play listing verified | Treat GitHub Releases/Obtainium as current distribution paths until verified |

## Gingiris skills reviewed and adaptation

Canonical source: [Gingiris-1031/gingiris-skills](https://github.com/Gingiris-1031/gingiris-skills), including its current README and catalog. The catalog identifies dedicated packages for SEO/GEO, open-source marketing, mobile ASO, user interviews, competitor research, content operations, README conversion, and AI-search citation tracking.

| Skill / method | Apply to Lamsa | Adaptation / boundary |
|---|---|---|
| `gr-oss-marketing` | Go/Fix/No-Go launch contract, funnel measurement, proof-led demo, channel-specific distribution | Keep its anti-star-farming rules. Ignore mass outreach, follower-DM and artificial engagement tactics. |
| `gingiris-seo-geo` + `gr-seo-patrol` | Intent map, page ownership, live-SERP validation, technical crawl checks, search-performance review | Existing site already has many foundations. Improve and measure existing pages before adding more. |
| `gr-geo-cite` | Frozen query set, exact citation URL capture, separate mentions from citations | No claim of AI-search visibility without repeated, timestamped observations. |
| `gr-readme` | First-screen clarity, proof, quick start, screenshot-led explanation | README is already detailed and must not be rewritten as part of this audit. |
| `gingiris-aso-growth` + `gr-aso` | Store/distribution listing copy, localized creative, install-to-activation measurement | No Play listing is verified; apply APK/Obtainium metadata and Android distribution hygiene, not fictitious store ranking tactics. |
| `competitor-research-playbook` + `gr-competitor` | Separate direct competitors from research frameworks and channel references; date evidence | Do not compare unlike products as if they were identical or infer traction from stars alone. |
| `gingiris-user-interview` + `gr-user-interview` | Observe real tasks, consent-based interviews, cohort follow-up | No unsolicited outreach. Prepare a voluntary feedback flow and questions first. |
| `gr-blog-post` / content operations | One owner per search intent, source-backed articles, update useful existing pages | Avoid thin programmatic pages, repeated comparison pages and invented performance claims. |

Gingiris case-study metrics are not Lamsa forecasts. The transferable methods are the evidence discipline, page ownership, useful first-run experience, bounded experiments, and funnel measurement.

## Ten-step execution plan

### 1. Technical and commercial audit — baseline complete
- Record repository state, latest release, current topics, stars, forks, open issues, branches and PRs.
- Inspect landing pages, documentation, metadata, crawl resources and distribution paths.
- Keep GitHub PR #46 in view; do not create overlapping analytics work.
- Remaining: obtain authenticated GSC and Vercel analytics exports to measure impressions, clicks, landing-page conversion and source attribution.

### 2. Method selection — review complete
- Use the Gingiris methods listed above, prioritizing evidence, user value and repeatable measurement.
- Exclude purchased stars, star exchanges, vote coordination, bulk unsolicited messages and undisclosed promotions.
- Treat a GitHub star as an interest signal, not activation or product-market fit.

### 3. Web discovery research — initial public SERP sample complete
Initial query clusters:
- **High intent:** Android AI agent, AI phone agent for Android, Android AI assistant that can use apps.
- **Automation intent:** no-root Android automation, Android Accessibility AI agent, Shizuku automation assistant.
- **Developer intent:** open-source Android agent, mobile coding agent Android, MCP client Android.
- **Arabic intent:** وكيل ذكاء اصطناعي للهاتف أندرويد، أتمتة أندرويد بدون روت، مساعد برمجة أندرويد، وكيل هاتف ذكي عربي.

Observed: the live search surface returns Lamsa’s English landing page, docs, Arabic/English technical guides and DEV.to posts. This proves discoverability in the sampled search surface only; it does not prove Google indexing, rank stability, query volume or conversion.

### 4. SEO/GEO — foundations present; measurement is P0
Already present in source:
- Canonical and reciprocal Arabic/English hreflang on landing pages.
- Open Graph and Twitter card metadata.
- JSON-LD graph with Organization, WebSite, SoftwareApplication and visible FAQ content.
- `robots.txt`, `sitemap.xml`, `llms.txt` and `llms-full.txt`.
- Bilingual guides and comparison pages with internal navigation.

Next actions:
1. Verify sitemap URL responses and submitted/indexed status in Google Search Console and Bing Webmaster Tools.
2. Export 28-day and 90-day query/page/country/device performance; keep date ranges fixed.
3. Audit canonical/hreflang parity and 404/redirects across the sitemap.
4. Track a frozen GEO prompt set in Arabic and English, recording exact answer, source list, linked citations, date and model/interface.
5. Update existing pages only where query evidence and user questions show a gap.

Do not add more near-duplicate “AI agent” pages until the current page set has been measured.

### 5. GitHub discoverability — strong base; conversion experiment next
- README currently has a branded hero, APK/Obtainium/website/license badges, screenshots, quick start, capabilities, update-safety notes and contact channels.
- Current topics are relevant but can be tested against real discovery queries; do not add generic tags solely for volume.
- The public repository metadata is concise (“Open-source AI phone agent for Android.”); a future description experiment should clarify the distinctive combination of no-root Android agent + mobile coding workspace + Plan/Build.
- README was not edited in this audit.
- Next: test whether the first screen communicates target user, Android requirements, key differentiators, and the safest first action in under one screen on mobile.

### 6. Competitor and referral analysis — initial sample complete
| Project | Public positioning observed | Useful comparison axis |
|---|---|---|
| [PalmClaw](https://github.com/ModalityDance/PalmClaw) | Native on-device mobile agent framework; 1.2k stars and 106 forks in sampled result | Framework vs installable consumer app; local agent loop and structured device tools |
| [Open-AutoGLM](https://github.com/zai-org/Open-AutoGLM) | Open phone-agent model/framework; 26.8k stars in sampled result | Model/framework ecosystem and ADB-oriented research workflows |
| [PhoneClaw](https://github.com/rohanarun/phoneclaw) | No-root Android automation agent; 583 stars and 100 forks in sampled result | Automation breadth, scripting, recurring tasks |
| [DroidClaw](https://github.com/finettt/DroidClaw) | Native Android assistant with device and sandbox tools; 35 stars in sampled result | On-device tooling and developer workflow |
| [4AIs / openclaw-android](https://github.com/8crsk/openclaw-android) | On-device OpenClaw gateway, BYOK, Accessibility | Gateway architecture and app integration |

Star counts above are search-result snapshots and can change. PalmClaw is a research/framework comparison; Open-AutoGLM is a framework/model reference; neither should be described as a like-for-like app competitor without qualification.

Lamsa’s defensible positioning to test: a native bilingual Android app that combines supported phone assistance, local coding workspace, Plan/Build review separation, user-configured BYOK and MCP, and explicit permission boundaries. Competitor pages should remain fair, dated, and linked to primary sources.

### 7. Content system — prioritize refresh over volume
Recommended sequence:
1. One concise “What Lamsa can and cannot do” page with supported-device requirements and limitations.
2. A first-run guide: APK install → provider key → optional Accessibility → first safe Plan task → reviewed Build task.
3. A technical walkthrough of Plan/Build with a real, reproducible example and screenshots.
4. A permission/security explainer that clearly distinguishes local encryption at rest from provider API transmission.
5. A device/OEM compatibility report based on consented, reproducible user reports.
6. Update comparison pages only when competitor primary-source facts change.

Each article should have a single intent owner, firsthand evidence, a visible update date and links to docs/release. No synthetic testimonials or unsupported “best” claims.

### 8. Android distribution / ASO — listing audit partial
- Latest verified distribution is GitHub Releases; the website also exposes Obtainium auto-update.
- Latest release v0.2.8 has a signed APK asset and SHA-256 asset in the public release record.
- No Play Store listing was verified, so Play keyword ranking or store conversion cannot be claimed.
- Prepare a reusable listing pack: short description, long description, localized screenshots, feature graphic, minimum requirements, permissions explanation, release notes and privacy/security answers.
- Measure release-page visits → APK downloads → successful first-run setup → first completed task. APK download counts are not installs.

### 9. Community, UGC and contribution readiness — draft-only
Prepare (do not send/publish):
- A voluntary 5-minute feedback form focused on device model, Android version, task attempted, expected/actual result and optional redacted logs.
- Interview prompts: “Show the last task you tried”; “What did you do before Lamsa?”; “Where did Plan/Build help or block you?”; “Which permission felt unclear?”; “What made you stop?”
- Issue templates for bug reports and feature requests, asking for app version/device/Android version and redaction of API keys, tokens, personal data and screenshots containing private content.
- A 30–60 second demo outline showing one real task, permission review, Plan, approved Build and verification.
- A contribution guide that points to reproducible issues and safe local build/test commands.

Only invite people through a channel where they have opted in; do not contact creators or users as part of this run.

### 10. Genuine GitHub star growth and measurement — baseline set
Funnel:
`qualified discovery → repository visit → install/download → first successful task → repeat use → voluntary star/fork → issue/PR`.

Track weekly:
- Search impressions, clicks, CTR, query/page/country/device (GSC).
- Landing-page → GitHub click and release-page click (analytics).
- Release asset downloads (GitHub) and first-run/first-task events (opt-in analytics or voluntary survey).
- Stars, forks, unique contributors, issue quality, PRs and time-to-first-response.
- Retention only when measured with a defined cohort and denominator.

Initial 30-day experiment targets (hypotheses, not promises):
- 100 qualified repository visits from attributable sources.
- 20 verified first-run feedback submissions or equivalent consented onboarding observations.
- 5 useful external issues/feedback reports and 2 contribution-quality PRs.
- 5–15 additional voluntary stars, only if earned through relevant discovery and product value.
Stop or revise if traffic rises without first-run success, or if new users repeatedly hit the same setup/permission failure.

## Priority queue

### P0 — fix measurement and first-run friction
1. Verify GSC/Bing ownership, sitemap submission and index coverage.
2. Add/verify a small event set for landing → GitHub → release → first task, respecting consent and privacy.
3. Resolve top onboarding blockers from real user/device evidence.
4. Check existing PR #46 analytics integration before any additional instrumentation.

### P1 — conversion and evidence
1. Run a mobile first-screen comprehension test on README and landing pages without rewriting blindly.
2. Produce one real 45-second demo and one first-run walkthrough.
3. Publish/refresh the permission and security explainer with source-backed claims.
4. Run 5–8 voluntary usability sessions across different Android OEMs; sample size is exploratory, not statistically representative.

### P2 — distribution and ecosystem
1. Prepare a release listing pack and localization variants.
2. Identify relevant Android/open-source directories and editorial opportunities; validate submission rules before any outreach.
3. Develop a monthly release/roadmap update and contributor spotlight only when there is real activity.
4. Revisit Product Hunt/HN only if the audience fit, demo quality and maintainer response capacity justify it.

## Evidence and source register

- [Gingiris skills monorepo](https://github.com/Gingiris-1031/gingiris-skills) — current README/catalog and reviewed skill files.
- [Lamsa repository](https://github.com/atr7a/Lamsa) — repository metadata, README, website files, release and branch/PR state.
- [Lamsa English landing page](https://www.lamsa-agent.cv/en/) and [technical docs](https://www.lamsa-agent.cv/en/docs/).
- [Lamsa llms.txt](https://www.lamsa-agent.cv/llms.txt) and [full reference](https://www.lamsa-agent.cv/llms-full.txt).
- [Latest release](https://github.com/atr7a/Lamsa/releases/tag/v0.2.8).
- [DEV.to launch article, Dec 19 2026](https://dev.to/atr7a/i-built-lamsa-agent-an-open-source-ai-phone-agent-and-coding-workspace-for-android-no-root-2g5j).
- [Arabic DEV.to article, Dec 20 2026](https://dev.to/atr7a/bnyt-wkyl-dhk-stny-lndrwyd-yshtgl-mbshr-mn-lhtf-bdwn-rwt-2lh1).
- [PalmClaw](https://github.com/ModalityDance/PalmClaw), [Open-AutoGLM](https://github.com/zai-org/Open-AutoGLM), [PhoneClaw](https://github.com/rohanarun/phoneclaw), [DroidClaw](https://github.com/finettt/DroidClaw), [4AIs](https://github.com/8crsk/openclaw-android).

## Change log

- 2026-12-21: Created this evidence-backed growth audit and prioritized execution plan on a dedicated branch. No production website, README, release, signing, secrets, domain, or analytics configuration was changed.
