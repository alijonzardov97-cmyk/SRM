package com.srm.app

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.srm.app.ble.BleClient
import com.srm.app.ble.Node
import com.srm.app.ble.SrmProtocol
import com.srm.app.data.CalibEntry
import com.srm.app.data.EventLog
import com.srm.app.data.LogKind
import com.srm.app.ble.LinkState
import com.srm.app.machine.StageStatus
import com.srm.app.data.Recipe
import com.srm.app.data.Store
import com.srm.app.data.Settings
import com.srm.app.data.defaultRate
import com.srm.app.machine.BatchEvent
import com.srm.app.machine.BatchRunner
import com.srm.app.machine.Calibrator
import com.srm.app.machine.Machine
import com.srm.app.machine.NodeTester
import com.srm.app.update.UpdateState
import com.srm.app.update.Updater
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update

enum class Screen { Home, Recipes, Batch, Dosing, Service, Menu, Calib, Test, Process, Caps, Prefs, About, Wizard, Journal }

/** Экраны меню: вкладка «Меню» подсвечена на всех. */
val MENU_SCREENS = setOf(Screen.Menu, Screen.Calib, Screen.Test, Screen.Process, Screen.Caps, Screen.Prefs, Screen.About, Screen.Wizard, Screen.Journal)

class AppViewModel(app: Application) : AndroidViewModel(app) {
    private val store = Store(app)

    val ble = BleClient(app)
    val machine = Machine(viewModelScope, ble)
    val tester = NodeTester(viewModelScope, machine)
    val service = com.srm.app.machine.ServiceRunner(viewModelScope, machine)

    private val _screen = MutableStateFlow(Screen.Home)
    val screen: StateFlow<Screen> = _screen.asStateFlow()

    private val _recipes = MutableStateFlow(store.loadRecipes())
    val recipes: StateFlow<List<Recipe>> = _recipes.asStateFlow()

    private val _selectedId = MutableStateFlow(_recipes.value.first().id)
    val selectedId: StateFlow<String> = _selectedId.asStateFlow()

    private val _calib = MutableStateFlow(store.loadCalib())
    val calib: StateFlow<Map<Node, CalibEntry>> = _calib.asStateFlow()

    private val _inventory = MutableStateFlow(store.loadInventory())
    val inventory: StateFlow<Map<Node, Float>> = _inventory.asStateFlow()

    private val _settings = MutableStateFlow(store.loadSettings())

    /** Мешалка осталась в стакане после отвинчивания: её масса вычитается из показываемого веса. */
    private val _paddleInCup = MutableStateFlow(false)
    val shownWeight: StateFlow<Float> = kotlinx.coroutines.flow.combine(ble.state, _paddleInCup, _settings) { st, p, set ->
        if (p && set.mixerMassG > 0) (st.weightG - set.mixerMassG).coerceAtLeast(0f) else st.weightG
    }.stateIn(viewModelScope, kotlinx.coroutines.flow.SharingStarted.Eagerly, 0f)
    init {
        // стакан снят с весов — мешалку больше не вычитаем
        viewModelScope.launch {
            ble.state.collect { if (_paddleInCup.value && it.weightG < _settings.value.mixerMassG * 0.5f) _paddleInCup.value = false }
        }
    }
    val settings: StateFlow<Settings> = _settings.asStateFlow()

    private val _marks = MutableStateFlow(store.loadMarks())
    /** Когда выполнялись калибровки, которые плата хранит сама (tare, scale, vac, fg); сама плата об этом не сообщает. */
    val marks: StateFlow<Map<String, Long>> = _marks.asStateFlow()

    private fun mark(key: String) {
        val now = System.currentTimeMillis()
        store.saveMark(key, now)
        _marks.update { it + (key to now) }
    }

    val updater = Updater(app)
    val fw = com.srm.app.update.FirmwareUpdater(app, ble)
    private var fwJob: kotlinx.coroutines.Job? = null

    val runner = BatchRunner(
        scope = viewModelScope, machine = machine,
        rateOf = { _calib.value[it]?.gramsPerSec ?: defaultRate(it) },
        settings = { _settings.value },
        stock = { _inventory.value[it] ?: Float.MAX_VALUE },
        onFinished = ::batchFinished,
        onAborted = ::batchAborted,
    )

    val calibrator = Calibrator(viewModelScope, machine) { node, e ->
        _calib.update { it + (node to e) }
        store.saveCalib(node, e)
    }

    val eventLog = EventLog(app)

    init {
        // партия: ошибки, остановка, завершение
        viewModelScope.launch {
            var prev = com.srm.app.machine.BatchUi()
            var startedAt = 0L
            runner.ui.collect { cur ->
                if (cur.active && !prev.active) startedAt = System.currentTimeMillis()
                val stage = cur.stages.firstOrNull { it.status == StageStatus.ACTIVE }?.title
                val where = listOfNotNull(cur.recipeName.ifBlank { null }, stage).joinToString(" · ")
                if (prev.error == null && cur.error != null) {
                    if (cur.error == S(R.string.s001)) eventLog.add(LogKind.INFO, S(R.string.s002), where)
                    else eventLog.add(LogKind.ERROR, cur.error, where)
                }
                if (!prev.finished && cur.finished) {
                    val min = if (startedAt > 0) ((System.currentTimeMillis() - startedAt) / 60000L).toInt() else 0
                    eventLog.add(LogKind.INFO, S(R.string.s003), listOfNotNull(cur.recipeName.ifBlank { null }, if (min > 0) S(R.string.s004, min) else null).joinToString(" · "))
                }
                prev = cur
            }
        }
        // связь с прибором
        viewModelScope.launch {
            var wasReady = false
            var lostAt = 0L
            ble.link.collect { l ->
                if (l == LinkState.READY) {
                    if (lostAt > 0L) {
                        val sec = ((System.currentTimeMillis() - lostAt) / 1000L).toInt()
                        eventLog.add(LogKind.LINK, S(R.string.s005), S(R.string.s006, sec))
                    }
                    wasReady = true
                    lostAt = 0L
                } else if (wasReady) {
                    wasReady = false
                    lostAt = System.currentTimeMillis()
                    val b = runner.ui.value
                    val stage = b.stages.firstOrNull { it.status == StageStatus.ACTIVE }?.title
                    eventLog.add(LogKind.LINK, S(R.string.s007), if (b.active) listOfNotNull(b.recipeName.ifBlank { null }, stage).joinToString(" · ") else "")
                }
            }
        }
        // ошибки платы вне партии (в партии их записывает сама партия)
        viewModelScope.launch {
            var prev = Triple(false, false, false)
            ble.state.map { Triple(it.error, it.mixerFault, it.liftFault) }.distinctUntilChanged().collect { cur ->
                if (!runner.ui.value.active) {
                    if (cur.second && !prev.second) { eventLog.add(LogKind.ERROR, S(R.string.s008)); raiseAlarm() }
                    if (cur.third && !prev.third) { eventLog.add(LogKind.ERROR, S(R.string.s009)); raiseAlarm() }
                    if (cur.first && !prev.first && !cur.second && !cur.third) { eventLog.add(LogKind.ERROR, S(R.string.s010)); raiseAlarm() }
                }
                prev = cur
            }
        }
    }

    /** Что сейчас занимает прибор (null = свободен). Нужно, чтобы сервисные действия и партия не мешали друг другу. */
    val busy: StateFlow<String?> = kotlinx.coroutines.flow.combine(runner.ui, service.ui, calibrator.ui) { b, sv, c ->
        when {
            b.active -> S(R.string.s011)
            sv.active -> S(R.string.s012)
            c.node != null -> S(R.string.s013)
            else -> null
        }
    }.stateIn(viewModelScope, kotlinx.coroutines.flow.SharingStarted.Eagerly, null)

    private val sounds = Sounds(viewModelScope)

    /** Тревога горит и сирена звучит, пока пользователь не нажмёт «Сбросить тревогу». */
    private val _alarm = MutableStateFlow(false)
    val alarm: StateFlow<Boolean> = _alarm.asStateFlow()
    private var alarmJob: kotlinx.coroutines.Job? = null

    private var ledJob: kotlinx.coroutines.Job? = null

    /** Вибрация по шаблону «пауза, вибрация, пауза…» в миллисекундах. */
    private fun vibrate(vararg pattern: Long) {
        runCatching {
            val v = getApplication<Application>().getSystemService(android.content.Context.VIBRATOR_SERVICE) as android.os.Vibrator
            v.vibrate(android.os.VibrationEffect.createWaveform(pattern, -1))
        }
    }

    /** Предупреждение (не авария): два коротких сигнала и короткая вибрация. */
    private fun warn() {
        if (_settings.value.sound) sounds.warn()
        vibrate(0, 150, 100, 150)
    }

    private fun raiseAlarm() {
        _alarm.value = true
        // красный светодиод на приборе мигает, пока тревога не сброшена (плата гасит его сама, если команды перестали приходить)
        ledJob?.cancel()
        ledJob = viewModelScope.launch {
            while (_alarm.value) {
                ble.send(SrmProtocol.command(SrmProtocol.CMD_SET, Node.LED.id, -100))
                kotlinx.coroutines.delay(500)
            }
        }
        alarmJob?.cancel()
        alarmJob = viewModelScope.launch {
            while (_alarm.value) {
                if (_settings.value.sound) sounds.alarm()
                vibrate(0, 350, 150, 350)
                kotlinx.coroutines.delay(1100)
            }
        }
    }

    fun resetAlarm() {
        _alarm.value = false
        ledJob?.cancel()
        ledJob = null
        ble.send(SrmProtocol.command(SrmProtocol.CMD_SET, Node.LED.id, 0))
        alarmJob?.cancel()
        alarmJob = null
        runner.reset()
    }

    private val keepAlive = kotlinx.coroutines.flow.combine(runner.ui, service.ui, fw.state) { b, sv, f ->
        b.active || sv.active || f is com.srm.app.update.FwState.Downloading || f is com.srm.app.update.FwState.Uploading || f is com.srm.app.update.FwState.Finishing
    }

    init {
        viewModelScope.launch {
            var on = false
            keepAlive.collect { want ->
                if (want == on) return@collect
                on = want
                val ctx = getApplication<Application>()
                val i = android.content.Intent(ctx, KeepAliveService::class.java)
                try {
                    if (want) androidx.core.content.ContextCompat.startForegroundService(ctx, i) else ctx.stopService(i)
                } catch (_: Exception) {
                }
            }
        }
        viewModelScope.launch {
            ble.linkLost.collect {
                val working = runner.isActive || service.isActive || _mixTestRunning.value || machine.active.value.isNotEmpty()
                if (working) {
                    eventLog.add(LogKind.LINK, S(R.string.s472))
                    raiseAlarm()
                } else {
                    eventLog.add(LogKind.LINK, S(R.string.s471))
                    warn()
                }
            }
        }
        viewModelScope.launch {
            runner.events.collect { e ->
                when (e) {
                    BatchEvent.ALARM -> raiseAlarm()
                    BatchEvent.START -> if (_settings.value.sound) sounds.start()
                    BatchEvent.DONE -> if (_settings.value.sound) sounds.done()
                }
            }
        }
    }

    val selected: Recipe get() = _recipes.value.firstOrNull { it.id == _selectedId.value } ?: _recipes.value.first()

    fun go(s: Screen) {
        // во время партии сервисные экраны и меню закрыты: партия владеет прибором
        if (runner.ui.value.active && (s == Screen.Service || s in MENU_SCREENS)) return
        if (_screen.value == Screen.Test && s != Screen.Test) { tester.cancel(); mixTestStop() }
        _screen.value = s
    }

    /** Назад: из Дозирования нельзя во время партии; подэкраны меню возвращают в меню, остальные на главную. */
    fun back(): Boolean {
        val cur = _screen.value
        if (cur == Screen.Home) return false
        if (cur == Screen.Dosing && runner.ui.value.active) return true
        if (cur == Screen.Test) { tester.cancel(); mixTestStop() }
        _screen.value = when {
            cur == Screen.Dosing -> Screen.Batch
            cur == Screen.Wizard -> Screen.Calib
            cur in MENU_SCREENS && cur != Screen.Menu -> Screen.Menu
            else -> Screen.Home
        }
        return true
    }

    fun select(id: String) {
        _selectedId.value = id
        _screen.value = Screen.Batch
    }

    fun toggleFavorite(id: String) = mutateRecipes { list -> list.map { if (it.id == id) it.copy(favorite = !it.favorite) else it } }

    fun addRecipe(name: String, a: Float, b: Float, c: Float, molecule: Int = -1) = mutateRecipes { list ->
        list + Recipe("r${System.currentTimeMillis()}", name, "", 0xFF8793FF, a, b, c, molecule = molecule)
    }

    fun updateRecipe(id: String, name: String, a: Float, b: Float, c: Float, molecule: Int = -1) = mutateRecipes { list ->
        list.map { if (it.id == id) it.copy(name = name, a = a, b = b, c = c, molecule = molecule) else it }
    }

    fun deleteRecipe(id: String) = mutateRecipes { list ->
        if (list.size > 1) list.filterNot { it.id == id } else list
    }.also { if (_selectedId.value == id) _selectedId.value = _recipes.value.first().id }

    private fun mutateRecipes(f: (List<Recipe>) -> List<Recipe>) {
        _recipes.update(f)
        store.saveRecipes(_recipes.value)
    }

    // ---- калибровка FG и проверка парковки мешалки ----
    private val FG_CAL_REVS = 20   // сколько оборотов мешалка делает при калибровке FG
    private val _fgCal = MutableStateFlow("")
    val fgCal: StateFlow<String> = _fgCal.asStateFlow()
    @Volatile private var calStartPulses = 0
    @Volatile private var calPulses = 0

    // ---- ручная проверка направления мешалки: 3 с на 30 % ----
    private val _mixTest = MutableStateFlow("")
    val mixTest: StateFlow<String> = _mixTest.asStateFlow()
    private var mixTestJob: kotlinx.coroutines.Job? = null
    private val _mixTestRunning = MutableStateFlow(false)
    val mixTestRunning: StateFlow<Boolean> = _mixTestRunning.asStateFlow()

    fun mixTestStart(cw: Boolean, speed: Int = 20) {
        if (tester.busy || _fgCalStage.value == 1 || _fgCalStage.value == 3) return
        if (runner.isActive || service.isActive || _alarm.value || ble.link.value != com.srm.app.ble.LinkState.READY || ble.demo.value) return
        if (!ble.state.value.opt2Bottom) {
            mixTestJob?.cancel()
            warn()
            mixTestJob = viewModelScope.launch {
                _mixTest.value = S(R.string.s014)
                kotlinx.coroutines.delay(4000)
                _mixTest.value = ""
            }
            return
        }
        mixTestJob?.cancel()
        mixTestJob = viewModelScope.launch {
            _mixTestRunning.value = true
            try {
                _mixTest.value = S(if (cw) R.string.s467 else R.string.s466)
                val sp = speed.coerceIn(5, 100)
                machine.run(Node.MIXER, if (cw) -sp else sp)
                kotlinx.coroutines.delay(3000)
            } finally {
                machine.stop(Node.MIXER)
                _mixTest.value = ""
                _mixTestRunning.value = false
            }
        }
    }

    fun mixTestStop() { mixTestJob?.cancel() }

    /** 0 — ничего, 1 — мешалка делает обороты, 2 — доводка до метки. */
    private val _fgCalStage = MutableStateFlow(0)
    val fgCalStage: StateFlow<Int> = _fgCalStage.asStateFlow()
    private var fgCalS0 = 0
    private var fgCalRej0 = 0
    val fgCalSpeed = MutableStateFlow(5)   // скорость вращения при калибровке FG, %
    private var fgCalJob: kotlinx.coroutines.Job? = null

    private fun fgCalPulses() = (ble.state.value.fgPulses - fgCalS0) and 0xFFFF

    fun fgCalStart() {
        if (runner.isActive || service.isActive || _alarm.value || ble.link.value != com.srm.app.ble.LinkState.READY || ble.demo.value || _fgCalStage.value == 1) return
        if (!ble.state.value.opt2Bottom) {
            _fgCal.value = S(R.string.s014)
            warn()
            return
        }
        fgCalJob = viewModelScope.launch {
            val speed = fgCalSpeed.value.coerceIn(5, 50)   // прошивка растягивает 1…100 % на 40…100 % ШИМ: 5 % это примерно 43 % ШИМ, самый медленный уверенный ход
            val ppr = ble.state.value.fgPpr.takeIf { it > 1f } ?: 60f
            // останавливаемся чуть не доходя до метки: дальше только шажки вперёд
            // запас до метки на выбег: по замерам ~26 импульсов на 5 %, ~38 на 30 %, ~90 на 50 %
            val margin = if (speed <= 30) 26 + Math.round((speed - 5) * 0.5f) else 38 + Math.round((speed - 30) * 2.6f)
            val target = Math.round(FG_CAL_REVS * ppr) - margin
            fgCalS0 = ble.state.value.fgPulses   // мотор стоит, значение точное
            fgCalRej0 = ble.state.value.fgRejected
            calPulses = 0
            _fgCalStage.value = 1
            _fgCal.value = S(R.string.s495, FG_CAL_REVS)
            try {
                machine.run(Node.MIXER, speed)
                val t0 = System.currentTimeMillis()
                while (fgCalPulses() < target && System.currentTimeMillis() - t0 < 180_000L) kotlinx.coroutines.delay(20)
            } catch (e: kotlinx.coroutines.CancellationException) {
                machine.stop(Node.MIXER)
                _fgCalStage.value = 0
                _fgCal.value = ""
                throw e
            }
            machine.stop(Node.MIXER)
            kotlinx.coroutines.delay(1500)   // дать провернуться по инерции
            calPulses = fgCalPulses()
            _fgCalStage.value = 2
            _fgCal.value = S(R.string.s016, calPulses) + "\n" + S(R.string.s497, (ble.state.value.fgRejected - fgCalRej0) and 0xFFFF)
            if (_settings.value.sound) sounds.done()
        }
    }

    fun fgCalCancel() { fgCalJob?.cancel(); _fgCalStage.value = 0; _fgCal.value = "" }

    /** Шажок вперёд (против часовой, как и вращение при калибровке): 1–3 импульса. */
    fun fgCalJog() {
        if (_fgCalStage.value != 2 || ble.link.value != com.srm.app.ble.LinkState.READY) return
        fgCalJob = viewModelScope.launch {
            _fgCalStage.value = 3
            try {
                machine.run(Node.MIXER, 5)
                kotlinx.coroutines.delay(90)
            } finally {
                machine.stop(Node.MIXER)
            }
            kotlinx.coroutines.delay(700)
            calPulses = fgCalPulses()
            _fgCalStage.value = 2
            _fgCal.value = S(R.string.s016, calPulses) + "\n" + S(R.string.s497, (ble.state.value.fgRejected - fgCalRej0) and 0xFFFF)
        }
    }

    fun fgCalApply(revs: Int) {
        if (_fgCalStage.value != 2 || calPulses <= 0 || revs <= 0) { _fgCal.value = S(R.string.s017); return }
        val ppr = calPulses / revs.toFloat()
        val v = Math.round(ppr * 100f)
        if (v !in 1000..32000) { _fgCal.value = S(R.string.s018, "%.2f".format(ppr)); return }
        ble.send(com.srm.app.ble.SrmProtocol.command(com.srm.app.ble.SrmProtocol.CMD_FG_CAL2, 0, v))
        mark("fg")
        _fgCal.value = S(R.string.s019, "%.2f".format(v / 100f))
        calPulses = 0
        _fgCalStage.value = 0
    }

    fun parkTest() {
        if (runner.isActive || service.isActive || _alarm.value || ble.link.value != com.srm.app.ble.LinkState.READY || !ble.state.value.zeroValid) return
        if (!ble.state.value.opt2Bottom) { _fgCal.value = S(R.string.s020); return }
        ble.send(com.srm.app.ble.SrmProtocol.command(com.srm.app.ble.SrmProtocol.CMD_MIX_PARK, settings.value.parkSpeed, 0))
    }

    fun startBatch() {
        if (_alarm.value || busy.value != null) return
        // ручные действия с мешалкой и узлами мешали бы партии
        if (_fgCalStage.value == 1 || _fgCalStage.value == 3 || _mixTestRunning.value || tester.busy) { warn(); return }
        if (_fgCalStage.value != 0) fgCalCancel()
        _paddleInCup.value = false
        runner.start(selected)
        _screen.value = Screen.Dosing
    }

    private fun batchAborted(dosed: Map<Node, Float>) {
        if (dosed.values.all { it <= 0f }) return
        _inventory.update { inv -> inv.mapValues { (n, v) -> (v - (dosed[n] ?: 0f)).coerceAtLeast(0f) } }
        store.saveInventory(_inventory.value)
    }

    private fun batchFinished(recipe: Recipe, dosed: Map<Node, Float>) {
        _paddleInCup.value = true
        mutateRecipes { list -> list.map { if (it.id == recipe.id) it.copy(lastUsed = System.currentTimeMillis()) else it } }
        _inventory.update { inv -> inv.mapValues { (n, v) -> (v - (dosed[n] ?: 0f)).coerceAtLeast(0f) } }
        store.saveInventory(_inventory.value)
    }

    fun setStock(node: Node, grams: Float) {
        val cap = _settings.value.capacity(node)
        _inventory.update { it + (node to grams.coerceIn(0f, cap)) }
        store.saveInventory(_inventory.value)
    }

    fun refill(node: Node) {
        _inventory.update { it + (node to _settings.value.capacity(node)) }
        store.saveInventory(_inventory.value)
    }

    fun updateSettings(f: (Settings) -> Settings) {
        _settings.update(f)
        store.saveSettings(_settings.value)
    }

    fun checkFirmware() { viewModelScope.launch { fw.check() } }

    /** Обновление прошивки платы: только когда прибор простаивает и нет тревоги. */
    fun installFirmware(info: com.srm.app.update.FwInfo) {
        if (runner.isActive || service.isActive || _alarm.value || fw.isBusy) return
        machine.stopAll()
        fwJob = viewModelScope.launch { fw.install(info) }
    }

    fun cancelFirmware() { fwJob?.cancel() }

    fun checkForUpdates() { viewModelScope.launch { updater.check() } }

    fun installUpdate(info: com.srm.app.update.UpdateInfo) { viewModelScope.launch { updater.downloadAndInstall(info) } }

    init { checkForUpdates() }

    fun tareScale() { ble.send(SrmProtocol.command(SrmProtocol.CMD_TARE)); mark("tare") }
    fun zeroVacuum() { ble.send(SrmProtocol.command(SrmProtocol.CMD_ZERO_VACUUM)); mark("vac") }
    fun calibrateScale(grams: Int) { ble.send(SrmProtocol.command(SrmProtocol.CMD_CAL_SCALE, 0, grams)); mark("scale") }

    // ---- резервная копия ----
    fun exportBackup(): String = store.exportJson()

    /** Восстановить из файла. Возвращает число калибровок насосов или -1, если файл не от SRM. */
    fun importBackup(text: String): Int {
        if (busy.value != null) return -2
        val n = store.importJson(text)
        if (n >= 0) {
            _recipes.value = store.loadRecipes()
            _selectedId.value = _recipes.value.first().id
            _calib.value = store.loadCalib()
            _inventory.value = store.loadInventory()
            _settings.value = store.loadSettings()
            _marks.value = store.loadMarks()
        }
        return n
    }

    fun emergencyStop() {
        tester.cancel()
        if (calibrator.ui.value.node != null) calibrator.cancel()
        if (_fgCalStage.value == 1 || _fgCalStage.value == 3) fgCalCancel()
        mixTestStop()
        if (service.isActive) service.stop()
        if (runner.isActive) runner.stop()
        machine.stopAll()
    }

    override fun onCleared() {
        machine.stopAll()
        ble.disconnect()
    }
}
