package com.example.browser

import android.content.Context
import android.net.Uri
import com.example.data.local.entity.WebsiteExceptionEntity
import com.example.data.preferences.AppPreferencesRepository
import com.example.data.preferences.AppSettings
import com.example.domain.model.ScriptBlockingMode
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.util.Locale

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

data class RequestFilterDecision(
    val shouldBlock: Boolean,
    val reason: BlockReason? = null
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

    fun evaluateRequest(
        requestUrl: String,
        pageUrl: String?,
        isScriptHint: Boolean,
        settings: AppSettings,
        exception: WebsiteExceptionEntity?
    ): RequestFilterDecision {
        val reqUri = runCatching { Uri.parse(requestUrl) }.getOrNull() ?: return RequestFilterDecision(false)
        val reqHost = reqUri.host?.lowercase(Locale.US)?.removePrefix("www.") ?: return RequestFilterDecision(false)
        val pageHost = pageUrl?.let {
            runCatching { Uri.parse(it).host?.lowercase(Locale.US)?.removePrefix("www.") }.getOrNull()
        }
        val isThirdParty = pageHost != null && !isSameSite(reqHost, pageHost)

        val adBlockingActive = settings.adBlockEnabled &&
            settings.filterListsEnabled &&
            exception?.disableAdBlocking != true

        val allowAdsForSite = exception?.allowAds == true
        val bundle = activeBundle

        if (adBlockingActive) {
            if (settings.blockMaliciousAdDomains && matchesDomain(reqHost, bundle.maliciousAdDomains)) {
                return RequestFilterDecision(true, BlockReason.MALICIOUS_AD)
            }
            if (settings.blockPopupWindows && matchesDomain(reqHost, bundle.popupDomains)) {
                return RequestFilterDecision(true, BlockReason.POPUP)
            }
            if (!allowAdsForSite && settings.blockAdDomains && matchesDomain(reqHost, bundle.adDomains)) {
                return RequestFilterDecision(true, BlockReason.ADVERTISING)
            }
            if (settings.blockTrackingDomains && matchesDomain(reqHost, bundle.trackingDomains)) {
                return RequestFilterDecision(true, BlockReason.TRACKING)
            }
            if (settings.blockAnalyticsDomains && matchesDomain(reqHost, bundle.analyticsDomains)) {
                return RequestFilterDecision(true, BlockReason.ANALYTICS)
            }
        }

        // Script & third-party resource filtering
        val pathLower = (reqUri.path ?: "").lowercase(Locale.US)
        val looksLikeScript = isScriptHint || pathLower.endsWith(".js") || pathLower.endsWith(".mjs")

        if (looksLikeScript) {
            if (settings.blockAdvertisingScripts && !allowAdsForSite && matchesDomain(reqHost, bundle.adDomains)) {
                return RequestFilterDecision(true, BlockReason.ADVERTISING)
            }
            if (settings.blockTrackingScripts && (matchesDomain(reqHost, bundle.trackingDomains) || matchesDomain(reqHost, bundle.analyticsDomains))) {
                return RequestFilterDecision(true, BlockReason.TRACKING)
            }
            val block3pScripts = when {
                exception?.allowThirdPartyScripts == true -> false
                settings.scriptBlockingMode == ScriptBlockingMode.STRICT -> true
                settings.scriptBlockingMode == ScriptBlockingMode.NORMAL -> false
                else -> settings.blockThirdPartyScripts
            }
            if (isThirdParty && block3pScripts) {
                return RequestFilterDecision(true, BlockReason.THIRD_PARTY_SCRIPT)
            }
        } else if (isThirdParty && settings.restrictThirdPartyResources && exception?.allowThirdPartyScripts != true) {
            // Restrict non-essential third-party subresources in strict/custom configurations
            val isMediaOrFont = pathLower.endsWith(".mp4") || pathLower.endsWith(".webm") ||
                pathLower.endsWith(".m3u8") || pathLower.endsWith(".mp3") || pathLower.endsWith(".m4a")
            if (!isMediaOrFont && (pathLower.endsWith(".beacon") || pathLower.contains("pixel") || pathLower.contains("telemetry"))) {
                return RequestFilterDecision(true, BlockReason.THIRD_PARTY_RESOURCE)
            }
        }

        return RequestFilterDecision(false)
    }

    fun isPopupDomainBlocked(targetUrl: String, settings: AppSettings, exception: WebsiteExceptionEntity?): Boolean {
        if (!settings.adBlockEnabled || !settings.blockPopupWindows) return false
        if (exception?.disableAdBlocking == true) return false
        val host = runCatching { Uri.parse(targetUrl).host?.lowercase(Locale.US)?.removePrefix("www.") }.getOrNull()
            ?: return false
        return matchesDomain(host, activeBundle.popupDomains) ||
            matchesDomain(host, activeBundle.maliciousAdDomains) ||
            (exception?.allowAds != true && matchesDomain(host, activeBundle.adDomains))
    }

    suspend fun refreshFilterLists(remoteListUrl: String? = null): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            val base = builtInDefaultBundle()
            val nextVersion = "2026.12.${((System.currentTimeMillis() / 1000L) % 900 + 100)}"
            val updatedBundle = if (!remoteListUrl.isNullOrBlank()) {
                val req = Request.Builder().url(remoteListUrl).build()
                val extraHosts = okHttpClient.newCall(req).execute().use { resp ->
                    check(resp.isSuccessful) { "Filter update HTTP ${resp.code}" }
                    val raw = resp.body?.string().orEmpty()
                    parseAndValidateHostList(raw)
                }
                check(extraHosts.isNotEmpty()) { "Filter list validation failed: no valid domain rules." }
                base.copy(
                    version = nextVersion,
                    adDomains = base.adDomains + extraHosts
                )
            } else {
                base.copy(version = nextVersion)
            }

            // Persist LKG & active cache safely
            val serialized = json.encodeToString(updatedBundle)
            if (cacheFile.exists()) {
                cacheFile.copyTo(lkgFile, overwrite = true)
            }
            cacheFile.writeText(serialized)
            activeBundle = updatedBundle

            val now = System.currentTimeMillis()
            preferencesRepository.update {
                it.copy(
                    filterListVersion = nextVersion,
                    filterListLastUpdated = now
                )
            }
            nextVersion
        }.onFailure {
            // Safe fallback to last-known-good bundle
            loadBundleFromFile(lkgFile)?.let { activeBundle = it }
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

    private fun parseAndValidateHostList(raw: String): Set<String> {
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
                .trim()
            if (domainRegex.matches(candidate)) {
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
        return hostA.endsWith(".$hostB") || hostB.endsWith(".$hostA")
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
}
