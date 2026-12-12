package com.srm.app.machine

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
    PA("A", "Насос A"), PB("B", "Насос B"), PC("C", "Насос C"), AUGER("Шнек", "Шнек"),
    LIFT("Подъём", "Подъём мешалки"), MIX("Мешалка", "Вращение мешалки"), VALVE("Клапан", "Электроклапан"),
    VAC("Вакуум", "Датчик вакуума"), SCALE("Весы", "Весы"), VIB("Вибро", "Вибромотор"), LED("LED", "Светодиоды"),
}

enum class R { OK, RUN, FAIL }

/** Экран «Проверка узлов»: короткий тест узла или всех подряд. Каждый тест останавливает свой узел при любом исходе. */
class NodeTester(private val scope: CoroutineScope, private val machine: Machine) {
    private val ble = machine.ble

    private val _results = MutableStateFlow<Map<T, R>>(emptyMap())
    val results: StateFlow<Map<T, R>> = _results.asStateFlow()

    private val _msg = MutableStateFlow("Нажмите на узел или на кнопку внизу")
    val msg: StateFlow<String> = _msg.asStateFlow()

    private val _current = MutableStateFlow<T?>(null)
    val current: StateFlow<T?> = _current.asStateFlow()

    private val _spin = MutableStateFlow(false)
    val spin: StateFlow<Boolean> = _spin.asStateFlow()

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
                _msg.value = if (bad == 0) "Все узлы проверены" else "Проверка закончена, сбоев: $bad"
            }
        }
    }

    fun cancel() {
        job?.cancel()
        machine.stopAll()
        _current.value = null
        _spin.value = false
        _results.update { m -> m.filterValues { it != R.RUN } }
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

    private fun mark(t: T, r: R) = _results.update { it + (t to r) }

    private suspend fun runOne(t: T): Boolean {
        if (ble.link.value != LinkState.READY) {
            _msg.value = "Нет связи с платой. Подключитесь на главном экране"
            mark(t, R.FAIL)
            return false
        }
        _current.value = t
        mark(t, R.RUN)
        _msg.value = t.title + "…"
        val ok = when (t) {
            T.PA -> timed(Node.PUMP_A, 60, 1800)
            T.PB -> timed(Node.PUMP_B, 60, 1800)
            T.PC -> timed(Node.PUMP_C, 60, 1800)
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
        mark(t, if (ok) R.OK else R.FAIL)
        if (!(t == T.LIFT && !ok)) _msg.value = t.title + if (ok) ": ОК" else ": сбой"
        return ok
    }

    private suspend fun timed(node: Node, value: Int, ms: Long): Boolean {
        machine.run(node, value)
        var left = ms
        var ok = true
        while (left > 0) {
            if (ble.link.value != LinkState.READY) { ok = false; _msg.value = "Связь потеряна"; break }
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
        val ok = withTimeoutOrNull(25_000L) { ble.state.first { reached(it) }; true } ?: false
        machine.stop(Node.LIFT)
        return ok
    }

    private suspend fun lift(): Boolean {
        _msg.value = "Мешалка вниз до OPT2…"
        if (!goTo(-1)) { _msg.value = "OPT2 не сработал за 25 с"; return false }
        _msg.value = "OPT2 сработал, поднимаю до OPT1…"
        if (!goTo(+1)) { _msg.value = "OPT1 не сработал за 25 с"; return false }
        return true
    }

    private suspend fun mixer(): Boolean {
        if (!ble.state.value.opt2Bottom) {
            _msg.value = "Сначала мешалка вниз до OPT2…"
            if (!goTo(-1)) { _msg.value = "OPT2 не сработал за 25 с"; return false }
        }
        _spin.value = true
        _msg.value = "Мешалка вращается (мотор XP2)…"
        val ok = timed(Node.MIXER, 60, 2200)
        _spin.value = false
        return ok
    }
}
