// SRM: прошивка ESP32. Протокол: docs/PROTOCOL.md (версия 1).
#include <Arduino.h>
#include <Wire.h>
#include <Preferences.h>
#include <NimBLEDevice.h>
#include <esp_mac.h>
#include <Update.h>
#if __has_include("fw_version.h")
#include "fw_version.h"   // создаётся сборкой на GitHub: номер прошивки для обновления по воздуху
#endif
#ifndef FW_VERSION
#define FW_VERSION 1
#endif
#include "pins.h"

static const char* SERVICE_UUID = "6e5a0001-5352-4d00-a000-000000000001";
static const char* CMD_UUID     = "6e5a0002-5352-4d00-a000-000000000001";
static const char* STATE_UUID   = "6e5a0003-5352-4d00-a000-000000000001";
static const char* OTA_CTRL_UUID = "6e5a0004-5352-4d00-a000-000000000001";
static const char* OTA_DATA_UUID = "6e5a0005-5352-4d00-a000-000000000001";

enum Cmd : uint8_t { CMD_SET = 1, CMD_STOP = 2, CMD_STOP_ALL = 3, CMD_PING = 4, CMD_TARE = 5, CMD_ZERO_VAC = 6, CMD_CAL_SCALE = 7, CMD_LOCK = 8, CMD_MIX_TURNS = 9, CMD_MIX_PARK = 10, CMD_MIX_ZERO = 11, CMD_FG_CAL = 12, CMD_FG_CAL2 = 13 };
enum Node : uint8_t { N_PUMP_A = 1, N_PUMP_B, N_PUMP_C, N_AUGER, N_LIFT, N_MIXER, N_VIBRO, N_LED, N_VALVE };

// объявлено выше всех функций: Arduino IDE сама вставляет прототипы перед первой функцией
struct Packet { uint8_t cmd, node; int16_t value; };

// Сообщение OTA из BLE-задачи в основной цикл (запись во флэш медленная, в обработчике BLE её делать нельзя)
struct OtaMsg { uint8_t type; uint32_t a, b; uint16_t len; uint8_t d[240]; };
enum OtaType : uint8_t { OTA_BEGIN = 1, OTA_DATA = 2, OTA_END = 3, OTA_ABORT = 4 };

constexpr uint32_t WATCHDOG_MS = 1500;
constexpr uint32_t LED_BLINK_MS = 250;      // полупериод мигания светодиода при аварии
constexpr uint32_t ALARM_HOLD_MS = 1500;    // красный от команды приложения гаснет сам, если команда не повторяется
constexpr uint32_t STATE_PERIOD_MS = 200;
constexpr uint32_t LIFT_MAX_MS = 45000;     // страховка: подъём не дольше этого без концевика

// ---------- PCA9685 ----------
static bool pcaOk = false;
static uint8_t pcaAddr = PCA_ADDR;     // реальный адрес PCA9685 на шине: если адресные ноги плавают, ищется сканированием

static bool pcaWrite(uint8_t reg, const uint8_t* d, size_t n) {
    Wire.beginTransmission(pcaAddr);
    Wire.write(reg);
    for (size_t i = 0; i < n; i++) Wire.write(d[i]);
    return Wire.endTransmission() == 0;
}
static bool pcaWrite1(uint8_t reg, uint8_t v) { return pcaWrite(reg, &v, 1); }
static bool pcaRead1(uint8_t reg, uint8_t* out) {
    Wire.beginTransmission(pcaAddr);
    Wire.write(reg);
    if (Wire.endTransmission(false) != 0) return false;
    if (Wire.requestFrom((int)pcaAddr, 1) != 1) return false;
    *out = Wire.read();
    return true;
}

static void pcaChannel(uint8_t ch, uint16_t duty /*0..4095, 4096 = полностью включён*/) {
    uint8_t b[4];
    if (duty == 0) { b[0] = 0; b[1] = 0; b[2] = 0; b[3] = 0x10; }          // full off
    else if (duty >= 4096) { b[0] = 0; b[1] = 0x10; b[2] = 0; b[3] = 0; }  // full on
    else { b[0] = 0; b[1] = 0; b[2] = duty & 0xFF; b[3] = duty >> 8; }
    pcaOk = pcaWrite(0x06 + 4 * ch, b, 4) && pcaOk;
}
static void pcaAllOff() {
    for (int i = 0; i < 16; i++) pcaChannel(i, 0);
}
// диагностика шины I2C: сколько раз PCA9685 пропадал, какой адрес откликается, уровни линий в покое
static uint8_t pcaFails = 0;
static uint8_t i2cFound = 0;       // первый откликнувшийся адрес на шине (0 = никто)
static uint32_t i2cScanMs = 0;
static void i2cScan() {
    i2cFound = 0;
    for (uint8_t a = 1; a < 127; a++) {
        Wire.beginTransmission(a);
        if (Wire.endTransmission() == 0) { i2cFound = a; break; }
    }
}
static bool pcaInit() {
    pcaOk = true;
    pcaOk = pcaWrite1(0x00, 0x10) && pcaOk;           // MODE1: sleep, чтобы менять PRE_SCALE
    uint8_t pre = (uint8_t)(25000000.0f / (4096.0f * PCA_FREQ_HZ) - 1.0f + 0.5f);
    pcaOk = pcaWrite1(0xFE, pre) && pcaOk;
    pcaOk = pcaWrite1(0x01, 0x04) && pcaOk;           // MODE2: totem pole
    pcaOk = pcaWrite1(0x00, 0x20) && pcaOk;           // MODE1: проснуться, auto-increment
    delay(2);
    if (pcaOk) {                                        // проверка чтением: записанное должно читаться обратно
        uint8_t m1 = 0, pr = 0;
        pcaOk = pcaRead1(0x00, &m1) && pcaRead1(0xFE, &pr) && (m1 & 0x20) && pr == pre;
    }
    pcaAllOff();
    return pcaOk;
}
// PCA9685 не отвечает по своему адресу: перебрать адреса 0x40…0x7F (кроме 0x70, общий вызов) и взять тот, где устройство ведёт себя как PCA9685
static bool pcaFind() {
    uint8_t keep = pcaAddr;
    for (uint8_t a = 0x40; a <= 0x7F; a++) {
        if (a == 0x70) continue;
        Wire.beginTransmission(a);
        if (Wire.endTransmission() != 0) continue;
        pcaAddr = a;
        uint8_t t;
        if (!pcaRead1(0x00, &t) || !pcaRead1(0xFE, &t)) continue;   // сначала только чтение: чужое устройство не трогаем записью
        if (pcaInit()) return true;
    }
    pcaAddr = keep;
    return false;
}

// Мотор на DRV8837: value −100..100 %
static void motor(const MotorCh& m, int value) {
    int v = constrain(value, -100, 100);
    uint16_t duty = (uint16_t)((abs(v) * 4096L) / 100);
    if (v > 0) { pcaChannel(m.in2, 0); pcaChannel(m.in1, duty); }
    else if (v < 0) { pcaChannel(m.in1, 0); pcaChannel(m.in2, duty); }
    else { pcaChannel(m.in1, 0); pcaChannel(m.in2, 0); }
}

// ---------- LEDC ----------
constexpr int LEDC_MIX = 0, LEDC_VIB = 1;
// Совместимо с ядром ESP32 для Arduino 2.x и 3.x: в 3.x ШИМ адресуется по выводу, в 2.x по каналу
static int ledcPins[2] = {0, 0};
static void ledcSetup8(int ch, int pin, uint32_t hz) {
    ledcPins[ch] = pin;
#if ESP_ARDUINO_VERSION_MAJOR >= 3
    ledcAttach(pin, hz, 10);
    ledcWrite(pin, 0);
#else
    ledcSetup(ch, hz, 10);
    ledcAttachPin(pin, ch);
    ledcWrite(ch, 0);
#endif
}
static void ledcPercent(int ch, int percent) {
    uint32_t duty = (uint32_t)(constrain(percent, 0, 100) * 1023L / 100);
#if ESP_ARDUINO_VERSION_MAJOR >= 3
    ledcWrite(ledcPins[ch], duty);
#else
    ledcWrite(ch, duty);
#endif
}

// ---------- HX711 ----------
static Preferences prefs;
static int32_t hxTare = 0;
static float hxCounts = DEFAULT_COUNTS_PER_GRAM;
static volatile int32_t hxRaw = 0;
static uint32_t hxLastOk = 0;
static portMUX_TYPE hxMux = portMUX_INITIALIZER_UNLOCKED;
static float weightG = 0.0f;
static bool hxEverOk = false;
static int32_t hxWinMin = 0, hxWinMax = 0;   // окно 1 с для оценки шума (отладка)
static uint32_t hxWinStart = 0;
static uint32_t hxP2P = 0;                   // размах сырого значения за последнюю секунду, счёты

static bool hxReady() { return digitalRead(PIN_HX_DT) == LOW; }

static bool hxRead(int32_t& out) {
    if (!hxReady()) return false;
    uint32_t v = 0;
    portENTER_CRITICAL(&hxMux);
    for (int i = 0; i < 24; i++) {
        digitalWrite(PIN_HX_SCK, HIGH);
        delayMicroseconds(1);
        v = (v << 1) | (digitalRead(PIN_HX_DT) ? 1 : 0);
        digitalWrite(PIN_HX_SCK, LOW);
        delayMicroseconds(1);
    }
    digitalWrite(PIN_HX_SCK, HIGH);   // 25-й импульс: канал A, усиление 128
    delayMicroseconds(1);
    digitalWrite(PIN_HX_SCK, LOW);
    portEXIT_CRITICAL(&hxMux);
    if (v & 0x800000) v |= 0xFF000000;
    out = (int32_t)v;
    return true;
}

// Лёгкий фильтр веса: медиана из 3 отсчётов -> адаптивное сглаживание -> зона нечувствительности 0,1 г.
// Задержка ~0,3 с; при быстром изменении (>3 г) вес следует почти сразу.
static int32_t hxHist[3];
static uint8_t hxHistN = 0, hxHistI = 0;
static float hxFilt = 0.0f;

static void hxFilterReset(float g) {
    hxHistN = 0; hxHistI = 0;
    hxFilt = g;
    weightG = g;
}

static int32_t hxMedian3() {
    int32_t a[3];
    uint8_t n = hxHistN;
    for (uint8_t i = 0; i < n; i++) a[i] = hxHist[i];
    for (uint8_t i = 1; i < n; i++) {            // сортировка вставками
        int32_t v = a[i]; int j = i - 1;
        while (j >= 0 && a[j] > v) { a[j + 1] = a[j]; j--; }
        a[j + 1] = v;
    }
    return a[n / 2];
}

static void hxPoll() {
    int32_t r;
    if (hxRead(r)) {
        hxRaw = r;
        hxLastOk = millis();
        bool first = !hxEverOk;
        hxEverOk = true;
        if (millis() - hxWinStart >= 1000) {
            hxP2P = (uint32_t)(hxWinMax - hxWinMin);
            hxWinStart = millis(); hxWinMin = hxWinMax = r;
        } else {
            if (r < hxWinMin) hxWinMin = r;
            if (r > hxWinMax) hxWinMax = r;
        }
        hxHist[hxHistI] = r;
        hxHistI = (hxHistI + 1) % 3;
        if (hxHistN < 3) hxHistN++;
        float g = (hxMedian3() - hxTare) / hxCounts;
        if (first) { hxFilterReset(g); return; }
        float err = g - hxFilt;
        float a = (fabsf(err) > 3.0f) ? 0.7f : 0.3f;
        hxFilt += a * err;
        if (fabsf(hxFilt - weightG) >= 0.1f || fabsf(err) > 3.0f) weightG = hxFilt;   // зона нечувствительности
    }
}

// Среднее по n отсчётам (блокирует до ~n/10 с)
static bool hxAverage(int n, int32_t& out) {
    int64_t sum = 0; int got = 0;
    uint32_t t0 = millis();
    while (got < n && millis() - t0 < 3000) {
        int32_t r;
        if (hxRead(r)) { sum += r; got++; }
        else delay(2);
    }
    if (got == 0) return false;
    out = (int32_t)(sum / got);
    return true;
}

// ---------- Давление ----------
static float vacZeroMv = 0.0f;
static float pressureMv() {
    uint32_t s = 0;
    for (int i = 0; i < 16; i++) s += analogReadMilliVolts(PIN_PRESSURE);
    return s / 16.0f;
}
static float vacuumKpa = 0.0f;

// ---------- Состояние выходов ----------
static int speedOf[10] = {0};
// ---------- Обороты мешалки (FG) ----------
static volatile uint32_t fgPulses = 0;
static volatile uint32_t fgLastUs = 0;
static volatile int32_t mixAngleP = 0;      // угол мешалки в импульсах FG от нуля; плюс = против часовой (рабочее направление)
static volatile int8_t mixDirSign = 1;      // направление, в которое включили мотор последний раз (FG направления не даёт)
static float fgPpr = FG_PPR_DEFAULT;        // импульсов на оборот выходного вала
static bool zeroValid = false;              // ноль задан и счёт углов достоверен
static bool parkJob = false, parkDone = false;
static uint32_t parkStartMs = 0;
static uint8_t parkPhase = 0;               // 1 быстрый подход, 2 порция, 3 пауза и проверка
static uint32_t parkPhaseMs = 0, parkJogMs = PARK_JOG_MS, parkJogP0 = 0;
static uint8_t parkLaps = 0;
static float parkCoast = PARK_COAST_PULSES;   // сколько импульсов мешалка проходит по инерции после остановки с ползущей скорости (подстраивается)
static int32_t parkStopAngle = 0;
static bool parkMeasure = false, parkMeasureFast = false;
static float parkCoastFast = 20.0f;           // выбег после остановки с быстрого подхода (подстраивается, зависит от скорости)
static int parkCoastSp = -1;                  // скорость, для которой оценена parkCoastFast
static uint32_t parkSettleMs = PARK_SETTLE_MS;
static int parkSp = 15;
static volatile uint32_t fgRejected = 0;    // сколько импульсов FG отсеяно как помехи
static volatile uint32_t fgPrevUs = 0;      // интервал между двумя последними принятыми импульсами
static void IRAM_ATTR fgIsr() {
    uint32_t t = micros();
    uint32_t dt = t - fgLastUs;
    if (dt < FG_MIN_US) { fgRejected++; return; }                                    // слишком часто для этого мотора
    // при установившейся скорости импульс, пришедший намного раньше ожидаемого, это помеха (при разгоне интервалы длинные, фильтр не работает)
    if (fgPrevUs != 0 && fgPrevUs < FG_RATIO_MAX_PREV_US && dt < fgPrevUs * FG_RATIO_PCT / 100) { fgRejected++; return; }
    fgPulses++; mixAngleP += mixDirSign;
    fgPrevUs = dt > FG_IDLE_US ? 0 : dt;                                             // после остановки история сбрасывается
    fgLastUs = t;
}
// угол внутри оборота, в импульсах 0…fgPpr
static float angleInTurn() {
    float a = fmodf((float)mixAngleP, fgPpr);
    return a < 0 ? a + fgPpr : a;
}
// мешалка в нуле с допуском ± PARK_TOL_PULSES
static bool parkInTol() {
    float c = angleInTurn();
    return c <= PARK_TOL_PULSES || fgPpr - c <= PARK_TOL_PULSES;
}
static uint16_t mixRpm = 0;
static uint32_t rpmLastMs = 0, rpmLastPulses = 0;
static uint32_t mixMoveMs = 0;               // последний момент, когда мотор вращался (или был запущен)
static bool mixerFault = false;              // заклинило / нет сигнала FG
static bool liftFault = false;               // подъём не дошёл до концевика
static bool turnJob = false, turnDone = false;
static uint32_t turnStartPulses = 0, turnTargetPulses = 0, turnStartMs = 0;
static bool mixCw = false;
static bool localLift = false;      // подъём запущен кнопкой на приборе, а не по BLE
static uint32_t lockUntil = 0;      // сенсорные кнопки заблокированы приложением до этого момента
static bool otaActive = false;   // идёт обновление прошивки: выходы заблокированы
// Насосы и шнек: ШИМ с торможением в паузах (один вход постоянно включён, второй инвертированный) —
// на малой скорости у мотора больше момента, чем при свободном выбеге. value −100..100 %
static void pumpPwm(const MotorCh& m, int value) {
    int v = constrain(value, -100, 100);
    uint16_t duty = (uint16_t)((abs(v) * 4096L) / 100);
    if (v > 0) { pcaChannel(m.in1, 4096); pcaChannel(m.in2, 4096 - duty); }
    else if (v < 0) { pcaChannel(m.in2, 4096); pcaChannel(m.in1, 4096 - duty); }
    else { pcaChannel(m.in1, 0); pcaChannel(m.in2, 0); }
}

// стартовый толчок насоса и шнека (индекс 3): сначала PUMP_KICK_MS на полной мощности, потом заданная скорость
static const MotorCh* const PUMP_CH[4] = {&CH_PUMP_A, &CH_PUMP_B, &CH_PUMP_C, &CH_AUGER};
static const int PUMP_DIR[4] = {DIR_PUMP_A, DIR_PUMP_B, DIR_PUMP_C, DIR_AUGER};
static int pumpTarget[4] = {0, 0, 0, 0};
static uint32_t pumpKickMs[4] = {0, 0, 0, 0};
static bool pumpKick[4] = {false, false, false, false};

static void setPump(int i, int v) {
    v = constrain(v, -100, 100);
    if (v == 0) { pumpKick[i] = false; }
    else if (pumpTarget[i] == 0 || (v > 0) != (pumpTarget[i] > 0)) { pumpKick[i] = abs(v) < 100; pumpKickMs[i] = millis(); }
    pumpTarget[i] = v;
    int out = (pumpKick[i] && v != 0) ? (v > 0 ? 100 : -100) : v;
    pumpPwm(*PUMP_CH[i], out * PUMP_DIR[i]);
}

static void pumpKickPoll() {
    for (int i = 0; i < 4; i++) {
        if (!pumpKick[i] || millis() - pumpKickMs[i] < PUMP_KICK_MS) continue;
        pumpKick[i] = false;
        pumpPwm(*PUMP_CH[i], pumpTarget[i] * PUMP_DIR[i]);
    }
}

static bool valveOpen = false;
static uint32_t liftStartMs = 0;
static bool error = false;

static bool optTop() { return digitalRead(PIN_OPT1) == OPT_TRIGGERED_LEVEL; }
static bool optBottom() { return digitalRead(PIN_OPT2) == OPT_TRIGGERED_LEVEL; }

static void setValve(bool open) {
    valveOpen = open;
    digitalWrite(PIN_VALVE, open ? VALVE_OPEN_LEVEL : !VALVE_OPEN_LEVEL);
}

static bool alarmArmed = false;        // команда «авария» от приложения (узел N_LED, значение < 0)
static uint32_t alarmUntilMs = 0;

static void stopNode(uint8_t n) {
    speedOf[n] = 0;
    if (n == N_LIFT) localLift = false;
    if (n == N_MIXER) mixRpm = mixRpm;   // обороты пересчитываются в loop()
    switch (n) {
        case N_PUMP_A: setPump(0, 0); break;
        case N_PUMP_B: setPump(1, 0); break;
        case N_PUMP_C: setPump(2, 0); break;
        case N_AUGER:  setPump(3, 0); break;
        case N_LIFT:   motor(CH_LIFT, 0); break;
        case N_MIXER:  ledcPercent(LEDC_MIX, 0); break;
        case N_VIBRO:  ledcPercent(LEDC_VIB, 0); digitalWrite(PIN_VIB_EN, LOW); break;
        case N_LED:    alarmArmed = false; break;   // синим и красным управляет loop()
        case N_VALVE:  setValve(false); break;
    }
}
static void stopAll() {
    turnJob = false;
    parkJob = false;
    mixerFault = false;
    liftFault = false;
    for (uint8_t n = N_PUMP_A; n <= N_VALVE; n++) stopNode(n);
    pcaAllOff();
}

static void setNode(uint8_t n, int v) {
    switch (n) {
        case N_PUMP_A: speedOf[n] = v; setPump(0, v); break;
        case N_PUMP_B: speedOf[n] = v; setPump(1, v); break;
        case N_PUMP_C: speedOf[n] = v; setPump(2, v); break;
        case N_AUGER:  speedOf[n] = v; setPump(3, v); break;
        case N_LIFT: {
            int dir = v > 0 ? 1 : (v < 0 ? -1 : 0);
            if ((dir > 0 && optTop()) || (dir < 0 && optBottom())) dir = 0;  // уже на концевике
            if (dir != 0 && speedOf[n] == 0) liftStartMs = millis();
            speedOf[n] = dir * 100;
            motor(CH_LIFT, dir * 100 * DIR_LIFT);
            break;
        }
        case N_MIXER: {
            // −100..100: плюс = против часовой (рабочее), минус = по часовой (отвинчивание)
            int sp = constrain(v, -100, 100);
            bool cw = sp < 0;
            if (cw != mixCw && speedOf[n] != 0) {   // смена направления на ходу: сначала остановить
                ledcPercent(LEDC_MIX, 0);
                delay(300);
            }
            mixCw = cw;
            mixDirSign = cw ? -1 : 1;
            if (speedOf[n] == 0 && sp != 0) mixMoveMs = millis();
            digitalWrite(PIN_MIX_DIR, cw ? !MIX_DIR_LEVEL : MIX_DIR_LEVEL);
            speedOf[n] = sp;
            { int p = abs(sp); ledcPercent(LEDC_MIX, p <= 0 ? 0 : MIX_MIN_DUTY_PCT + (p * (100 - MIX_MIN_DUTY_PCT) + 50) / 100); }   // 1…100 % команды -> MIX_MIN_DUTY_PCT…100 % ШИМ
            break;
        }
        case N_VIBRO:
            // DRV2603: в режиме PWM вибрации нет при скважности 0…50 %, полная сила только при 100 %.
            // Поэтому любая команда «включить» (скорость > 0) даёт 100 % без регулировки, 0 — выключить.
            speedOf[n] = v > 0 ? 100 : 0;
            digitalWrite(PIN_VIB_EN, speedOf[n] > 0 ? HIGH : LOW);
            ledcPercent(LEDC_VIB, speedOf[n]);
            break;
        case N_LED:
            // индикация ведёт сама плата: единственный светодиод горит, пока питание есть и ошибок нет, и мигает при ошибке.
            // значение < 0 = «авария» от приложения (повторяется каждые 500 мс), 0 и больше = снять аварию
            if (v < 0) { alarmArmed = true; alarmUntilMs = millis() + ALARM_HOLD_MS; }
            else alarmArmed = false;
            break;
        case N_VALVE:
            speedOf[n] = v ? 1 : 0;
            setValve(v != 0);
            break;
    }
}

// ---------- BLE ----------
static QueueHandle_t cmdQueue;
static volatile bool connected = false;
static volatile bool disconnectFlag = false;
static NimBLECharacteristic* stateChar = nullptr;
static NimBLECharacteristic* otaCtrlChar = nullptr;
static QueueHandle_t otaQueue;

class ServerCb : public NimBLEServerCallbacks {
    void onConnect(NimBLEServer*, ble_gap_conn_desc*) override { connected = true; }
    void onDisconnect(NimBLEServer*) override {
        connected = false;
        disconnectFlag = true;
        NimBLEDevice::startAdvertising();
    }
};
class OtaCtrlCb : public NimBLECharacteristicCallbacks {
    void onWrite(NimBLECharacteristic* c) override {
        std::string v = c->getValue();
        if (v.empty()) return;
        OtaMsg m = {};
        m.type = (uint8_t)v[0];
        if (m.type == OTA_BEGIN && v.size() >= 9) {
            memcpy(&m.a, v.data() + 1, 4);   // размер файла
            memcpy(&m.b, v.data() + 5, 4);   // CRC32
        }
        xQueueSend(otaQueue, &m, 0);
    }
};
class OtaDataCb : public NimBLECharacteristicCallbacks {
    void onWrite(NimBLECharacteristic* c) override {
        std::string v = c->getValue();
        if (v.size() <= 4 || v.size() > 4 + sizeof(OtaMsg::d)) return;
        OtaMsg m = {};
        m.type = OTA_DATA;
        memcpy(&m.a, v.data(), 4);           // смещение
        m.len = (uint16_t)(v.size() - 4);
        memcpy(m.d, v.data() + 4, m.len);
        xQueueSend(otaQueue, &m, 0);         // если очередь полна, пакет теряется: приложение повторит с нужного смещения
    }
};
class CmdCb : public NimBLECharacteristicCallbacks {
    void onWrite(NimBLECharacteristic* c) override {
        std::string v = c->getValue();
        if (v.size() < 4) return;
        Packet p;
        p.cmd = (uint8_t)v[0];
        p.node = (uint8_t)v[1];
        p.value = (int16_t)((uint8_t)v[2] | ((uint8_t)v[3] << 8));
        xQueueSend(cmdQueue, &p, 0);
    }
};

static uint32_t lastCmdMs = 0;
static uint32_t lastSetMs[10] = {0};   // когда приложение в последний раз повторило команду каждого узла

static void sendState();

static void handle(const Packet& p) {
    lastCmdMs = millis();
    switch (p.cmd) {
        case CMD_MIX_TURNS: {
            // node = скорость %, value = число оборотов ×10; вращение по часовой (отвинчивание). Прошивка сама считает обороты по FG.
            if (otaActive || p.value <= 0) break;
            int sp = constrain((int)p.node, 5, 100);
            if (speedOf[N_MIXER] != 0) { stopNode(N_MIXER); delay(300); }
            turnTargetPulses = (uint32_t)lroundf(p.value / 10.0f * fgPpr);
            turnStartPulses = fgPulses;
            turnStartMs = millis();
            turnDone = false;
            turnJob = true;
            setNode(N_MIXER, -sp);
            sendState();   // приложение сразу видит, что задание принято
            break;
        }
        case CMD_MIX_PARK: {
            // node = скорость %, вращение против часовой до нуля (угла, заданного кнопкой «вверх» внизу), подход всегда с одной стороны
            if (otaActive || !zeroValid) break;
            int sp = constrain((int)p.node, 5, 100);
            if (speedOf[N_MIXER] != 0) { stopNode(N_MIXER); delay(300); }
            parkDone = false;
            if (parkInTol()) { parkDone = true; break; }   // уже в нуле
            float cur = angleInTurn();
            parkJob = true;
            parkStartMs = millis();
            parkSp = sp; parkLaps = 0; parkJogMs = PARK_JOG_MS;
            if (parkCoastSp != sp) { parkCoastFast = 8.0f + 0.6f * sp; parkCoastSp = sp; }   // начальная оценка выбега для этой скорости
            if (fgPpr - cur > parkCoastFast + PARK_AIM_PULSES + 2.0f) { parkPhase = 1; setNode(N_MIXER, sp); }   // далеко: быстрый подход
            else if (cur > fgPpr * 0.5f) { parkPhase = 4; setNode(N_MIXER, PARK_JOG_PCT); }       // близко, до нуля не дошли: плавный подход на ползущей скорости
            else { parkPhase = 3; parkPhaseMs = millis(); }                                      // чуть за нулём: проверка и при необходимости лишний круг
            break;
        }
        case CMD_MIX_ZERO:
            if (otaActive) break;
            mixAngleP = 0; zeroValid = true;
            break;
        case CMD_FG_CAL:
            // value = импульсов на оборот ×10; хранится в памяти, ноль после этого надо задать заново
            if (p.value >= 10) {
                fgPpr = p.value / 10.0f;
                prefs.putFloat("fgppr", fgPpr);
                zeroValid = false;
            }
            break;
        case CMD_FG_CAL2:
            // value = импульсов на оборот ×100 (точность 0,01); ноль после этого надо задать заново
            if (p.value >= 1000) {
                fgPpr = p.value / 100.0f;
                prefs.putFloat("fgppr", fgPpr);
                zeroValid = false;
            }
            break;
        case CMD_LOCK:
            lockUntil = p.value ? millis() + 1500 : 0;
            break;
        case CMD_SET:
            if (otaActive) break;
            if (p.node == N_LIFT) localLift = false;   // управление подъёмом перешло к приложению
            if (p.node >= N_PUMP_A && p.node <= N_VALVE) { lastSetMs[p.node] = millis(); setNode(p.node, p.value); }
            break;
        case CMD_STOP:
            if (p.node == N_MIXER) { turnJob = false; parkJob = false; }
            if (p.node >= N_PUMP_A && p.node <= N_VALVE) stopNode(p.node);
            break;
        case CMD_STOP_ALL: stopAll(); break;
        case CMD_PING: break;
        case CMD_TARE: {
            int32_t r;
            if (hxAverage(10, r)) { hxTare = r; prefs.putInt("tare", hxTare); hxFilterReset(0.0f); }
            break;
        }
        case CMD_ZERO_VAC:
            vacZeroMv = pressureMv();
            prefs.putFloat("vzero", vacZeroMv);
            break;
        case CMD_CAL_SCALE: {
            int32_t r;
            if (p.value > 0 && hxAverage(10, r)) {
                float c = (float)(r - hxTare) / (float)p.value;
                if (fabsf(c) > 1.0f) {
                    hxCounts = c;
                    prefs.putFloat("cnt", hxCounts);
                    hxFilterReset((float)p.value);
                }
            }
            break;
        }
    }
}

static void sendState() {
    if (!connected || !stateChar) return;
    uint8_t b[33] = {0};
    b[0] = 1;
    b[1] = (optTop() ? 1 : 0) | (optBottom() ? 2 : 0) | (valveOpen ? 4 : 0) | (error ? 8 : 0) | (turnJob ? 16 : 0) | (turnDone ? 32 : 0) | (mixerFault ? 64 : 0) | (liftFault ? 128 : 0);
    int16_t vac = (int16_t)lroundf(vacuumKpa * 10.0f);
    b[2] = vac & 0xFF; b[3] = (vac >> 8) & 0xFF;
    int32_t w = (int32_t)lroundf(weightG * 10.0f);
    b[4] = w & 0xFF; b[5] = (w >> 8) & 0xFF; b[6] = (w >> 16) & 0xFF; b[7] = (w >> 24) & 0xFF;
    // b[8..9] напряжение питания: делителя на плате нет, остаётся 0
    b[10] = FW_VERSION & 0xFF; b[11] = (FW_VERSION >> 8) & 0xFF;   // версия прошивки
    b[12] = mixRpm & 0xFF; b[13] = (mixRpm >> 8) & 0xFF;            // обороты мешалки, об/мин (по FG)
    b[14] = fgPulses & 0xFF; b[15] = (fgPulses >> 8) & 0xFF;          // счётчик импульсов FG (младшие 16 бит), для калибровки
    uint16_t ang = (uint16_t)lroundf(angleInTurn() / fgPpr * 3600.0f) % 3600;   // угол внутри оборота, 0,1°
    b[16] = ang & 0xFF; b[17] = (ang >> 8) & 0xFF;
    b[18] = (zeroValid ? 1 : 0) | (parkJob ? 2 : 0) | (parkDone ? 4 : 0) | ((zeroValid && parkInTol()) ? 8 : 0);
    uint16_t pprX10 = (uint16_t)lroundf(fgPpr * 10.0f);
    b[19] = pprX10 & 0xFF; b[20] = (pprX10 >> 8) & 0xFF;               // импульсов на оборот ×10
    int32_t rawNow = hxRaw;
    b[21] = rawNow & 0xFF; b[22] = (rawNow >> 8) & 0xFF; b[23] = (rawNow >> 16) & 0xFF;   // сырое значение HX711 (24 бита)
    float p2pCg = (float)hxP2P / hxCounts * 100.0f;                                       // размах за 1 с, сотые грамма
    uint16_t p2p = p2pCg > 65535.0f ? 65535 : (uint16_t)p2pCg;
    b[24] = p2p & 0xFF; b[25] = (p2p >> 8) & 0xFF;
    b[26] = (pcaOk ? 1 : 0) | (gpio_get_level((gpio_num_t)PIN_SDA) ? 2 : 0) | (gpio_get_level((gpio_num_t)PIN_SCL) ? 4 : 0);   // PCA9685 отвечает, уровни SDA/SCL в покое
    b[27] = pcaFails;
    b[28] = pcaOk ? pcaAddr : i2cFound;                                                     // адрес, который откликается на шине
    uint16_t pprX100 = (uint16_t)lroundf(fgPpr * 100.0f);
    b[29] = pprX100 & 0xFF; b[30] = (pprX100 >> 8) & 0xFF;                               // импульсов на оборот ×100
    uint16_t rej = (uint16_t)(fgRejected & 0xFFFF);
    b[31] = rej & 0xFF; b[32] = (rej >> 8) & 0xFF;                                         // отсеяно помех FG с включения (мод. 65536)
    stateChar->setValue(b, sizeof(b));
    stateChar->notify();
}

static void bleStart() {
    uint8_t mac[6];
    esp_read_mac(mac, ESP_MAC_BT);
    char name[16];
    snprintf(name, sizeof(name), "SRM-%02X%02X", mac[4], mac[5]);
    NimBLEDevice::init(name);
    NimBLEDevice::setMTU(247);
    NimBLEServer* server = NimBLEDevice::createServer();
    server->setCallbacks(new ServerCb());
    NimBLEService* svc = server->createService(SERVICE_UUID);
    NimBLECharacteristic* cmd = svc->createCharacteristic(CMD_UUID, NIMBLE_PROPERTY::WRITE_NR | NIMBLE_PROPERTY::WRITE);
    cmd->setCallbacks(new CmdCb());
    stateChar = svc->createCharacteristic(STATE_UUID, NIMBLE_PROPERTY::NOTIFY | NIMBLE_PROPERTY::READ);
    otaCtrlChar = svc->createCharacteristic(OTA_CTRL_UUID, NIMBLE_PROPERTY::WRITE | NIMBLE_PROPERTY::NOTIFY);
    otaCtrlChar->setCallbacks(new OtaCtrlCb());
    NimBLECharacteristic* otaData = svc->createCharacteristic(OTA_DATA_UUID, NIMBLE_PROPERTY::WRITE_NR | NIMBLE_PROPERTY::WRITE);
    otaData->setCallbacks(new OtaDataCb());
    svc->start();
    NimBLEAdvertising* adv = NimBLEDevice::getAdvertising();
    adv->addServiceUUID(SERVICE_UUID);   // приложение ищет плату по UUID сервиса
    adv->setScanResponse(true);
    adv->start();
    Serial.printf("BLE: %s\n", name);
}


// ---------- Обновление прошивки по воздуху ----------
// Протокол: docs/PROTOCOL.md, раздел «Обновление прошивки». Целостность: CRC32 всего файла.
static uint32_t otaSize = 0, otaCrcExpected = 0, otaCrc = 0xFFFFFFFF, otaReceived = 0, otaLastAck = 0, otaLastChunkMs = 0, otaLastNack = 0;

static uint32_t crc32Update(uint32_t crc, const uint8_t* d, size_t n) {
    for (size_t i = 0; i < n; i++) {
        crc ^= d[i];
        for (int k = 0; k < 8; k++) crc = (crc >> 1) ^ (0xEDB88320u & (-(int32_t)(crc & 1)));
    }
    return crc;
}

static void otaNotify(uint8_t type, uint32_t value) {
    if (!connected || !otaCtrlChar) return;
    uint8_t b[5] = {type, (uint8_t)value, (uint8_t)(value >> 8), (uint8_t)(value >> 16), (uint8_t)(value >> 24)};
    otaCtrlChar->setValue(b, sizeof(b));
    otaCtrlChar->notify();
}

static void otaAbort() {
    if (otaActive) Update.abort();
    otaActive = false;
}

static bool outputsIdle() {
    for (uint8_t n = N_PUMP_A; n <= N_VALVE; n++) if (n != N_LED && speedOf[n] != 0) return false;
    return !valveOpen;
}

static void otaProcess() {
    OtaMsg m;
    while (xQueueReceive(otaQueue, &m, 0) == pdTRUE) {
        switch (m.type) {
            case OTA_BEGIN:
                otaAbort();
                if (!outputsIdle()) { otaNotify(0x81, 1); break; }               // прибор занят
                if (m.a < 100000 || !Update.begin(m.a)) { otaNotify(0x81, 2); break; }  // не помещается / не стартовал
                stopAll();
                otaActive = true;
                otaSize = m.a; otaCrcExpected = m.b; otaCrc = 0xFFFFFFFF;
                otaReceived = 0; otaLastAck = 0; otaLastChunkMs = millis();
                otaNotify(0x81, 0);
                break;
            case OTA_DATA:
                if (!otaActive) break;
                otaLastChunkMs = millis();
                if (m.a != otaReceived) {
                    if (millis() - otaLastNack > 100) { otaLastNack = millis(); otaNotify(0x91, otaReceived); }
                    break;
                }
                if (otaReceived + m.len > otaSize || Update.write(m.d, m.len) != m.len) {
                    otaAbort();
                    otaNotify(0x83, 3);
                    break;
                }
                otaCrc = crc32Update(otaCrc, m.d, m.len);
                otaReceived += m.len;
                if (otaReceived - otaLastAck >= 2048 || otaReceived == otaSize) {
                    otaLastAck = otaReceived;
                    otaNotify(0x90, otaReceived);
                }
                break;
            case OTA_END:
                if (!otaActive) { otaNotify(0x82, 6); break; }
                if (otaReceived != otaSize) { otaAbort(); otaNotify(0x82, 4); break; }
                if ((otaCrc ^ 0xFFFFFFFF) != otaCrcExpected) { otaAbort(); otaNotify(0x82, 5); break; }
                if (!Update.end(true)) { otaActive = false; otaNotify(0x82, 7); break; }
                otaActive = false;
                otaNotify(0x82, 0);
                delay(500);
                ESP.restart();
                break;
            case OTA_ABORT:
                otaAbort();
                break;
        }
    }
    if (otaActive && millis() - otaLastChunkMs > 15000) otaAbort();   // приложение замолчало
}


// ---------- Сенсорные кнопки ----------
static bool btnPrev[2] = {false, false};
static uint32_t btnAt[2] = {0, 0};

static void onButton(int i) {
    if (otaActive || millis() < lockUntil) return;                 // идёт обновление или партия: кнопки не работают
    for (uint8_t n = N_PUMP_A; n <= N_VALVE; n++)
        if (n != N_LIFT && n != N_LED && speedOf[n] != 0) return;  // что-то ещё включено
    if (valveOpen) return;
    if (localLift && speedOf[N_LIFT] != 0) { stopNode(N_LIFT); return; }   // нажатие во время движения = стоп
    if (i == 1 && optBottom()) { mixAngleP = 0; zeroValid = true; }   // «вверх» с нижней точки: мешалка установлена, это нулевой угол
    localLift = true;
    setNode(N_LIFT, i == 0 ? -100 : 100);
    if (speedOf[N_LIFT] == 0) localLift = false;                   // уже на концевике
}

static void buttonsPoll() {
    const int pins[2] = {PIN_BTN_DOWN, PIN_BTN_UP};
    for (int i = 0; i < 2; i++) {
        bool now = digitalRead(pins[i]) == BTN_ACTIVE_LEVEL;
        if (now && !btnPrev[i] && millis() - btnAt[i] > 80) { btnAt[i] = millis(); onButton(i); }
        btnPrev[i] = now;
    }
}

// ---------- setup / loop ----------
void setup() {
    // Первым делом всё безопасно: клапан закрыт, выходы выключены
    pinMode(PIN_VALVE, OUTPUT);
    digitalWrite(PIN_VALVE, !VALVE_OPEN_LEVEL);
    pinMode(PIN_VIB_EN, OUTPUT); digitalWrite(PIN_VIB_EN, LOW);
    pinMode(PIN_MIX_DIR, OUTPUT); digitalWrite(PIN_MIX_DIR, MIX_DIR_LEVEL);
    pinMode(PIN_LED, OUTPUT); digitalWrite(PIN_LED, HIGH);   // единственный светодиод: горит, пока всё в норме
    pinMode(PIN_OPT1, OPT_PULLUP ? INPUT_PULLUP : INPUT);
    pinMode(PIN_OPT2, OPT_PULLUP ? INPUT_PULLUP : INPUT);
    pinMode(PIN_BTN_DOWN, BTN_ACTIVE_LEVEL ? INPUT_PULLDOWN : INPUT_PULLUP);
    pinMode(PIN_BTN_UP, BTN_ACTIVE_LEVEL ? INPUT_PULLDOWN : INPUT_PULLUP);
    pinMode(PIN_MIX_FG, INPUT_PULLUP);   // внутренняя подтяжка включается после загрузки: IO12 — strapping-вывод
    attachInterrupt(digitalPinToInterrupt(PIN_MIX_FG), fgIsr, RISING);
    pinMode(PIN_HX_SCK, OUTPUT); digitalWrite(PIN_HX_SCK, LOW);
    pinMode(PIN_HX_DT, INPUT);
    ledcSetup8(LEDC_MIX, PIN_MIX_PWM, MIX_PWM_HZ);
    ledcSetup8(LEDC_VIB, PIN_VIB_PWM, VIB_PWM_HZ);

    Serial.begin(115200);
    analogSetPinAttenuation(PIN_PRESSURE, ADC_11db);

    Wire.begin(PIN_SDA, PIN_SCL, 400000);
    if (!pcaInit()) pcaFind();
    stopAll();

    prefs.begin("srm", false);
    hxTare = prefs.getInt("tare", 0);
    hxCounts = prefs.getFloat("cnt", DEFAULT_COUNTS_PER_GRAM);
    vacZeroMv = prefs.getFloat("vzero", 0.0f);
    fgPpr = prefs.getFloat("fgppr", FG_PPR_DEFAULT);
    if (fgPpr < 1.0f) fgPpr = FG_PPR_DEFAULT;
    if (vacZeroMv == 0.0f) vacZeroMv = pressureMv();   // пока не задан ноль: текущее давление считается атмосферным

    cmdQueue = xQueueCreate(16, sizeof(Packet));
    otaQueue = xQueueCreate(40, sizeof(OtaMsg));
    bleStart();
    lastCmdMs = millis();
}

static uint32_t lastState = 0;
static uint32_t lastVac = 0;
static uint32_t bootMs = millis();

void loop() {
    // 1. команды из BLE
    Packet p;
    while (xQueueReceive(cmdQueue, &p, 0) == pdTRUE) handle(p);

    otaProcess();
    buttonsPoll();
    pumpKickPoll();

    // 2. разрыв связи: сразу всё стоп и клапан закрыт (клапан закрывается и при STOP_ALL по протоколу)
    if (disconnectFlag) {
        disconnectFlag = false;
        otaAbort();
        stopAll();
    }

    // 3. сторожевой таймер: нет команд 1500 мс
    bool anyActive = false;
    for (uint8_t n = N_PUMP_A; n <= N_VALVE; n++)
        if (speedOf[n] != 0 && !(n == N_LIFT && localLift)) anyActive = true;   // подъём от кнопки не зависит от связи
    if (anyActive && millis() - lastCmdMs > WATCHDOG_MS) stopAll();
    // каждый узел отдельно: если его команда не повторяется (например, потерялся «стоп»), он выключается сам
    for (uint8_t n = N_PUMP_A; n <= N_VALVE; n++) {
        if (speedOf[n] == 0 || (n == N_LIFT && localLift) || (n == N_MIXER && (turnJob || parkJob))) continue;
        if (millis() - lastSetMs[n] > WATCHDOG_MS) stopNode(n);
    }

    // 4. концевики и страховка подъёма (независимо от приложения)
    if (speedOf[N_LIFT] > 0 && optTop()) stopNode(N_LIFT);
    if (speedOf[N_LIFT] < 0 && optBottom()) stopNode(N_LIFT);
    if (speedOf[N_LIFT] != 0 && millis() - liftStartMs > LIFT_MAX_MS) { stopNode(N_LIFT); liftFault = true; }

    // 5. весы и давление
    hxPoll();
    if (millis() - lastVac > 100) {
        lastVac = millis();
        vacuumKpa = (pressureMv() - vacZeroMv) * PRESSURE_KPA_PER_MV;
    }

    // 5б. обороты мешалки, отвинчивание по числу оборотов, защита от заклинивания
    uint32_t nowMs = millis();
    if (nowMs - rpmLastMs >= 200) {
        uint32_t pulses = fgPulses;
        float rev = (pulses - rpmLastPulses) / fgPpr;
        mixRpm = (uint16_t)lroundf(rev * 60000.0f / (nowMs - rpmLastMs));
        rpmLastPulses = pulses;
        rpmLastMs = nowMs;
        if (speedOf[N_MIXER] == 0) mixRpm = 0;
        if (mixRpm >= 3) mixMoveMs = nowMs;
    }
    if (turnJob) {
        // заклинило или не набрали обороты за отведённое время: это авария, а не «готово»
        uint32_t limitMs = MIX_TURN_TIMEOUT_MS + (uint32_t)(turnTargetPulses / fgPpr * MIX_TURN_PER_REV_MS);
        if (fgPulses - turnStartPulses >= turnTargetPulses) {
            stopNode(N_MIXER);
            turnJob = false;
            turnDone = true;
        } else if (nowMs - turnStartMs > limitMs || (MIX_STALL_DETECT && nowMs - mixMoveMs > MIX_STALL_MS)) {
            stopNode(N_MIXER);
            turnJob = false;
            mixerFault = true;
        }
    } else {
        if (parkJob) {
            float cur = angleInTurn();
            float rem = fgPpr - cur;                              // сколько импульсов до нуля (вращение против часовой)
            if (nowMs - parkStartMs > PARK_TIMEOUT_MS) { stopNode(N_MIXER); parkJob = false; mixerFault = true; }
            else if (parkPhase == 1) {
                // быстрый подход: останавливаемся с запасом на выбег, целимся на PARK_AIM_PULSES импульсов до нуля, добор ползущим ходом
                if (rem <= parkCoastFast + PARK_AIM_PULSES) {
                    stopNode(N_MIXER);
                    parkStopAngle = mixAngleP; parkMeasure = true; parkMeasureFast = true;
                    parkSettleMs = PARK_SETTLE_FAST_MS;
                    parkPhase = 3; parkPhaseMs = nowMs;
                }
            } else if (parkPhase == 4) {
                // плавный подход: стоп за parkCoast импульсов до нуля, остальное доедет по инерции
                if (rem <= parkCoast || parkInTol()) {
                    stopNode(N_MIXER);
                    parkStopAngle = mixAngleP; parkMeasure = true; parkMeasureFast = false;
                    parkSettleMs = PARK_SETTLE_MS;
                    parkPhase = 3; parkPhaseMs = nowMs;
                }
            } else if (parkPhase == 2) {
                if (nowMs - parkPhaseMs >= parkJogMs) {
                    stopNode(N_MIXER);
                    if (fgPulses == parkJogP0 && parkJogMs < PARK_JOG_MAX_MS) parkJogMs += 40;   // порция не сдвинула мешалку: удлиняем
                    parkPhase = 3; parkPhaseMs = nowMs;
                }
            } else if (parkPhase == 3 && nowMs - parkPhaseMs >= parkSettleMs) {
                if (parkMeasure) {   // измерили выбег после остановки: уточняем оценку
                    float d = fabsf((float)(mixAngleP - parkStopAngle));
                    if (parkMeasureFast) parkCoastFast = constrain(0.5f * parkCoastFast + 0.5f * d, 0.0f, PARK_COAST_FAST_MAX_PULSES);
                    else parkCoast = constrain(0.6f * parkCoast + 0.4f * d, 0.0f, PARK_COAST_MAX_PULSES);
                    parkMeasure = false;
                }
                parkSettleMs = PARK_SETTLE_MS;
                if (parkInTol()) { parkJob = false; parkDone = true; parkPhase = 0; }
                else if (cur > fgPpr * 0.5f) {                    // не дошли до нуля
                    if (rem > parkCoast + 3.0f) { setNode(N_MIXER, PARK_JOG_PCT); parkPhase = 4; }   // далеко: добор ползущим ходом
                    else {                                                                            // совсем рядом: короткая порция
                        parkJogP0 = fgPulses;
                        setNode(N_MIXER, PARK_JOG_PCT);
                        parkPhase = 2; parkPhaseMs = nowMs;
                    }
                } else if (++parkLaps > PARK_MAX_LAPS) {          // перелетели ноль: назад нельзя (по часовой — отвинчивание), идём лишний круг
                    parkJob = false; mixerFault = true;
                } else { parkPhase = 1; setNode(N_MIXER, parkSp); }
            }
        }
        if (MIX_STALL_DETECT && speedOf[N_MIXER] != 0 && !mixerFault && nowMs - mixMoveMs > MIX_STALL_MS) {
            stopNode(N_MIXER);
            parkJob = false;
            mixerFault = true;
        }
    }
    if (mixerFault) zeroValid = false;   // после заклинивания угол неизвестен

    // 6. ошибки: плата PCA9685 не отвечает или весы молчат дольше 2 с после старта
    bool scaleDead = millis() - bootMs > 3000 && (millis() - hxLastOk > 2000);
    error = !pcaOk || scaleDead || mixerFault || liftFault;
    {
        bool alarmCmd = alarmArmed && (int32_t)(alarmUntilMs - millis()) > 0;
        if (error || alarmCmd) {
            // авария: светодиод мигает
            digitalWrite(PIN_LED, ((millis() / LED_BLINK_MS) & 1) ? HIGH : LOW);
        } else {
            digitalWrite(PIN_LED, HIGH);   // норма: горит постоянно
        }
    }
    {
        static bool pcaWas = true;
        if (pcaWas && !pcaOk && pcaFails < 255) pcaFails++;
        pcaWas = pcaOk;
    }
    if (!pcaOk) {
        Wire.begin(PIN_SDA, PIN_SCL, 400000);
        if (pcaInit()) pcaOk = true;
        else if (millis() - i2cScanMs > 3000) { i2cScanMs = millis(); i2cScan(); if (pcaFind()) pcaOk = true; }
    }

    // 7. состояние в приложение
    if (millis() - lastState >= STATE_PERIOD_MS) {
        lastState = millis();
        sendState();
    }
    delay(2);
}
