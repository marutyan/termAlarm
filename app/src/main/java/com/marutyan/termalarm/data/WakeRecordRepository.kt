package com.marutyan.termalarm.data

import com.marutyan.termalarm.domain.RingRecord
import com.marutyan.termalarm.domain.SessionRecord
import com.marutyan.termalarm.domain.WakeAverages
import com.marutyan.termalarm.domain.averageWakeMetrics
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

/**
 * 起床記録および鳴動実績の永続化と集計アクセスを担うリポジトリ。
 * RingRecordDaoを通じて鳴動実績の保存と期間指定読み出しを行い、domainのSessionRecordや集計指標へ変換して提供する。
 */
class WakeRecordRepository(private val ringRecordDao: RingRecordDao) {

    /**
     * 鳴動1回分の実績を保存する。
     * 鳴動停止時または自動消音時に呼び出し、起床傾向集計の元データを蓄積するために用いる。
     * isWakeCheckは二度寝チェックの鳴動ならtrueにする。
     */
    suspend fun record(
        alarmId: Long,
        sessionStart: Long,
        scheduledAt: Long,
        stoppedAt: Long?,
        stopMethod: String,
        occurrenceIndex: Int,
        isWakeCheck: Boolean = false,
    ): Long {
        val entity = RingRecordEntity(
            alarmId = alarmId,
            sessionStart = sessionStart,
            scheduledAt = scheduledAt,
            stoppedAt = stoppedAt,
            stopMethod = stopMethod,
            occurrenceIndex = occurrenceIndex,
            isWakeCheck = isWakeCheck,
        )
        return ringRecordDao.insert(entity)
    }

    /**
     * 指定された日付期間（from〜to）に含まれるセッション記録のリストをFlowで監視する。
     * 今週や直近30日の起床実績を画面へリアクティブに反映するために用いる。
     */
    fun observeSessionsBetween(
        from: LocalDate,
        to: LocalDate,
        zoneId: ZoneId = ZoneId.systemDefault(),
    ): Flow<List<SessionRecord>> {
        return ringRecordDao.observeBetween(from.toEpochDay(), to.toEpochDay()).map { entities ->
            toSessionRecords(entities, zoneId)
        }
    }

    /**
     * 指定されたセッション群から平均起床指標（平均起床回・平均所要分数）を求める。
     * domain.WakeRecord.ktのaverageWakeMetricsを呼び出して結果を返す。
     */
    fun calculateAverages(sessions: List<SessionRecord>): WakeAverages? =
        averageWakeMetrics(sessions)

    /**
     * RingRecordEntityのリストを同一セッションごとにグループ化し、domainのSessionRecordのリストへ変換する。
     * 鳴動記録をセッション単位のまとまりに再構成するために用いる。並びは開始日、範囲の開始時刻の順。
     */
    private fun toSessionRecords(
        entities: List<RingRecordEntity>,
        zoneId: ZoneId,
    ): List<SessionRecord> =
        entities
            .groupBy { it.alarmId to it.sessionStart }
            .mapNotNull { (key, records) -> toSessionRecord(key.first, key.second, records, zoneId) }
            .sortedWith(compareBy({ it.sessionStart }, { it.rangeStartAt }))

    /**
     * 1つのセッション（同じタームと開始日）に属する鳴動記録をSessionRecordへまとめる。
     * 二度寝チェックの記録は通常の回と分け、起床の集計に混ざらないようにする。
     * 通常の回が1件も無い（二度寝チェックだけが残っている）場合は、集計できないためnullを返す。
     */
    private fun toSessionRecord(
        alarmId: Long,
        sessionStartEpochDay: Long,
        records: List<RingRecordEntity>,
        zoneId: ZoneId,
    ): SessionRecord? {
        val (wakeChecks, rings) = records
            .sortedBy { it.occurrenceIndex }
            .map { toRingRecord(it, zoneId) }
            .partition { it.isWakeCheck }
        if (rings.isEmpty()) return null

        // 範囲の開始時刻は、記録された1回目の鳴動時刻とする。タームの1回目は範囲の開始ちょうどに鳴る。
        // いまのタームの設定から計算していたときは、開始時刻を後から変えると
        // 過去の記録の「開始から何分で起きたか」まで遡って変わってしまっていた。
        // ringsは回数の昇順なので先頭が1回目になる。1回目が記録されていない場合は、
        // 残っている中でいちばん早い鳴動で代用することになる
        return SessionRecord(
            alarmId = alarmId,
            sessionStart = LocalDate.ofEpochDay(sessionStartEpochDay),
            rangeStartAt = rings.first().scheduledAt,
            rings = rings,
            wakeChecks = wakeChecks,
        )
    }

    /**
     * 保存した鳴動記録1件を、指定したタイムゾーンの時刻を持つdomainのRingRecordへ変換する。
     */
    private fun toRingRecord(entity: RingRecordEntity, zoneId: ZoneId): RingRecord =
        RingRecord(
            scheduledAt = Instant.ofEpochMilli(entity.scheduledAt).atZone(zoneId),
            stoppedAt = entity.stoppedAt?.let { Instant.ofEpochMilli(it).atZone(zoneId) },
            stopMethod = stopMethodFromStored(entity.stopMethod),
            occurrenceIndex = entity.occurrenceIndex,
            isWakeCheck = entity.isWakeCheck,
        )
}
