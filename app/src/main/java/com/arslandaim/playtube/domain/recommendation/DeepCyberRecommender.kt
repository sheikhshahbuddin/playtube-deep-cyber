/*
 * PlayTube Project Original (2026)
 * arslandaim-hub (GitHub.com/arslandaim-hub)
 * Licenced Under GPL-3.0+
 *
 * Deep Cyber Mode recommendation engine.
 *
 * Originally produced by Claude as a standalone artifact (package
 * com.arslandaim.playtube.recommendation, not wired into the app). This version:
 *  - moved into the correct package (domain/recommendation, matching every other
 *    recommendation file in this project)
 *  - extended from 13 to 17 sub-topics (added DARK_WEB_RESEARCH,
 *    BLACK_HAT_OFFENSIVE_RESEARCH, CRYPTO_WEB3_HACKS, NEW_EXPLOITS_RESEARCH)
 *  - lexicon greatly extended (Nmap/Wireshark/Metasploit/Kali/TryHackMe/HackTheBox/
 *    PortSwigger/OWASP/Burp plus obscure-but-powerful red-team tooling, and a
 *    multi-language modifier bank so queries are not English-only)
 *  - wired into GetRecommendationsUseCase (see that file) instead of sitting unused
 *  - CyberLearner now persists through [CyberInterestRepository], which is backed
 *    by a dedicated Room table (`cyber_interests`), not an in-memory map
 */
package com.arslandaim.playtube.domain.recommendation

import com.arslandaim.playtube.domain.model.VideoItem
import kotlin.math.ln
import kotlin.math.max
import kotlin.math.min
import kotlin.math.tanh
import kotlin.random.Random

// ============================================================================
// 1. SUB-TOPIC TAXONOMY (17 total: 13 original + 4 new)
// ============================================================================

enum class CyberSubTopic(val displayName: String) {
    REVERSE_ENGINEERING("Reverse Engineering"),
    MALWARE_ANALYSIS("Malware Analysis"),
    EXPLOIT_DEV("Exploit Development"),
    WEB_APPSEC("Web App Security"),
    DFIR("Digital Forensics & Incident Response"),
    RED_TEAM_AD("Red Team / Active Directory"),
    BLUE_TEAM_DETECTION("Blue Team / Detection Engineering"),
    CLOUD_SECURITY("Cloud Security"),
    CRYPTO("Cryptography"),
    FIRMWARE_HARDWARE("Firmware & Hardware Security"),
    MOBILE_SECURITY("Mobile Security"),
    THREAT_INTEL("Threat Intelligence"),
    GENERAL_RESEARCH("General Security Research"),
    // New for Deep Cyber Mode:
    DARK_WEB_RESEARCH("Dark Web Research"),
    BLACK_HAT_OFFENSIVE_RESEARCH("Black Hat / Offensive Research"),
    CRYPTO_WEB3_HACKS("Crypto / Web3 Hacks"),
    NEW_EXPLOITS_RESEARCH("New Exploits / CVE Research")
}

// ============================================================================
// 2. LEXICON
// ============================================================================
// NOTE (per master prompt 4-h): at search-candidate stage, VideoItem has no
// description/tags populated — only title + uploader name are available, so
// every lexicon entry here is matched against "$title $uploaderName" only.
// This is why the lexicon must be wide: a thin lexicon rejects good videos.
object CyberLexicon {

    /** Per-subtopic keyword/phrase banks. Multi-word phrases are matched as substrings. */
    val SUBTOPIC_KEYWORDS: Map<CyberSubTopic, List<String>> = mapOf(
        CyberSubTopic.REVERSE_ENGINEERING to listOf(
            "reverse engineering", "reversing", "disassembly", "decompile", "decompiler",
            "ida pro", "ghidra", "binary ninja", "radare2", "r2", "x64dbg", "ollydbg",
            "static analysis", "dynamic analysis", "deobfuscation", "unpacking", "packer",
            "assembly", "asm internals", "pe format", "elf format", "control flow graph",
            "binary exploitation basics", "crackme", "patch binary"
        ),
        CyberSubTopic.MALWARE_ANALYSIS to listOf(
            "malware analysis", "malware internals", "malware research", "ransomware analysis",
            "trojan analysis", "rootkit analysis", "rootkit internals", "botnet analysis",
            "sandbox evasion", "anti-analysis", "yara rule", "capa tool", "sample analysis",
            "dropper analysis", "loader analysis", "c2 infrastructure", "stealer malware",
            "banking trojan", "apt malware", "malware reverse engineering", "cuckoo sandbox",
            "any.run", "triage malware"
        ),
        CyberSubTopic.EXPLOIT_DEV to listOf(
            "exploit development", "exploit dev", "buffer overflow", "stack overflow exploit",
            "heap overflow", "heap exploitation", "use after free", "rop chain",
            "return oriented programming", "shellcode", "aslr bypass", "dep bypass",
            "privilege escalation", "kernel exploit", "kernel exploitation", "0-day",
            "zero day", "fuzzing", "afl++", "syzkaller", "pwn", "pwnable", "ctf pwn",
            "writing an exploit", "proof of concept exploit", "poc exploit"
        ),
        CyberSubTopic.WEB_APPSEC to listOf(
            "web application security", "web app pentest", "web pentesting", "burp suite",
            "portswigger", "owasp", "sql injection", "sqli", "xss", "cross site scripting",
            "ssrf", "csrf", "idor", "xxe", "deserialization attack", "jwt attack",
            "authentication bypass", "authorization bypass", "api security testing",
            "bug bounty writeup", "bug bounty poc", "web security research", "graphql security",
            "request smuggling", "prototype pollution"
        ),
        CyberSubTopic.DFIR to listOf(
            "digital forensics", "incident response", "dfir", "memory forensics", "volatility",
            "disk forensics", "autopsy forensics", "timeline analysis", "log analysis forensics",
            "forensic imaging", "chain of custody", "malware triage", "forensic case study",
            "network forensics", "windows event log analysis", "sysmon analysis",
            "forensic artifact", "ransomware incident response"
        ),
        CyberSubTopic.RED_TEAM_AD to listOf(
            "red team", "red teaming", "active directory attack", "ad attack path",
            "bloodhound", "kerberoasting", "pass the hash", "pass the ticket",
            "golden ticket", "silver ticket", "lateral movement", "domain privilege escalation",
            "c2 framework", "command and control", "cobalt strike", "sliver c2", "havoc c2",
            "mythic c2", "adaptixc2", "villain c2", "mimikatz", "responder tool",
            "adversary simulation", "purple team exercise"
        ),
        CyberSubTopic.BLUE_TEAM_DETECTION to listOf(
            "blue team", "detection engineering", "sigma rule", "siem", "soc analyst",
            "threat hunting", "edr bypass", "edr evasion", "endpoint detection",
            "detection rule writing", "mitre att&ck mapping", "security monitoring",
            "log correlation", "alert triage", "splunk detection", "elastic security"
        ),
        CyberSubTopic.CLOUD_SECURITY to listOf(
            "cloud security research", "aws security", "azure security", "gcp security",
            "cloud misconfiguration", "s3 bucket exposure", "iam privilege escalation",
            "container security", "kubernetes security", "k8s attack", "docker escape",
            "serverless security", "cloud pentest", "cspm", "terraform security"
        ),
        CyberSubTopic.CRYPTO to listOf(
            "applied cryptography", "cryptography research", "cryptanalysis", "aes internals",
            "rsa attack", "padding oracle", "hash collision", "cipher breakdown",
            "post quantum cryptography", "elliptic curve cryptography", "side channel attack",
            "crypto ctf", "cryptographic protocol analysis"
        ),
        CyberSubTopic.FIRMWARE_HARDWARE to listOf(
            "firmware analysis", "firmware extraction", "firmware reverse engineering",
            "hardware hacking", "jtag", "uart debugging", "glitching attack", "fault injection",
            "iot security research", "embedded security", "can bus hacking", "sdr hacking",
            "software defined radio security", "chip-off forensics", "bootloader exploit"
        ),
        CyberSubTopic.MOBILE_SECURITY to listOf(
            "mobile security research", "android security research", "ios security research",
            "frida scripting", "objection tool", "apk reverse engineering", "smali analysis",
            "mobile app pentest", "jailbreak research", "root detection bypass",
            "mobile malware analysis", "app sandbox escape"
        ),
        CyberSubTopic.THREAT_INTEL to listOf(
            "threat intelligence", "apt group analysis", "nation state hacking", "threat actor profile",
            "cyber espionage research", "ioc analysis", "threat report breakdown",
            "cyber attack attribution", "supply chain attack analysis", "cti research"
        ),
        CyberSubTopic.GENERAL_RESEARCH to listOf(
            "cybersecurity research", "infosec research", "security research", "penetration testing",
            "pentest methodology", "ethical hacking deep dive", "hacker conference talk",
            "cyber security case study", "vulnerability research", "security engineering"
        ),
        CyberSubTopic.DARK_WEB_RESEARCH to listOf(
            "tor network", "onion service", "dark web research", "dark web investigation",
            "deep web research", "darknet market", "silk road case study", "alphabay takedown",
            "hansa market", "dark web takedown story", "dark web documentary",
            "dark web threat intel", "tor hidden service analysis"
        ),
        CyberSubTopic.BLACK_HAT_OFFENSIVE_RESEARCH to listOf(
            "black hat usa", "black hat asia", "def con talk", "defcon talk", "offensivecon",
            "hexacon", "0-day research talk", "offensive security research",
            "conference talk hacking", "security conference presentation"
        ),
        CyberSubTopic.CRYPTO_WEB3_HACKS to listOf(
            "smart contract audit", "smart contract vulnerability", "reentrancy attack",
            "flash loan attack", "bridge hack analysis", "wallet drainer analysis",
            "exchange hack postmortem", "defi exploit analysis", "web3 security research",
            "solidity vulnerability", "ronin bridge hack", "bybit hack analysis",
            "blockchain security research"
        ),
        CyberSubTopic.NEW_EXPLOITS_RESEARCH to listOf(
            "cve deep dive", "cve analysis", "cve writeup", "vulnerability deep dive",
            "exploit chain analysis", "n-day exploit", "supply chain vulnerability",
            "patch diffing", "vulnerability disclosure writeup", "new exploit research"
        )
    )

    /**
     * Obscure-but-powerful tools. Language-neutral (tool names don't translate), used both
     * as a topic-gate signal and as query-builder seeds. Kept distinct from mainstream
     * basics below so the scorer can treat them as a stronger, more specific signal.
     */
    val OBSCURE_TOOLS: List<String> = listOf(
        "artex", "havoc c2", "sliver c2", "mythic c2", "adaptixc2", "villain c2",
        "ghidra", "bloodhound", "volatility", "sigma rule", "frida", "afl++", "syzkaller",
        "bloodhound ce", "nighthawk c2", "brute ratel"
    )

    /** Mainstream but still essential basics that must not be rejected by the gate. */
    val BASIC_TOOLS: List<String> = listOf(
        "nmap", "wireshark", "metasploit", "kali linux", "tryhackme", "hackthebox",
        "hack the box", "portswigger", "owasp", "burp suite", "burp", "john the ripper",
        "hashcat", "nikto", "gobuster", "ffuf", "sqlmap", "aircrack-ng", "cobalt strike"
    )

    /** CVE pattern: "cve-YYYY-NNNN" (case-insensitive). Used as both topic and depth signal. */
    val CVE_PATTERN = Regex("cve-\\d{4}-\\d{3,7}", RegexOption.IGNORE_CASE)

    /** Depth signal phrases — the stronger these are present, the more "research-grade" the title reads. */
    val DEPTH_PHRASES: List<String> = listOf(
        "deep dive", "internals", "from scratch", "write-up", "writeup", "walkthrough",
        "workshop", "conference talk", "research", "case study", "documentary", "teardown",
        "full breakdown", "in depth", "advanced"
    )

    /** Hard reject — these phrases mean the video is not genuine cyber research content. */
    val CLICKBAIT_REJECT: List<String> = listOf(
        "whatsapp hack", "instagram hack", "facebook hack", "hack any account", "hack any",
        "free fire", "prank", "hack your friend", "hack girlfriend", "hack boyfriend"
    )

    /** Soft penalty — still plausible cyber content, but generic/beginner framing. */
    val CLICKBAIT_PENALTY: List<String> = listOf(
        "top 10", "top 5", "salary", "roadmap", "full course", "in 10 minutes",
        "in 5 minutes", "career guide", "how to become a hacker"
    )

    /**
     * Per-language modifier banks for [CyberQueryBuilder]. Topic/tool names stay in Latin
     * script (they're language-neutral); only the surrounding modifier word is localized.
     * Best-effort translations — not reviewed by a native speaker of every language, see
     * INTEGRATION_NOTES.md for that caveat.
     */
    val LANGUAGE_MODIFIERS: Map<String, List<String>> = mapOf(
        "en" to listOf("deep dive", "write-up", "conference talk", "research", "documentary", "walkthrough"),
        "hi" to listOf("गहराई से विश्लेषण", "रिसर्च", "कॉन्फ्रेंस टॉक", "डॉक्यूमेंट्री", "वॉकथ्रू"),
        "ur" to listOf("تفصیلی تجزیہ", "ریسرچ", "کانفرنس ٹاک", "ڈاکیومینٹری"),
        "ar" to listOf("تحليل متعمق", "بحث أمني", "محاضرة مؤتمر", "وثائقي"),
        "ko" to listOf("심층 분석", "연구", "컨퍼런스 발표", "다큐멘터리", "워크스루"),
        "ja" to listOf("徹底解説", "リサーチ", "カンファレンス講演", "ドキュメンタリー", "ウォークスルー"),
        "zh" to listOf("深度解析", "研究", "会议演讲", "纪录片", "演练"),
        "ru" to listOf("глубокий разбор", "исследование", "доклад с конференции", "документальный фильм"),
        "uk" to listOf("глибокий розбір", "дослідження", "доповідь з конференції", "документальний фільм"),
        "fr" to listOf("analyse approfondie", "recherche", "conférence", "documentaire"),
        "de" to listOf("tiefenanalyse", "forschung", "konferenzvortrag", "dokumentation"),
        "es" to listOf("analisis profundo", "investigacion", "charla de conferencia", "documental"),
        "pt" to listOf("analise profunda", "pesquisa", "palestra de conferencia", "documentario"),
        "tr" to listOf("derinlemesine analiz", "arastirma", "konferans konusmasi", "belgesel"),
        "id" to listOf("analisis mendalam", "penelitian", "presentasi konferensi", "dokumenter"),
        "pidgin" to listOf("deep tins wey dem explain", "research", "conference talk", "documentary")
    )

    private fun containsAny(haystack: String, needles: List<String>): Int {
        var hits = 0
        for (needle in needles) {
            if (haystack.contains(needle, ignoreCase = true)) hits++
        }
        return hits
    }

    /**
     * Finds the best-matching sub-topic for the given text (title + uploader name).
     * Returns null only when there is truly no cyber signal at all (hard gate failure).
     */
    fun matchSubTopic(text: String): Pair<CyberSubTopic, Int>? {
        var best: CyberSubTopic? = null
        var bestHits = 0
        for ((topic, keywords) in SUBTOPIC_KEYWORDS) {
            val hits = containsAny(text, keywords)
            if (hits > bestHits) {
                bestHits = hits
                best = topic
            }
        }
        if (best != null) return best to bestHits

        // No specific sub-topic matched — check for a generic cyber signal so the
        // candidate still passes the hard gate as GENERAL_RESEARCH.
        val genericHit = containsAny(text, SUBTOPIC_KEYWORDS.getValue(CyberSubTopic.GENERAL_RESEARCH)) +
            containsAny(text, BASIC_TOOLS) + containsAny(text, OBSCURE_TOOLS)
        return if (genericHit > 0) CyberSubTopic.GENERAL_RESEARCH to 0 else null
    }

    fun obscureToolHits(text: String) = containsAny(text, OBSCURE_TOOLS)
    fun basicToolHits(text: String) = containsAny(text, BASIC_TOOLS)
    fun depthPhraseHits(text: String) = containsAny(text, DEPTH_PHRASES)
    fun isClickbaitReject(text: String) = CLICKBAIT_REJECT.any { text.contains(it, ignoreCase = true) }
    fun isClickbaitPenalty(text: String) = CLICKBAIT_PENALTY.any { text.contains(it, ignoreCase = true) }
}

// ============================================================================
// 3. CONFIG (2-stage filter: STRICT first, RELAXED only if results are sparse)
// ============================================================================

data class CyberConfig(
    val maxViews: Long,
    val maxChannelSubs: Long,
    val minTopic: Float,
    val minDepth: Float,
    val maxPerChannel: Int,
    val freshnessWeight: Float = 0.05f // purana content bhi upar: 0.3 -> 0.05
) {
    companion object {
        val STRICT = CyberConfig(
            maxViews = 300_000L,
            maxChannelSubs = 500_000L,
            minTopic = 0.55f,
            minDepth = 0.30f,
            maxPerChannel = 2
        )
        val RELAXED = CyberConfig(
            maxViews = 2_000_000L,
            maxChannelSubs = 5_000_000L,
            minTopic = 0.35f,
            minDepth = 0.15f,
            maxPerChannel = 2
        )
    }
}

// ============================================================================
// 4. CANDIDATE
// ============================================================================

data class CyberCandidate(
    val videoId: String,
    val channelId: String,
    val channelName: String,
    val views: Long,
    val channelSubscribers: Long, // -1 = unknown (common at search stage, see INTEGRATION_NOTES)
    val durationSec: Long,
    val ageDays: Float,
    val subTopic: CyberSubTopic,
    val topicScore: Float,
    val depthScore: Float,
    val obscurityScore: Float,
    val finalScore: Float,
    val isDocumentaryStyle: Boolean,
    val isFoundational: Boolean,
    val video: VideoItem
)

// ============================================================================
// 5. SCORER
// ============================================================================

object DeepCyberScorer {

    /** duration(sec) -> 0f..1f, per spec breakpoints: <6min=0, 15min=0.3, 30min=0.6, 60min+=1.0 */
    private fun durationComponent(durationSec: Long): Float {
        val d = durationSec.toFloat()
        val breakpoints = listOf(360f to 0f, 900f to 0.3f, 1800f to 0.6f, 3600f to 1.0f)
        if (d <= breakpoints.first().first) return 0f
        if (d >= breakpoints.last().first) return 1.0f
        for (i in 0 until breakpoints.size - 1) {
            val (x0, y0) = breakpoints[i]
            val (x1, y1) = breakpoints[i + 1]
            if (d in x0..x1) {
                val t = (d - x0) / (x1 - x0)
                return y0 + t * (y1 - y0)
            }
        }
        return 0f
    }

    private fun logNormalized(value: Long, cap: Long): Float {
        if (value < 0L) return 0.6f // unknown subscriber/view count: neutral-favorable default
        val v = max(0L, value).toFloat()
        val c = max(1L, cap).toFloat()
        val ratio = (ln(v + 1f) / ln(c + 1f)).coerceIn(0f, 1f)
        return 1f - ratio
    }

    /**
     * Scores and gates a single raw candidate. Returns null when the candidate is rejected
     * (non-cyber, clickbait, or over the view/subscriber ceiling for [config]).
     */
    fun score(
        video: VideoItem,
        ageDays: Float,
        config: CyberConfig,
        profileWeights: Map<CyberSubTopic, Float>
    ): CyberCandidate? {
        if (video.isLive) return null
        val channelId = video.uploaderUrl ?: video.uploaderName
        val text = "${video.title} ${video.uploaderName}"

        if (CyberLexicon.isClickbaitReject(text)) return null

        val match = CyberLexicon.matchSubTopic(text) ?: return null
        val (subTopic, specificHits) = match

        val views = video.viewCount
        val subs = video.subscriberCount ?: -1L
        if (views > config.maxViews) return null
        if (subs in 0..Long.MAX_VALUE && subs > config.maxChannelSubs) return null

        // --- Topic score ---
        var topicScore = if (specificHits > 0) {
            0.65f + min(0.25f, 0.1f * (specificHits - 1))
        } else {
            0.45f // generic cyber signal only (GENERAL_RESEARCH bucket)
        }
        val obscureHits = CyberLexicon.obscureToolHits(text)
        val basicHits = CyberLexicon.basicToolHits(text)
        if (obscureHits > 0) topicScore += 0.35f
        if (basicHits > 0) topicScore += 0.15f
        if (CyberLexicon.CVE_PATTERN.containsMatchIn(text)) topicScore += 0.2f
        topicScore = topicScore.coerceIn(0f, 1f)
        if (topicScore < config.minTopic) return null

        // --- Depth score ---
        val durationComp = durationComponent(video.duration)
        val phraseHits = CyberLexicon.depthPhraseHits(text)
        var phraseComp = min(1f, 0.3f * phraseHits)
        if (CyberLexicon.CVE_PATTERN.containsMatchIn(text)) phraseComp = min(1f, phraseComp + 0.3f)
        val depthScore = (0.5f * durationComp + 0.5f * phraseComp).coerceIn(0f, 1f)
        if (depthScore < config.minDepth) return null

        // --- Obscurity score (log scale; unknown counts treated as neutral-favorable) ---
        val viewsComponent = logNormalized(views, config.maxViews)
        val subsComponent = logNormalized(subs, config.maxChannelSubs)
        val obscurityScore = (0.6f * viewsComponent + 0.4f * subsComponent).coerceIn(0f, 1f)

        // --- Freshness (near-flat in Deep Cyber Mode: old classics should still rank) ---
        val freshness = (1.0f - (ageDays / 3650f)).coerceIn(0.2f, 1.0f) // gentle, never zero

        // --- Final score ---
        var finalScore = 0.45f * topicScore + 0.30f * depthScore + 0.25f * obscurityScore
        finalScore += config.freshnessWeight * freshness

        val isDocumentaryStyle = text.contains("documentary", ignoreCase = true) ||
            text.contains("case study", ignoreCase = true)
        val isFoundational = CyberLexicon.isClickbaitPenalty(text) ||
            (subTopic == CyberSubTopic.GENERAL_RESEARCH && depthScore < 0.4f)

        if (CyberLexicon.isClickbaitPenalty(text)) finalScore *= 0.7f

        // --- Personalization affinity boost (tanh so a single hot topic can't runaway) ---
        val weight = profileWeights[subTopic] ?: 0f
        val affinityBoost = tanh(weight.toDouble()).toFloat() * 0.3f
        finalScore *= (1f + affinityBoost)

        return CyberCandidate(
            videoId = video.id,
            channelId = channelId,
            channelName = video.uploaderName,
            views = views,
            channelSubscribers = subs,
            durationSec = video.duration,
            ageDays = ageDays,
            subTopic = subTopic,
            topicScore = topicScore,
            depthScore = depthScore,
            obscurityScore = obscurityScore,
            finalScore = finalScore,
            isDocumentaryStyle = isDocumentaryStyle,
            isFoundational = isFoundational,
            video = video
        )
    }

    /**
     * Scores every raw video against [config], applies the per-channel cap, and returns
     * candidates sorted by finalScore descending. Does not do the 60/25/15 mix interleave —
     * that happens once in GetRecommendationsUseCase after strict+relaxed merge.
     */
    fun rank(
        videos: List<VideoItem>,
        ageDaysOf: (VideoItem) -> Float,
        config: CyberConfig,
        profileWeights: Map<CyberSubTopic, Float>
    ): List<CyberCandidate> {
        val scored = videos.mapNotNull { video ->
            score(video, ageDaysOf(video), config, profileWeights)
        }.sortedByDescending { it.finalScore }

        val perChannelCount = HashMap<String, Int>()
        val result = ArrayList<CyberCandidate>(scored.size)
        for (candidate in scored) {
            val count = perChannelCount.getOrDefault(candidate.channelId, 0)
            if (count >= config.maxPerChannel) continue
            perChannelCount[candidate.channelId] = count + 1
            result.add(candidate)
        }
        return result
    }
}

// ============================================================================
// 6. QUERY BUILDER
// ============================================================================

object CyberQueryBuilder {

    /**
     * Builds 6-8 fresh long-tail queries per refresh, biased toward the user's highest-weight
     * sub-topics but never ONLY the literal word "Cybersecurity" (that returns the same
     * over-watched popular videos every time — see master prompt 4-g).
     */
    fun buildQueries(
        profileWeights: Map<CyberSubTopic, Float>,
        count: Int = 7
    ): List<String> {
        val weighted = CyberSubTopic.values().map { topic ->
            topic to (1.0 + (profileWeights[topic]?.toDouble() ?: 0.0))
        }

        val queries = ArrayList<String>(count)
        val usedTopics = HashSet<CyberSubTopic>()
        var guard = 0
        while (queries.size < count && guard < count * 6) {
            guard++
            var topic = weightedPick(weighted)
            if (CyberDiscovery.shouldExplore()) {
                topic = CyberDiscovery.adjacentSubTopics(topic).randomOrNull() ?: topic
            }

            val keywordBank = CyberLexicon.SUBTOPIC_KEYWORDS[topic].orEmpty()
            val toolBank = CyberLexicon.OBSCURE_TOOLS + CyberLexicon.BASIC_TOOLS
            val term = (keywordBank + toolBank.filter { Random.nextFloat() < 0.3f })
                .randomOrNull() ?: topic.displayName.lowercase()

            val languageCode = CyberLexicon.LANGUAGE_MODIFIERS.keys.random()
            val modifier = CyberLexicon.LANGUAGE_MODIFIERS.getValue(languageCode).random()

            val query = "$term $modifier".trim()
            if (queries.none { it.equals(query, ignoreCase = true) }) {
                queries.add(query)
                usedTopics.add(topic)
            }
        }

        // Guarantee topic diversity: if everything collapsed onto one topic, top up with
        // a couple of guaranteed-different ones.
        if (usedTopics.size <= 1 && queries.size < count) {
            CyberSubTopic.values().toList().shuffled().take(count - queries.size).forEach { topic: CyberSubTopic ->
                val term = CyberLexicon.SUBTOPIC_KEYWORDS[topic]?.randomOrNull() ?: topic.displayName
                queries.add("$term ${CyberLexicon.LANGUAGE_MODIFIERS.getValue("en").random()}")
            }
        }

        return queries.take(max(count, 6))
    }

    private fun weightedPick(weighted: List<Pair<CyberSubTopic, Double>>): CyberSubTopic {
        val total = weighted.sumOf { it.second }
        var roll = Random.nextDouble(total)
        for ((topic, weight) in weighted) {
            roll -= weight
            if (roll <= 0.0) return topic
        }
        return weighted.last().first
    }
}

// ============================================================================
// 7. DISCOVERY (epsilon reduced from 0.20 -> 0.03, adjacency kept within cyber domain)
// ============================================================================

object CyberDiscovery {
    private const val EPSILON = 0.03f

    fun shouldExplore(): Boolean = Random.nextFloat() < EPSILON

    /** Adjacent sub-topics for mild exploration — never leaves the cyber domain. */
    fun adjacentSubTopics(topic: CyberSubTopic): List<CyberSubTopic> = when (topic) {
        CyberSubTopic.REVERSE_ENGINEERING -> listOf(CyberSubTopic.MALWARE_ANALYSIS, CyberSubTopic.EXPLOIT_DEV, CyberSubTopic.FIRMWARE_HARDWARE)
        CyberSubTopic.MALWARE_ANALYSIS -> listOf(CyberSubTopic.REVERSE_ENGINEERING, CyberSubTopic.DFIR, CyberSubTopic.THREAT_INTEL)
        CyberSubTopic.EXPLOIT_DEV -> listOf(CyberSubTopic.REVERSE_ENGINEERING, CyberSubTopic.NEW_EXPLOITS_RESEARCH, CyberSubTopic.WEB_APPSEC)
        CyberSubTopic.WEB_APPSEC -> listOf(CyberSubTopic.EXPLOIT_DEV, CyberSubTopic.CRYPTO_WEB3_HACKS, CyberSubTopic.CLOUD_SECURITY)
        CyberSubTopic.DFIR -> listOf(CyberSubTopic.MALWARE_ANALYSIS, CyberSubTopic.BLUE_TEAM_DETECTION, CyberSubTopic.THREAT_INTEL)
        CyberSubTopic.RED_TEAM_AD -> listOf(CyberSubTopic.BLUE_TEAM_DETECTION, CyberSubTopic.BLACK_HAT_OFFENSIVE_RESEARCH, CyberSubTopic.CLOUD_SECURITY)
        CyberSubTopic.BLUE_TEAM_DETECTION -> listOf(CyberSubTopic.RED_TEAM_AD, CyberSubTopic.DFIR, CyberSubTopic.THREAT_INTEL)
        CyberSubTopic.CLOUD_SECURITY -> listOf(CyberSubTopic.RED_TEAM_AD, CyberSubTopic.WEB_APPSEC, CyberSubTopic.GENERAL_RESEARCH)
        CyberSubTopic.CRYPTO -> listOf(CyberSubTopic.CRYPTO_WEB3_HACKS, CyberSubTopic.EXPLOIT_DEV, CyberSubTopic.GENERAL_RESEARCH)
        CyberSubTopic.FIRMWARE_HARDWARE -> listOf(CyberSubTopic.REVERSE_ENGINEERING, CyberSubTopic.MOBILE_SECURITY, CyberSubTopic.EXPLOIT_DEV)
        CyberSubTopic.MOBILE_SECURITY -> listOf(CyberSubTopic.FIRMWARE_HARDWARE, CyberSubTopic.REVERSE_ENGINEERING, CyberSubTopic.WEB_APPSEC)
        CyberSubTopic.THREAT_INTEL -> listOf(CyberSubTopic.DFIR, CyberSubTopic.MALWARE_ANALYSIS, CyberSubTopic.DARK_WEB_RESEARCH)
        CyberSubTopic.GENERAL_RESEARCH -> listOf(CyberSubTopic.BLACK_HAT_OFFENSIVE_RESEARCH, CyberSubTopic.NEW_EXPLOITS_RESEARCH, CyberSubTopic.WEB_APPSEC)
        CyberSubTopic.DARK_WEB_RESEARCH -> listOf(CyberSubTopic.THREAT_INTEL, CyberSubTopic.GENERAL_RESEARCH, CyberSubTopic.CRYPTO_WEB3_HACKS)
        CyberSubTopic.BLACK_HAT_OFFENSIVE_RESEARCH -> listOf(CyberSubTopic.RED_TEAM_AD, CyberSubTopic.NEW_EXPLOITS_RESEARCH, CyberSubTopic.EXPLOIT_DEV)
        CyberSubTopic.CRYPTO_WEB3_HACKS -> listOf(CyberSubTopic.CRYPTO, CyberSubTopic.WEB_APPSEC, CyberSubTopic.THREAT_INTEL)
        CyberSubTopic.NEW_EXPLOITS_RESEARCH -> listOf(CyberSubTopic.EXPLOIT_DEV, CyberSubTopic.BLACK_HAT_OFFENSIVE_RESEARCH, CyberSubTopic.WEB_APPSEC)
    }
}

// ============================================================================
// 8. LEARNER (stateless logic; persistence lives behind CyberInterestRepository)
// ============================================================================

object CyberLearner {
    /** Reuses NeuroScoring's learning-rate curve so general and cyber learning feel consistent. */
    fun learningDelta(baseWeight: Float, watchRatio: Float): Float {
        val alpha = NeuroScoring.calculateLearningRate(watchRatio)
        return baseWeight * (1f - alpha)
    }
}
