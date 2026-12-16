package com.discountscreener.android.ui.dashboard

import com.discountscreener.android.presentation.dashboard.ValuationJudgmentUi
import com.discountscreener.core.model.SymbolDetail

/**
 * What each line of the valuation card is for. The role picks the style, so the card content stays
 * plain data a test can read.
 */
internal enum class ValuationLineRole {
    Title,
    Price,
    Caveat,
    Reason,
    Gap,
    HonestAnchor,
    BentAnchor,
    BentReason,
    KnobNote,
    Series,
    OwnModel,
    OwnModelNote,
}

internal data class ValuationCardLine(
    val text: String,
    val role: ValuationLineRole,
)

/**
 * Every line the valuation card prints, in order.
 *
 * The card used to build its text inside the composable, where nesting one block in another loop
 * repeated the price and both series once per bent input and no test could see it. The lines are a
 * list now, so [valuationCardLines] carries the ordering and the composable carries only style.
 */
internal fun valuationCardLines(
    detail: SymbolDetail,
    ui: ValuationJudgmentUi,
): List<ValuationCardLine> = buildList {
    add(ValuationCardLine("Valuation", ValuationLineRole.Title))
    var price = ui.lastPriceCents ?: detail.marketPriceCents.takeIf { it > 0L }
    if (price != null) {
        add(ValuationCardLine("${ui.lastPriceLabel} ${money(price)}", ValuationLineRole.Price))
    }
    judgmentReferenceLines(ui).forEach { line ->
        add(ValuationCardLine(line, ValuationLineRole.Series))
    }
    ui.caveatLines.forEach { line -> add(ValuationCardLine(line, ValuationLineRole.Caveat)) }
    modelReasonLines(ui).forEach { line -> add(ValuationCardLine(line, ValuationLineRole.Reason)) }
    ui.officialGapBps?.let { bps ->
        add(ValuationCardLine("Identity vs analyst $bps bps", ValuationLineRole.Gap))
    }
    val modelBaseInRange = ui.modelBaseCents != null && ui.modelBaseCents == ui.identityBaseCents
    honestyPairLines(ui).filterNot { modelBaseInRange && it == ui.honestValueLine }.forEach { line ->
        var role = when (line) {
            ui.honestValueLine -> ValuationLineRole.HonestAnchor
            ui.nonHonestReason -> if (ui.nonHonestValueLine != null) ValuationLineRole.BentReason else ValuationLineRole.Reason
            else -> ValuationLineRole.BentAnchor
        }
        add(ValuationCardLine(line, role))
    }
    ui.nonHonestLines.forEach { line -> add(ValuationCardLine(line, ValuationLineRole.KnobNote)) }
    val ownModel = ownModelLines(ui, excludeCents = ui.modelBaseCents)
    ownModel.forEach { line -> add(ValuationCardLine(line, ValuationLineRole.OwnModel)) }
    if (ui.modelBaseCents != null || ownModel.isNotEmpty()) {
        add(ValuationCardLine(ui.horizonPriceNote, ValuationLineRole.OwnModelNote))
    }
}

internal fun honestyPairLines(ui: ValuationJudgmentUi): List<String> = listOfNotNull(
    ui.honestValueLine,
    ui.nonHonestValueLine,
    ui.nonHonestReason,
)

internal fun modelReasonLines(ui: ValuationJudgmentUi): List<String> =
    ui.reasonLines.filterNot { line ->
        line == "Primary is the analyst range." || line == "Primary is the identity model."
    }

/** Our own model. It shows small, under the anchor, and the score never reads it. */
internal fun ownModelLines(ui: ValuationJudgmentUi, excludeCents: Long? = null): List<String> = buildList {
    ui.horizonPriceCents?.takeIf { it != excludeCents }?.let {
        add("${ui.horizonPriceLabel} ${money(it)}")
    }
    ui.cashIdentityCents?.takeIf { it != ui.horizonPriceCents && it != excludeCents }?.let {
        add("${ui.cashLabel} ${money(it)}")
    }
}

/** Every series the judgment holds: our fan, the analyst range, the justified multiple. */
internal fun judgmentReferenceLines(ui: ValuationJudgmentUi): List<String> = buildList {
    ui.streetBaseCents?.let { base ->
        add(
            "Analyst range ${compactMoney(ui.streetLowCents ?: base)} / ${compactMoney(base)} / ${compactMoney(ui.streetHighCents ?: base)}",
        )
    }
    ui.identityBaseCents?.let { base ->
        var label = ui.identityModelLabel ?: "Identity"
        add(
            "$label ${compactMoney(ui.identityBearCents ?: base)} / ${money(base)} / ${compactMoney(ui.identityBullCents ?: base)}",
        )
    }
    ui.femTargetCents?.let { cents ->
        add("Justified multiple ${compactMoney(cents)}")
    }
}
