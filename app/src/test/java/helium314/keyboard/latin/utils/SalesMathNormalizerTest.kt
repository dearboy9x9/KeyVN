// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.latin.utils

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Comprehensive unit test suite (48 test cases) for Vietnamese natural-language sales math
 * across 7 industries, shorthand/duration normalization, BigDecimal commercial accuracy,
 * Live Recalc, and anti-false-positive guards.
 */
class SalesMathNormalizerTest {

    // -------------------------------------------------------------------------
    // 0. Original screenshot bug & dictionary coverage
    // -------------------------------------------------------------------------

    @Test
    fun originalScreenshotRegressionTwoHoursTimes120k() {
        val result = MathEvaluator.evaluateResultFromTextBeforeEquals("Của em hôm nay hết 2 tiếng x 120k")
        assertNotNull(result)
        assertEquals("240.000", result!!.formatted)
        assertEquals("240000", result.rawNumber)
    }

    @Test
    fun dictionaryContainsAtLeast150VietnameseSalesTerms() {
        assertTrue(
            "Expected >= 150 sales terms, got ${SalesMathNormalizer.KNOWN_SALES_UNITS_AND_LABELS.size}",
            SalesMathNormalizer.KNOWN_SALES_UNITS_AND_LABELS.size >= 150
        )
    }

    // -------------------------------------------------------------------------
    // 1. Sports / Hourly Services / Teaching
    // -------------------------------------------------------------------------

    @Test
    fun sportsTwoAndHalfHoursTiengRuoi() {
        assertEquals("250.000", MathEvaluator.evaluateFromTextBeforeEquals("2 tiếng rưỡi x 100k"))
        assertEquals("250.000", MathEvaluator.evaluateFromTextBeforeEquals("2 giờ rưỡi x 100k"))
        assertEquals("250.000", MathEvaluator.evaluateFromTextBeforeEquals("2 tieng ruoi x 100k"))
    }

    @Test
    fun sportsDuration1h30PlusDrinks() {
        assertEquals("210.000", MathEvaluator.evaluateFromTextBeforeEquals("1h30 x 120k + 2 nước x 15k"))
    }

    @Test
    fun sportsDuration2h30AndTieng30() {
        assertEquals("300.000", MathEvaluator.evaluateFromTextBeforeEquals("2h30 x 120k"))
        assertEquals("300.000", MathEvaluator.evaluateFromTextBeforeEquals("2 tiếng 30 x 120k"))
    }

    @Test
    fun sportsDuration1h15And1h45() {
        assertEquals("150.000", MathEvaluator.evaluateFromTextBeforeEquals("1 tiếng 15 x 120k"))
        assertEquals("150.000", MathEvaluator.evaluateFromTextBeforeEquals("1h15 x 120k"))
        assertEquals("210.000", MathEvaluator.evaluateFromTextBeforeEquals("1 tiếng 45 x 120k"))
        assertEquals("210.000", MathEvaluator.evaluateFromTextBeforeEquals("1h45 x 120k"))
    }

    @Test
    fun sportsExactFractionDuration1h20() {
        assertEquals("160.000", MathEvaluator.evaluateFromTextBeforeEquals("1h20 x 120k"))
    }

    @Test
    fun sportsThreeShiftsCa() {
        assertEquals("600.000", MathEvaluator.evaluateFromTextBeforeEquals("3 ca x 200k"))
    }

    @Test
    fun sportsSixTeachingSessionsBuoi() {
        assertEquals("900.000", MathEvaluator.evaluateFromTextBeforeEquals("6 buổi x 150k"))
    }

    @Test
    fun sportsPerHourPriceAnnotationAndOperators() {
        assertEquals("240.000", MathEvaluator.evaluateFromTextBeforeEquals("2 tiếng x 120k/h"))
        assertEquals("240.000", MathEvaluator.evaluateFromTextBeforeEquals("2 tiếng nhân 120k"))
        assertEquals("240.000", MathEvaluator.evaluateFromTextBeforeEquals("2 tiếng @ 120k"))
    }

    @Test
    fun sportsShuttlecocksAndRacketStringing() {
        assertEquals("700.000", MathEvaluator.evaluateFromTextBeforeEquals("2 ống cầu giá 260k + căng vợt 180k"))
        assertEquals("700.000", MathEvaluator.evaluateFromTextBeforeEquals("2 ong cau gia 260k + cang vot 180k"))
    }

    // -------------------------------------------------------------------------
    // 2. Retail / Fashion / Groceries
    // -------------------------------------------------------------------------

    @Test
    fun retailShirtsPantsAndShipping() {
        assertEquals(
            "975.000",
            MathEvaluator.evaluateFromTextBeforeEquals("3 áo phông x 150k + 2 quần x 250k + ship 25k")
        )
    }

    @Test
    fun retailLongMultiItemBillOver50Chars() {
        assertEquals(
            "1.775.000",
            MathEvaluator.evaluateFromTextBeforeEquals(
                "Của em hôm nay hết 3 áo phông x 150k + 2 quần x 250k + 2 đôi giày x 400k + ship 25k"
            )
        )
    }

    @Test
    fun retailBoxesCombosAndCompoundK5() {
        assertEquals("1.350.000", MathEvaluator.evaluateFromTextBeforeEquals("5 hộp x 270k"))
        assertEquals("385.000", MathEvaluator.evaluateFromTextBeforeEquals("2 combo x 180k + ship 25k"))
        assertEquals("301.000", MathEvaluator.evaluateFromTextBeforeEquals("2 cái x 150k5"))
    }

    // -------------------------------------------------------------------------
    // 3. F&B / Food / Weights & Measures
    // -------------------------------------------------------------------------

    @Test
    fun fnbCompoundWeight2kg5Shrimp() {
        assertEquals("800.000", MathEvaluator.evaluateFromTextBeforeEquals("2kg5 tôm x 320k"))
    }

    @Test
    fun fnbMilkTeaThreeWordItemLabel() {
        assertEquals("70.000", MathEvaluator.evaluateFromTextBeforeEquals("2 ly trà sữa x 35k"))
        assertEquals("85.000", MathEvaluator.evaluateFromTextBeforeEquals("Bill: 2 ly trà sữa x 35k + ship 15k"))
    }

    @Test
    fun fnbDecimalWeightAndHalfKilo() {
        assertEquals("450.000", MathEvaluator.evaluateFromTextBeforeEquals("2.5kg x 180k"))
        assertEquals("375.000", MathEvaluator.evaluateFromTextBeforeEquals("2 cân rưỡi x 150k"))
    }

    @Test
    fun fnbDecimalCommaHoursAndMeals() {
        assertEquals("180.000", MathEvaluator.evaluateFromTextBeforeEquals("1,5 tiếng x 120k"))
        assertEquals("525.000", MathEvaluator.evaluateFromTextBeforeEquals("3 suất x 150k + 3 bia x 25k"))
    }

    // -------------------------------------------------------------------------
    // 4. Hospitality / Homestay / Car Rental / Travel
    // -------------------------------------------------------------------------

    @Test
    fun hospitalityRoomNumberIgnoredWithDepositDeduction() {
        assertEquals(
            "2.300.000",
            MathEvaluator.evaluateFromTextBeforeEquals("Phòng 2411, 2 đêm x 1,4tr - cọc 500k")
        )
    }

    @Test
    fun hospitalityDepositWordOperatorsDaCocAndCoc() {
        assertEquals(
            "2.300.000",
            MathEvaluator.evaluateFromTextBeforeEquals("Phòng 2411, 2 đêm x 1,4tr đã cọc 500k")
        )
        assertEquals(
            "2.300.000",
            MathEvaluator.evaluateFromTextBeforeEquals("2 đêm x 1tr4 cọc 500k")
        )
    }

    @Test
    fun hospitalityMultiFactorRoomsNightsRate() {
        assertEquals("4.800.000", MathEvaluator.evaluateFromTextBeforeEquals("3 phòng x 2 đêm x 800k"))
    }

    @Test
    fun hospitalitySplitBillChiaNguoi() {
        assertEquals("300.000", MathEvaluator.evaluateFromTextBeforeEquals("1tr2 chia 4 người"))
    }

    @Test
    fun hospitalitySurchargeAndRoomDashSeparator() {
        assertEquals("2.850.000", MathEvaluator.evaluateFromTextBeforeEquals("2 đêm x 1,4tr/đêm + phụ thu 50k"))
        assertEquals("2.800.000", MathEvaluator.evaluateFromTextBeforeEquals("Phòng 2411 - 2 đêm x 1,4tr"))
    }

    // -------------------------------------------------------------------------
    // 5. Construction / Interior / Real Estate
    // -------------------------------------------------------------------------

    @Test
    fun constructionSquareMeters55m2NeverSplitsDigit2() {
        assertEquals("660.000.000", MathEvaluator.evaluateFromTextBeforeEquals("55m2 x 12tr"))
        assertEquals("660.000.000", MathEvaluator.evaluateFromTextBeforeEquals("55m² x 12tr"))
        assertEquals("660.000.000", MathEvaluator.evaluateFromTextBeforeEquals("55 m2 x 12tr/m2"))
    }

    @Test
    fun constructionMetersNotConfusedWithMillion() {
        assertEquals("160", MathEvaluator.evaluateFromTextBeforeEquals("10m x 16m"))
    }

    @Test
    fun constructionCompoundMeter1m5() {
        assertEquals("300.000", MathEvaluator.evaluateFromTextBeforeEquals("1m5 x 200k"))
    }

    @Test
    fun constructionAreaPlusLaborCost() {
        assertEquals("6.625.000", MathEvaluator.evaluateFromTextBeforeEquals("12,5m2 x 450k + công thợ 1tr"))
    }

    @Test
    fun constructionCubicMeters10m3NeverSplitsDigit3() {
        assertEquals("4.500.000", MathEvaluator.evaluateFromTextBeforeEquals("10m3 x 450k"))
    }

    @Test
    fun realEstateBillionCompound1ty2() {
        assertEquals("2.400.000.000", MathEvaluator.evaluateFromTextBeforeEquals("2 nền x 1tỷ2"))
    }

    // -------------------------------------------------------------------------
    // 6. Currency / Forex / Gold / P2P / Commercial % & VAT / BigDecimal
    // -------------------------------------------------------------------------

    @Test
    fun forexChineseYuanTeConversion() {
        assertEquals("1.825.000", MathEvaluator.evaluateFromTextBeforeEquals("500 tệ x 3650"))
    }

    @Test
    fun p2pUsdtWithVietnameseThousandDotRate() {
        assertEquals("25.850.000", MathEvaluator.evaluateFromTextBeforeEquals("1000 usdt x 25.850"))
        assertEquals("25.850.000", MathEvaluator.evaluateFromTextBeforeEquals("$1000 x 25.850"))
    }

    @Test
    fun goldChiWithCompoundAndDecimalMillion() {
        assertEquals("23.000.000", MathEvaluator.evaluateFromTextBeforeEquals("2,5 chỉ x 9tr2"))
        assertEquals("23.000.000", MathEvaluator.evaluateFromTextBeforeEquals("2,5 chỉ x 9,2tr"))
    }

    @Test
    fun commercialDiscountGiamCkChietKhau() {
        assertEquals("450.000", MathEvaluator.evaluateFromTextBeforeEquals("500k giảm 10%"))
        assertEquals("450.000", MathEvaluator.evaluateFromTextBeforeEquals("500k ck 10%"))
        assertEquals("425.000", MathEvaluator.evaluateFromTextBeforeEquals("500k chiết khấu 15%"))
        assertEquals("450.000", MathEvaluator.evaluateFromTextBeforeEquals("500k - giảm 10%"))
        assertEquals("450.000", MathEvaluator.evaluateFromTextBeforeEquals("500k giảm giá 50k"))
    }

    @Test
    fun commercialVatAdditionBothWordOrders() {
        assertEquals("1.080.000", MathEvaluator.evaluateFromTextBeforeEquals("1tr + VAT 8%"))
        assertEquals("1.080.000", MathEvaluator.evaluateFromTextBeforeEquals("1tr + 8% VAT"))
    }

    @Test
    fun commercialParenthesizedDiscount() {
        assertEquals("425.000", MathEvaluator.evaluateFromTextBeforeEquals("(200k + 300k) giảm 15%"))
    }

    @Test
    fun bigDecimalCommercialPrecisionNoFloatDrift() {
        assertEquals("2.800.000", MathEvaluator.evaluateFromTextBeforeEquals("2 * 1.4tr"))
        assertEquals("2.350.000", MathEvaluator.evaluateFromTextBeforeEquals("2tr35 + 0"))
        assertEquals("1.700.000", MathEvaluator.evaluateFromTextBeforeEquals("1,200,000 + 500,000"))
        assertEquals("240.000", MathEvaluator.evaluateFromTextBeforeEquals("2 tiếng x 120 nghìn"))
        assertEquals("3.000.000", MathEvaluator.evaluateFromTextBeforeEquals("2 x 1 triệu rưỡi"))
    }

    // -------------------------------------------------------------------------
    // 7. Clause Boundaries & Anti-False-Positive Negative Guards
    // -------------------------------------------------------------------------

    @Test
    fun ignoresShortDateBeforeClauseIntro() {
        assertEquals("240.000", MathEvaluator.evaluateFromTextBeforeEquals("Hôm nay 30/12 hết 2 tiếng x 120k"))
    }

    @Test
    fun ignoresFullDateBeforeSemicolon() {
        assertEquals("240.000", MathEvaluator.evaluateFromTextBeforeEquals("Ngày 30-12-2026; 2 tiếng x 120k"))
    }

    @Test
    fun ignoresClockTime19h30BeforeComma() {
        assertEquals("240.000", MathEvaluator.evaluateFromTextBeforeEquals("Hẹn lúc 19h30, 2 tiếng x 120k"))
        assertEquals("240.000", MathEvaluator.evaluateFromTextBeforeEquals("Hẹn lúc 19:30, 2 tiếng x 120k"))
    }

    @Test
    fun ignoresOrderHashtagAndIntroPhrases() {
        assertEquals("240.000", MathEvaluator.evaluateFromTextBeforeEquals("Đơn #102: 2 tiếng x 120k"))
        assertEquals("240.000", MathEvaluator.evaluateFromTextBeforeEquals("Thành tiền 2 tiếng x 120k"))
        assertEquals("240.000", MathEvaluator.evaluateFromTextBeforeEquals("- 2 tiếng x 120k"))
        assertEquals("240.000", MathEvaluator.evaluateFromTextBeforeEquals("Tổng giá 120k + 120k"))
    }

    @Test
    fun rejectsPhoneNumbers() {
        assertNull(MathEvaluator.evaluateFromTextBeforeEquals("SĐT 0988365691"))
        assertNull(MathEvaluator.evaluateFromTextBeforeEquals("0988.365.691"))
    }

    @Test
    fun rejectsStandaloneRoomAndOrderIds() {
        assertNull(MathEvaluator.evaluateFromTextBeforeEquals("Phòng 2411"))
        assertNull(MathEvaluator.evaluateFromTextBeforeEquals("Đơn #102"))
        assertNull(MathEvaluator.evaluateFromTextBeforeEquals("P2411"))
    }

    @Test
    fun rejectsDanglingLeadingOperators() {
        assertNull(MathEvaluator.evaluateFromTextBeforeEquals("x 120k"))
        assertNull(MathEvaluator.evaluateFromTextBeforeEquals("* 120k"))
        assertNull(MathEvaluator.evaluateFromTextBeforeEquals("/ 120k"))
        assertNull(MathEvaluator.evaluateFromTextBeforeEquals("+ 120k"))
        assertNull(MathEvaluator.evaluateFromTextBeforeEquals("giảm 10%"))
        assertNull(MathEvaluator.evaluateFromTextBeforeEquals("cọc 500k"))
        assertNull(MathEvaluator.evaluateFromTextBeforeEquals("giá 150k"))
    }

    @Test
    fun rejectsStandaloneDatesClockTimesUnitsAndEmails() {
        assertNull(MathEvaluator.evaluateFromTextBeforeEquals("Hôm nay 30/12"))
        assertNull(MathEvaluator.evaluateFromTextBeforeEquals("30-12-2026"))
        assertNull(MathEvaluator.evaluateFromTextBeforeEquals("Hẹn lúc 19h30"))
        assertNull(MathEvaluator.evaluateFromTextBeforeEquals("Hẹn lúc 19:30"))
        assertNull(MathEvaluator.evaluateFromTextBeforeEquals("2 tiếng"))
        assertNull(MathEvaluator.evaluateFromTextBeforeEquals("user@example.com"))
    }

    @Test
    fun rejectsDivisionByZeroSafely() {
        assertNull(MathEvaluator.evaluateFromTextBeforeEquals("10/0"))
        assertNull(MathEvaluator.evaluateFromTextBeforeEquals("1tr2 chia 0 người"))
    }

    // -------------------------------------------------------------------------
    // 8. Live Recalc on Natural Vietnamese Sales Sentences
    // -------------------------------------------------------------------------

    @Test
    fun liveRecalcUpdatesOriginalScreenshotSentenceWhenEditingHours() {
        val plan = MathEvaluator.recalculateLine(
            "Của em hôm nay hết 3",
            " tiếng x 120k =240.000"
        )
        assertNotNull(plan)
        assertEquals("240.000", plan!!.oldTail)
        assertEquals("360.000", plan.newTail)
        assertEquals("360.000", plan.finalFormattedResult)
        assertEquals("360000", plan.finalRawResult)
    }

    @Test
    fun liveRecalcUpdatesHomestayRateInsideNaturalSentence() {
        val plan = MathEvaluator.recalculateLine(
            "Phòng 2411, 2 đêm x 1,5",
            "tr - cọc 500k =2.300.000"
        )
        assertNotNull(plan)
        assertEquals("2.300.000", plan!!.oldTail)
        assertEquals("2.500.000", plan.newTail)
        assertEquals("2500000", plan.finalRawResult)
    }

    @Test
    fun liveRecalcIgnoresEditsToProseOrRoomNumberBeforeExpression() {
        assertNull(
            MathEvaluator.recalculateLine(
                "Của anh",
                " hôm nay hết 2 tiếng x 120k =240.000"
            )
        )
        assertNull(
            MathEvaluator.recalculateLine(
                "Phòng 2412",
                ", 2 đêm x 1,4tr - cọc 500k =2.300.000"
            )
        )
    }

    // -------------------------------------------------------------------------
    // 9. Product Codes Containing Numbers & Glued "<Number><Unit>" (v1.11.1)
    // -------------------------------------------------------------------------

    @Test
    fun bug1ProductCode66uIgnoredInQuantityBeforeMultiply() {
        assertEquals(
            "390.000",
            MathEvaluator.evaluateFromTextBeforeEquals("2 cước 66u x 180k + 30 gen x 1000")
        )
    }

    @Test
    fun bug2PrefixProductCode66uAndGluedUnit30gen() {
        assertEquals(
            "390.000",
            MathEvaluator.evaluateFromTextBeforeEquals("Cước 66u 2 sợi x 180k + 30gen x 1000")
        )
        assertEquals(
            "390.000",
            MathEvaluator.evaluateFromTextBeforeEquals("Cước 66u 2sợi x 180k + 30gen x 1000")
        )
    }

    @Test
    fun combinedBug1AndBug2ProductCodeWithGluedUnit() {
        assertEquals(
            "390.000",
            MathEvaluator.evaluateFromTextBeforeEquals("2 cước 66u x 180k + 30gen x 1000")
        )
    }

    @Test
    fun gluedUnits2SoiAnd30genAtOperandPositions() {
        assertEquals(
            "390.000",
            MathEvaluator.evaluateFromTextBeforeEquals("2sợi x 180k + 30gen x 1000")
        )
    }

    @Test
    fun gluedUnit5LyTraSuaWithTrailingItemWords() {
        assertEquals("175.000", MathEvaluator.evaluateFromTextBeforeEquals("5ly trà sữa x 35k"))
        assertEquals("175.000", MathEvaluator.evaluateFromTextBeforeEquals("Hôm nay hết 5ly trà sữa x 35k"))
    }

    @Test
    fun gluedUnitsAcrossMultipleIndustries() {
        assertEquals(
            "280.000",
            MathEvaluator.evaluateFromTextBeforeEquals("3cái x 50k + 4lon x 20k + 10tờ x 5k")
        )
        assertEquals("2.800.000", MathEvaluator.evaluateFromTextBeforeEquals("2đêm x 1,4tr"))
        assertEquals(
            "4.450.000",
            MathEvaluator.evaluateFromTextBeforeEquals("3suất x 150k + 2vợt x 2tr")
        )
    }

    @Test
    fun productCodeNumericBeer333() {
        assertEquals("700.000", MathEvaluator.evaluateFromTextBeforeEquals("2 thùng bia 333 x 350k"))
    }

    @Test
    fun productCodePhoneModel16Pro() {
        assertEquals("50.000.000", MathEvaluator.evaluateFromTextBeforeEquals("2 iphone 16 pro x 25tr"))
        assertEquals("50.000.000", MathEvaluator.evaluateFromTextBeforeEquals("2 iphone 16 x 25tr"))
    }

    @Test
    fun productCodeRacket100zzAnd65tiAndAlphaNum() {
        assertEquals("12.000.000", MathEvaluator.evaluateFromTextBeforeEquals("3 vợt 100zz x 4tr"))
        assertEquals("360.000", MathEvaluator.evaluateFromTextBeforeEquals("2 cước 65ti x 180k"))
        assertEquals("8.000.000", MathEvaluator.evaluateFromTextBeforeEquals("2 vợt AX100 x 4tr"))
    }

    @Test
    fun productCodeShuttleSpeed77() {
        assertEquals("1.300.000", MathEvaluator.evaluateFromTextBeforeEquals("5 ống cầu 77 x 260k"))
    }

    @Test
    fun productCodeClothingSize42() {
        assertEquals("600.000", MathEvaluator.evaluateFromTextBeforeEquals("3 áo size 42 x 200k"))
    }

    @Test
    fun prefixIdentifierCourtNumberBeforeQuantity() {
        assertEquals("240.000", MathEvaluator.evaluateFromTextBeforeEquals("Sân 3 2 tiếng x 120k"))
    }

    @Test
    fun tightenedUsdtSuffixStillWorksAtOperandPosition() {
        assertEquals("25.850.000", MathEvaluator.evaluateFromTextBeforeEquals("1000u x 25.850"))
        assertEquals("25.850.000", MathEvaluator.evaluateFromTextBeforeEquals("1000 usdt x 25.850"))
        assertEquals("25.850.000", MathEvaluator.evaluateFromTextBeforeEquals("1000u usdt x 25.850"))
    }

    @Test
    fun mandatoryRegressionMatrixAfterProductCodeRules() {
        assertEquals("800.000", MathEvaluator.evaluateFromTextBeforeEquals("2kg5 tôm x 320k"))
        assertEquals("660.000.000", MathEvaluator.evaluateFromTextBeforeEquals("55m2 x 12tr"))
        assertEquals("180.000", MathEvaluator.evaluateFromTextBeforeEquals("1h30 x 120k"))
        assertEquals(
            "2.300.000",
            MathEvaluator.evaluateFromTextBeforeEquals("Phòng 2411, 2 đêm x 1,4tr - cọc 500k")
        )
        assertEquals("4.800.000", MathEvaluator.evaluateFromTextBeforeEquals("3 phòng x 2 đêm x 800k"))
        assertEquals(
            "240.000",
            MathEvaluator.evaluateFromTextBeforeEquals("Hôm nay 30/12 hết 2 tiếng x 120k")
        )
    }

    @Test
    fun rejectsProductCodeWithoutQuantityAndStandaloneGluedUnit() {
        assertNull(MathEvaluator.evaluateFromTextBeforeEquals("Cước 66u x 180k"))
        assertNull(MathEvaluator.evaluateFromTextBeforeEquals("30gen"))
        assertNull(MathEvaluator.evaluateFromTextBeforeEquals("1000u"))
    }

    @Test
    fun liveRecalcWorksWithProductCodesAndGluedUnits() {
        val plan = MathEvaluator.recalculateLine(
            "3",
            " cước 66u x 180k + 30gen x 1000 =390.000"
        )
        assertNotNull(plan)
        assertEquals("390.000", plan!!.oldTail)
        assertEquals("570.000", plan.newTail)
        assertEquals("570000", plan.finalRawResult)

        // Editing product code before actual quantity must NOT trigger recalc
        assertNull(
            MathEvaluator.recalculateLine(
                "Cước 65ti",
                " 2 sợi x 180k + 30gen x 1000 =390.000"
            )
        )
    }

    // -------------------------------------------------------------------------
    // 10. Offline Latency Guard (< 1ms average per expression)
    // -------------------------------------------------------------------------

    @Test
    fun offlineEvaluationLatencyUnderOneMillisecond() {
        val samples = listOf(
            "Của em hôm nay hết 2 tiếng x 120k",
            "3 áo phông x 150k + 2 quần x 250k + ship 25k",
            "Phòng 2411, 2 đêm x 1,4tr - cọc 500k",
            "12,5m2 x 450k + công thợ 1tr",
            "(200k + 300k) giảm 15%",
            "1h30 x 120k + 2 nước x 15k"
        )
        repeat(50) { samples.forEach { MathEvaluator.evaluateFromTextBeforeEquals(it) } }

        val iterations = 500
        val startNs = System.nanoTime()
        repeat(iterations) {
            for (s in samples) {
                assertNotNull(MathEvaluator.evaluateFromTextBeforeEquals(s))
            }
        }
        val elapsedMs = (System.nanoTime() - startNs) / 1_000_000.0
        val avgMs = elapsedMs / (iterations * samples.size)
        assertTrue("Expected avg latency < 1.0 ms, actual: $avgMs ms", avgMs < 1.0)
    }
}
