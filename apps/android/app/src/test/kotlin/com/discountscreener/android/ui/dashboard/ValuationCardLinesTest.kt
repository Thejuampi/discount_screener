package com.discountscreener.android.ui.dashboard

import com.discountscreener.android.presentation.dashboard.presentValuationJudgment
import com.discountscreener.core.engine.ValuationJudgmentPolicy
import com.discountscreener.core.engine.ValuationJudgmentReason
import com.discountscreener.core.engine.ValuationJudgmentStatus
import com.discountscreener.core.model.AnchorRelation
import com.discountscreener.core.model.ConfidenceBand
import com.discountscreener.core.model.ExternalSignalStatus
import com.discountscreener.core.model.HonestyKnob
import com.discountscreener.core.model.HonestyTaggedKnob
import com.discountscreener.core.model.ImpliedStretch
import com.discountscreener.core.model.ProjectedValuationJudgment
import com.discountscreener.core.model.QualificationStatus
import com.discountscreener.core.model.StreetImpliedView
import com.discountscreener.core.model.SymbolDetail
import com.discountscreener.core.model.ValuationHonesty
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

/**
 * The valuation card once printed the price and both series once per bent input, because the
 * blocks sat inside the knob loop and no test can read a composable. The card content is a list
 * now, so these tests hold the shape the reader sees.
 *
 * The knob count is the axis that hid the bug: with one bent input the repeat is invisible. Every
 * case here runs over the whole matrix.
 */
class ValuationCardLinesTest {

    @Test
    fun no_line_repeats_on_any_card() {
        var repeats = cards().mapValues { (_, lines) ->
            lines.map { it.text }.groupingBy { it }.eachCount().filterValues { it > 1 }.keys.sorted()
        }.filterValues { it.isNotEmpty() }

        assertEquals(emptyMap<String, List<String>>(), repeats)
    }

    @Test
    fun the_price_prints_once_on_any_card() {
        var prices = cards().mapValues { (_, lines) ->
            lines.count { it.role == ValuationLineRole.Price }
        }

        assertEquals(cards().keys.associateWith { 1 }, prices)
    }

    @Test
    fun no_series_prints_twice_on_any_card() {
        var extras = cards().mapValues { (_, lines) ->
            var texts = lines.filter { it.role == ValuationLineRole.Series }.map { it.text }
            texts.size - texts.distinct().size
        }

        assertEquals(cards().keys.associateWith { 0 }, extras)
    }

    @Test
    fun one_knob_note_prints_per_bent_input() {
        var notes = cards().mapValues { (_, lines) ->
            lines.count { it.role == ValuationLineRole.KnobNote }
        }

        assertEquals(
            mapOf("no knob" to 0, "one knob" to 1, "three knobs" to 3, "no street" to 0),
            notes,
        )
    }

    @Test
    fun three_bent_inputs_read_as_three_notes_over_one_series_block() {
        var lines = valuationCardLines(detail, presentValuationJudgment(judgment(KNOBS)))

        assertEquals(
            listOf(
                "Analyst range $47.0 / $60.0 / $71.5",
                "FCFF DCF $193 / $426.33 / $955",
                "Stable cash margin: 26.48% → 4.66% (-2182 bps).",
                "Near-term growth: 12.07% → -4.09% (-1616 bps).",
                "Discount rate: 6.75% → 16.65% (+990 bps).",
            ),
            lines
                .filter {
                    it.role == ValuationLineRole.KnobNote || it.role == ValuationLineRole.Series
                }
                .map { it.text },
        )
    }

    @Test
    fun tmus_aligned_card_does_not_show_unused_adjustments_or_repeat_the_model_value() {
        val base = judgment(KNOBS)
        val aligned = base.copy(
            status = ValuationJudgmentStatus.Street,
            relation = AnchorRelation.SingleSource,
            primaryCents = 22_000L,
            reasonCodes = listOf(ValuationJudgmentReason.StreetPrimary),
            identityBearCents = 10_300L,
            identityBaseCents = 21_796L,
            identityBullCents = 28_200L,
            streetLowCents = 16_900L,
            streetBaseCents = 22_000L,
            streetHighCents = 29_600L,
            lastPriceCents = 17_362L,
            horizonPriceCents = 21_796L,
            cashIdentityCents = 21_796L,
            streetImplied = requireNotNull(base.streetImplied).copy(
                streetBaseCents = 22_000L,
                honestBaseCents = 21_796L,
                impliedBaseCents = 21_796L,
                winningHonestBps = 810,
                winningImpliedBps = 810,
                winningDeltaBps = 0,
                winningStretch = ImpliedStretch.Modest,
                aligned = true,
                knobs = listOf(
                    KNOBS[0].copy(honestBps = 1500, impliedBps = 1696),
                    KNOBS[1].copy(honestBps = 362, impliedBps = 376),
                    KNOBS[2].copy(honestBps = 810, impliedBps = 807),
                ),
            ),
        )

        val lines = card(aligned)
        assertEquals(
            listOf(
                "Price now $173.62",
                "Analyst range $169 / $220 / $296",
                "FCFF DCF $103 / $217.96 / $282",
                "Model and analyst estimates are close. No adjustment applied.",
                "Reference only. Not in the score.",
            ),
            lines.filter { it.role != ValuationLineRole.Title && it.role != ValuationLineRole.Gap }
                .map { it.text },
        )
        assertFalse(lines.any { it.role in setOf(ValuationLineRole.BentAnchor, ValuationLineRole.KnobNote) })
    }

    @Test
    fun unreachable_adjustment_does_not_publish_its_search_bound_as_a_scenario() {
        val base = judgment(KNOBS.takeLast(1))
        val projected = base.copy(
            streetImplied = requireNotNull(base.streetImplied).copy(
                winningStretch = ImpliedStretch.Unreachable,
                knobs = listOf(KNOBS.last().copy(reachable = false, stretch = ImpliedStretch.Unreachable)),
            ),
        )

        val lines = card(projected)
        assertEquals(
            "Discount rate: 6.75%; analyst target out of reach for this input.",
            lines.single { it.role == ValuationLineRole.KnobNote }.text,
        )
        assertFalse(lines.any { it.role == ValuationLineRole.BentAnchor })
    }

    @Test
    fun a_distinct_model_forecast_still_prints() {
        val base = judgment(emptyList()).copy(horizonPriceCents = 42_634L, cashIdentityCents = 42_633L)
        assertEquals(listOf("Our price $426.34"), card(base).filter { it.role == ValuationLineRole.OwnModel }.map { it.text })
    }

    private fun cards(): Map<String, List<ValuationCardLine>> = mapOf(
        "no knob" to card(judgment(emptyList())),
        "one knob" to card(judgment(KNOBS.take(1))),
        "three knobs" to card(judgment(KNOBS)),
        "no street" to card(withoutStreet()),
    )

    private fun card(judgment: ProjectedValuationJudgment): List<ValuationCardLine> =
        valuationCardLines(detail, presentValuationJudgment(judgment))

    private fun withoutStreet() = judgment(emptyList()).copy(
        status = ValuationJudgmentStatus.Identity,
        relation = AnchorRelation.SingleSource,
        reasonCodes = listOf(ValuationJudgmentReason.IncompleteStreet),
        streetLowCents = null,
        streetBaseCents = null,
        streetHighCents = null,
        streetImplied = null,
    )

    private fun judgment(knobs: List<HonestyTaggedKnob>) = ProjectedValuationJudgment(
        status = ValuationJudgmentStatus.Disputed,
        relation = AnchorRelation.Disputed,
        primaryCents = 6_000L,
        reasonCodes = listOf(ValuationJudgmentReason.DisputedGap),
        policyVersion = ValuationJudgmentPolicy.POLICY_VERSION,
        identityModelLabel = "FCFF DCF",
        identityBearCents = 19_300L,
        identityBaseCents = 42_633L,
        identityBullCents = 95_500L,
        streetLowCents = 4_700L,
        streetBaseCents = 6_000L,
        streetHighCents = 7_150L,
        lastPriceCents = 4_424L,
        honestyMode = ValuationHonesty.NonHonest,
        streetImplied = StreetImpliedView(
            streetBaseCents = 6_000L,
            honestBaseCents = 42_633L,
            impliedBaseCents = 6_000L,
            winningKnob = HonestyKnob.DiscountRate,
            winningHonestBps = 675,
            winningImpliedBps = 1_665,
            winningDeltaBps = 990,
            winningStretch = ImpliedStretch.Absurd,
            aligned = false,
            knobs = knobs,
            policyVersion = "street-implied-honesty/3",
        ),
    )

    private val detail = SymbolDetail(
        symbol = "LVS",
        profitable = true,
        marketPriceCents = 4_424L,
        intrinsicValueCents = 6_000L,
        gapBps = 3_562,
        minimumGapBps = 1_000,
        qualification = QualificationStatus.Qualified,
        externalStatus = ExternalSignalStatus.Supportive,
        externalSignalMaxAgeSeconds = 86_400,
        confidence = ConfidenceBand.High,
        lastSequence = 1,
        updateCount = 1,
        isWatched = false,
    )

    private companion object {
        const val STABLE_MARGIN_NOTE =
            "stable FCFF margin 2648 bps honest. Street needs 466 bps (delta -2182, Absurd). " +
                "This input is not honest."
        const val NEAR_TERM_GROWTH_NOTE =
            "near-term growth 1207 bps honest. Street needs -409 bps (delta -1616, Absurd). " +
                "This input is not honest."
        const val DISCOUNT_RATE_NOTE =
            "discount rate 675 bps honest. Street needs 1665 bps (delta 990, Absurd). " +
                "This input is not honest."

        val KNOBS = listOf(
            HonestyTaggedKnob(
                knob = HonestyKnob.StableMargin,
                honesty = ValuationHonesty.NonHonest,
                honestBps = 2_648,
                impliedBps = 466,
                impliedCents = 6_000L,
                reachable = true,
                note = STABLE_MARGIN_NOTE,
            ),
            HonestyTaggedKnob(
                knob = HonestyKnob.NearTermGrowth,
                honesty = ValuationHonesty.NonHonest,
                honestBps = 1_207,
                impliedBps = -409,
                impliedCents = 6_000L,
                reachable = true,
                note = NEAR_TERM_GROWTH_NOTE,
            ),
            HonestyTaggedKnob(
                knob = HonestyKnob.DiscountRate,
                honesty = ValuationHonesty.NonHonest,
                honestBps = 675,
                impliedBps = 1_665,
                impliedCents = 6_000L,
                reachable = true,
                note = DISCOUNT_RATE_NOTE,
            ),
        )
    }
}
