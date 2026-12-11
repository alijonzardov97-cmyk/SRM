package com.srm.app

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.srm.app.ble.BleClient
import com.srm.app.ble.Node
import com.srm.app.ble.SrmProtocol
import com.srm.app.data.CalibEntry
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
import kotlinx.coroutines.flow.update

enum class Screen { Home, Recipes, Batch, Dosing, Calib, Test, Dev, Service }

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
    val settings: StateFlow<Settings> = _settings.asStateFlow()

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

    private val sounds = Sounds(viewModelScope)

    /** Тревога горит и сирена звучит, пока пользователь не нажмёт «Сбросить тревогу». */
    private val _alarm = MutableStateFlow(false)
    val alarm: StateFlow<Boolean> = _alarm.asStateFlow()
    private var alarmJob: kotlinx.coroutines.Job? = null

    private fun raiseAlarm() {
        _alarm.value = true
        alarmJob?.cancel()
        alarmJob = viewModelScope.launch {
            while (_alarm.value) {
                if (_settings.value.sound) sounds.alarm()
                kotlinx.coroutines.delay(1100)
            }
        }
    }

    fun resetAlarm() {
        _alarm.value = false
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

    fun go(s: Screen) { _screen.value = s }

    /** Назад: из Дозирования нельзя во время партии, остальные подэкраны возвращают на главную. */
    fun back(): Boolean {
        if (_screen.value == Screen.Home) return false
        if (_screen.value == Screen.Dosing && runner.ui.value.active) return true
        _screen.value = if (_screen.value == Screen.Dosing) Screen.Batch else Screen.Home
        return true
    }

    fun select(id: String) {
        _selectedId.value = id
        _screen.value = Screen.Batch
    }

    fun toggleFavorite(id: String) = mutateRecipes { list -> list.map { if (it.id == id) it.copy(favorite = !it.favorite) else it } }

    fun addRecipe(name: String, a: Float, b: Float, c: Float) = mutateRecipes { list ->
        list + Recipe("r${System.currentTimeMillis()}", name, "", 0xFF8793FF, a, b, c)
    }

    fun updateRecipe(id: String, name: String, a: Float, b: Float, c: Float) = mutateRecipes { list ->
        list.map { if (it.id == id) it.copy(name = name, a = a, b = b, c = c) else it }
    }

    fun deleteRecipe(id: String) = mutateRecipes { list ->
        if (list.size > 1) list.filterNot { it.id == id } else list
    }.also { if (_selectedId.value == id) _selectedId.value = _recipes.value.first().id }

    private fun mutateRecipes(f: (List<Recipe>) -> List<Recipe>) {
        _recipes.update(f)
        store.saveRecipes(_recipes.value)
    }

    // ---- калибровка FG и проверка парковки мешалки ----
    private val _fgCal = MutableStateFlow("")
    val fgCal: StateFlow<String> = _fgCal.asStateFlow()
    @Volatile private var calStartPulses = 0
    @Volatile private var calPulses = 0

    fun fgCalStart() {
        if (runner.isActive || _alarm.value || ble.link.value != com.srm.app.ble.LinkState.READY || ble.demo.value) return
        viewModelScope.launch {
            val speed = 30
            val s0 = ble.state.value.fgPulses
            _fgCal.value = "Мешалка вращается 10 с, считайте обороты выходного вала…"
            machine.run(Node.MIXER, speed)
            kotlinx.coroutines.delay(10000)
            machine.stop(Node.MIXER)
            kotlinx.coroutines.delay(1500)   // дать провернуться по инерции
            val s1 = ble.state.value.fgPulses
            calPulses = (s1 - s0) and 0xFFFF
            _fgCal.value = "Насчитано импульсов: $calPulses. Введите, сколько оборотов сделал выходной вал, и нажмите «Применить»"
        }
    }

    fun fgCalApply(revs: Float) {
        if (calPulses <= 0 || revs <= 0f) { _fgCal.value = "Сначала выполните «Старт 10 с»"; return }
        val ppr = calPulses / revs
        val v = Math.round(ppr * 10f)
        if (v !in 10..32000) { _fgCal.value = "Получилось странное значение (${"%.1f".format(ppr)}). Проверьте число оборотов"; return }
        ble.send(com.srm.app.ble.SrmProtocol.command(com.srm.app.ble.SrmProtocol.CMD_FG_CAL, 0, v))
        _fgCal.value = "Сохранено: ${"%.1f".format(v / 10f)} импульсов на оборот. Нулевое положение сброшено: задайте его кнопками на приборе"
        calPulses = 0
    }

    fun parkTest() {
        if (runner.isActive || _alarm.value || ble.link.value != com.srm.app.ble.LinkState.READY || !ble.state.value.zeroValid) return
        ble.send(com.srm.app.ble.SrmProtocol.command(com.srm.app.ble.SrmProtocol.CMD_MIX_PARK, settings.value.parkSpeed, 0))
    }

    fun startBatch() {
        if (_alarm.value) return
        runner.start(selected)
        _screen.value = Screen.Dosing
    }

    private fun batchAborted(dosed: Map<Node, Float>) {
        if (dosed.values.all { it <= 0f }) return
        _inventory.update { inv -> inv.mapValues { (n, v) -> (v - (dosed[n] ?: 0f)).coerceAtLeast(0f) } }
        store.saveInventory(_inventory.value)
    }

    private fun batchFinished(recipe: Recipe, dosed: Map<Node, Float>) {
        mutateRecipes { list -> list.map { if (it.id == recipe.id) it.copy(lastUsed = System.currentTimeMillis()) else it } }
        _inventory.update { inv -> inv.mapValues { (n, v) -> (v - (dosed[n] ?: 0f)).coerceAtLeast(0f) } }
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

    fun tareScale() { ble.send(SrmProtocol.command(SrmProtocol.CMD_TARE)) }
    fun zeroVacuum() { ble.send(SrmProtocol.command(SrmProtocol.CMD_ZERO_VACUUM)) }
    fun calibrateScale(grams: Int) { ble.send(SrmProtocol.command(SrmProtocol.CMD_CAL_SCALE, 0, grams)) }

    fun emergencyStop() {
        tester.cancel()
        if (service.isActive) service.stop()
        if (runner.isActive) runner.stop()
        machine.stopAll()
    }

    override fun onCleared() {
        machine.stopAll()
        ble.disconnect()
    }
}
