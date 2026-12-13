package com.srm.app.machine


import com.srm.app.S
import com.srm.app.R
import com.srm.app.ble.LinkState
import com.srm.app.ble.Node
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class ServiceUi(
    val active: Boolean = false,
    val title: String = "",
    val total: Int = 0,
    val left: Int = 0,
    val message: String? = null,
)

/** Обслуживание: промывка насосов и очистка бункера. Включает выходы на заданное время и останавливает их при любом исходе. */
class ServiceRunner(private val scope: CoroutineScope, private val machine: Machine) {
    private val ble = machine.ble
    private val _ui = MutableStateFlow(ServiceUi())
    val ui: StateFlow<ServiceUi> = _ui.asStateFlow()
    private var job: Job? = null

    val isActive: Boolean get() = job?.isActive == true

    fun run(title: String, outputs: List<Pair<Node, Int>>, seconds: Int) {
        if (isActive || outputs.isEmpty()) return
        if (ble.link.value != LinkState.READY) {
            _ui.value = ServiceUi(message = S(R.string.s093))
            return
        }
        _ui.value = ServiceUi(active = true, title = title, total = seconds, left = seconds)
        job = scope.launch {
            var result: String? = S(R.string.s094)
            try {
                outputs.forEach { (n, v) -> machine.run(n, v) }
                var ms = 0L
                while (ms < seconds * 1000L) {
                    if (ble.link.value != LinkState.READY) { result = S(R.string.s095); break }
                    if (ble.state.value.error) { result = S(R.string.s010); break }
                    delay(200)
                    ms += 200
                    _ui.update { it.copy(left = (seconds - (ms / 1000L).toInt()).coerceAtLeast(0)) }
                }
            } catch (e: CancellationException) {
                result = S(R.string.s001)
                throw e
            } finally {
                machine.stopAll()
                _ui.update { it.copy(active = false, left = 0, message = result) }
            }
        }
    }

    fun stop() {
        job?.cancel()
        machine.stopAll()
    }
}
