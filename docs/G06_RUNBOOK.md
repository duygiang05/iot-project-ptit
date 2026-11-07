# SMART CANE V3 — RUNBOOK VẬN HÀNH & KIỂM THỬ THIẾT BỊ THẬT

Tài liệu hướng dẫn triển khai, nạp firmware ESP32, chạy Docker Mosquitto / PostgreSQL, chạy Backend Spring Boot và Web Dashboard.

---

## 1. Yêu cầu môi trường & Thiết bị phần cứng
- **ESP32 DevKitC V4** (30 chân) kết nối cáp USB Data tới máy tính.
- **Cảm biến và cơ cấu chấp hành (đã cắm theo sơ đồ V2)**:
  - HC-SR04 trước: TRIG GPIO25, ECHO GPIO26 (qua cầu chia áp 5V -> 3.3V).
  - HC-SR04 dưới: TRIG GPIO18, ECHO GPIO19 (qua cầu chia áp 5V -> 3.3V).
  - MPU6050 (I2C): SDA GPIO21, SCL GPIO22.
  - Nút SOS: GPIO13 (`INPUT_PULLUP`, nhấn nối GND).
  - Còi Buzzer Active: GPIO14 (kích hoạt qua transistor S8050, `digitalWrite` HIGH bật / LOW tắt).
  - LDR DO (Digital Output): GPIO34.
  - LED đêm: GPIO32 (qua điện trở 220Ω).
  - Cảm biến nước (Analog): GPIO35 (ADC).
- **Mạng Wi-Fi**: Mạng Wi-Fi 2.4 GHz gia đình hoặc điểm phát sóng di động (Hotspot). **Máy tính chạy Docker và ESP32 phải cùng dải mạng LAN**.

---

## 2. Chuẩn bị cấu hình mạng và thông tin bí mật (Secrets)

### 2.1. Cấu hình .env cho Hạ tầng Docker
Tại thư mục gốc `D:\IOT-PROJECT`:
```powershell
if (!(Test-Path .env)) { Copy-Item .env.example .env }
# Đặt POSTGRES_PASSWORD trong .env nếu chưa có
```

### 2.2. Khởi chạy Mosquitto Broker và PostgreSQL
```powershell
docker compose --env-file .env -f infra/compose.yaml up -d
docker compose --env-file .env -f infra/compose.yaml ps
```
> **Lưu ý an toàn:** `infra/mosquitto.conf` mở cổng 1883 trên mạng LAN tin cậy cho ESP32 kết nối. Không mở port-forward trên router ra Internet.

### 2.3. Lấy địa chỉ IPv4 LAN của máy tính
Mở PowerShell và gõ:
```powershell
ipconfig
```
Tìm dòng IPv4 Address của card Wi-Fi (ví dụ: `192.168.1.15`). **Không dùng `127.0.0.1` hay IP của Docker/WSL**.

### 2.4. Cấu hình `firmware/include/WifiSecrets.h`
Nếu chưa có file `WifiSecrets.h`, copy từ `WifiSecrets.example.h`:
```powershell
Copy-Item firmware/include/WifiSecrets.example.h firmware/include/WifiSecrets.h
```
Chỉnh sửa file `firmware/include/WifiSecrets.h`:
```cpp
#pragma once

#define WIFI_SSID "TEN_WIFI_2_4GHZ"
#define WIFI_PASSWORD "MAT_KHAU_WIFI"
#define MQTT_HOST "192.168.1.15"  // Địa chỉ IPv4 card Wi-Fi máy tính của bạn
#define MQTT_PORT 1883
```
> File này đã được thêm vào `.gitignore` và không bao giờ được commit lên git.

---

## 3. Biên dịch và nạp Firmware lên ESP32

Entrypoint duy nhất được tích hợp chính thức là thư mục `firmware/` (PlatformIO).

### 3.1. Biên dịch kiểm tra
```powershell
uv run --with platformio pio run -d firmware
```
(Hoặc dùng nút **PlatformIO: Build** trong VS Code nếu đã cài extension PlatformIO IDE).

### 3.2. Nạp code vào ESP32 qua cổng COM
Cắm cáp ESP32 vào máy tính, kiểm tra cổng COM trong Device Manager (ví dụ `COM3`):
```powershell
uv run --with platformio pio run -d firmware --target upload
```
(Hoặc nút **PlatformIO: Upload** trên thanh trạng thái VS Code).

### 3.3. Xem Serial Monitor
```powershell
uv run --with platformio pio device monitor -d firmware --baud 115200
```
(Hoặc nút **PlatformIO: Serial Monitor**).

Log khởi động mong muốn trên ESP32:
```text
==========================================
   SMART CANE V3 (V2 Core + Live MQTT)   
   MPU6050: ONLINE
==========================================
[WIFI] Connecting to ...
[WIFI] Connected! IP: 192.168.1.xxx
[MQTT] Connecting to 192.168.1.15:1883...
[MQTT] Connected successfully!
[STATUS] Front: 42.5 cm (D:YES) | Down: 12.0 cm (D:NO) ...
[TELEMETRY] OK {"device_id":"cane-01","distance_cm":42.5,...}
```

---

## 4. Chạy Backend Spring Boot
Từ thư mục `backend/`:
```powershell
mvn test
mvn spring-boot:run
```
Backend sẽ lắng nghe tại cổng `8081` và kết nối với PostgreSQL `5433`, Mosquitto `1883`.

Kiểm tra API:
```powershell
Invoke-RestMethod http://localhost:8081/api/devices/cane-01/status
Invoke-RestMethod http://localhost:8081/api/devices/cane-01/telemetry/latest
Invoke-RestMethod 'http://localhost:8081/api/devices/cane-01/incidents?limit=20'
```

---

## 5. Chạy Web Dashboard
Mở terminal tại thư mục gốc repository:
```powershell
python -m http.server 5500 -d frontend
```
Truy cập trình duyệt tại: `http://localhost:5500`

- Trên giao diện, click vào nút **Mô Phỏng (Mock)** ở góc trên để mở hộp thoại kết nối.
- Nhập URL: `http://localhost:8081` rồi nhấn **Kết Nối Backend LIVE**.
- Nút trạng thái sẽ đổi sang **Trực Tuyến (LIVE)** màu xanh lá. Dữ liệu khoảng cách, đèn, còi và các sự kiện SOS / gậy đổ sẽ cập nhật theo thời gian thực từ cảm biến thật ESP32.

---

## 6. Kịch bản kiểm thử vật lý (E2E Test Checklist)
1. **Khoảng cách trước**: Đưa tay hoặc sách lại gần đầu HC-SR04 trước (< 50 cm):
   - Còi kêu ngắt quãng 1 giây kêu / 1 giây nghỉ.
   - Web hiển thị badge đỏ "NGUY HIỂM (<50cm)", khoảng cách cập nhật đúng số đo thật.
   - Rút tay ra xa (> 50 cm): còi ngừng kêu, web chuyển về "AN TOÀN".
2. **Khoảng cách dưới**: Nâng gậy lên cao khỏi mặt bàn (> 25 cm):
   - Còi kêu 1s ON / 1s OFF.
   - Hạ gậy xuống sát mặt bàn (< 25 cm): còi ngừng kêu.
3. **Quang trở LDR DO**: Che tay vào LDR:
   - Đèn LED trên GPIO32 tự động sáng.
   - Telemetry gửi `light_level: 1`, `led_on: true`.
   - Bỏ che tay: LED tắt, telemetry gửi `light_level: 0`, `led_on: false`.
4. **Báo ngã (Tilt)**: Nghiêng gậy quá 65° trong liên tục 2 giây:
   - Còi kêu liên tục.
   - Event `CANE_FALL_ALERT` được gửi lên MQTT, lưu DB và hiển thị banner cảnh báo trên Web.
   - Nhấn ngắn nút SOS: còi tắt, event `CANCEL` được gửi. Đặt gậy đứng thẳng (< 45°) để reset chốt ngã.
5. **Nút SOS cứu hộ**: Nhấn và giữ nút SOS trong 5 giây:
   - Còi kêu liên tục.
   - Event `SOS` được gửi lên MQTT, lưu DB, web hiển thị banner SOS khẩn cấp.
   - Nhấn ngắn nút SOS lần sau: còi tắt, event `CANCEL` được gửi.
6. **Mất kết nối Wi-Fi / Broker**:
   - Tắt Wi-Fi hoặc tắt broker: còi và nút SOS trên ESP32 vẫn phản hồi tức thì tại chỗ không bị treo.
   - Bật lại Wi-Fi: ESP32 tự động kết nối lại MQTT và tiếp tục gửi dữ liệu.
