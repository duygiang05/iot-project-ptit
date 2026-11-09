# Smart Cane IoT V4 — Tính năng và luồng hoạt động

Tài liệu này mô tả hành vi thực tế của phiên bản V4 trong repository, dùng để trình bày dự án, đấu nối phần cứng và kiểm thử hệ thống.

> Device ID mặc định: `cane-01`  
> Vi điều khiển: ESP32 DevKit + CH340  
> Firmware: PlatformIO/Arduino  
> Backend: Spring Boot + PostgreSQL  
> Truyền dữ liệu: Wi-Fi 2.4 GHz + MQTT  
> Realtime web: REST + Server-Sent Events (SSE)  
> Cảnh báo từ xa: Telegram Bot API

---

## 1. Mục tiêu và kiến trúc

Smart Cane hỗ trợ người khiếm thị bằng hai nhóm chức năng:

- **Phản hồi tại chỗ:** cảm biến, góc nghiêng, nút SOS, còi, motor rung và LED chạy trực tiếp trên ESP32.
- **Giám sát từ xa:** ESP32 gửi telemetry/event qua MQTT; backend lưu database, đẩy lên web và gửi Telegram.

```text
Cảm biến/nút → ESP32 → Wi-Fi → Mosquitto MQTT
                              ↓
                       Spring Boot Backend
                         ↙       ↓       ↘
                 PostgreSQL   Web SSE   Telegram
```

Nguyên tắc quan trọng:

- Còi, motor, SOS và phát hiện gậy đổ không chờ web phản hồi.
- Mất Wi-Fi/backend vẫn có cảnh báo local.
- Mất GPS không làm hệ thống dừng; tọa độ được gửi là `null`.
- Chỉ dùng tọa độ GPS thật khi có FIX hợp lệ.

---

## 2. Sơ đồ chân hiện tại

| Chức năng | GPIO | Hoạt động |
|---|---:|---|
| HC-SR04 phía trước TRIG/ECHO | 25 / 26 | Đo vật cản phía trước |
| HC-SR04 hướng xuống TRIG/ECHO | 18 / 19 | Đo khoảng cách đến mặt đất |
| Driver motor rung | 27 | Qua transistor/MOSFET |
| GPS NEO-6M TX → ESP32 RX2 | 16 | UART2 RX, 9600 baud |
| GPS NEO-6M RX ← ESP32 TX2 | 17 | UART2 TX, thường không bắt buộc |
| MPU6050 SDA/SCL | 21 / 22 | I2C, địa chỉ 0x68 hoặc 0x69 |
| Nút SOS | 13 | `INPUT_PULLUP`, nhấn xuống GND |
| Driver còi | 14 | Qua transistor/driver |
| Cảm biến nước analog | 35 | ADC1, chỉ input |
| LDR DO | 34 | Digital input |
| LED ban đêm | 32 | Điều khiển LED |

### Nguồn

Với pin 18650, sơ đồ khuyến nghị:

```text
18650 → TP4056 có bảo vệ → boost ổn định 5V → VIN/5V ESP32
```

Không đưa 5V vào chân 3V3. Motor/còi không nối trực tiếp GPIO. Echo HC-SR04 5V phải qua chia áp/chuyển mức. Nguồn yếu có thể làm ESP32 reset, mất Wi-Fi/MQTT và khiến web/Telegram không nhận dữ liệu.

---

## 3. Firmware ESP32

File chạy chính: `firmware/src/main.cpp`.

### 3.1. Trình tự khởi động

1. Mở Serial 115200 baud.
2. Tạo `bootNonce` ngẫu nhiên cho event ID.
3. Khởi tạo GPIO cảm biến, nút, còi, motor và LED.
4. Khởi tạo I2C, tìm MPU6050 ở `0x68`, nếu không thấy thử `0x69`.
5. Khởi tạo UART2 GPS ở 9600 baud, RX=16, TX=17.
6. Khởi tạo state machine SOS/gậy đổ.
7. Cấu hình Wi-Fi và MQTT Last Will.
8. Kết nối Wi-Fi rồi MQTT.
9. Gửi trạng thái MQTT `online` khi kết nối thành công.

MPU không có thì firmware vẫn chạy nhưng góc nghiêng không hợp lệ. GPS chưa FIX thì firmware vẫn gửi telemetry bình thường với GPS null.

### 3.2. Vòng lặp chính

Trong mỗi vòng lặp, firmware:

1. Đọc các byte GPS không chặn chương trình.
2. Đọc MPU6050 và tính góc.
3. Cập nhật state machine nút SOS/gậy đổ.
4. Định kỳ đọc HC-SR04 và cảm biến nước.
5. Điều khiển còi, motor và LED local.
6. Duy trì Wi-Fi/MQTT và xử lý lệnh `CANCEL_SOS`.
7. Gửi telemetry mỗi 1 giây khi MQTT online.
8. Gửi event đang chờ với QoS 1.
9. In log chẩn đoán mỗi 1 giây.

Các quyết định an toàn chạy local, không phụ thuộc dashboard.

---

## 4. MPU6050 và góc nghiêng

Firmware dùng gia tốc trục Z và độ lớn vector gia tốc để tính góc bảng mạch. Sau đó đổi hệ quy chiếu theo tư thế gậy:

- Gậy đứng thẳng: khoảng **0°**.
- Gậy nằm ngang: khoảng **90°**.
- Gậy càng đổ: góc càng tiến gần 90°.

Ngưỡng hiện tại:

- `FALL_ANGLE = 70°`.
- Góc từ 70° trở lên liên tục 10 giây: cảnh báo gậy đổ.
- Góc dưới `45°`: xem là đã dựng lại và arm lại hệ thống.

Telemetry liên quan:

- `tilt_angle`: góc hiện tại.
- `fall_warning`: đang đếm ngược cảnh báo gậy đổ.
- `fall_warning_remaining_ms`: thời gian còn lại.
- `sos_active`: đang ở trạng thái SOS.

---

## 5. Nút SOS và state machine

GPIO13 dùng `INPUT_PULLUP`:

- HIGH: thả nút.
- LOW: đang nhấn.
- Debounce: 40 ms.

### Nhấn giữ SOS

```text
Nhấn giữ ≥ 3 giây
        ↓
Phát event SOS
        ↓
Còi liên tục + motor liên tục + web cảnh báo + Telegram
```

### Hủy SOS

- Khi đang cảnh báo, nhấn một lần rồi thả để hủy.
- Firmware phát event `CANCEL`.
- Còi/motor khẩn cấp tắt.
- Nếu gậy vẫn nghiêng, bộ đếm cảnh báo 10 giây được arm lại.
- Nếu không dựng gậy, sau 10 giây lại chuyển SOS.

Backend cũng có thể gửi `CANCEL_SOS` qua MQTT khi người dùng bấm nút xác nhận trên web.

---

## 6. Cảnh báo gậy đổ

```text
Góc ≥70°
   ↓
Đếm 10 giây
   ├─ Dựng lại dưới 45° → hủy đếm
   └─ Hết 10 giây → CANE_FALL_ALERT + SOS
```

Trong 10 giây cảnh báo:

- Web hiển thị banner màu vàng.
- Web hiển thị số giây còn lại.
- Còi nhấp nháy 100 ms bật / 100 ms tắt.
- Motor rung liên tục.

Sau 10 giây:

- Gửi `CANE_FALL_ALERT`.
- Gửi tiếp `SOS`.
- Còi chuyển sang kêu liên tục.
- Backend gửi Telegram cho cả hai loại event.

---

## 7. HC-SR04 và vật cản

Firmware đọc cảm biến khoảng 200 ms/lần. Khoảng đo hợp lệ là 2–400 cm; timeout được xem là không có giá trị và gửi `null`.

### Cảm biến phía trước

- Nguy hiểm khi `distance_cm > 0` và `< 50 cm`.
- Còi: 0,1 giây bật / 0,1 giây tắt.

### Cảm biến hướng xuống

- Cảnh báo khi `distance_down_cm > 25 cm`.
- Dùng để phát hiện mặt đất/khoảng trống bất thường.

### Motor khi có vật cản

- Bật 1 giây.
- Tắt 3 giây.
- Nếu SOS hoặc gậy đổ thì motor chuyển sang rung liên tục, ưu tiên cao hơn vật cản.

---

## 8. Cảm biến nước, LDR và LED

### Cảm biến nước

- Module 3 chân: `S` → GPIO35, `+` → nguồn, `-` → GND.
- Đọc ADC 8 lần rồi lấy trung bình.
- Ngưỡng firmware chính hiện tại: `1800`.
- `water_detected=true` khi ADC trung bình từ 1800 trở lên.
- Gửi cả `water_adc` để theo dõi và hiệu chuẩn.

Ngưỡng cần kiểm tra thực tế bằng hai mẫu: cảm biến khô và cảm biến ướt. `EnvironmentModule` vẫn tồn tại, nhưng firmware chạy chính hiện đọc môi trường trực tiếp trong `main.cpp`.

### LDR và LED

- LDR dùng GPIO34 dạng digital.
- HIGH được quy ước là tối.
- Tối → LED GPIO32 bật.
- Sáng → LED tắt.
- Telemetry: `light_level` là 1 khi tối, 0 khi sáng; `led_on` là trạng thái LED thật.

LDR hiện không phải cảm biến lux liên tục.

---

## 9. GPS NEO-6M

### Cấu hình

- `HardwareSerial(2)`.
- RX=16, TX=17.
- Baud=9600.
- Parser TinyGPSPlus.

### Điều kiện GPS hợp lệ

Firmware chỉ gửi tọa độ khi:

```text
gps.location.isValid() == true
và tuổi FIX ≤ 10 giây
```

Nếu chưa FIX hoặc FIX quá cũ:

```json
{
  "latitude": null,
  "longitude": null,
  "gps_valid": false
}
```

`chars` tăng nhưng `fix_sentences=0`, `satellites=0` nghĩa là GPS đang phát NMEA nhưng chưa bắt vệ tinh; không phải lỗi frontend. Cần anten hướng lên, ngoài trời, không gian thoáng và chờ cold start.

Khi có FIX:

1. Firmware gửi latitude/longitude.
2. Backend kiểm tra miền tọa độ.
3. Web hiện `GPS: FIX` và marker thật.
4. Geofence được tính lại.
5. Event SOS/gậy đổ mới chứa vị trí.
6. Telegram thêm link Google Maps.

Trong LIVE, web không dùng tọa độ PTIT mặc định khi GPS chưa hợp lệ.

---

## 10. Wi-Fi và MQTT

### Wi-Fi

- Kết nối mạng Wi-Fi 2.4 GHz cấu hình trong `firmware/include/WifiSecrets.h`.
- Nếu mất Wi-Fi, thử kết nối lại mỗi 5 giây.
- Cảnh báo local vẫn chạy khi Wi-Fi mất.

### MQTT topics

| Topic | Hướng | Nội dung |
|---|---|---|
| `smartcane/cane-01/telemetry` | ESP32 → broker | Telemetry, QoS 0 |
| `smartcane/cane-01/events` | ESP32 → broker | SOS/gậy đổ/CANCEL, QoS 1 |
| `smartcane/cane-01/status` | ESP32 → broker | `online` và LWT `offline` |
| `smartcane/cane-01/commands` | Backend → ESP32 | `CANCEL_SOS` |

Telemetry gửi khoảng 1 giây/lần khi MQTT online. Event giữ trong queue RAM cho đến khi publish thành công và nhận PUBACK.

Event ID hiện gồm MAC, mã phiên boot ngẫu nhiên và counter. Điều này tránh lỗi event bị backend coi là trùng sau khi ESP32 reset/nạp lại.

Queue không lưu bền qua mất điện; event phát sinh khi MQTT offline có thể không đến backend.

---

## 11. Hạ tầng Docker

`infra/compose.yaml` chạy:

- Mosquitto MQTT ở cổng 1883.
- PostgreSQL ở cổng local 5433.
- Volume PostgreSQL để giữ dữ liệu.

Mosquitto hiện cho phép anonymous connection, chỉ phù hợp local/demo, không nên mở trực tiếp ra Internet.

---

## 12. Backend Spring Boot

Backend mặc định chạy cổng 8081 và subscribe:

- `smartcane/+/telemetry`.
- `smartcane/+/events`.

Mỗi bản tin được:

1. Parse JSON.
2. Kiểm tra topic/device ID khớp nhau.
3. Kiểm tra kiểu dữ liệu và miền giá trị.
4. Kiểm tra GPS: `gps_valid=true` bắt buộc có tọa độ.
5. Lưu telemetry hoặc incident vào PostgreSQL.
6. Phát event sau khi transaction commit.

### Bảng `telemetry`

Lưu khoảng cách, góc, GPS, nước, ADC, LDR, LED, motor, cảnh báo gậy đổ, SOS và điện áp pin nếu có.

### Bảng `incident`

Lưu `event_id` duy nhất, device ID, loại event, thời gian nhận và GPS tại thời điểm cảnh báo. Event trùng ID bị bỏ qua để chống MQTT phát lại.

### Telegram

Chỉ gửi cho `SOS` và `CANE_FALL_ALERT`; không gửi cho `CANCEL`.

```text
Incident commit
      ↓
AFTER_COMMIT listener
      ↓
Telegram executor bất đồng bộ
      ↓
Telegram API, tối đa 3 lần retry
```

Trên Windows có PowerShell fallback nếu kết nối HTTP của JDK bị chính sách mạng chặn. Tin nhắn gồm loại cảnh báo, thiết bị, thời gian, hướng dẫn, mã event và link Google Maps nếu GPS hợp lệ.

---

## 13. API Backend

```text
GET  /api/devices/cane-01/status
GET  /api/devices/cane-01/telemetry/latest
GET  /api/devices/cane-01/telemetry?from=...&to=...&limit=100
GET  /api/devices/cane-01/incidents?limit=20
GET  /api/devices/cane-01/stream
POST /api/devices/cane-01/commands/cancel-sos
```

`status.online=true` khi telemetry mới nhất được nhận trong vòng 15 giây. Đây là trạng thái theo độ tươi telemetry, không phải trực tiếp là MQTT LWT.

SSE gửi các loại event:

- `connected`.
- `status`.
- `telemetry`.
- `incident`.
- `heartbeat`.

---

## 14. Web Dashboard

### LIVE

1. Kết nối backend mặc định `http://localhost:8081`.
2. Lấy status, telemetry và incidents qua REST.
3. Mở SSE để nhận cập nhật realtime.
4. Nếu SSE lỗi, dùng REST polling khoảng 8 giây.
5. Tự động reconnect với delay tăng dần tối đa 15 giây.

### MOCK

Frontend có dữ liệu mô phỏng, tọa độ PTIT mặc định và các kịch bản demo. Tọa độ mô phỏng không được dùng trong LIVE.

### Các khu vực giao diện

- Header thiết bị, backend, đồng hồ và âm báo.
- Banner SOS/gậy đổ.
- Card vật cản trước và hướng xuống.
- Card cảm biến nước.
- Card LDR/LED.
- Card góc nghiêng, gậy đổ và SOS.
- Card nguồn/pin.
- Bản đồ Leaflet và geofence.
- Trạng thái motor.
- Nhật ký event.
- Hộp JSON telemetry.
- Bộ mô phỏng kịch bản.

GPS trên web:

- Có FIX + đủ tọa độ → hiện `GPS: FIX`, marker và geofence thật.
- Chưa FIX → hiện `GPS: CHƯA CÓ FIX`, ẩn marker/geofence thật trong LIVE.

---

## 15. Các luồng hoạt động tiêu biểu

### 15.1. Nhấn giữ SOS

```text
Giữ nút 3 giây
  → ESP32 xác nhận
  → còi/motor local
  → queue event SOS
  → MQTT QoS 1/PUBACK
  → backend validate + lưu DB
  → SSE cập nhật web
  → Telegram gửi cảnh báo
```

### 15.2. Gậy đổ

```text
Góc ≥70°
  → đếm 10 giây
  → dựng lại <45°: reset
  → không dựng: CANE_FALL_ALERT + SOS
  → web vàng rồi đỏ, Telegram cảnh báo
```

### 15.3. Vật cản

```text
Trước <50 cm hoặc xuống >25 cm
  → còi 0,1 s ON/OFF
  → motor 1 s ON/3 s OFF
  → telemetry cập nhật web
```

### 15.4. GPS chưa FIX

```text
GPS có thể vẫn phát NMEA
  → chưa có satellite FIX
  → gps_valid=false
  → tọa độ null
  → web báo CHƯA CÓ FIX
  → Telegram ghi chưa có tín hiệu GPS
```

---

## 16. Nguồn pin và tính độc lập

Khi mất Wi-Fi/backend, các chức năng sau vẫn chạy local:

- Đo cảm biến.
- Tính góc.
- Nút SOS.
- Còi.
- Motor.
- LED.

Các chức năng cần mạng sẽ dừng cập nhật:

- Web không nhận telemetry mới.
- Backend không lưu event mới.
- Telegram không nhận cảnh báo.

Hiện firmware gửi `battery_voltage=null` vì chưa có mạch chia áp đo pin. Giá trị pin trên giao diện không phải phép đo phần cứng thật. Muốn đo thật cần thêm mạch chia áp vào GPIO ADC còn trống và hiệu chuẩn.

---

## 17. Kiểm tra nhanh khi lỗi

### Web không cập nhật

1. Kiểm tra backend cổng 8081.
2. Kiểm tra Mosquitto/PostgreSQL Docker.
3. Mở `/api/devices/cane-01/status`.
4. Kiểm tra web đang LIVE hay MOCK.
5. Kiểm tra SSE và fallback polling.

### Có SOS nhưng không Telegram

1. Kiểm tra database có incident SOS mới không.
2. Không có incident → lỗi ở ESP32/Wi-Fi/MQTT.
3. Có incident → kiểm tra Telegram service/log/retry.
4. Kiểm tra `.env` có cấu hình nhưng không commit token.
5. Kiểm tra event ID không bị trùng.

### GPS không hiển thị

1. Kiểm tra TX GPS → GPIO16, RX GPS → GPIO17.
2. Kiểm tra baud 9600.
3. Đưa anten ra ngoài trời, hướng lên.
4. Chờ 5–15 phút cho cold start.
5. Đọc Serial: `chars`, `fix_sentences`, `satellites`, `GPS:FIX/NOFIX`.

### USB chạy nhưng pin không ổn định

1. Đo điện áp sau boost khi motor chạy.
2. Kiểm tra GND chung.
3. Không đưa pin 3.7V trực tiếp vào rail 5V/VIN nếu board cần 5V ổn định.
4. Kiểm tra TP4056 có bảo vệ pin.
5. Kiểm tra nguồn đủ dòng, tránh sụt áp/reset.

---

## 18. Giới hạn hiện tại và nguồn sự thật

- GPS chưa FIX thì không có tọa độ; đây là hành vi đúng, không tạo dữ liệu giả.
- Điện áp pin chưa đo thật.
- Cảm biến nước cần hiệu chuẩn theo module thực tế.
- LDR chỉ là digital 0/1, không phải lux.
- Event queue chỉ ở RAM; mất điện có thể mất event chưa gửi.
- Mosquitto anonymous chỉ phù hợp local/demo.
- Backend xác định online theo telemetry mới trong 15 giây.
- `EnvironmentModule` tồn tại nhưng đường chạy chính hiện đọc môi trường trực tiếp trong `main.cpp`.
- Một số tài liệu cũ ghi ngưỡng khác. Nguồn hành vi hiện tại là `firmware/src/main.cpp` và `firmware/src/SafetyModule.cpp`.

---

## 19. File mã nguồn chính

| Thành phần | File |
|---|---|
| Firmware chính | `firmware/src/main.cpp` |
| SOS/gậy đổ | `firmware/src/SafetyModule.cpp` |
| Header state machine | `firmware/include/SafetyModule.h` |
| GPIO | `firmware/include/PinConfig.h` |
| Wi-Fi/MQTT local | `firmware/include/WifiSecrets.h` |
| MQTT parser/backend | `backend/src/main/java/.../service/MessageService.java` |
| REST | `backend/src/main/java/.../api/ReadApi.java` |
| SSE | `backend/src/main/java/.../realtime/RealtimeHub.java` |
| Telegram | `backend/src/main/java/.../service/TelegramNotificationService.java` |
| Frontend | `frontend/app.js`, `frontend/index.html`, `frontend/style.css` |
| Docker | `infra/compose.yaml` |

---

## 20. Kết luận

Luồng đầy đủ của Smart Cane V4 là:

```text
Cảm biến/nút
  → xử lý an toàn local trên ESP32
  → MQTT
  → backend validate + PostgreSQL
  → REST/SSE cập nhật web
  → Telegram khi có SOS/gậy đổ
```

Thiết kế ưu tiên cảnh báo tại chỗ: mất mạng không làm mất phản hồi còi/motor/SOS local. Tuy nhiên, web, lịch sử database, vị trí GPS trên dashboard và Telegram cần nguồn pin ổn định, Wi-Fi, broker và backend hoạt động liên tục.

