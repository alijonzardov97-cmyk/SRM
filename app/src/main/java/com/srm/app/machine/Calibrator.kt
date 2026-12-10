package com.srm.app.machine

import com.srm.app.ble.LinkState
import com.srm.app.ble.Node
import com.srm.app.ble.SrmProtocol
import com.srm.app.data.CalibEntry
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class CalibUi(val node: Node? = null, val secondsLeft: Int = 0, val message: String? = null)

/** Калибровка подачи: пустой стакан, узел работает 10 с на 100 %, считаем г/с по весам. */
class Calibrator(
    private val scope: CoroutineScope,
    private val machine: Machine,
    private val onResult: (Node, CalibEntry) -> Unit,
) {
    companion object { const val RUN_SECONDS = 10 }

    private val ble = machine.ble
    private val _ui = MutableStateFlow(CalibUi())
    val ui: StateFlow<CalibUi> = _ui.asStateFlow()
    private var job: Job? = null

    fun start(node: Node) {
        if (job?.isActive == true) return
        if (ble.link.value != LinkState.READY) {
            _ui.value = CalibUi(message = "Нет связи с платой")
            return
        }
        _ui.value = CalibUi(node, RUN_SECONDS)
        job = scope.launch {
            try {
                ble.send(SrmProtocol.command(SrmProtocol.CMD_TARE))
                delay(1500)
                val w0 = ble.state.value.weightG
                machine.run(node, 100)
                for (left in RUN_SECONDS downTo 1) {
                    _ui.update { it.copy(secondsLeft = left) }
                    if (ble.link.value != LinkState.READY) throw IllegalStateException("Связь потеряна")
                    delay(1000)
                }
                machine.stop(node)
                delay(2000)
                val gained = ble.state.value.weightG - w0
                val rate = gained / RUN_SECONDS
                if (rate < 0.05f) {
                    _ui.value = CalibUi(message = "Вес не вырос. Проверьте стакан и подачу")
                } else {
                    onResult(node, CalibEntry(rate, System.currentTimeMillis()))
                    _ui.value = CalibUi(message = "Готово: %.2f г/с".format(rate))
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _ui.value = CalibUi(message = e.message ?: "Ошибка калибровки")
            } finally {
                machine.stop(node)
            }
        }
    }

    fun cancel() {
        job?.cancel()
        _ui.value = CalibUi(message = "Отменено")
    }

    fun clearMessage() = _ui.update { it.copy(message = null) }
}
