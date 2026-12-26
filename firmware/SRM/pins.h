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
constexpr uint32_t PUMP_KICK_MS = 180;     // стартовый толчок насоса и шнека на полной мощности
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
constexpr int PIN_MIX_PWM = 23;           // «PWM_M», скорость
constexpr int PIN_MIX_DIR = 25;           // «CW/CCW»
constexpr bool MIX_DIR_LEVEL = LOW;       // уровень CW/CCW для вращения ПРОТИВ часовой (рабочее направление); обратное = по часовой (отвинчивание)
constexpr uint32_t MIX_PWM_HZ = 1000;
constexpr int MIX_MIN_DUTY_PCT = 40;      // мотор трогается с места примерно с 40 % ШИМ: команда 1…100 % растягивается на 40…100 % скважности, 0 = стоп

// ---- Вибромотор: DRV2603 (U9) ----
constexpr int PIN_VIB_EN = 27;
constexpr int PIN_VIB_PWM = 26;
constexpr uint32_t VIB_PWM_HZ = 20000;    // для DRV2603 в режиме PWM допустимо 10..250 кГц; сверьтесь с режимом на плате

// ---- Клапан (KL → Q2 → Q1 → KL_OUT) ----
constexpr int PIN_VALVE = 14;
constexpr bool VALVE_OPEN_LEVEL = HIGH;   // KL=1: Q2 открыт, Q1 (P-канал) открыт, питание на клапан

// ---- Светодиод XP8 ----
constexpr int PIN_LED = 18;               // единственный светодиод (бывший «Led R»): горит в норме, мигает при аварии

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
constexpr uint32_t FG_MIN_US = 500;           // импульсы чаще этого игнорируются (дребезг, помехи; настоящие идут не чаще раза в 2 мс)
constexpr uint32_t FG_RATIO_PCT = 50;         // импульс раньше этой доли предыдущего интервала считается помехой
constexpr uint32_t FG_RATIO_MAX_PREV_US = 40000; // фильтр по ритму включается, только если предыдущий интервал короче этого (мотор уже разогнался)
constexpr uint32_t FG_IDLE_US = 150000;       // пауза дольше этой: мотор останавливался, история интервалов сбрасывается
constexpr bool MIX_STALL_DETECT = true;       // останавливать мешалку и сообщать об ошибке, если FG молчит при включённом моторе
constexpr uint32_t MIX_STALL_MS = 2500;
constexpr uint32_t MIX_TURN_TIMEOUT_MS = 6000; // запас времени на отвинчивание «N оборотов»
constexpr uint32_t MIX_TURN_PER_REV_MS = 3000; // плюс столько на каждый оборот; не уложились — авария мешалки
constexpr float PARK_COAST_PULSES = 8.0f;     // на сколько импульсов мешалка ещё провернётся по инерции после отключения при парковке
constexpr float PARK_FINE_ZONE_PULSES = 15.0f; // быстрый подход заканчивается за столько импульсов до нуля, дальше мешалка ползёт на минимальной скорости
constexpr float PARK_COAST_MAX_PULSES = 30.0f; // предел оценки выбега после остановки с ползущей скорости
constexpr float PARK_COAST_FAST_MAX_PULSES = 80.0f; // то же для остановки с быстрого подхода
constexpr float PARK_AIM_PULSES = 4.0f;        // быстрый подход целится остановиться за столько импульсов до нуля, остальное добирается ползущим ходом
constexpr uint32_t PARK_SETTLE_FAST_MS = 600;  // пауза после остановки с быстрого подхода: выбег больше
constexpr float PARK_TOL_PULSES = 2.0f;        // допуск угла парковки, ± импульсов (1 импульс ≈ 6°)
constexpr int PARK_JOG_PCT = 5;                // скорость порции (минимальная, ≈43 % ШИМ)
constexpr uint32_t PARK_JOG_MS = 80;           // начальная длительность одной порции, мс (растёт, если порция не дала ни одного импульса)
constexpr uint32_t PARK_JOG_MAX_MS = 400;
constexpr uint32_t PARK_SETTLE_MS = 150;       // пауза после порции: угол успокаивается, потом проверка
constexpr uint8_t PARK_MAX_LAPS = 2;           // сколько раз можно обойти лишний оборот после перелёта
constexpr uint32_t PARK_TIMEOUT_MS = 20000;   // парковка не должна длиться дольше (иначе авария мешалки)
