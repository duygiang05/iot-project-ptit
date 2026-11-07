#include "EnvironmentModule.h"

EnvironmentModule::EnvironmentModule()
    : _pinWater(Pin::WATER_ADC),
      _pinLdr(Pin::LDR_DO),
      _pinLed(Pin::LED),
      _waterThreshold(1500),
      _lastSampleMs(0) {
    _currentData.water_detected = false;
    _currentData.light_level = 0;
    _currentData.led_on = false;
    _currentData.raw_water_adc = 0;
}

void EnvironmentModule::begin() {
    pinMode(_pinWater, INPUT);
    pinMode(_pinLdr, INPUT);
    pinMode(_pinLed, OUTPUT);
    digitalWrite(_pinLed, LOW);
    _currentData.led_on = false;
}

void EnvironmentModule::setWaterThreshold(int threshold) {
    _waterThreshold = threshold;
}

void EnvironmentModule::update(unsigned long nowMs) {
    if (nowMs - _lastSampleMs < SAMPLE_INTERVAL_MS) {
        return;
    }
    _lastSampleMs = nowMs;

    // Đọc ADC từ cảm biến nước
    int w = analogRead(_pinWater);
    // Đọc mức digital từ LDR DO (V2: HIGH = trời tối)
    int ldrState = digitalRead(_pinLdr);
    bool dark = (ldrState == HIGH);

    _currentData.raw_water_adc = w;
    _currentData.light_level = dark ? 1 : 0;
    _currentData.led_on = dark;
    _currentData.water_detected = (w >= _waterThreshold);

    digitalWrite(_pinLed, dark ? HIGH : LOW);
}

EnvironmentData EnvironmentModule::getData() const {
    return _currentData;
}
