package com.srm.app.machine


import com.srm.app.S
import com.srm.app.R
import androidx.compose.ui.graphics.Color
import com.srm.app.ble.LinkState
import com.srm.app.ble.Node
import com.srm.app.ble.SrmProtocol
import com.srm.app.data.Recipe
import com.srm.app.data.Settings
import com.srm.app.data.componentName
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

enum class StageStatus { PENDING, ACTIVE, DONE }

data class StageUi(
    val title: String,
    val color: Color,
    val target: Float,      // граммы; для перемешивания — секунды
    val done: Float,        // отдозировано; для перемешивания — прошло секунд
    val status: StageStatus,
    val isMix: Boolean = false,
)

data class BatchUi(
    val recipeName: String = "",
    val active: Boolean = false,
    val paused: Boolean = false,
    val finished: Boolean = false,
    val error: String? = null,
    val note: String? = null,
    val stages: List<StageUi> = emptyList(),
)

class BatchError(msg: String) : Exception(msg)

enum class BatchEvent { START, DONE, ALARM }

/**
 * Автомат партии: основа → A → B → C → перемешивание. Дозирование по весам с замедлением у цели.
 * Скорость подачи при 100 % берётся из калибровки (г/с).
 */
class BatchRunner(
    private val scope: CoroutineScope,
    private val machine: Machine,
    private val rateOf: (Node) -> Float,
    private val settings: () -> Settings,
    private val stock: (Node) -> Float,
    private val onFinished: (Recipe, Map<Node, Float>) -> Unit,
    private val onAborted: (Map<Node, Float>) -> Unit,
) {
    private val ble = machine.ble
    private val _ui = MutableStateFlow(BatchUi())
    val ui: StateFlow<BatchUi> = _ui.asStateFlow()

    private val _events = MutableSharedFlow<BatchEvent>(extraBufferCapacity = 8)
    val events: SharedFlow<BatchEvent> = _events.asSharedFlow()

    private var job: Job? = null
    private val dosedNow = mutableMapOf<Node, Float>()
    @Volatile private var paused = false
    @Volatile private var pauseSeq = 0   // растёт с каждой паузой: заметна даже пауза, снятая раньше, чем её успели увидеть

    private val order = listOf(Node.AUGER, Node.PUMP_A, Node.PUMP_B, Node.PUMP_C)
    private val colors = mapOf(
        Node.AUGER to Color(0xFFE9E2D0), Node.PUMP_A to Color(0xFF5AA9FF),
        Node.PUMP_B to Color(0xFF4FD1B5), Node.PUMP_C to Color(0xFFFFA95C),
    )

    private var vacGuard = false
    private var vacLostAt = 0L

    val isActive: Boolean get() = job?.isActive == true

    fun start(recipe: Recipe) {
        if (isActive) return
        paused = false
        // проверка остатка в ёмкостях до запуска
        val short = order.firstOrNull { recipe.grams(it) > 0.001f && recipe.grams(it) > stock(it) + 0.05f }
        if (short != null) {
            _ui.value = BatchUi(
                recipe.name, active = false,
                error = S(R.string.s043, componentName(short), "%.1f".format(recipe.grams(short)), "%.1f".format(stock(short))),
            )
            _events.tryEmit(BatchEvent.ALARM)
            return
        }
        if (recipe.grams(Node.PUMP_C) > 0.001f && !ble.state.value.zeroValid) {
            _ui.value = BatchUi(
                recipe.name, active = false,
                error = S(R.string.s044),
            )
            _events.tryEmit(BatchEvent.ALARM)
            return
        }
        if (settings().useVacuum && ble.link.value == LinkState.READY && ble.state.value.vacuumKpa > VAC_OK_KPA) {
            _ui.value = BatchUi(recipe.name, active = false, error = S(R.string.s490))
            _events.tryEmit(BatchEvent.ALARM)
            return
        }
        val stages = stagesOf(recipe)
        _ui.value = BatchUi(recipe.name, active = true, stages = stages)
        _events.tryEmit(BatchEvent.START)
        dosedNow.clear()
        vacLostAt = 0L
        vacGuard = settings().useVacuum
        machine.lockButtons(true)
        job = scope.launch {
            var completed = false
            try {
                execute(recipe)
                completed = true
            } catch (e: CancellationException) {
                throw e
            } catch (e: BatchError) {
                _ui.update { it.copy(active = false, error = e.message) }
                _events.tryEmit(BatchEvent.ALARM)
            } finally {
                vacGuard = false
                machine.stopAll()
                machine.lockButtons(false)
                // оборванная партия: уже налитое всё равно списывается с остатков
                if (!completed) onAborted(dosedNow.toMap())
            }
        }
    }

    fun pause() {
        paused = true
        pauseSeq++
        machine.stopAll()
        _ui.update { it.copy(paused = true) }
    }

    fun resume() {
        paused = false
        vacLostAt = 0L
        _ui.update { it.copy(paused = false, note = null) }
    }

    fun stop() {
        job?.cancel()
        machine.stopAll()
        paused = false
        _ui.update { it.copy(active = false, paused = false, error = S(R.string.s001)) }
    }

    fun reset() {
        if (!isActive) _ui.value = BatchUi()
    }

    private fun weight() = ble.state.value.weightG
    private fun now() = System.currentTimeMillis()

    private fun ensureLink() {
        if (ble.link.value != LinkState.READY) throw BatchError(S(R.string.s045))
        val st = ble.state.value
        if (st.mixerFault) throw BatchError(S(R.string.s046))
        if (st.liftFault) throw BatchError(S(R.string.s047))
        if (st.error) throw BatchError(S(R.string.s010))
        if (vacGuard && !paused) {
            // вакуум пропал дольше VAC_LOST_MS подряд: пауза, продолжить можно после восстановления
            if (st.vacuumKpa > VAC_OK_KPA) {
                if (vacLostAt == 0L) vacLostAt = now()
                else if (now() - vacLostAt > VAC_LOST_MS) {
                    pause()
                    _ui.update { it.copy(note = S(R.string.s491)) }
                    _events.tryEmit(BatchEvent.ALARM)
                }
            } else vacLostAt = 0L
        }
    }

    private fun modStage(i: Int, f: (StageUi) -> StageUi) =
        _ui.update { u -> u.copy(stages = u.stages.mapIndexed { k, s -> if (k == i) f(s) else s }) }

    private val first = listOf(Node.AUGER, Node.PUMP_A, Node.PUMP_B)
    private val mixColor = Color(0xFFFF6BD6)
    private val waitColor = Color(0xFF8793FF)

    /** Этапы партии: основа, A, B, перемешивание; если есть C: стекание, C, второе перемешивание; в конце отвинчивание. */
    private fun stagesOf(recipe: Recipe): List<StageUi> {
        val st = settings()
        fun dose(n: Node) = StageUi(componentName(n), colors.getValue(n), recipe.grams(n), 0f, StageStatus.PENDING)
        fun timed(title: String, color: Color, sec: Float) = StageUi(title, color, sec, 0f, StageStatus.PENDING, true)
        val list = mutableListOf<StageUi>()
        first.filter { recipe.grams(it) > 0.001f }.forEach { list += dose(it) }
        list += timed(S(R.string.s048), mixColor, st.mixSeconds.toFloat())
        if (recipe.grams(Node.PUMP_C) > 0.001f) {
            list += timed(S(R.string.s049), waitColor, st.dripSeconds.toFloat())
            list += dose(Node.PUMP_C)
            list += timed(S(R.string.s050), mixColor, st.mix2Seconds.toFloat())
        }
        list += timed(S(R.string.s051), mixColor, st.unscrewMs / 1000f)
        return list
    }

    private suspend fun execute(recipe: Recipe) {
        ensureLink()
        ble.send(SrmProtocol.command(SrmProtocol.CMD_TARE))
        delay(1500)
        val dosed = dosedNow
        val hasC = recipe.grams(Node.PUMP_C) > 0.001f
        var idx = 0

        suspend fun doseStage(node: Node) {
            modStage(idx) { it.copy(status = StageStatus.ACTIVE) }
            dose(idx, node, recipe.grams(node), dosed)
            modStage(idx) { it.copy(status = StageStatus.DONE) }
            idx++
        }

        for (node in first.filter { recipe.grams(it) > 0.001f }) doseStage(node)

        mixPhase(idx++, settings().mixSeconds)

        if (hasC) {
            // мешалка наверх (стоит), ждём, пока остатки стекут в стакан
            modStage(idx) { it.copy(status = StageStatus.ACTIVE) }
            parkMixer()
            liftTo(+1)
            timedWait(idx, settings().dripSeconds * 1000L) {}
            modStage(idx) { it.copy(status = StageStatus.DONE) }
            idx++
            doseStage(Node.PUMP_C)
            mixPhase(idx++, settings().mix2Seconds)
        }

        unscrew(idx++)
        liftTo(+1)
        vent()
        _ui.update { it.copy(active = false, finished = true) }
        _events.tryEmit(BatchEvent.DONE)
        onFinished(recipe, dosed)
    }

    private suspend fun dose(i: Int, node: Node, target: Float, dosed: MutableMap<Node, Float>) {
        val w0 = weight()
        val maxSp = settings().doseSpeed(node).coerceIn(10, 100)
        // калибровка снята на 100 %, на меньшей скорости подача пропорционально меньше
        val rate = (rateOf(node) * maxSp / 100f).coerceAtLeast(0.05f)
        var t0 = now()
        var lastProgressAt = t0
        var lastGot = 0f
        var issued = 0
        val isAuger = node == Node.AUGER
        var cycleAt = now()      // начало цикла вибро и плавного разгона шнека
        var vibroOn = false
        try {
        while (true) {
            ensureLink()
            if (paused) {
                machine.stopAll()
                val pausedAt = now()
                while (paused) delay(100)
                t0 += now() - pausedAt   // пауза не входит в лимит времени
                issued = 0
                vibroOn = false
                cycleAt = now()
                lastProgressAt = now()
            }
            if (isAuger) {
                // вибро: 3 с работает, 1 с отдыхает
                val on = (now() - cycleAt) % (VIBRO_ON_MS + VIBRO_OFF_MS) < VIBRO_ON_MS
                if (on != vibroOn) {
                    if (on) machine.run(Node.VIBRO, 100) else machine.stop(Node.VIBRO)
                    vibroOn = on
                }
            }
            val got = weight() - w0
            modStage(i) { it.copy(done = got.coerceAtLeast(0f)) }
            dosed[node] = got.coerceAtLeast(0f)
            if (got >= target - 0.15f) break
            if (got > stock(node) + 0.5f) throw BatchError(S(R.string.s052, componentName(node)))
            val remaining = target - got
            var speed = if (remaining < rate * 1.2f + 0.4f) settings().slowPercent.coerceAtMost(maxSp) else maxSp
            if (isAuger && speed == maxSp) {
                // плавный старт: AUGER_START_PCT -> 100 % за AUGER_RAMP_MS ступеньками по 10 %
                val k = ((now() - cycleAt).coerceAtLeast(0L).toFloat() / AUGER_RAMP_MS).coerceAtMost(1f)
                speed = (((AUGER_START_PCT + (100 - AUGER_START_PCT) * k) / 10f).toInt() * 10).coerceIn(AUGER_START_PCT, 100)
            }
            if (speed != issued) {
                machine.run(node, speed)
                issued = speed
            }
            if (got > lastGot + 0.05f) {
                lastGot = got
                lastProgressAt = now()
            }
            if (now() - lastProgressAt > settings().stallSeconds * 1000L) throw BatchError(S(R.string.s053, componentName(node)))
            if (now() - t0 > (target / rate * 4000f).toLong() + 20000L) throw BatchError(S(R.string.s054))
            delay(100)
        }
        } finally {
            if (isAuger) machine.stop(Node.VIBRO)
        }
        machine.stop(node)
        retract(node)   // остаток из трубки уходит обратно в ёмкость, а не в стакан; этап остаётся активным
        delay(1000) // дать стечь
        val final = weight() - w0
        modStage(i) { it.copy(done = final.coerceAtLeast(0f)) }
        dosed[node] = final
    }

    /** Обратный ход насоса после дозировки: жидкость из трубки возвращается в ёмкость, чтобы не капала в стакан. */
    private suspend fun retract(node: Node) {
        var left = settings().retractMs(node)
        if (left <= 0L) return
        var issued = false
        try {
            while (left > 0L) {
                ensureLink()
                if (paused) {
                    machine.stop(node)
                    while (paused) delay(100)
                    issued = false
                }
                if (!issued) {
                    machine.run(node, -settings().retractSpeed.coerceIn(10, 100))
                    issued = true
                }
                delay(100)
                left -= 100L
            }
        } finally {
            machine.stop(node)
        }
    }

    /** Сброс вакуума: клапан впускает воздух под купол, чтобы его можно было снять. */
    private suspend fun vent() {
        vacGuard = false
        if (!settings().useVacuum) return   // без вакуума сбрасывать нечего
        var seq = pauseSeq - 1   // первый проход открывает клапан
        var ms = 0L
        var settled = 0L
        try {
            while (true) {
                ensureLink()
                if (paused || seq != pauseSeq) {
                    while (paused) delay(100)
                    seq = pauseSeq
                    machine.run(Node.VALVE, 1)
                    ms = 0L
                    settled = 0L
                }
                delay(200)
                ms += 200
                if (ble.state.value.vacuumKpa > VAC_OK_KPA) settled += 200 else settled = 0L
                if (settled >= VENT_HOLD_MS) break
                if (ms >= VENT_MAX_MS) throw BatchError(S(R.string.s492))
            }
        } finally {
            machine.stop(Node.VALVE)
        }
    }

    /** Движение мешалки к концевику. mixer != 0: мешалка вращается (против часовой) на этих оборотах всё время спуска. */
    private suspend fun liftTo(dir: Int, mixer: Int = 0) {
        fun reached() = if (dir < 0) ble.state.value.opt2Bottom else ble.state.value.opt1Top
        if (reached()) return
        var issued = false
        var t0 = now()
        while (!reached()) {
            ensureLink()
            if (paused) {
                machine.stopAll()
                while (paused) delay(100)
                issued = false
                t0 = now()
            }
            if (!issued) {
                machine.run(Node.LIFT, dir * 100)
                if (mixer != 0) machine.run(Node.MIXER, mixer)
                issued = true
            }
            if (now() - t0 > 40000L) throw BatchError(S(R.string.s055))
            delay(50)
        }
        machine.stop(Node.LIFT)
    }

    /** Ожидание заданное время с поддержкой паузы; onResume вызывается после снятия паузы (например, снова включить мешалку). */
    private suspend fun timedWait(i: Int, totalMs: Long, offsetMs: Long = 0L, onResume: () -> Unit) {
        var elapsedMs = offsetMs
        while (elapsedMs < totalMs) {
            ensureLink()
            if (paused) {
                machine.stopAll()
                while (paused) delay(100)
                onResume()
            }
            delay(200)
            elapsedMs += 200
            modStage(i) { it.copy(done = (elapsedMs.coerceAtMost(totalMs)) / 1000f) }
        }
    }

    /**
     * Мешалка идёт вниз НЕ вращаясь (вращаясь, она задевает механизм везде, кроме нижнего положения).
     * Внизу вращение включается против часовой: сначала на малых оборотах, потом на рабочих. Вращение по часовой её отвинтило бы.
     */
    private suspend fun mixPhase(i: Int, seconds: Int) {
        modStage(i) { it.copy(status = StageStatus.ACTIVE) }
        val st = settings()
        machine.stop(Node.MIXER)
        liftTo(-1)
        val startMs = minOf(st.startSeconds, seconds) * 1000L
        if (startMs > 0) {
            machine.run(Node.MIXER, st.descentSpeed)
            timedWait(i, startMs) { machine.run(Node.MIXER, settings().descentSpeed) }
        }
        machine.run(Node.MIXER, st.mixSpeed)
        timedWait(i, seconds * 1000L, startMs) { machine.run(Node.MIXER, settings().mixSpeed) }
        machine.stop(Node.MIXER)
        modStage(i) { it.copy(status = StageStatus.DONE, done = seconds.toFloat()) }
    }

    /** Доворот мешалки в нулевой угол (тот, в котором её установили вручную), чтобы наверху она ничего не задевала. */
    private suspend fun parkMixer() {
        val st = settings()
        machine.stop(Node.MIXER)
        delay(500)
        if (!ble.state.value.zeroValid) throw BatchError(S(R.string.s056))
        var send = true
        var t0 = now()
        var seq = pauseSeq
        while (true) {
            ensureLink()
            if (paused || seq != pauseSeq) {
                while (paused) delay(100)
                seq = pauseSeq
                send = true   // пауза остановила плату: команду парковки надо повторить
            }
            if (send) {
                ble.send(SrmProtocol.command(SrmProtocol.CMD_MIX_PARK, st.parkSpeed, 0))
                delay(450)
                send = false
                t0 = now()
                continue
            }
            if (ble.state.value.parkDone) break
            delay(50)
            if (now() - t0 > 40000L) throw BatchError(S(R.string.s057))
        }
        delay(300)
        // перед подъёмом убедиться, что угол в допуске (иначе мешалка может удариться о механизм)
        val s = ble.state.value
        if (s.fwVersion >= 32 && !s.atZero) throw BatchError(S(R.string.s481))
    }

    /** Отвинчивание: плата сама вращает мешалку по часовой на заданное число оборотов (считает по сигналу FG). */
    private suspend fun unscrew(i: Int) {
        modStage(i) { it.copy(status = StageStatus.ACTIVE) }
        val st = settings()
        machine.stop(Node.MIXER)
        delay(500)   // полностью остановить перед сменой направления
        var left10 = st.unscrewTurns10
        var t0 = now()
        while (left10 > 0) {
            while (paused) delay(100)   // на паузе вращение не запускаем
            val seq = pauseSeq
            val startPulses = ble.state.value.fgPulses
            ble.send(SrmProtocol.command(SrmProtocol.CMD_MIX_TURNS, st.unscrewSpeed, left10))
            // ждём, пока плата примет задание: иначе можно увидеть «готово» от прошлой партии
            withTimeoutOrNull(2000L) { ble.state.first { it.turnBusy || !it.turnDone } }
                ?: throw BatchError(S(R.string.s058))
            t0 = now()
            var interrupted = false
            while (!ble.state.value.turnDone) {
                ensureLink()
                if (paused || seq != pauseSeq) { interrupted = true; break }
                delay(50)
                val ms = now() - t0
                modStage(i) { it.copy(done = (ms / 1000f).coerceAtMost(st.unscrewMs / 1000f)) }
                // плата сама объявляет аварию через 6 с + 3 с на оборот: ждём не меньше этого
                if (ms > maxOf(st.unscrewMs.toLong(), 6000L + left10 * 300L) + 2000L) throw BatchError(S(R.string.s058))
            }
            if (!interrupted) { ensureLink(); break }
            while (paused) delay(100)
            // после паузы докручиваем только остаток
            val ppr = ble.state.value.fgPpr
            val turned = if (ppr > 1f) ((ble.state.value.fgPulses - startPulses) and 0xFFFF) / ppr else 0f
            left10 -= (turned * 10f).toInt()
        }
        delay(300)
        modStage(i) { it.copy(status = StageStatus.DONE, done = (now() - t0) / 1000f) }
    }

    private companion object {
        const val VENT_HOLD_MS = 1000L     // выдержка после выравнивания давления
        const val VENT_MAX_MS = 15000L     // предельное время сброса вакуума
        const val VAC_OK_KPA = -1f         // выше этого значения вакуума нет
        const val VAC_LOST_MS = 2000L      // сколько вакуум может отсутствовать до паузы
        const val VIBRO_ON_MS = 3000L      // вибро при подаче основы: работает
        const val VIBRO_OFF_MS = 1000L     // вибро при подаче основы: отдых
        const val AUGER_RAMP_MS = 3000L    // плавный разгон шнека
        const val AUGER_START_PCT = 40     // начальная скорость шнека
    }
}
