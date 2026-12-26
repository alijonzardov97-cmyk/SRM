package com.srm.app.machine


import com.srm.app.S
import com.srm.app.R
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
            _ui.value = CalibUi(message = S(R.string.s059))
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
                    if (ble.link.value != LinkState.READY) throw IllegalStateException(S(R.string.s060))
                    delay(1000)
                    if (machine.active.value[node] == null) throw IllegalStateException(S(R.string.s001))   // узел остановили: результат неверен
                }
                machine.stop(node)
                delay(2000)
                val gained = ble.state.value.weightG - w0
                val rate = gained / RUN_SECONDS
                if (rate < 0.05f) {
                    _ui.value = CalibUi(message = S(R.string.s061))
                } else {
                    onResult(node, CalibEntry(rate, System.currentTimeMillis()))
                    _ui.value = CalibUi(message = S(R.string.s062).format(rate))
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _ui.value = CalibUi(message = e.message ?: S(R.string.s063))
            } finally {
                machine.stop(node)
            }
        }
    }

    fun cancel() {
        job?.cancel()
        _ui.value = CalibUi(message = S(R.string.s064))
    }

    fun clearMessage() = _ui.update { it.copy(message = null) }
}
