package com.example.browser

import android.content.Context
import com.example.data.local.entity.WebsiteExceptionEntity
import com.example.data.preferences.AppPreferencesRepository
import com.example.data.preferences.AppSettings
import com.example.domain.model.ScriptBlockingMode
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.net.URI
import java.util.Locale
import java.util.UUID

@Serializable
data class FilterListBundle(
    val version: String,
    val adDomains: Set<String>,
    val trackingDomains: Set<String>,
    val analyticsDomains: Set<String>,
    val maliciousAdDomains: Set<String>,
    val popupDomains: Set<String>
)

enum class BlockReason {
    ADVERTISING,
    TRACKING,
    ANALYTICS,
    MALICIOUS_AD,
    POPUP,
    THIRD_PARTY_SCRIPT,
    THIRD_PARTY_RESOURCE
}

enum class ResourceCategory {
    ADVERTISING,
    TRACKING,
    ANALYTICS,
    POPUP_REDIRECT,
    MEDIA_STREAM,
    PLAYER_SCRIPT,
    NORMAL_SITE_RESOURCE
}

enum class NavigationDecision {
    ALLOW,
    BLOCK_SILENTLY,
    PROMPT_POPUP_ALERT
}

data class RequestFilterDecision(
    val shouldBlock: Boolean,
    val reason: BlockReason? = null,
    val category: ResourceCategory = ResourceCategory.NORMAL_SITE_RESOURCE
)

data class BlockedRequestLogEntry(
    val id: String = UUID.randomUUID().toString(),
    val timestamp: Long = System.currentTimeMillis(),
    val host: String,
    val sanitizedUrl: String,
    val category: ResourceCategory,
    val reason: BlockReason,
    val duringMediaPlayback: Boolean = false
)

class AdBlockEngine(
    private val context: Context,
    private val okHttpClient: OkHttpClient,
    private val preferencesRepository: AppPreferencesRepository
) {
    private val json = Json { ignoreUnknownKeys = true }
    private val cacheFile = File(context.filesDir, "adblock_filters_cache.json")
    private val lkgFile = File(context.filesDir, "adblock_filters_lkg.json")

    @Volatile
    private var activeBundle: FilterListBundle = builtInDefaultBundle()

    private val _blockedLogs = MutableStateFlow<List<BlockedRequestLogEntry>>(emptyList())
    val blockedLogs: StateFlow<List<BlockedRequestLogEntry>> = _blockedLogs.asStateFlow()

    suspend fun initialize() = withContext(Dispatchers.IO) {
        val loaded = loadBundleFromFile(cacheFile)
            ?: loadBundleFromFile(lkgFile)
            ?: builtInDefaultBundle()
        activeBundle = loaded
    }

    fun getCurrentRuleCount(): Int {
        val b = activeBundle
        return b.adDomains.size + b.trackingDomains.size + b.analyticsDomains.size +
            b.maliciousAdDomains.size + b.popupDomains.size
    }

    fun clearBlockedLogs() {
        _blockedLogs.value = emptyList()
    }

    fun classifyResource(
        requestUrl: String,
        isScriptHint: Boolean = false,
        acceptHeader: String = "",
        rangeHeader: String = ""
    ): ResourceCategory {
        val reqUri = runCatching { URI(requestUrl) }.getOrNull() ?: return ResourceCategory.NORMAL_SITE_RESOURCE
        val reqHost = reqUri.host?.lowercase(Locale.US)?.removePrefix("www.") ?: ""
        val pathLower = (reqUri.path ?: "").lowercase(Locale.US)
        val fullLower = requestUrl.lowercase(Locale.US)
        val acceptLower = acceptHeader.lowercase(Locale.US)
        val bundle = activeBundle

        // Explicit media stream & segment detection takes highest safety priority
        val isMediaPath = pathLower.endsWith(".mp4") || pathLower.endsWith(".m4v") ||
            pathLower.endsWith(".webm") || pathLower.endsWith(".mkv") ||
            pathLower.endsWith(".mov") || pathLower.endsWith(".ts") ||
            pathLower.endsWith(".m2ts") || pathLower.endsWith(".m4s") ||
            pathLower.endsWith(".m3u8") || pathLower.endsWith(".mpd") ||
            pathLower.endsWith(".mp3") || pathLower.endsWith(".m4a") ||
            pathLower.endsWith(".aac") || pathLower.endsWith(".ogg") ||
            pathLower.endsWith(".opus") || pathLower.endsWith(".flac") ||
            pathLower.endsWith(".wav") || pathLower.endsWith(".vtt") ||
            pathLower.endsWith(".srt") ||
            fullLower.contains(".m3u8?") || fullLower.contains(".mpd?") ||
            fullLower.contains(".mp4?") || fullLower.contains(".m4s?") ||
            fullLower.contains("mime=video") || fullLower.contains("mime=audio")

        val isMediaHeader = acceptLower.startsWith("video/") ||
            acceptLower.startsWith("audio/") ||
            acceptLower.contains("application/vnd.apple.mpegurl") ||
            acceptLower.contains("application/x-mpegurl") ||
            acceptLower.contains("application/dash+xml") ||
            (rangeHeader.isNotBlank() && !isScriptHint && !pathLower.endsWith(".js"))

        if (isMediaPath || isMediaHeader) {
            return ResourceCategory.MEDIA_STREAM
        }

        // Known video/audio player dependency scripts must never be stripped unless malicious
        val isKnownPlayerScript = (isScriptHint || pathLower.endsWith(".js") || pathLower.endsWith(".mjs")) &&
            PLAYER_SCRIPT_KEYWORDS.any { keyword ->
                pathLower.contains(keyword) || reqHost.contains("player.")
            } &&
            !matchesDomain(reqHost, bundle.maliciousAdDomains) &&
            !matchesDomain(reqHost, bundle.popupDomains)

        if (isKnownPlayerScript) {
            return ResourceCategory.PLAYER_SCRIPT
        }

        if (matchesDomain(reqHost, bundle.maliciousAdDomains) || matchesDomain(reqHost, bundle.popupDomains)) {
            return ResourceCategory.POPUP_REDIRECT
        }
        if (matchesDomain(reqHost, bundle.adDomains)) {
            return ResourceCategory.ADVERTISING
        }
        if (matchesDomain(reqHost, bundle.trackingDomains)) {
            return ResourceCategory.TRACKING
        }
        if (matchesDomain(reqHost, bundle.analyticsDomains)) {
            return ResourceCategory.ANALYTICS
        }
        return ResourceCategory.NORMAL_SITE_RESOURCE
    }

    fun evaluateRequest(
        requestUrl: String,
        pageUrl: String?,
        isScriptHint: Boolean,
        settings: AppSettings,
        exception: WebsiteExceptionEntity?,
        acceptHeader: String = "",
        rangeHeader: String = "",
        duringMediaPlayback: Boolean = false
    ): RequestFilterDecision {
        val reqUri = runCatching { URI(requestUrl) }.getOrNull() ?: return RequestFilterDecision(false)
        val reqHost = reqUri.host?.lowercase(Locale.US)?.removePrefix("www.") ?: return RequestFilterDecision(false)
        val pageHost = pageUrl?.let {
            runCatching { URI(it).host?.lowercase(Locale.US)?.removePrefix("www.") }.getOrNull()
        }
        val isThirdParty = pageHost != null && !isSameSite(reqHost, pageHost)
        val category = classifyResource(requestUrl, isScriptHint, acceptHeader, rangeHeader)
        val bundle = activeBundle

        // Protect video/audio streams and legitimate HTML5 player scripts from breaking playback
        if (category == ResourceCategory.MEDIA_STREAM) {
            if (settings.adBlockEnabled &&
                settings.blockMaliciousAdDomains &&
                exception?.disableAdBlocking != true &&
                matchesDomain(reqHost, bundle.maliciousAdDomains)
            ) {
                return recordBlock(requestUrl, reqHost, category, BlockReason.MALICIOUS_AD, duringMediaPlayback)
            }
            return RequestFilterDecision(false, null, category)
        }

        if (category == ResourceCategory.PLAYER_SCRIPT) {
            return RequestFilterDecision(false, null, category)
        }

        val adBlockingActive = settings.adBlockEnabled &&
            settings.filterListsEnabled &&
            exception?.disableAdBlocking != true

        val allowAdsForSite = exception?.allowAds == true

        if (adBlockingActive) {
            if (settings.blockMaliciousAdDomains && matchesDomain(reqHost, bundle.maliciousAdDomains)) {
                return recordBlock(requestUrl, reqHost, ResourceCategory.POPUP_REDIRECT, BlockReason.MALICIOUS_AD, duringMediaPlayback)
            }
            if (settings.blockPopupWindows && matchesDomain(reqHost, bundle.popupDomains)) {
                return recordBlock(requestUrl, reqHost, ResourceCategory.POPUP_REDIRECT, BlockReason.POPUP, duringMediaPlayback)
            }
            if (!allowAdsForSite && settings.blockAdDomains && matchesDomain(reqHost, bundle.adDomains)) {
                return recordBlock(requestUrl, reqHost, ResourceCategory.ADVERTISING, BlockReason.ADVERTISING, duringMediaPlayback)
            }
            if (settings.blockTrackingDomains && matchesDomain(reqHost, bundle.trackingDomains)) {
                return recordBlock(requestUrl, reqHost, ResourceCategory.TRACKING, BlockReason.TRACKING, duringMediaPlayback)
            }
            if (settings.blockAnalyticsDomains && matchesDomain(reqHost, bundle.analyticsDomains)) {
                return recordBlock(requestUrl, reqHost, ResourceCategory.ANALYTICS, BlockReason.ANALYTICS, duringMediaPlayback)
            }
        }

        // Script & non-media third-party resource filtering
        val pathLower = (reqUri.path ?: "").lowercase(Locale.US)
        val looksLikeScript = isScriptHint || pathLower.endsWith(".js") || pathLower.endsWith(".mjs")

        if (looksLikeScript) {
            if (settings.blockAdvertisingScripts && !allowAdsForSite && matchesDomain(reqHost, bundle.adDomains)) {
                return recordBlock(requestUrl, reqHost, ResourceCategory.ADVERTISING, BlockReason.ADVERTISING, duringMediaPlayback)
            }
            if (settings.blockTrackingScripts &&
                (matchesDomain(reqHost, bundle.trackingDomains) || matchesDomain(reqHost, bundle.analyticsDomains))
            ) {
                return recordBlock(requestUrl, reqHost, ResourceCategory.TRACKING, BlockReason.TRACKING, duringMediaPlayback)
            }
            val block3pScripts = when {
                exception?.allowThirdPartyScripts == true -> false
                exception?.disableAdBlocking == true -> false
                settings.scriptBlockingMode == ScriptBlockingMode.STRICT -> true
                settings.scriptBlockingMode == ScriptBlockingMode.NORMAL -> false
                else -> settings.blockThirdPartyScripts
            }
            if (isThirdParty && block3pScripts && !isTrustedPlayerHost(reqHost)) {
                return recordBlock(requestUrl, reqHost, ResourceCategory.NORMAL_SITE_RESOURCE, BlockReason.THIRD_PARTY_SCRIPT, duringMediaPlayback)
            }
        } else if (isThirdParty &&
            settings.restrictThirdPartyResources &&
            exception?.allowThirdPartyScripts != true &&
            exception?.disableAdBlocking != true
        ) {
            if (pathLower.endsWith(".beacon") || pathLower.contains("/pixel") || pathLower.contains("telemetry")) {
                return recordBlock(requestUrl, reqHost, ResourceCategory.TRACKING, BlockReason.THIRD_PARTY_RESOURCE, duringMediaPlayback)
            }
        }

        return RequestFilterDecision(false, null, category)
    }

    /**
     * Distinguishes normal same-site navigation, user-clicked links, trusted OAuth/payment redirects,
     * ad/popup domains, and suspicious background cross-domain redirects.
     */
    fun classifyNavigationRedirect(
        sourceUrl: String,
        destinationUrl: String,
        isRedirect: Boolean,
        hasGesture: Boolean,
        settings: AppSettings,
        exception: WebsiteExceptionEntity?
    ): NavigationDecision {
        val destHost = runCatching {
            URI(destinationUrl).host?.lowercase(Locale.US)?.removePrefix("www.")
        }.getOrNull() ?: return NavigationDecision.ALLOW

        // 1. Known malicious / popup / ad redirect targets blocked on redirects or background navigations
        if ((isRedirect || !hasGesture) && isPopupDomainBlocked(destinationUrl, settings, exception)) {
            return NavigationDecision.BLOCK_SILENTLY
        }

        // 2. Same-site navigation or intra-domain CDN/auth redirect
        if (isSameRootDomain(sourceUrl, destinationUrl)) {
            return NavigationDecision.ALLOW
        }

        // 3. Trusted OAuth / SSO / payment / challenge domains
        if (matchesDomain(destHost, TRUSTED_AUTH_PAYMENT_DOMAINS)) {
            return NavigationDecision.ALLOW
        }

        // 4. Direct user click
        if (hasGesture && !isRedirect) {
            return NavigationDecision.ALLOW
        }

        // 5. Cross-domain navigation or redirect without user gesture (or redirect to ad/popup host)
        if (!hasGesture && settings.popupAlertEnabled) {
            return NavigationDecision.PROMPT_POPUP_ALERT
        }

        if (isRedirect && isPopupDomainBlocked(destinationUrl, settings, exception)) {
            return NavigationDecision.BLOCK_SILENTLY
        }

        return NavigationDecision.ALLOW
    }

    private fun recordBlock(
        rawUrl: String,
        host: String,
        category: ResourceCategory,
        reason: BlockReason,
        duringMediaPlayback: Boolean
    ): RequestFilterDecision {
        val entry = BlockedRequestLogEntry(
            host = host,
            sanitizedUrl = sanitizeUrlForLog(rawUrl),
            category = category,
            reason = reason,
            duringMediaPlayback = duringMediaPlayback
        )
        synchronized(this) {
            _blockedLogs.value = (listOf(entry) + _blockedLogs.value).take(80)
        }
        return RequestFilterDecision(true, reason, category)
    }

    fun sanitizeUrlForLog(rawUrl: String): String {
        val uri = runCatching { URI(rawUrl) }.getOrNull() ?: return rawUrl.take(120)
        val scheme = uri.scheme ?: "https"
        val host = uri.host ?: return rawUrl.take(120)
        val path = uri.rawPath.orEmpty()
        val query = uri.rawQuery
        if (query.isNullOrBlank()) {
            return "$scheme://$host$path".take(180)
        }
        val redactedParams = query.split('&').take(5).joinToString("&") { pair ->
            val key = pair.substringBefore('=')
            "$key=[redacted]"
        }
        return "$scheme://$host$path?$redactedParams".take(180)
    }

    fun isPopupDomainBlocked(targetUrl: String, settings: AppSettings, exception: WebsiteExceptionEntity?): Boolean {
        if (!settings.adBlockEnabled || !settings.blockPopupWindows) return false
        if (exception?.disableAdBlocking == true) return false
        val host = runCatching { URI(targetUrl).host?.lowercase(Locale.US)?.removePrefix("www.") }.getOrNull()
            ?: return false
        return matchesDomain(host, activeBundle.popupDomains) ||
            matchesDomain(host, activeBundle.maliciousAdDomains) ||
            (exception?.allowAds != true && matchesDomain(host, activeBundle.adDomains))
    }

    fun isSameRootDomain(urlA: String?, urlB: String?): Boolean {
        val hostA = urlA?.let { runCatching { URI(it).host?.lowercase(Locale.US)?.removePrefix("www.") }.getOrNull() }
            ?: return false
        val hostB = urlB?.let { runCatching { URI(it).host?.lowercase(Locale.US)?.removePrefix("www.") }.getOrNull() }
            ?: return false
        return isSameSite(hostA, hostB)
    }

    suspend fun refreshFilterLists(
        remoteListUrl: String? = null,
        force: Boolean = false
    ): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            val now = System.currentTimeMillis()
            val currentSettings = preferencesRepository.settings.first()
            if (!force &&
                remoteListUrl.isNullOrBlank() &&
                cacheFile.exists() &&
                currentSettings.filterListLastUpdated > 0L &&
                (now - currentSettings.filterListLastUpdated) < DEFAULT_REFRESH_COOLDOWN_MS
            ) {
                return@runCatching activeBundle.version
            }

            val base = builtInDefaultBundle()
            val nextVersion = "2026.12.${((now / 1000L) % 900 + 100)}"
            val candidateUrls = if (!remoteListUrl.isNullOrBlank()) {
                listOf(remoteListUrl)
            } else {
                DEFAULT_FILTER_LIST_URLS
            }

            var extraHosts = emptySet<String>()
            var lastError: Throwable? = null
            for (sourceUrl in candidateUrls) {
                val parsedResult = runCatching {
                    val req = Request.Builder()
                        .url(sourceUrl)
                        .header("Accept", "text/plain")
                        .build()
                    okHttpClient.newCall(req).execute().use { resp ->
                        check(resp.isSuccessful) { "Filter update HTTP ${resp.code}" }
                        val raw = resp.body?.string().orEmpty()
                        val parsed = parseAndValidateHostList(raw)
                        check(parsed.isNotEmpty()) { "Filter list validation failed: no valid domain rules." }
                        parsed
                    }
                }
                if (parsedResult.isSuccess) {
                    extraHosts = extraHosts + parsedResult.getOrThrow()
                    if (!remoteListUrl.isNullOrBlank()) break
                } else {
                    lastError = parsedResult.exceptionOrNull()
                }
            }

            if (extraHosts.isEmpty()) {
                throw IllegalStateException(lastError?.message ?: "Unable to fetch remote filter lists.")
            }

            val updatedBundle = base.copy(
                version = nextVersion,
                adDomains = base.adDomains + extraHosts
            )

            val serialized = json.encodeToString(updatedBundle)
            if (cacheFile.exists()) {
                cacheFile.copyTo(lkgFile, overwrite = true)
            }
            cacheFile.writeText(serialized)
            activeBundle = updatedBundle

            preferencesRepository.update {
                it.copy(
                    filterListVersion = nextVersion,
                    filterListLastUpdated = now
                )
            }
            nextVersion
        }.onFailure {
            val restored = loadBundleFromFile(lkgFile) ?: loadBundleFromFile(cacheFile) ?: builtInDefaultBundle()
            activeBundle = restored
        }
    }

    suspend fun resetToBuiltIn() = withContext(Dispatchers.IO) {
        val builtIn = builtInDefaultBundle()
        activeBundle = builtIn
        runCatching { cacheFile.delete() }
        preferencesRepository.resetAdBlockDefaults()
        preferencesRepository.update {
            it.copy(filterListVersion = builtIn.version, filterListLastUpdated = 0L)
        }
    }

    fun parseAndValidateHostList(raw: String): Set<String> {
        val domainRegex = Regex("""^[a-z0-9.-]+\.[a-z]{2,}$""")
        val hosts = hashSetOf<String>()
        raw.lineSequence().take(50_000).forEach { line ->
            val trimmed = line.trim().lowercase(Locale.US)
            if (trimmed.isEmpty() || trimmed.startsWith("#") || trimmed.startsWith("!")) return@forEach
            val candidate = trimmed
                .removePrefix("0.0.0.0 ")
                .removePrefix("127.0.0.1 ")
                .removePrefix("||")
                .substringBefore('^')
                .substringBefore('#')
                .trim()
            if (candidate != "localhost" && domainRegex.matches(candidate)) {
                hosts.add(candidate)
            }
        }
        return hosts
    }

    private fun loadBundleFromFile(file: File): FilterListBundle? {
        if (!file.exists()) return null
        return runCatching {
            val parsed = json.decodeFromString<FilterListBundle>(file.readText())
            if (parsed.adDomains.isEmpty() && parsed.trackingDomains.isEmpty()) null else parsed
        }.getOrNull()
    }

    private fun matchesDomain(host: String, domainSet: Set<String>): Boolean {
        if (host in domainSet) return true
        var idx = host.indexOf('.')
        while (idx != -1 && idx + 1 < host.length) {
            val parent = host.substring(idx + 1)
            if (parent in domainSet) return true
            idx = host.indexOf('.', idx + 1)
        }
        return false
    }

    private fun isSameSite(hostA: String, hostB: String): Boolean {
        if (hostA == hostB) return true
        if (hostA.endsWith(".$hostB") || hostB.endsWith(".$hostA")) return true
        val rootA = hostA.split('.').takeLast(2).joinToString(".")
        val rootB = hostB.split('.').takeLast(2).joinToString(".")
        return rootA.isNotBlank() && rootA == rootB
    }

    private fun isTrustedPlayerHost(host: String): Boolean {
        return TRUSTED_MEDIA_CDN_KEYWORDS.any { host.contains(it) }
    }

    private fun builtInDefaultBundle(): FilterListBundle {
        return FilterListBundle(
            version = "2026.12.1",
            adDomains = setOf(
                "doubleclick.net",
                "googlesyndication.com",
                "googleadservices.com",
                "adservice.google.com",
                "pagead2.googlesyndication.com",
                "adnxs.com",
                "adsrvr.org",
                "advertising.com",
                "amazon-adsystem.com",
                "criteo.com",
                "criteo.net",
                "outbrain.com",
                "taboola.com",
                "pubmatic.com",
                "rubiconproject.com",
                "openx.net",
                "casalemedia.com",
                "moatads.com",
                "media.net",
                "admob.com",
                "unityads.unity3d.com",
                "applovin.com",
                "bidswitch.net",
                "revcontent.com",
                "mgid.com",
                "smartadserver.com",
                "yieldmo.com",
                "sharethrough.com",
                "33across.com",
                "lijit.com",
                "adform.net",
                "zedo.com"
            ),
            trackingDomains = setOf(
                "scorecardresearch.com",
                "quantserve.com",
                "bluekai.com",
                "krxd.net",
                "demdex.net",
                "rlcdn.com",
                "exelator.com",
                "tapad.com",
                "agkn.com",
                "eyeota.net",
                "bounceexchange.com",
                "adsymptotic.com",
                "pixel.facebook.com",
                "tr.snapchat.com",
                "analytics.tiktok.com",
                "ads-twitter.com",
                "ct.pinterest.com",
                "bat.bing.com",
                "omtrdc.net",
                "branch.io",
                "app.link",
                "adjust.com",
                "appsflyer.com"
            ),
            analyticsDomains = setOf(
                "google-analytics.com",
                "googletagmanager.com",
                "hotjar.com",
                "mixpanel.com",
                "segment.io",
                "segment.com",
                "amplitude.com",
                "fullstory.com",
                "mouseflow.com",
                "crazyegg.com",
                "heap.io",
                "newrelic.com",
                "nr-data.net",
                "clarity.ms",
                "chartbeat.com",
                "parsely.com"
            ),
            maliciousAdDomains = setOf(
                "popads.net",
                "popcash.net",
                "propellerads.com",
                "propellerclick.com",
                "adcash.com",
                "exoclick.com",
                "juicyads.com",
                "trafficjunky.net",
                "hilltopads.net",
                "clickadu.com",
                "adsterra.com",
                "admaven.com",
                "onclickmax.com",
                "realsrv.com",
                "syndication.exdynsrv.com"
            ),
            popupDomains = setOf(
                "popads.net",
                "popcash.net",
                "popmyads.com",
                "popunderjs.com",
                "clkmon.com",
                "go.oclasrv.com",
                "onclkds.com",
                "poperblocker.com",
                "redirectvoluum.com"
            )
        )
    }

    companion object {
        private const val DEFAULT_REFRESH_COOLDOWN_MS = 6L * 60L * 60L * 1000L

        private val DEFAULT_FILTER_LIST_URLS = listOf(
            "https://pgl.yoyo.org/adservers/serverlist.php?hostformat=hosts&showintro=0&mimetype=plaintext",
            "https://adaway.org/hosts.txt"
        )

        private val PLAYER_SCRIPT_KEYWORDS = listOf(
            "hls.js", "hls.min.js", "dash.all", "dash.js", "video.js", "video.min.js",
            "videojs", "shaka-player", "jwplayer", "plyr", "clappr", "flowplayer",
            "fluidplayer", "mediaelement", "/player/", "player-", "embed-player"
        )

        private val TRUSTED_MEDIA_CDN_KEYWORDS = listOf(
            "cdnjs.cloudflare.com", "cdn.jsdelivr.net", "unpkg.com", "vjs.zencdn.net",
            "jwpcdn.com", "akamaihd.net", "cloudfront.net", "googlevideo.com",
            "vimeocdn.com", "twimg.com", "fbcdn.net"
        )

        private val TRUSTED_AUTH_PAYMENT_DOMAINS = setOf(
            "accounts.google.com",
            "login.microsoftonline.com",
            "appleid.apple.com",
            "github.com",
            "checkout.stripe.com",
            "paypal.com",
            "challenges.cloudflare.com",
            "hcaptcha.com",
            "recaptcha.net"
        )
    }
}
