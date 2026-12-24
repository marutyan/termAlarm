package com.marutyan.termalarm.ui.timer

import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

// タイマーのカードの寸法と、その寸法から大きさを求める計算。純正時計アプリの実測値に合わせた値をまとめて置く。
// カードの描画(TimerCard.kt / CompactTimerCard.kt)と一覧の並べ方(TimerScreen.kt)から使う。

/** 円形リングの直径(dp)。純正時計アプリの実測値304.7dpに基づく。 */
val TIMER_RING_SIZE = 304.7.dp

/** 円形リングの線の太さ(dp)。純正時計アプリの実測値11.2dpに基づく。 */
val TIMER_RING_STROKE_WIDTH = 11.2.dp

/** カードの角丸の半径(dp)。純正時計アプリの実測値38dpに基づく。 */
val TIMER_CARD_CORNER_RADIUS = 38.dp

/** カード下部の「＋1:00」ボタンの幅(dp)。純正時計アプリの実測値176.2dpに基づく。 */
val TIMER_EXTEND_BUTTON_WIDTH = 176.2.dp

/** カード下部のボタンの高さ(dp)。純正時計アプリの実測値91.2dpに基づく。 */
val TIMER_BUTTON_ROW_HEIGHT = 91.2.dp

/** カード下部のリセットボタンの直径(dp)。純正時計アプリの実測値85.4dpに基づく。 */
val TIMER_RESET_BUTTON_SIZE = 85.4.dp

/** カード下部のボタン間の間隔(dp)。純正時計アプリの実測値11.2dpに基づく。 */
val TIMER_BUTTON_SPACING = 11.2.dp

/** カード下部の余白(dp)。純正時計アプリの実測値26.1dpに基づく。 */
val TIMER_CARD_BOTTOM_PADDING = 26.1.dp

/** カード右上の閉じる「×」アイコンサイズ(dp)。純正時計アプリの実測値24dpに基づく。 */
val TIMER_CARD_CLOSE_ICON_SIZE = 24.dp

/** カード右上の閉じる「×」ボタンのタップ領域サイズ(dp)。アクセシビリティ基準を満たすため48dpとする。 */
val TIMER_CARD_CLOSE_BUTTON_SIZE = 48.dp

/** カード中央の一時停止・再開の印のサイズ(dp)。純正時計アプリの実測値27dpに基づく。 */
val TIMER_ACTION_ICON_SIZE = 27.dp

/**
 * 一時停止・再開の印を、円の中心からどれだけ下へずらすか。
 * 残り時間を中心に置いたうえで、その下へ重ならずに収まる位置とする。
 */
val TIMER_ACTION_ICON_CENTER_OFFSET = 64.dp

/**
 * 2件以上のタイマーを2列グリッドで並べる際の画面左右の余白(dp)。
 * 純正時計アプリの実測値14dpに基づき、端のカードと画面縁との適正な距離を保つために定義する。
 */
val COMPACT_GRID_HORIZONTAL_PADDING = 14.dp

/**
 * 2列グリッドにおける列間の水平余白(dp)。
 * 純正時計アプリの実測値30dpに基づき、左右のカードが近すぎず一覧しやすい間隔を確保するために定義する。
 */
val COMPACT_GRID_COLUMN_SPACING = 30.dp

/**
 * 2列グリッドにおける行間の垂直余白(dp)。
 * 縦スクロール時に上下のカード間の境界を明確にするために定義する。
 */
val COMPACT_GRID_ROW_SPACING = 16.dp

/**
 * 小さいカードの設計基準幅比率。
 * 純正時計アプリの実測値213dpに基づき、カードのアスペクト比を計算するために定義する。
 */
const val COMPACT_TIMER_CARD_WIDTH_RATIO = 213f

/**
 * 小さいカードの設計基準高さ比率。
 * 純正時計アプリの実測値287dpに基づき、カードのアスペクト比を計算するために定義する。
 */
const val COMPACT_TIMER_CARD_HEIGHT_RATIO = 287f

/**
 * 小さいカードの縦横比(高さ ÷ 幅)。
 * 実測値「幅213dp、高さ287dp」に基づき、利用可能幅から求めた幅に応じて高さを比例計算するために用いる。
 */
const val COMPACT_TIMER_CARD_ASPECT_RATIO = COMPACT_TIMER_CARD_HEIGHT_RATIO / COMPACT_TIMER_CARD_WIDTH_RATIO

/**
 * 小さいカードの角丸の半径(dp)。
 * 純正時計アプリの実測値24dpに基づき、2列表示時に適した丸みを付与するために定義する。
 */
val COMPACT_TIMER_CARD_CORNER_RADIUS = 24.dp

/**
 * 小さいカードの中央の円の直径比率(カード幅に対する比率)。
 * 純正時計アプリの実測値「直径160dp / 幅213dp」に基づき、カード幅に比例した円の大きさを決めるために用いる。
 */
const val COMPACT_TIMER_RING_SIZE_RATIO = 160f / 213f

/**
 * 小さいカードの上端から円の上端までの位置比率(カード高さに対する比率)。
 * 純正時計アプリの実測値「高さ43.5dp / 287dp」に基づき、上部見出し行と円の垂直配置を決めるために用いる。
 */
const val COMPACT_TIMER_RING_TOP_OFFSET_RATIO = 43.5f / 287f

/**
 * 止まっている小さいカードの円の線の太さ(dp)。
 * 純正時計アプリの実測値7dpに基づき、停止時の輪郭線を適正な太さで描くために定義する。
 */
val COMPACT_TIMER_RING_STROKE_WIDTH = 7.dp

/**
 * 小さいカード下部の「+1:00」延長ボタンの幅比率(カード幅に対する比率)。
 * 純正時計アプリの実測値「幅86dp / 幅213.5dp (約0.4029)」に基づき、画面幅に応じて横幅を伸縮するために定義する。
 */
const val COMPACT_TIMER_EXTEND_BUTTON_WIDTH_RATIO = 0.4029f

/**
 * 小さいカード下部の「+1:00」延長ボタンの高さ比率(カード幅に対する比率)。
 * 純正時計アプリの実測値「高さ48dp / 幅213.5dp (約0.2249)」に基づき、画面幅に応じて高さを伸縮するために定義する。
 */
const val COMPACT_TIMER_EXTEND_BUTTON_HEIGHT_RATIO = 0.2249f

/**
 * 小さいカードの円下端からボタン上端までの垂直間隔比率(カード幅に対する比率)。
 * 純正時計アプリの実測値「余白20dp / 幅213.5dp (約0.0937)」に基づき、画面幅に応じて余白を伸縮するために定義する。
 */
const val COMPACT_TIMER_RING_TO_BUTTON_GAP_RATIO = 0.0937f

/**
 * 小さいカードのボタン下端からカード下端までの余白比率(カード幅に対する比率)。
 * 純正時計アプリの実測値「余白14dp / 幅213.5dp (約0.0656)」に基づき、画面幅に応じて余白を伸縮するために定義する。
 */
const val COMPACT_TIMER_BUTTON_TO_BOTTOM_GAP_RATIO = 0.0656f

/**
 * 操作ボタンやアイコンの最小タップ領域サイズ(dp)。
 * 見た目の部品サイズが縮小された場合でもアクセシビリティ基準の操作性を維持するため、44dpを下回らないタッチ範囲を確保するために定義する。
 */
val COMPACT_TIMER_MIN_TOUCH_TARGET_SIZE = 44.dp

/**
 * 小さいカード中央の一時停止・再開の印のサイズ(dp)。
 * 直径約160dpの小型円内部で残り時間とバランス良く視認できる大きさを保つために定義する。
 */
val COMPACT_TIMER_ACTION_ICON_SIZE = 18.dp

/**
 * 小さいカード中央の一時停止・再開の印を中心から下へずらすオフセット(dp)。
 * 小型円内で残り時間の数字と印が重ならない適切な位置へ配置するために定義する。
 */
val COMPACT_TIMER_ACTION_ICON_CENTER_OFFSET = 30.dp

/**
 * タイマーカードのサイズ変化や出入り、並べ替えアニメーションの時間(ミリ秒)。
 * 200msの機敏かつ滑らかな遷移で画面の切り替えを見せるために定義する。
 */
const val TIMER_ITEM_ANIMATION_DURATION_MS = 200

/**
 * 画面の利用可能な横幅から、小さいカード1枚の幅(dp)を計算する。
 * 「(使える幅 - 列の間) ÷ 2」の式に従い、決め打ちにせず動的な画面幅に対応したカード幅を算出する。
 *
 * @param availableWidth 左右の余白を差し引いた利用可能な全幅
 * @return 2列グリッドに配置するカード1枚の幅
 */
fun calculateCompactCardWidth(availableWidth: Dp): Dp {
    return ((availableWidth - COMPACT_GRID_COLUMN_SPACING) / 2).coerceAtLeast(0.dp)
}

/**
 * 小さいカードの幅から高さ(dp)を計算する。
 * 「カードの幅 × 287 ÷ 213」の設計比率を維持し、幅に応じた正確なカードの高さを算出する。
 *
 * @param cardWidth 計算されたカードの幅
 * @return 設計比率に基づくカードの高さ
 */
fun calculateCompactCardHeight(cardWidth: Dp): Dp {
    return cardWidth * COMPACT_TIMER_CARD_ASPECT_RATIO
}
