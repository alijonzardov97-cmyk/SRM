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
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

enum class T(val short: String, val title: String) {
    PA("A", S(R.string.s065)), PB("B", S(R.string.s066)), PC("C", S(R.string.s067)), AUGER(S(R.string.s068), S(R.string.s068)),
    LIFT(S(R.string.s069), S(R.string.s070)), MIX(S(R.string.s071), S(R.string.s072)), VALVE(S(R.string.s073), S(R.string.s074)),
    VAC(S(R.string.s075), S(R.string.s076)), SCALE(S(R.string.s077), S(R.string.s077)), VIB(S(R.string.s078), S(R.string.s079)), LED("LED", S(R.string.s080)),
}

enum class TR { OK, RUN, FAIL }

/** Экран «Проверка узлов»: короткий тест узла или всех подряд. Каждый тест останавливает свой узел при любом исходе. */
class NodeTester(private val scope: CoroutineScope, private val machine: Machine) {
    private val ble = machine.ble

    private val _results = MutableStateFlow<Map<T, TR>>(emptyMap())
    val results: StateFlow<Map<T, TR>> = _results.asStateFlow()

    private val _msg = MutableStateFlow(S(R.string.s081))
    val msg: StateFlow<String> = _msg.asStateFlow()

    private val _current = MutableStateFlow<T?>(null)
    val current: StateFlow<T?> = _current.asStateFlow()

    private val _spin = MutableStateFlow(false)
    val spin: StateFlow<Boolean> = _spin.asStateFlow()

    /** Скорость насосов при проверке, % (подбирается минимум, на котором насос крутится ровно). */
    private val _pumpSpeed = MutableStateFlow(100)
    val pumpSpeed: StateFlow<Int> = _pumpSpeed.asStateFlow()
    fun setPumpSpeed(v: Int) { _pumpSpeed.value = v.coerceIn(20, 100) }

    private var job: Job? = null
    val busy: Boolean get() = job?.isActive == true

    fun test(t: T) {
        if (busy) return
        job = scope.launch { guarded { runOne(t) } }
    }

    fun testAll() {
        if (busy) return
        _results.value = emptyMap()
        job = scope.launch {
            guarded {
                var bad = 0
                for (t in listOf(T.PA, T.PB, T.PC, T.AUGER, T.VALVE, T.VAC, T.SCALE, T.VIB, T.LED, T.LIFT, T.MIX)) {
                    if (!runOne(t)) bad++
                    if (ble.link.value != LinkState.READY) break
                }
                _msg.value = if (bad == 0) S(R.string.s082) else S(R.string.s083, bad)
            }
        }
    }

    fun cancel() {
        job?.cancel()
        machine.stopAll()
        _current.value = null
        _spin.value = false
        _results.update { m -> m.filterValues { it != TR.RUN } }
    }

    private suspend fun guarded(block: suspend () -> Unit) {
        try {
            block()
        } catch (e: CancellationException) {
            throw e
        } finally {
            machine.stopAll()
            _current.value = null
            _spin.value = false
        }
    }

    private fun mark(t: T, r: TR) = _results.update { it + (t to r) }

    private suspend fun runOne(t: T): Boolean {
        if (ble.link.value != LinkState.READY) {
            _msg.value = S(R.string.s084)
            mark(t, TR.FAIL)
            return false
        }
        _current.value = t
        mark(t, TR.RUN)
        _msg.value = t.title + "…"
        val ok = when (t) {
            T.PA -> timed(Node.PUMP_A, _pumpSpeed.value, 3000)
            T.PB -> timed(Node.PUMP_B, _pumpSpeed.value, 3000)
            T.PC -> timed(Node.PUMP_C, _pumpSpeed.value, 3000)
            T.AUGER -> timed(Node.AUGER, 60, 1800)
            T.VALVE -> timed(Node.VALVE, 1, 900)
            T.VIB -> timed(Node.VIBRO, 60, 900)
            T.LED -> timed(Node.LED, -100, 1100)   // красный мигает 1 с: проверка светодиода аварии
            T.VAC -> { delay(900); ble.state.value.vacuumKpa in -101f..50f }
            T.SCALE -> { delay(900); ble.state.value.weightG.isFinite() }
            T.LIFT -> lift()
            T.MIX -> mixer()
        }
        _current.value = null
        mark(t, if (ok) TR.OK else TR.FAIL)
        if (!(t == T.LIFT && !ok)) _msg.value = t.title + if (ok) S(R.string.s085) else S(R.string.s086)
        return ok
    }

    private suspend fun timed(node: Node, value: Int, ms: Long): Boolean {
        machine.run(node, value)
        var left = ms
        var ok = true
        while (left > 0) {
            if (ble.link.value != LinkState.READY) { ok = false; _msg.value = S(R.string.s060); break }
            delay(100)
            left -= 100
        }
        machine.stop(node)
        return ok
    }

    private suspend fun goTo(dir: Int): Boolean {
        fun reached(s: com.srm.app.ble.DeviceState) = if (dir < 0) s.opt2Bottom else s.opt1Top
        if (reached(ble.state.value)) return true
        machine.run(Node.LIFT, dir * 100)
        val ok = withTimeoutOrNull(40_000L) { ble.state.first { reached(it) }; true } ?: false
        machine.stop(Node.LIFT)
        return ok
    }

    private suspend fun lift(): Boolean {
        _msg.value = S(R.string.s087)
        if (!goTo(-1)) { _msg.value = S(R.string.s088); return false }
        _msg.value = S(R.string.s089)
        if (!goTo(+1)) { _msg.value = S(R.string.s090); return false }
        return true
    }

    private suspend fun mixer(): Boolean {
        if (!ble.state.value.opt2Bottom) {
            _msg.value = S(R.string.s091)
            if (!goTo(-1)) { _msg.value = S(R.string.s088); return false }
        }
        _spin.value = true
        _msg.value = S(R.string.s092)
        val ok = timed(Node.MIXER, 60, 2200)
        _spin.value = false
        return ok
    }
}
