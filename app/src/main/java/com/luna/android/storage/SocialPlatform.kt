package com.luna.android.storage

/** Platforms Luna can keep an optional, user-initiated web session for. Pure Kotlin so it can be unit-tested. */
enum class SocialPlatform(
    val id: String,
    val label: String,
    val loginUrl: String,
    /** Hosts (and their subdomains) the login WebView may open and cookies may be sent to. */
    val hostSuffixes: List<String>,
    /** Cookie origins read after login and restored on start; the first one is the primary origin. */
    val origins: List<String>,
    /** The session is present when every cookie name of at least one group has a non-blank value. */
    private val sessionGroups: List<Set<String>>,
    /** Key used in SessionVault; Instagram keeps its legacy key so existing sessions survive the upgrade. */
    val vaultKey: String = id,
) {
    Instagram(
        "instagram", "Instagram", "https://www.instagram.com/accounts/login/",
        listOf("instagram.com"), listOf("https://www.instagram.com"),
        listOf(setOf("sessionid")), vaultKey = "instagram.com",
    ),
    Facebook(
        "facebook", "Facebook", "https://www.facebook.com/login/",
        listOf("facebook.com"), listOf("https://www.facebook.com"),
        listOf(setOf("c_user", "xs")),
    ),
    X(
        "x", "X (Twitter)", "https://x.com/i/flow/login",
        listOf("x.com", "twitter.com"), listOf("https://x.com", "https://twitter.com"),
        listOf(setOf("auth_token", "ct0")),
    ),

    // Threads signs in through Instagram, so its session is the instagram.com `sessionid`.
    Threads(
        "threads", "Threads", "https://www.threads.com/login",
        listOf("threads.com", "threads.net", "instagram.com"),
        listOf("https://www.threads.com", "https://www.threads.net", "https://www.instagram.com"),
        listOf(setOf("sessionid")),
    ),
    TikTok(
        "tiktok", "TikTok", "https://www.tiktok.com/login",
        listOf("tiktok.com"), listOf("https://www.tiktok.com"),
        listOf(setOf("sessionid"), setOf("sid_tt")),
    ),
    Pinterest(
        "pinterest", "Pinterest", "https://www.pinterest.com/login/",
        listOf("pinterest.com"), listOf("https://www.pinterest.com"),
        listOf(setOf("_pinterest_sess")),
    );

    /** Cookie names that are HttpOnly on the platform; restored as such. */
    val sessionCookieNames: Set<String> get() = sessionGroups.flatten().toSet()

    fun ownsHost(host: String?): Boolean {
        val h = host?.lowercase() ?: return false
        return hostSuffixes.any { h == it || h.endsWith(".$it") }
    }

    /** [cookieHeaders] are `Cookie`-style strings (`a=b; c=d`), one per origin. */
    fun hasSession(cookieHeaders: Collection<String?>): Boolean {
        val values = HashMap<String, String>()
        for (header in cookieHeaders) values.putAll(parseCookieHeader(header))
        return sessionGroups.any { group -> group.all { !values[it].isNullOrBlank() } }
    }

    companion object {
        fun forHost(host: String?): List<SocialPlatform> = entries.filter { it.ownsHost(host) }
    }
}

internal fun parseCookieHeader(header: String?): Map<String, String> {
    if (header.isNullOrBlank()) return emptyMap()
    val out = LinkedHashMap<String, String>()
    for (pair in header.split(';')) {
        val idx = pair.indexOf('=')
        if (idx <= 0) continue
        out[pair.substring(0, idx).trim()] = pair.substring(idx + 1).trim().removeSurrounding("\"")
    }
    return out
}

/** Vault payload: one `origin<TAB>cookieHeader` line per origin. Cookie headers never contain tabs or newlines. */
fun encodeSession(byOrigin: Map<String, String>): String =
    byOrigin.entries.filter { it.value.isNotBlank() }.joinToString("\n") { "${it.key}\t${it.value}" }

/** Also reads the legacy payload (a bare cookie header) as belonging to [defaultOrigin]. */
fun decodeSession(payload: String, defaultOrigin: String): Map<String, String> {
    val out = LinkedHashMap<String, String>()
    for (line in payload.lineSequence()) {
        if (line.isBlank()) continue
        val tab = line.indexOf('\t')
        if (tab < 0) out[defaultOrigin] = line else out[line.substring(0, tab)] = line.substring(tab + 1)
    }
    return out
}
