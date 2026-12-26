package com.stickly.core.data

import app.cash.sqldelight.db.SqlDriver
import app.cash.sqldelight.driver.native.NativeSqliteDriver
import co.touchlab.sqliter.DatabaseConfiguration
import com.stickly.db.SticklyDb

/** Вызывать один раз на процесс. */
fun createDatabaseDriver(): SqlDriver = NativeSqliteDriver(
    schema = SticklyDb.Schema,
    name = DATABASE_NAME,
    onConfiguration = {
        it.copy(extendedConfig = DatabaseConfiguration.Extended(foreignKeyConstraints = true))
    },
)

/** Готовое хранилище для приложения. Один экземпляр на процесс. */
fun createReminderRepository(): ReminderRepository = createReminderRepository(createDatabaseDriver())
