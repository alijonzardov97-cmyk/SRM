package com.srm.app.test

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.srm.app.ble.BleClient
import com.srm.app.ble.Node
import com.srm.app.ble.SrmProtocol
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/**
 * Экран «Проверка узлов». Пока узел включён, команда SET повторяется каждые 500 мс:
 * прошивка останавливает выходы через 1500 мс без команд (см. docs/PROTOCOL.md).
 */
class TestViewModel(app: Application) : AndroidViewModel(app) {

    val ble = BleClient(app)

    /** Активные узлы и их значения. */
    private val _active = MutableStateFlow<Map<Node, Int>>(emptyMap())
    val active: StateFlow<Map<Node, Int>> = _active.asStateFlow()

    /** Выбранная скорость на ползунке для каждого узла, % (0…100). */
    private val _speed = MutableStateFlow(Node.entries.associateWith { 60 })
    val speed: StateFlow<Map<Node, Int>> = _speed.asStateFlow()

    init {
        viewModelScope.launch {
            while (true) {
                val cur = _active.value
                if (cur.isEmpty()) {
                    ble.send(SrmProtocol.command(SrmProtocol.CMD_PING))
                } else {
                    cur.forEach { (n, v) -> ble.send(SrmProtocol.command(SrmProtocol.CMD_SET, n.id, v)) }
                }
                delay(500)
            }
        }
        // концевики мешалки снимают подъём в приложении (прошивка останавливает сама)
        viewModelScope.launch {
            ble.state.collect { s ->
                val lift = _active.value[Node.LIFT] ?: return@collect
                if ((lift > 0 && s.opt1Top) || (lift < 0 && s.opt2Bottom)) stop(Node.LIFT)
            }
        }
    }

    fun setSpeed(node: Node, percent: Int) {
        _speed.update { it + (node to percent) }
        // если узел уже работает, обновляем значение на лету
        _active.value[node]?.let { old ->
            val sign = if (old < 0) -1 else 1
            _active.update { it + (node to sign * percent) }
        }
    }

    /** direction: +1 / −1; для узлов без направления всегда +1. */
    fun start(node: Node, direction: Int = 1) {
        val value = when (node) {
            Node.VALVE -> 1
            Node.LIFT -> direction * 100
            else -> direction * (_speed.value[node] ?: 60)
        }
        _active.update { it + (node to value) }
        ble.send(SrmProtocol.command(SrmProtocol.CMD_SET, node.id, value))
    }

    fun stop(node: Node) {
        _active.update { it - node }
        ble.send(SrmProtocol.command(SrmProtocol.CMD_STOP, node.id))
    }

    fun toggle(node: Node, direction: Int = 1) {
        val cur = _active.value[node]
        if (cur != null && (node == Node.VALVE || (cur > 0) == (direction > 0))) stop(node) else start(node, direction)
    }

    fun stopAll() {
        _active.value = emptyMap()
        ble.send(SrmProtocol.command(SrmProtocol.CMD_STOP_ALL))
    }

    override fun onCleared() {
        stopAll()
        ble.disconnect()
    }
}
