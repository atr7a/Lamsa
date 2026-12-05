package com.phoneuse.i18n

/** Reviewed French translations for autonomy and security controls; missing entries fall back to English. */
internal object FrenchStrings {
    private val values = mapOf(
        "Autonomy and tools" to "Autonomie et outils",
        "Autonomy level" to "Niveau d’autonomie",
        "Guided" to "Guidé",
        "Autonomous" to "Autonome",
        "Full Power-User" to "Contrôle avancé complet",
        "The app still enforces confirmations for financial, destructive, security and credential actions." to "L’application exige toujours une confirmation pour les opérations financières, destructrices, de sécurité et les identifiants.",
        "LAN router access" to "Accès au routeur LAN",
        "Wi-Fi diagnostics" to "Diagnostic Wi-Fi",
        "File workbench" to "Gestionnaire de fichiers",
        "Notification actions" to "Actions sur les notifications",
        "Clipboard memory" to "Mémoire du presse-papiers",
        "Direct Android intents" to "Intents Android directs",
        "Routine automation" to "Automatisation des routines",
        "Device and live context" to "Contexte de l’appareil en direct",
        "Floating vision" to "Vision flottante",
        "Shizuku power tools" to "Outils avancés Shizuku",
        "Local network HTTP access; router authentication remains user-controlled." to "Accès HTTP au réseau local ; l’authentification du routeur reste sous votre contrôle.",
        "Read Wi-Fi details and scan only when Android permits it." to "Lire les informations Wi-Fi et analyser uniquement avec l’autorisation d’Android.",
        "File operations remain scoped to granted storage access." to "Les opérations sur les fichiers restent limitées aux accès de stockage accordés.",
        "Notification access and replies require Android authorization." to "L’accès aux notifications et les réponses nécessitent une autorisation Android.",
        "Clipboard history is opt-in and secret values must be redacted." to "L’historique du presse-papiers est facultatif et les secrets doivent être masqués.",
        "Launch approved Android activities without bypassing confirmation gates." to "Lancer les activités Android autorisées sans contourner les confirmations.",
        "Scheduled actions remain subject to the same execution policy." to "Les actions planifiées restent soumises à la même politique d’exécution.",
        "Device and location details are collected only with their permissions." to "Les données de l’appareil et de localisation ne sont collectées qu’avec les autorisations requises.",
        "Screen capture respects secure-window and Android restrictions." to "La capture d’écran respecte les fenêtres sécurisées et les restrictions Android.",
        "Requires a separately authorized Shizuku service; no root bypass." to "Nécessite un service Shizuku autorisé séparément ; aucun contournement du root.",
        "Guided asks before local changes. Autonomous may perform reversible local work. Full Power-User reduces routine prompts. All modes keep critical confirmations and Android permissions." to "Le mode Guidé demande confirmation avant les changements locaux. Le mode Autonome peut effectuer des opérations locales réversibles. Le mode avancé réduit les demandes courantes. Tous les modes conservent les confirmations critiques et les autorisations Android.",
    )

    fun translate(english: String): String? = values[english]
}
