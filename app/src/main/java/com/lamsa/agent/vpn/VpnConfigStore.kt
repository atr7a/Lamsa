package com.lamsa.agent.vpn

import android.content.Context
import android.content.SharedPreferences

/**
 * WP-10 no-root VPN layer configuration (pure JVM, fully testable):
 * - DoH provider preset or custom URL
 * - ad-block toggle backed by a built-in blocklist + user entries
 * - per-app bypass list (packages routed outside the VPN)
 */
class VpnConfigStore(private val prefs: SharedPreferences) {

    constructor(context: Context) : this(
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE),
    )

    var enabled: Boolean
        get() = prefs.getBoolean(KEY_ENABLED, false)
        set(value) = prefs.edit().putBoolean(KEY_ENABLED, value).apply()

    var dnsPreset: String
        get() = prefs.getString(KEY_DNS_PRESET, PRESET_ADGUARD) ?: PRESET_ADGUARD
        set(value) = prefs.edit().putString(KEY_DNS_PRESET, value).apply()

    var customDohUrl: String
        get() = prefs.getString(KEY_DOH_URL, "") ?: ""
        set(value) = prefs.edit().putString(KEY_DOH_URL, value.trim()).apply()

    var adblockEnabled: Boolean
        get() = prefs.getBoolean(KEY_ADBLOCK, true)
        set(value) = prefs.edit().putBoolean(KEY_ADBLOCK, value).apply()

    fun bypassPackages(): Set<String> =
        prefs.getStringSet(KEY_BYPASS, emptySet())?.filter { it.isNotBlank() }?.toSet() ?: emptySet()

    fun addBypass(packageName: String): Set<String> {
        val updated = bypassPackages() + packageName.trim()
        prefs.edit().putStringSet(KEY_BYPASS, updated).apply()
        return updated
    }

    fun removeBypass(packageName: String): Set<String> {
        val updated = bypassPackages() - packageName.trim()
        prefs.edit().putStringSet(KEY_BYPASS, updated).apply()
        return updated
    }

    fun userBlocklist(): Set<String> =
        prefs.getStringSet(KEY_BLOCKLIST, emptySet())?.filter { it.isNotBlank() }?.toSet() ?: emptySet()

    fun addUserBlockEntry(domain: String): Set<String> {
        val updated = userBlocklist() + normalizeDomain(domain)
        prefs.edit().putStringSet(KEY_BLOCKLIST, updated).apply()
        return updated
    }

    /** The effective DoH endpoint for the current preset. */
    fun dohUrl(): String {
        customDohUrl.takeIf { it.startsWith("https://") || it.startsWith("http://") }?.let { return it }
        return when (dnsPreset) {
            PRESET_CLOUDFLARE -> "https://cloudflare-dns.com/dns-query"
            PRESET_NEXTDNS -> "https://dns.nextdns.io"
            PRESET_GOOGLE -> "https://dns.google/dns-query"
            else -> "https://dns.adguard-dns.com/dns-query"
        }
    }

    /** True when [host] or any of its parents is in the built-in or user blocklist. */
    fun isAdDomain(hostRaw: String): Boolean {
        if (!adblockEnabled) return false
        val host = normalizeDomain(hostRaw)
        if (host.isBlank()) return false
        var cursor: String? = host
        while (!cursor.isNullOrBlank()) {
            if (cursor in BUILTIN_BLOCKLIST || cursor in userBlocklist()) return true
            cursor = cursor.substringAfter('.', "")
        }
        return false
    }

    companion object {
        const val PREFS_NAME = "lamsa_vpn_config_v1"
        const val PRESET_ADGUARD = "adguard"
        const val PRESET_CLOUDFLARE = "cloudflare"
        const val PRESET_NEXTDNS = "nextdns"
        const val PRESET_GOOGLE = "google"

        private const val KEY_ENABLED = "vpn_enabled"
        private const val KEY_DNS_PRESET = "vpn_dns_preset"
        private const val KEY_DOH_URL = "vpn_doh_url"
        private const val KEY_ADBLOCK = "vpn_adblock"
        private const val KEY_BYPASS = "vpn_bypass_packages"
        private const val KEY_BLOCKLIST = "vpn_user_blocklist"

        fun normalizeDomain(raw: String): String =
            raw.trim().lowercase().removePrefix("https://").removePrefix("http://")
                .substringBefore('/')
                .substringBefore(':')
                .removePrefix("www.")

        val PRESETS = listOf(PRESET_ADGUARD, PRESET_CLOUDFLARE, PRESET_NEXTDNS, PRESET_GOOGLE)

        /** Starter ad/tracking blocklist; suffix-matched against every DNS query. */
        val BUILTIN_BLOCKLIST = setOf(
            "doubleclick.net", "googleadservices.com", "googlesyndication.com", "googletagservices.com",
            "adservice.google.com", "pagead2.googlesyndication.com", "google-analytics.com",
            "googletagmanager.com", "googletagservices.com", "adnxs.com", "adsrvr.org",
            "amazon-adsystem.com", "applovin.com", "appsflyer.com", "branch.io", "chartboost.com",
            "crashlytics.com", "criteo.com", "facebook.net", "graph.facebook.com", "inmobi.com",
            "ironsrc.com", "mopub.com", "moatads.com", "outbrain.com", "scorecardresearch.com",
            "sentry.io", "smartadserver.com", "taboola.com", "tapad.com", "unityads.unity3d.com",
            "vungle.com", "yieldmo.com", "zedo.com", "adcolony.com", "admob.com",
            "analytics.tiktok.com", "ads.linkedin.com", "ads.twitter.com", "ads.yahoo.com",
            "hotjar.io", "mixpanel.com", "segment.io", "amplitude.com", "flurry.com",
        )
    }
}
