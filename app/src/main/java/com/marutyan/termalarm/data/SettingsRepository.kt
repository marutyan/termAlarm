package com.marutyan.termalarm.data

import com.marutyan.termalarm.domain.AppSettings
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

/**
 * アプリ全体の設定の永続化を担うリポジトリ。公開APIはdomain.AppSettingsのみを扱い、
 * Room固有の型(AppSettingsEntity)をui/settings層に漏らさない(AlarmRepository/WorldClockRepositoryと同じ方針)。
 */
class SettingsRepository(private val dao: AppSettingsDao) {

    // 未設定(初回起動)なら既定値(AppSettings())を返す
    fun observe(): Flow<AppSettings> = dao.observe().map { it?.toDomain() ?: AppSettings() }

    /**
     * 保存されている設定を読み、transformで変えた結果を保存する。読みと書きは1つのトランザクションで行う。
     * 画面の表示用の値（読み込み前は既定値）から作り直さないため、続けて操作しても、
     * 読み込みの前に操作しても、ほかの項目を消さない。未保存なら既定値に対して変える。
     */
    suspend fun update(transform: (AppSettings) -> AppSettings) =
        dao.update { current -> transform(current?.toDomain() ?: AppSettings()).toEntity() }
}
