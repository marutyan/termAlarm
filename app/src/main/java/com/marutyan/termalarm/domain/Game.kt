package com.marutyan.termalarm.domain

import java.text.Normalizer
import kotlin.random.Random

// 書き写しゲームで使う文字種。紛らわしい0/Oや1/lは避けず単純に全大文字英数字とする（難易度調整はしない、docs/SPEC.md）
private const val TRANSCRIBE_CHARSET = "ABCDEFGHIJKLMNOPQRSTUVWXYZ0123456789"

// 書き写しゲームの文字数（SPEC「ランダムな英数字8文字」）
private const val TRANSCRIBE_LENGTH = 8

// 順にタップゲームで並べる数の範囲（SPEC「ばらばらに並んだ1〜12」）
private const val SEQUENTIAL_TAP_MAX = 12

// 端末を振るゲームで要求する回数。難易度調整はせず1問固定にする（docs/SPEC.md「ゲームの実装方針」）
private const val SHAKE_REQUIRED_COUNT = 10

// 図形を数えるゲームで並べる図形の総数
private const val COUNT_SHAPES_TOTAL = 12

/**
 * 色と文字ゲーム（ストループ）で使う色。文字の意味と文字色を、この中からずらして選ぶ。
 *
 * 名前と実際の色を1つにまとめている。以前は名前の一覧をここに、色の値を画面側に
 * 別々に持っていたため、色を足しても画面側の対応を忘れると、その色だけ黙って
 * 白い文字で出てしまう状態だった。
 *
 * @property label 画面に出す色の名前
 * @property rgb 文字を塗る色。0xAARRGGBB形式で、画面側でColorへ変換して使う
 */
enum class StroopColor(val label: String, val rgb: Long) {
    RED("赤", 0xFFE53935),
    BLUE("青", 0xFF1E88E5),
    GREEN("緑", 0xFF43A047),
    YELLOW("黄", 0xFFFDD835),
    PURPLE("紫", 0xFF8E24AA),
    ORANGE("橙", 0xFFFB8C00),
}

// 光った順を再現ゲームの1問目で光らせる数の個数。短期記憶として負荷が高すぎず寝起きに集中を要する5つとする。
private const val SEQUENCE_RECALL_BASE_LENGTH = 5

// 光った順を再現ゲームで光らせる数の上限。画面のセルは1〜9の9個で、同じ数は2回光らせないため9を超えられない
private const val SEQUENCE_RECALL_MAX_LENGTH = 9

// 足し算・引き算で使う数の範囲（2桁）。上限は含まない
private const val ADD_SUB_OPERAND_MIN = 10
private const val ADD_SUB_OPERAND_UNTIL = 100

// 掛け算の2桁側（割り算では答え）の範囲。上限は含まない。
// 十の位を1か2に抑え、九九2回と足し算1回で解ける手間にして、2桁どうしの足し算・引き算とそろえる
private const val MUL_DIV_TWO_DIGIT_MIN = 11
private const val MUL_DIV_TWO_DIGIT_UNTIL = 30

// 掛け算の1桁側（割り算では割る数）の範囲。上限は含まない。×1と×2は手間が少なすぎるため外す
private const val MUL_DIV_ONE_DIGIT_MIN = 3
private const val MUL_DIV_ONE_DIGIT_UNTIL = 10

// 神経衰弱ゲームでそろえるペアの総数。3×4の12枚を6種類の絵柄2枚ずつで構成するために用いる。
private const val MEMORY_PAIRS_COUNT = 6

// 歩くゲームで要求する歩数。ベッドから起きて歩行を促すために既定で30歩を要求する。
private const val WALK_REQUIRED_STEPS = 30

/**
 * 当日終了の前に挟むゲームの種類（docs/SPEC.md「ゲーム」）。出題のたびにこの中からランダムに1つ選ぶ。
 */
enum class GameType {
    ARITHMETIC, // 計算
    SEQUENTIAL_TAP, // 順にタップ
    TRANSCRIBE, // 書き写し
    SHAKE_DEVICE, // 端末を振る
    COUNT_SHAPES, // 図形を数える
    COLOR_WORD, // 色と文字（文字色を答える）
    MIRROR_TEXT, // 鏡文字（反転表示された英数字を入力する）
    SEQUENCE_RECALL, // 光った順を再現（点灯順と同じ順にタップする）
    MEMORY_PAIRS, // 神経衰弱（3×4の伏せ札から同じ絵柄のペアをすべてそろえる）
    WALK, // 歩く（端末を持って規定歩数歩く）
}

// 図形を数えるゲームで出す図形の種類
enum class ShapeKind { CIRCLE, SQUARE, TRIANGLE, STAR }

// 計算ゲームの演算の種類。画面はこれを見て記号（+ − × ÷）を出す
enum class ArithmeticOperator { PLUS, MINUS, TIMES, DIVIDE }

/**
 * 加速度センサーが無いと出題できない種類。
 * 設定画面の「最後の1つは外せない」判定と、出題する種類の絞り込みの両方がこの集合を使う。
 */
val ACCELEROMETER_GAME_TYPES: Set<GameType> = setOf(GameType.SHAKE_DEVICE, GameType.WALK)

/**
 * 有効にした種類のうち、この端末で実際に出題できる種類を返す。
 * 加速度センサーが無い（または使えない）端末では、振ると歩くを除く。
 */
fun playableGameTypes(enabled: Set<GameType>, hasAccelerometer: Boolean): Set<GameType> =
    if (hasAccelerometer) enabled else enabled - ACCELEROMETER_GAME_TYPES

/**
 * その種類をこの端末で選べるかを返す。加速度センサーが無い（または使えない）端末では、振ると歩くを選べない。
 * 設定画面の見た目（薄くするか）と切り替えの可否で、同じ規則を使うために置く。
 */
fun isGameAvailableOnDevice(game: GameType, hasAccelerometer: Boolean): Boolean =
    hasAccelerometer || game !in ACCELEROMETER_GAME_TYPES

/**
 * 設定画面でgameの有効・無効を切り替えてよいかを返す。
 * 外した結果、この端末で出題できる種類が0になる操作だけを拒む。
 * センサーが無い端末では、出題できない種類は切り替えの対象にしない。
 */
fun canToggleGame(enabled: Set<GameType>, game: GameType, hasAccelerometer: Boolean): Boolean {
    if (!isGameAvailableOnDevice(game, hasAccelerometer)) return false
    if (game !in enabled) return true
    return playableGameTypes(enabled - game, hasAccelerometer).isNotEmpty()
}

/**
 * 1問分のデータ。種類ごとに画面表示へ必要な情報だけを持ち、正誤判定は共通のcorrectAnswerとjudgeGameAnswer()で行う。
 * 画面はtypeを見て対応するゲームを出し、ユーザーの回答をjudgeGameAnswer()へ渡す。
 *
 * 同じ種類の問題はdata classの比較で等しくなることがある（振るや歩くは毎回同じ値になる）。
 * 画面の状態を出題ごとに作り直すときは、問題の値ではなく出題ごとの番号で区別する。
 */
sealed class GameQuestion(val type: GameType) {
    abstract val correctAnswer: String

    // 四則演算の1問。「left operator right」の式を表し、correctAnswerは計算結果（0以上の整数）の文字列
    data class Arithmetic(
        val left: Int,
        val right: Int,
        val operator: ArithmeticOperator,
        override val correctAnswer: String,
    ) : GameQuestion(GameType.ARITHMETIC)

    // ばらばらに並んだ1〜12を昇順にタップさせる。shuffledNumbersが画面に並べる順、
    // correctAnswerはユーザーが昇順にタップした結果と同じ形式（カンマ区切りの昇順文字列）で比較する
    data class SequentialTap(
        val shuffledNumbers: List<Int>,
        override val correctAnswer: String,
    ) : GameQuestion(GameType.SEQUENTIAL_TAP)

    // ランダムな英数字8文字を見て入力させる。correctAnswerは表示した文字列そのもの
    data class Transcribe(val text: String) : GameQuestion(GameType.TRANSCRIBE) {
        override val correctAnswer: String get() = text
    }

    // 加速度センサーで規定回数振らせる。correctAnswerは必要な振動回数の文字列
    data class ShakeDevice(val requiredShakes: Int) : GameQuestion(GameType.SHAKE_DEVICE) {
        override val correctAnswer: String get() = requiredShakes.toString()
    }

    // 混在する図形からtargetの個数を数えさせる。correctAnswerは個数の文字列
    data class CountShapes(
        val shapes: List<ShapeKind>,
        val target: ShapeKind,
        override val correctAnswer: String,
    ) : GameQuestion(GameType.COUNT_SHAPES)

    // 文字の意味(word)と文字色(displayColor)が異なる語を見せ、文字色を選択肢から選ばせる
    data class ColorWord(
        val word: String,
        val displayColor: StroopColor,
        val choices: List<String>,
        override val correctAnswer: String,
    ) : GameQuestion(GameType.COLOR_WORD)

    /**
     * 左右反転して表示された英数字8文字を読み取って入力させる問題データ。
     * 表示用の文字列そのものを正解として保持し、画面側の描画で反転させる。
     */
    data class MirrorText(val text: String) : GameQuestion(GameType.MIRROR_TEXT) {
        override val correctAnswer: String get() = text
    }

    /**
     * 1〜9の中から重複なしで選んだ並びを記憶させ、同じ順にタップさせる問題データ。
     * 並びの長さは同じ鳴動の中で問題が進むほど伸びる（[sequenceRecallLength]）。
     * 順番のリストを保持し、画面が点灯させた順と同じカンマ区切りの文字列を正解として判定に用いる。
     */
    data class SequenceRecall(
        val sequence: List<Int>,
        override val correctAnswer: String,
    ) : GameQuestion(GameType.SEQUENCE_RECALL)

    /**
     * 3×4の12枚（6種類の絵柄各2枚）から全ペアをそろえさせる神経衰弱の問題データ。
     * 0〜5の絵柄の並びを保持し、全ペアをそろえたことを示すペア数の文字列（"6"）を正解として判定に用いる。
     */
    data class MemoryPairs(
        val cards: List<Int>,
        override val correctAnswer: String,
    ) : GameQuestion(GameType.MEMORY_PAIRS) {
        /** そろえるペアの数。1種類の絵柄は2枚ずつ入る。 */
        val pairCount: Int get() = cards.size / 2
    }

    /**
     * 端末を持って規定の歩数だけ歩かせる問題データ。
     * 達成に必要な歩数を保持し、その歩数と同じ数値文字列を正解として判定に用いる。
     */
    data class Walk(val requiredSteps: Int) : GameQuestion(GameType.WALK) {
        override val correctAnswer: String get() = requiredSteps.toString()
    }
}

/**
 * 四則演算を1問作る。演算は4種類から等しい確率で選ぶ。
 * 回答用のテンキーに符号も小数点も無いため、答えは必ず0以上の整数にする。
 */
private fun generateArithmetic(random: Random): GameQuestion.Arithmetic =
    when (ArithmeticOperator.entries[random.nextInt(ArithmeticOperator.entries.size)]) {
        ArithmeticOperator.PLUS -> {
            val a = random.nextInt(ADD_SUB_OPERAND_MIN, ADD_SUB_OPERAND_UNTIL)
            val b = random.nextInt(ADD_SUB_OPERAND_MIN, ADD_SUB_OPERAND_UNTIL)
            GameQuestion.Arithmetic(a, b, ArithmeticOperator.PLUS, (a + b).toString())
        }
        ArithmeticOperator.MINUS -> {
            val a = random.nextInt(ADD_SUB_OPERAND_MIN, ADD_SUB_OPERAND_UNTIL)
            val b = random.nextInt(ADD_SUB_OPERAND_MIN, ADD_SUB_OPERAND_UNTIL)
            // 答えが負にならないよう大きい方を左に置く。寝起きに負の数を計算させる必要も無い
            val left = maxOf(a, b)
            val right = minOf(a, b)
            GameQuestion.Arithmetic(left, right, ArithmeticOperator.MINUS, (left - right).toString())
        }
        ArithmeticOperator.TIMES -> {
            val twoDigit = random.nextInt(MUL_DIV_TWO_DIGIT_MIN, MUL_DIV_TWO_DIGIT_UNTIL)
            val oneDigit = random.nextInt(MUL_DIV_ONE_DIGIT_MIN, MUL_DIV_ONE_DIGIT_UNTIL)
            GameQuestion.Arithmetic(twoDigit, oneDigit, ArithmeticOperator.TIMES, (twoDigit * oneDigit).toString())
        }
        ArithmeticOperator.DIVIDE -> {
            // 掛け算の逆として作る。割られる数を答えと割る数の積にするため、必ず割り切れて答えは正の整数になる
            val quotient = random.nextInt(MUL_DIV_TWO_DIGIT_MIN, MUL_DIV_TWO_DIGIT_UNTIL)
            val divisor = random.nextInt(MUL_DIV_ONE_DIGIT_MIN, MUL_DIV_ONE_DIGIT_UNTIL)
            GameQuestion.Arithmetic(quotient * divisor, divisor, ArithmeticOperator.DIVIDE, quotient.toString())
        }
    }

// 1〜12をシャッフルして並べ、昇順タップの正解列（"1,2,...,12"）を持つ問題を作る
private fun generateSequentialTap(random: Random): GameQuestion.SequentialTap {
    val numbers = (1..SEQUENTIAL_TAP_MAX).toList()
    val shuffled = numbers.shuffled(random)
    return GameQuestion.SequentialTap(shuffled, numbers.joinToString(","))
}

// 書き写しと鏡文字で出す、ランダムな英数字8文字を作る
private fun randomAlphanumeric(random: Random): String =
    (1..TRANSCRIBE_LENGTH).map { TRANSCRIBE_CHARSET[random.nextInt(TRANSCRIBE_CHARSET.length)] }.joinToString("")

// 端末を振るゲームの問題を作る（回数は固定）
private fun generateShakeDevice(): GameQuestion.ShakeDevice = GameQuestion.ShakeDevice(SHAKE_REQUIRED_COUNT)

// 図形をランダムに並べ、その中から選んだ1種類の個数を数えさせる問題を作る
private fun generateCountShapes(random: Random): GameQuestion.CountShapes {
    val shapes = (1..COUNT_SHAPES_TOTAL).map { ShapeKind.entries[random.nextInt(ShapeKind.entries.size)] }
    val target = ShapeKind.entries[random.nextInt(ShapeKind.entries.size)]
    val count = shapes.count { it == target }
    return GameQuestion.CountShapes(shapes, target, count.toString())
}

// 文字の意味と文字色が異なる語を1問作る（ストループ課題）
private fun generateColorWord(random: Random): GameQuestion.ColorWord {
    val colors = StroopColor.entries
    val word = colors[random.nextInt(colors.size)]
    // 表示色は語の意味と必ず異なるものにする（同じだと文字色を問う意味がなくなるため）
    val others = colors.filter { it != word }
    val displayColor = others[random.nextInt(others.size)]
    return GameQuestion.ColorWord(
        word = word.label,
        displayColor = displayColor,
        choices = colors.map { it.label },
        correctAnswer = displayColor.label,
    )
}

/**
 * 光った順を再現ゲームで光らせる数の個数を返す。questionIndexは同じ鳴動の中での問題番号（0始まり）。
 * 1問目は5つで、問題が進むたびに1つずつ伸ばし、セルの数（9）で止める。
 */
fun sequenceRecallLength(questionIndex: Int): Int =
    (SEQUENCE_RECALL_BASE_LENGTH + questionIndex.coerceAtLeast(0)).coerceAtMost(SEQUENCE_RECALL_MAX_LENGTH)

/**
 * 1〜9から重複なしでlength個選んだ並びを記憶・再現させるゲームの問題を生成する。
 * 選んだ数列を保持し、順序通りにカンマ区切りで結合した文字列を正解として返す。
 */
private fun generateSequenceRecall(random: Random, length: Int): GameQuestion.SequenceRecall {
    val sequence = (1..SEQUENCE_RECALL_MAX_LENGTH).toList().shuffled(random).take(length)
    return GameQuestion.SequenceRecall(sequence, sequence.joinToString(","))
}

/**
 * 3×4の12枚（6種類の絵柄各2枚）を並べた神経衰弱ゲームの問題を生成する。
 * 0〜5の絵柄番号を2枚ずつシャッフルしたリストを持ち、全ペア数である"6"を正解として返す。
 */
private fun generateMemoryPairs(random: Random): GameQuestion.MemoryPairs {
    val cards = (0 until MEMORY_PAIRS_COUNT).flatMap { listOf(it, it) }.shuffled(random)
    return GameQuestion.MemoryPairs(cards, MEMORY_PAIRS_COUNT.toString())
}

/**
 * 規定の歩数歩行させるゲームの問題を生成する。
 * 起床とベッドからの脱出を促すため、既定歩数（30歩）を要求する問題データを返す。
 */
private fun generateWalk(): GameQuestion.Walk = GameQuestion.Walk(WALK_REQUIRED_STEPS)

/**
 * allowedTypesの中からランダムに1つ選び、1問生成する。
 * 設定で有効にした種類や端末のセンサー有無に合わせて出題可能な種類から1問を取り出すために用いる。
 * 乱数はテストで再現できるようRandomを引数で受け取る。
 *
 * @param previousType 直前に出した問題の種類。毎回ちがう種類が出るよう、これは候補から外す（docs/SPEC.md「なぜ種類を増やすのか」）。
 *   ただし出題できる種類が1つだけのときは、同じ種類を続けて出す。
 * @param questionIndex 同じ鳴動の中での問題番号（0始まり）。光った順を再現の長さを決める。
 */
fun generateGameQuestion(
    random: Random,
    allowedTypes: Set<GameType>,
    previousType: GameType? = null,
    questionIndex: Int = 0,
): GameQuestion {
    require(allowedTypes.isNotEmpty()) { "allowedTypesが空のため出題できる種類がありません" }
    val candidates = (allowedTypes - setOfNotNull(previousType)).ifEmpty { allowedTypes }.toList()
    return when (candidates[random.nextInt(candidates.size)]) {
        GameType.ARITHMETIC -> generateArithmetic(random)
        GameType.SEQUENTIAL_TAP -> generateSequentialTap(random)
        GameType.TRANSCRIBE -> GameQuestion.Transcribe(randomAlphanumeric(random))
        GameType.SHAKE_DEVICE -> generateShakeDevice()
        GameType.COUNT_SHAPES -> generateCountShapes(random)
        GameType.COLOR_WORD -> generateColorWord(random)
        GameType.MIRROR_TEXT -> GameQuestion.MirrorText(randomAlphanumeric(random))
        GameType.SEQUENCE_RECALL -> generateSequenceRecall(random, sequenceRecallLength(questionIndex))
        GameType.MEMORY_PAIRS -> generateMemoryPairs(random)
        GameType.WALK -> generateWalk()
    }
}

/**
 * ユーザーの回答が正解か判定する。前後の空白を無視した完全一致で比較する。
 * 「順にタップ」はユーザーがタップした順序をcorrectAnswerと同じ形式（カンマ区切り）に整形して渡す前提。
 */
fun judgeGameAnswer(question: GameQuestion, answer: String): Boolean =
    normalizeAnswer(answer) == normalizeAnswer(question.correctAnswer)

/**
 * 比較の前に回答の表記ゆれをそろえる。
 * 日本語入力のまま全角で「ＡＢ１２」と打っても、半角の「AB12」と同じに扱うため、NFKCで半角へ寄せて大文字にする。
 * 正解の文字列は英大文字、数字、カンマ、色の名前だけなので、この変換で別の答えと重なることはない。
 */
private fun normalizeAnswer(text: String): String =
    Normalizer.normalize(text, Normalizer.Form.NFKC).trim().uppercase()
