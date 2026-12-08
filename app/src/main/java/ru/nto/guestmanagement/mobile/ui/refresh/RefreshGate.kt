package ru.nto.guestmanagement.mobile.ui.refresh

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

/**
 * Защита от повторных обновлений: пока запущенное через [launch] обновление выполняется,
 * новый запуск игнорируется (возвращает `null`).
 */
class RefreshGate {
    private var job: Job? = null

    fun launch(scope: CoroutineScope, block: suspend () -> Unit): Job? {
        if (job?.isActive == true) return null

        val newJob = scope.launch(start = CoroutineStart.LAZY) {
            block()
        }
        job = newJob
        newJob.invokeOnCompletion {
            if (job === newJob) job = null
        }
        newJob.start()
        return newJob
    }

    fun cancel() {
        job?.cancel()
        job = null
    }
}
