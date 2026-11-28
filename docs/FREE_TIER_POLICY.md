# Lamsa Free-Tier & Local-First Policy

## Zero Paid Hosting or Subscriptions
Lamsa is open-source software with **no Lamsa-hosted backend, no subscription, and no managed database**. All agent logic, workspace storage, diffing, terminal sandboxing, Git snapshots, task queues, and audit logs run locally on your Android device.

## Model & Provider Options
1. **Local / On-Device & LAN Models (100% Free, Zero External Limits)**:
   - Connect via `OpenAI-compatible` (`AuthMode.COMPATIBLE`) to local servers such as **Ollama** (`http://localhost:11434/v1/`), **LM Studio** (`http://localhost:1234/v1/`), or a local `llama.cpp` HTTP server running on-device (e.g., Termux) or on your local network.
   - No API key or external account is required.
2. **Optional Pluggable Remote Providers (BYOK — Bring Your Own Key)**:
   - You may optionally configure your own API key for **OpenAI**, **Anthropic (Claude)**, **Google (Gemini)**, **xAI (Grok)**, **OpenRouter**, **Groq**, **Mistral**, **Together**, or **DeepSeek**.
   - **Important Disclosure**: External providers that offer a free tier (such as Gemini API free tier, Groq free tier, or OpenRouter `:free` models) enforce **rate limits, daily token/request caps, or may change pricing/availability at any time**. Lamsa never guarantees third-party free-tier availability and does not proxy or bill for these keys.

## CI/CD & APK Builds
- **GitHub Actions**: Open-source public repositories receive free GitHub Actions minutes under GitHub's standard public-repo terms (subject to GitHub's usage policies). Private repositories have monthly minute limits.
- Lamsa also exports clean **Project ZIP** archives directly on-device with zero external services required.
