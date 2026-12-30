// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.latin.utils

import java.math.BigDecimal
import java.util.Locale

/**
 * Offline, zero-dependency Vietnamese natural-language sales math normalizer.
 *
 * Extracts and normalizes commercial arithmetic expressions embedded in Vietnamese chat prose
 * across 7 common industries (sports/hourly services, retail/fashion, F&B/weights,
 * hospitality/rentals, construction/real-estate, currency/gold/P2P, and flexible fee/discount labels)
 * while rejecting unrelated numbers (dates, clock times, phone numbers, room/order IDs, and broken
 * expressions with dangling operators).
 */
internal object SalesMathNormalizer {

    data class ExtractedExpression(
        val startIndex: Int,
        val endIndex: Int,
        val normalizedExpression: String,
        val hasRealOperator: Boolean,
        val isSingleCurrencyShorthand: Boolean
    )

    private enum class TokenType {
        NUMBER,
        LPAREN,
        RPAREN,
        OP_ADD,
        OP_SUB,
        OP_MUL,
        OP_DIV,
        WORD,
        WORD_OP_ADD,
        WORD_OP_SUB,
        WORD_OP_MUL,
        WORD_OP_DIV,
        GLUED_NUM_WORD,
        HARD_SEP,
        NON_MATH
    }

    private data class Token(
        val type: TokenType,
        val start: Int,
        val end: Int,
        val raw: String,
        val normValue: String = raw,
        val isPercent: Boolean = false,
        val isCurrencyShorthand: Boolean = false,
        val shorthandMultiplier: BigDecimal? = null,
        val isDuration: Boolean = false,
        val isImplicitUnit: Boolean = false
    )

    private val VN_LOCALE = Locale.forLanguageTag("vi-VN")
    private val THOUSAND = BigDecimal("1000")
    private val MILLION = BigDecimal("1000000")
    private val BILLION = BigDecimal("1000000000")

    private const val MAX_PRE_OP_LABEL_WORDS = 3
    private const val MAX_POST_OP_LABEL_WORDS = 3
    private const val MAX_POST_CODE_VARIANT_WORDS = 2
    private const val MAX_TRAILING_UNIT_WORDS = 2
    private const val MAX_GLUED_UNIT_LETTERS = 10

    // Currency multipliers (do NOT include 'm' because 'm' = meter in construction/retail)
    private val CURRENCY_MULTIPLIERS: Map<String, BigDecimal> = mapOf(
        "k" to THOUSAND,
        "nghìn" to THOUSAND,
        "nghin" to THOUSAND,
        "ngàn" to THOUSAND,
        "ngan" to THOUSAND,
        "tr" to MILLION,
        "triệu" to MILLION,
        "trieu" to MILLION,
        "tỷ" to BILLION,
        "tỉ" to BILLION,
        "ty" to BILLION
    )

    // Hour unit words eligible for duration forms ("2 tiếng rưỡi", "2 tiếng 30", "1h30")
    private val HOUR_UNITS = setOf("tiếng", "tieng", "giờ", "gio", "h")
    private val MINUTE_UNITS = setOf("phút", "phut", "p")
    private val HALF_WORDS = setOf("rưỡi", "ruoi")

    // Clock / date cue words immediately preceding a time/date token
    private val CLOCK_CUE_WORDS = setOf(
        "lúc", "luc", "hẹn", "hen", "từ", "tu", "đến", "den", "tới", "toi",
        "vào", "vao", "khoảng", "khoang", "sáng", "sang", "trưa", "trua",
        "chiều", "chieu", "tối", "toi", "đêm", "khuya"
    )
    private val DATE_CUE_WORDS = setOf(
        "ngày", "ngay", "hôm", "hom", "nay", "qua", "mai", "mốt", "mot",
        "sáng", "sang", "trưa", "trua", "chiều", "chieu", "tối", "từ", "tu",
        "đến", "den", "thứ", "thu", "cn", "t2", "t3", "t4", "t5", "t6", "t7"
    )

    // Single-word clause intro boundaries (strictly avoiding unit words like "con", "bao", "chi")
    private val CLAUSE_INTRO_WORDS = setOf(
        "hết", "het", "tổng", "tong", "gồm", "gom", "là", "còn", "tính", "bill"
    )

    // Identifier prefixes where "<word> <plain integer>" denotes an ID/room/phone/order, not a quantity
    private val IDENTIFIER_PREFIX_WORDS = setOf(
        "phòng", "phong", "căn", "can", "đơn", "don", "mã", "ma", "số", "so",
        "sđt", "sdt", "đt", "dt", "hotline", "zalo", "câu", "cau", "bài", "bai",
        "tầng", "tang", "lầu", "lau", "nhà", "nha", "bàn", "ban", "sân", "san",
        "mục", "muc", "khu", "tòa", "toa", "block", "hd", "bill"
    )

    // Alphanumeric area/volume unit tokens allowed as unit words when space-separated (e.g. "55 m2")
    private val ALPHANUMERIC_UNIT_WORDS = setOf("m2", "m3", "cm2", "cm3", "mm2", "mm3", "km2")

    // Units that can be glued directly after a number without space (e.g. "10m", "2kg", "50000đ", "100usd")
    private val GLUED_UNIT_SUFFIXES = setOf(
        "m2", "m²", "m3", "m³", "cm2", "cm²", "cm3", "cm³", "mm2", "mm²", "km2", "km²",
        "m", "mét", "met", "cm", "mm", "dm", "km", "ha",
        "kg", "ký", "kí", "ky", "ki", "g", "gr", "gram", "mg", "lạng", "lang", "tấn", "tan", "tạ", "ta", "yến", "yen",
        "l", "lít", "lit", "ml", "cc",
        "h", "p", "phút", "phut", "giờ", "gio",
        "đ", "đồng", "dong", "vnd", "vnđ", "usd", "usdt", "usdc", "tệ", "te", "ndt", "cny", "rmb",
        "eur", "jpy", "krw", "won", "aud", "sgd", "gbp", "hkd", "twd", "baht"
    )

    // Compound measurement units that support Vietnamese "<int><unit><frac>" (e.g. "2kg5" -> 2.5, "1m5" -> 1.5)
    private val COMPOUND_MEASUREMENT_UNITS = setOf(
        "kg", "ký", "kí", "ky", "ki", "cân", "can", "lít", "lit",
        "lạng", "lang", "tấn", "tan", "tạ", "ta", "yến", "yen",
        "chỉ", "chi", "km", "cm", "mm", "m"
    )

    // Comprehensive 7-industry Vietnamese sales dictionary (200+ terms, accented + common non-accented)
    val KNOWN_SALES_UNITS_AND_LABELS: Set<String> = setOf(
        // 1. Sports / Hourly services / Teaching
        "tiếng", "tieng", "giờ", "gio", "h", "ca", "buổi", "buoi", "tiết", "tiet",
        "slot", "lượt", "luot", "set", "trận", "tran", "sân", "san", "bàn", "ban",
        "phút", "phut", "p", "vợt", "vot", "cầu", "cau", "cước", "cuoc", "quấn", "quan",
        "nước", "nuoc", "căng", "cang", "đan", "dan", "thuê", "thue", "hlv", "lớp", "lop",
        "khóa", "khoa", "bóng", "bong", "banh", "lần", "lan", "đèn", "den", "khung",

        // 2. Retail / Fashion / Groceries
        "cái", "cai", "chiếc", "chiec", "bộ", "bo", "đôi", "doi", "cặp", "cap",
        "hộp", "hop", "gói", "goi", "bịch", "bich", "túi", "tui", "bao", "thùng", "thung",
        "lốc", "loc", "vỉ", "vi", "hũ", "hu", "lọ", "lo", "chai", "lon", "ống", "ong",
        "cuộn", "cuon", "cây", "cay", "tệp", "tep", "xấp", "xap", "ram", "quyển", "quyen",
        "cuốn", "cuon", "tờ", "to", "miếng", "mieng", "viên", "vien", "thanh", "món", "mon",
        "sp", "combo", "đơn", "don", "kiện", "kien", "áo", "ao", "quần", "giày", "giay",
        "dép", "dep", "mũ", "mu", "nón", "non", "váy", "vay", "đầm", "dam", "tất", "tat",
        "vớ", "vo", "kính", "kinh", "ví", "khăn", "khan", "son", "kem", "sữa", "sua",
        "bỉm", "bim", "tã", "ta", "giấy", "bút", "but", "vở", "sách", "sach", "sạc", "sac",
        "cáp", "cap", "ốp", "op", "pin", "mẫu", "mau", "size", "sz",

        // 3. F&B / Food / Weights & Measures
        "ly", "cốc", "coc", "tách", "tach", "suất", "suat", "phần", "phan", "đĩa", "dia",
        "dĩa", "bát", "bat", "tô", "chén", "chen", "nồi", "noi", "mẹt", "met", "mâm", "mam",
        "kg", "ký", "ky", "kí", "ki", "cân", "can", "lạng", "lang", "g", "gr", "gram", "mg",
        "tấn", "tan", "tạ", "ta", "yến", "yen", "lít", "lit", "l", "ml", "cc",
        "con", "quả", "qua", "trái", "trai", "bó", "mớ", "mo", "khay", "nải", "nai",
        "chùm", "chum", "củ", "cu", "nhánh", "nhanh", "lát", "lat", "ổ", "o",
        "trà", "tra", "cafe", "cf", "bia", "rượu", "ruou", "tôm", "tom", "cua", "cá",
        "thịt", "thit", "gà", "ga", "vịt", "vit", "bò", "heo", "lợn", "mực", "muc",
        "ốc", "oc", "rau", "cơm", "com", "phở", "pho", "bún", "bun", "mì", "mi",
        "bánh", "banh", "chè", "che", "đá", "da", "topping",

        // 4. Hospitality / Homestay / Car rental / Travel
        "đêm", "dem", "ngày", "ngay", "tuần", "tuan", "tháng", "thang", "năm", "nam",
        "phòng", "phong", "căn", "can", "villa", "bungalow", "lều", "leu", "giường", "giuong",
        "người", "nguoi", "khách", "khach", "bé", "be", "vé", "ve", "ghế", "ghe",
        "chỗ", "cho", "chuyến", "chuyen", "chiều", "chieu", "km", "xe", "tour",
        "phụ", "phu", "thu", "xăng", "xang", "bếp", "bep", "bbq", "dọn", "don",

        // 5. Construction / Interior / Real Estate
        "m", "mét", "met", "m2", "m²", "m3", "m³", "cm", "mm", "dm", "cm2", "cm²", "km2", "km²",
        "tấm", "tam", "khối", "khoi", "công", "cong", "thợ", "tho", "sào", "sao",
        "ha", "hecta", "lô", "ô", "nền", "nen", "mảnh", "manh", "thửa", "thua",
        "gạch", "gach", "cát", "cat", "sắt", "sat", "thép", "thep", "tôn", "ton",
        "gỗ", "go", "sơn", "son", "cửa", "cua", "tủ", "tu", "kệ", "ke", "rèm", "rem",
        "quạt", "quat", "dây", "day", "lắp", "lap", "đặt", "dat",

        // 6. Currency / Forex / Gold / P2P
        "đ", "đồng", "dong", "vnd", "vnđ", "usd", "tệ", "te", "ndt", "cny", "rmb",
        "u", "usdt", "usdc", "chỉ", "chi", "lượng", "luong", "phân", "vàng", "vang",
        "bạc", "bac", "nhẫn", "nhan", "sjc", "eur", "euro", "jpy", "yên", "won", "krw",
        "aud", "sgd", "gbp", "baht", "hkd", "twd", "cad", "phí", "phi",

        // 7. Common fee / tax / charge labels
        "ship", "vat", "thuế", "thue", "cọc", "coc", "tip", "service", "voucher",
        "sale", "nợ", "no", "cũ", "tồn", "ton", "dư", "du", "bù", "bu"
    )

    // Subset allowed as trailing words immediately after the final operand right before '='
    private val TRAILING_UNIT_OR_CURRENCY_WORDS: Set<String> = KNOWN_SALES_UNITS_AND_LABELS

    // Regex patterns used for structured non-math detection & compound numbers
    private val FORMATTED_PHONE_REGEX = Regex("""^(?:\+?84|0)\d{2,3}[.\-]\d{3}[.\-]\d{3,4}(?![\d])""")
    private val PLAIN_PHONE_REGEX = Regex("""^(?:\+84\d{8,10}|0\d{8,10})(?![\d.,])""")
    private val FULL_DATE_DMY_REGEX = Regex("""^\d{1,2}[/\-]\d{1,2}[/\-]\d{2,4}(?![\d])""")
    private val FULL_DATE_YMD_REGEX = Regex("""^\d{4}[/\-]\d{1,2}[/\-]\d{1,2}(?![\d])""")
    private val SHORT_DATE_REGEX = Regex("""^(\d{1,2})/(\d{1,2})(?![\d/])""")
    private val CLOCK_COLON_REGEX = Regex("""^([01]?\d|2[0-3]):([0-5]\d)(?![\d:])""")
    private val HOUR_MIN_REGEX = Regex("""^(\d{1,2})[hHgG]([0-5]\d)(?:phút|phut|[pP]|')?(?![\p{L}\d])""")
    private val COMPOUND_CURRENCY_REGEX = Regex(
        """^(\d+)(triệu|trieu|tr|tỷ|tỉ|ty|k)(\d+)(?![\p{L}\d])""",
        RegexOption.IGNORE_CASE
    )
    private val AREA_VOLUME_REGEX = Regex(
        """^(\d+(?:[.,]\d+)*)(?:km|cm|mm|m)[23²³](?![\p{L}\d])""",
        RegexOption.IGNORE_CASE
    )
    private val COMPOUND_MEASURE_REGEX = Regex(
        """^(\d+)(kg|ký|kí|ky|ki|cân|can|lít|lit|lạng|lang|tấn|tan|tạ|ta|yến|yen|chỉ|chi|km|cm|mm|m)(\d+)(?![\p{L}\d])""",
        RegexOption.IGNORE_CASE
    )
    private val RAW_NUMBER_CORE_REGEX = Regex("""^\d+(?:[.,]\d+)*""")
    private val VN_THOUSAND_DOT_REGEX = Regex("""^[1-9]\d{0,2}(?:\.\d{3})+$""")
    private val EN_THOUSAND_COMMA_MULTI_REGEX = Regex("""^[1-9]\d{0,2}(?:,\d{3}){2,}$""")
    private val EN_THOUSAND_COMMA_SINGLE_REGEX = Regex("""^[1-9]\d{0,2},\d{3}$""")
    private val VN_MIXED_FORMAT_REGEX = Regex("""^[1-9]\d{0,2}(?:\.\d{3})+,\d+$""")
    private val EN_MIXED_FORMAT_REGEX = Regex("""^[1-9]\d{0,2}(?:,\d{3})+\.\d+$""")

    /**
     * Extracts and normalizes the trailing Vietnamese sales/math expression from [snippet]
     * (which is already trimmed on the right and isolated to the current line after any previous '=').
     */
    fun extract(snippet: String): ExtractedExpression? {
        if (snippet.isBlank()) return null
        val rawTokens = tokenize(snippet)
        if (rawTokens.isEmpty()) return null
        val folded = foldTokens(rawTokens, snippet)
        if (folded.isEmpty()) return null
        return extractTrailingExpression(folded, snippet)
    }

    private fun tokenize(input: String): List<Token> {
        val tokens = ArrayList<Token>(24)
        val len = input.length
        var i = 0

        while (i < len) {
            val ch = input[i]
            if (ch.isWhitespace()) {
                i++
                continue
            }

            // Hard clause separators
            if (ch == '\n' || ch == '\r' || ch == ';' || ch == '?' || ch == '!') {
                tokens.add(Token(TokenType.HARD_SEP, i, i + 1, ch.toString()))
                i++
                continue
            }

            // Comma outside digits is a prose separator (e.g. "Phòng 2411, 2 đêm")
            if (ch == ',') {
                tokens.add(Token(TokenType.HARD_SEP, i, i + 1, ","))
                i++
                continue
            }

            // Colon: distinguish prose intro ("Tổng:150k*4", "Câu 1: 5+5") vs division ("10:2", "10 : 2", "2tr:4")
            if (ch == ':') {
                val prevIsWhitespace = i == 0 || input[i - 1].isWhitespace()
                val nextIsWhitespace = i + 1 >= len || input[i + 1].isWhitespace()
                val prevToken = tokens.lastOrNull()
                val isProseColon = when {
                    prevToken == null -> true
                    prevToken.type == TokenType.WORD || prevToken.type == TokenType.NON_MATH || prevToken.type == TokenType.HARD_SEP -> true
                    !prevIsWhitespace && nextIsWhitespace -> true // e.g. "Câu 1: 5+5"
                    else -> false
                }
                tokens.add(Token(if (isProseColon) TokenType.HARD_SEP else TokenType.OP_DIV, i, i + 1, ":"))
                i++
                continue
            }

            // Parentheses
            if (ch == '(') {
                tokens.add(Token(TokenType.LPAREN, i, i + 1, "("))
                i++
                continue
            }
            if (ch == ')') {
                tokens.add(Token(TokenType.RPAREN, i, i + 1, ")"))
                i++
                continue
            }

            // Symbolic operators
            if (ch == '+') {
                // Check +84 phone number
                val sub = input.substring(i)
                val phoneMatch = PLAIN_PHONE_REGEX.find(sub) ?: FORMATTED_PHONE_REGEX.find(sub)
                if (phoneMatch != null) {
                    val end = i + phoneMatch.value.length
                    tokens.add(Token(TokenType.NON_MATH, i, end, phoneMatch.value))
                    i = end
                    continue
                }
                tokens.add(Token(TokenType.OP_ADD, i, i + 1, "+"))
                i++
                continue
            }
            if (ch == '-' || ch == '–' || ch == '—') {
                tokens.add(Token(TokenType.OP_SUB, i, i + 1, "-"))
                i++
                continue
            }
            if (ch == '*' || ch == '×' || ch == '@') {
                tokens.add(Token(TokenType.OP_MUL, i, i + 1, "*"))
                i++
                continue
            }
            if (ch == '/' || ch == '÷') {
                tokens.add(Token(TokenType.OP_DIV, i, i + 1, ch.toString()))
                i++
                continue
            }

            // Hashtag order/reference IDs like "#102", "#DH05"
            if (ch == '#') {
                var end = i + 1
                while (end < len && (input[end].isLetterOrDigit() || input[end] == '_' || input[end] == '-')) {
                    end++
                }
                tokens.add(Token(TokenType.NON_MATH, i, end, input.substring(i, end)))
                i = end
                continue
            }

            // Leading '$' currency symbol before a digit (e.g. "$100 x 25k")
            if (ch == '$') {
                if (i + 1 < len && input[i + 1].isDigit()) {
                    // Advance past '$' and parse number, recording start at '$'
                    val numStart = i
                    i++
                    val parsed = consumeNumericToken(input, i, tokens, overrideStart = numStart)
                    if (parsed != null) {
                        tokens.add(parsed)
                        i = parsed.end
                        continue
                    }
                    // Fallback if somehow not parsed
                    tokens.add(Token(TokenType.HARD_SEP, numStart, numStart + 1, "$"))
                    continue
                }
                // Trailing '$' after a number (e.g. "100$ x 25k") -> treat as currency word
                tokens.add(Token(TokenType.WORD, i, i + 1, "$"))
                i++
                continue
            }

            // Numeric-leading tokens
            if (ch.isDigit()) {
                val parsed = consumeNumericToken(input, i, tokens, overrideStart = i)
                if (parsed != null) {
                    tokens.add(parsed)
                    i = parsed.end
                    continue
                }
            }

            // Letter-leading tokens (words, 'x' operator, or alphanumeric IDs like "test50k", "a1")
            if (ch.isLetter()) {
                // Handle glued 'x'/'X' right after a number/rparen (e.g. "10x20", "150kx4", "55m2x12tr", "3x 120k")
                val prev = tokens.lastOrNull()
                if ((ch == 'x' || ch == 'X') &&
                    prev != null &&
                    (prev.type == TokenType.NUMBER || prev.type == TokenType.RPAREN)
                ) {
                    val nextChar = if (i + 1 < len) input[i + 1] else null
                    if (nextChar == null || nextChar.isWhitespace() || nextChar.isDigit() || nextChar == '(' || nextChar == '$' || nextChar == '+' || nextChar == '-') {
                        tokens.add(Token(TokenType.OP_MUL, i, i + 1, ch.toString()))
                        i++
                        continue
                    }
                }

                var end = i + 1
                var hasDigit = false
                while (end < len && (input[end].isLetterOrDigit() || input[end] == '_' || input[end] == '²' || input[end] == '³')) {
                    if (input[end].isDigit()) hasDigit = true
                    end++
                }
                val raw = input.substring(i, end)
                val lower = raw.lowercase(VN_LOCALE)

                when {
                    lower == "x" -> tokens.add(Token(TokenType.OP_MUL, i, end, raw))
                    hasDigit -> {
                        if (lower in ALPHANUMERIC_UNIT_WORDS) {
                            tokens.add(Token(TokenType.WORD, i, end, raw))
                        } else {
                            // Alphanumeric identifier like "test50k", "a1", "P2411", "DH102"
                            tokens.add(Token(TokenType.NON_MATH, i, end, raw))
                        }
                    }
                    else -> tokens.add(Token(TokenType.WORD, i, end, raw))
                }
                i = end
                continue
            }

            // Any other punctuation (quotes, brackets, standalone dots, etc.) acts as a separator
            tokens.add(Token(TokenType.HARD_SEP, i, i + 1, ch.toString()))
            i++
        }

        return tokens
    }

    private fun consumeNumericToken(
        input: String,
        startPos: Int,
        prevTokens: List<Token>,
        overrideStart: Int
    ): Token? {
        val sub = input.substring(startPos)
        val prevWordLower = prevTokens.lastOrNull()
            ?.takeIf { it.type == TokenType.WORD }
            ?.raw?.lowercase(VN_LOCALE)

        // 1. Phone numbers (0988365691, 0988.365.691, 0988-365-691)
        val phoneMatch = FORMATTED_PHONE_REGEX.find(sub) ?: PLAIN_PHONE_REGEX.find(sub)
        if (phoneMatch != null) {
            val end = startPos + phoneMatch.value.length
            return Token(TokenType.NON_MATH, overrideStart, end, input.substring(overrideStart, end))
        }

        // 2. Full dates (30/12/2026, 30-12-2026, 2026-12-30)
        val fullDate = FULL_DATE_DMY_REGEX.find(sub) ?: FULL_DATE_YMD_REGEX.find(sub)
        if (fullDate != null) {
            val end = startPos + fullDate.value.length
            return Token(TokenType.NON_MATH, overrideStart, end, input.substring(overrideStart, end))
        }

        // 3. Short dates when preceded by date cue words (e.g. "Hôm nay 30/12", "ngày 15/8")
        val shortDate = SHORT_DATE_REGEX.find(sub)
        if (shortDate != null && prevWordLower != null && prevWordLower in DATE_CUE_WORDS) {
            val d = shortDate.groupValues[1].toIntOrNull() ?: 0
            val m = shortDate.groupValues[2].toIntOrNull() ?: 0
            if (d in 1..31 && m in 1..12) {
                val end = startPos + shortDate.value.length
                return Token(TokenType.NON_MATH, overrideStart, end, input.substring(overrideStart, end))
            }
        }

        // 4. Clock time with colon when preceded by clock cue word (e.g. "lúc 19:30", "hẹn 8:00")
        val clockColon = CLOCK_COLON_REGEX.find(sub)
        if (clockColon != null && prevWordLower != null && prevWordLower in CLOCK_CUE_WORDS) {
            val end = startPos + clockColon.value.length
            return Token(TokenType.NON_MATH, overrideStart, end, input.substring(overrideStart, end))
        }

        // 5. Duration / Clock HhMM (e.g. "1h30", "2h15", "19h30", "1h45p")
        val hourMin = HOUR_MIN_REGEX.find(sub)
        if (hourMin != null) {
            val end = startPos + hourMin.value.length
            val raw = input.substring(overrideStart, end)
            if (prevWordLower != null && prevWordLower in CLOCK_CUE_WORDS) {
                return Token(TokenType.NON_MATH, overrideStart, end, raw)
            }
            val hours = hourMin.groupValues[1].toInt()
            val minutes = hourMin.groupValues[2].toInt()
            return Token(
                type = TokenType.NUMBER,
                start = overrideStart,
                end = end,
                raw = raw,
                normValue = "($hours+$minutes/60)",
                isDuration = true
            )
        }

        // 6. Compound currency shorthand ("1tr4", "2tr35", "150k5", "1tỷ2", "9tr2")
        val compCurr = COMPOUND_CURRENCY_REGEX.find(sub)
        if (compCurr != null) {
            val intPart = compCurr.groupValues[1]
            val multKey = compCurr.groupValues[2].lowercase(VN_LOCALE)
            val fracPart = compCurr.groupValues[3]
            val mult = CURRENCY_MULTIPLIERS[multKey]
            if (mult != null) {
                val end = startPos + compCurr.value.length
                val value = BigDecimal("$intPart.$fracPart").multiply(mult).stripTrailingZeros()
                return Token(
                    type = TokenType.NUMBER,
                    start = overrideStart,
                    end = end,
                    raw = input.substring(overrideStart, end),
                    normValue = value.toPlainString(),
                    isCurrencyShorthand = true,
                    shorthandMultiplier = mult
                )
            }
        }

        // 7. Area/Volume unit glued to number ("55m2", "12,5m2", "10m3", "55m²") — NEVER split 2/3!
        val areaVol = AREA_VOLUME_REGEX.find(sub)
        if (areaVol != null) {
            val numCore = areaVol.groupValues[1]
            val parsedNum = parseNumericCore(numCore, hasUnitOrMultiplier = true) ?: return null
            val end = startPos + areaVol.value.length
            return Token(
                type = TokenType.NUMBER,
                start = overrideStart,
                end = end,
                raw = input.substring(overrideStart, end),
                normValue = parsedNum.toPlainString(),
                isImplicitUnit = true
            )
        }

        // 8. Compound measurement shorthand ("2kg5" -> 2.5, "1m5" -> 1.5, "2cân5" -> 2.5)
        // Note: m2/m3 were already handled in step 7 above.
        val compMeasure = COMPOUND_MEASURE_REGEX.find(sub)
        if (compMeasure != null) {
            val intPart = compMeasure.groupValues[1]
            val unitKey = compMeasure.groupValues[2].lowercase(VN_LOCALE)
            val fracPart = compMeasure.groupValues[3]
            if (unitKey in COMPOUND_MEASUREMENT_UNITS) {
                val end = startPos + compMeasure.value.length
                val value = BigDecimal("$intPart.$fracPart").stripTrailingZeros()
                return Token(
                    type = TokenType.NUMBER,
                    start = overrideStart,
                    end = end,
                    raw = input.substring(overrideStart, end),
                    normValue = value.toPlainString(),
                    isImplicitUnit = true
                )
            }
        }

        // 9. Standard number core + optional glued '%', currency multiplier, or known unit suffix
        val coreMatch = RAW_NUMBER_CORE_REGEX.find(sub) ?: return null
        val numCore = coreMatch.value
        val afterCorePos = startPos + numCore.length

        // Check glued '%'
        if (afterCorePos < input.length && input[afterCorePos] == '%') {
            val parsedNum = parseNumericCore(numCore, hasUnitOrMultiplier = true) ?: return null
            val end = afterCorePos + 1
            return Token(
                type = TokenType.NUMBER,
                start = overrideStart,
                end = end,
                raw = input.substring(overrideStart, end),
                normValue = "${parsedNum.toPlainString()}%",
                isPercent = true
            )
        }

        // Check glued letters immediately after the number core
        if (afterCorePos < input.length && input[afterCorePos].isLetter()) {
            // Case A: glued 'x' or 'X' operator directly after digits (e.g. "10x20", "10x(5+5)")
            val nextCh = input[afterCorePos]
            val afterNext = if (afterCorePos + 1 < input.length) input[afterCorePos + 1] else null
            if ((nextCh == 'x' || nextCh == 'X') &&
                (afterNext == null || afterNext.isWhitespace() || afterNext.isDigit() || afterNext == '(' || afterNext == '$')
            ) {
                val parsedNum = parseNumericCore(numCore, hasUnitOrMultiplier = false) ?: return null
                return Token(
                    type = TokenType.NUMBER,
                    start = overrideStart,
                    end = afterCorePos,
                    raw = input.substring(overrideStart, afterCorePos),
                    normValue = parsedNum.toPlainString()
                )
            }

            // Read contiguous letter/superscript suffix
            var suffixEnd = afterCorePos
            while (suffixEnd < input.length && (input[suffixEnd].isLetter() || input[suffixEnd] == '²' || input[suffixEnd] == '³')) {
                suffixEnd++
            }
            val gluedSuffix = input.substring(afterCorePos, suffixEnd)
            val gluedLower = gluedSuffix.lowercase(VN_LOCALE)

            // Case B: currency multiplier followed by glued 'x' (e.g. "150kx4", "2trx3")
            val multiplierWithGluedX = extractMultiplierBeforeGluedX(gluedLower, input, suffixEnd)
            if (multiplierWithGluedX != null) {
                val (multLen, mult) = multiplierWithGluedX
                val parsedNum = parseNumericCore(numCore, hasUnitOrMultiplier = true) ?: return null
                val end = afterCorePos + multLen
                val scaled = parsedNum.multiply(mult).stripTrailingZeros()
                return Token(
                    type = TokenType.NUMBER,
                    start = overrideStart,
                    end = end,
                    raw = input.substring(overrideStart, end),
                    normValue = scaled.toPlainString(),
                    isCurrencyShorthand = true,
                    shorthandMultiplier = mult
                )
            }

            // Case C: pure glued currency multiplier ("120k", "1,4tr", "2.5TR", "1tỷ")
            val mult = CURRENCY_MULTIPLIERS[gluedLower]
            if (mult != null && (suffixEnd >= input.length || !input[suffixEnd].isDigit())) {
                val parsedNum = parseNumericCore(numCore, hasUnitOrMultiplier = true) ?: return null
                val scaled = parsedNum.multiply(mult).stripTrailingZeros()
                return Token(
                    type = TokenType.NUMBER,
                    start = overrideStart,
                    end = suffixEnd,
                    raw = input.substring(overrideStart, suffixEnd),
                    normValue = scaled.toPlainString(),
                    isCurrencyShorthand = true,
                    shorthandMultiplier = mult
                )
            }

            // Case D: known glued unit followed by 'x' + digit (e.g. "10mx16m", "2kgx50k")
            val unitWithGluedX = extractUnitBeforeGluedX(gluedLower, input, suffixEnd)
            if (unitWithGluedX != null) {
                val parsedNum = parseNumericCore(numCore, hasUnitOrMultiplier = true) ?: return null
                val end = afterCorePos + unitWithGluedX
                return Token(
                    type = TokenType.NUMBER,
                    start = overrideStart,
                    end = end,
                    raw = input.substring(overrideStart, end),
                    normValue = parsedNum.toPlainString(),
                    isImplicitUnit = true
                )
            }

            // Case E: pure glued unit ("10m", "2.5kg", "50000đ", "100usd", "2h")
            if (gluedLower in GLUED_UNIT_SUFFIXES && (suffixEnd >= input.length || !input[suffixEnd].isDigit())) {
                val parsedNum = parseNumericCore(numCore, hasUnitOrMultiplier = true) ?: return null
                return Token(
                    type = TokenType.NUMBER,
                    start = overrideStart,
                    end = suffixEnd,
                    raw = input.substring(overrideStart, suffixEnd),
                    normValue = parsedNum.toPlainString(),
                    isImplicitUnit = true
                )
            }

            // Case F: generic glued "<number><1..10 Vietnamese letters>" (e.g. "30gen", "2sợi", "5ly", "1000u", "66u", "100zz")
            // Resolved contextually in foldTokens / extractTrailingExpression:
            // - At operand position -> promoted to NUMBER (Quy tắc 2)
            // - After item words before multiplication -> skipped as product code (Quy tắc 1)
            if (gluedSuffix.length in 1..MAX_GLUED_UNIT_LETTERS &&
                gluedSuffix.all { it.isLetter() } &&
                (suffixEnd >= input.length || !input[suffixEnd].isDigit())
            ) {
                val parsedNum = parseNumericCore(numCore, hasUnitOrMultiplier = true)
                if (parsedNum != null) {
                    return Token(
                        type = TokenType.GLUED_NUM_WORD,
                        start = overrideStart,
                        end = suffixEnd,
                        raw = input.substring(overrideStart, suffixEnd),
                        normValue = parsedNum.toPlainString(),
                        isImplicitUnit = true
                    )
                }
            }

            // Unknown alphanumeric token glued to number (e.g. "66u2", "12px2") -> NON_MATH
            var fullEnd = suffixEnd
            while (fullEnd < input.length && input[fullEnd].isLetterOrDigit()) {
                fullEnd++
            }
            return Token(TokenType.NON_MATH, overrideStart, fullEnd, input.substring(overrideStart, fullEnd))
        }

        // Plain number with no glued suffix
        val parsedNum = parseNumericCore(numCore, hasUnitOrMultiplier = false) ?: return null
        return Token(
            type = TokenType.NUMBER,
            start = overrideStart,
            end = afterCorePos,
            raw = input.substring(overrideStart, afterCorePos),
            normValue = parsedNum.toPlainString()
        )
    }

    private fun extractMultiplierBeforeGluedX(
        gluedLower: String,
        input: String,
        suffixEnd: Int
    ): Pair<Int, BigDecimal>? {
        if (gluedLower.length < 2 || gluedLower.last() != 'x') return null
        val afterX = if (suffixEnd < input.length) input[suffixEnd] else null
        if (afterX != null && !afterX.isDigit() && !afterX.isWhitespace() && afterX != '(' && afterX != '$') {
            return null
        }
        val prefix = gluedLower.dropLast(1)
        val mult = CURRENCY_MULTIPLIERS[prefix] ?: return null
        return prefix.length to mult
    }

    private fun extractUnitBeforeGluedX(
        gluedLower: String,
        input: String,
        suffixEnd: Int
    ): Int? {
        if (gluedLower.length < 2 || gluedLower.last() != 'x') return null
        val afterX = if (suffixEnd < input.length) input[suffixEnd] else null
        if (afterX != null && !afterX.isDigit() && !afterX.isWhitespace() && afterX != '(' && afterX != '$') {
            return null
        }
        val prefix = gluedLower.dropLast(1)
        return if (prefix in GLUED_UNIT_SUFFIXES) prefix.length else null
    }

    /**
     * Parses Vietnamese and international number strings cleanly into [BigDecimal].
     *
     * Distinguishes:
     * - VN thousands: `120.000`, `25.850`, `5.992`, `1.250.000`
     * - VN mixed: `3.461,99`
     * - EN thousands: `1,200,000`, `25,850`
     * - EN mixed: `1,234.56`
     * - VN decimals: `1,4`, `9,2`, `12,5`, `0,5`, `1,250tr`
     * - EN decimals: `2.5`, `3.14`, `0.125`
     */
    internal fun parseNumericCore(raw: String, hasUnitOrMultiplier: Boolean): BigDecimal? {
        val cleaned = when {
            VN_MIXED_FORMAT_REGEX.matches(raw) -> raw.replace(".", "").replace(',', '.')
            EN_MIXED_FORMAT_REGEX.matches(raw) -> raw.replace(",", "")
            VN_THOUSAND_DOT_REGEX.matches(raw) -> raw.replace(".", "")
            EN_THOUSAND_COMMA_MULTI_REGEX.matches(raw) -> raw.replace(",", "")
            EN_THOUSAND_COMMA_SINGLE_REGEX.matches(raw) -> {
                if (hasUnitOrMultiplier) raw.replace(',', '.') else raw.replace(",", "")
            }
            raw.count { it == ',' } == 1 && !raw.contains('.') -> raw.replace(',', '.')
            raw.count { it == '.' } == 1 && !raw.contains(',') -> raw
            !raw.contains('.') && !raw.contains(',') -> raw
            else -> return null
        }
        return cleaned.toBigDecimalOrNull()?.stripTrailingZeros()
    }

    private fun foldTokens(rawTokens: List<Token>, input: String): List<Token> {
        val out = ArrayList<Token>(rawTokens.size)
        val n = rawTokens.size
        var i = 0

        while (i < n) {
            val tok = rawTokens[i]

            // 1. Multi-word clause intros: "thành tiền", "tổng cộng", "tổng tiền"
            if (tok.type == TokenType.WORD && i + 1 < n && rawTokens[i + 1].type == TokenType.WORD) {
                val w1 = tok.raw.lowercase(VN_LOCALE)
                val w2 = rawTokens[i + 1].raw.lowercase(VN_LOCALE)
                if ((w1 == "thành" && w2 == "tiền") ||
                    (w1 == "thanh" && w2 == "tien") ||
                    (w1 == "tổng" && (w2 == "cộng" || w2 == "tiền")) ||
                    (w1 == "tong" && (w2 == "cong" || w2 == "tien"))
                ) {
                    val next = rawTokens[i + 1]
                    out.add(Token(TokenType.HARD_SEP, tok.start, next.end, input.substring(tok.start, next.end)))
                    i += 2
                    continue
                }
                // Multi-word subtraction operators: "chiết khấu", "giảm giá", "đã cọc", "đặt cọc"
                if ((w1 == "chiết" && w2 == "khấu") ||
                    (w1 == "chiet" && w2 == "khau") ||
                    ((w1 == "giảm" || w1 == "giam") && (w2 == "giá" || w2 == "gia")) ||
                    ((w1 == "đã" || w1 == "da" || w1 == "đặt" || w1 == "dat") && (w2 == "cọc" || w2 == "coc"))
                ) {
                    val next = rawTokens[i + 1]
                    out.add(Token(TokenType.WORD_OP_SUB, tok.start, next.end, input.substring(tok.start, next.end)))
                    i += 2
                    continue
                }
                // Multi-word multiplication operator: "đơn giá"
                if ((w1 == "đơn" || w1 == "don") && (w2 == "giá" || w2 == "gia")) {
                    val next = rawTokens[i + 1]
                    out.add(Token(TokenType.WORD_OP_MUL, tok.start, next.end, input.substring(tok.start, next.end)))
                    i += 2
                    continue
                }
            }

            // 2. Identifier prefix + plain integer (e.g. "Phòng 2411", "Đơn 102", "SĐT 09...", "Câu 1")
            if (tok.type == TokenType.WORD && i + 1 < n) {
                val wLower = tok.raw.lowercase(VN_LOCALE)
                val next = rawTokens[i + 1]
                val prev = out.lastOrNull()
                val precededByMathOp = prev != null && (prev.type == TokenType.OP_ADD || prev.type == TokenType.OP_SUB || prev.type == TokenType.OP_MUL || prev.type == TokenType.OP_DIV)
                if (!precededByMathOp && wLower in IDENTIFIER_PREFIX_WORDS) {
                    val isPlainIdNum = next.type == TokenType.NUMBER &&
                        !next.isCurrencyShorthand &&
                        !next.isPercent &&
                        !next.isDuration &&
                        !next.isImplicitUnit &&
                        !next.raw.contains('.') &&
                        !next.raw.contains(',')
                    val nextAfter = if (i + 2 < n) rawTokens[i + 2] else null
                    val followedByMulOrDiv = nextAfter != null &&
                        (nextAfter.type == TokenType.OP_MUL || nextAfter.type == TokenType.OP_DIV)
                    if (isPlainIdNum && !followedByMulOrDiv) {
                        out.add(Token(TokenType.NON_MATH, tok.start, next.end, input.substring(tok.start, next.end)))
                        i += 2
                        continue
                    }
                    if (next.type == TokenType.NON_MATH) {
                        out.add(Token(TokenType.NON_MATH, tok.start, next.end, input.substring(tok.start, next.end)))
                        i += 2
                        continue
                    }
                }
            }

            // 3. Single-word clause intro boundary ("hết", "tổng", "gồm", "là", "còn", "tính", "bill")
            if (tok.type == TokenType.WORD) {
                val wLower = tok.raw.lowercase(VN_LOCALE)
                if (wLower in CLAUSE_INTRO_WORDS) {
                    out.add(tok.copy(type = TokenType.HARD_SEP))
                    i++
                    continue
                }
                // Classify single-word Vietnamese operators
                val nextIsNumberOrParen = i + 1 < n &&
                    (rawTokens[i + 1].type == TokenType.NUMBER || rawTokens[i + 1].type == TokenType.LPAREN)
                val mappedOp = when (wLower) {
                    "nhân", "giá" -> TokenType.WORD_OP_MUL
                    "nhan", "gia" -> if (nextIsNumberOrParen) TokenType.WORD_OP_MUL else null
                    "chia" -> TokenType.WORD_OP_DIV
                    "cộng", "cong", "thêm", "them" -> TokenType.WORD_OP_ADD
                    "trừ", "tru", "giảm", "giam", "bớt", "bot", "ck", "cọc", "coc" -> TokenType.WORD_OP_SUB
                    else -> null
                }
                if (mappedOp != null) {
                    out.add(tok.copy(type = mappedOp))
                    i++
                    continue
                }
            }

            // 3b. Contextual promotion of glued "<number><1..10 letters>" (e.g. "30gen", "2sợi", "5ly", "1000u")
            // Promote to NUMBER ONLY when at an operand position (start of clause, after operator/'('/HARD_SEP/NON_MATH,
            // or '<num>u' explicitly paired with 'usdt'). Keep as GLUED_NUM_WORD after item words (e.g. "2 cước 66u", "Cước 66u").
            val effectiveTok = if (tok.type == TokenType.GLUED_NUM_WORD &&
                isGluedNumWordAtOperandPosition(tok, out, rawTokens, i)
            ) {
                tok.copy(type = TokenType.NUMBER)
            } else {
                tok
            }

            // 4. Number-led multi-token patterns (durations, "rưỡi", space-separated multipliers, "/unit")
            if (effectiveTok.type == TokenType.NUMBER && !effectiveTok.isPercent) {
                var current = effectiveTok
                var consumed = 1

                // 4a. "2 tiếng 30 [phút]" / "2 giờ 15 [p]" / "2h 30"
                if (!current.isCurrencyShorthand && !current.isDuration && isPlainInteger(current.normValue)) {
                    val hInt = current.normValue.toIntOrNull()
                    if (hInt != null && hInt in 0..99 && i + consumed < n) {
                        val t1 = rawTokens[i + consumed]
                        val t1Lower = if (t1.type == TokenType.WORD) t1.raw.lowercase(VN_LOCALE) else null
                        if (t1Lower != null && t1Lower in HOUR_UNITS && i + consumed + 1 < n) {
                            val t2 = rawTokens[i + consumed + 1]
                            val mInt = if (t2.type == TokenType.NUMBER && !t2.isPercent && !t2.isCurrencyShorthand && !t2.isDuration && isPlainInteger(t2.normValue)) {
                                t2.normValue.toIntOrNull()
                            } else null
                            if (mInt != null && mInt in 1..59) {
                                // Check if preceded by a clock cue word -> clock time, NOT duration
                                val prevWord = out.lastOrNull()?.takeIf { it.type == TokenType.WORD }?.raw?.lowercase(VN_LOCALE)
                                var endIdx = t2.end
                                var extra = 2
                                // Optional trailing "phút"/"p"
                                if (i + consumed + 2 < n && rawTokens[i + consumed + 2].type == TokenType.WORD &&
                                    rawTokens[i + consumed + 2].raw.lowercase(VN_LOCALE) in MINUTE_UNITS
                                ) {
                                    endIdx = rawTokens[i + consumed + 2].end
                                    extra = 3
                                }
                                if (prevWord != null && prevWord in CLOCK_CUE_WORDS) {
                                    out.add(Token(TokenType.NON_MATH, current.start, endIdx, input.substring(current.start, endIdx)))
                                    i += consumed + extra
                                    continue
                                }
                                // Only treat "2 tiếng 30" as duration when not immediately followed by a non-minute unit word that belongs to the 30
                                val afterToken = if (i + consumed + extra < n) rawTokens[i + consumed + extra] else null
                                val isLikelyMinutes = extra == 3 ||
                                    afterToken == null ||
                                    afterToken.type != TokenType.WORD ||
                                    afterToken.raw.lowercase(VN_LOCALE) in setOf("giá", "nhân", "chia", "cộng", "trừ", "giảm", "bớt", "ck", "cọc")
                                if (isLikelyMinutes) {
                                    current = Token(
                                        type = TokenType.NUMBER,
                                        start = current.start,
                                        end = endIdx,
                                        raw = input.substring(current.start, endIdx),
                                        normValue = "($hInt+$mInt/60)",
                                        isDuration = true
                                    )
                                    consumed += extra
                                }
                            }
                        }
                    }
                }

                // 4b. Space-separated currency multiplier: "120 nghìn", "1,4 triệu", "2 tỷ", "150 k"
                if (!current.isCurrencyShorthand && !current.isDuration && !current.isImplicitUnit && i + consumed < n) {
                    val next = rawTokens[i + consumed]
                    if (next.type == TokenType.WORD) {
                        val mult = CURRENCY_MULTIPLIERS[next.raw.lowercase(VN_LOCALE)]
                        if (mult != null) {
                            val base = parseNumericCore(current.raw, hasUnitOrMultiplier = true)
                                ?: current.normValue.toBigDecimalOrNull()
                            if (base != null) {
                                val scaled = base.multiply(mult).stripTrailingZeros()
                                current = current.copy(
                                    end = next.end,
                                    raw = input.substring(current.start, next.end),
                                    normValue = scaled.toPlainString(),
                                    isCurrencyShorthand = true,
                                    shorthandMultiplier = mult
                                )
                                consumed++
                            }
                        }
                    }
                }

                // 4c. "rưỡi" / "ruoi":
                // - "2 tiếng rưỡi", "2 giờ rưỡi", "2 ngày rưỡi", "2 cân rưỡi", "2 chỉ rưỡi" -> 2.5
                // - "1tr rưỡi", "1 triệu rưỡi" -> 1500000
                // - "2kg rưỡi", "2h rưỡi" -> 2.5
                if (!current.isDuration && i + consumed < n) {
                    val next = rawTokens[i + consumed]
                    val nextLower = if (next.type == TokenType.WORD) next.raw.lowercase(VN_LOCALE) else null
                    if (nextLower != null && nextLower in HALF_WORDS) {
                        // Direct "<num+unit/mult> rưỡi" (e.g. "1tr rưỡi", "2kg rưỡi", "2h rưỡi")
                        val updated = applyHalfSuffix(current, next.end, input)
                        if (updated != null) {
                            current = updated
                            consumed++
                        }
                    } else if (nextLower != null && i + consumed + 1 < n) {
                        val afterNext = rawTokens[i + consumed + 1]
                        if (afterNext.type == TokenType.WORD && afterNext.raw.lowercase(VN_LOCALE) in HALF_WORDS) {
                            // "<int> <unit> rưỡi" (e.g. "2 tiếng rưỡi", "2 giờ rưỡi", "2 cân rưỡi")
                            if (isPlainInteger(current.normValue) && !current.isCurrencyShorthand) {
                                val baseVal = current.normValue.toBigDecimalOrNull()
                                if (baseVal != null) {
                                    val halfVal = baseVal.add(BigDecimal("0.5")).stripTrailingZeros()
                                    current = current.copy(
                                        end = afterNext.end,
                                        raw = input.substring(current.start, afterNext.end),
                                        normValue = halfVal.toPlainString(),
                                        isDuration = nextLower in HOUR_UNITS,
                                        isImplicitUnit = true
                                    )
                                    consumed += 2
                                }
                            }
                        }
                    }
                }

                // 4d. Price-per-unit annotation: "120k/h", "120k/tiếng", "1,4tr/đêm", "12tr/m2"
                if (i + consumed + 1 < n) {
                    val slash = rawTokens[i + consumed]
                    val unitWord = rawTokens[i + consumed + 1]
                    if (slash.type == TokenType.OP_DIV && slash.raw == "/" &&
                        unitWord.type == TokenType.WORD &&
                        unitWord.raw.lowercase(VN_LOCALE) in KNOWN_SALES_UNITS_AND_LABELS
                    ) {
                        current = current.copy(
                            end = unitWord.end,
                            raw = input.substring(current.start, unitWord.end)
                        )
                        consumed += 2
                    }
                }

                out.add(current)
                i += consumed
                continue
            }

            out.add(effectiveTok)
            i++
        }

        return out
    }

    private fun isGluedNumWordAtOperandPosition(
        tok: Token,
        foldedBefore: List<Token>,
        rawTokens: List<Token>,
        rawIdx: Int
    ): Boolean {
        val prev = foldedBefore.lastOrNull() ?: return true
        when (prev.type) {
            TokenType.HARD_SEP,
            TokenType.LPAREN,
            TokenType.OP_ADD,
            TokenType.OP_SUB,
            TokenType.OP_MUL,
            TokenType.OP_DIV,
            TokenType.WORD_OP_ADD,
            TokenType.WORD_OP_SUB,
            TokenType.WORD_OP_MUL,
            TokenType.WORD_OP_DIV,
            TokenType.NON_MATH -> return true
            TokenType.GLUED_NUM_WORD -> {
                // Allow "<item> <code_like_66u> <qty_like_2sợi>" when there is NO leading quantity before the code
                return findQuantityBeforeProductCode(foldedBefore, 0, foldedBefore.lastIndex - 1) == null
            }
            TokenType.WORD -> {
                // Special USDT check: "<num>u usdt" is explicitly crypto unless preceded by "<qty> <1..3 words>"
                val lowerRaw = tok.raw.lowercase(VN_LOCALE)
                val endsWithSingleU = lowerRaw.length >= 2 &&
                    lowerRaw.last() == 'u' &&
                    lowerRaw[lowerRaw.length - 2].isDigit()
                if (endsWithSingleU && rawIdx + 1 < rawTokens.size) {
                    val next = rawTokens[rawIdx + 1]
                    if (next.type == TokenType.WORD &&
                        next.raw.lowercase(VN_LOCALE) == "usdt" &&
                        findQuantityBeforeProductCode(foldedBefore, 0, foldedBefore.lastIndex) == null
                    ) {
                        return true
                    }
                }
                return false
            }
            else -> return false
        }
    }

    private fun applyHalfSuffix(current: Token, newEnd: Int, input: String): Token? {
        val base = current.normValue.toBigDecimalOrNull() ?: return null
        return if (current.isCurrencyShorthand && current.shorthandMultiplier != null) {
            val halfStep = BigDecimal("0.5").multiply(current.shorthandMultiplier)
            val total = base.add(halfStep).stripTrailingZeros()
            current.copy(
                end = newEnd,
                raw = input.substring(current.start, newEnd),
                normValue = total.toPlainString()
            )
        } else if (isPlainInteger(current.normValue)) {
            val total = base.add(BigDecimal("0.5")).stripTrailingZeros()
            current.copy(
                end = newEnd,
                raw = input.substring(current.start, newEnd),
                normValue = total.toPlainString(),
                isImplicitUnit = true
            )
        } else {
            null
        }
    }

    private fun isPlainInteger(s: String): Boolean =
        s.isNotEmpty() && s.all { it.isDigit() }

    private fun extractTrailingExpression(tokens: List<Token>, input: String): ExtractedExpression? {
        // 1. Allow skipping up to MAX_TRAILING_UNIT_WORDS known unit/currency/tax words right before '='
        var endTokenIdx = tokens.lastIndex
        var skippedTrailing = 0
        while (endTokenIdx >= 0 && skippedTrailing < MAX_TRAILING_UNIT_WORDS) {
            val t = tokens[endTokenIdx]
            if (t.type == TokenType.WORD && t.raw.lowercase(VN_LOCALE) in TRAILING_UNIT_OR_CURRENCY_WORDS) {
                endTokenIdx--
                skippedTrailing++
            } else {
                break
            }
        }
        if (endTokenIdx < 0) return null

        val lastTok = tokens[endTokenIdx]
        if (lastTok.type != TokenType.NUMBER && lastTok.type != TokenType.RPAREN) {
            return null
        }

        val parsed = parseExpressionBackward(tokens, 0, endTokenIdx, input, allowLeadingProse = true)
            ?: return null

        val exprEnd = tokens[tokens.lastIndex].end

        if (parsed.hasRealOperator) {
            return ExtractedExpression(
                startIndex = parsed.startIndex,
                endIndex = exprEnd,
                normalizedExpression = parsed.normalized,
                hasRealOperator = true,
                isSingleCurrencyShorthand = false
            )
        }

        // No binary operator: allow ONLY bare currency shorthand (e.g. "150k", "2.5tr", "1tr4")
        // with NO dangling operator before it and NO trailing words (preserving MathEvaluatorTest).
        if (parsed.isSingleCurrencyShorthand && skippedTrailing == 0 && !parsed.precededByOperator) {
            val startIdx = parsed.startIndex
            if (startIdx > 0 && !isValidStandalonePredecessor(input[startIdx - 1])) {
                return null
            }
            return ExtractedExpression(
                startIndex = startIdx,
                endIndex = exprEnd,
                normalizedExpression = parsed.normalized,
                hasRealOperator = false,
                isSingleCurrencyShorthand = true
            )
        }

        return null
    }

    private data class BackwardParseResult(
        val startIndex: Int,
        val startTokenIndex: Int,
        val normalized: String,
        val hasRealOperator: Boolean,
        val isSingleCurrencyShorthand: Boolean,
        val precededByOperator: Boolean
    )

    private fun parseExpressionBackward(
        tokens: List<Token>,
        minIdx: Int,
        maxIdx: Int,
        input: String,
        allowLeadingProse: Boolean
    ): BackwardParseResult? {
        // Parse rightmost operand first
        val rightOpd = parseOperandBackward(tokens, minIdx, maxIdx, input) ?: return null

        val parts = ArrayDeque<String>()
        parts.addFirst(rightOpd.normalized)

        var firstStartChar = rightOpd.startChar
        var firstStartTok = rightOpd.startTokenIdx
        var opCount = if (rightOpd.hasInternalOperator) 1 else 0
        var cur = rightOpd.startTokenIdx - 1

        while (cur >= minIdx) {
            // Find an operator to the left of the current leftmost operand,
            // allowing 0..MAX_POST_OP_LABEL_WORDS item/fee label words immediately after '+'/'-'.
            val opMatch = findOperatorLeftOfOperand(tokens, minIdx, cur) ?: break

            // Now look for the left operand to the left of opMatch.opStartIdx,
            // allowing 0..MAX_PRE_OP_LABEL_WORDS unit/item description words after the left operand.
            val leftSearch = findLeftOperandBeforeOperator(tokens, minIdx, opMatch.opStartIdx - 1, opMatch.opChar)
            if (leftSearch == null) {
                // No valid left operand exists for this operator!
                // Case 1: Attached unary '-' or '+' (no space, e.g. "-7/2", "(-5+2)", "2*-3")
                if ((opMatch.opChar == '-' || opMatch.opChar == '+') &&
                    opMatch.opStartIdx == cur &&
                    !opMatch.isWordOp &&
                    tokens[opMatch.opStartIdx].end == tokens[firstStartTok].start
                ) {
                    if (opMatch.opChar == '-') {
                        parts.addFirst("-")
                        firstStartChar = tokens[opMatch.opStartIdx].start
                        firstStartTok = opMatch.opStartIdx
                        cur = opMatch.opStartIdx - 1
                        continue
                    } else {
                        firstStartChar = tokens[opMatch.opStartIdx].start
                        firstStartTok = opMatch.opStartIdx
                        cur = opMatch.opStartIdx - 1
                        continue
                    }
                }

                // Case 2: Leading prose word "giá" (e.g. "giá 150k + ship 25k") or bullet dash "- 2 tiếng x 120k"
                // when we ALREADY have a valid multi-operand expression to the right.
                val isLeadingGiaProse = opMatch.isWordOp &&
                    tokens[opMatch.opStartIdx].raw.lowercase(VN_LOCALE) == "giá"
                val isBulletDash = !opMatch.isWordOp &&
                    opMatch.opChar == '-' &&
                    opMatch.opStartIdx == cur &&
                    tokens[opMatch.opStartIdx].end < tokens[firstStartTok].start

                if (allowLeadingProse && opCount > 0 && (isLeadingGiaProse || isBulletDash)) {
                    break
                }

                // Otherwise: dangling operator (e.g. "x 120k", "a1+2", "giảm 10%", "cọc 500k", "+ 100k") -> INVALID!
                return null
            }

            // Parse the left operand
            val leftOpd = parseOperandBackward(tokens, minIdx, leftSearch, input) ?: return null

            parts.addFirst(opMatch.opChar.toString())
            parts.addFirst(leftOpd.normalized)
            firstStartChar = leftOpd.startChar
            firstStartTok = leftOpd.startTokenIdx
            opCount++
            cur = leftOpd.startTokenIdx - 1
        }

        // Reject unbalanced opening parenthesis immediately wrapping the expression (e.g. "((10+2")
        if (firstStartTok > minIdx && tokens[firstStartTok - 1].type == TokenType.LPAREN) {
            return null
        }

        // If inside parentheses (!allowLeadingProse), every token from minIdx..maxIdx must be consumed
        // (aside from optional leading/trailing unit words already handled).
        if (!allowLeadingProse && firstStartTok > minIdx) {
            return null
        }

        // Check whether a dangling operator immediately precedes our leftmost operand
        val precededByOp = firstStartTok > minIdx && isAnyOperator(tokens[firstStartTok - 1].type)

        val isSingleCurr = opCount == 0 && rightOpd.isSingleCurrencyShorthand
        return BackwardParseResult(
            startIndex = firstStartChar,
            startTokenIndex = firstStartTok,
            normalized = parts.joinToString(""),
            hasRealOperator = opCount > 0,
            isSingleCurrencyShorthand = isSingleCurr,
            precededByOperator = precededByOp
        )
    }

    private data class OperandResult(
        val startTokenIdx: Int,
        val startChar: Int,
        val normalized: String,
        val hasInternalOperator: Boolean,
        val isSingleCurrencyShorthand: Boolean
    )

    private fun parseOperandBackward(
        tokens: List<Token>,
        minIdx: Int,
        idx: Int,
        input: String
    ): OperandResult? {
        if (idx < minIdx) return null
        val tok = tokens[idx]
        if (tok.type == TokenType.NUMBER) {
            return OperandResult(
                startTokenIdx = idx,
                startChar = tok.start,
                normalized = tok.normValue,
                hasInternalOperator = false,
                isSingleCurrencyShorthand = tok.isCurrencyShorthand
            )
        }
        if (tok.type == TokenType.RPAREN) {
            // Find matching LPAREN
            var depth = 0
            var openIdx = -1
            for (k in idx downTo minIdx) {
                when (tokens[k].type) {
                    TokenType.RPAREN -> depth++
                    TokenType.LPAREN -> {
                        depth--
                        if (depth == 0) {
                            openIdx = k
                            break
                        }
                    }
                    else -> {}
                }
            }
            if (openIdx < 0 || openIdx + 1 >= idx) return null
            // Trim optional known unit word at end inside parens (e.g. "(2 tiếng + 1 tiếng) x 120k")
            var innerEnd = idx - 1
            var trimmed = 0
            while (innerEnd > openIdx && trimmed < MAX_TRAILING_UNIT_WORDS) {
                val t = tokens[innerEnd]
                if (t.type == TokenType.WORD && t.raw.lowercase(VN_LOCALE) in TRAILING_UNIT_OR_CURRENCY_WORDS) {
                    innerEnd--
                    trimmed++
                } else {
                    break
                }
            }
            val inner = parseExpressionBackward(tokens, openIdx + 1, innerEnd, input, allowLeadingProse = false)
                ?: return null
            return OperandResult(
                startTokenIdx = openIdx,
                startChar = tokens[openIdx].start,
                normalized = "(${inner.normalized})",
                hasInternalOperator = inner.hasRealOperator,
                isSingleCurrencyShorthand = inner.isSingleCurrencyShorthand
            )
        }
        return null
    }

    private data class OperatorMatch(
        val opStartIdx: Int,
        val opChar: Char,
        val isWordOp: Boolean
    )

    /**
     * Looks immediately to the left of an operand (at [cur]) for a binary operator.
     * Supports:
     * - Direct symbolic or word operators (`x`, `*`, `/`, `+`, `-`, `giá`, `chia`, `nhân`, `giảm`, `cọc`, `ck`, etc.)
     * - Deduplicated symbolic + same-sign word operator (`- cọc 500k`, `- giảm 10%`, `+ thêm 50k`, `x giá 150k`)
     * - 1–3 item/fee label words after `+` or `-` (`+ ship 25k`, `+ phụ thu 50k`, `+ công thợ 1tr`, `+ VAT 8%`, `+ căng vợt 180k`)
     */
    private fun findOperatorLeftOfOperand(tokens: List<Token>, minIdx: Int, cur: Int): OperatorMatch? {
        if (cur < minIdx) return null
        val direct = tokens[cur]

        // 1. Direct symbolic operator
        symbolicOpChar(direct.type)?.let { opChar ->
            return OperatorMatch(cur, opChar, isWordOp = false)
        }

        // 2. Direct word operator (check if a symbolic operator also sits right before it, e.g. "- cọc 500k", "+ thêm 50k", "x giá 150k")
        wordOpChar(direct.type)?.let { wOpChar ->
            // Look 1..2 tokens left for a symbolic operator (e.g. "- cọc", "- tiền cọc", "+ thêm")
            var look = cur - 1
            var skipped = 0
            while (look >= minIdx && skipped <= 1) {
                val sym = symbolicOpChar(tokens[look].type)
                if (sym != null && (sym == wOpChar || sym == '+' || sym == '-')) {
                    return OperatorMatch(look, sym, isWordOp = false)
                }
                if (tokens[look].type == TokenType.WORD) {
                    look--
                    skipped++
                } else {
                    break
                }
            }
            return OperatorMatch(cur, wOpChar, isWordOp = true)
        }

        // 3. 1..MAX_POST_OP_LABEL_WORDS short label words between '+'/'-' (or word-op '+'/'-') and the right operand
        // e.g. "+ ship 25k", "+ phụ thu 50k", "+ công thợ 1tr", "+ VAT 8%", "+ căng vợt 180k", "thêm ship 25k"
        var scan = cur
        var labelWords = 0
        while (scan >= minIdx && labelWords < MAX_POST_OP_LABEL_WORDS) {
            val t = tokens[scan]
            if (t.type == TokenType.WORD) {
                labelWords++
                scan--
            } else {
                break
            }
        }
        if (labelWords > 0 && scan >= minIdx) {
            val candidate = tokens[scan]
            val sym = symbolicOpChar(candidate.type)
            if (sym == '+' || sym == '-') {
                return OperatorMatch(scan, sym, isWordOp = false)
            }
            val wOp = wordOpChar(candidate.type)
            if (wOp == '+' || wOp == '-') {
                // Check if preceded by a symbolic '+'/'-' (e.g. "+ thêm ship 25k", "- giảm giá 50k")
                if (scan - 1 >= minIdx) {
                    val prevSym = symbolicOpChar(tokens[scan - 1].type)
                    if (prevSym == '+' || prevSym == '-') {
                        return OperatorMatch(scan - 1, prevSym, isWordOp = false)
                    }
                }
                return OperatorMatch(scan, wOp, isWordOp = true)
            }
        }

        return null
    }

    /**
     * Looks to the left of an operator for the left operand (NUMBER or RPAREN),
     * skipping 0..MAX_PRE_OP_LABEL_WORDS unit/item description words (e.g. "2 tiếng", "2 ly trà sữa", "2 ống cầu", "3 áo phông").
     *
     * Before multiplication operators (`x`, `*`, `×`, `nhân`, `giá`, `@`), also recognizes and skips
     * product codes/specs containing numbers (e.g. "2 cước 66u", "2 thùng bia 333", "2 iphone 16 pro",
     * "3 vợt 100zz", "5 ống cầu 77", "3 áo size 42") when preceded by `<Quantity> <1..3 item words>`.
     */
    private fun findLeftOperandBeforeOperator(
        tokens: List<Token>,
        minIdx: Int,
        startFrom: Int,
        opChar: Char
    ): Int? {
        var scan = startFrom
        var skippedWords = 0

        while (scan >= minIdx) {
            val t = tokens[scan]
            if (t.type == TokenType.NUMBER || t.type == TokenType.RPAREN) {
                if (opChar == '*' && isPlainProductCodeNumber(t)) {
                    val trailingAreVariantOnly = skippedWords <= MAX_POST_CODE_VARIANT_WORDS &&
                        areAllNonUnitWords(tokens, scan + 1, startFrom)
                    if (trailingAreVariantOnly) {
                        val realQtyIdx = findQuantityBeforeProductCode(tokens, minIdx, scan - 1)
                        if (realQtyIdx != null) {
                            return realQtyIdx
                        }
                    }
                }
                return scan
            }
            if (opChar == '*' && isNonOperandProductCode(t) && skippedWords <= MAX_POST_CODE_VARIANT_WORDS) {
                val realQtyIdx = findQuantityBeforeProductCode(tokens, minIdx, scan - 1)
                if (realQtyIdx != null) {
                    return realQtyIdx
                }
                return null
            }
            if (t.type == TokenType.WORD && skippedWords < MAX_PRE_OP_LABEL_WORDS) {
                skippedWords++
                scan--
                continue
            }
            return null
        }

        return null
    }

    private fun isPlainProductCodeNumber(t: Token): Boolean =
        t.type == TokenType.NUMBER &&
            !t.isCurrencyShorthand &&
            !t.isPercent &&
            !t.isDuration &&
            !t.isImplicitUnit

    private fun isNonOperandProductCode(t: Token): Boolean {
        if (t.type == TokenType.GLUED_NUM_WORD) return true
        if (t.type != TokenType.NON_MATH) return false
        val raw = t.raw
        if (raw.isEmpty() || raw.length > 16) return false
        var hasLetter = false
        var hasDigit = false
        for (ch in raw) {
            when {
                ch.isLetter() -> hasLetter = true
                ch.isDigit() -> hasDigit = true
                ch == '_' -> {}
                else -> return false
            }
        }
        return hasLetter && hasDigit
    }

    private fun areAllNonUnitWords(tokens: List<Token>, fromIdx: Int, toIdx: Int): Boolean {
        for (k in fromIdx..toIdx) {
            val t = tokens[k]
            if (t.type != TokenType.WORD) return false
            if (t.raw.lowercase(VN_LOCALE) in KNOWN_SALES_UNITS_AND_LABELS) return false
        }
        return true
    }

    /**
     * Searches immediately left of a product code token for `<Quantity> <1..MAX_PRE_OP_LABEL_WORDS WORD>`.
     * Stops at any operator, clause separator, or non-word token.
     */
    private fun findQuantityBeforeProductCode(tokens: List<Token>, minIdx: Int, beforeCodeIdx: Int): Int? {
        var scan = beforeCodeIdx
        var descWords = 0
        while (scan >= minIdx && descWords < MAX_PRE_OP_LABEL_WORDS && tokens[scan].type == TokenType.WORD) {
            descWords++
            scan--
        }
        if (descWords in 1..MAX_PRE_OP_LABEL_WORDS && scan >= minIdx) {
            val qtyTok = tokens[scan]
            if (qtyTok.type == TokenType.NUMBER || qtyTok.type == TokenType.RPAREN) {
                return scan
            }
        }
        return null
    }

    private fun symbolicOpChar(type: TokenType): Char? = when (type) {
        TokenType.OP_ADD -> '+'
        TokenType.OP_SUB -> '-'
        TokenType.OP_MUL -> '*'
        TokenType.OP_DIV -> '/'
        else -> null
    }

    private fun wordOpChar(type: TokenType): Char? = when (type) {
        TokenType.WORD_OP_ADD -> '+'
        TokenType.WORD_OP_SUB -> '-'
        TokenType.WORD_OP_MUL -> '*'
        TokenType.WORD_OP_DIV -> '/'
        else -> null
    }

    private fun isAnyOperator(type: TokenType): Boolean =
        symbolicOpChar(type) != null || wordOpChar(type) != null

    private fun isValidStandalonePredecessor(ch: Char): Boolean =
        ch.isWhitespace() || ch in ":;,\"'«[{"
}
