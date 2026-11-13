package com.marutyan.termalarm.widget

/**
 * 添える文字（月日・次の鳴動）の大きさを、時刻の文字の大きさに対するこの割合にする。
 * 添える文字を小さくすると、その行が占める高さも下がって時刻と近づき、空いたぶんだけ時刻を大きく解ける。
 */
private const val SECONDARY_FONT_RATIO = 0.26f

/**
 * 添える文字（月日・次の鳴動）の大きさの下限と上限(dp)。
 * 縦並びの時刻の大きさの解き直しと、添える文字の大きさの算出で同じ範囲を共有する。
 */
private const val MIN_SECONDARY_FONT_SIZE_DP = 11f
private const val MAX_SECONDARY_FONT_SIZE_DP = 24f

/**
 * 時刻の文字の大きさの下限(dp)。
 * 高さが足りない場合もこの大きさまでは保つが、幅に入らない場合は幅を優先してさらに下げる。
 */
private const val MIN_TIME_FONT_SIZE_DP = 12f

/**
 * 時計アイコンの大きさを、添える文字の大きさに対するこの割合にする。
 * 文字とバランスよくひと回り小さく並べるために用いる。
 */
private const val ICON_TO_SECONDARY_RATIO = 0.90f

/**
 * 次の鳴動の行で、時計アイコンと時刻の間にあける空きを、添える文字の大きさに対するこの割合にする。
 * 純正端末のロック画面の実測（文字約15.6dp、アイコン幅15.73dp、空き8.54dp）では空きが文字の約0.55倍だった。
 * このウィジェットではアイコンを文字よりひと回り小さくしているため、それに合わせて少し狭くしている。
 */
private const val NEXT_RING_ICON_SPACING_RATIO = 0.5f

/**
 * 行と行の実体（文字の見えている部分）の間の固定の間隔(dp)。縦並びと、横並びの右の列で使う。
 * 文字の大きさに比例させると、文字を大きくしたときに間隔まで広がって時刻を圧迫するため、固定値にする。
 */
private const val LINE_SPACING_DP = 14f

/**
 * 端末差を考慮して、実機で測った文字の横幅比に掛ける安全係数。
 * 測った値は文字の送り幅そのものなので大きな余裕は要らないが、端末やOSの版による描画の差で文字が切れるのを防ぐ。
 */
private const val FONT_WIDTH_SAFETY_FACTOR = 1.02f

/**
 * 時刻が横方向に使ってよい幅の割合。
 * 幅いっぱいまで使うと左右に余白が無く、時刻だけが大きすぎて見えるため、少し内側に収める。
 */
private const val TIME_WIDTH_USAGE = 0.85f

/**
 * 外枠の余白の上限(dp)と、高さに対する割合。
 * 小さく置かれたときに余白で描く領域が無くならないよう、高さに比例させつつ上限で止める。
 */
private const val MAX_OUTER_PADDING_DP = 4f
private const val OUTER_PADDING_HEIGHT_RATIO = 0.035f

/**
 * 描ける領域の幅が高さのこの倍数以上なら横並びにする。
 */
private const val HORIZONTAL_ASPECT_RATIO = 2.0f

/**
 * 横並びのとき、左の時刻の列に割り当てる幅の割合。残りから列の間の空白を引いた幅を右の列が使う。
 */
private const val HORIZONTAL_TIME_COLUMN_SHARE = 0.58f

/**
 * 横並びで、次の鳴動があるときに月日も出すのに必要な高さ(dp)。これ未満では次の鳴動だけを出す。
 */
private const val HORIZONTAL_DATE_MIN_HEIGHT_DP = 40f

/**
 * 縦並びで、月日を出すのに必要な高さ(dp)と、次の鳴動を出すのに必要な高さ(dp)。
 * 狭いときは時刻だけを残し、広くなるにつれて月日、次の鳴動の順に足す。
 */
private const val VERTICAL_DATE_MIN_HEIGHT_DP = 56f
private const val VERTICAL_NEXT_RING_MIN_HEIGHT_DP = 84f

/**
 * 横並びのときに、左の時刻と右の列（月日・次の鳴動）の間にあける空白(dp)。
 * 右の列で使える幅の計算と、描画時の空白で同じ値を使う。
 */
internal const val HORIZONTAL_SPACING_DP = 10f

/**
 * ウィジェット1枚の配置を計算した結果（寸法はすべてdp）。
 * 計算と描画を分け、配置の規則をComposableの外でテストできるようにするために用いる。
 * 各行の上端は、外枠の余白を除いた描画領域の上端からの距離で表す。
 */
internal data class WidgetLayout(
    val paddingDp: Float,
    val isHorizontal: Boolean,
    val timeFontSizeDp: Float,
    val secondaryFontSizeDp: Float,
    val iconSizeDp: Float,
    val iconSpacingDp: Float,
    val showDate: Boolean,
    val showNextRing: Boolean,
    val dateTopDp: Float,
    val timeTopDp: Float,
    val nextRingTopDp: Float,
)

/**
 * 添える文字（月日・次の鳴動）の大きさを求める関数。
 * 時刻の大きさにSECONDARY_FONT_RATIOを掛け、MIN_SECONDARY_FONT_SIZE_DPからMAX_SECONDARY_FONT_SIZE_DPの範囲へ収める。
 * 設定画面の見本は固定の大きさで描くが、時刻との比率の規則をウィジェットと共有するために公開している。
 */
fun secondaryFontSizeSp(timeFontSizeSp: Float): Float =
    (timeFontSizeSp * SECONDARY_FONT_RATIO).coerceIn(MIN_SECONDARY_FONT_SIZE_DP, MAX_SECONDARY_FONT_SIZE_DP)

/**
 * 時計アイコンの大きさを求める関数。
 * 添える文字の大きさにICON_TO_SECONDARY_RATIOを掛ける規則を、ウィジェットと設定画面の見本で共有するために公開している。
 */
fun nextRingIconSizeDp(secondaryFontSizeSp: Float): Float = secondaryFontSizeSp * ICON_TO_SECONDARY_RATIO

/**
 * 1行ぶんの寸法（すべてdp）。
 * 行の上端から文字の実体の上端までの余白、実体の高さ、実体の下端から行の下端までの余白に分けて持ち、
 * 見えている文字どうしの間隔をLINE_SPACING_DPに揃えて積むために用いる。
 */
private data class RowMetrics(
    val topPadding: Float,
    val bodyHeight: Float,
    val bottomPadding: Float,
)

/**
 * 文字の大きさと、実機で測った比率（1emあたり）から1行ぶんの寸法を作る関数。
 * 行全体の高さはlineHeightRatioで決まるため、下の余白は行全体から上の余白と実体を引いた残りになる。
 */
private fun rowMetrics(
    fontSizeDp: Float,
    lineHeightRatio: Float,
    topPaddingRatio: Float,
    bodyHeightRatio: Float,
): RowMetrics = RowMetrics(
    topPadding = topPaddingRatio * fontSizeDp,
    bodyHeight = bodyHeightRatio * fontSizeDp,
    bottomPadding = (lineHeightRatio - topPaddingRatio - bodyHeightRatio) * fontSizeDp,
)

/**
 * 行を上から積み、実体の間隔をLINE_SPACING_DPにして高さavailableHeightの中で上下中央に置いたときの、各行の上端(dp)を返す関数。
 * 縦並びの3行と、横並びの左の列（時刻のみ）・右の列（月日・次の鳴動）で同じ積み方を使う。
 * はみ出す場合は上端が負にならないよう0で止める。
 */
private fun stackRowsCentered(rows: List<RowMetrics>, availableHeight: Float): List<Float> {
    if (rows.isEmpty()) return emptyList()
    val bodiesHeight = rows.sumOf { it.bodyHeight.toDouble() }.toFloat() + (rows.size - 1) * LINE_SPACING_DP
    // 先頭の行の上の余白と最後の行の下の余白は、見えない部分だが行の高さとして領域を占める
    val requiredHeight = rows.first().topPadding + bodiesHeight + rows.last().bottomPadding
    val contentTop = (availableHeight - requiredHeight) / 2f

    val tops = mutableListOf<Float>()
    var bodyTop = contentTop + rows.first().topPadding
    for (row in rows) {
        tops.add((bodyTop - row.topPadding).coerceAtLeast(0f))
        bodyTop += row.bodyHeight + LINE_SPACING_DP
    }
    return tops
}

/**
 * 縦並びで、使える高さに月日・時刻・次の鳴動の3行が収まる時刻の大きさの上限(dp)を求める関数。
 * 次の鳴動の有無で時刻の大きさが変わらないよう、実際に出す行数によらず常に3行ぶんで解く。
 *
 * 3行の高さは、時刻の大きさtと添える文字の大きさsについて t * timeHeightCoeff + s * secondaryHeightCoeff の一次式になる。
 * まずsをtのSECONDARY_FONT_RATIO倍として解き、そのsが下限・上限を外れた場合は、sを限界値で固定してtを解き直す。
 */
private fun calculateVerticalTimeHeightLimit(
    availableHeight: Float,
    fontStyle: WidgetFontStyle,
): Float {
    val availableForContent = availableHeight - 2f * LINE_SPACING_DP
    // 月日の行の上の余白と実体、次の鳴動の行の実体と下の余白の合計（1emあたり）。
    // 次の鳴動の行は (上の余白 + 実体 + 下の余白) = 行の高さ なので、実体と下の余白は 行の高さ - 上の余白 になる
    val secondaryHeightCoeff = fontStyle.dateTopPaddingRatio + fontStyle.dateBodyHeightRatio +
        fontStyle.lineHeightRatio - fontStyle.nextRingTopPaddingRatio
    val timeHeightCoeff = fontStyle.timeBodyHeightRatio

    val unconstrained = availableForContent / (timeHeightCoeff + secondaryHeightCoeff * SECONDARY_FONT_RATIO)
    val secondary = unconstrained * SECONDARY_FONT_RATIO
    return when {
        secondary > MAX_SECONDARY_FONT_SIZE_DP ->
            (availableForContent - MAX_SECONDARY_FONT_SIZE_DP * secondaryHeightCoeff) / timeHeightCoeff
        secondary < MIN_SECONDARY_FONT_SIZE_DP ->
            (availableForContent - MIN_SECONDARY_FONT_SIZE_DP * secondaryHeightCoeff) / timeHeightCoeff
        else -> unconstrained
    }
}

/**
 * 置かれた大きさから、文字の大きさ、出す行、各行の位置を決める関数。
 * 幅が高さに比べて十分に広ければ横並び（左に時刻、右に月日と次の鳴動）、そうでなければ縦並び（上から月日、時刻、次の鳴動）にする。
 * 時刻は必ず出し、月日と次の鳴動は高さの閾値と、下限の大きさでも幅に入るかで出すかを決める。
 *
 * @param widthDp ウィジェットに割り当てられた幅(dp)。
 * @param heightDp ウィジェットに割り当てられた高さ(dp)。
 * @param hasNextRing 次の鳴動があるか。無ければ次の鳴動の行は出さない。
 */
internal fun computeWidgetLayout(
    widthDp: Float,
    heightDp: Float,
    fontStyle: WidgetFontStyle,
    hasNextRing: Boolean,
): WidgetLayout {
    val padding = minOf(MAX_OUTER_PADDING_DP, heightDp * OUTER_PADDING_HEIGHT_RATIO)
    // 影を右下へずらして重ねるため、そのぶんも描ける領域から除く
    val h = heightDp - padding * 2f - WIDGET_SHADOW_OFFSET_DP
    val w = widthDp - padding * 2f - WIDGET_SHADOW_OFFSET_DP
    val isHorizontal = (w / h) >= HORIZONTAL_ASPECT_RATIO

    val timeWidthRatio = fontStyle.timeWidthRatio * FONT_WIDTH_SAFETY_FACTOR
    val dateWidthRatio = fontStyle.dateWidthRatio * FONT_WIDTH_SAFETY_FACTOR
    // 次の鳴動の行は、アイコンと空きと文字が横に並ぶため、その合計の幅比になる
    val nextRingRowWidthRatio = fontStyle.nextRingWidthRatio * FONT_WIDTH_SAFETY_FACTOR +
        ICON_TO_SECONDARY_RATIO + NEXT_RING_ICON_SPACING_RATIO

    val secondaryAvailableWidth: Float
    val timeFontSizeDp: Float
    if (isHorizontal) {
        val timeColumnWidth = w * HORIZONTAL_TIME_COLUMN_SHARE
        secondaryAvailableWidth = w - timeColumnWidth - HORIZONTAL_SPACING_DP
        val heightLimit = h / fontStyle.lineHeightRatio
        val timeWidthLimit = timeColumnWidth * TIME_WIDTH_USAGE / timeWidthRatio
        // 右の列の月日が、時刻に比例した大きさで幅に入る上限
        val secondaryWidthLimit = secondaryAvailableWidth / (dateWidthRatio * SECONDARY_FONT_RATIO)
        timeFontSizeDp = minOf(
            minOf(heightLimit, secondaryWidthLimit).coerceAtLeast(MIN_TIME_FONT_SIZE_DP),
            timeWidthLimit,
        )
    } else {
        secondaryAvailableWidth = w
        val heightLimit = calculateVerticalTimeHeightLimit(h, fontStyle)
        val timeWidthLimit = w * TIME_WIDTH_USAGE / timeWidthRatio
        timeFontSizeDp = minOf(heightLimit.coerceAtLeast(MIN_TIME_FONT_SIZE_DP), timeWidthLimit)
    }

    // 下限の大きさでも幅に入らない行は出さない
    val dateFitsWidth = secondaryAvailableWidth >= MIN_SECONDARY_FONT_SIZE_DP * dateWidthRatio
    val nextRingFitsWidth = secondaryAvailableWidth >= MIN_SECONDARY_FONT_SIZE_DP * nextRingRowWidthRatio
    val showDate: Boolean
    val showNextRing: Boolean
    if (isHorizontal) {
        // 低いときは次の鳴動を優先し、次の鳴動が無ければ月日を出す
        showDate = (!hasNextRing || h >= HORIZONTAL_DATE_MIN_HEIGHT_DP) && dateFitsWidth
        showNextRing = hasNextRing && nextRingFitsWidth
    } else {
        showDate = h >= VERTICAL_DATE_MIN_HEIGHT_DP && dateFitsWidth
        showNextRing = hasNextRing && h >= VERTICAL_NEXT_RING_MIN_HEIGHT_DP && nextRingFitsWidth
    }

    // 添える文字は時刻に比例した大きさを基本とし、出す行が幅からはみ出さない大きさまで下げる
    var secondaryFontSizeDp = secondaryFontSizeSp(timeFontSizeDp)
    if (showDate) {
        secondaryFontSizeDp = minOf(secondaryFontSizeDp, secondaryAvailableWidth / dateWidthRatio)
    }
    if (showNextRing) {
        secondaryFontSizeDp = minOf(secondaryFontSizeDp, secondaryAvailableWidth / nextRingRowWidthRatio)
    }

    val dateRow = rowMetrics(
        fontSizeDp = secondaryFontSizeDp,
        lineHeightRatio = fontStyle.lineHeightRatio,
        topPaddingRatio = fontStyle.dateTopPaddingRatio,
        bodyHeightRatio = fontStyle.dateBodyHeightRatio,
    )
    val timeRow = rowMetrics(
        fontSizeDp = timeFontSizeDp,
        lineHeightRatio = fontStyle.lineHeightRatio,
        topPaddingRatio = fontStyle.timeTopPaddingRatio,
        bodyHeightRatio = fontStyle.timeBodyHeightRatio,
    )
    // 次の鳴動の行は、文字とアイコンのうち高いほうが実体の高さになる
    val nextRingRow = rowMetrics(
        fontSizeDp = secondaryFontSizeDp,
        lineHeightRatio = fontStyle.lineHeightRatio,
        topPaddingRatio = fontStyle.nextRingTopPaddingRatio,
        bodyHeightRatio = maxOf(fontStyle.nextRingBodyHeightRatio, ICON_TO_SECONDARY_RATIO),
    )

    // 出す行だけを積む。横並びでは時刻を左の列で単独に、月日と次の鳴動を右の列で積む
    val secondaryRows = buildList {
        if (showDate) add(dateRow)
        if (showNextRing) add(nextRingRow)
    }
    val timeTop: Float
    val secondaryTops: List<Float>
    if (isHorizontal) {
        timeTop = stackRowsCentered(listOf(timeRow), h).single()
        secondaryTops = stackRowsCentered(secondaryRows, h)
    } else {
        val rows = buildList {
            if (showDate) add(dateRow)
            add(timeRow)
            if (showNextRing) add(nextRingRow)
        }
        val tops = stackRowsCentered(rows, h)
        val timeIndex = if (showDate) 1 else 0
        timeTop = tops[timeIndex]
        secondaryTops = tops.filterIndexed { index, _ -> index != timeIndex }
    }
    // secondaryTopsは月日、次の鳴動の順に、出す行だけが並ぶ
    val dateTop = if (showDate) secondaryTops.first() else 0f
    val nextRingTop = if (showNextRing) secondaryTops.last() else 0f

    return WidgetLayout(
        paddingDp = padding,
        isHorizontal = isHorizontal,
        timeFontSizeDp = timeFontSizeDp,
        secondaryFontSizeDp = secondaryFontSizeDp,
        iconSizeDp = nextRingIconSizeDp(secondaryFontSizeDp),
        iconSpacingDp = secondaryFontSizeDp * NEXT_RING_ICON_SPACING_RATIO,
        showDate = showDate,
        showNextRing = showNextRing,
        dateTopDp = dateTop,
        timeTopDp = timeTop,
        nextRingTopDp = nextRingTop,
    )
}
