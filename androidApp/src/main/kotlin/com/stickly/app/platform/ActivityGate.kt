package com.stickly.app.platform

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.util.Log
import kotlinx.coroutines.CompletableDeferred

/**
 * Системные экраны и запросы разрешений, ответа которых ждёт корутина. Живёт вместе с процессом: пока открыт чужой
 * экран, наш могут пересоздать, и ответ придёт уже новой активности. Вызывать на главном потоке.
 */
class ActivityGate(private val context: Context) {
    class Answer(val code: Int, val data: Intent?)

    private var owner: Any? = null
    private var launch: ((Intent) -> Unit)? = null
    private var request: ((Array<String>) -> Unit)? = null
    private var pendingScreen: CompletableDeferred<Answer?>? = null
    private var pendingPermission: CompletableDeferred<Unit>? = null

    fun attach(owner: Any, launch: (Intent) -> Unit, request: (Array<String>) -> Unit) {
        this.owner = owner
        this.launch = launch
        this.request = request
    }

    /** [forever] — экран закрыли совсем, ответа не будет. */
    fun detach(owner: Any, forever: Boolean) {
        if (this.owner !== owner) return
        this.owner = null
        launch = null
        request = null
        if (forever) { onAnswer(null); onPermission() }
    }

    fun onAnswer(answer: Answer?) { pendingScreen?.complete(answer); pendingScreen = null }
    fun onPermission() { pendingPermission?.complete(Unit); pendingPermission = null }

    /** null — экран не открылся или его закрыли вместе с приложением. */
    suspend fun open(intent: Intent): Answer? {
        val show = launch ?: return null
        val answer = CompletableDeferred<Answer?>()
        onAnswer(null)
        pendingScreen = answer
        try {
            show(intent)
        } catch (e: RuntimeException) { // нет такого экрана
            Log.w("Stickly", "Не открыть ${intent.action}", e)
            onAnswer(null)
        }
        return answer.await()
    }

    fun granted(vararg permissions: String) = permissions.all { context.checkSelfPermission(it) == PackageManager.PERMISSION_GRANTED }

    suspend fun ask(vararg permissions: String): Boolean {
        if (granted(*permissions)) return true
        val ask = request ?: return false
        pendingPermission?.await()
        val answer = CompletableDeferred<Unit>()
        pendingPermission = answer
        ask(arrayOf(*permissions))
        answer.await()
        return granted(*permissions)
    }
}
