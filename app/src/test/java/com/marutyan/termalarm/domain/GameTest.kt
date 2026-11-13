package com.marutyan.termalarm.domain

import kotlin.random.Random
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

// 指定した1種類だけを許可してgenerateGameQuestionを呼ぶテスト用ヘルパー。
private fun onlyType(type: GameType, random: Random): GameQuestion =
    generateGameQuestion(random, allowedTypes = setOf(type))

class GameTest {

    // 期待値は製品の生成処理を使わず、式から直接計算する
    private fun evaluate(q: GameQuestion.Arithmetic): Int = when (q.operator) {
        ArithmeticOperator.PLUS -> q.left + q.right
        ArithmeticOperator.MINUS -> q.left - q.right
        ArithmeticOperator.TIMES -> q.left * q.right
        ArithmeticOperator.DIVIDE -> q.left / q.right
    }

    // 多数のseedで作った計算問題。演算ごとの不変条件を確かめるのに使う
    private fun manyArithmetic(): List<GameQuestion.Arithmetic> =
        (0 until 2000).map { seed -> onlyType(GameType.ARITHMETIC, Random(seed)) as GameQuestion.Arithmetic }

    @Test
    fun `計算問題は式から計算した値だけが正解になる`() {
        for (q in manyArithmetic()) {
            val expected = evaluate(q)
            assertEquals("$q", expected.toString(), q.correctAnswer)
            assertTrue(judgeGameAnswer(q, expected.toString()))
            assertFalse(judgeGameAnswer(q, (expected + 1).toString()))
            assertFalse(judgeGameAnswer(q, (expected - 1).toString()))
        }
    }

    @Test
    fun `計算問題は四則演算のすべてが出る`() {
        assertEquals(ArithmeticOperator.entries.toSet(), manyArithmetic().map { it.operator }.toSet())
    }

    // 割り算は割り切れるものだけを出す。余りがあると答えが整数で1つに決まらない
    @Test
    fun `割り算は必ず割り切れて答えは正の整数になる`() {
        val divisions = manyArithmetic().filter { it.operator == ArithmeticOperator.DIVIDE }
        assertTrue(divisions.isNotEmpty())
        for (q in divisions) {
            assertEquals("$q は割り切れない", 0, q.left % q.right)
            assertEquals(q.left / q.right, q.correctAnswer.toInt())
            assertTrue("$q の答えが正でない", q.correctAnswer.toInt() > 0)
            assertTrue("$q の割る数が範囲外", q.right in 3..9)
            assertTrue("$q の答えが範囲外", q.correctAnswer.toInt() in 11..29)
        }
    }

    @Test
    fun `掛け算は2桁と1桁の積で答えは正の整数になる`() {
        val products = manyArithmetic().filter { it.operator == ArithmeticOperator.TIMES }
        assertTrue(products.isNotEmpty())
        for (q in products) {
            assertTrue("$q の2桁側が範囲外", q.left in 11..29)
            assertTrue("$q の1桁側が範囲外", q.right in 3..9)
            assertTrue("$q の答えが正でない", q.correctAnswer.toInt() > 0)
        }
    }

    @Test
    fun `足し算と引き算は2桁どうしの式になる`() {
        val addSub = manyArithmetic().filter { it.operator == ArithmeticOperator.PLUS || it.operator == ArithmeticOperator.MINUS }
        assertTrue(addSub.isNotEmpty())
        for (q in addSub) {
            assertTrue("$q", q.left in 10..99)
            assertTrue("$q", q.right in 10..99)
        }
    }

    @Test
    fun `順にタップは1から12のシャッフルで正解は昇順の並び`() {
        val q = onlyType(GameType.SEQUENTIAL_TAP, Random(2)) as GameQuestion.SequentialTap
        assertEquals((1..12).toList(), q.shuffledNumbers.sorted())
        assertEquals("1,2,3,4,5,6,7,8,9,10,11,12", q.correctAnswer)

        assertTrue(judgeGameAnswer(q, "1,2,3,4,5,6,7,8,9,10,11,12"))
        assertFalse(judgeGameAnswer(q, "2,1,3,4,5,6,7,8,9,10,11,12"))
    }

    @Test
    fun `書き写しは8文字でユーザー入力が完全一致すれば正解`() {
        val q = onlyType(GameType.TRANSCRIBE, Random(3)) as GameQuestion.Transcribe
        assertEquals(8, q.text.length)

        assertTrue(judgeGameAnswer(q, q.text))
        assertFalse(judgeGameAnswer(q, "DIFFERENT"))
    }

    @Test
    fun `端末を振るは規定回数に達したら正解`() {
        val q = onlyType(GameType.SHAKE_DEVICE, Random(4)) as GameQuestion.ShakeDevice
        assertTrue(q.requiredShakes > 0)

        assertTrue(judgeGameAnswer(q, q.requiredShakes.toString()))
        assertFalse(judgeGameAnswer(q, (q.requiredShakes - 1).toString()))
    }

    @Test
    fun `図形を数えるはtargetの出現数が正解`() {
        val q = onlyType(GameType.COUNT_SHAPES, Random(5)) as GameQuestion.CountShapes
        val actualCount = q.shapes.count { it == q.target }
        assertEquals(actualCount.toString(), q.correctAnswer)
        assertEquals(12, q.shapes.size)

        assertTrue(judgeGameAnswer(q, actualCount.toString()))
        assertFalse(judgeGameAnswer(q, (actualCount + 1).toString()))
    }

    @Test
    fun `色と文字は文字色が正解で語の意味とは異なる色になる`() {
        val q = onlyType(GameType.COLOR_WORD, Random(6)) as GameQuestion.ColorWord
        assertNotEquals(q.word, q.displayColor.label)
        assertTrue(q.displayColor.label in q.choices)
        assertEquals(q.displayColor.label, q.correctAnswer)

        assertTrue(judgeGameAnswer(q, q.displayColor.label))
        assertFalse(judgeGameAnswer(q, q.word))
    }

    @Test
    fun `色と文字の選択肢はすべて実際の色を持つ`() {
        // 名前の一覧と色の値を別々に持っていたとき、名前を足しても画面側が
        // 対応していないと黙って白い文字で出ていた。取りこぼしが起きない形を固定する
        val labels = StroopColor.entries.map { it.label }
        val q = onlyType(GameType.COLOR_WORD, Random(6)) as GameQuestion.ColorWord
        assertEquals(labels, q.choices)
        assertTrue(StroopColor.entries.all { it.rgb != 0L })
    }

    @Test
    fun `鏡文字は英数字8文字であり表示した文字列と同じ入力で正解になる`() {
        val q = onlyType(GameType.MIRROR_TEXT, Random(10)) as GameQuestion.MirrorText
        assertEquals(8, q.text.length)
        assertEquals(q.text, q.correctAnswer)

        assertTrue(judgeGameAnswer(q, q.text))
        assertFalse(judgeGameAnswer(q, "DIFFERENT"))
    }

    // 日本語入力のまま打つと全角の英数字が入る。見た目どおりに打てていれば正解にする
    @Test
    fun `書き写しと鏡文字は全角や小文字で入力しても同じ文字なら正解になる`() {
        val transcribe = GameQuestion.Transcribe("AB12CD34")
        val mirror = GameQuestion.MirrorText("XY9Z0W7Q")

        assertTrue(judgeGameAnswer(transcribe, "ＡＢ１２ＣＤ３４"))
        assertTrue(judgeGameAnswer(transcribe, "ab12cd34"))
        assertTrue(judgeGameAnswer(transcribe, "ａｂ１２ｃｄ３４"))
        assertTrue(judgeGameAnswer(mirror, "ＸＹ９Ｚ０Ｗ７Ｑ"))
        // 全角でも違う文字なら不正解のまま
        assertFalse(judgeGameAnswer(transcribe, "ＡＢ１２ＣＤ３５"))
        assertFalse(judgeGameAnswer(mirror, "ＸＹ９Ｚ０Ｗ７"))
    }

    @Test
    fun `センサーのある端末では有効にした種類がそのまま出題できる`() {
        val enabled = setOf(GameType.ARITHMETIC, GameType.SHAKE_DEVICE, GameType.WALK)
        assertEquals(enabled, playableGameTypes(enabled, hasAccelerometer = true))
    }

    @Test
    fun `センサーの無い端末では振ると歩くを出題できる種類から除く`() {
        val enabled = setOf(GameType.ARITHMETIC, GameType.SHAKE_DEVICE, GameType.WALK)
        assertEquals(setOf(GameType.ARITHMETIC), playableGameTypes(enabled, hasAccelerometer = false))
    }

    @Test
    fun `出題できる最後の1つは外せないがそれ以外は切り替えられる`() {
        val enabled = setOf(GameType.ARITHMETIC)
        assertFalse(canToggleGame(enabled, GameType.ARITHMETIC, hasAccelerometer = true))
        // 有効にする方向はいつでもできる
        assertTrue(canToggleGame(enabled, GameType.TRANSCRIBE, hasAccelerometer = true))
        assertTrue(canToggleGame(setOf(GameType.ARITHMETIC, GameType.TRANSCRIBE), GameType.ARITHMETIC, hasAccelerometer = true))
    }

    // センサーの無い端末で振るが有効のまま残っていると、件数では2つでも出題できるのは1つしかない
    @Test
    fun `センサーの無い端末では出題できない種類を数えずに最後の1つを判定する`() {
        val enabled = setOf(GameType.ARITHMETIC, GameType.SHAKE_DEVICE)
        assertFalse(canToggleGame(enabled, GameType.ARITHMETIC, hasAccelerometer = false))
        // 同じ設定でもセンサーがあれば振るが残るので外せる
        assertTrue(canToggleGame(enabled, GameType.ARITHMETIC, hasAccelerometer = true))
    }

    @Test
    fun `センサーの無い端末では振ると歩くだけを選べない`() {
        assertFalse(isGameAvailableOnDevice(GameType.SHAKE_DEVICE, hasAccelerometer = false))
        assertFalse(isGameAvailableOnDevice(GameType.WALK, hasAccelerometer = false))
        assertTrue(isGameAvailableOnDevice(GameType.ARITHMETIC, hasAccelerometer = false))
        assertTrue(isGameAvailableOnDevice(GameType.SHAKE_DEVICE, hasAccelerometer = true))
        assertTrue(isGameAvailableOnDevice(GameType.WALK, hasAccelerometer = true))
    }

    @Test
    fun `センサーの無い端末では振ると歩くを切り替えられない`() {
        val enabled = setOf(GameType.ARITHMETIC, GameType.SHAKE_DEVICE)
        assertFalse(canToggleGame(enabled, GameType.SHAKE_DEVICE, hasAccelerometer = false))
        assertFalse(canToggleGame(enabled, GameType.WALK, hasAccelerometer = false))
    }

    @Test
    fun `センサーのある端末で振るだけが有効なら振るは外せない`() {
        assertFalse(canToggleGame(setOf(GameType.SHAKE_DEVICE), GameType.SHAKE_DEVICE, hasAccelerometer = true))
    }

    @Test
    fun `光った順を再現は1から9から重複なしで5つを選んでいる`() {
        val q = onlyType(GameType.SEQUENCE_RECALL, Random(20)) as GameQuestion.SequenceRecall
        assertEquals(5, q.sequence.size)
        assertEquals(5, q.sequence.toSet().size)
        assertTrue(q.sequence.all { it in 1..9 })
    }

    @Test
    fun `光った順を再現は同じ並びをカンマ区切りで渡すと正解になり順を入れ替えると不正解になる`() {
        val q = onlyType(GameType.SEQUENCE_RECALL, Random(20)) as GameQuestion.SequenceRecall
        val correct = q.sequence.joinToString(",")
        val swapped = q.sequence.reversed().joinToString(",")

        assertTrue(judgeGameAnswer(q, correct))
        assertFalse(judgeGameAnswer(q, swapped))

        // 固定の具体値による直接検証
        val manual = GameQuestion.SequenceRecall(listOf(1, 3, 5, 7, 9), "1,3,5,7,9")
        assertTrue(judgeGameAnswer(manual, "1,3,5,7,9"))
        assertFalse(judgeGameAnswer(manual, "9,7,5,3,1"))
    }

    @Test
    fun `神経衰弱は12枚で6種類の絵柄が2枚ずつ入っている`() {
        val q = onlyType(GameType.MEMORY_PAIRS, Random(30)) as GameQuestion.MemoryPairs
        assertEquals(12, q.cards.size)
        val distinctKinds = q.cards.toSet()
        assertEquals(setOf(0, 1, 2, 3, 4, 5), distinctKinds)
        for (kind in 0..5) {
            assertEquals(2, q.cards.count { it == kind })
        }
    }

    @Test
    fun `神経衰弱は6で正解になる`() {
        val q = onlyType(GameType.MEMORY_PAIRS, Random(30)) as GameQuestion.MemoryPairs
        assertEquals("6", q.correctAnswer)

        assertEquals(6, q.pairCount)
        assertTrue(judgeGameAnswer(q, "6"))
        assertFalse(judgeGameAnswer(q, "5"))
        assertFalse(judgeGameAnswer(q, "0"))
    }

    @Test
    fun `歩くは必要な歩数と同じ数を渡すと正解になる`() {
        val q = onlyType(GameType.WALK, Random(40)) as GameQuestion.Walk
        assertEquals(30, q.requiredSteps)
        assertEquals("30", q.correctAnswer)

        assertTrue(judgeGameAnswer(q, "30"))
        assertFalse(judgeGameAnswer(q, "29"))
        assertFalse(judgeGameAnswer(q, "31"))
    }

    @Test
    fun `allowedTypesに1種類だけ渡すと必ずその種類が出る`() {
        val random = Random(42)
        repeat(50) {
            val q = generateGameQuestion(random, allowedTypes = setOf(GameType.WALK))
            assertEquals(GameType.WALK, q.type)
        }
    }

    @Test
    fun `allowedTypesが空のとき例外になる`() {
        assertThrows(IllegalArgumentException::class.java) {
            generateGameQuestion(Random(7), allowedTypes = emptySet())
        }
    }

    // 回答用のテンキーに符号が無いため、答えは負になってはならない。
    // 1問だけでは偶然通るので、多数のseedで不変条件が保たれることを確かめる。
    @Test
    fun `計算の答えが負にならない`() {
        for (q in manyArithmetic()) {
            assertTrue("答えが負になった: $q", q.correctAnswer.toInt() >= 0)
            if (q.operator == ArithmeticOperator.MINUS) {
                assertTrue("左辺が右辺より小さい: $q", q.left >= q.right)
            }
        }
    }

    // 毎回ちがう種類が出ることが慣れへの対策になる（docs/SPEC.md「なぜ種類を増やすのか」）
    @Test
    fun `前の問題と同じ種類は続けて出さない`() {
        val allowed = setOf(GameType.ARITHMETIC, GameType.TRANSCRIBE, GameType.COLOR_WORD)
        repeat(300) { seed ->
            for (previous in allowed) {
                val q = generateGameQuestion(Random(seed), allowed, previousType = previous)
                assertNotEquals("seed=$seed", previous, q.type)
            }
        }
    }

    @Test
    fun `出題できる種類が1つだけなら同じ種類を続けて出す`() {
        repeat(20) { seed ->
            val q = generateGameQuestion(Random(seed), setOf(GameType.COLOR_WORD), previousType = GameType.COLOR_WORD)
            assertEquals(GameType.COLOR_WORD, q.type)
        }
    }

    @Test
    fun `前の種類が出題できる種類に無ければそのまま選ぶ`() {
        val q = generateGameQuestion(Random(1), setOf(GameType.TRANSCRIBE), previousType = GameType.SHAKE_DEVICE)
        assertEquals(GameType.TRANSCRIBE, q.type)
    }

    // SPEC「長さが伸びる」。同じ鳴動の中で問題が進むほど1つずつ伸び、セルの数9で止まる
    @Test
    fun `光った順を再現の長さは問題が進むほど伸びて9で止まる`() {
        assertEquals(5, sequenceRecallLength(0))
        assertEquals(6, sequenceRecallLength(1))
        assertEquals(7, sequenceRecallLength(2))
        assertEquals(9, sequenceRecallLength(4))
        assertEquals(9, sequenceRecallLength(10))
    }

    @Test
    fun `光った順を再現は問題番号に応じた長さで重複の無い並びを作る`() {
        for (index in 0..6) {
            val q = generateGameQuestion(Random(index), setOf(GameType.SEQUENCE_RECALL), questionIndex = index)
                as GameQuestion.SequenceRecall
            val expectedLength = minOf(5 + index, 9)
            assertEquals(expectedLength, q.sequence.size)
            assertEquals(expectedLength, q.sequence.toSet().size)
            assertTrue(q.sequence.all { it in 1..9 })
        }
    }
}
