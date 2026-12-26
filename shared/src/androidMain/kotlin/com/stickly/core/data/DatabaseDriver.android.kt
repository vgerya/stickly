package com.stickly.core.data

import android.content.Context
import androidx.sqlite.db.SupportSQLiteDatabase
import app.cash.sqldelight.db.SqlDriver
import app.cash.sqldelight.driver.android.AndroidSqliteDriver
import com.stickly.db.SticklyDb

/**
 * БД в device-protected storage: доступна сразу после перезагрузки, ещё до первой разблокировки (Direct Boot).
 * Вызывать один раз на процесс.
 */
fun createDatabaseDriver(context: Context): SqlDriver = AndroidSqliteDriver(
    schema = SticklyDb.Schema,
    context = context.createDeviceProtectedStorageContext(),
    name = DATABASE_NAME,
    callback = object : AndroidSqliteDriver.Callback(SticklyDb.Schema) {
        override fun onConfigure(db: SupportSQLiteDatabase) {
            super.onConfigure(db)
            db.setForeignKeyConstraintsEnabled(true)
        }
    },
)

/** Готовое хранилище для приложения: SQLDelight наружу не торчит. Один экземпляр на процесс. */
fun createReminderRepository(context: Context): ReminderRepository = createReminderRepository(createDatabaseDriver(context))
