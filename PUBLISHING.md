# Publishing Lamsa to GitHub

This source snapshot is prepared as an independent development repository. The uploaded OpenPhoneUse archive did not contain its `.git` directory, so upstream commit history is not included; source attribution and the upstream MIT license are retained.

## Create the remote repository

1. In your GitHub account, create a new **empty** repository named `Lamsa` (do not initialize it with a README, license, or `.gitignore`).
2. Extract this source archive and open a terminal in the extracted `Lamsa` directory.
3. Initialize and push the first commit:

```bash
git init -b main
git add -A
git commit -m "Initial Lamsa 0.1.0 development snapshot"
git remote add origin https://github.com/OWNER/Lamsa.git
git push -u origin main
```

Replace `OWNER` with your GitHub username. Git will use your configured Git Credential Manager or GitHub CLI authentication; never paste a personal access token into this file or a command that is saved in shell history.

## After the first push

- Open **Actions** and allow the repository workflows to run. CI executes unit tests, lint and a debug APK build.
- Do not publish a release until CI is green and the security release gates in `AGENTS.md` and `docs/SECURITY_MODEL_AR.md` are met.
- For a signed release only, configure the four `RELEASE_*` GitHub Actions secrets and `LAMSA_RELEASE_CERT_SHA256` as described in `CONTRIBUTING.md`. Use a new Lamsa signing key; do not reuse an upstream certificate by default.
- Do not upload the supplied OpenPhoneUse APK as a Lamsa release. It is not built from this modified source snapshot.
