// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.viettelex

import com.viettelex.keyboard.AdjacentKeyFixer
import com.viettelex.keyboard.VNSuggest
import com.viettelex.telexcore.SyllableValidator
import com.viettelex.telexcore.TelexEngine
import java.util.Locale

/**
 * 5-tier offline Vietnamese Telex key-slip recovery, personal typo-pair learning lookup,
 * and offline sentence proofreader.
 *
 * Priority at word boundaries (Space / punctuation) in <2ms per word:
 * - Ignore List (skip immediately) -> Personal learned typo pairs -> Tiers 1–5:
 * - Tier 1 (Cost 1): Collapse doubled leading/trailing consonants (`ttrường` -> `trường`,
 *   `đượcc` -> `được`) and fix stray `w` slips (`vieetws` -> `viết`, `bietws` -> `biết`,
 *   `tieengws` -> `tiếng`, `khongwo` -> `không`).
 * - Tier 2 (Cost 2): Swap one adjacent key pair `(i, i+1)` (`kôhng` -> `không`,
 *   `ngưiof` -> `người`, `tinegs` -> `tiếng`, `mouns` -> `muốn`, `đợuc` -> `được`).
 * - Tier 3 (Cost 3): Delete one stray character that is QWERTY-adjacent to its neighbor
 *   (`khônhg` -> `không`, `ngươigf` -> `người`, `cpos` -> `có`, `duocwjs` -> `dược`).
 * - Tier 4 (Cost 4): Recover `u+e+<tone>` / `o+e+<tone>` -> `w` (`tuej` -> `tự`, `suej` -> `sự`,
 *   `nuer` -> `nữ`) or substitute one character with a QWERTY neighbor (`ngyoiwf` -> `người`,
 *   `khpng` -> `không`), strictly gated by [VietCommonSyllables].
 * - Tier 5 (Cost 5): Split two glued Vietnamese syllables when Space was missed (`đilàm` -> `đi làm`,
 *   `khoongbieets` -> `không biết`, `làmviệc` -> `làm việc`) or slipped onto a bottom-row key
 *   `v/b/n/m` (`hoomvnay` -> `hôm nay`, `khoongnbieets` -> `không biết`, `ănvcơm` -> `ăn cơm`,
 *   `tôibđang` -> `tôi đang`), strictly protected against English/brand/tech words.
 */
object VietTelexSlipFixer {

    private val VI_LOCALE = Locale("vi", "VN")
    private val TELEX_TONE_KEYS = setOf('s', 'f', 'r', 'x', 'j')
    private val TELEX_MARK_KEYS = setOf('s', 'f', 'r', 'x', 'j', 'w', 'd')
    private val SPACE_SLIP_BOTTOM_KEYS = setOf('v', 'b', 'n', 'm')
    private val TIER5_ENGLISH_ENDINGS = arrayOf(
        "er", "or", "ar", "al", "ed", "ly", "ic", "ty", "ry", "us", "is", "um", "es",
    )

    private const val TIER4_SPATIAL_WEIGHT = 100f
    private const val TIER4_FAR_NEIGHBOR_MAX_RATIO = 1.35f
    private const val TIER4_FAR_NEIGHBOR_PROTECTED_FREQ = 200
    private const val TIER3_SPATIAL_WEIGHT = 100f
    private const val TIER1_W_SPATIAL_WEIGHT = 60f
    private const val MISSING_KEY_DRIFT_WEIGHT = 40f
    private const val TIER5_SPACE_DRIFT_WEIGHT = 60f

    /**
     * Normalized touch coordinate in key-pitch units (`x / keyWidth`, `y / keyHeight`).
     * Pure-JVM value type so spatial scoring tests run directly on the JVM without Android APIs.
     */
    data class TouchPoint(val x: Float, val y: Float)

    /** Canonical QWERTY key centers in key-pitch units (fallback when layout geometry is absent). */
    val DEFAULT_QWERTY_CENTERS: Map<Char, TouchPoint> = buildMap {
        fun addRow(keys: String, xOffset: Float, yCenter: Float) {
            for (i in keys.indices) {
                put(keys[i], TouchPoint(xOffset + i + 0.5f, yCenter))
            }
        }
        addRow("qwertyuiop", 0.0f, 0.5f)
        addRow("asdfghjkl", 0.5f, 1.5f)
        addRow("zxcvbnm", 1.5f, 2.5f)
        put(' ', TouchPoint(5.0f, 3.5f))
    }

    /**
     * Optional per-keystroke spatial touch profile for the current composing word.
     *
     * @property rawTouches Per-character normalized touch points aligned with `rawKeystrokes`
     *           indices; entries may be `null` when a keystroke has no valid touch coordinate
     *           (e.g. hardware keyboard, resumed word, or missing pointer).
     * @property keyCenters Normalized centers for letter keys `'a'..'z'` (and `' '` for Spacebar)
     *           derived from the active keyboard layout; defaults to [DEFAULT_QWERTY_CENTERS].
     */
    data class TouchProfile(
        val rawTouches: List<TouchPoint?>,
        val keyCenters: Map<Char, TouchPoint> = DEFAULT_QWERTY_CENTERS,
    ) {
        fun touchAt(index: Int): TouchPoint? =
            if (index in rawTouches.indices) rawTouches[index] else null

        fun keyCenter(ch: Char): TouchPoint? =
            keyCenters[ch.lowercaseChar()] ?: DEFAULT_QWERTY_CENTERS[ch.lowercaseChar()]

        /** Euclidean distance in normalized key units from touch at [rawIndex] to center of [targetKey]. */
        fun distanceToKey(rawIndex: Int, targetKey: Char): Float? {
            val touch = touchAt(rawIndex) ?: return null
            val center = keyCenter(targetKey) ?: return null
            return kotlin.math.hypot((touch.x - center.x).toDouble(), (touch.y - center.y).toDouble()).toFloat()
        }

        /**
         * Ratio `d(touch[rawIndex], center(targetKey)) / d(center(typedKey), center(targetKey))`.
         * Values < 1.0 mean the tap landed closer to [targetKey] than a centered tap on [typedKey];
         * values > 1.0 mean the tap landed on the opposite side away from [targetKey].
         */
        fun substitutionRatio(rawIndex: Int, typedKey: Char, targetKey: Char): Float? {
            val touch = touchAt(rawIndex) ?: return null
            val target = keyCenter(targetKey) ?: return null
            val typed = keyCenter(typedKey) ?: return null
            val dTarget = kotlin.math.hypot((touch.x - target.x).toDouble(), (touch.y - target.y).toDouble()).toFloat()
            val dPair = kotlin.math.hypot((typed.x - target.x).toDouble(), (typed.y - target.y).toDouble()).toFloat()
                .coerceAtLeast(0.75f)
            return dTarget / dPair
        }

        /**
         * Measures how much the touch at [rawIndex] drifted toward [targetKey] relative to [typedKey]'s center.
         * Positive means the finger leaned toward [targetKey]; negative means it leaned away.
         */
        fun driftTowardKey(rawIndex: Int, typedKey: Char, targetKey: Char): Float? {
            val touch = touchAt(rawIndex) ?: return null
            val target = keyCenter(targetKey) ?: return null
            val typed = keyCenter(typedKey) ?: return null
            val dCenter = kotlin.math.hypot((typed.x - target.x).toDouble(), (typed.y - target.y).toDouble()).toFloat()
            val dTouch = kotlin.math.hypot((touch.x - target.x).toDouble(), (touch.y - target.y).toDouble()).toFloat()
            return (dCenter - dTouch).coerceIn(-0.4f, 0.4f)
        }

        /**
         * Signed vertical drift (in key-height units) from a bottom-row key center toward the Spacebar below it.
         * Positive means the tap landed closer to the Spacebar; negative means higher up away from Space.
         */
        fun spaceProximityDrift(rawIndex: Int, typedKey: Char): Float? {
            val touch = touchAt(rawIndex) ?: return null
            val typed = keyCenter(typedKey) ?: return null
            val space = keyCenter(' ') ?: return null
            if (space.y <= typed.y) return null
            return (touch.y - typed.y).coerceIn(-0.5f, 0.6f)
        }

        companion object {
            /**
             * Builds a density-independent [TouchProfile] from raw pixel arrays (such as
             * `InputPointers.getXCoordinates()` / `getYCoordinates()`) and keyboard key pitch.
             * Returns `null` when dimensions are invalid or no valid non-negative coordinates exist.
             */
            @JvmStatic
            @JvmOverloads
            fun fromPixelArrays(
                xCoords: IntArray,
                yCoords: IntArray,
                count: Int,
                keyWidth: Float,
                keyHeight: Float,
                keyCenters: Map<Char, TouchPoint> = DEFAULT_QWERTY_CENTERS,
            ): TouchProfile? {
                if (count <= 0 || keyWidth <= 0f || keyHeight <= 0f) return null
                val n = minOf(count, xCoords.size, yCoords.size)
                if (n <= 0) return null
                val touches = ArrayList<TouchPoint?>(n)
                var anyValid = false
                for (i in 0 until n) {
                    val x = xCoords[i]
                    val y = yCoords[i]
                    if (x >= 0 && y >= 0) {
                        touches.add(TouchPoint(x / keyWidth, y / keyHeight))
                        anyValid = true
                    } else {
                        touches.add(null)
                    }
                }
                return if (anyValid) TouchProfile(touches, keyCenters) else null
            }
        }
    }

    /** Valid Vietnamese ASCII onsets (excluding 'q' so qu+e words like quẻ/quế/quê are protected). */
    private val GROUP_B_ONSETS = listOf(
        "ngh", "ch", "dd", "gh", "gi", "kh", "ng", "nh", "ph", "th", "tr",
        "b", "c", "d", "g", "h", "k", "l", "m", "n", "p", "r", "s", "t", "v", "x", ""
    )

    /** Common Vietnamese chat abbreviations & internet shorthand that must NEVER be auto-fixed. */
    val PROTECTED_CHAT_ABBREVIATIONS: Set<String> = hashSetOf(
        "k", "ko", "kh", "dc", "đc", "đk", "dk", "ok", "oke", "oki", "uk", "uh", "uhm",
        "ntn", "tks", "cx", "cg", "bt", "nt", "đt", "dt", "sdt", "stk", "fb", "zl", "clb",
        "vl", "vcl", "vkl", "đm", "dm", "cmn", "ad", "ib", "rep", "acc", "app", "apk", "api",
        "key", "pro", "max", "air", "vip", "gym", "elo", "vnd", "usd", "usdt", "cny",
        "vs", "mn", "mng", "trl", "ns", "nx", "sp", "hd", "cty", "nv", "sn", "hpbd", "tks",
        "thx", "pls", "plz", "btw", "omg", "lol", "lmao", "brb", "afk", "gg", "ez", "idk",
    )

    /** Common English words that must NEVER be altered by offline Telex slip recovery. */
    val PROTECTED_ENGLISH_WORDS: Set<String> = hashSetOf(
        // Core protected English words
        "true", "blue", "due", "clue", "glue", "fuel", "duel", "cue", "hue", "sue",
        "guest", "guests", "queue", "queues", "quiet", "quick", "quite",
        "text", "texts", "windows", "window", "folder", "folders", "browser", "browsers",
        "cursor", "cursors", "wifi", "google", "update", "updates", "updated",
        "budget", "budgets", "sentry",
        // Common English words containing ue/oe/w or Telex-like tails
        "user", "users", "value", "values", "issue", "issues", "argue", "argues",
        "venue", "venues", "vague", "rogue", "plague", "league", "tongue", "unique",
        "opaque", "torque", "cheque", "mosque", "statue", "virtue", "tissue", "rescue",
        "pursue", "avenue", "revenue", "continue", "overdue", "residue", "cruel", "gruel",
        "fluent", "query", "quest", "quell", "quilt", "queen", "queer", "quench",
        "squeeze", "square", "squad", "squash", "squat", "squid", "quote", "quotes",
        "shoes", "shoe", "goes", "does", "toes", "foes", "woes", "hoes", "poet", "poem",
        "poetry", "aloe", "canoe", "oboe", "echoes", "heroes", "tomatoes", "potatoes",
        "news", "view", "views", "laws", "paws", "raws", "saws", "jaws", "flaws", "draws",
        "shows", "flows", "glows", "grows", "knows", "blows", "slows", "snows", "throws",
        "crowd", "crowds", "down", "town", "brown", "crown", "drown", "frown", "gown",
        "power", "tower", "lower", "flower", "shower", "owner", "answer", "sewer", "newer",
        "fewer", "viewer", "review", "preview", "interview", "overview", "network",
        "framework", "homework", "teamwork", "workflow", "password", "keyword", "forward",
        "backward", "toward", "towards", "award", "reward", "software", "hardware",
        "firmware", "website", "websites", "web", "week", "weekend", "weekly", "weight",
        "weird", "welcome", "well", "west", "what", "wheel", "when", "where", "whether",
        "which", "while", "white", "who", "whole", "whom", "whose", "why", "wide", "width",
        "wife", "wild", "will", "win", "wind", "wine", "wing", "winner", "winter", "wire",
        "wireless", "wise", "wish", "with", "within", "without", "wolf", "woman", "women",
        "wonder", "wood", "word", "words", "work", "worker", "world", "worry", "worse",
        "worst", "worth", "would", "wound", "wrap", "write", "writer", "wrong", "wrote",
        // Common tech / brand / everyday English words
        "server", "service", "client", "cloud", "github", "gitlab", "docker", "linux",
        "macos", "android", "iphone", "ipad", "apple", "gemini", "openai", "claude",
        "kotlin", "java", "python", "swift", "rust", "golang", "react", "flutter",
        "gradle", "maven", "commit", "branch", "merge", "rebase", "deploy", "debug",
        "release", "build", "error", "warning", "status", "config", "setting", "settings",
        "profile", "account", "login", "logout", "signup", "token", "secret", "apikey",
        "prompt", "model", "chat", "email", "gmail", "zoom", "slack", "teams", "discord",
        "youtube", "facebook", "tiktok", "zalo", "shopee", "lazada", "grab", "momo",
        "excel", "chrome", "safari", "firefox", "edge", "vscode", "studio", "terminal",
        "script", "table", "index", "cache", "redis", "mongo", "mysql", "postgres",
        "nginx", "proxy", "domain", "https", "http", "json", "html", "yaml", "regex",
        "async", "await", "class", "struct", "enum", "const", "final", "static", "public",
        "private", "return", "import", "export", "module", "package", "library", "plugin",
        "widget", "layout", "screen", "button", "dialog", "toast", "theme", "light", "dark",
        "color", "style", "font", "icon", "image", "video", "audio", "music", "photo",
        "camera", "phone", "mobile", "laptop", "tablet", "mouse", "keyboard", "monitor",
        "router", "cable", "charge", "battery", "memory", "storage", "backup", "restore",
        "upload", "download", "install", "remove", "delete", "create", "select", "insert",
        "search", "filter", "sort", "group", "count", "total", "price", "order", "invoice",
        "report", "chart", "graph", "score", "grade", "level", "stage", "phase", "sprint",
        "ticket", "patch", "hotfix", "check", "test", "tests", "suite", "mock", "spec",
        "docs", "readme", "guide", "manual", "note", "notes", "todo", "done", "draft",
        "ready", "start", "stop", "pause", "reset", "clear", "clean", "close", "open",
        "save", "load", "read", "send", "push", "pull", "sync", "ping", "admin", "member",
        "staff", "team", "role", "roles", "scope", "grant", "allow", "deny", "block",
        "trust", "audit", "trace", "event", "alert", "stack", "heap", "tree", "node",
        "link", "path", "route", "host", "port", "socket", "stream", "file", "files",
        "disk", "drive", "quota", "limit", "rate", "retry", "delay", "sleep", "wait",
        "lock", "guard", "watch", "probe", "health", "alive", "live", "local", "azure",
        "figma", "notion", "linear", "jira", "trello", "canva", "adobe", "unity", "steam",
        "uber", "netflix", "spotify", "amazon", "paypal", "stripe", "visa", "leobog",
        // Common short English words that could collide with edits
        "case", "base", "vase", "nose", "rose", "pose", "lose", "hose", "dose", "muse",
        "fuse", "wise", "rise", "size", "safe", "cafe", "life", "more", "core",
        "bore", "sore", "tore", "wore", "gore", "lore", "pore", "care", "bare", "dare",
        "fare", "hare", "mare", "rare", "ware", "hire", "fire", "tire", "pure", "cure",
        "sure", "lure", "here", "mere", "were", "hard", "card", "ward", "yard", "lord",
        "bird", "nerd", "herd", "ford", "next", "desk", "best", "rest", "fast",
        "last", "past", "cast", "vast", "mast", "list", "mist", "fist", "cost", "lost",
        "most", "post", "must", "dust", "just", "rust", "lust", "bust", "gust", "plus",
        "thus", "this", "that", "they", "them", "then", "than", "from", "have", "been",
        "very", "good", "time", "year", "make", "take", "give", "come", "know",
        "some", "home", "name", "same", "game", "came", "line", "mine", "fine", "nine",
        "date", "late", "mate", "gate", "hate", "free", "need", "keep",
        "feel", "seem", "seen", "meet", "deep", "help", "left",
        "head", "hand", "part", "place", "point", "right", "great", "small", "large",
        "short", "first", "after", "under", "never", "every", "still", "might", "could",
        "should", "about", "there", "their", "these", "those", "other", "water",
        "both", "high", "bath", "math", "each", "much", "such", "rich", "truth", "youth",
        "month", "north", "south", "earth", "birth", "death", "light", "night", "sight",
        "cash", "dash", "wash", "fish", "dish", "push", "rush", "mesh", "bush", "hash", "rash",
        "hello", "sorry", "thank", "thanks", "please", "money", "happy", "party",
        "coffee", "school", "office", "market", "system", "design", "format", "export",
        // Brands, proper places & everyday English words guarded against Tier-5 space-splitting
        "comment", "comments", "banner", "banners", "vietnam", "wechat", "hanoi", "saigon",
        "danang", "samsung", "honor", "xiaomi", "huawei", "oppo", "vivo", "telegram",
        "instagram", "whatsapp", "linkedin", "twitter", "reddit", "messenger", "chatgpt",
        "deepseek", "copilot", "ubuntu", "firebase", "supabase", "vercel", "cloudflare",
        "alibaba", "taobao", "alipay", "binance", "vnpay", "viettel", "vinaphone", "mobifone",
        "tiki", "sendo", "number", "summer", "dinner", "manner", "corner", "master", "common",
        "bacon", "canon", "lemon", "human", "roman", "melon", "demon", "salon", "bison",
        "mason", "canvas", "campus", "bonus", "minus", "focus", "virus", "lotus", "nexus",
        "moment", "element", "document", "argument", "segment", "channel", "connect", "content",
        "concept", "contact", "context", "control", "confirm", "console", "convert", "company",
        "compare", "compact", "compile", "compose", "compute", "command", "combine", "combat",
        "cabinet", "calendar", "manager", "minimal", "seminar", "similar", "vitamin", "internet",
        "internal", "cancel", "camel", "panel", "hotel", "motel", "novel", "label", "towel",
        "vowel", "travel", "marvel", "barrel", "tunnel", "funnel", "parcel", "portal", "mental",
        "dental", "rental", "annual", "casual", "visual", "actual", "virtual", "mutual",
        "normal", "formal", "modern", "golden", "garden", "burden", "border", "barber",
        "timber", "bumper", "vendor", "senior", "junior", "mentor", "doctor", "editor",
        "author", "factor", "sector", "vector", "center", "hunter", "bitter", "butter",
        "matter", "letter", "better", "sister", "mister", "poster", "roster", "tester",
        "dealer", "header", "leader", "reader", "holder", "killer", "seller", "boiler",
        "cooler", "roller", "helper", "silver", "super", "paper", "tiger", "river", "liver",
        "mother", "father", "brother", "rather", "gather", "bother", "either", "neither",
        "together", "another", "however", "forever", "cartoon", "balloon", "monsoon",
        "bedroom", "boomer", "booster", "moon", "noon", "soon", "room", "cool", "book", "look",
        "boot", "root", "door", "poor", "loop", "pool", "tool", "mood", "choose", "loose",
        "goose", "cookie", "agree", "degree", "bowl", "dawn", "lawn", "allow", "below", "arrow",
    )

    private val ENGLISH_CONSONANT_CLUSTERS = arrayOf(
        "str", "spr", "scr", "shr", "spl", "squ",
        "sh", "st", "sp", "pr", "pl", "br", "bl", "cr", "cl", "fr", "fl", "dr", "gr", "wh", "ck",
        "gl", "sc", "sk", "sl", "sm", "sn", "sw", "tw", "wr",
    )

    private val ENGLISH_SUFFIXES = arrayOf("tion", "ing", "ment")

    private val VN_STOP_CODA_ENDINGS = arrayOf("ch", "c", "p", "t")
    private val VN_ALLOWED_STOP_TONES = setOf('s', 'j')

    /** Maps every precomposed Vietnamese letter to (asciiBase, telexModOrNull, telexToneOrNull). */
    private data class VnCharDecomp(val base: Char, val mod: Char?, val tone: Char?)

    private val VN_CHAR_MAP: Map<Char, VnCharDecomp> = buildMap {
        fun addFamily(chars: String, base: Char, mod: Char?) {
            // Order: plain, acute(s), grave(f), hook(r), tilde(x), dot(j)
            val tones = charArrayOf('\u0000', 's', 'f', 'r', 'x', 'j')
            for (i in chars.indices) {
                val t = if (tones[i] == '\u0000') null else tones[i]
                put(chars[i], VnCharDecomp(base, mod, t))
            }
        }
        addFamily("aáàảãạ", 'a', null)
        addFamily("ăắằẳẵặ", 'a', 'w')
        addFamily("âấầẩẫậ", 'a', 'a')
        addFamily("eéèẻẽẹ", 'e', null)
        addFamily("êếềểễệ", 'e', 'e')
        addFamily("iíìỉĩị", 'i', null)
        addFamily("oóòỏõọ", 'o', null)
        addFamily("ôốồổỗộ", 'o', 'o')
        addFamily("ơớờởỡợ", 'o', 'w')
        addFamily("uúùủũụ", 'u', null)
        addFamily("ưứừửữự", 'u', 'w')
        addFamily("yýỳỷỹỵ", 'y', null)
        put('đ', VnCharDecomp('d', 'd', null))
    }

    /**
     * Strict standard Vietnamese syllable validator:
     * - Valid standard onset + valid standard rime (rejecting teencode, `kr`, `k` coda)
     * - Rejects incomplete open diphthongs (`iê`, `uô`, `ươ`, `yê`, `oă`, `uâ`, `uơ` without coda)
     * - Enforces mandatory stop-coda tone rule (`c, ch, p, t` ONLY allow sắc or nặng).
     */
    @JvmStatic
    fun isValidVietnameseSyllable(word: String): Boolean {
        if (word.isEmpty() || word.length > 10) return false
        val lower = word.lowercase(VI_LOCALE)
        if (!SyllableValidator.isValidSyllable(lower, teencode = false)) return false
        if (lower.startsWith("kr")) return false
        val toneless = stripTonesLower(lower)
        if (toneless.endsWith("k")) return false
        if (isIncompleteOpenDiphthongToneless(toneless)) return false
        // Explicitly double-check stop-coda tone rule: c, ch, p, t only accept sắc or nặng
        if (VN_STOP_CODA_ENDINGS.any { toneless.endsWith(it) }) {
            val tone = extractTone(lower)
            if (tone !in VN_ALLOWED_STOP_TONES) return false
        }
        return true
    }

    /**
     * Attempts offline recovery for a broken Telex word at word boundary.
     *
     * Priority: Ignore List (skip) -> Learned Personal Typo Pairs -> Tiers 1–4 -> Tier 5 (space-split).
     *
     * @param rawKeystrokes Raw keystrokes typed for the word (or the word itself when proofreading offline).
     * @param committedWord The word produced by TelexEngine before slip fixing (defaults to [rawKeystrokes]).
     * @param isSentenceStart Whether the word starts a sentence (protects mid-sentence capitalized proper nouns).
     * @param settings Optional VietTelex settings snapshot.
     * @param ignoredWords Personal self-learned whitelist (defaults to [VietTelexSettings.ignoredWords]).
     * @param personalTypoPairs Personal learned typo pairs (defaults to [VietTelexSettings.personalTypoPairs]).
     * @return The corrected Vietnamese syllable (or 2-word split from Tier 5) preserving original capitalization,
     *         or `null` if untouched.
     */
    @JvmStatic
    @JvmOverloads
    fun fix(
        rawKeystrokes: String,
        committedWord: String = rawKeystrokes,
        isSentenceStart: Boolean = true,
        settings: VietTelexSettings.Values? = VietTelexSettings.current,
        ignoredWords: Set<String> = VietTelexSettings.ignoredWords,
        personalTypoPairs: Map<String, String> = VietTelexSettings.personalTypoPairs,
        prevWord: String? = null,
        touchProfile: TouchProfile? = null,
    ): String? {
        val surface = committedWord.ifEmpty { rawKeystrokes }
        if (surface.length !in 2..20 || rawKeystrokes.length !in 2..20) return null

        // Only operate on pure alphabetic words (protects digits like 150k, 5.992, URLs, emails, symbols).
        if (!surface.all { it.isLetter() } || !rawKeystrokes.all { it.isLetter() }) return null

        val lowerSurface = surface.lowercase(VI_LOCALE)
        val lowerRaw = rawKeystrokes.lowercase(VI_LOCALE)

        // 1. Personal learned whitelist (from >= 2 instant-undo actions) — highest priority.
        if (lowerSurface in ignoredWords || lowerRaw in ignoredWords) return null

        // 2. If already a 100% valid standard Vietnamese syllable, never run Tiers 1-5;
        //    only check Lane-1 high-confidence Bigram context fix when prevWord is available.
        if (isValidVietnameseSyllable(surface)) {
            if (!prevWord.isNullOrEmpty()) {
                return VietBigramDictionary.findHighConfidenceForwardFix(
                    prevWord = prevWord,
                    currWord = surface,
                    isSentenceStart = isSentenceStart,
                    ignoredWords = ignoredWords,
                )?.fixedWord
            }
            return null
        }

        // 3. Respect explicit Telex double-tap undo (e.g. "tuww" -> "tuw", "ass" -> "as", "aaa" -> "aa").
        if (committedWord.isNotEmpty()
            && committedWord.length < rawKeystrokes.length
            && committedWord.all { it.code < 128 }
        ) {
            return null
        }

        // 4. Protect ALL-CAPS acronyms (e.g. APK, VND, USB), mixed internal caps (iPhone, YouTube),
        //    and mid-sentence capitalized proper nouns.
        if (isAllCapsWord(surface) || isAllCapsWord(rawKeystrokes)) return null
        if (hasMixedInternalCaps(surface) || hasMixedInternalCaps(rawKeystrokes)) return null
        if (!isSentenceStart && surface[0].isUpperCase()) return null

        // 5. Personal learned typo pairs (priority right after Ignore List, before Tiers 1–5).
        val learnedTarget = personalTypoPairs[lowerSurface] ?: personalTypoPairs[lowerRaw]
        if (learnedTarget != null && learnedTarget != lowerSurface) {
            return applyOriginalCase(learnedTarget, surface)
        }

        // 6. Protect common chat abbreviations.
        if (lowerSurface in PROTECTED_CHAT_ABBREVIATIONS || lowerRaw in PROTECTED_CHAT_ABBREVIATIONS) return null

        // 7. Protect English words & English morphological patterns (only for pure ASCII inputs without VN diacritics).
        val hasVnDiacritic = hasVietnameseUnicodeChar(surface)
        if (!hasVnDiacritic && (isProtectedEnglish(lowerSurface) || isProtectedEnglish(lowerRaw))) {
            return null
        }

        if (surface.length <= 14 && rawKeystrokes.length <= 14) {
            val preferRawAscii = rawKeystrokes.all { it.code < 128 }
            val asciiTelex = if (preferRawAscii && rawKeystrokes != surface) {
                rawKeystrokes
            } else {
                unicodeToTelex(surface)
            }

            // ---- Broken Unicode ưo/uơ diphthong (missing horn spread and/or tone, e.g. ngưoi -> người) ----
            if (hasVnDiacritic && ("ưo" in lowerSurface || "uơ" in lowerSurface)) {
                fixBrokenUoDiphthong(lowerSurface, settings)?.let {
                    return applyOriginalCase(it, surface)
                }
            }

            // ---- Tier 1 (Cost 1): Doubled leading/trailing consonants & stray 'w' slips ----
            fixTier1(surface, lowerSurface, rawKeystrokes, lowerRaw, settings, touchProfile)?.let {
                return applyOriginalCase(it, surface)
            }

            // ---- Tier 2 (Cost 2): Adjacent character transposition (2-thumb rhythm slip) ----
            fixTier2(surface, rawKeystrokes, asciiTelex, settings)?.let {
                return applyOriginalCase(it, surface)
            }

            // ---- High-precision Telex w->e slip (u+e+<tone> / o+e+<tone>) before Tier 3 delete ----
            // Prevents Tier 3 from deleting 'e' (adjacent to 'r'/'s') in tuej/tues/tuer -> tủ/tú instead of tự/tứ/tử.
            val ueSource = if (lowerRaw.all { it.code < 128 }) lowerRaw else asciiTelex.lowercase(VI_LOCALE)
            fixGroupUeOe(ueSource, settings)?.let {
                return applyOriginalCase(it, surface)
            }

            // ---- Tier 3 (Cost 3): Delete 1 QWERTY-adjacent stray character ----
            fixTier3(surface, rawKeystrokes, asciiTelex, settings, touchProfile)?.let {
                return applyOriginalCase(it, surface)
            }

            // ---- Tier 3B: Toned Vietnamese syllable + 1 stray trailing consonant (e.g. vậyh -> vậy, mớih -> mới) ----
            if (hasVnDiacritic && extractTone(lowerSurface) != null) {
                fixTrailingStrayCharOnMarkedSyllable(lowerSurface)?.let {
                    return applyOriginalCase(it, surface)
                }
            }

            // ---- Tier 4 (Cost 4): 1 QWERTY neighbor substitution (strictly common syllables) ----
            fixTier4(surface, lowerSurface, rawKeystrokes, lowerRaw, asciiTelex, settings, touchProfile)?.let {
                return applyOriginalCase(it, surface)
            }

            // ---- Tier 4B: Common missing-key slips (e.g. koong -> không, khôg -> không, ngươf -> người) ----
            fixMissingKey(lowerSurface, lowerRaw, asciiTelex, hasVnDiacritic, settings, touchProfile)?.let {
                return applyOriginalCase(it, surface)
            }

            // ---- Tier 4C: Toneless marked syllable + 1 stray trailing consonant fallback (e.g. tôik -> tôi, đâyh -> đây) ----
            if (hasVnDiacritic && extractTone(lowerSurface) == null) {
                fixTrailingStrayCharOnMarkedSyllable(lowerSurface)?.let {
                    return applyOriginalCase(it, surface)
                }
            }
        }

        // ---- Tier 5 (Cost 5): Space-splitting (missing Space or bottom-row v/b/n/m slip) ----
        fixTier5(lowerSurface, lowerRaw, hasVnDiacritic, settings, touchProfile)?.let {
            return applyOriginalCase(it, surface)
        }

        return null
    }

    /**
     * Retroactive Lane-1 Bigram fix on [prevWord] once [currWord] is committed on Space
     * (e.g. `từ động` -> `tự động`, `sữa chữa` -> `sửa chữa`), strictly tone-only and
     * skipped when `score(prevWord, currWord) > 0` or either token is ignored.
     */
    @JvmStatic
    @JvmOverloads
    fun fixRetroactiveBigram(
        prevWord: String?,
        currWord: String,
        prevIsSentenceStart: Boolean = true,
        ignoredWords: Set<String> = VietTelexSettings.ignoredWords,
    ): String? {
        if (prevWord.isNullOrEmpty()) return null
        return VietBigramDictionary.findHighConfidenceRetroFix(
            prevWord = prevWord,
            currWord = currWord,
            prevIsSentenceStart = prevIsSentenceStart,
            ignoredWords = ignoredWords,
        )?.fixedWord
    }

    /**
     * Tier 1 (Cost 1):
     * - Collapse doubled leading/trailing consonants (`ttrường` -> `trường`, `ccũng` -> `cũng`,
     *   `đượcc` -> `được`, `khôngg` -> `không`).
     * - Fix stray `w` in circumflex/complete syllables (`vieetws` -> `viết`, `bietws` -> `biết`,
     *   `tieengws` -> `tiếng`, `dieenwj` -> `diện`, `khongwo` -> `không`).
     */
    private fun fixTier1(
        surface: String,
        lowerSurface: String,
        raw: String,
        lowerRaw: String,
        settings: VietTelexSettings.Values?,
        touchProfile: TouchProfile? = null,
    ): String? {
        val candidates = LinkedHashSet<String>()

        // 1A: Doubled leading consonant (e.g. ttrường -> trường, ccũng -> cũng; skip dd = đ)
        if (lowerSurface.length >= 3 && lowerSurface[0] == lowerSurface[1] && !isVowelChar(lowerSurface[0])) {
            val droppedLead = lowerSurface.substring(1)
            if (isValidVietnameseSyllable(droppedLead)) {
                candidates.add(droppedLead)
            } else if (lowerSurface[0] != 'd') {
                composeCandidate(unicodeToTelex(droppedLead), settings, allowImplicitDiphthong = true)?.let {
                    candidates.add(it)
                }
            }
        }

        // 1B: Doubled trailing consonant (e.g. đượcc -> được, khôngg -> không)
        if (lowerSurface.length >= 3) {
            val last = lowerSurface.last()
            val prev = lowerSurface[lowerSurface.length - 2]
            if (last == prev && !isVowelChar(last)) {
                val droppedTail = lowerSurface.substring(0, lowerSurface.length - 1)
                if (isValidVietnameseSyllable(droppedTail)) {
                    candidates.add(droppedTail)
                } else {
                    composeCandidate(unicodeToTelex(droppedTail), settings, allowImplicitDiphthong = true)?.let {
                        candidates.add(it)
                    }
                }
            }
        }

        pickBestCandidate(candidates)?.let { return it }

        // 1C: Stray 'w' removal (or 'w' -> 'e' when 'e' is present) on raw/surface
        val wSource = if ('w' in lowerRaw) lowerRaw else if ('w' in lowerSurface) lowerSurface else null
        if (wSource != null && wSource.length >= 3) {
            val alignedWithTouches = touchProfile != null && wSource == lowerRaw
            val wIndices = wSource.indices.filter { it > 0 && wSource[it] == 'w' }.reversed()
            val deleteScored = LinkedHashMap<String, Float?>()
            for (idx in wIndices) {
                val withoutW = wSource.removeRange(idx, idx + 1)
                val telex = if (withoutW.all { it.code < 128 }) withoutW else unicodeToTelex(withoutW)
                composeCandidate(telex, settings, allowImplicitDiphthong = true)?.let { composed ->
                    if (composed != withoutW) {
                        val bonus = if (alignedWithTouches) {
                            touchProfile.distanceToKey(idx, 'w')?.let { offCenter ->
                                offCenter.coerceIn(0f, 1.0f) * TIER1_W_SPATIAL_WEIGHT
                            }
                        } else null
                        recordSpatialCandidate(deleteScored, composed, bonus)
                    }
                }
            }
            pickBestSpatialCandidate(deleteScored)?.let { return it }

            if ('e' in wSource) {
                val replaceScored = LinkedHashMap<String, Float?>()
                for (idx in wIndices) {
                    val replaced = wSource.substring(0, idx) + 'e' + wSource.substring(idx + 1)
                    val telex = if (replaced.all { it.code < 128 }) replaced else unicodeToTelex(replaced)
                    composeCandidate(telex, settings, allowImplicitDiphthong = false)?.let { composed ->
                        if (hasBaseDiacritic(composed)) {
                            val bonus = if (alignedWithTouches) {
                                touchProfile.substitutionRatio(idx, 'w', 'e')?.let { ratio ->
                                    (1.0f - ratio) * TIER1_W_SPATIAL_WEIGHT
                                }
                            } else null
                            recordSpatialCandidate(replaceScored, composed, bonus)
                        }
                    }
                }
                pickBestSpatialCandidate(replaceScored)?.let { return it }
            }
        }

        return null
    }

    /**
     * Tier 2 (Cost 2):
     * Swap one adjacent pair `(i, i+1)` on the surface word and/or Telex keystrokes and recompose
     * (`kôhng` -> `không`, `ngưiof` -> `người`, `tinegs` -> `tiếng`, `mouns` -> `muốn`, `đợuc` -> `được`).
     */
    private fun fixTier2(
        surface: String,
        raw: String,
        asciiTelex: String,
        settings: VietTelexSettings.Values?,
    ): String? {
        val candidates = LinkedHashSet<String>()
        val lowerSurface = surface.lowercase(VI_LOCALE)
        val lowerRaw = raw.lowercase(VI_LOCALE)
        val lowerAscii = asciiTelex.lowercase(VI_LOCALE)

        fun trySwapsOn(src: String, isUnicodeSource: Boolean) {
            if (src.length < 3) return
            val chars = src.toCharArray()
            for (i in 0 until chars.size - 1) {
                if (chars[i] == chars[i + 1]) continue
                val tmp = chars[i]
                chars[i] = chars[i + 1]
                chars[i + 1] = tmp

                val swapped = String(chars)
                if (isUnicodeSource && isValidVietnameseSyllable(swapped)) {
                    candidates.add(swapped)
                } else {
                    val telex = if (isUnicodeSource) unicodeToTelex(swapped) else swapped
                    composeCandidate(telex, settings, allowImplicitDiphthong = true)?.let { composed ->
                        if (isValidSwapResult(composed, src, isUnicodeSource)) {
                            candidates.add(composed)
                        }
                    }
                }

                // Restore
                chars[i + 1] = chars[i]
                chars[i] = tmp
            }
        }

        val hasVn = hasVietnameseUnicodeChar(lowerSurface)
        trySwapsOn(lowerSurface, isUnicodeSource = hasVn)
        if (lowerRaw != lowerSurface && lowerRaw.all { it.code < 128 }) {
            trySwapsOn(lowerRaw, isUnicodeSource = false)
        }
        if (lowerAscii != lowerSurface && lowerAscii != lowerRaw && lowerAscii.all { it.code < 128 }) {
            trySwapsOn(lowerAscii, isUnicodeSource = false)
        }

        return pickBestCandidate(candidates)
    }

    private fun isValidSwapResult(composed: String, source: String, isUnicodeSource: Boolean): Boolean {
        if (isUnicodeSource) return true
        // For pure ASCII swaps, require a common Vietnamese syllable so rare swaps (e.g. cpos -> cóp)
        // don't shadow a far more common Tier 3 deletion (cpos -> có).
        return VietCommonSyllables.isCommon(composed)
    }

    /**
     * Tier 3 (Cost 3):
     * Delete 1 character at index `i` ONLY IF it is QWERTY-adjacent to `i-1` or `i+1`
     * (or at the final position adjacent to a Telex mark at `i-2`, e.g. `duocwjs` -> `dược`).
     */
    private fun fixTier3(
        surface: String,
        raw: String,
        asciiTelex: String,
        settings: VietTelexSettings.Values?,
        touchProfile: TouchProfile? = null,
    ): String? {
        val candidateBonuses = LinkedHashMap<String, Float?>()
        val lowerSurface = surface.lowercase(VI_LOCALE)
        val lowerRaw = raw.lowercase(VI_LOCALE)
        val lowerAscii = asciiTelex.lowercase(VI_LOCALE)

        fun tryDeletesOn(src: String, isUnicodeSource: Boolean, alignedWithTouches: Boolean) {
            val len = src.length
            if (len < 3) return
            for (i in 0 until len) {
                val ch = src[i]
                // Never strip a word's sole initial consonant before a vowel (e.g. "koong" -> "ông").
                if (i == 0 && !isVowelChar(ch) && isVowelChar(src[1])) continue
                val chKey = baseAsciiChar(ch) ?: continue
                val prevKey = if (i > 0) baseAsciiChar(src[i - 1]) else null
                val nextKey = if (i + 1 < len) baseAsciiChar(src[i + 1]) else null
                val prev2Key = if (i == len - 1 && i >= 2) baseAsciiChar(src[i - 2]) else null

                val adjPrev = prevKey != null && isQwertyAdjacent(chKey, prevKey)
                val adjNext = nextKey != null && isQwertyAdjacent(chKey, nextKey)
                val adjPrev2 = prev2Key != null && prev2Key in TELEX_MARK_KEYS && isQwertyAdjacent(chKey, prev2Key)
                val adjBeforeTone = i == len - 1 && i >= 2
                    && prevKey != null && prevKey in TELEX_MARK_KEYS
                    && prev2Key != null && isQwertyAdjacent(chKey, prev2Key)
                if (!adjPrev && !adjNext && !adjPrev2 && !adjBeforeTone) continue

                val deleted = src.removeRange(i, i + 1)
                if (deleted.length < 2) continue
                if (deleted in PROTECTED_ENGLISH_WORDS || deleted in PROTECTED_CHAT_ABBREVIATIONS) continue

                val spatialBonus: Float? = if (alignedWithTouches && touchProfile != null) {
                    var bestRatio: Float? = null
                    fun considerNeighbor(nb: Char?) {
                        if (nb == null) return
                        val r = touchProfile.substitutionRatio(i, chKey, nb) ?: return
                        if (bestRatio == null || r < bestRatio!!) bestRatio = r
                    }
                    if (adjPrev) considerNeighbor(prevKey)
                    if (adjNext) considerNeighbor(nextKey)
                    if (adjPrev2 || adjBeforeTone) considerNeighbor(prev2Key)
                    bestRatio?.let { (1.0f - it) * TIER3_SPATIAL_WEIGHT }
                } else null

                if (isUnicodeSource && isValidVietnameseSyllable(deleted)) {
                    recordSpatialCandidate(candidateBonuses, deleted, spatialBonus)
                    continue
                }

                val telex = if (isUnicodeSource) unicodeToTelex(deleted) else deleted
                val composed = composeCandidate(telex, settings, allowImplicitDiphthong = false) ?: continue
                if (composed.codePointCount(0, composed.length) < 2) continue

                // Guard pure ASCII words from rare/false deletions (e.g. ngyoiwf -> ngời instead of người)
                if (!isUnicodeSource) {
                    if (composed == deleted) continue
                    if (!VietCommonSyllables.isCommon(composed)) continue
                    // Guard English silent-e words like "case", "more", "care", "safe"
                    if (i == len - 1 && chKey == 'e' && prevKey != null && prevKey in "sfrx" && !hasBaseDiacritic(composed)) {
                        continue
                    }
                    if (!hasBaseDiacritic(composed) && !isClearlyNonEnglishSlip(prevKey, chKey, nextKey) && chKey != 'p') {
                        continue
                    }
                }
                recordSpatialCandidate(candidateBonuses, composed, spatialBonus)
            }
        }

        val hasVn = hasVietnameseUnicodeChar(lowerSurface)
        tryDeletesOn(lowerSurface, isUnicodeSource = hasVn, alignedWithTouches = !hasVn && lowerSurface == lowerRaw)
        if (lowerRaw != lowerSurface && lowerRaw.all { it.code < 128 }) {
            tryDeletesOn(lowerRaw, isUnicodeSource = false, alignedWithTouches = true)
        }
        if (lowerAscii != lowerSurface && lowerAscii != lowerRaw && lowerAscii.all { it.code < 128 }) {
            tryDeletesOn(lowerAscii, isUnicodeSource = false, alignedWithTouches = false)
        }

        return pickBestSpatialCandidate(candidateBonuses)
    }

    /**
     * General trailing stray-key recovery for broken words that ALREADY carry Vietnamese Unicode
     * diacritics (e.g. `vậyh -> vậy`, `nàyh -> này`, `đấyh -> đấy`, `mớih -> mới`, `đượch -> được`):
     * when dropping the single trailing ASCII consonant yields a UNIQUE common valid Vietnamese
     * syllable among all 1-character deletions of [lowerSurface], return that syllable.
     *
     * Explicitly defers `-g` endings where inserting `n` forms a common `-ng` syllable
     * (`khôg -> không`, `cũg -> cũng`, `nhữg -> những`) to [fixMissingKey].
     */
    private fun fixTrailingStrayCharOnMarkedSyllable(lowerSurface: String): String? {
        if (lowerSurface.length !in 3..10) return null
        val last = lowerSurface.last()
        if (last !in 'a'..'z' || isVowelChar(last)) return null
        val trimmed = lowerSurface.dropLast(1)
        if (trimmed.length < 2) return null
        if (!isValidVietnameseSyllable(trimmed) || !VietCommonSyllables.isCommon(trimmed)) return null

        // Preserve missing-'n' before '-g' words (khôg -> không, cũg -> cũng, nhữg -> những).
        if (last == 'g') {
            val withNg = trimmed + "ng"
            if (isValidVietnameseSyllable(withNg) && VietCommonSyllables.isCommon(withNg)) {
                return null
            }
        }

        // Enforce uniqueness: no other 1-character deletion may produce a different valid common syllable.
        for (i in 0 until lowerSurface.length - 1) {
            if (i == 0 && !isVowelChar(lowerSurface[0]) && isVowelChar(lowerSurface[1])) continue
            val alt = lowerSurface.removeRange(i, i + 1)
            if (alt != trimmed && alt.length >= 2 && isValidVietnameseSyllable(alt) && VietCommonSyllables.isCommon(alt)) {
                return null
            }
        }
        return trimmed
    }

    /**
     * Returns `true` when [word] is an invalid single-token Vietnamese diacritic typo
     * (e.g. `vậyh`) that should be pruned from suggestion strip / user history pollution.
     * Respects [ignoredWords], valid Vietnamese syllables, multi-word phrases, numbers, and ASCII words.
     */
    @JvmStatic
    @JvmOverloads
    fun isInvalidVietnameseTypoToken(
        word: String,
        ignoredWords: Set<String> = VietTelexSettings.ignoredWords,
    ): Boolean {
        if (word.length !in 2..16) return false
        if (!word.all { it.isLetter() }) return false
        if (!hasVietnameseUnicodeChar(word)) return false
        val lower = word.lowercase(VI_LOCALE)
        if (lower in ignoredWords || lower in PROTECTED_CHAT_ABBREVIATIONS) return false
        if (isAllCapsWord(word) || hasMixedInternalCaps(word)) return false
        return !isValidVietnameseSyllable(word)
    }

    /**
     * Tier 4 (Cost 4):
     * - 4A: `u+e+<tone>` / `o+e+<tone>` -> `w` (`tuej` -> `tự`, `suej` -> `sự`, `nuer` -> `nữ`,
     *   protecting `quẻ, quế, huế, tuệ, thuê, khỏe`).
     * - 4B: Substitute 1 character with a QWERTY neighbor (+ doubled circumflex vowel variant
     *   when needed, e.g. `khpng` -> `không`, `ngyoiwf` -> `người`).
     * Strictly accepts ONLY common Vietnamese syllables ([VietCommonSyllables.isCommon]) of length >= 2.
     */
    private fun fixTier4(
        surface: String,
        lowerSurface: String,
        raw: String,
        lowerRaw: String,
        asciiTelex: String,
        settings: VietTelexSettings.Values?,
        touchProfile: TouchProfile? = null,
    ): String? {
        // Single QWERTY-neighbor substitution (strictly gated by VietCommonSyllables & length >= 2)
        val candidateBonuses = LinkedHashMap<String, Float?>()
        val sources = buildList {
            if (lowerRaw.all { it.code < 128 }) add(lowerRaw)
            val la = asciiTelex.lowercase(VI_LOCALE)
            if (la.all { it.code < 128 } && la !in this) add(la)
        }

        for (src in sources) {
            if (src.length < 3) continue
            val alignedWithTouches = touchProfile != null && src == lowerRaw
            for (i in src.indices) {
                val ch = src[i]
                val neighbors = AdjacentKeyFixer.neighbors[ch] ?: continue
                for (nb in neighbors) {
                    // Never substitute a consonant with a tone key when the word already carries a tone (e.g. cugx -> cufx -> cũ)
                    if (ch !in TELEX_TONE_KEYS && nb in TELEX_TONE_KEYS && src.any { it in TELEX_TONE_KEYS }) {
                        continue
                    }
                    // Never substitute an initial consonant with a vowel (e.g. kong -> oong -> ông)
                    if (i == 0 && !isVowelChar(ch) && isVowelChar(nb)) {
                        continue
                    }
                    val substituted = src.substring(0, i) + nb + src.substring(i + 1)
                    if (substituted in PROTECTED_ENGLISH_WORDS || substituted in PROTECTED_CHAT_ABBREVIATIONS) continue

                    val ratio = if (alignedWithTouches) touchProfile.substitutionRatio(i, ch, nb) else null
                    val spatialBonus = ratio?.let { (1.0f - it) * TIER4_SPATIAL_WEIGHT }

                    val direct = composeCandidate(substituted, settings, allowImplicitDiphthong = false)
                    if (direct != null
                        && direct.codePointCount(0, direct.length) >= 2
                        && VietCommonSyllables.isCommon(direct)
                        && (i > 0 || isVowelChar(ch) || VietCommonSyllables.frequency(direct) >= 200)
                    ) {
                        val isFarOpposite = ratio != null
                            && ratio > TIER4_FAR_NEIGHBOR_MAX_RATIO
                            && VietCommonSyllables.frequency(direct) < TIER4_FAR_NEIGHBOR_PROTECTED_FREQ
                        if (!isFarOpposite) {
                            recordSpatialCandidate(candidateBonuses, direct, spatialBonus)
                        }
                    } else if (i > 0 && (nb == 'a' || nb == 'e' || nb == 'o')) {
                        // Also try circumflex doubling (e.g. khpng -> p->oo -> khoong -> không)
                        val doubled = src.substring(0, i) + nb + nb + src.substring(i + 1)
                        val circ = composeCandidate(doubled, settings, allowImplicitDiphthong = false)
                        if (circ != null
                            && circ.codePointCount(0, circ.length) >= 2
                            && VietCommonSyllables.isCommon(circ)
                            && (i > 0 || isVowelChar(ch) || VietCommonSyllables.frequency(circ) >= 200)
                        ) {
                            val isFarOpposite = ratio != null
                                && ratio > TIER4_FAR_NEIGHBOR_MAX_RATIO
                                && VietCommonSyllables.frequency(circ) < TIER4_FAR_NEIGHBOR_PROTECTED_FREQ
                            if (!isFarOpposite) {
                                recordSpatialCandidate(candidateBonuses, circ, spatialBonus)
                            }
                        }
                    }
                }
            }
        }

        return pickBestSpatialCandidate(candidateBonuses)
    }

    private val MISSING_KEY_LETTERS = charArrayOf(
        'h', 'n', 'g', 'o', 'i', 'u', 'e', 'a', 'c', 't', 'm', 'p',
    )

    /**
     * Recovers broken Vietnamese `ưo` / `uơ` Unicode diphthongs where horn spread and/or tone
     * was missed (e.g. `ngưoi` -> `người`, `ngưoif` -> `người`, `đưoc` -> `được`,
     * `trưoc` -> `trước`, `nưoc` -> `nước`).
     */
    private fun fixBrokenUoDiphthong(
        lowerSurface: String,
        settings: VietTelexSettings.Values?,
    ): String? {
        if (lowerSurface.length < 4) return null
        if ("ưo" !in lowerSurface && "uơ" !in lowerSurface) return null
        val telex = unicodeToTelex(lowerSurface)
        val direct = composeStrict(telex, settings)
        val hasTone = extractTone(lowerSurface) != null
        if (direct != null && hasTone) return direct

        val tonedCandidates = ArrayList<String>(5)
        for (tone in TELEX_TONE_KEYS) {
            val composed = composeStrict(telex + tone, settings) ?: continue
            if (VietCommonSyllables.isCommon(composed)) {
                tonedCandidates.add(composed)
            }
        }
        val bestToned = pickBestCandidate(tonedCandidates)
        if (direct == null) {
            if (bestToned != null) {
                val bestFreq = VietCommonSyllables.frequency(bestToned)
                val secondFreq = tonedCandidates
                    .asSequence()
                    .filter { it != bestToned }
                    .maxOfOrNull { VietCommonSyllables.frequency(it) } ?: 0
                if (bestFreq >= 190 && bestFreq - secondFreq >= 20) {
                    return bestToned
                }
            }
            return null
        }
        if (bestToned != null) {
            val bestFreq = VietCommonSyllables.frequency(bestToned)
            val directFreq = VietCommonSyllables.frequency(direct)
            if (bestFreq >= 200 && bestFreq - directFreq >= 30) {
                return bestToned
            }
        }
        return if (VietCommonSyllables.isCommon(direct)) direct else null
    }

    /**
     * Recovers common single missing-key slips while strictly protecting chat abbreviations (`ko`, `đc`, `stk`),
     * unaccented Vietnamese, and English words:
     * - Missing `h` after initial `k` before non-{i,e,ê,y} vowel with a Vietnamese base diacritic
     *   (`koong` -> `không`, `kông` -> `không`, `koongs` -> `khống`, `koon` -> `khôn`).
     * - Missing single structural letter in broken tokens of length >= 4 that already carry
     *   Vietnamese Unicode diacritics (`khôg` -> `không`, `ngươf` -> `người`, `nhữg` -> `những`,
     *   `cũg` -> `cũng`) or unmistakable non-English Telex signals (`khoog` -> `không`, `dduwcj` -> `được`).
     */
    private fun fixMissingKey(
        lowerSurface: String,
        lowerRaw: String,
        asciiTelex: String,
        hasVnDiacritic: Boolean,
        settings: VietTelexSettings.Values?,
        touchProfile: TouchProfile? = null,
    ): String? {
        val sources = buildList {
            if (lowerRaw.all { it.code < 128 }) add(lowerRaw)
            val la = asciiTelex.lowercase(VI_LOCALE)
            if (la.all { it.code < 128 } && la !in this) add(la)
        }

        fun insertionDriftBonus(src: String, insertIdx: Int, ins: Char, alignedWithTouches: Boolean): Float? {
            if (!alignedWithTouches || touchProfile == null) return null
            var bestDrift: Float? = null
            if (insertIdx > 0) {
                val prevDrift = touchProfile.driftTowardKey(insertIdx - 1, src[insertIdx - 1], ins)
                if (prevDrift != null && (bestDrift == null || prevDrift > bestDrift)) bestDrift = prevDrift
            }
            if (insertIdx < src.length) {
                val nextDrift = touchProfile.driftTowardKey(insertIdx, src[insertIdx], ins)
                if (nextDrift != null && (bestDrift == null || nextDrift > bestDrift)) bestDrift = nextDrift
            }
            return bestDrift?.let { it * MISSING_KEY_DRIFT_WEIGHT }
        }

        val candidates = LinkedHashMap<String, Float?>()

        // Rule M1: Initial 'k' + non-{i,e,y} vowel -> missing 'h' in 'kh' onset (koong -> không, kông -> không)
        for (src in sources) {
            if (src.length >= 4 && src[0] == 'k' && src[1] in "aou") {
                val withH = "kh" + src.substring(1)
                val composed = composeStrict(withH, settings)
                if (composed != null
                    && hasBaseDiacritic(composed)
                    && VietCommonSyllables.frequency(composed) >= 160
                ) {
                    val bonus = insertionDriftBonus(src, 1, 'h', src == lowerRaw)
                    recordSpatialCandidate(candidates, composed, bonus)
                }
            }
        }
        pickBestSpatialCandidate(candidates)?.let { return it }

        // Rule M2: Missing 1 structural (non-tone) letter in strongly-Vietnamese broken words
        if (hasVnDiacritic) {
            if (lowerSurface.length >= 4 || (lowerSurface.length == 3 && lowerSurface.endsWith('g'))) {
                val minFreq = if (lowerSurface.length == 3) 200 else 180
                for (i in 1..lowerSurface.length) {
                    for (ins in MISSING_KEY_LETTERS) {
                        if (lowerSurface.length == 3 && (i != 2 || ins != 'n')) continue
                        val inserted = lowerSurface.substring(0, i) + ins + lowerSurface.substring(i)
                        val composed = if (isValidVietnameseSyllable(inserted)) {
                            inserted
                        } else {
                            composeStrict(unicodeToTelex(inserted), settings)
                        }
                        if (composed != null
                            && hasVietnameseUnicodeChar(composed)
                            && VietCommonSyllables.frequency(composed) >= minFreq
                        ) {
                            recordSpatialCandidate(candidates, composed, null)
                        }
                    }
                }
                // Also enrich candidates with neighbor-touch drift when raw ASCII keystrokes are available
                if (touchProfile != null && lowerRaw.all { it.code < 128 } && lowerRaw.length >= 4 && candidates.size >= 2) {
                    for (i in 1 until lowerRaw.length) {
                        for (ins in MISSING_KEY_LETTERS) {
                            val inserted = lowerRaw.substring(0, i) + ins + lowerRaw.substring(i)
                            val composed = composeStrict(inserted, settings) ?: continue
                            if (candidates.containsKey(composed)) {
                                recordSpatialCandidate(candidates, composed, insertionDriftBonus(lowerRaw, i, ins, true))
                            }
                        }
                    }
                }
                // Unicode stop-coda word missing tone (e.g. đươc -> được, trươc -> trước, nươc -> nước)
                if (candidates.isEmpty() && extractTone(lowerSurface) == null) {
                    val toneless = stripTonesLower(lowerSurface)
                    if (VN_STOP_CODA_ENDINGS.any { toneless.endsWith(it) }) {
                        val telex = unicodeToTelex(lowerSurface)
                        val stopTones = ArrayList<String>(2)
                        for (tone in VN_ALLOWED_STOP_TONES) {
                            val composed = composeStrict(telex + tone, settings) ?: continue
                            if (VietCommonSyllables.isCommon(composed)) stopTones.add(composed)
                        }
                        val best = pickBestCandidate(stopTones)
                        if (best != null) {
                            val bestFreq = VietCommonSyllables.frequency(best)
                            val secondFreq = stopTones
                                .asSequence()
                                .filter { it != best }
                                .maxOfOrNull { VietCommonSyllables.frequency(it) } ?: 0
                            if (bestFreq >= 190 && bestFreq - secondFreq >= 20) {
                                return best
                            }
                        }
                    }
                }
            }
            return pickBestSpatialCandidate(candidates)
        }

        // Pure ASCII: require strong non-English Telex signal and avoid English endings (-n/-t/-k/-e/etc.)
        for (src in sources) {
            if (src.length < 4) continue
            val hasStrongTelexMarker = src.startsWith("dd")
                || 'w' in src
                || 'j' in src
                || (("oo" in src || "aa" in src || "ee" in src) && src.last() in "gch")
            if (!hasStrongTelexMarker) continue

            val alignedWithTouches = src == lowerRaw
            for (i in 1 until src.length) {
                for (ins in MISSING_KEY_LETTERS) {
                    val inserted = src.substring(0, i) + ins + src.substring(i)
                    if (inserted in PROTECTED_ENGLISH_WORDS || inserted in PROTECTED_CHAT_ABBREVIATIONS) continue
                    val composed = composeStrict(inserted, settings) ?: continue
                    if (hasBaseDiacritic(composed) && VietCommonSyllables.frequency(composed) >= 195) {
                        val bonus = insertionDriftBonus(src, i, ins, alignedWithTouches)
                        recordSpatialCandidate(candidates, composed, bonus)
                    }
                }
            }
        }

        return pickBestSpatialCandidate(candidates)
    }

    /**
     * Tier 5 (Cost 5):
     * Split a glued 2-word Vietnamese token when Space was missed (`đilàm` -> `đi làm`,
     * `khoongbieets` -> `không biết`, `làmviệc` -> `làm việc`) or slipped onto a bottom-row
     * key `v/b/n/m` (`hoomvnay` -> `hôm nay`, `khoongnbieets` -> `không biết`, `ănvcơm` -> `ăn cơm`,
     * `tôibđang` -> `tôi đang`).
     *
     * Prefers zero-deletion missing-Space splits (Phase 5A) over bottom-row key replacement
     * (Phase 5B), and enforces strict common-syllable + strong-Vietnamese-signal gating to prevent
     * false splits on English/brand/tech words.
     */
    private data class Tier5Candidate(
        val left: String,
        val right: String,
        val strongSignals: Int,
        val minFreq: Int,
        val sumFreq: Int,
        val spatialBonus: Int = 0,
    )

    private fun fixTier5(
        lowerSurface: String,
        lowerRaw: String,
        hasVnDiacritic: Boolean,
        settings: VietTelexSettings.Values?,
        touchProfile: TouchProfile? = null,
    ): String? {
        val sources = buildList {
            if (lowerSurface.length in 4..20) add(lowerSurface)
            if (lowerRaw != lowerSurface && lowerRaw.length in 4..20 && lowerRaw.all { it.code < 128 }) {
                add(lowerRaw)
            }
        }
        if (sources.isEmpty()) return null

        // Phase 5A: Missing Space (insert 1 space, preserving every typed character).
        val insertCandidates = ArrayList<Tier5Candidate>(4)
        for (src in sources) {
            val srcHasVn = hasVnDiacritic && hasVietnameseUnicodeChar(src)
            for (splitIdx in 2..(src.length - 2)) {
                val rawLeft = src.substring(0, splitIdx)
                val rawRight = src.substring(splitIdx)
                evaluateTier5Pair(src, srcHasVn, rawLeft, rawRight, settings)?.let {
                    insertCandidates.add(it)
                }
            }
        }
        pickBestTier5Candidate(insertCandidates)?.let { return "${it.left} ${it.right}" }

        // Phase 5B: Bottom-row key (v, b, n, m) slipped instead of Space.
        val slipCandidates = ArrayList<Tier5Candidate>(4)
        for (src in sources) {
            if (src.length < 5) continue
            val srcHasVn = hasVnDiacritic && hasVietnameseUnicodeChar(src)
            val alignedWithTouches = touchProfile != null && src == lowerRaw
            for (mid in 2..(src.length - 3)) {
                val midChar = src[mid]
                if (midChar !in SPACE_SLIP_BOTTOM_KEYS) continue
                val rawLeft = src.substring(0, mid)
                val rawRight = src.substring(mid + 1)
                evaluateTier5Pair(src, srcHasVn, rawLeft, rawRight, settings)?.let { cand ->
                    val bonus = if (alignedWithTouches) {
                        val drift = touchProfile.spaceProximityDrift(mid, midChar)
                        if (drift != null) (drift * TIER5_SPACE_DRIFT_WEIGHT).toInt() else 0
                    } else 0
                    slipCandidates.add(if (bonus != 0) cand.copy(spatialBonus = bonus) else cand)
                }
            }
        }
        pickBestTier5Candidate(slipCandidates)?.let { return "${it.left} ${it.right}" }

        return null
    }

    private fun evaluateTier5Pair(
        fullSrc: String,
        srcHasVnUnicode: Boolean,
        rawLeft: String,
        rawRight: String,
        settings: VietTelexSettings.Values?,
    ): Tier5Candidate? {
        val left = resolveTier5Half(rawLeft, settings) ?: return null
        val right = resolveTier5Half(rawRight, settings) ?: return null

        if (left.codePointCount(0, left.length) < 2 || right.codePointCount(0, right.length) < 2) {
            return null
        }
        if (!VietCommonSyllables.isCommon(left) || !VietCommonSyllables.isCommon(right)) {
            return null
        }

        val leftStrong = hasStrongTier5VnSignal(rawLeft, left)
        val rightStrong = hasStrongTier5VnSignal(rawRight, right)
        val strongSignals = (if (leftStrong) 1 else 0) + (if (rightStrong) 1 else 0)

        if (!srcHasVnUnicode) {
            // Pure ASCII input: require at least one unmistakable Vietnamese Telex signal so
            // everyday English words (e.g. "bacon", "lemon", "banner", "number", "vietnam") never split.
            if (strongSignals == 0) return null

            val eitherHasBaseDiacritic = hasBaseDiacritic(left) || hasBaseDiacritic(right)
            val eitherHasNonEnglishTone = hasNonEnglishTelexTone(rawLeft, left) || hasNonEnglishTelexTone(rawRight, right)
            if (TIER5_ENGLISH_ENDINGS.any { fullSrc.endsWith(it) } && !eitherHasBaseDiacritic && !eitherHasNonEnglishTone) {
                return null
            }
            // Guard English -er/-or/-ar/-as tail turning into weak 1-tone syllable unless the other half has a strong VN base diacritic.
            if (isWeakEnglishEndingHalf(rawRight, right) && !hasBaseDiacritic(left)) {
                return null
            }
        }

        val freqL = VietCommonSyllables.frequency(left)
        val freqR = VietCommonSyllables.frequency(right)
        return Tier5Candidate(
            left = left,
            right = right,
            strongSignals = strongSignals,
            minFreq = minOf(freqL, freqR),
            sumFreq = freqL + freqR,
        )
    }

    private fun resolveTier5Half(rawPart: String, settings: VietTelexSettings.Values?): String? {
        if (rawPart.length !in 2..14) return null
        if (hasVietnameseUnicodeChar(rawPart)) {
            if (isValidVietnameseSyllable(rawPart)) return rawPart
            return composeStrict(unicodeToTelex(rawPart), settings)
        }
        // Pure ASCII half: compose via Telex FIRST so loanword-rime collisions like "khoong"
        // (valid under SyllableValidator due to "xoong"/"boong") properly compose to "không".
        return composeStrict(rawPart, settings)
            ?: if (isValidVietnameseSyllable(rawPart)) rawPart else null
    }

    private fun hasStrongTier5VnSignal(rawPart: String, composedPart: String): Boolean {
        if (hasVietnameseUnicodeChar(rawPart)) return true
        if (hasBaseDiacritic(composedPart)) return true
        return hasNonEnglishTelexTone(rawPart, composedPart)
    }

    private fun hasNonEnglishTelexTone(rawPart: String, composedPart: String): Boolean {
        val tone = extractTone(composedPart) ?: return false
        if (tone == 'j') return true
        if (isWeakEnglishEndingHalf(rawPart, composedPart)) return false
        if (tone == 'f' || tone == 'x') return true
        if (tone == 'r') {
            // Non-English Telex 'r' after consonant coda or vowel cluster (e.g. camr -> cảm, hoir -> hỏi, cuar -> của)
            val rIdx = rawPart.lastIndexOf('r')
            if (rIdx >= 2) {
                val prev = rawPart[rIdx - 1]
                if (prev !in "aeiou") return true // consonant coda + r (e.g. camr, banr, nhar? no, n/m/g/h/y)
                if (rawPart[rIdx - 2] in "aeiou") return true // vowel cluster + r (e.g. cuar, hoir, baor)
            }
        }
        return false
    }

    private fun isWeakEnglishEndingHalf(rawPart: String, composedPart: String): Boolean {
        if (hasVietnameseUnicodeChar(rawPart) || hasBaseDiacritic(composedPart)) return false
        val tone = extractTone(composedPart) ?: return false
        if (rawPart.length < 3 || rawPart.last() != tone) return false
        val penult = rawPart[rawPart.length - 2]
        // Single vowel + s/r/f/x at end looks like English -er/-or/-ar/-as/-es/-os/-ex/-ox
        return penult in "aeiou" && (rawPart.length < 4 || rawPart[rawPart.length - 3] !in "aeiou")
    }

    private fun pickBestTier5Candidate(candidates: List<Tier5Candidate>): Tier5Candidate? {
        if (candidates.isEmpty()) return null
        return candidates.maxWithOrNull(
            compareBy<Tier5Candidate>(
                { it.strongSignals },
                { it.minFreq + it.spatialBonus },
                { it.sumFreq + it.spatialBonus },
                { it.minFreq },
                { it.sumFreq },
            )
        )
    }

    // =========================================================================
    // Personal Typo-Pair Learning Validation
    // =========================================================================

    /**
     * Checks whether a committed word that was NOT auto-fixed is eligible to be tracked as a
     * `rawWrong` candidate for Personal Typo-Pair Learning.
     */
    @JvmStatic
    @JvmOverloads
    fun isCandidateRawWrongForLearning(
        committedWord: String,
        rawKeystrokes: String? = null,
        ignoredWords: Set<String> = VietTelexSettings.ignoredWords,
    ): Boolean {
        if (committedWord.length !in 2..14) return false
        if (!committedWord.all { it.isLetter() }) return false
        val lower = committedWord.lowercase(VI_LOCALE)
        val lowerRaw = rawKeystrokes?.lowercase(VI_LOCALE)
        if (lower in ignoredWords || (lowerRaw != null && lowerRaw in ignoredWords)) return false
        if (isValidVietnameseSyllable(committedWord)) return false
        if (isAllCapsWord(committedWord) || hasMixedInternalCaps(committedWord)) return false
        if (lower in PROTECTED_CHAT_ABBREVIATIONS || (lowerRaw != null && lowerRaw in PROTECTED_CHAT_ABBREVIATIONS)) {
            return false
        }
        val hasVn = hasVietnameseUnicodeChar(committedWord)
        if (!hasVn && (isProtectedEnglish(lower) || (lowerRaw != null && isProtectedEnglish(lowerRaw)))) {
            return false
        }
        return true
    }

    /**
     * Validates that (`rawWrong` -> `correctedWord`) is a genuine typo correction rather than the
     * user simply changing their mind to write an unrelated word.
     */
    @JvmStatic
    @JvmOverloads
    fun isValidPersonalTypoPair(
        rawWrong: String,
        correctedWord: String,
        ignoredWords: Set<String> = VietTelexSettings.ignoredWords,
    ): Boolean {
        if (rawWrong.length !in 2..14 || correctedWord.length !in 2..14) return false
        if (!rawWrong.all { it.isLetter() } || !correctedWord.all { it.isLetter() }) return false
        val rawLower = rawWrong.lowercase(VI_LOCALE)
        val corrLower = correctedWord.lowercase(VI_LOCALE)
        if (rawLower == corrLower) return false
        if (!isCandidateRawWrongForLearning(rawWrong, ignoredWords = ignoredWords)) return false
        if (!isValidVietnameseSyllable(correctedWord)) return false
        val rawTelex = if (rawLower.all { it.code < 128 }) rawLower else unicodeToTelex(rawLower)
        val corrTelex = unicodeToTelex(corrLower)
        if (kotlin.math.abs(rawLower.length - corrLower.length) > 2
            && kotlin.math.abs(rawTelex.length - corrTelex.length) > 2
        ) return false

        val surfaceDist = damerauLevenshtein(rawLower, corrLower)
        val rawLoose = if (rawLower.all { it.code < 128 }) composeLoose(rawLower) else rawLower
        val looseSurfaceDist = if (rawLoose != rawLower) damerauLevenshtein(rawLoose, corrLower) else surfaceDist
        val telexDist = damerauLevenshtein(rawTelex, corrTelex)
        val baseDist = damerauLevenshtein(
            stripAllVietnameseDiacritics(rawLoose),
            stripAllVietnameseDiacritics(corrLower),
        )

        val maxLen = maxOf(rawLower.length, corrLower.length)
        val primaryDist = minOf(surfaceDist, looseSurfaceDist, telexDist)
        if (primaryDist <= 2) {
            if (maxLen <= 3 && primaryDist > 1) return false
            return primaryDist < maxLen
        }
        // Also allow pure diacritic/tone omission (e.g. "duoc" -> "được", baseDist = 0, or "nguo" -> "người", baseDist = 1)
        return baseDist <= 1 && baseDist < maxLen
    }

    private fun composeLoose(rawAscii: String): String {
        val engine = VietTelexCombiner.createTrialEngine(null).apply {
            freeMarking = true
            simpleTelex = true
            liveSpellCheck = false
            eagerEnglishRestore = false
            contextualEnglish = false
            teencode = false
        }
        for (ch in rawAscii) engine.feed(ch)
        return engine.composed.lowercase(VI_LOCALE)
    }

    internal fun damerauLevenshtein(a: String, b: String): Int {
        val m = a.length
        val n = b.length
        if (m == 0) return n
        if (n == 0) return m
        val dp = Array(m + 1) { IntArray(n + 1) }
        for (i in 0..m) dp[i][0] = i
        for (j in 0..n) dp[0][j] = j
        for (i in 1..m) {
            for (j in 1..n) {
                val cost = if (a[i - 1] == b[j - 1]) 0 else 1
                var best = minOf(
                    dp[i - 1][j] + 1,
                    dp[i][j - 1] + 1,
                    dp[i - 1][j - 1] + cost,
                )
                if (i > 1 && j > 1 && a[i - 1] == b[j - 2] && a[i - 2] == b[j - 1]) {
                    best = minOf(best, dp[i - 2][j - 2] + 1)
                }
                dp[i][j] = best
            }
        }
        return dp[m][n]
    }

    private fun stripAllVietnameseDiacritics(lower: String): String {
        val sb = StringBuilder(lower.length)
        for (ch in lower) {
            val d = VN_CHAR_MAP[ch]
            sb.append(d?.base ?: ch)
        }
        return sb.toString()
    }

    /**
     * Handles `w` slipped to adjacent `e` right after `u` or `o` with a tone key:
     * - `<valid onset (not q)> + u + e + <rest with tone>` (`tuej` -> `tự`, `suej` -> `sự`,
     *   `nuer` -> `nữ`, `tues` -> `tứ`, `dues` -> `dứ`, `chues` -> `chứ`, `thuej` -> `thự`)
     * - `<valid onset (not q)> + (u)o + e + <rest>` (`toeis` -> `tới`, `moeis` -> `mới`, `dduoejc` -> `được`).
     */
    private fun fixGroupUeOe(lowerRaw: String, settings: VietTelexSettings.Values?): String? {
        if ('e' !in lowerRaw || lowerRaw.startsWith("q")) return null
        val onset = GROUP_B_ONSETS.firstOrNull { lowerRaw.startsWith(it) } ?: return null
        val afterOnset = lowerRaw.substring(onset.length)

        // B1: onset + "ue" + rest (not "uee", must contain a tone key s/f/r/x/j)
        if (afterOnset.startsWith("ue") && !afterOnset.startsWith("uee")) {
            val rest = afterOnset.substring(2)
            if (rest.isNotEmpty() && rest.any { it in TELEX_TONE_KEYS }) {
                val eIdx = onset.length + 1
                val candidateRaw = lowerRaw.substring(0, eIdx) + 'w' + lowerRaw.substring(eIdx + 1)
                val composed = composeStrict(candidateRaw, settings)
                if (composed != null && composed != candidateRaw) {
                    // If the direct tone isn't a real common word (e.g. "nuer" -> "nử" is not a word),
                    // check the closely confused hỏi/ngã pair (r <-> x -> "nữ").
                    if (!VietCommonSyllables.isCommon(composed) && rest == "r") {
                        val tildeRaw = lowerRaw.substring(0, eIdx) + "wx"
                        val tildeComposed = composeStrict(tildeRaw, settings)
                        if (tildeComposed != null && VietCommonSyllables.isCommon(tildeComposed)) {
                            return tildeComposed
                        }
                    }
                    if (VietCommonSyllables.isCommon(composed) || syllableFrequency(composed) > 0) {
                        return composed
                    }
                }
            }
        }

        // B2: onset + "oe" + rest or onset + "uoe" + rest (not double 'ee')
        val eOffsetInAfter = when {
            afterOnset.startsWith("uoe") && !afterOnset.startsWith("uoee") -> 2
            afterOnset.startsWith("oe") && !afterOnset.startsWith("oee") -> 1
            else -> -1
        }
        if (eOffsetInAfter > 0) {
            val rest = afterOnset.substring(eOffsetInAfter + 1)
            val hasToneOrCoda = rest.isNotEmpty() && (rest.any { it in TELEX_TONE_KEYS } || rest[0] in "icmnptu")
            if (hasToneOrCoda) {
                val eIdx = onset.length + eOffsetInAfter
                val candidateRaw = lowerRaw.substring(0, eIdx) + 'w' + lowerRaw.substring(eIdx + 1)
                val composed = composeStrict(candidateRaw, settings)
                if (composed != null && composed != candidateRaw && VietCommonSyllables.isCommon(composed)) {
                    return composed
                }
            }
        }

        return null
    }

    /**
     * Composes [rawKeys] with [TelexEngine]; if direct composition fails and [allowImplicitDiphthong]
     * is true, also attempts Vietnamese mandatory diphthong completion (`ie` + coda -> `iê` + coda,
     * `uo` + coda -> `uô` / `ươ` + coda) gated by [VietCommonSyllables.isCommon] so transpositions
     * like `tinegs` -> `tiengs` -> `tiếng` and `mouns` -> `muons` -> `muốn` recover cleanly.
     */
    private fun composeCandidate(
        rawKeys: String,
        settings: VietTelexSettings.Values?,
        allowImplicitDiphthong: Boolean,
    ): String? {
        composeStrict(rawKeys, settings)?.let { return it }
        if (!allowImplicitDiphthong) return null

        val lower = rawKeys.lowercase(VI_LOCALE)
        val diphthongCandidates = ArrayList<String>(2)

        // ie + coda (without ee) -> iee (e.g. tiengs -> tieengs -> tiếng, biets -> bieets -> biết)
        val ieIdx = lower.indexOf("ie")
        if (ieIdx >= 0 && !lower.contains("iee") && ieIdx + 2 < lower.length && lower[ieIdx + 2] !in "aeiouy") {
            val withCirc = lower.substring(0, ieIdx + 2) + 'e' + lower.substring(ieIdx + 2)
            composeStrict(withCirc, settings)?.let { composed ->
                if (VietCommonSyllables.isCommon(composed)) diphthongCandidates.add(composed)
            }
        }

        // uo + coda (without oo/w) -> uoo (uô) or uow (ươ) (e.g. muons -> muoons -> muốn)
        val uoIdx = lower.indexOf("uo")
        if (uoIdx >= 0 && !lower.contains("uoo") && !lower.contains("w") && uoIdx + 2 < lower.length && lower[uoIdx + 2] !in "aeouy") {
            val withCirc = lower.substring(0, uoIdx + 2) + 'o' + lower.substring(uoIdx + 2)
            composeStrict(withCirc, settings)?.let { composed ->
                if (VietCommonSyllables.isCommon(composed)) diphthongCandidates.add(composed)
            }
            val withHorn = lower.substring(0, uoIdx + 2) + 'w' + lower.substring(uoIdx + 2)
            composeStrict(withHorn, settings)?.let { composed ->
                if (VietCommonSyllables.isCommon(composed)) diphthongCandidates.add(composed)
            }
        }

        return pickBestCandidate(diphthongCandidates)
    }

    private fun composeStrict(rawKeys: String, settings: VietTelexSettings.Values?): String? {
        if (rawKeys.length < 2 || rawKeys.length > 14) return null
        if (!rawKeys.all { it in 'a'..'z' || it in 'A'..'Z' }) return null
        val engine = VietTelexCombiner.createTrialEngine(settings).apply {
            freeMarking = true
            simpleTelex = settings?.simpleTelex ?: true
            liveSpellCheck = settings?.liveSpellCheck ?: true
            eagerEnglishRestore = true
            contextualEnglish = false
            teencode = false
        }
        for (ch in rawKeys) {
            engine.feed(ch)
        }
        val committed = engine.commitText(true).lowercase(VI_LOCALE)
        if (committed.codePointCount(0, committed.length) < 2) return null
        if (!isValidVietnameseSyllable(committed)) return null
        return committed
    }

    /**
     * Converts a (possibly partially-composed) Unicode Vietnamese word back into Telex ASCII
     * keystrokes, collapsing `ưo`/`uơ`/`ươ` into a single `uow` horn sequence so [TelexEngine]
     * cleanly produces `ươ` without double-`w` cancellation.
     */
    internal fun unicodeToTelex(word: String): String {
        val lower = word.lowercase(VI_LOCALE)
        val bases = StringBuilder(lower.length + 3)
        val mods = StringBuilder(4)
        var tone: Char? = null

        var i = 0
        while (i < lower.length) {
            val ch = lower[i]
            val d = VN_CHAR_MAP[ch]
            if (d == null) {
                bases.append(ch)
                i++
                continue
            }
            // Special case: đ -> dd at position
            if (d.base == 'd' && d.mod == 'd') {
                bases.append("dd")
                i++
                continue
            }
            // Special compound: ư+o, u+ơ, ư+ơ -> uo + single 'w'
            if (i + 1 < lower.length) {
                val dNext = VN_CHAR_MAP[lower[i + 1]]
                if (d.base == 'u' && dNext != null && dNext.base == 'o' && (d.mod == 'w' || dNext.mod == 'w')) {
                    bases.append("uo")
                    mods.append('w')
                    if (d.tone != null && tone == null) tone = d.tone
                    if (dNext.tone != null && tone == null) tone = dNext.tone
                    i += 2
                    continue
                }
            }
            bases.append(d.base)
            if (d.mod != null) mods.append(d.mod)
            if (d.tone != null && tone == null) tone = d.tone
            i++
        }

        if (mods.isNotEmpty()) bases.append(mods)
        if (tone != null) bases.append(tone)
        return bases.toString()
    }

    private fun recordSpatialCandidate(
        map: MutableMap<String, Float?>,
        candidate: String,
        spatialBonus: Float?,
    ) {
        if (!map.containsKey(candidate)) {
            map[candidate] = spatialBonus
            return
        }
        val existing = map[candidate]
        if (spatialBonus != null && (existing == null || spatialBonus > existing)) {
            map[candidate] = spatialBonus
        }
    }

    private fun pickBestSpatialCandidate(candidates: Map<String, Float?>): String? {
        if (candidates.isEmpty()) return null
        if (candidates.size == 1) return candidates.keys.first()
        val hasSpatialSignal = candidates.values.any { it != null }
        if (!hasSpatialSignal) return pickBestCandidate(candidates.keys)
        return candidates.entries.maxWithOrNull(
            compareBy<Map.Entry<String, Float?>>(
                { syllableFrequency(it.key).toFloat() + (it.value ?: 0f) },
                { VietCommonSyllables.frequency(it.key) },
                { syllableFrequency(it.key) },
                { if (hasBaseDiacritic(it.key)) 1 else 0 },
                { it.key.length },
            )
        )?.key
    }

    private fun pickBestCandidate(candidates: Collection<String>): String? {
        if (candidates.isEmpty()) return null
        if (candidates.size == 1) return candidates.first()
        return candidates.maxWithOrNull(
            compareBy<String>(
                { VietCommonSyllables.frequency(it) },
                { syllableFrequency(it) },
                { if (hasBaseDiacritic(it)) 1 else 0 },
                { it.length },
            )
        )
    }

    private fun syllableFrequency(wordLower: String): Int {
        val commonFreq = VietCommonSyllables.frequency(wordLower)
        if (commonFreq > 0) return commonFreq
        return runCatching { VNSuggest.frequency(wordLower) ?: 0 }.getOrDefault(0)
    }

    private fun isProtectedEnglish(lower: String): Boolean {
        if (lower in PROTECTED_ENGLISH_WORDS) return true
        if (TelexEngine.isKnownEnglishWord(lower)) return true
        // Standard Vietnamese syllables never start with f, j, w, z
        if (lower[0] in "fjwz") return true
        if ("ck" in lower) return true
        for (cluster in ENGLISH_CONSONANT_CLUSTERS) {
            if (lower.startsWith(cluster)) return true
        }
        if (lower.length >= 4 && (lower.endsWith("th") || lower.endsWith("gh") || lower.endsWith("sh"))) {
            val hasStrongTelexMarker = lower.startsWith("dd") || 'w' in lower || 'j' in lower
                || "aa" in lower || "ee" in lower || "oo" in lower
            if (!hasStrongTelexMarker) return true
        }
        if (lower.length >= 5) {
            for (suffix in ENGLISH_SUFFIXES) {
                if (lower.endsWith(suffix)) return true
            }
        }
        return false
    }

    private fun isAllCapsWord(word: String): Boolean {
        var letterCount = 0
        for (ch in word) {
            if (!ch.isLetter()) continue
            letterCount++
            if (ch.isLowerCase()) return false
        }
        return letterCount >= 2
    }

    private fun hasMixedInternalCaps(word: String): Boolean {
        if (word.length <= 1) return false
        var hasUpperAfterFirst = false
        var hasLower = false
        for (i in word.indices) {
            val ch = word[i]
            if (!ch.isLetter()) continue
            if (ch.isLowerCase()) hasLower = true
            if (i > 0 && ch.isUpperCase()) hasUpperAfterFirst = true
        }
        return hasUpperAfterFirst && hasLower
    }

    private fun isQwertyAdjacent(a: Char, b: Char): Boolean {
        if (a == b) return false
        return AdjacentKeyFixer.neighbors[b]?.contains(a) == true
    }

    private fun baseAsciiChar(ch: Char): Char? {
        if (ch in 'a'..'z') return ch
        val d = VN_CHAR_MAP[ch] ?: return null
        return d.base
    }

    private fun isVowelChar(ch: Char): Boolean {
        val base = baseAsciiChar(ch) ?: return false
        return base in "aeiouy"
    }

    private fun hasVietnameseUnicodeChar(word: String): Boolean =
        word.any { it.code >= 128 && VN_CHAR_MAP.containsKey(it.lowercaseChar()) }

    private fun hasBaseDiacritic(word: String): Boolean =
        word.any { ch -> VN_CHAR_MAP[ch.lowercaseChar()]?.mod != null }

    private fun stripTonesLower(lower: String): String {
        val sb = StringBuilder(lower.length)
        for (ch in lower) {
            val d = VN_CHAR_MAP[ch]
            if (d == null || d.tone == null) {
                sb.append(ch)
            } else {
                sb.append(
                    when {
                        d.base == 'a' && d.mod == 'w' -> 'ă'
                        d.base == 'a' && d.mod == 'a' -> 'â'
                        d.base == 'e' && d.mod == 'e' -> 'ê'
                        d.base == 'o' && d.mod == 'o' -> 'ô'
                        d.base == 'o' && d.mod == 'w' -> 'ơ'
                        d.base == 'u' && d.mod == 'w' -> 'ư'
                        else -> d.base
                    }
                )
            }
        }
        return sb.toString()
    }

    private fun extractTone(lower: String): Char? {
        for (ch in lower) {
            val t = VN_CHAR_MAP[ch]?.tone
            if (t != null) return t
        }
        return null
    }

    private fun isIncompleteOpenDiphthongToneless(toneless: String): Boolean =
        toneless.endsWith("iê") || toneless.endsWith("uô") || toneless.endsWith("ươ")
            || toneless.endsWith("yê") || toneless.endsWith("oă") || toneless.endsWith("uâ")
            || toneless.endsWith("uơ")

    private fun isClearlyNonEnglishSlip(prev: Char?, ch: Char, next: Char?): Boolean {
        if (prev == 'j' || ch == 'j' || next == 'j') return true
        if (prev == 'w' || ch == 'w' || next == 'w') return true
        if (ch == 'h' && ((prev != null && prev in "fjx") || (next != null && next in "fjx"))) return true
        if (next == null && ch == 'h' && prev == 'r') return true
        if (prev == 'f' && ch in "gdcvt") return true
        if (prev == 's' && ch in "dxz") return true
        if (prev == 'x' && ch in "czds") return true
        if (prev == 'r' && ch in "fg") return true
        if (next != null && ch in "dgfvcz" && next in TELEX_TONE_KEYS) return true
        return false
    }

    private fun applyOriginalCase(candidateLower: String, original: String): String {
        if (candidateLower.isEmpty() || original.isEmpty()) return candidateLower
        return if (original[0].isUpperCase()) {
            candidateLower.replaceFirstChar { it.titlecase(VI_LOCALE) }
        } else {
            candidateLower
        }
    }

    // =========================================================================
    // Offline Sentence Proofreader (Hybrid Fallback for ✨ AI Proofread button)
    // =========================================================================

    private val PROTECTED_SPAN_REGEX = Regex(
        """https?://\S+|www\.\S+|[A-Za-z0-9._%+-]+@[A-Za-z0-9.-]+\.[A-Za-z]{2,}|\d+(?:[.,:/-]\d+)*(?:[kKmMbB%]|tr)?"""
    )

    private val MULTISPACE_REGEX = Regex("""[ \t]{2,}""")
    private val SPACE_BEFORE_PUNCT_REGEX = Regex("""[ \t]+([,\.\?!;:])(?=\s|$|["'”’\)\]}]|[\r\n])""")

    /**
     * Offline sentence-level proofreader powered by the 5-tier [VietTelexSlipFixer]:
     * - Preserves URLs, emails, numbers/decimals/thousands (`5.992`, `150k`), math expressions,
     *   emojis, brackets, punctuation, and newlines.
     * - Fixes broken Vietnamese Telex words while respecting all protected lists, [ignoredWords],
     *   and learned [personalTypoPairs].
     * - Normalizes repeated spaces and removes stray spaces before `, . ? ! ; :`.
     * - Auto-capitalizes start of paragraph and first letter after `. ! ?` + space.
     */
    @JvmStatic
    @JvmOverloads
    fun proofreadSentenceOffline(
        text: String,
        settings: VietTelexSettings.Values? = VietTelexSettings.current,
        ignoredWords: Set<String> = VietTelexSettings.ignoredWords,
        personalTypoPairs: Map<String, String> = VietTelexSettings.personalTypoPairs,
    ): String {
        if (text.isBlank()) return text

        // Locate protected spans (URLs, emails, numbers/math tokens) so they are never modified.
        val protectedRanges = PROTECTED_SPAN_REGEX.findAll(text).map { it.range }.toList()
        fun isProtectedIndex(idx: Int): Boolean = protectedRanges.any { idx in it }

        // Pass 1: Fix broken alphabetic words and high-confidence Bigram context errors outside protected spans.
        val fixedBuf = StringBuilder(text.length + 8)
        var i = 0
        var atSentenceStart = true
        var prevWord: String? = null
        var prevWordBufStart = -1
        var prevWordBufEnd = -1
        var prevWordAtSentenceStart = true
        var onlySpacesSincePrev = false

        while (i < text.length) {
            val span = protectedRanges.firstOrNull { it.first == i }
            if (span != null) {
                val rawSpan = text.substring(span.first, span.last + 1)
                fixedBuf.append(rawSpan)
                i = span.last + 1
                atSentenceStart = false
                prevWord = null
                onlySpacesSincePrev = false
                continue
            }

            val ch = text[i]
            if (ch.isLetter() && !isProtectedIndex(i)) {
                val start = i
                while (i < text.length && text[i].isLetter() && !isProtectedIndex(i)) {
                    i++
                }
                val token = text.substring(start, i)
                // Skip tokens glued directly to digits/path/email punctuation (e.g. v1.3.0, foo_bar)
                val gluedLeft = start > 0 && (text[start - 1].isDigit() || text[start - 1] in "_@/.")
                val gluedRight = i < text.length && (text[i].isDigit() || text[i] in "_@/")
                val ctxPrev = if (onlySpacesSincePrev) prevWord else null
                val replacement = if (!gluedLeft && !gluedRight) {
                    fix(
                        rawKeystrokes = token,
                        committedWord = token,
                        isSentenceStart = atSentenceStart,
                        settings = settings,
                        ignoredWords = ignoredWords,
                        personalTypoPairs = personalTypoPairs,
                        prevWord = ctxPrev,
                    ) ?: token
                } else {
                    token
                }

                // Retroactive Bigram fix on immediately preceding word (e.g. "sữa chữa" -> "sửa chữa", "từ động" -> "tự động").
                if (!gluedLeft && !gluedRight && ctxPrev != null && replacement == token
                    && prevWordBufStart >= 0 && prevWordBufEnd <= fixedBuf.length
                ) {
                    val retroPrev = fixRetroactiveBigram(
                        prevWord = ctxPrev,
                        currWord = replacement,
                        prevIsSentenceStart = prevWordAtSentenceStart,
                        ignoredWords = ignoredWords,
                    )
                    if (retroPrev != null && retroPrev != ctxPrev) {
                        fixedBuf.replace(prevWordBufStart, prevWordBufEnd, retroPrev)
                    }
                }

                val wordStartInBuf = fixedBuf.length
                fixedBuf.append(replacement)
                val lastSpaceInRep = replacement.lastIndexOf(' ')
                if (!gluedLeft && !gluedRight) {
                    if (lastSpaceInRep >= 0) {
                        prevWord = replacement.substring(lastSpaceInRep + 1)
                        prevWordBufStart = wordStartInBuf + lastSpaceInRep + 1
                        prevWordBufEnd = fixedBuf.length
                        prevWordAtSentenceStart = false
                    } else {
                        prevWord = replacement
                        prevWordBufStart = wordStartInBuf
                        prevWordBufEnd = fixedBuf.length
                        prevWordAtSentenceStart = atSentenceStart
                    }
                    onlySpacesSincePrev = true
                } else {
                    prevWord = null
                    onlySpacesSincePrev = false
                }
                atSentenceStart = false
            } else {
                fixedBuf.append(ch)
                if (ch == ' ' || ch == '\t') {
                    // Preserve prevWord across horizontal spaces
                } else {
                    prevWord = null
                    onlySpacesSincePrev = false
                }
                if (ch == '\n' || ch == '\r' || ch == '.' || ch == '!' || ch == '?' || ch == '…') {
                    atSentenceStart = true
                } else if (!ch.isWhitespace() && ch !in "\"'“‘([{") {
                    atSentenceStart = false
                }
                i++
            }
        }

        // Pass 2: Normalize spacing (keep newlines intact, never damage emoticons like ":)" or URLs).
        val lines = fixedBuf.toString().split('\n')
        val cleanedLines = lines.map { line ->
            if (line.isEmpty()) return@map line
            val protectedLineRanges = PROTECTED_SPAN_REGEX.findAll(line).map { it.range }.toList()
            val cleaned = buildString(line.length) {
                var pos = 0
                for (r in protectedLineRanges) {
                    if (r.first > pos) {
                        append(cleanSpacesInPlainChunk(line.substring(pos, r.first)))
                    }
                    append(line.substring(r.first, r.last + 1))
                    pos = r.last + 1
                }
                if (pos < line.length) {
                    append(cleanSpacesInPlainChunk(line.substring(pos)))
                }
            }
            // Also collapse accidental double space created at chunk boundary
            val collapsed = MULTISPACE_REGEX.replace(cleaned, " ")
            // Remove stray space immediately before punctuation when followed by whitespace/EOL
            val punctFixed = SPACE_BEFORE_PUNCT_REGEX.replace(collapsed) { m -> m.groupValues[1] }
            capitalizeSentencesInLine(punctFixed)
        }

        return cleanedLines.joinToString("\n")
    }

    private fun cleanSpacesInPlainChunk(chunk: String): String {
        val noMulti = MULTISPACE_REGEX.replace(chunk, " ")
        return SPACE_BEFORE_PUNCT_REGEX.replace(noMulti) { m -> m.groupValues[1] }
    }

    private fun capitalizeSentencesInLine(line: String): String {
        if (line.isEmpty()) return line
        val protectedRanges = PROTECTED_SPAN_REGEX.findAll(line).map { it.range }.toList()
        val chars = line.toCharArray()
        var expectCap = true
        var sawTerminalPunct = false

        var idx = 0
        while (idx < chars.size) {
            val span = protectedRanges.firstOrNull { it.first == idx }
            if (span != null) {
                expectCap = false
                sawTerminalPunct = false
                idx = span.last + 1
                continue
            }

            val ch = chars[idx]
            when {
                ch == '.' || ch == '!' || ch == '?' -> {
                    sawTerminalPunct = true
                }
                ch == ' ' || ch == '\t' -> {
                    if (sawTerminalPunct) {
                        expectCap = true
                        sawTerminalPunct = false
                    }
                }
                ch in "\"'“‘([{" -> {
                    // Preserve expectCap across opening quotes/brackets
                }
                ch.isLetter() -> {
                    if (expectCap && ch.isLowerCase()) {
                        // Capitalize unless it's a protected URL/email or camelCase word
                        val end = findWordEnd(line, idx)
                        val word = line.substring(idx, end)
                        if (!hasMixedInternalCaps(word)) {
                            val title = ch.toString().replaceFirstChar { it.titlecase(VI_LOCALE) }
                            if (title.length == 1) {
                                chars[idx] = title[0]
                            }
                        }
                    }
                    expectCap = false
                    sawTerminalPunct = false
                }
                else -> {
                    expectCap = false
                    sawTerminalPunct = false
                }
            }
            idx++
        }
        return String(chars)
    }

    private fun findWordEnd(s: String, start: Int): Int {
        var i = start
        while (i < s.length && s[i].isLetter()) i++
        return i
    }
}
