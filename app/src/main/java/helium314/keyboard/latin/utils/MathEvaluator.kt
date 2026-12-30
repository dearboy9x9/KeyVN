// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.latin.utils

import net.objecthunter.exp4j.ExpressionBuilder
import java.math.BigDecimal
import java.math.RoundingMode
import java.text.DecimalFormat
import java.text.DecimalFormatSymbols
import java.util.Locale
import kotlin.math.abs

/**
 * Safely evaluates math expressions typed immediately before '=' (iOS Math Notes style).
 * All operations are wrapped in try-catch so keyboard input can never crash.
 */
object MathEvaluator {
    data class EvalResult(
        val formatted: String,
        val rawNumber: String
    )

    data class RecalcPlan(
        val replaceStartInAfter: Int,
        val oldTail: String,
        val newTail: String,
        val finalFormattedResult: String,
        val finalRawResult: String
    )

    private const val MAX_LOOKBACK_CHARS = 50
    private const val MAX_MAGNITUDE = 1e15

    // Atom: optional unary +/-, optional '(', number (supporting VN '.' thousands & ',' decimal) with optional k/tr/%, optional ')'
    private const val ATOM_PATTERN =
        """(?:[+\-]\s*)?(?:\(\s*)*(?:[+\-]\s*)?\d+(?:[.,]\d+)*(?:(?:[tT][rR]|[kK])|%)?(?:\s*\))*"""

    // Binary operator: +, -, *, /, ×, ÷, x, X, or ':' (excluding prose colon like "1: 5+5" where ':' has no space before it and space after it)
    private const val BINARY_OP_PATTERN =
        """(?:\s*[+\-*/×÷xX]\s*|\s+:\s*|:(?!\s))"""

    // Matches a valid math expression anchored at the end of the text before '='.
    // Lookbehind prevents matching inside words/identifiers (e.g. "a1+2", "a1,5+2", or "test50k").
    private val TRAILING_EXPRESSION_REGEX = Regex(
        """(?<![\p{L}\d_.])(?<!\d,)($ATOM_PATTERN(?:$BINARY_OP_PATTERN$ATOM_PATTERN)*)$"""
    )

    // Matches a chained continuation after an evaluated result, e.g. "+50" or "-10%" or "x2".
    private val CHAIN_CONTINUATION_REGEX = Regex(
        """^$BINARY_OP_PATTERN$ATOM_PATTERN(?:$BINARY_OP_PATTERN$ATOM_PATTERN)*\s*$"""
    )

    // Matches an existing numeric result right after '=' (supports optional '-' and '.' / ',' separators,
    // without capturing trailing sentence punctuation like '.' or ',' followed by space/EOL).
    private val OLD_RESULT_REGEX = Regex("""-?\d+(?:[.,]\d+)*""")

    // Detects at least one infix operator, '%', or Vietnamese unit suffix ('k' / 'tr')
    // so plain numbers like "123=" or "-5=" or words like "a=" are never evaluated.
    private val HAS_TRIGGER_REGEX = Regex(
        """(?:[tT][rR]|[kK]|%|[\d\)kKrR%]\s*[+\-*/×÷:xX])"""
    )

    // Step A: Vietnamese thousand separator dots (starts with 1-9, followed by one or more .ddd groups).
    // Preserves decimals < 1 (e.g. 0.125) and non-3-digit decimals (e.g. 2.5, 3.14).
    private val VN_THOUSAND_DOT_REGEX = Regex("""(?<![\d.,])[1-9]\d{0,2}(?:\.\d{3})+(?![\d.])""")
    // Step B: Vietnamese decimal comma between digits -> dot for exp4j (e.g. 3461,99 -> 3461.99).
    private val VN_DECIMAL_COMMA_REGEX = Regex("""(\d),(\d)""")
    private val TR_SUFFIX_REGEX = Regex("""(\d+(?:\.\d+)?)[tT][rR]""")
    private val K_SUFFIX_REGEX = Regex("""(\d+(?:\.\d+)?)[kK]""")
    private val ADD_SUB_PERCENT_REGEX = Regex("""([+-])(\d+(?:\.\d+)?)%""")
    private val STANDALONE_PERCENT_REGEX = Regex("""(\d+(?:\.\d+)?)%""")
    private val WHITESPACE_REGEX = Regex("""\s+""")

    /**
     * Converts a formatted Vietnamese number string (e.g. "600.000", "-1.250.000", "3.561,99")
     * into a plain copy-friendly number string without thousands separators ("600000", "-1250000", "3561.99").
     */
    @JvmStatic
    fun toRawNumber(formatted: String): String =
        formatted.trim().replace(".", "").replace(',', '.')

    /**
     * Fast check used on keystrokes to decide whether to schedule a debounced live recalculation.
     * Returns true only when there is an '=' on the current line after the cursor.
     */
    @JvmStatic
    fun hasEqualsOnCurrentLineAfterCursor(textAfterCursor: CharSequence?): Boolean {
        if (textAfterCursor.isNullOrEmpty()) return false
        for (i in 0 until textAfterCursor.length) {
            val ch = textAfterCursor[i]
            if (ch == '\n' || ch == '\r') return false
            if (ch == '=') return true
        }
        return false
    }

    /**
     * Extracts and evaluates a math expression immediately preceding '=' from [textBeforeCursor].
     * Returns the formatted result string (e.g. "600.000", "3,33"), or null if no valid
     * expression was found or evaluation failed.
     */
    @JvmStatic
    fun evaluateFromTextBeforeEquals(textBeforeCursor: CharSequence?): String? =
        evaluateResultFromTextBeforeEquals(textBeforeCursor)?.formatted

    /**
     * Extracts and evaluates a math expression immediately preceding '=' from [textBeforeCursor],
     * returning both the formatted display string and the plain copy-friendly number string.
     */
    @JvmStatic
    fun evaluateResultFromTextBeforeEquals(textBeforeCursor: CharSequence?): EvalResult? {
        return try {
            if (textBeforeCursor.isNullOrBlank()) return null
            val rawLine = textBeforeCursor.toString()
                .let { if (it.length > MAX_LOOKBACK_CHARS) it.substring(it.length - MAX_LOOKBACK_CHARS) else it }
                .substringAfterLast('\n')
                .substringAfterLast('\r')
                .trimEnd()
            if (rawLine.isEmpty()) return null
            if (looksLikeUrlOrQueryToken(rawLine, rawLine.length)) return null

            val snippet = rawLine
                .substringAfterLast('=')
                .trimEnd()
            if (snippet.isEmpty()) return null

            val match = TRAILING_EXPRESSION_REGEX.find(snippet) ?: return null
            if (match.range.first > 0 && !isValidExpressionPredecessor(snippet[match.range.first - 1])) {
                return null
            }
            val rawExpr = match.groupValues[1].trim()
            if (rawExpr.isEmpty()) return null

            evaluateExpressionResult(rawExpr)
        } catch (_: Throwable) {
            null
        }
    }

    /**
     * Evaluates a standalone math expression string and returns the formatted Vietnamese result,
     * or null if invalid or not a calculation.
     */
    @JvmStatic
    fun evaluateExpression(rawExpression: String): String? =
        evaluateExpressionResult(rawExpression)?.formatted

    /**
     * Evaluates a standalone math expression string and returns both formatted and plain number strings,
     * or null if invalid or not a calculation.
     */
    @JvmStatic
    fun evaluateExpressionResult(rawExpression: String): EvalResult? {
        return try {
            val trimmed = rawExpression.trim()
            if (trimmed.isEmpty()) return null
            if (!HAS_TRIGGER_REGEX.containsMatchIn(trimmed)) return null

            val normalized = normalizeExpression(trimmed) ?: return null
            val value = ExpressionBuilder(normalized).build().evaluate()
            if (value.isNaN() || value.isInfinite() || abs(value) >= MAX_MAGNITUDE) {
                return null
            }
            formatEvalResult(value)
        } catch (_: Throwable) {
            null
        }
    }

    /**
     * Re-evaluates a formula on the current line when the cursor is positioned inside the expression
     * before '='. Supports chained equations on the same line (e.g. "100+300=300+50=350" ->
     * replaces "300+50=350" with "400+50=450").
     *
     * Returns null when the cursor is not editing a valid math expression before '=', when the
     * expression is incomplete/invalid, when the context looks like a URL/query/variable assignment,
     * or when the recalculated result matches the existing text.
     */
    @JvmStatic
    fun recalculateLine(textBeforeCursor: CharSequence?, textAfterCursor: CharSequence?): RecalcPlan? {
        return try {
            if (textAfterCursor.isNullOrEmpty()) return null
            val lineBefore = textBeforeCursor?.toString()
                ?.substringAfterLast('\n')
                ?.substringAfterLast('\r')
                ?: ""
            val lineAfter = textAfterCursor.toString()
                .substringBefore('\n')
                .substringBefore('\r')

            val equalsInAfter = lineAfter.indexOf('=')
            if (equalsInAfter < 0) return null

            val line = lineBefore + lineAfter
            val cursorInLine = lineBefore.length
            val firstEqualsIdx = cursorInLine + equalsInAfter

            if (looksLikeUrlOrQueryToken(line, firstEqualsIdx)) return null

            val prevEqualsIdx = line.lastIndexOf('=', firstEqualsIdx - 1)
            val lhsSegmentStart = if (prevEqualsIdx >= 0) prevEqualsIdx + 1 else 0
            val lhsSegment = line.substring(lhsSegmentStart, firstEqualsIdx)
            val lhsTrimmedEnd = lhsSegment.trimEnd()
            if (lhsTrimmedEnd.isEmpty()) return null

            val match = TRAILING_EXPRESSION_REGEX.find(lhsTrimmedEnd) ?: return null
            val exprStartInSegment = match.range.first
            if (exprStartInSegment > 0 && !isValidExpressionPredecessor(lhsTrimmedEnd[exprStartInSegment - 1])) {
                return null
            }

            val exprStartInLine = lhsSegmentStart + exprStartInSegment
            if (cursorInLine < exprStartInLine || cursorInLine > firstEqualsIdx) {
                return null
            }

            val rawExpr = match.groupValues[1].trim()
            if (rawExpr.isEmpty()) return null

            val firstResult = evaluateExpressionResult(rawExpr) ?: return null

            var pos = firstEqualsIdx + 1
            while (pos < line.length && (line[pos] == ' ' || line[pos] == '\t')) {
                pos++
            }
            if (pos >= line.length) return null
            val firstOldMatch = OLD_RESULT_REGEX.matchAt(line, pos) ?: return null
            val firstOldEnd = firstOldMatch.range.last + 1
            if (hasDisallowedResultSuffix(line, firstOldEnd)) return null

            val tailStartInLine = pos
            var tailEndInLine = firstOldEnd
            val newTailBuilder = StringBuilder(firstResult.formatted)
            var currentResult = firstResult
            var chainCursor = firstOldEnd

            while (chainCursor < line.length) {
                val nextEqualsIdx = line.indexOf('=', chainCursor)
                if (nextEqualsIdx < 0) break

                val between = line.substring(chainCursor, nextEqualsIdx)
                if (!CHAIN_CONTINUATION_REGEX.matches(between)) break

                var nextValStart = nextEqualsIdx + 1
                while (nextValStart < line.length && (line[nextValStart] == ' ' || line[nextValStart] == '\t')) {
                    nextValStart++
                }
                if (nextValStart >= line.length) break
                val nextOldMatch = OLD_RESULT_REGEX.matchAt(line, nextValStart) ?: break
                val nextOldEnd = nextOldMatch.range.last + 1
                if (hasDisallowedResultSuffix(line, nextOldEnd)) break

                val chainedExpr = currentResult.formatted + between.trimEnd()
                val nextResult = evaluateExpressionResult(chainedExpr) ?: break

                newTailBuilder.append(line, chainCursor, nextValStart)
                newTailBuilder.append(nextResult.formatted)
                tailEndInLine = nextOldEnd
                currentResult = nextResult
                chainCursor = nextOldEnd
            }

            val oldTail = line.substring(tailStartInLine, tailEndInLine)
            val newTail = newTailBuilder.toString()
            if (oldTail == newTail) return null

            RecalcPlan(
                replaceStartInAfter = tailStartInLine - cursorInLine,
                oldTail = oldTail,
                newTail = newTail,
                finalFormattedResult = currentResult.formatted,
                finalRawResult = currentResult.rawNumber
            )
        } catch (_: Throwable) {
            null
        }
    }

    private fun isValidExpressionPredecessor(ch: Char): Boolean =
        ch.isWhitespace() || ch in ":;,\"'«[{"

    private fun hasDisallowedResultSuffix(line: String, endIdx: Int): Boolean {
        if (endIdx >= line.length) return false
        val ch = line[endIdx]
        if (ch == '%' || ch == 'k' || ch == 'K') return true
        if (line.startsWith("tr", endIdx, ignoreCase = true)) return true
        return false
    }

    private fun looksLikeUrlOrQueryToken(line: String, anchorIdx: Int): Boolean {
        if (line.isEmpty()) return false
        val clamped = anchorIdx.coerceIn(0, line.length)
        var tokenStart = clamped
        while (tokenStart > 0 && !line[tokenStart - 1].isWhitespace()) {
            tokenStart--
        }
        var tokenEnd = clamped
        while (tokenEnd < line.length && !line[tokenEnd].isWhitespace()) {
            tokenEnd++
        }
        val token = line.substring(tokenStart, tokenEnd)
        return token.contains("://")
            || token.contains('?')
            || token.contains('&')
            || token.contains('@')
            || token.startsWith("www.", ignoreCase = true)
    }

    private fun normalizeExpression(raw: String): String? {
        // 1. Remove spaces
        var expr = WHITESPACE_REGEX.replace(raw, "")
        if (expr.isEmpty()) return null

        // 2. Step A: Strip Vietnamese thousand separator dots (e.g. 5.992 -> 5992, 1.250.000 -> 1250000, 3.461,99 -> 3461,99)
        // Does NOT touch decimals < 1 (0.125) or non-3-digit decimals (2.5, 3.14).
        expr = VN_THOUSAND_DOT_REGEX.replace(expr) { it.value.replace(".", "") }

        // 3. Step B: Convert Vietnamese decimal comma between digits to dot for exp4j (e.g. 3461,99 -> 3461.99, 1,5tr -> 1.5tr)
        expr = VN_DECIMAL_COMMA_REGEX.replace(expr, "$1.$2")

        // 4. Step C: Replace Vietnamese-friendly operators: x/× -> *, :/÷ -> /
        expr = expr
            .replace('×', '*')
            .replace('x', '*')
            .replace('X', '*')
            .replace('÷', '/')
            .replace(':', '/')

        // 5. Expand Vietnamese currency suffixes (tr -> *1000000, k -> *1000)
        // Parentheses preserve precedence (e.g. 10000/2k -> 10000/(2*1000) = 5).
        expr = TR_SUFFIX_REGEX.replace(expr, "($1*1000000)")
        expr = K_SUFFIX_REGEX.replace(expr, "($1*1000)")

        // 6. Expand percentage shortcuts: A-B% -> (A)*(1-(B/100.0)), A+B% -> (A)*(1+(B/100.0))
        expr = expandPercentages(expr)

        return expr.takeIf { it.isNotEmpty() }
    }

    private fun expandPercentages(input: String): String {
        var current = input
        // Iteratively expand binary A+B% and A-B% from left to right.
        while (true) {
            val match = ADD_SUB_PERCENT_REGEX.findAll(current).firstOrNull { m ->
                val opIndex = m.range.first
                opIndex > 0 && current[opIndex - 1] !in "(+-*/"
            } ?: break

            val opIndex = match.range.first
            val op = match.groupValues[1]
            val percentValue = match.groupValues[2]

            // Find start of base expression A (stopping at unmatched '(' or start of string)
            var baseStart = opIndex - 1
            var depth = 0
            while (baseStart >= 0) {
                val ch = current[baseStart]
                if (ch == ')') {
                    depth++
                } else if (ch == '(') {
                    if (depth == 0) {
                        baseStart++
                        break
                    }
                    depth--
                }
                baseStart--
            }
            if (baseStart < 0) baseStart = 0

            val baseExpr = current.substring(baseStart, opIndex)
            if (baseExpr.isEmpty()) break

            val replacement = "($baseExpr)*(1$op($percentValue/100.0))"
            current = current.substring(0, baseStart) + replacement + current.substring(match.range.last + 1)
        }

        // Convert any remaining standalone or multiplicative percentages (e.g. 200*10% or 50%)
        return STANDALONE_PERCENT_REGEX.replace(current, "($1/100.0)")
    }

    private fun formatEvalResult(value: Double): EvalResult {
        val rounded = BigDecimal.valueOf(value)
            .setScale(2, RoundingMode.HALF_UP)
            .stripTrailingZeros()
        val cleanValue = if (rounded.compareTo(BigDecimal.ZERO) == 0) BigDecimal.ZERO else rounded

        val symbols = DecimalFormatSymbols(Locale.US).apply {
            groupingSeparator = '.'
            decimalSeparator = ','
        }
        val formatter = DecimalFormat("#,##0.##", symbols).apply {
            isGroupingUsed = true
        }
        return EvalResult(
            formatted = formatter.format(cleanValue),
            rawNumber = cleanValue.toPlainString()
        )
    }
}
