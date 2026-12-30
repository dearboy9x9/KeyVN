// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.latin.utils

import java.math.BigDecimal
import java.math.MathContext
import java.math.RoundingMode
import java.text.DecimalFormat
import java.text.DecimalFormatSymbols
import java.util.Locale

/**
 * Safely evaluates math and Vietnamese natural-language sales expressions typed immediately
 * before '=' (iOS Math Notes style), using [BigDecimal] for commercial accuracy.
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

    private const val MAX_LOOKBACK_CHARS = 160
    private val MAX_MAGNITUDE = BigDecimal("1000000000000000") // 1e15
    private val HUNDRED = BigDecimal("100")
    private val DECIMAL_MC = MathContext(34, RoundingMode.HALF_UP)

    // Atom for chained continuation after an evaluated result (e.g. "+50", "-10%", "x2")
    private const val CHAIN_ATOM_PATTERN =
        """(?:[+\-]\s*)?(?:\(\s*)*(?:[+\-]\s*)?\d+(?:[.,]\d+)*(?:(?:[tT][rR]|[kK])|%)?(?:\s*\))*"""

    private const val CHAIN_BINARY_OP_PATTERN =
        """(?:\s*[+\-*/×÷xX]\s*|\s+:\s*|:(?!\s))"""

    // Matches a chained continuation after an evaluated result, e.g. "+50" or "-10%" or "x2".
    private val CHAIN_CONTINUATION_REGEX = Regex(
        """^$CHAIN_BINARY_OP_PATTERN$CHAIN_ATOM_PATTERN(?:$CHAIN_BINARY_OP_PATTERN$CHAIN_ATOM_PATTERN)*\s*$"""
    )

    // Matches an existing numeric result right after '=' (supports optional '-' and '.' / ',' separators,
    // without capturing trailing sentence punctuation like '.' or ',' followed by space/EOL).
    private val OLD_RESULT_REGEX = Regex("""-?\d+(?:[.,]\d+)*""")

    // Email pattern so '@' works as a price operator ("2 áo @ 150k") while emails are still ignored.
    private val EMAIL_LIKE_REGEX = Regex("""[A-Za-z0-9._%+\-]+@[A-Za-z0-9.\-]+\.[A-Za-z]{2,}""")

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
     * Extracts and evaluates a math/sales expression immediately preceding '=' from [textBeforeCursor].
     * Returns the formatted result string (e.g. "600.000", "240.000", "3,33"), or null if no valid
     * expression was found or evaluation failed.
     */
    @JvmStatic
    fun evaluateFromTextBeforeEquals(textBeforeCursor: CharSequence?): String? =
        evaluateResultFromTextBeforeEquals(textBeforeCursor)?.formatted

    /**
     * Extracts and evaluates a math/sales expression immediately preceding '=' from [textBeforeCursor],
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

            val extracted = SalesMathNormalizer.extract(snippet) ?: return null
            evaluateNormalized(extracted.normalizedExpression)
        } catch (_: Throwable) {
            null
        }
    }

    /**
     * Evaluates a standalone math or Vietnamese sales expression string and returns the formatted
     * Vietnamese result, or null if invalid or not a calculation.
     */
    @JvmStatic
    fun evaluateExpression(rawExpression: String): String? =
        evaluateExpressionResult(rawExpression)?.formatted

    /**
     * Evaluates a standalone math or Vietnamese sales expression string and returns both formatted
     * and plain number strings, or null if invalid or not a calculation.
     */
    @JvmStatic
    fun evaluateExpressionResult(rawExpression: String): EvalResult? {
        return try {
            val trimmed = rawExpression.trim()
            if (trimmed.isEmpty()) return null
            val extracted = SalesMathNormalizer.extract(trimmed) ?: return null
            evaluateNormalized(extracted.normalizedExpression)
        } catch (_: Throwable) {
            null
        }
    }

    /**
     * Re-evaluates a formula on the current line when the cursor is positioned inside the expression
     * before '='. Supports both pure arithmetic and Vietnamese natural-language sales expressions,
     * as well as chained equations on the same line (e.g. "100+300=300+50=350" ->
     * replaces "300+50=350" with "400+50=450").
     *
     * Returns null when the cursor is not editing a valid expression before '=', when the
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

            val extracted = SalesMathNormalizer.extract(lhsTrimmedEnd) ?: return null
            val exprStartInLine = lhsSegmentStart + extracted.startIndex
            if (cursorInLine < exprStartInLine || cursorInLine > firstEqualsIdx) {
                return null
            }

            val firstResult = evaluateNormalized(extracted.normalizedExpression) ?: return null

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
            || EMAIL_LIKE_REGEX.containsMatchIn(token)
            || token.startsWith("www.", ignoreCase = true)
    }

    internal fun evaluateNormalized(normalizedExpr: String): EvalResult? {
        if (normalizedExpr.isBlank()) return null
        val parser = BigDecimalExprParser(normalizedExpr)
        val value = parser.parseFull() ?: return null
        if (value.abs() >= MAX_MAGNITUDE) {
            return null
        }
        return formatEvalResult(value)
    }

    private fun formatEvalResult(value: BigDecimal): EvalResult {
        val rounded = value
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

    /**
     * Exact [BigDecimal] recursive-descent evaluator with commercial percentage semantics:
     * - `A + P%` = `A * (1 + P/100)`
     * - `A - P%` = `A * (1 - P/100)`
     * - `A * P%` = `A * (P/100)`
     * - `A / P%` = `A / (P/100)`
     */
    private class BigDecimalExprParser(private val expr: String) {
        private var pos = 0

        private data class TermValue(val value: BigDecimal, val isBarePercent: Boolean)

        fun parseFull(): BigDecimal? {
            return try {
                skipWhitespace()
                val result = parseAddSub()
                skipWhitespace()
                if (pos != expr.length) null else result
            } catch (_: Throwable) {
                null
            }
        }

        private fun parseAddSub(): BigDecimal {
            val first = parseMulDiv()
            var acc = if (first.isBarePercent) first.value.divide(HUNDRED, DECIMAL_MC) else first.value

            while (true) {
                skipWhitespace()
                val op = peek()
                if (op != '+' && op != '-') break
                pos++
                val rhs = parseMulDiv()
                acc = if (rhs.isBarePercent) {
                    val ratio = rhs.value.divide(HUNDRED, DECIMAL_MC)
                    val factor = if (op == '+') BigDecimal.ONE.add(ratio, DECIMAL_MC)
                    else BigDecimal.ONE.subtract(ratio, DECIMAL_MC)
                    acc.multiply(factor, DECIMAL_MC)
                } else {
                    if (op == '+') acc.add(rhs.value, DECIMAL_MC)
                    else acc.subtract(rhs.value, DECIMAL_MC)
                }
            }
            return acc
        }

        private fun parseMulDiv(): TermValue {
            val first = parseUnary()
            skipWhitespace()
            val nextOp = peek()
            if (nextOp != '*' && nextOp != '/') {
                return first
            }

            var acc = if (first.isBarePercent) first.value.divide(HUNDRED, DECIMAL_MC) else first.value
            while (true) {
                skipWhitespace()
                val op = peek()
                if (op != '*' && op != '/') break
                pos++
                val rhs = parseUnary()
                val rhsVal = if (rhs.isBarePercent) rhs.value.divide(HUNDRED, DECIMAL_MC) else rhs.value
                acc = if (op == '*') {
                    acc.multiply(rhsVal, DECIMAL_MC)
                } else {
                    if (rhsVal.compareTo(BigDecimal.ZERO) == 0) {
                        throw ArithmeticException("Division by zero")
                    }
                    acc.divide(rhsVal, DECIMAL_MC)
                }
            }
            return TermValue(acc, isBarePercent = false)
        }

        private fun parseUnary(): TermValue {
            skipWhitespace()
            return when (peek()) {
                '+' -> {
                    pos++
                    parseUnary()
                }
                '-' -> {
                    pos++
                    val u = parseUnary()
                    TermValue(u.value.negate(), u.isBarePercent)
                }
                else -> parsePostfix()
            }
        }

        private fun parsePostfix(): TermValue {
            val base = parsePrimary()
            skipWhitespace()
            return if (peek() == '%') {
                pos++
                TermValue(base.value, isBarePercent = true)
            } else {
                base
            }
        }

        private fun parsePrimary(): TermValue {
            skipWhitespace()
            if (peek() == '(') {
                pos++
                val inner = parseAddSub()
                skipWhitespace()
                if (peek() != ')') {
                    throw IllegalArgumentException("Unclosed parenthesis")
                }
                pos++
                return TermValue(inner, isBarePercent = false)
            }

            val start = pos
            var hasDot = false
            while (pos < expr.length) {
                val c = expr[pos]
                if (c.isDigit()) {
                    pos++
                } else if (c == '.' && !hasDot) {
                    hasDot = true
                    pos++
                } else {
                    break
                }
            }
            if (pos == start || (pos == start + 1 && expr[start] == '.')) {
                throw IllegalArgumentException("Expected number at position $start")
            }
            val numStr = expr.substring(start, pos)
            return TermValue(BigDecimal(numStr), isBarePercent = false)
        }

        private fun peek(): Char = if (pos < expr.length) expr[pos] else '\u0000'

        private fun skipWhitespace() {
            while (pos < expr.length && expr[pos].isWhitespace()) {
                pos++
            }
        }
    }
}
