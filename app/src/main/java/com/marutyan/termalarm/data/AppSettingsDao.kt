package com.marutyan.termalarm.data

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import kotlinx.coroutines.flow.Flow

/**
 * app_settingsテーブル(常に1行)へのアクセスを定義するDAO。SettingsRepositoryから利用する。
 */
@Dao
interface AppSettingsDao {
    /** 設定の1行を流す。まだ一度も保存していなければnullが届く。 */
    @Query("SELECT * FROM app_settings WHERE id = ${AppSettingsEntity.SINGLE_ROW_ID}")
    fun observe(): Flow<AppSettingsEntity?>

    /** 今の1行を1回だけ読む。読み書きを1つのトランザクションにまとめる[update]で使う。 */
    @Query("SELECT * FROM app_settings WHERE id = ${AppSettingsEntity.SINGLE_ROW_ID}")
    suspend fun get(): AppSettingsEntity?

    /** 1行しか持たないため、無ければ足し、あれば置き換える。画面からの変更は[update]を通す。 */
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(entity: AppSettingsEntity)

    /**
     * DBの今の値を読み、transformで書き換えて保存するまでを1つのトランザクションで行う。
     * 画面が持つ古い値から1行を作り直すと、続けて操作したときに先の変更を消してしまうため、必ずDBから読み直す。
     * まだ1行も無いときはtransformへnullを渡す。
     */
    @Transaction
    suspend fun update(transform: (AppSettingsEntity?) -> AppSettingsEntity) {
        upsert(transform(get()))
    }
}
