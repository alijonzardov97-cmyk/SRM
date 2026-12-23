#pragma once
// Выводы и настройки платы SRM (по схеме Sheet1.SchDoc: ESP32-WROOM-32U).
// Всё, что нельзя определить по схеме (полярности, коэффициенты), вынесено сюда: правьте под своё железо.
#include <Arduino.h>

// ---- I2C к PCA9685 (U8) ----
constexpr int PIN_SDA = 21;
constexpr int PIN_SCL = 22;
constexpr uint8_t PCA_ADDR = 0x40;        // A0..A5 по схеме на одной цепи: проверьте адрес
constexpr uint16_t PCA_FREQ_HZ = 1000;    // частота ШИМ насосов и моторов (DRV8837)

// Каналы PCA9685 → входы DRV8837: {IN1, IN2}. IN1=ШИМ даёт вращение «вперёд», IN2=ШИМ даёт «назад».
struct MotorCh { uint8_t in1, in2; };
constexpr MotorCh CH_PUMP_A = {4, 5};     // U2 → N1
constexpr MotorCh CH_PUMP_B = {2, 3};     // U3 → N2
constexpr MotorCh CH_PUMP_C = {0, 1};     // U4 → N3
constexpr MotorCh CH_AUGER  = {8, 9};     // U5 → N4 (шнек)
constexpr MotorCh CH_LIFT   = {6, 7};     // U6 → N5 (подъём мешалки)

// Если насос или шнек крутится в обратную сторону, поменяйте знак тут.
constexpr int DIR_PUMP_A = 1, DIR_PUMP_B = 1, DIR_PUMP_C = 1, DIR_AUGER = 1;
// Направление подъёма: LIFT_UP_SIGN=+1 значит «+100 = вперёд (IN1)», -1 наоборот. Подберите так, чтобы +100 шло вверх к OPT1.
constexpr int DIR_LIFT = 1;

// ---- Концевики TCST2103 ----
constexpr int PIN_OPT1 = 33;              // верх
constexpr int PIN_OPT2 = 32;              // низ
constexpr bool OPT_TRIGGERED_LEVEL = HIGH; // уровень, когда луч перекрыт (концевик сработал)
constexpr bool OPT_PULLUP = true;

// ---- Мешалка JGB37 ----
constexpr int PIN_MIX_PWM = 25;           // ТЕСТ: на плате к IO25 идёт белый провод (CW/CCW); меняем роли, чтобы проверить версию «синий и белый поменяны местами»
constexpr int PIN_MIX_DIR = 23;           // ТЕСТ: на плате к IO23 идёт синий провод (PWM_M)
constexpr bool MIX_DIR_OPEN_DRAIN = true;  // направление как открытый сток: LOW = провод на землю, HIGH = провод отпущен (в документации мотора: «свободен или на землю»)
constexpr bool MIX_DIR_LEVEL = LOW;       // уровень CW/CCW для вращения ПРОТИВ часовой (рабочее направление); обратное = по часовой (отвинчивание)
constexpr uint32_t MIX_PWM_HZ = 1000;
constexpr bool MIX_PWM_OPEN_DRAIN = false;  // IO23 как открытый сток (для схемы без транзистора): «0» прижимает линию, «1» отпускает вывод и линию поднимает подтяжка мотора
constexpr bool MIX_PWM_INVERT = false;     // true: стоп = высокий уровень (схема с диодом); false: стоп = низкий (схема с NPN-транзистором и подтяжкой 5 В)

// ---- Вибромотор: DRV2603 (U9) ----
constexpr int PIN_VIB_EN = 27;
constexpr int PIN_VIB_PWM = 26;
constexpr uint32_t VIB_PWM_HZ = 20000;    // для DRV2603 в режиме PWM допустимо 10..250 кГц; сверьтесь с режимом на плате

// ---- Клапан (KL → Q2 → Q1 → KL_OUT) ----
constexpr int PIN_VALVE = 14;
constexpr bool VALVE_OPEN_LEVEL = HIGH;   // KL=1: Q2 открыт, Q1 (P-канал) открыт, питание на клапан

// ---- Светодиод XP8 ----
constexpr int PIN_LED_BLUE = 19;          // «Led B»: узел 8 (0..100 %)
constexpr int PIN_LED_RED = 18;           // «Led R»: горит при ошибке

// ---- Весы HX711 ----
constexpr int PIN_HX_DT = 16;
constexpr int PIN_HX_SCK = 4;
constexpr float DEFAULT_COUNTS_PER_GRAM = 420.0f; // до калибровки CAL_SCALE; зависит от тензодатчика

// ---- Датчик давления XGZP6847A (OUT_U7 → IO34) ----
constexpr int PIN_PRESSURE = 34;
// Давление относительно «нуля» (ZERO_VACUUM): кПа на милливольт. Положительное: выше напряжение = выше давление.
// 0,0379 = 100 кПа на 0,8·3,3 В (модель «ratiometric 10…90 % Vcc», диапазон 100 кПа); поправьте по даташиту вашего датчика.
constexpr float PRESSURE_KPA_PER_MV = 0.0379f;

// ---- Сенсорные кнопки на приборе (XP9) ----
constexpr int PIN_BTN_DOWN = 17;          // «SW2»: мешалка вниз до OPT2 (установить мешалку)
constexpr int PIN_BTN_UP = 13;            // «SW3»: мешалка вверх до OPT1
constexpr bool BTN_ACTIVE_LEVEL = HIGH;   // уровень при касании (у большинства сенсорных модулей HIGH)

// ---- Обороты мешалки: выход FG мотора JGB37 (XP2, pin 2) → IO12 ----
// IO12 у ESP32 — strapping-вывод (MTDI): высокий уровень в момент включения выбирает 1,8 В для флэш, и WROOM-32U не загружается.
// Поэтому на линии FG НЕ ДОЛЖНО быть внешней подтяжки к 3,3 В: FG — открытый коллектор, при старте IO12 свободен,
// а внутреннюю подтяжку вверх прошивка включает уже после загрузки (INPUT_PULLUP в setup).
// Проверьте мультиметром: при поданном питании мотора и отсоединённом IO12 на жёлтом проводе не должно быть напряжения
// (если там 3–5 В, у мотора есть своя подтяжка, и тогда FG надо переносить на другой пин, например IO35 с внешним резистором).
constexpr int PIN_MIX_FG = 12;
constexpr float FG_PPR_DEFAULT = 60.0f;       // импульсов FG на оборот ВЫХОДНОГО вала (6 на оборот мотора × редуктор 10:1). Уточняется калибровкой в приложении и хранится в памяти платы
constexpr uint32_t FG_MIN_US = 150;           // импульсы короче/чаще игнорируются (дребезг)
constexpr bool MIX_STALL_DETECT = false;      // ВРЕМЕННО выключено на время отладки FG: true = останавливать мешалку и сообщать об ошибке, если FG молчит при включённом моторе
constexpr uint32_t MIX_STALL_MS = 2500;
constexpr uint32_t MIX_TURN_TIMEOUT_MS = 6000; // максимум на отвинчивание «N оборотов»
constexpr float PARK_COAST_PULSES = 1.0f;     // на сколько импульсов мешалка ещё провернётся по инерции после отключения при парковке
constexpr uint32_t PARK_TIMEOUT_MS = 20000;   // парковка не должна длиться дольше (иначе авария мешалки)
