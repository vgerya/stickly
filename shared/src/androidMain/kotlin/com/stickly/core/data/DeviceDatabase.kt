package com.stickly.core.data

import android.content.Context
import android.util.Log
import androidx.sqlite.db.SupportSQLiteDatabase
import app.cash.sqldelight.Query
import app.cash.sqldelight.Transacter
import app.cash.sqldelight.db.QueryResult
import app.cash.sqldelight.db.SqlCursor
import app.cash.sqldelight.db.SqlDriver
import app.cash.sqldelight.db.SqlPreparedStatement
import app.cash.sqldelight.driver.android.AndroidSqliteDriver
import com.stickly.db.SticklyDb
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * Готовое хранилище приложения. БД в device-protected storage: доступна сразу после перезагрузки, ещё до первой
 * разблокировки (Direct Boot). Один экземпляр на процесс.
 */
fun createReminderRepository(context: Context, dispatcher: CoroutineDispatcher = Dispatchers.IO): ReminderRepository {
    val vault = DatabaseVault(context)
    return createReminderRepository(DeviceDriver(context, vault), dispatcher, vault)
}

/**
 * Драйвер, который переживает гибель файла: после подмены (см. [DatabaseVault]) открывает базу заново, сохраняя
 * подписчиков. После каждого изменения с небольшой задержкой обновляет запасную копию.
 */
internal class DeviceDriver(
    context: Context,
    private val vault: DatabaseVault,
    private val backupDelay: Duration = 1.seconds,
) : SqlDriver {
    private val storage = context.createDeviceProtectedStorageContext()
    private val listeners = HashMap<String, MutableSet<Query.Listener>>()
    private val backups = Channel<Unit>(Channel.CONFLATED)
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private class Opened(val driver: SqlDriver, val database: SupportSQLiteDatabase, val generation: Int)
    private var opened: Opened? = null

    init {
        scope.launch {
            for (request in backups) {
                delay(backupDelay)
                backups.tryReceive() // всё, что накопилось за паузу, войдёт в эту же копию
                try {
                    vault.backup(current().database)
                } catch (e: Exception) {
                    Log.e(TAG, "Не удалось обновить копию базы", e)
                }
            }
        }
    }

    private fun current(): Opened {
        val replaced: Boolean
        val result = synchronized(this) {
            opened?.takeIf { it.generation == vault.generation }?.let { return it }
            replaced = opened != null
            opened?.let { runCatching { it.driver.close() } }
            opened = null
            open().also { opened = it }
        }
        if (vault.copyIsStale) backups.trySend(Unit)
        if (replaced) notify(synchronized(listeners) { listeners.values.flatten().toSet() })
        return result
    }

    private fun open(): Opened {
        var attempt = 0
        while (true) {
            vault.prepare()
            val generation = vault.generation
            var database: SupportSQLiteDatabase? = null
            val driver = AndroidSqliteDriver(
                schema = SticklyDb.Schema, context = storage, name = DATABASE_NAME,
                callback = object : AndroidSqliteDriver.Callback(SticklyDb.Schema) {
                    override fun onConfigure(db: SupportSQLiteDatabase) {
                        super.onConfigure(db)
                        db.disableWriteAheadLogging() // копия — это один файл; см. DatabaseVault.backup
                        db.setForeignKeyConstraintsEnabled(true)
                    }

                    override fun onOpen(db: SupportSQLiteDatabase) { database = db }

                    // Стандартная реализация молча удаляет базу.
                    override fun onCorruption(db: SupportSQLiteDatabase) {
                        runCatching { if (db.isOpen) db.close() }
                        vault.recover()
                    }
                },
            )
            try {
                // Драйвер открывает файл лениво, а повреждение нужно обнаружить здесь, вне транзакций.
                driver.executeQuery(null, "SELECT count(*) FROM reminder", { it.next() }, 0)
                val db = database
                if (db != null && db.isOpen) return Opened(driver, db, vault.generation)
            } catch (e: RuntimeException) {
                runCatching { driver.close() }
                // Повторяем, только если файл за это время подменили.
                if (vault.generation == generation || ++attempt >= MAX_ATTEMPTS) throw e
            }
        }
    }

    override fun <R> executeQuery(
        identifier: Int?, sql: String, mapper: (SqlCursor) -> QueryResult<R>, parameters: Int,
        binders: (SqlPreparedStatement.() -> Unit)?,
    ): QueryResult<R> = current().driver.executeQuery(identifier, sql, mapper, parameters, binders)

    override fun execute(
        identifier: Int?, sql: String, parameters: Int, binders: (SqlPreparedStatement.() -> Unit)?,
    ): QueryResult<Long> = current().driver.execute(identifier, sql, parameters, binders)

    override fun newTransaction(): QueryResult<Transacter.Transaction> = current().driver.newTransaction()

    override fun currentTransaction(): Transacter.Transaction? = current().driver.currentTransaction()

    override fun addListener(vararg queryKeys: String, listener: Query.Listener) = synchronized(listeners) {
        queryKeys.forEach { listeners.getOrPut(it, ::LinkedHashSet) += listener }
    }

    override fun removeListener(vararg queryKeys: String, listener: Query.Listener) = synchronized(listeners) {
        queryKeys.forEach { listeners[it]?.remove(listener) }
    }

    /** Вызывается после каждой успешной записи. */
    override fun notifyListeners(vararg queryKeys: String) {
        notify(synchronized(listeners) { queryKeys.flatMap { listeners[it].orEmpty() }.toSet() })
        backups.trySend(Unit)
    }

    private fun notify(targets: Set<Query.Listener>) = targets.forEach { it.queryResultsChanged() }

    override fun close() {
        backups.close()
        synchronized(this) { opened?.driver?.close(); opened = null }
    }

    private companion object {
        const val TAG = "Stickly"
        const val MAX_ATTEMPTS = 3
    }
}
