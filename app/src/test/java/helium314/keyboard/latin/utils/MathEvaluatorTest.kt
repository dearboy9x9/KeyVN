// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.latin.utils

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class MathEvaluatorTest {

    @Test
    fun basicArithmeticAndFormatting() {
        assertEquals("600.000", MathEvaluator.evaluateFromTextBeforeEquals("150k*4"))
        assertEquals("600.000", MathEvaluator.evaluateFromTextBeforeEquals("150K*4"))
        assertEquals("1.250.000", MathEvaluator.evaluateFromTextBeforeEquals("2.5tr/2"))
        assertEquals("1.250.000", MathEvaluator.evaluateFromTextBeforeEquals("2.5TR/2"))
        assertEquals("450.000", MathEvaluator.evaluateFromTextBeforeEquals("500000-10%"))
        assertEquals("550.000", MathEvaluator.evaluateFromTextBeforeEquals("500000+10%"))
        assertEquals("450.000", MathEvaluator.evaluateFromTextBeforeEquals("500k-10%"))
        assertEquals("150.000", MathEvaluator.evaluateFromTextBeforeEquals("150k"))
        assertEquals("2.500.000", MathEvaluator.evaluateFromTextBeforeEquals("2.5tr"))
    }

    @Test
    fun vietnameseFriendlyOperators() {
        assertEquals("200", MathEvaluator.evaluateFromTextBeforeEquals("10x20"))
        assertEquals("200", MathEvaluator.evaluateFromTextBeforeEquals("10×20"))
        assertEquals("200", MathEvaluator.evaluateFromTextBeforeEquals("10 X 20"))
        assertEquals("5", MathEvaluator.evaluateFromTextBeforeEquals("10:2"))
        assertEquals("5", MathEvaluator.evaluateFromTextBeforeEquals("10 : 2"))
        assertEquals("5", MathEvaluator.evaluateFromTextBeforeEquals("10÷2"))
        assertEquals("600.000", MathEvaluator.evaluateFromTextBeforeEquals("150kx4"))
        assertEquals("5", MathEvaluator.evaluateFromTextBeforeEquals("10000/2k"))
    }

    @Test
    fun decimalsParenthesesAndPrecedence() {
        assertEquals("3,33", MathEvaluator.evaluateFromTextBeforeEquals("10/3"))
        assertEquals("1,5", MathEvaluator.evaluateFromTextBeforeEquals("3/2"))
        assertEquals("900", MathEvaluator.evaluateFromTextBeforeEquals("(100+200)*3"))
        assertEquals("900", MathEvaluator.evaluateFromTextBeforeEquals("2*(500-10%)"))
        assertEquals("132", MathEvaluator.evaluateFromTextBeforeEquals("100+20%+10%"))
        assertEquals("20", MathEvaluator.evaluateFromTextBeforeEquals("200*10%"))
        assertEquals("0", MathEvaluator.evaluateFromTextBeforeEquals("5-5"))
    }

    @Test
    fun vietnameseThousandsAndChainedCalculations() {
        assertEquals("9.448", MathEvaluator.evaluateFromTextBeforeEquals("123+5869=5.992+ 3456"))
        assertEquals("9.448", MathEvaluator.evaluateFromTextBeforeEquals("5.992+3.456"))
        assertEquals("1.500.000", MathEvaluator.evaluateFromTextBeforeEquals("1.000.000+500.000"))
        assertEquals("3.561,99", MathEvaluator.evaluateFromTextBeforeEquals("3.461,99+100"))
        assertEquals("1.250.000", MathEvaluator.evaluateFromTextBeforeEquals("2.5tr/2"))
        assertEquals("3.000.000", MathEvaluator.evaluateFromTextBeforeEquals("1,5tr*2"))
        assertEquals("1", MathEvaluator.evaluateFromTextBeforeEquals("0.125*8"))
        assertNull(MathEvaluator.evaluateFromTextBeforeEquals("123+5869=5.992"))
    }

    @Test
    fun extractsFromProseAndIgnoresNonMath() {
        assertEquals("600.000", MathEvaluator.evaluateFromTextBeforeEquals("Tổng tiền 150k*4"))
        assertEquals("600.000", MathEvaluator.evaluateFromTextBeforeEquals("Tổng:150k*4"))
        assertEquals("10", MathEvaluator.evaluateFromTextBeforeEquals("Câu 1: 5+5"))
        assertEquals("10", MathEvaluator.evaluateFromTextBeforeEquals("Dòng 1 100\n5+5"))
        assertNull(MathEvaluator.evaluateFromTextBeforeEquals("a"))
        assertNull(MathEvaluator.evaluateFromTextBeforeEquals("x"))
        assertNull(MathEvaluator.evaluateFromTextBeforeEquals("123"))
        assertNull(MathEvaluator.evaluateFromTextBeforeEquals("-5"))
        assertNull(MathEvaluator.evaluateFromTextBeforeEquals("test50k"))
        assertNull(MathEvaluator.evaluateFromTextBeforeEquals("a1+2"))
        assertNull(MathEvaluator.evaluateFromTextBeforeEquals("10/0"))
        assertNull(MathEvaluator.evaluateFromTextBeforeEquals("((10+2"))
        assertNull(MathEvaluator.evaluateFromTextBeforeEquals("https://example.com/1+2"))
        assertNull(MathEvaluator.evaluateFromTextBeforeEquals("?id=1+2"))
        assertNull(MathEvaluator.evaluateFromTextBeforeEquals(""))
        assertNull(MathEvaluator.evaluateFromTextBeforeEquals(null))
    }

    @Test
    fun rawNumberNormalizationForAutoCopy() {
        val positive = MathEvaluator.evaluateResultFromTextBeforeEquals("150k*4")
        assertNotNull(positive)
        assertEquals("600.000", positive!!.formatted)
        assertEquals("600000", positive.rawNumber)

        val negative = MathEvaluator.evaluateResultFromTextBeforeEquals("100k-1.350.000")
        assertNotNull(negative)
        assertEquals("-1.250.000", negative!!.formatted)
        assertEquals("-1250000", negative.rawNumber)

        val decimal = MathEvaluator.evaluateResultFromTextBeforeEquals("10/3")
        assertNotNull(decimal)
        assertEquals("3,33", decimal!!.formatted)
        assertEquals("3.33", decimal.rawNumber)

        val negativeDecimal = MathEvaluator.evaluateResultFromTextBeforeEquals("-7/2")
        assertNotNull(negativeDecimal)
        assertEquals("-3,5", negativeDecimal!!.formatted)
        assertEquals("-3.5", negativeDecimal.rawNumber)

        val largeDecimal = MathEvaluator.evaluateResultFromTextBeforeEquals("3.461,99+100")
        assertNotNull(largeDecimal)
        assertEquals("3.561,99", largeDecimal!!.formatted)
        assertEquals("3561.99", largeDecimal.rawNumber)

        val zero = MathEvaluator.evaluateResultFromTextBeforeEquals("5-5")
        assertNotNull(zero)
        assertEquals("0", zero!!.formatted)
        assertEquals("0", zero.rawNumber)

        assertEquals("600000", MathEvaluator.toRawNumber("600.000"))
        assertEquals("-1250000", MathEvaluator.toRawNumber("-1.250.000"))
        assertEquals("3561.99", MathEvaluator.toRawNumber("3.561,99"))
        assertEquals("-3.33", MathEvaluator.toRawNumber("-3,33"))
    }

    @Test
    fun liveRecalcSingleAndMiddleCursorEdits() {
        // Edit 4 -> 5 right before '=' in "150k*5=600.000"
        val plan1 = MathEvaluator.recalculateLine("150k*5", "=600.000")
        assertNotNull(plan1)
        assertEquals(1, plan1!!.replaceStartInAfter)
        assertEquals("600.000", plan1.oldTail)
        assertEquals("750.000", plan1.newTail)
        assertEquals("750.000", plan1.finalFormattedResult)
        assertEquals("750000", plan1.finalRawResult)

        // Edit in the middle of LHS expression: "200|k*4=600.000"
        val planMid = MathEvaluator.recalculateLine("200", "k*4=600.000")
        assertNotNull(planMid)
        assertEquals(4, planMid!!.replaceStartInAfter)
        assertEquals("600.000", planMid.oldTail)
        assertEquals("800.000", planMid.newTail)
        assertEquals("800000", planMid.finalRawResult)

        // With prose before and currency suffix after
        val planProse = MathEvaluator.recalculateLine("Tổng tiền 150k*5", "=600.000 đồng")
        assertNotNull(planProse)
        assertEquals(1, planProse!!.replaceStartInAfter)
        assertEquals("600.000", planProse.oldTail)
        assertEquals("750.000", planProse.newTail)
        assertEquals("750000", planProse.finalRawResult)

        // Unchanged result should be a no-op
        assertNull(MathEvaluator.recalculateLine("150k*4", "=600.000"))

        // Vietnamese operators x and : with tr and %
        val planVn = MathEvaluator.recalculateLine("2tr:4", "=250.000")
        assertNotNull(planVn)
        assertEquals("500.000", planVn!!.newTail)
        assertEquals("500000", planVn.finalRawResult)
    }

    @Test
    fun liveRecalcChainedCalculations() {
        // 100+200=300+50=350 edited 200 -> 300 => 100+300=400+50=450
        val chain2 = MathEvaluator.recalculateLine("100+300", "=300+50=350")
        assertNotNull(chain2)
        assertEquals(1, chain2!!.replaceStartInAfter)
        assertEquals("300+50=350", chain2.oldTail)
        assertEquals("400+50=450", chain2.newTail)
        assertEquals("450", chain2.finalFormattedResult)
        assertEquals("450", chain2.finalRawResult)

        // 3-link chain: 100+300=300+50=350*2=700 -> 400+50=450*2=900
        val chain3 = MathEvaluator.recalculateLine("100+300", "=300+50=350*2=700")
        assertNotNull(chain3)
        assertEquals("300+50=350*2=700", chain3!!.oldTail)
        assertEquals("400+50=450*2=900", chain3.newTail)
        assertEquals("900", chain3.finalRawResult)

        // Editing earlier operand in a chained formula (cursor in middle of first LHS)
        val chainMid = MathEvaluator.recalculateLine("150", "+200=300+50=350")
        assertNotNull(chainMid)
        assertEquals(5, chainMid!!.replaceStartInAfter)
        assertEquals("300+50=350", chainMid.oldTail)
        assertEquals("350+50=400", chainMid.newTail)
        assertEquals("400", chainMid.finalRawResult)

        // Editing second link only: 100+200=300+80|=350
        val chainSecond = MathEvaluator.recalculateLine("100+200=300+80", "=350")
        assertNotNull(chainSecond)
        assertEquals(1, chainSecond!!.replaceStartInAfter)
        assertEquals("350", chainSecond.oldTail)
        assertEquals("380", chainSecond.newTail)
        assertEquals("380", chainSecond.finalRawResult)

        // Chained with Vietnamese unit and percentage
        val chainPercent = MathEvaluator.recalculateLine("150k*5", "=600.000-10%=540.000")
        assertNotNull(chainPercent)
        assertEquals("600.000-10%=540.000", chainPercent!!.oldTail)
        assertEquals("750.000-10%=675.000", chainPercent.newTail)
        assertEquals("675000", chainPercent.finalRawResult)

        // Separate independent equation on the same line must NOT be touched
        val independent = MathEvaluator.recalculateLine("10+25", "=30, 50+50=100")
        assertNotNull(independent)
        assertEquals("30", independent!!.oldTail)
        assertEquals("35", independent.newTail)
        assertEquals("35", independent.finalRawResult)
    }

    @Test
    fun liveRecalcIgnoresUrlsVariablesAndBrokenExpressions() {
        // Query strings / URLs
        assertNull(MathEvaluator.recalculateLine("?id", "=123"))
        assertNull(MathEvaluator.recalculateLine("https://example.com?id", "=123"))
        assertNull(MathEvaluator.recalculateLine("https://example.com/1+2", "=3"))
        assertNull(MathEvaluator.recalculateLine("foo?1+2", "=3"))
        assertNull(MathEvaluator.recalculateLine("a=1&2+3", "=5"))

        // Variable assignments & plain numbers
        assertNull(MathEvaluator.recalculateLine("a", "=5"))
        assertNull(MathEvaluator.recalculateLine("total", "=500"))
        assertNull(MathEvaluator.recalculateLine("123", "=456"))

        // Incomplete / syntax error formulas
        assertNull(MathEvaluator.recalculateLine("100+", "=300"))
        assertNull(MathEvaluator.recalculateLine("150k*", "=600.000"))
        assertNull(MathEvaluator.recalculateLine("((10+2", "=12"))
        assertNull(MathEvaluator.recalculateLine("10/0", "=5"))

        // Cursor outside formula (editing prose before formula or after result)
        assertNull(MathEvaluator.recalculateLine("Tổng cộng", " tiền 150k*5=600.000"))
        assertNull(MathEvaluator.recalculateLine("150k*5=600.000", ""))

        // Fast lookahead check
        assertTrue(MathEvaluator.hasEqualsOnCurrentLineAfterCursor("=600.000"))
        assertTrue(MathEvaluator.hasEqualsOnCurrentLineAfterCursor("+200=300\nnext"))
        assertFalse(MathEvaluator.hasEqualsOnCurrentLineAfterCursor("\n1+1=2"))
        assertFalse(MathEvaluator.hasEqualsOnCurrentLineAfterCursor("no equals here"))
        assertFalse(MathEvaluator.hasEqualsOnCurrentLineAfterCursor(""))
        assertFalse(MathEvaluator.hasEqualsOnCurrentLineAfterCursor(null))
    }
}
