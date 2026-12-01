package com.liyuqihxc.voxledger.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.Query
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

@Dao
interface TransactionDao {

    @Insert
    suspend fun insertAll(txs: List<TransactionEntity>): List<Long>

    @Insert
    suspend fun insertRestored(txs: List<TransactionEntity>)

    @Update
    suspend fun update(tx: TransactionEntity)

    @Query("DELETE FROM transactions WHERE id = :id")
    suspend fun deleteById(id: Long)

    @Query("SELECT * FROM transactions WHERE id = :id")
    suspend fun getById(id: Long): TransactionEntity?

    @Query("SELECT * FROM transactions WHERE id = :id")
    fun observeById(id: Long): Flow<TransactionEntity?>

    @Query("SELECT * FROM transactions ORDER BY id")
    suspend fun snapshot(): List<TransactionEntity>

    @Query("SELECT COUNT(*) FROM transactions")
    suspend fun count(): Int

    @Query("DELETE FROM transactions")
    suspend fun clear()

    @Query("SELECT * FROM transactions ORDER BY dateEpochDay DESC, createdAtEpochMilli DESC")
    fun observeAll(): Flow<List<TransactionEntity>>

    @Query(
        "SELECT * FROM transactions WHERE dateEpochDay BETWEEN :startDay AND :endDay " +
            "ORDER BY dateEpochDay DESC, createdAtEpochMilli DESC"
    )
    fun observeBetween(startDay: Long, endDay: Long): Flow<List<TransactionEntity>>

    @Query("SELECT * FROM transactions WHERE reimbursable = 1 ORDER BY dateEpochDay DESC, createdAtEpochMilli DESC")
    fun observeReimbursable(): Flow<List<TransactionEntity>>
}

data class CategorySum(
    val category: String,
    val totalCents: Long,
)
