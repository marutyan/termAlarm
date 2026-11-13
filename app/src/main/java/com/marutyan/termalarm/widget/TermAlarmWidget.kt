package com.marutyan.termalarm.widget

import android.content.Context
import android.content.Intent
import android.util.Log
import android.util.TypedValue
import android.widget.RemoteViews
import androidx.annotation.LayoutRes
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.datastore.preferences.core.Preferences
import androidx.glance.ColorFilter
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.GlanceTheme
import androidx.glance.Image
import androidx.glance.ImageProvider
import androidx.glance.LocalContext
import androidx.glance.LocalSize
import androidx.glance.action.clickable
import androidx.glance.appwidget.AndroidRemoteViews
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.SizeMode
import androidx.glance.appwidget.action.actionStartActivity
import androidx.glance.appwidget.cornerRadius
import androidx.glance.appwidget.provideContent
import androidx.glance.background
import androidx.glance.currentState
import androidx.glance.layout.Alignment
import androidx.glance.layout.Box
import androidx.glance.layout.Row
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxHeight
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.padding
import androidx.glance.layout.size
import androidx.glance.layout.width
import androidx.glance.state.GlanceStateDefinition
import androidx.glance.state.PreferencesGlanceStateDefinition
import androidx.glance.text.Text
import androidx.glance.text.TextStyle
import androidx.glance.unit.ColorProvider
import com.marutyan.termalarm.MainActivity
import com.marutyan.termalarm.R
import com.marutyan.termalarm.data.Repositories
import com.marutyan.termalarm.domain.AlarmSchedule
import com.marutyan.termalarm.domain.nextTrigger
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.firstOrNull

/**
 * ウィジェットに出す内容。次の鳴動の有無で表示が変わるため、画面側で組み立てずここへまとめる。
 * 時刻はTextClockがシステム時計から直接描画するため、ここには保持しない。
 */
internal data class WidgetContent(
    val date: String,
    val nextTime: String?,
)

// 日付と曜日の書式。「9月16日(水)」のように月日と曜日を並べる。
// 端末の地域設定が日本語以外でも「Wed」等の英字表記になって横幅が約1割広がり文字切れするのを防ぐため、明示的に日本語Localeを指定する。
private val DATE_FORMAT = DateTimeFormatter.ofPattern("M月d日(E)", Locale.JAPANESE)

// 曜日の書式。月日のDATE_FORMATと同じ言い回し（E）で曜日を取り出し、次の鳴動の後ろに添えるために用いる。
// 端末言語によらず日本語の曜日表記で統一するため、明示的に日本語Localeを指定する。
private val DAY_OF_WEEK_FORMAT = DateTimeFormatter.ofPattern("E", Locale.JAPANESE)

/**
 * ホーム画面へ置く時計ウィジェット。
 * 現在時刻を大きく出し、月日・曜日と次に鳴る時刻を添える。
 * 画面の寸法に合わせて文字の大きさを滑らかに計算し、どんな大きさでも崩れないようにする。
 */
class TermAlarmWidget : GlanceAppWidget() {

    // 置かれた大きさに応じて中身を変えるため、システムに実際の大きさを渡してもらう
    override val sizeMode: SizeMode = SizeMode.Exact

    // 配色と背景の選択をウィジェットごとに保存するため、Preferencesを状態として持つ
    override val stateDefinition: GlanceStateDefinition<Preferences> = PreferencesGlanceStateDefinition

    // provideGlanceはセッションの開始時に1回しか呼ばれないため、月日と次の鳴動はprovideContentの中で求める。
    // タームはFlowで読み続け、時刻に依存する値は描き直しの合図（WidgetRefreshSignal）が来るたびに今の時刻で計算し直す
    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val schedulesFlow = Repositories.alarm(context).observeAll()
            .catch { e -> Log.w(WIDGET_LOG_TAG, "タームの読み込みに失敗したため、直前の内容で表示を続ける", e) }
        // 最初の描画で次の鳴動が一瞬消えないよう、構成を始める前に一度読んでおく
        val initialSchedules = schedulesFlow.firstOrNull() ?: emptyList()
        // 次の鳴動の時刻は、TextClockと同じ書式の文字列リソースから作り、表記を揃える
        val timePattern = context.getString(R.string.widget_time_clock_format)
        provideContent {
            val schedules by schedulesFlow.collectAsState(initial = initialSchedules)
            val refreshCount by WidgetRefreshSignal.count.collectAsState()
            val content = remember(schedules, refreshCount) {
                buildWidgetContent(schedules, ZonedDateTime.now(), timePattern)
            }
            // GlanceThemeの既定が端末のダイナミックカラーなので、色を渡さずそのまま使う
            GlanceTheme {
                val prefs = currentState<Preferences>()
                WidgetBody(
                    content = content,
                    prefs = prefs,
                    fontStyle = widgetFontStyle(prefs),
                    fontWeight = widgetFontWeight(prefs),
                )
            }
        }
    }
}

/**
 * タームの一覧と今の日時から、ウィジェットに出す月日と次の鳴動の文字列を作る関数。
 * 描画のたびに今の日時で計算し直せるよう、Composableの外の純粋な関数にしている。
 *
 * @param timePattern 次の鳴動の時刻の書式。TextClockと同じ文字列リソースを渡す。
 */
internal fun buildWidgetContent(
    schedules: List<AlarmSchedule>,
    now: ZonedDateTime,
    timePattern: String,
): WidgetContent {
    val next = nextWidgetAlarmTrigger(schedules, now)
    val timeFormat = DateTimeFormatter.ofPattern(timePattern)
    return WidgetContent(
        date = now.format(DATE_FORMAT),
        nextTime = next?.let { "${it.format(timeFormat)}(${it.format(DAY_OF_WEEK_FORMAT)})" },
    )
}

/**
 * 有効なタームの中から、指定日時より後で最も早く鳴る日時を求める関数。
 * ウィジェットの表示と次回の描き直しの予約（WidgetUpdateScheduler）で同じ判定を使い、表示と予約の食い違いを防ぐ。
 */
internal fun nextWidgetAlarmTrigger(schedules: List<AlarmSchedule>, now: ZonedDateTime): ZonedDateTime? =
    schedules
        .filter { it.enabled }
        .mapNotNull { nextTrigger(it, now) }
        .minOrNull()

/**
 * データベースからタームを読み、次に鳴る日時を求める関数。次回の描き直しの予約に用いる。
 * 読み込みに失敗した場合はログを残してnullを返し、予約を次の 0:00 だけにする。
 */
internal suspend fun loadNextWidgetAlarmTrigger(context: Context, now: ZonedDateTime): ZonedDateTime? {
    val schedules = try {
        Repositories.alarm(context).observeAll().first()
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        Log.w(WIDGET_LOG_TAG, "タームの読み込みに失敗したため、次の鳴動を予約に含めない", e)
        return null
    }
    return nextWidgetAlarmTrigger(schedules, now)
}

/**
 * 月日や次の鳴動時刻に適用する文字の太さを決める関数。
 * 選ばれた太さが標準のときだけ見やすさのためにMEDIUMへ上げ、MEDIUMとBOLDはそのまま使う。
 * ウィジェット本体と設定画面の見本で同じ変換を使うため、ここ1か所へまとめている。
 */
fun secondaryFontWeight(weight: WidgetFontWeight): WidgetFontWeight {
    return when (weight) {
        WidgetFontWeight.NORMAL -> WidgetFontWeight.MEDIUM
        WidgetFontWeight.MEDIUM -> WidgetFontWeight.MEDIUM
        WidgetFontWeight.BOLD -> WidgetFontWeight.BOLD
    }
}

// 文字の影をずらす量(dp)と濃さ。純正の時計アプリがごく薄い影を落としているのに合わせる。
// 設定画面の見本も同じ影にするため、外へ公開している
const val WIDGET_SHADOW_OFFSET_DP = 1f
const val WIDGET_SHADOW_ALPHA = 0.55f

private val SHADOW_OFFSET = WIDGET_SHADOW_OFFSET_DP.dp

// 影の色。本体の文字と同じ形を黒で敷くために使う
private val SHADOW_COLOR = ColorProvider(Color.Black.copy(alpha = WIDGET_SHADOW_ALPHA))

// 端末の文字サイズ設定（fontScale）として受け付ける範囲。システムが0以下や極端な値を返した場合に備えて丸める
private const val MIN_FONT_SCALE = 0.5f
private const val MAX_FONT_SCALE = 2.0f

// ウィジェットの角の丸み
private val WIDGET_CORNER_RADIUS = 22.dp

/**
 * ウィジェット1枚ぶんの描画に必要な、大きさと色をまとめた型。
 * 影の層と本体の層で色だけを差し替えて同じ中身を2回描くため、
 * 引数の数を増やさずに両方の層へ同じ寸法を渡す役割を持つ。
 */
private data class WidgetLayerStyle(
    val timeFontSizeDp: Float,
    val secondaryFontSize: TextUnit,
    val iconSize: Dp,
    val iconSpacing: Dp,
    val fontStyle: WidgetFontStyle,
    val timeWeight: WidgetFontWeight,
    val secondaryWeight: WidgetFontWeight,
    val timeColor: ColorProvider,
    val secondaryColor: ColorProvider,
)

/**
 * 書体と太さの組み合わせに対応するTextClockのレイアウトIDを返す関数。
 * RemoteViewsでは実行時にフォントや太さを動的に切り替えられないため、あらかじめ定義されたXMLリソースから適切なものを選択する。
 * enumが追加された場合にコンパイルエラーで気付けるよう、whenではelseを使用せず全パターンを網羅する。
 */
@LayoutRes
internal fun timeClockLayoutId(
    fontStyle: WidgetFontStyle,
    fontWeight: WidgetFontWeight,
): Int = when (fontStyle) {
    WidgetFontStyle.STANDARD -> when (fontWeight) {
        WidgetFontWeight.NORMAL -> R.layout.widget_time_clock_sans_400
        WidgetFontWeight.MEDIUM -> R.layout.widget_time_clock_sans_500
        WidgetFontWeight.BOLD -> R.layout.widget_time_clock_sans_700
    }
    WidgetFontStyle.MONOSPACE -> when (fontWeight) {
        WidgetFontWeight.NORMAL -> R.layout.widget_time_clock_mono_400
        WidgetFontWeight.MEDIUM -> R.layout.widget_time_clock_mono_500
        WidgetFontWeight.BOLD -> R.layout.widget_time_clock_mono_700
    }
    WidgetFontStyle.SERIF -> when (fontWeight) {
        WidgetFontWeight.NORMAL -> R.layout.widget_time_clock_serif_400
        WidgetFontWeight.MEDIUM -> R.layout.widget_time_clock_serif_500
        WidgetFontWeight.BOLD -> R.layout.widget_time_clock_serif_700
    }
}

/**
 * 時刻表示用のRemoteViewsを生成する関数。
 * GlanceのTextではなくAndroid標準のTextClockを用いることで、ランチャーが毎分自動で時刻を描き直し、
 * アプリがDoze等で停止していても時刻表示が遅れないようにする役割を持つ。
 * 書体と太さに対応するレイアウトXMLを選択し、解いた文字サイズ(dp)と指定色(ARGB)を設定する。
 */
private fun createTimeClockRemoteViews(
    context: Context,
    fontStyle: WidgetFontStyle,
    fontWeight: WidgetFontWeight,
    fontSizeDp: Float,
    colorProvider: ColorProvider,
): RemoteViews {
    val layoutId = timeClockLayoutId(fontStyle, fontWeight)
    val colorArgb = colorProvider.getColor(context).toArgb()
    return RemoteViews(context.packageName, layoutId).apply {
        setTextViewTextSize(R.id.widget_time_clock, TypedValue.COMPLEX_UNIT_DIP, fontSizeDp)
        setTextColor(R.id.widget_time_clock, colorArgb)
    }
}

/**
 * ウィジェットの中身を描画するComposable。
 * 押すとアプリ本体が開く。配置の計算はcomputeWidgetLayoutへ任せ、ここでは色と影を決めて2枚の層を重ねる。
 */
@Composable
private fun WidgetBody(
    content: WidgetContent,
    prefs: Preferences,
    fontStyle: WidgetFontStyle,
    fontWeight: WidgetFontWeight,
) {
    // アプリ起動用Intentの生成と、文字サイズ設定の取得に用いるContext
    val context = LocalContext.current

    // 端末の文字サイズ設定（fontScale）の取得。
    // ウィジェットの描画領域は物理的なdpで決まっているため、文字サイズ設定をそのまま反映すると
    // 利用者が文字を大きく設定している端末では計算よりも大きく描画されて領域からはみ出してしまう。
    // そのため、すべての寸法・配置計算をdp基準で行い、最後に文字サイズを (解いたdp / fontScale) でspへ変換する。
    // これにより、実際に描画される文字の大きさ（sp × fontScale）が解いたdpと一致し、どんな文字サイズ設定でも領域内に収まる。
    val fontScale = context.resources.configuration.fontScale.coerceIn(MIN_FONT_SCALE, MAX_FONT_SCALE)

    val size = LocalSize.current
    val layout = computeWidgetLayout(
        widthDp = size.width.value,
        heightDp = size.height.value,
        fontStyle = fontStyle,
        hasNextRing = content.nextTime != null,
    )

    // 背景色・時刻の色・月日と次の鳴動の色を取得する
    val backgroundColor = widgetBackgroundProvider(widgetBackgroundStyle(prefs))
    val selectedTimeColor = widgetTimeColor(prefs)

    val baseStyle = WidgetLayerStyle(
        timeFontSizeDp = layout.timeFontSizeDp,
        // 添える文字はGlanceのspで渡すため、dpで解いた大きさをfontScaleで割る。
        // 時刻はRemoteViews.setTextViewTextSizeでdpを直接指定するため変換しない
        secondaryFontSize = (layout.secondaryFontSizeDp / fontScale).sp,
        iconSize = layout.iconSizeDp.dp,
        iconSpacing = layout.iconSpacingDp.dp,
        fontStyle = fontStyle,
        timeWeight = fontWeight,
        secondaryWeight = secondaryFontWeight(fontWeight),
        timeColor = widgetTimeColorProvider(selectedTimeColor),
        secondaryColor = widgetSecondaryColorProvider(),
    )
    // 影の層は、本体と同じ中身を黒一色で描く。ただし時刻が黒のときは同じ色で重なり滲むため透明にする
    val shadowTimeColor = if (selectedTimeColor == WidgetTimeColor.BLACK) {
        ColorProvider(Color.Transparent)
    } else {
        SHADOW_COLOR
    }
    val shadowStyle = baseStyle.copy(timeColor = shadowTimeColor, secondaryColor = SHADOW_COLOR)

    // 背景色・角丸・余白・タップ時のアプリ起動アクションを設定した共通修飾子
    val rootModifier = GlanceModifier
        .fillMaxSize()
        .background(backgroundColor)
        .cornerRadius(WIDGET_CORNER_RADIUS)
        .padding(layout.paddingDp.dp)
        .clickable(actionStartActivity(Intent(context, MainActivity::class.java)))

    // 影は文字ごとではなく画面全体を2枚重ねて出す。
    // 文字1つずつをBoxで包むと、その行が縦並びの中で押し出されて出なくなるため
    // ただし、同じ文字列を持つ層が2枚重なるため、TalkBackなどの読み上げが月日・時刻・次の鳴動を2回読む費用がある。
    Box(modifier = rootModifier) {
        // 2枚の層は同じ大きさのまま、置く位置だけが影のぶんずれるようにする。
        // 片方へ左上の余白、もう片方へ右下の余白を同じだけ入れると、ずれが正確にSHADOW_OFFSETになる
        WidgetLayer(
            content = content,
            style = shadowStyle,
            layout = layout,
            modifier = GlanceModifier.fillMaxSize()
                .padding(start = SHADOW_OFFSET, top = SHADOW_OFFSET),
        )
        WidgetLayer(
            content = content,
            style = baseStyle,
            layout = layout,
            modifier = GlanceModifier.fillMaxSize()
                .padding(end = SHADOW_OFFSET, bottom = SHADOW_OFFSET),
        )
    }
}

/**
 * 月日・時刻・次の鳴動を並べる1枚ぶんの層を描くComposable。
 * 影の層と本体の層でまったく同じ並びを使う必要があるため、並べ方をここ1か所へまとめている。
 * 各行はcomputeWidgetLayoutが求めた上端の位置へ、上の余白として置く。
 */
@Composable
private fun WidgetLayer(
    content: WidgetContent,
    style: WidgetLayerStyle,
    layout: WidgetLayout,
    modifier: GlanceModifier,
) {
    val context = LocalContext.current
    val secondaryStyle = TextStyle(
        color = style.secondaryColor,
        fontSize = style.secondaryFontSize,
        fontFamily = style.fontStyle.glanceFamily,
        fontWeight = style.secondaryWeight.glanceWeight,
    )
    // 時刻の行はGlanceのTextではなくAndroid標準のTextClock（RemoteViews）で描画する。
    // ランチャー側が毎分自動で描き直すため、アプリのプロセスがDoze等で寝ていても時刻が遅れなくなる
    val timeRemoteViews = createTimeClockRemoteViews(
        context = context,
        fontStyle = style.fontStyle,
        fontWeight = style.timeWeight,
        fontSizeDp = style.timeFontSizeDp,
        colorProvider = style.timeColor,
    )
    val nextTime = content.nextTime?.takeIf { layout.showNextRing }

    // 3つの行は、縦並びと横並びで置く箱が違うだけで中身は同じなので、ここで1回だけ定義する
    val dateRow: @Composable () -> Unit = {
        if (layout.showDate) {
            Text(
                text = content.date,
                style = secondaryStyle,
                modifier = GlanceModifier.padding(top = layout.dateTopDp.dp),
                maxLines = 1,
            )
        }
    }
    val timeRow: @Composable () -> Unit = {
        AndroidRemoteViews(
            remoteViews = timeRemoteViews,
            modifier = GlanceModifier.padding(top = layout.timeTopDp.dp),
        )
    }
    val nextRingRow: @Composable () -> Unit = {
        if (nextTime != null) {
            NextRingRow(
                time = nextTime,
                style = secondaryStyle,
                iconSize = style.iconSize,
                iconSpacing = style.iconSpacing,
                modifier = GlanceModifier.padding(top = layout.nextRingTopDp.dp),
            )
        }
    }

    if (layout.isHorizontal) {
        // 横並び：左に時刻、右の列に月日と次の鳴動を重ねて置く
        Row(
            modifier = modifier,
            verticalAlignment = Alignment.Top,
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            timeRow()
            if (layout.showDate || nextTime != null) {
                Spacer(GlanceModifier.width(HORIZONTAL_SPACING_DP.dp))
                Box(
                    modifier = GlanceModifier.fillMaxHeight(),
                    contentAlignment = Alignment.TopStart,
                ) {
                    dateRow()
                    nextRingRow()
                }
            }
        }
    } else {
        // 縦並び（既定）：1つの箱へ3行を重ね、上の余白で上から月日、時刻、次の鳴動の位置へ置く
        Box(
            modifier = modifier,
            contentAlignment = Alignment.TopCenter,
        ) {
            dateRow()
            timeRow()
            nextRingRow()
        }
    }
}

/**
 * 時計アイコンと次に鳴る時刻を横へ並べるComposable。
 * 縦並びと横並びの両方で同じ見た目にするため、1か所へまとめている。
 */
@Composable
private fun NextRingRow(
    time: String,
    style: TextStyle,
    iconSize: Dp,
    iconSpacing: Dp,
    modifier: GlanceModifier = GlanceModifier,
) {
    Row(
        modifier = modifier,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Image(
            provider = ImageProvider(R.drawable.ic_widget_alarm),
            contentDescription = null,
            modifier = GlanceModifier.size(iconSize),
            colorFilter = ColorFilter.tint(style.color),
        )
        Spacer(GlanceModifier.width(iconSpacing))
        Text(text = time, style = style, maxLines = 1)
    }
}
