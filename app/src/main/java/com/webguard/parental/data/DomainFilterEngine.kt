package com.webguard.parental.data

data class PopularSite(
    val id: String,
    val displayName: String,
    val subtitle: String,
    val domains: Set<String>,
    val defaultBlocked: Boolean = true,
    val matchGoogleCcTlds: Boolean = false
)

data class FilterConfig(
    val masterEnabled: Boolean = true,
    /**
     * Zero-Trust Policy (default = true):
     * Blocks ALL domains unless explicitly approved in [activeAllowedDomains],
     * [authorizedPopularSiteIds], or (when enabled) [ESSENTIAL_ANDROID_EXACT].
     */
    val blockAllWebMode: Boolean = true,
    val allowEssentialAndroid: Boolean = true,
    val authorizedPopularSiteIds: Set<String> = emptySet(),
    val blockedPopularSiteIds: Set<String> = DomainFilterEngine.DEFAULT_BLOCKED_SITE_IDS,
    val activeCustomBlockedDomains: Set<String> = emptySet(),
    val allowedDomains: Set<String> = emptySet()
) {
    val catDohAndProxies: Boolean
        get() = blockAllWebMode || DomainFilterEngine.SITE_DOH_PROXIES in blockedPopularSiteIds
}

data class FilterDecision(
    val blocked: Boolean,
    val reason: String? = null
)

object DomainFilterEngine {

    const val SITE_GOOGLE = "google"
    const val SITE_YOUTUBE = "youtube"
    const val SITE_TWITTER_X = "twitter_x"
    const val SITE_TIKTOK = "tiktok"
    const val SITE_INSTAGRAM = "instagram"
    const val SITE_FACEBOOK = "facebook"
    const val SITE_REDDIT = "reddit"
    const val SITE_SNAPCHAT = "snapchat"
    const val SITE_SEARCH_OTHER = "search_other"
    const val SITE_TWITCH_VIDEO = "twitch_video"
    const val SITE_DISCORD = "discord"
    const val SITE_ROBLOX = "roblox"
    const val SITE_AI_CHAT = "ai_chat"
    const val SITE_WIKI_PORTALS = "wiki_portals"
    const val SITE_PINTEREST = "pinterest"
    const val SITE_DOH_PROXIES = "doh_proxies"

    val POPULAR_SITES: List<PopularSite> = listOf(
        PopularSite(
            id = SITE_GOOGLE,
            displayName = "Google Search & Web",
            subtitle = "google.com, google.*, goo.gl, g.co",
            domains = setOf("google.com", "goo.gl", "g.co", "about.google", "blog.google", "search.google"),
            defaultBlocked = true,
            matchGoogleCcTlds = true
        ),
        PopularSite(
            id = SITE_YOUTUBE,
            displayName = "YouTube",
            subtitle = "youtube.com, youtu.be, googlevideo.com, ytimg.com",
            domains = setOf(
                "youtube.com", "youtu.be", "yt.be", "ytimg.com",
                "googlevideo.com", "youtube-nocookie.com", "youtubei.googleapis.com"
            ),
            defaultBlocked = true
        ),
        PopularSite(
            id = SITE_TWITTER_X,
            displayName = "X (Twitter)",
            subtitle = "x.com, twitter.com, twimg.com, t.co",
            domains = setOf("x.com", "twitter.com", "twimg.com", "t.co"),
            defaultBlocked = true
        ),
        PopularSite(
            id = SITE_TIKTOK,
            displayName = "TikTok",
            subtitle = "tiktok.com, tiktokv.com, tiktokcdn.com",
            domains = setOf("tiktok.com", "tiktokv.com", "tiktokcdn.com", "musical.ly"),
            defaultBlocked = true
        ),
        PopularSite(
            id = SITE_INSTAGRAM,
            displayName = "Instagram",
            subtitle = "instagram.com, cdninstagram.com",
            domains = setOf("instagram.com", "cdninstagram.com"),
            defaultBlocked = true
        ),
        PopularSite(
            id = SITE_FACEBOOK,
            displayName = "Facebook & Threads",
            subtitle = "facebook.com, fb.com, fbcdn.net, threads.net",
            domains = setOf("facebook.com", "fb.com", "fbcdn.net", "threads.net"),
            defaultBlocked = true
        ),
        PopularSite(
            id = SITE_REDDIT,
            displayName = "Reddit",
            subtitle = "reddit.com, redd.it, redditmedia.com",
            domains = setOf("reddit.com", "redd.it", "redditstatic.com", "redditmedia.com"),
            defaultBlocked = true
        ),
        PopularSite(
            id = SITE_SNAPCHAT,
            displayName = "Snapchat",
            subtitle = "snapchat.com, sc-cdn.net",
            domains = setOf("snapchat.com", "sc-cdn.net"),
            defaultBlocked = true
        ),
        PopularSite(
            id = SITE_SEARCH_OTHER,
            displayName = "Bing, DuckDuckGo & Yahoo",
            subtitle = "bing.com, duckduckgo.com, yahoo.com, brave search...",
            domains = setOf(
                "bing.com", "duckduckgo.com", "duck.com", "yahoo.com",
                "yandex.com", "yandex.ru", "baidu.com", "ecosia.org",
                "startpage.com", "search.brave.com", "ask.com", "aol.com",
                "qwant.com", "dogpile.com", "kagi.com", "msn.com"
            ),
            defaultBlocked = true
        ),
        PopularSite(
            id = SITE_TWITCH_VIDEO,
            displayName = "Twitch, Vimeo & Video",
            subtitle = "twitch.tv, vimeo.com, dailymotion.com, kick.com",
            domains = setOf("twitch.tv", "jtvnw.net", "vimeo.com", "dailymotion.com", "rumble.com", "kick.com", "bilibili.com"),
            defaultBlocked = true
        ),
        PopularSite(
            id = SITE_DISCORD,
            displayName = "Discord",
            subtitle = "discord.com, discordapp.com, discord.gg",
            domains = setOf("discord.com", "discordapp.com", "discord.gg"),
            defaultBlocked = true
        ),
        PopularSite(
            id = SITE_ROBLOX,
            displayName = "Roblox",
            subtitle = "roblox.com, rbxcdn.com",
            domains = setOf("roblox.com", "rbxcdn.com"),
            defaultBlocked = true
        ),
        PopularSite(
            id = SITE_AI_CHAT,
            displayName = "ChatGPT & AI Chatbots",
            subtitle = "chatgpt.com, openai.com, claude.ai, character.ai",
            domains = setOf(
                "chatgpt.com", "openai.com", "claude.ai", "perplexity.ai",
                "character.ai", "poe.com", "grok.com", "copilot.microsoft.com",
                "gemini.google.com"
            ),
            defaultBlocked = true
        ),
        PopularSite(
            id = SITE_WIKI_PORTALS,
            displayName = "Wikipedia, Fandom & Quora",
            subtitle = "wikipedia.org, fandom.com, quora.com, archive.org",
            domains = setOf("wikipedia.org", "wikimedia.org", "fandom.com", "wikia.com", "quora.com", "medium.com", "archive.org"),
            defaultBlocked = true
        ),
        PopularSite(
            id = SITE_PINTEREST,
            displayName = "Pinterest, Tumblr & Bluesky",
            subtitle = "pinterest.com, tumblr.com, bsky.app",
            domains = setOf("pinterest.com", "pinimg.com", "tumblr.com", "bsky.app"),
            defaultBlocked = true
        ),
        PopularSite(
            id = SITE_DOH_PROXIES,
            displayName = "Web Proxy & Bypass Sites",
            subtitle = "Stops kids from using proxy sites to sneak past blocks",
            domains = setOf(
                "dns.google", "dns.google.com", "cloudflare-dns.com",
                "mozilla.cloudflare-dns.com", "one.one.one.one", "dns.quad9.net",
                "doh.opendns.com", "dns.adguard-dns.com", "dns.adguard.com",
                "doh.cleanbrowsing.org", "dns.nextdns.io", "proxyium.com",
                "croxyproxy.com", "hidemyass.com", "kproxy.com",
                "proxysite.com", "blockaway.net", "plainproxies.com"
            ),
            defaultBlocked = true
        )
    )

    val POPULAR_SITES_BY_ID: Map<String, PopularSite> = POPULAR_SITES.associateBy { it.id }

    val DEFAULT_BLOCKED_SITE_IDS: Set<String> =
        POPULAR_SITES.filter { it.defaultBlocked }.map { it.id }.toSet()

    // Non-browsable infrastructure endpoints kept open when allowEssentialAndroid=true
    // so calls, SMS/MMS/RCS Wi-Fi texting, push notifications, and Wi-Fi status checks stay healthy.
    val ESSENTIAL_ANDROID_EXACT = setOf(
        "connectivitycheck.gstatic.com",
        "clients3.google.com",
        "mtalk.google.com",
        "fcm.googleapis.com",
        "instantmessaging-pa.googleapis.com",
        "carrierconfig.googleapis.com",
        "time.android.com",
        "time.google.com",
        "pool.ntp.org",
        "android.clients.google.com"
    )

    val ESSENTIAL_ANDROID_SUFFIXES = setOf(
        "jibe.google.com",
        "rcs.telephony.goog",
        "pool.ntp.org",
        "3gppnetwork.org"
    )

    private val GOOGLE_CCTLD_REGEX = Regex("""^(?:.+\.)?google\.[a-z]{2,3}(?:\.[a-z]{2})?$""")

    fun normalizeDomain(raw: String): String {
        var s = raw.trim().lowercase()
        if (s.startsWith("https://")) s = s.removePrefix("https://")
        else if (s.startsWith("http://")) s = s.removePrefix("http://")
        val slashIdx = s.indexOf('/')
        if (slashIdx >= 0) s = s.substring(0, slashIdx)
        val colonIdx = s.indexOf(':')
        if (colonIdx >= 0) s = s.substring(0, colonIdx)
        s = s.trimEnd('.')
        if (s.startsWith("*.")) s = s.removePrefix("*.")
        return s
    }

    fun matchesRule(domain: String, rule: String): Boolean {
        if (rule.isEmpty()) return false
        return domain == rule || domain.endsWith(".$rule")
    }

    fun matchesAny(domain: String, rules: Set<String>): Boolean {
        for (rule in rules) {
            if (matchesRule(domain, rule)) return true
        }
        return false
    }

    private fun matchesPopularSite(domain: String, site: PopularSite): Boolean {
        if (matchesAny(domain, site.domains)) return true
        if (site.matchGoogleCcTlds && GOOGLE_CCTLD_REGEX.matches(domain)) return true
        return false
    }

    fun evaluate(rawDomain: String, config: FilterConfig): FilterDecision {
        if (!config.masterEnabled) {
            return FilterDecision(blocked = false)
        }
        val domain = normalizeDomain(rawDomain)
        if (domain.isEmpty()) {
            return FilterDecision(blocked = false)
        }

        // 1. Explicit parent Approved Websites always win
        if (matchesAny(domain, config.allowedDomains)) {
            return FilterDecision(blocked = false)
        }

        // 2. Essential non-browsable phone infrastructure (if enabled)
        if (config.allowEssentialAndroid) {
            if (domain in ESSENTIAL_ANDROID_EXACT || matchesAny(domain, ESSENTIAL_ANDROID_SUFFIXES)) {
                return FilterDecision(blocked = false)
            }
        }

        // 3. Always block DoH / web proxy bypass domains unless explicitly allowlisted above
        val dohSite = POPULAR_SITES_BY_ID[SITE_DOH_PROXIES]
        if (dohSite != null && config.catDohAndProxies && matchesAny(domain, dohSite.domains)) {
            return FilterDecision(blocked = true, reason = dohSite.displayName)
        }

        // 4. ZERO-TRUST MODE (Default): block EVERYTHING unless explicitly authorized
        if (config.blockAllWebMode) {
            for (siteId in config.authorizedPopularSiteIds) {
                val site = POPULAR_SITES_BY_ID[siteId] ?: continue
                if (matchesPopularSite(domain, site)) {
                    return FilterDecision(blocked = false)
                }
            }
            return FilterDecision(blocked = true, reason = "Zero-Trust (Not Approved)")
        }

        // 5. Blocklist Mode (only if parent turned Zero-Trust OFF)
        if (matchesAny(domain, config.activeCustomBlockedDomains)) {
            return FilterDecision(blocked = true, reason = "Custom Blocked Website")
        }

        for (siteId in config.blockedPopularSiteIds) {
            val site = POPULAR_SITES_BY_ID[siteId] ?: continue
            if (matchesPopularSite(domain, site)) {
                return FilterDecision(blocked = true, reason = site.displayName)
            }
        }

        return FilterDecision(blocked = false)
    }
}
