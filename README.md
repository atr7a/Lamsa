<p align="center">
  <img src="website/public/favicon.svg" width="64" height="64" alt="">
</p>

<h1 align="center">Lamsa</h1>

<p align="center">An open source AI agent for Android.</p>

<p align="center">
  <a href="https://github.com/atr7a/Lamsa/actions/workflows/ci.yml"><img alt="Build" src="https://img.shields.io/github/actions/workflow/status/atr7a/Lamsa/ci.yml?branch=main&style=flat-square"></a>
  <a href="LICENSE"><img alt="MIT License" src="https://img.shields.io/badge/license-MIT-blue?style=flat-square"></a>
  <img alt="Android 11+" src="https://img.shields.io/badge/android-11%2B-3ddc84?style=flat-square">
</p>

<p align="center">
  <a href="https://nightly.link/atr7a/Lamsa/workflows/ci/main/lamsa-debug-apk.zip">Download</a> ·
  <a href="https://lamsa-agent.cv">Website</a> ·
  <a href="https://github.com/atr7a/Lamsa/actions">Builds</a>
</p>

<p align="center">
  <img src="website/public/assets/screen-home.webp" width="200" alt="Home screen">
  <img src="website/public/assets/screen-task.webp" width="200" alt="Running a task">
  <img src="website/public/assets/screen-device-control.webp" width="200" alt="Device control">
</p>

---

Lamsa lives on your phone and does things for you. Tell it what you want in Arabic or English and it works out the steps, changes files in your projects, uses tools through MCP, and asks before anything sensitive.

## What it does

- **Plan and Build.** In Plan mode it only reads and proposes. In Build mode it makes the changes.
- **Tools through MCP.** Connect GitHub, Vercel, Google Workspace and other MCP servers.
- **Control of your phone.** It can act inside other apps through Android's Accessibility service, or Shizuku if you have it. Nothing runs without the permissions you grant.
- **Asks first.** Sensitive actions come with a plain explanation and wait for your approval.
- **Checkpoints.** The workspace is saved before big edits, so you can go back.
- **Arabic and English.** Right-to-left layout, light and dark theme.

## Install

[Download the latest build](https://nightly.link/atr7a/Lamsa/workflows/ci/main/lamsa-debug-apk.zip), unzip it and install the APK. You need Android 11 or newer on an ARM64 device.

The link gives you the latest debug build made by GitHub Actions from `main`.

## Build from source

You need JDK 21 and the Android SDK.

```bash
git clone https://github.com/atr7a/Lamsa.git
cd Lamsa
./gradlew assembleDebug
```

The APK ends up in `app/build/outputs/apk/debug/app-debug.apk`. Run the tests with `./gradlew testDebugUnitTest`.

## Contributing

Bug reports and pull requests are welcome. Read [CONTRIBUTING.md](CONTRIBUTING.md) first. For security issues, see [SECURITY.md](SECURITY.md).

## License

MIT. See [LICENSE](LICENSE).
