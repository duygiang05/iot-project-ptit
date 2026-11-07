#pragma once

#include <Arduino.h>
#include "PinConfig.h"

/**
 * @brief DTO chứa dữ liệu môi trường theo đúng phần cứng V2
 */
struct EnvironmentData {
    bool water_detected;   // Cờ phán đoán nếu có ngưỡng (mặc định false / chưa hiệu chuẩn)
    int light_level;       // Mức digital LDR DO (0 hoặc 1, 1: tối)
    bool led_on;           // Trạng thái đèn LED ban đêm (true: bật, false: tắt)
    int raw_water_adc;     // Giá trị ADC thực tế của cảm biến nước GPIO35
};

/**
 * @brief Module Môi Trường & Đèn
 * Quản lý cảm biến nước (GPIO35 ADC), cảm biến ánh sáng LDR DO (GPIO34 Digital) và LED ban đêm (GPIO32).
 */
class EnvironmentModule {
public:
    EnvironmentModule();

    void begin();
    void update(unsigned long nowMs);
    EnvironmentData getData() const;

    void setWaterThreshold(int threshold);

private:
    int _pinWater;
    int _pinLdr;
    int _pinLed;

    int _waterThreshold;
    EnvironmentData _currentData;
    unsigned long _lastSampleMs;
    static constexpr unsigned long SAMPLE_INTERVAL_MS = 100;
};
