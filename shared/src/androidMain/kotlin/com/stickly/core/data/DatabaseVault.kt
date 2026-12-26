package com.stickly.core.data

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.util.Log
import androidx.sqlite.db.SupportSQLiteDatabase
import com.stickly.db.SticklyDb
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.io.RandomAccessFile
import kotlinx.coroutines.flow.MutableStateFlow

/**
 * Файл базы и его запасная копия рядом, в device-protected storage.
 *
 * Повреждённый файл не удаляется, а откладывается как `.corrupt`; на его место встаёт последняя исправная копия.
 * Обо всём этом помним в настройках, пока не вернут напоминания из шторки и пользователь не прочтёт сообщение.
 */
internal class DatabaseVault(context: Context) : StorageGuard {
    private val storage = context.createDeviceProtectedStorageContext()
    private val prefs by lazy { storage.getSharedPreferences("stickly_storage", Context.MODE_PRIVATE) }

    val main: File = storage.getDatabasePath(DATABASE_NAME)
    val copy = File(main.path + ".copy")
    val corrupt = File(main.path + ".corrupt")
    private val temp = File(main.path + ".tmp")

    override val recovery: MutableStateFlow<StorageRecovery?> by lazy {
        val name = prefs.getString(KEY_NOTICE, null)
        MutableStateFlow(StorageRecovery.entries.firstOrNull { it.name == name })
    }

    @Volatile
    override var generation = 0
        private set

    override val needsSalvage: Boolean get() = prefs.getBoolean(KEY_SALVAGE, false)

    override fun salvaged() { prefs.edit().remove(KEY_SALVAGE).commit() }

    override fun acknowledge() {
        prefs.edit().remove(KEY_NOTICE).commit()
        recovery.value = null
    }

    /** Перед открытием: пропавший или обнулённый файл SQLite молча счёл бы новой пустой базой. */
    @Synchronized
    fun prepare() {
        if (main.length() == 0L && copy.exists()) recover()
        keepBeforeUpgrade()
    }

    /**
     * Перед обновлением схемы освежить копию, пока база ещё прежней версии: если миграция сорвётся или файл окажется
     * повреждён, вернёмся к состоянию прямо перед ней. Копия старой версии обновится так же, как основной файл.
     */
    private fun keepBeforeUpgrade() {
        val version = schemaVersion(main) ?: return
        // Незавершённую запись предыдущего запуска SQLite откатит сам при открытии; до этого файл копировать нельзя.
        val busy = SIDECARS.any { File(main.path + it).length() > 0 }
        if (version >= SticklyDb.Schema.version || busy || !copyIsStale && isHealthy(copy)) return
        try {
            write(main, temp)
            if (isHealthy(temp)) temp.renameTo(copy) else temp.delete()
        } catch (e: IOException) {
            Log.e(TAG, "Не удалось снять копию перед обновлением базы", e)
        }
    }

    /** user_version прямо из заголовка файла, без открытия базы. */
    private fun schemaVersion(file: File): Long? = try {
        if (file.length() < HEADER_SIZE) null
        else RandomAccessFile(file, "r").use { it.seek(VERSION_OFFSET); it.readInt().toLong() }
    } catch (e: IOException) {
        null
    }

    /** Подменить повреждённую базу. Соединение с ней к этому моменту закрыто. */
    @Synchronized
    fun recover() {
        for (suffix in SIDECARS + "") {
            val source = File(main.path + suffix)
            val target = File(corrupt.path + suffix)
            target.delete()
            if (source.exists() && !source.renameTo(target)) source.delete()
        }
        val restored = isHealthy(copy) && try {
            replace(copy, main)
            true
        } catch (e: IOException) {
            Log.e(TAG, "Не удалось вернуть копию базы", e)
            false
        }
        val outcome = if (restored) StorageRecovery.RESTORED else StorageRecovery.LOST
        Log.e(TAG, "База повреждена: $outcome")
        // Сразу на диск: процесс могут убить раньше, чем дойдёт до шторки.
        prefs.edit().putBoolean(KEY_SALVAGE, true).putString(KEY_NOTICE, outcome.name).commit()
        recovery.value = outcome
        generation++
    }

    val copyIsStale: Boolean get() = main.lastModified() > copy.lastModified()

    /**
     * Снять копию с открытой базы. VACUUM INTO есть только с Android 11, поэтому копируем файл под исключительной
     * блокировкой: WAL выключен, незавершённых записей нет, значит основной файл полон.
     * Копия заменяет прежнюю, только если прошла проверку целостности.
     */
    fun backup(db: SupportSQLiteDatabase): Boolean {
        db.beginTransaction()
        try {
            // Замок берём после соединения: иначе поток, обнаруживший повреждение в своей транзакции, ждал бы нас, а мы его.
            synchronized(this) {
                if (File(main.path + "-wal").length() > 0) return false
                write(main, temp)
                if (!isHealthy(temp)) {
                    Log.e(TAG, "Копия базы не прошла проверку, оставляем прежнюю")
                    temp.delete()
                    return false
                }
                return temp.renameTo(copy)
            }
        } finally {
            db.endTransaction()
        }
    }

    private fun replace(source: File, target: File) {
        write(source, temp)
        if (!temp.renameTo(target)) throw IOException("Не удалось переименовать в ${target.name}")
    }

    private fun write(source: File, target: File) = FileOutputStream(target).use { out ->
        source.inputStream().use { it.copyTo(out) }
        out.fd.sync()
    }

    /** Годится и копия прежней версии схемы: проверяем только то, что есть во всех. */
    private fun isHealthy(file: File): Boolean = file.length() > 0 && try {
        // Свой обработчик: стандартный удалил бы проверяемый файл.
        SQLiteDatabase.openDatabase(file.path, null, SQLiteDatabase.OPEN_READONLY) { }.use { db ->
            db.rawQuery("PRAGMA integrity_check(1)", null).use { it.moveToFirst() && it.getString(0) == "ok" } &&
                db.rawQuery("SELECT count(*) FROM reminder", null).use { it.moveToFirst() }
        }
    } catch (e: RuntimeException) {
        Log.e(TAG, "Файл ${file.name} не читается", e)
        false
    }

    private companion object {
        const val TAG = "Stickly"
        const val KEY_SALVAGE = "salvage"
        const val KEY_NOTICE = "notice"
        const val HEADER_SIZE = 100L
        const val VERSION_OFFSET = 60L
        val SIDECARS = listOf("-journal", "-wal", "-shm")
    }
}
