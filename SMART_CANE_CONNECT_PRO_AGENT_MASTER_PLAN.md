# SMART CANE CONNECT PRO — MASTER IMPLEMENTATION SPECIFICATION

**Nhóm 14.1 – Giang và Tùng | BTL IoT cuối kỳ | Phiên bản đặc tả 1.0**

> **Dành cho coding agent:** Hãy đọc toàn bộ tài liệu này, kiểm tra repository và triển khai dự án theo các milestone từ M0 đến M10. Đây là yêu cầu thực thi, không phải yêu cầu viết thêm một kế hoạch chung chung. Hãy chỉnh sửa code thật, chạy kiểm thử có thể chạy trong môi trường hiện tại, cập nhật tài liệu, báo cáo chính xác kết quả. Không tuyên bố đã hoàn thành những chức năng chưa chạy hoặc chưa có phần cứng. Không phụ thuộc vào phần cứng trong các milestone phần mềm.

---

## 0. Mục tiêu, bối cảnh và nguyên tắc làm việc

### 0.1. Mục tiêu sản phẩm

Phát triển gậy thông minh IoT hỗ trợ người khiếm thị từ bản giữa kỳ thành **Smart Cane Connect Pro**: giữ các cảnh báo tại chỗ, bổ sung định vị có đánh giá chất lượng, đường truyền Wi-Fi/LTE, phát giọng nói tiếng Việt, nhận lệnh offline nếu khả thi, ứng dụng Android giám sát từ xa, SOS hai chiều, FCM và triển khai máy chủ độc lập laptop.

Luồng nổi bật: người sử dụng nhấn SOS → gậy phản hồi tại chỗ → lưu sự kiện và truyền MQTT → Backend ghi PostgreSQL → thông báo App/Telegram → người chăm sóc được cấp quyền xác nhận → Backend gửi lệnh → gậy xác nhận đã nhận lệnh → phát câu tiếng Việt. Phân biệt chính xác giữa SOS kích hoạt tại chỗ, server đã nhận, người thân đã xác nhận, và gậy đã nhận phản hồi. Không suy diễn người thân đã tới hỗ trợ hoặc cứu hộ chắc chắn thành công.

Đây là nguyên mẫu học tập, không phải thiết bị hỗ trợ di chuyển đã được chứng nhận hoặc hệ thống cứu hộ đảm bảo độ tin cậy. Không thay thế gậy dò đường, không thử với người dùng trong tình huống nguy hiểm. Mọi kiểm thử vật lý dùng mô hình bàn thử và có người hướng dẫn kỹ thuật; không yêu cầu ngã thật, không đi qua nguy cơ khi bịt mắt. Thiết kế phần nguồn, pin, điện áp logic, tải và phần cơ khí phải được người có chuyên môn xác nhận trước khi tích hợp; agent chỉ chuẩn bị đặc tả giao tiếp, BOM và driver có điều kiện, không tự quyết sơ đồ đấu nguồn hoặc chế pin.

### 0.2. Nguồn sự thật và trạng thái đã biết

- Repository: https://github.com/duygiang05/iot-project-ptit
- Nhánh giữa kỳ mới nhất đã kiểm tra: `feat/esp32-live-telemetry`.
- Commit baseline: `081f1176228914615f6be4734b6ed2c05c5d8a90` (`done all, prepare to final`). Link: https://github.com/duygiang05/iot-project-ptit/commit/081f1176228914615f6be4734b6ed2c05c5d8a90
- Kế hoạch nhóm: https://docs.google.com/document/d/19wLnS1cBaWz4SUr_zGPqfa9TJgni_sgdoiVJ0mYzGZU/edit?tab=t.0
- Máy người dùng: Windows PowerShell, `D:\IOT-PROJECT`, Java 21, Python 3.12, paho-mqtt 2.1.0; Docker Mosquitto 2, PostgreSQL 16. Spring Boot 3.3.13.
- Backend `http://localhost:8081`; broker `127.0.0.1:1883`; PostgreSQL host port 5433; Web chạy Python HTTP server cổng 5500.
- Đã sửa lỗi PostgreSQL `invalid value for parameter "TimeZone": "Asia/Saigon"` trên máy bằng cấu hình plugin Spring Boot Maven `-Duser.timezone=Asia/Ho_Chi_Minh`. Kiểm tra local vì thay đổi này có thể chưa commit. Đích triển khai server/JAR ưu tiên UTC; UI hiển thị giờ Việt Nam. Không xoá volume/database để sửa timezone.
- API `/api/devices/cane-01/status` đã trả kết quả; dữ liệu giữa kỳ còn trong DB. Đã gửi MQTT thử một telemetry tới `cane-connect-sim-01`, `Published: True`, API status trả `last_seen` mới. Điều này xác nhận đường truyền telemetry cơ bản, không xác nhận toàn bộ test đã pass.
- Chưa có bằng chứng người dùng đã tạo file Simulator ở hướng dẫn gần nhất hoặc tạo nhánh final; agent phải kiểm tra local. Chưa có phần cứng mới, APK, FCM thật, VPS hoặc kết quả kiểm thử GNSS/LTE/voice mới được xác nhận.

### 0.3. Ràng buộc

1. Làm riêng nhóm 14.1. Không thay đổi nhánh giữa kỳ, không chỉnh nội dung nhóm 14.2, không merge/push main, không force-push. Nhánh đích `final/connect-pro`; nếu đã tồn tại, dùng đúng nhánh và giữ commit mới của người dùng.
2. Tận dụng nền tảng cũ: Java Spring Boot + Maven, PostgreSQL, Mosquitto MQTT, C++ Arduino/PlatformIO ESP32, HTML/CSS/JS + Leaflet, REST/SSE. Mobile dùng Capacitor (Android trước), Simulator Python/Paho MQTT. Không tự chuyển framework sang React/Flutter, microservices hoặc thêm AI/LLM.
3. Không xoá chức năng cũ, dữ liệu, volume, lịch sử Git hoặc tài liệu giữa kỳ. Giữ API/JSON cũ tương thích khi hợp lý; nếu thay đổi phải ghi migration, test và lý do. Không viết lại toàn bộ firmware chỉ để thêm voice/4G.
4. Không commit `.env`, Wi-Fi secrets, token Telegram, FCM service account, keystore, API key, tọa độ cá nhân. Dùng `.env.example`, `.gitignore`, biến môi trường và file cấu hình local. Không in secret ra log. Không sử dụng broker công cộng cho vị trí, SOS hoặc thông tin cá nhân.
5. Không gửi thông báo SOS thật, không gọi dịch vụ trả phí, không mua hàng, không tạo tài nguyên cloud, không deploy Internet hoặc thay đổi hệ thống của người dùng khi chưa được cho phép rõ ràng. Test notification dùng fake provider hoặc bot/chat thử nghiệm được cấp riêng, với nhãn TEST. Tắt tích hợp thật mặc định ở profile test/dev.
6. Chọn phiên bản dependency tương thích với JDK/Node/Android SDK hiện có; đọc tài liệu chính thức trước khi cài package. Pin lockfile và dependency mới; không nâng version hàng loạt nếu không cần. Không bỏ qua test thất bại bằng cách disable test.
7. Mỗi milestone: đọc code → ghi kế hoạch thay đổi ngắn → triển khai tối thiểu đúng yêu cầu → chạy lint/test/build → sửa lỗi → cập nhật trạng thái và commit nhỏ nếu được phép. Chỉ đánh dấu `PASS` khi có log. Nếu thiếu credential/SDK/hardware, đánh dấu `BLOCKED` hoặc `NOT RUN`, vẫn tiếp tục các phần độc lập.
8. Không dùng placeholder như dữ liệu giả nhưng hiển thị `LIVE`, tọa độ giả mặc định, pin 85% khi chưa đo, log thành công không có ACK, hoặc tuyên bố module nhận tiếng Việt nếu chưa thử. Simulator phải có nhãn rõ ràng, dùng DB hoặc thiết bị thử tách biệt.
9. Tỷ lệ dự kiến 60% kế thừa / 40% mới theo khối chức năng; đây không phải tỷ lệ đo. Cần ma trận cuối kỳ và cách tính được giảng viên chấp nhận. Ưu tiên độ ổn định, có minh chứng thật hơn số lượng tính năng.

---

## 1. Audit repository trước khi sửa

### 1.1. Lệnh kiểm tra an toàn (PowerShell)

```powershell
cd D:\IOT-PROJECT
git status --short --branch
git branch --show-current
git log -5 --oneline
git remote -v
git fetch origin
# Chỉ tạo nhánh khi chưa tồn tại và đã kiểm tra thay đổi local.
# Không git reset --hard, git clean -fd hoặc stash thay đổi của user không xin phép.
```

Nếu chưa có nhánh đích và local clean, tạo từ đúng baseline remote. Nếu có fix `pom.xml` chưa commit, giữ và chuyển có kiểm soát sang nhánh cuối kỳ; không ghi đè. Nếu local nhánh nguồn đã tiến xa hơn baseline, đọc diff và quyết định giữ thay đổi hợp lệ, ghi lại SHA thực tế. Có thể tag baseline nếu user cho phép. Kiểm tra nhánh trước mỗi thao tác ghi.

```powershell
# Chỉ là lệnh mẫu sau audit, KHÔNG chạy mù quáng:
git switch -c final/connect-pro origin/feat/esp32-live-telemetry
```

### 1.2. Các file đã xác minh ở baseline

| Đường dẫn | Trách nhiệm / điều cần chú ý |
|---|---|
| `firmware/src/main.cpp` | Kết nối Wi-Fi/MQTT, đọc GPS TinyGPSPlus, cảm biến, local outputs, publish telemetry/events, nhận `CANCEL_SOS` |
| `firmware/include/PinConfig.h` | Pinout đề xuất ESP32 DevKitC V4; phải đối chiếu board thật, không tự gán chân mới |
| `firmware/include/SafetyModule.h`, `firmware/src/SafetyModule.cpp` | SOS giữ 3 s, tilt 70° trong 10 s, debounce 40 ms, ngưỡng reset 45°, queue 10 phần tử; giữ hành vi baseline và kiểm tra chi tiết code |
| `firmware/include/WifiSecrets.example.h`, `firmware/platformio.ini` | Cấu hình bí mật mẫu; ArduinoMqttClient, Adafruit MPU6050, TinyGPSPlus, board esp32dev |
| `backend/pom.xml`, `src/main/resources/application.yml` | Java 21, Boot 3.3.13, DB/MQTT/Telegram, `.env` import từ thư mục cha |
| `backend/src/main/java/vn/edu/ptit/smartcane/config/MqttConfig.java` | Sub telemetry/events, MQTT outbound async QoS1, log lỗi |
| `.../service/MessageService.java` | Validate topic + payload, lưu telemetry/incident, publish RealtimeSaved; dedup event_id |
| `.../service/TelegramNotificationService.java` | Telegram sau lưu; có fallback PowerShell trên Windows; không gọi thật khi test |
| `.../model/TelemetryRecord.java`, `.../model/IncidentRecord.java` | Entity JPA đang có; incident unique eventId |
| `.../api/ReadApi.java`, `.../api/CommandApi.java` | REST; lệnh CANCEL hiện chỉ nhận `cane-01` |
| `.../realtime/RealtimeApi.java`, `RealtimeHub.java`, `RealtimeBridge.java` | SSE, trạng thái và cập nhật realtime; kiểm tra sự kiện sau commit |
| `frontend/index.html`, `frontend/app.js`, `frontend/style.css`, `frontend/mock.js` | Dashboard, mock, Leaflet, Geofence localStorage, REST/SSE |
| `infra/compose.yaml`, `infra/mosquitto.conf` | Broker và DB local; anonymous MQTT chỉ dùng dev |
| `tests/d06_integration.py`, `tests/mqtt_relay.py`, `tests/requirements.txt` | Kiểm thử MQTT→API, relay công cộng không dùng dữ liệu thật |
| `tests/telemetry.sample.json`, `tests/event.sample.json`, `tests/SafetyModuleTest.cpp` | Fixtures và kiểm thử safety |
| `simulation/` | Mô phỏng Wokwi giữa kỳ; giữ nguyên |
| `docs/MQTT_CONTRACT.md`, `docs/G07_API.md`, `docs/SMART_CANE_V4_CHANGELOG.md`, `docs/PINOUT.md` | Nhiều tài liệu V3/V4 cũ; không coi tài liệu cũ là nguồn sự thật hơn code đang chạy |

Các đường dẫn có `...` được hiểu dưới package `backend/src/main/java/vn/edu/ptit/smartcane/`. Kiểm tra lại exact file/class trước sửa. Nếu repo mới có cấu trúc khác, tận dụng tên hiện có thay vì tạo lớp trùng chức năng.

### 1.3. Baseline chức năng và lỗi kỹ thuật đã nhận diện

- Telemetry gửi mỗi 1000 ms, đọc khoảng cách/nước mỗi 200 ms; GPS FIX hợp lệ khi tuổi ≤10000 ms. Trường `battery_voltage` hiện là null.
- Nước: trung bình 8 mẫu ADC, ngưỡng ướt 180/khô 120, 3 mẫu liên tiếp. Không đổi thông số này nếu chưa có đo đạc; docs cũ có thể ghi 1800.
- `ReadApi` online theo telemetry nhận trong 15 giây gần nhất, không phải LWT. Firmware có MQTT status; backend hiện chưa subscribe status.
- `publishSafetyEvents()` tạo event ID mới ở mỗi lần gửi (counter tăng trong hàm gửi); GPS lấy ở thời điểm gửi; queue RAM không bền vững. Fix ở M8, mô phỏng logic ở M2/M4.
- `MessageService` đã kiểm tra khớp device_id/topic, tọa độ, kiểu dữ liệu, timestamp ISO-8601, loại event. Kiểm tra số nguyên chặt hơn với `isIntegralNumber()`; không chấp nhận float hoặc string làm ADC. Không để JSON malformed/empty làm chết consumer.
- Geofence cũ chỉ đổi màu phía Web và lưu localStorage; chưa có kiểm tra Geofence server liên tục hoặc thông báo FCM.
- API CORS cũ chỉ localhost:5500, frontend mặc định localhost:8081, device ID cố định. Cần cấu hình thay vì hardcode.
- Mosquitto local `allow_anonymous true`, `persistence false`, port bind mọi interface. Không dùng cấu hình này ngoài môi trường dev kiểm soát. Dev ưu tiên loopback; profile LAN có kiểm soát khi cần ESP32 thật.
- `ddl-auto: update` chỉ dev; migration cho triển khai cần thực hiện có backup và kiểm tra DB cũ.

---

## 2. Kiến trúc và tổ chức source đích

```mermaid
flowchart LR
    HW[ESP32 thật: sensors/GNSS/voice/LTE] --> M[MQTT broker]
    SIM[Python virtual cane - TEST] --> M
    M --> BE[Spring Boot]
    BE --> DB[(PostgreSQL)]
    BE --> SSE[REST + SSE]
    SSE --> WEB[Web hiện tại]
    SSE --> APP[Android Capacitor]
    BE --> FCM[Firebase FCM]
    FCM --> APP
    BE --> TG[Telegram tùy chọn]
    APP -->|Caregiver ACK| BE
    BE -->|MQTT command/ACK| M
    M --> HW
    M --> SIM
    BE --> GEO[Wi-Fi location provider tùy chọn]
```

```text
IOT-PROJECT/
  firmware/                   # Giữ cấu trúc PlatformIO hiện tại
    include/                  # Contracts/interfaces và config mẫu
    src/                      # Existing modules + drivers/services mới
  backend/                    # Spring Boot package hiện tại
    src/main/java/.../        # API, services, model, repo, realtime, security
    src/main/resources/       # Profiles, migrations
    src/test/java/.../        # Unit/integration tests
  frontend/                   # Dashboard Web kế thừa, tương thích
  mobile/                     # Capacitor Android, assets, cấu hình, source UI
  simulator/                  # Python virtual device, UI, tests, README
  simulation/                 # Wokwi cũ, không xoá
  infra/                      # Dev compose + production template, reverse proxy
  tests/                      # Giữ fixtures/tests cũ + E2E mới
  hardware/                   # BOM, compatibility matrix, ảnh và tài liệu đã duyệt
  docs/                       # Contract V5, API, ADR, tiến độ, báo cáo
  .env.example
  README.md
```

Không nhất thiết tạo mọi file theo tên gợi ý; chọn kiến trúc đơn giản, tái sử dụng module. Không tách class vô nghĩa. Mọi đường dẫn sinh ra phải có README rõ. Không sao chép dashboard 2 lần rồi sửa lệch nhau: dùng một shared UI core/build script hoặc quy trình đồng bộ assets có kiểm tra, giữ phần layout/mobile riêng khi cần.

### 2.1. Mức ưu tiên và các cổng nghiệm thu

| Mức | Phạm vi |
|---|---|
| P0 – bắt buộc | Simulator chạy MQTT thật; backend contract; an toàn/ACK; Android APK; GPS có đánh giá chất lượng và trạng thái mất fix; FCM thật sau cấp credentials; bảo mật; server độc lập khi có VPS; phát tiếng Việt offline khi có DFPlayer; nguyên mẫu hoàn chỉnh và test |
| P1 – nâng cao | LTE + fallback (đẩy lên P0 nếu module được xác nhận sớm), lưu SOS bền vững, Wi-Fi positioning, lịch sử hành trình, geofence server, nhận 3–5 lệnh tiếng Việt nếu module đạt, pin |
| P2 – tùy chọn | Mở rộng số lệnh, tối ưu năng lượng, nhiều thiết bị/người chăm sóc hơn, tối ưu UI. Không làm AI hội thoại, camera, OTA, iOS, chỉ đường tự động trong phạm vi chính |

P0 phần mềm được triển khai ngay. M8/M9 có thể chuẩn bị interface, unit test và mock khi thiếu phần cứng; không đánh dấu phần cứng PASS. Nếu LTE/voice recognition không ổn định, ghi giới hạn và dùng fallback hợp lệ, không bịa demo.

---

## 3. MQTT Contract V5 (đề xuất, cần triển khai nhất quán)

Tạo `docs/MQTT_CONTRACT_V5.md` và JSON fixtures. Contract là quyết định chung giữa firmware, simulator, backend và app; thống nhất schema trước viết driver. Không sửa tài liệu V3 cũ thành kết quả V5, hãy giữ bản lịch sử.

### 3.1. Device identity và topic

- `cane-01`: baseline cũ, không dùng để test mới ngoài regression test có kiểm soát.
- `cane-connect-01`: thiết bị thật nhóm 14.1.
- `cane-connect-sim-01`: simulator, `simulated: true`; backend không tin cờ từ client để quyết định quyền: dùng loại thiết bị đã đăng ký/credential ACL và profile test.
- ID regex `[A-Za-z0-9_-]{1,64}`; topic và payload phải khớp. Không tự động cho phép bất kỳ ID nào thực hiện command.

| Topic (`smartcane/{device_id}/...`) | Hướng | QoS | Retain | Vai trò |
|---|---|---:|---|---|
| `telemetry` | device→server | 0 | false | Snapshot định kỳ 1s dev, cấu hình được |
| `events` | device→server | 1 | false | SOS, CANE_FALL_ALERT, CANCEL, tương thích CANE_FALL_SUSPECTED |
| `status` | device→server | 1 đề xuất | true | online/offline + LWT, giữ tương thích string cũ |
| `event-acks` | server→device | 1 | false | Server xác nhận event đã ghi DB |
| `commands` | server→device | 1 | false | CAREGIVER_ACK, CANCEL_SOS nếu được phép |
| `command-acks` | device→server | 1 | false | Kết quả tiếp nhận/xử lý lệnh |
| `location/wifi-scan` | device→server | 0 hoặc 1 | false | Scan Wi-Fi tùy chọn, giới hạn tần suất |
| `location/result` | server→device | 1 | false | Kết quả định vị Wi-Fi (nếu cần để phản hồi trạng thái) |

Backend phải subscribe đủ topic cần thiết và kiểm tra prefix/suffix, không chấp nhận wildcard làm device ID. Retained chỉ cho trạng thái, không retain SOS/command. QoS1 là at-least-once, **không** chứng minh server đã lưu, không chứng minh người thân đã đọc. Idempotency ở tầng ứng dụng bắt buộc.

### 3.2. Telemetry V5 mẫu (toạ độ là dữ liệu thử tổng hợp)

```json
{
  "schema_version": 5,
  "device_id": "cane-connect-sim-01",
  "simulated": true,
  "timestamp": "2026-12-05T08:00:00Z",
  "boot_id": "sim-boot-001",
  "seq": 1,
  "distance_cm": 120.0,
  "distance_down_cm": 20.0,
  "tilt_angle": 25.0,
  "water_detected": false,
  "water_adc": 50,
  "light_level": 0,
  "led_on": false,
  "motor_on": false,
  "fall_warning": false,
  "fall_warning_remaining_ms": 0,
  "sos_active": false,
  "latitude": null,
  "longitude": null,
  "gps_valid": false,
  "gps_satellites": null,
  "gps_hdop": null,
  "gps_fix_age_ms": null,
  "location_source": "NONE",
  "location_timestamp": null,
  "location_accuracy_m": null,
  "network_type": "WIFI",
  "battery_voltage": null,
  "battery_percent": null,
  "voice_state": "IDLE"
}
```

Validation và ngữ nghĩa:

- `timestamp`: UTC ISO-8601 của thiết bị nếu đồng hồ đáng tin cậy; nếu chưa đồng bộ, null. `receivedAt` server luôn UTC. Không tự gán timestamp hiện tại cho điểm vị trí cũ. `boot_id` + `seq` để nhận diện thứ tự, không dùng sequence đơn lẻ qua reboot.
- Giữ trường cũ: `distance_cm`, `distance_down_cm` 0..1000 theo validator cũ, null nếu không đo được; `tilt_angle` 0..180; hỗ trợ `pitch` -180..180; ADC số nguyên 0..4095, remaining ms 0..60000. Giá trị boolean chỉ JSON true/false, không ép chuỗi. Pin voltage theo nguồn đo thực tế và validate theo đặc tả (baseline 0..5V); battery percent 0..100 hoặc null. Không suy pin theo điện áp một cách tùy tiện.
- `location_source`: GNSS, WIFI, LAST_KNOWN, NONE. `gps_valid` chỉ nói FIX GNSS; false với Wi-Fi và last-known. Nếu GNSS, `gps_valid=true`, lat/lon hữu hạn trong [-90,90]/[-180,180], timestamp hợp lệ nếu có; nếu WIFI cần tọa độ và thời điểm đo, accuracy nếu provider cung cấp; nếu NONE lat/lon null; last-known bắt buộc có timestamp thật. Không thay tọa độ mất fix bằng (0,0); (0,0) không tự động bị coi là không hợp lệ nếu source xác nhận đó là tọa độ thật, nhưng không dùng làm fallback.
- HDOP vô thứ nguyên, không phải sai số mét. `location_accuracy_m` chỉ cung cấp nếu có cơ sở, null nếu chưa biết. UI phải hiển thị rõ ước lượng và vị trí cũ. `network_type`: WIFI/LTE/NONE/UNKNOWN. `voice_state`: IDLE/PLAYING/UNAVAILABLE/ERROR theo tình trạng thực.
- Backend hỗ trợ V4: nếu `schema_version` vắng, infer GNSS từ GPS valid+coords, không infer Wi-Fi. Không yêu cầu firmware cũ gửi đủ trường mới. Trả API DTO camelCase nhất quán với dữ liệu cũ; test mapper cả snake_case/camelCase ở frontend.
- Giới hạn payload, độ dài string, scan list, request frequency; lỗi dữ liệu không làm dừng MQTT consumer. Không ghi raw location/credential vào log thường xuyên.

### 3.3. Event, ACK và command

```json
{
  "schema_version": 5,
  "event_id": "cane-connect-sim-01-test-event-0001",
  "device_id": "cane-connect-sim-01",
  "type": "SOS",
  "timestamp": "2026-12-05T08:00:00Z",
  "latitude": null,
  "longitude": null,
  "gps_valid": false,
  "location_source": "NONE",
  "location_timestamp": null,
  "simulated": true
}
```

- Tạo ID ổn định ngay lúc phát sinh event, giữ nguyên cả khi retry/reboot; snapshot vị trí lúc phát sinh, không ghi đè khi gửi lại. Nếu không có đồng hồ tin cậy, giữ null timestamp kèm elapsed/boot metadata, server lưu receivedAt riêng. CANCEL liên kết `target_event_id` nếu có; backward compatibility V4 vẫn nhận CANCEL không có target, không tự liên kết nhầm.
- Event ID tối đa 120 ký tự theo validator cũ. Cùng ID + cùng device + cùng nội dung là duplicate hợp lệ; ACK lại, không insert hay thông báo trùng. Cùng ID nhưng khác device hoặc nội dung xung đột thì reject/log audit. Unique constraint DB và transaction bảo vệ race; không chỉ dựa `existsByEventId`.
- Server chỉ publish event ACK sau transaction commit. Nếu publish lỗi, thiết bị retry, server ACK lại event đã lưu. Không xóa event cục bộ chỉ vì MQTT PUBACK.

```json
{"schema_version":5,"device_id":"cane-connect-sim-01","event_id":"cane-connect-sim-01-test-event-0001","status":"STORED","server_timestamp":"2026-12-05T08:00:01Z"}
```

```json
{"schema_version":5,"device_id":"cane-connect-sim-01","command_id":"cmd-test-0001","type":"CAREGIVER_ACK","target_event_id":"cane-connect-sim-01-test-event-0001","issued_at":"2026-12-05T08:00:05Z","expires_at":"2026-12-05T08:05:05Z"}
```

```json
{"schema_version":5,"device_id":"cane-connect-sim-01","command_id":"cmd-test-0001","target_event_id":"cane-connect-sim-01-test-event-0001","status":"APPLIED","voice_status":"SIMULATED","timestamp":"2026-12-05T08:00:06Z"}
```

- Command trạng thái: QUEUED → PUBLISHED → APPLIED/REJECTED/EXPIRED; PUBLISHED không phải APPLIED. `voice_status` có thể PLAYED, QUEUED, UNAVAILABLE, SIMULATED; không coi command ACK là chứng minh loa đã phát. Có thể tách ACK nhận lệnh và event phát xong nếu driver cung cấp xác nhận tin cậy.
- Nhận lặp cùng command_id không kích hoạt hành động lặp. Kiểm tra device, target_event, trạng thái hợp lệ, expiry, quyền ở backend. Nếu đồng hồ thiết bị chưa tin cậy, dùng cơ chế TTL/sequence đã thiết kế và fail-safe; không thực thi command cũ nguy hiểm. CANCEL_SOS cần quyền rõ, không đồng nghĩa caregiver ACK; giữ nút local. Không cho App âm thầm tắt cảnh báo thiết yếu.
- V4 đang dùng payload string `CANCEL_SOS`. Giữ đường tương thích dev cho `cane-01` (có kiểm soát), V5 dùng JSON; không publish cả hai cho cùng một thiết bị khiến hành động lặp.

---

## 4. M0 — Baseline, môi trường và test hồi quy

### Việc cần thực hiện

- Kiểm tra `.env.example` và `.env` bằng cách chỉ xem danh sách tên biến, không in giá trị. Kiểm tra đúng port và Docker compose. Giữ timezone fix đã chạy thành công; thêm hướng dẫn UTC cho JAR/test/deployment nếu cần, không thay đổi cách lưu Instant.
- Chạy `mvn test` trong backend, lưu số test/pass/fail. Không nhầm `mvn spring-boot:run` thành test pass. Chạy `node --check frontend/app.js` nếu Node có sẵn; `pio run -d firmware` nếu có PlatformIO và cấu hình local hợp lệ, không upload thiết bị. Chạy tests native SafetyModule theo README. Nếu thiếu compiler hoặc SDK, ghi NOT RUN.
- Kiểm tra Docker, API status/telemetry, gửi fixture một lần qua broker local với ID thử riêng. Dùng profile test hoặc tắt Telegram/FCM thật.
- Tạo `docs/IMPLEMENTATION_STATUS.md` (milestone, trạng thái, thay đổi, lệnh test, kết quả, blockers, bước tiếp theo) và `docs/BASELINE_AUDIT.md` (SHA local, diff, vấn đề cũ, kết quả test).

```powershell
# Từ root
docker compose --env-file .env -f infra/compose.yaml ps
cd backend
mvn test
mvn spring-boot:run
# Terminal khác: Invoke-RestMethod http://localhost:8081/api/devices/cane-01/status
```

**Exit gate M0:** backend chạy, DB đọc được, MQTT telemetry thử lưu được, baseline được bảo toàn; nếu test fail cần ghi nguyên nhân và sửa hồi quy trước khi thêm chức năng.

---

## 5. M1 — Chuẩn hóa configuration, contract và database migration

### Backend

- Tạo config properties cho MQTT broker/topic, CORS allowlist, profile, test devices, notification provider, retention, geolocation, timeout/retry. Không hardcode host, credential, device ID. Dev có thể dùng local; prod fail startup nếu thiếu security config bắt buộc.
- Giữ `ReadApi`, `CommandApi`, `RealtimeApi` và service hiện có, refactor vừa đủ; thêm DTO request/response và mapper/validation dùng chung. Không expose entity/secret trực tiếp ở endpoint mới.
- Bổ sung trường V5 theo mục 3; migration tăng dần, cột mới nullable/default phù hợp. Với DB cũ đã tồn tại do `ddl-auto:update`, kiểm tra schema thật; xây dựng quy trình Flyway baseline có chủ đích sau backup và so sánh. Không tự bật `baselineOnMigrate` lên mọi DB, không dùng `DROP`, `TRUNCATE`, `docker compose down -v`. Test DB mới và bản sao DB cũ riêng. Prod `ddl-auto:validate` sau migration.
- Bảng thiết kế (tên cuối cùng theo convention thực tế):

| Bảng | Trường/quan hệ chính |
|---|---|
| `device` | device_id PK, display_name, type REAL/SIM, enabled, created_at, last_seen (nếu lưu) |
| `telemetry` (cũ) | device_id, received_at, device_timestamp, fields V4/V5; index device_id + received_at |
| `incident` (cũ) | event_id unique, device_id, type, time, snapshot location, target_event_id tùy chọn |
| `user_account` | id, login unique, password_hash, enabled, timestamps |
| `user_device_access` | user_id + device_id unique, role OWNER/CAREGIVER/VIEWER hoặc quyền rõ ràng |
| `device_token` | user_id, installation_id, token unique, enabled, updated_at |
| `incident_ack` | event_id, acknowledged_by, acknowledged_at; unique theo quy tắc một lần ACK nghiệp vụ |
| `device_command` | command_id unique, device_id, target_event_id, payload, state, expiry, updated_at |
| `notification_outbox` | event_id + recipient/channel unique, state, attempts, next_attempt_at |
| `geofence` | device_id, center_lat/lon, radius_m, enabled, version, updated_at |
| `geofence_state` | device_id/fence_id, state, pending_since, last_location_timestamp, last_transition_at |
| `location_history` (nếu cần) | device_id, location time/source/accuracy, lat/lon; tránh ghi trùng telemetry vô ích |

- Có thể dùng telemetry làm nguồn lịch sử vị trí thay vì bảng mới nếu query/index đáp ứng. Giới hạn page size và time window. Policy lưu telemetry 1s phải có retention/archiving và cấu hình (86.400 mẫu/ngày/thiết bị); không tự xóa dữ liệu giữa kỳ. Retention opt-in, backup trước.
- Ghi `docs/DATA_MODEL_V5.md` và ERD Mermaid. Ghi migration rollback/recovery thực tế (backup/restore, không hứa undo tự động).

### Frontend config

- Tách `apiBaseUrl`, `deviceId`, `mode` thành config dùng chung. Không mặc định simulator là dữ liệu thật. Web local có thể chọn thiết bị thử, App mặc định thiết bị đã được cấp quyền. Không tự đổi sang mock khi API lỗi mà không hiển thị rõ.

**Exit gate M1:** V4 fixtures pass; V5 valid/invalid test pass; migration kiểm thử trên DB test; không trộn dữ liệu; contract và fixtures cùng schema.

---

## 6. M2 — IoT Device Simulator hoàn chỉnh (không cần phần cứng)

### 6.1. Thiết kế

Tận dụng `tests/d06_integration.py`, Paho MQTT 2.1.0 và fixtures cũ; giữ Wokwi. Tạo simulator gửi MQTT thật đến broker local, không chỉ đổi state frontend.

```text
simulator/
  requirements.txt         # paho-mqtt>=2.1,<3; Streamlit version đã kiểm tra
  config.py                # argparse/env, mặc định localhost
  model.py                 # dataclass trạng thái, validation, clock
  virtual_cane.py          # transport + state machine + durable test queue
  scenarios.py             # ca test tái lập được
  app.py                   # UI Streamlit, giao tiếp với engine an toàn
  tests/                   # pytest/unittest phù hợp dependency
  README.md
```

Tên file chỉ gợi ý. Ưu tiên engine Python độc lập UI, có CLI/headless. Không tạo 2 MQTT client cùng ID khi Streamlit rerun. Dùng một engine/background worker có lifecycle start/stop, lock/queue hợp lý; không block UI vô hạn; publish ngoài thread render. Nếu cần tách engine thành process local, document startup và IPC giới hạn localhost; không mở dashboard điều khiển ra Internet.

### 6.2. Tính năng

- Connect/disconnect MQTT, LWT retained, interval 1s mặc định, reconnect backoff, log trạng thái. Paho callback API VERSION2, xử lý lỗi kết nối rõ ràng. Unique MQTT client ID mỗi instance, device ID cố định theo config.
- Điều chỉnh distance front/down, tilt, water ADC/boolean, LDR, LED/motor, GPS fix, tọa độ giả, accuracy/HDOP, pin, Wi-Fi/LTE/NONE, trạng thái voice. Dữ liệu null đúng ngữ nghĩa. Mọi tọa độ thử chỉ tổng hợp, không dùng địa chỉ cá nhân.
- SOS/Cancel bằng nút UI, event_id tạo một lần, snapshot, queue và event ACK; nhận CAREGIVER_ACK, chống trùng command và trả ACK với voice_state SIMULATED. Không phát thông báo thật mặc định.
- Mất mạng: ngừng publish thật/đóng kết nối theo scenario; vẫn cập nhật state local; SOS offline được lưu trong queue test; reconnect resend cùng ID. Phân biệt mô phỏng LTE (chỉ label) với LTE thật. Tắt GPS, last-known, geofence inside/outside, sensor null, duplicate event, out-of-order, malformed payload (fixture test tách biệt).
- UI: badge SIMULATOR, nút Start/Stop, bộ chọn scenario, slider, nút SOS/cancel, log MQTT, queue pending, ACK server/caregiver, JSON preview, counters; tránh tự gửi SOS khi rerun.
- CLI chạy không cần UI, có `--broker`, `--port`, `--device-id`, `--interval`, `--scenario`, `--duration`, `--seed`; default không gửi SOS, không kết nối broker công cộng. Nếu chưa có simulator file local, triển khai; nếu có file của user, refactor bảo toàn.
- Dùng fixture dữ liệu cố định/seed cho test tái lập; queue JSON atomic hoặc SQLite local riêng cho simulator, không phụ thuộc DB backend, dọn file test riêng sau khi test. Bảo vệ lỗi queue/capacity, không silently drop SOS.

### 6.3. Lệnh dự kiến sau khi code xong

```powershell
python -m venv .venv-sim
.\.venv-sim\Scripts\python.exe -m pip install -r simulator/requirements.txt
.\.venv-sim\Scripts\python.exe simulator/virtual_cane.py --scenario normal --duration 60
.\.venv-sim\Scripts\python.exe -m streamlit run simulator/app.py --server.address 127.0.0.1
Invoke-RestMethod http://localhost:8081/api/devices/cane-connect-sim-01/status
Invoke-RestMethod http://localhost:8081/api/devices/cane-connect-sim-01/telemetry/latest
```

Nếu lựa chọn module invocation khác (`python -m simulator...`), README phải đúng lệnh thật. Thêm `.venv-sim/`, queue/log local vào gitignore.

**Exit gate M2:** 60s telemetry liên tục, API online khi còn dữ liệu, offline sau freshness timeout khi dừng; ID test riêng; unit test state machine; SOS/ACK có thể test theo milestone M4 khi backend hoàn thành; không notification thật. Không dùng status False sau một lần publish làm lỗi.

---

## 7. M3 — Backend location, status, history và Geofence

### 7.1. LocationService

- Chuẩn hóa location snapshot: source, fix time, received time, coordinates, accuracy, satellites, HDOP, age. Tách `latest telemetry` với `latest usable location` để mất GPS không làm mất lịch sử vị trí. Nếu không có vị trí mới, trả `LAST_KNOWN` kèm timestamp/age hoặc NONE. Không đánh giá điểm cũ là current.
- Lọc dữ liệu: bỏ input sai/range/NaN, reject điểm quá cũ, out-of-order và điểm nhảy bất hợp lý với tiêu chí cấu hình/ghi log thống kê. Haversine cho khoảng cách:
  `a = sin²((φ2-φ1)/2) + cosφ1 cosφ2 sin²((λ2-λ1)/2)`; `d = 2R atan2(sqrt(a), sqrt(1-a))`, R ≈ 6.371.000 m, góc radian; clamp a vào [0,1]. Không hardcode ngưỡng tốc độ như kết luận khoa học; hiệu chỉnh trên log thực tế. Giữ raw và kết quả lọc khi cần đánh giá, không làm mượt dẫn đến chậm SOS.
- Wi-Fi positioning (P1): interface `WifiLocationProvider` với fake provider test và HTTP provider thật tùy config. Nhận scan BSSID/RSSI (chỉ điểm phát, không SSID nếu không cần), request_id và scan timestamp; giới hạn danh sách, tần suất, timeout, retry có backoff, cache ngắn hạn, circuit breaker đơn giản. Backend gọi provider như Google Geolocation API khi user bật/bố trí budget; key chỉ server, không gửi tọa độ thật khi test. Không lưu raw BSSID lâu, không log payload. Chỉ dùng khi có consent. Nếu không có key/provider fail → fallback last known. Không giả lập vị trí thật. Dữ liệu provider có accuracy estimate, không khẳng định định vị được phòng/tầng.
- Không bật scan tự động làm chậm safety loop. Firmware async/scheduled, khi GPS có FIX tốt thì giảm scan. Kiểm tra driver và nguồn trước tích hợp vật lý.

### 7.2. Device status

- Subscribe status/LWT cho V5, giữ compatibility string online/offline. Lưu trạng thái nhận và freshness riêng; MQTT retained online cũ không đủ chứng minh online. Dùng heartbeat/telemetry freshness (mặc định 15s) và explicit offline; status DTO có `online`, `last_seen`, `status_source`, `network_type`, `last_location_age`, `simulated`. Nếu không đủ dữ liệu, UNKNOWN rõ ràng, không báo online giả.
- REST + SSE cập nhật khi có telemetry, incident, ACK và status transition, heartbeat; reconnect bằng backoff, đọc snapshot và history cursor tránh mất/duplicate event. Không để SSE emitter leak; cleanup timeout/disconnect. Auth áp dụng SSE giống REST.

### 7.3. Geofence phía server

- CRUD một vùng tròn/thiết bị cho MVP (tâm, bán kính, enabled, version). Validate lat/lon, radius 20..50000 m theo UI cũ; phạm vi thực tế có thể thu hẹp nếu cần, ghi rõ. Migrate cấu hình localStorage bằng thao tác user xác nhận; không tự sao chép vị trí nhạy cảm lên server.
- State: UNKNOWN, INSIDE, OUTSIDE, PENDING_ENTER, PENDING_EXIT. Chỉ xử lý location mới và đủ chất lượng; dùng hysteresis margin và dwell time cấu hình, xét uncertainty (nếu vòng sai số cắt ranh giới thì UNKNOWN/pending, không kết luận chắc). Không phát event vì GPS mất hoặc vị trí cũ. Reset/re-evaluate khi đổi config, không phát hàng loạt alert cũ.
- Khi transition OUTSIDE được xác nhận, tạo server incident `GEOFENCE_ALERT` có ID ổn định, lưu DB, outbox; notification theo rule, không gửi lặp mỗi telemetry. Khi quay vào vùng tạo transition log tùy thiết kế. Chỉ một nơi quyết định alert (server), frontend chỉ hiển thị; mock local vẫn có nhãn riêng. Không tự coi vùng geofence là đảm bảo an toàn.
- Test sát biên, đi ra/vào, mất fix, last known, disabled, change config, duplicate/out-of-order, reboot. Chỉ dùng dữ liệu thử.

### 7.4. REST API mục tiêu (đề xuất, đồng bộ với code thật)

Base `/api/devices/{id}`; giữ các endpoint V4 (200/404/400 theo convention). Pagination/time window rõ, DTO không lộ secret.

| Method + path | Mục đích |
|---|---|
| GET `/status` | Online/last seen/source |
| GET `/telemetry/latest` | Snapshot mới nhất |
| GET `/telemetry?from=...&to=...&limit=...` | Lịch sử telemetry hiện có |
| GET `/location/latest` | Vị trí usable hoặc last-known/NONE |
| GET `/locations?from=...&to=...&limit=...&cursor=...` | Lịch sử vị trí đã lọc |
| GET `/incidents?limit=20` | Danh sách sự kiện |
| GET `/incidents/{eventId}` | Chi tiết và trạng thái ACK |
| POST `/incidents/{eventId}/acknowledgments` | Người chăm sóc xác nhận (M4) |
| GET `/commands/{commandId}` | Kết quả lệnh |
| POST `/commands/cancel-sos` | Lệnh hủy có quyền, tương thích V4 có kiểm soát |
| GET/PUT `/geofence` | Đọc/lưu vùng an toàn |
| GET `/stream` | SSE có auth |
| GET `/api/devices` (ngoài base) | Danh sách thiết bị được cấp quyền |

Mã lỗi 400 malformed, 401 unauthenticated, 403 hoặc 404 cho tài nguyên không được cấp quyền (thống nhất), 409 version conflict, 429 rate limit nếu triển khai. Không trả stack trace. Ghi docs/API_V5.md gồm request, response, lỗi, auth và ví dụ PowerShell/curl.

**Exit gate M3:** API và SSE giữ V4 regression; location lost hiển thị đúng last-known; geofence test chuyển trạng thái không spam; provider fake pass; provider thật BLOCKED nếu thiếu key.

---

## 8. M4 — SOS hai chiều, idempotency và notification outbox

### 8.1. Luồng xử lý và trạng thái

```mermaid
sequenceDiagram
    participant D as Device/Simulator
    participant M as MQTT
    participant B as Backend
    participant P as PostgreSQL
    participant A as Android/Caregiver
    D->>D: Local SOS, snapshot, stable event_id
    D->>M: events QoS1
    M->>B: Deliver
    B->>P: Transaction incident + outbox
    P-->>B: Commit
    B->>M: event-acks STORED
    M-->>D: Server ACK
    B-->>A: Push/SSE notification (outbox)
    A->>B: Authenticated ACK(event_id)
    B->>P: Save acknowledgment + command
    B->>M: CAREGIVER_ACK(command_id)
    M-->>D: Deliver command
    D->>D: Dedup and voice feedback
    D->>M: command-acks
    M->>B: Result
    B->>P: Update command state
    B-->>A: SSE/state update
```

- Event lifecycle: LOCAL_PENDING → STORED (server ACK). Incident có caregiverAcknowledgedAt và trạng thái command riêng; không gộp thành một boolean SOS. SOS_ACTIVE local có thể vẫn true sau caregiver ACK. CANCEL là nghiệp vụ riêng; không tự tắt SOS khi người thân chỉ xác nhận.
- Dùng transactional outbox hoặc thiết kế durable tương đương: DB insert incident + outbox trong một transaction; worker xử lý sau commit, retry giới hạn/backoff, lease tránh nhiều worker lấy cùng row. Ghi attempt/error sanitized, DLQ/FAILED khi hết retry. Provider response accepted khác với device receipt. Không bảo đảm exactly-once push; dedup notification bằng event ID và installation/channel key, client không hiển thị trùng nếu có thể.
- ACK HTTP idempotent: gửi lại cùng event trả trạng thái đã xác nhận, không sinh command mới. Nếu event đã cancel hoặc không phải loại cho phép ACK, xử lý trạng thái rõ ràng. Audit ai xác nhận, lúc nào, device nào. Không expose tên riêng trên gậy nếu không cần.
- Lệnh backend có durable queue, expiry, retry cùng command_id; xử lý lệnh khi device offline, báo pending hoặc expired. App hiển thị `Người thân đã xác nhận` và `Gậy đã nhận phản hồi` riêng. Nếu giọng nói unavailable, vẫn giữ rung/còi và log lỗi, không báo đã phát nếu chưa có chứng cứ.
- Telegram hiện tại cần tránh double-send khi thêm outbox: chọn một điểm kích hoạt notification sau commit, tái sử dụng formatter/provider cũ, bỏ listener trùng sau regression test. Tắt fallback PowerShell trên Linux và tránh leak token; ưu tiên HTTP client có timeout; không gửi test thật mặc định.

### 8.2. Kiểm thử bắt buộc

- Event mới lưu đúng 1 row và ACK sau commit; event duplicate ACK lại, outbox không nhân đôi. Concurrent duplicate, xung đột ID khác device, DB rollback không ACK STORED.
- Simulator offline phát SOS local, queue, reconnect resend; backend restart và ACK mất vẫn không tạo incident mới.
- Caregiver ACK đúng quyền; duplicate HTTP, duplicate MQTT command, expiry, không có target, device không khớp; không tự CANCEL. Ack sai quyền 403/404, không publish.
- Fake notification provider nhận đúng event, retry lỗi, hết retry, không gửi simulated event tới provider production.

**Exit gate M4:** demo local bằng simulator từ SOS tới server ACK → caregiver ACK → command ACK → voice simulated; DB và API phản ánh đúng từng bước, không có Telegram thật. Chỉ ghi đã kiểm thử phần mềm, chưa có tiếng phát trên gậy thật.

---
## 9. M5 — Security, privacy và quản lý thiết bị

Làm phần bảo mật trước khi kết nối hệ thống với mạng ngoài. Có thể triển khai song song M3/M4 trên test profile nhưng không mở public endpoint khi M5 chưa đạt.

### 9.1. Auth và phân quyền

- Thêm Spring Security tương thích Boot hiện có. MVP có tài khoản người chăm sóc được cấp trước, không cần đăng ký công khai. Mật khẩu hash BCrypt/Argon2 theo thư viện chuẩn; không plaintext, không hardcode tài khoản admin hoặc password mẫu production. Bootstrap admin chỉ qua quy trình local rõ ràng, không log secret.
- Chọn cơ chế session bảo mật hoặc bearer access/refresh token bằng thư viện chuẩn, giải thích ADR vì Capacitor và SSE cần tương thích. Nếu bearer: token ngắn hạn, refresh rotation/revocation, lưu hash refresh token ở server; không tự viết thuật toán JWT. Nếu cookie: Secure/HttpOnly/SameSite, CSRF cho write endpoints, giải thích origin của Capacitor. Không truyền token trong URL query SSE. Với bearer, dùng streaming fetch/SSE client hỗ trợ header và reconnect, hoặc polling fallback có auth; native EventSource mặc định không nhận Authorization header.
- API dự kiến: `POST /api/auth/login`, `POST /api/auth/refresh`, `POST /api/auth/logout`, `GET /api/auth/me`; nếu dùng cookie/session điều chỉnh và document. Login throttle, thông báo lỗi chung, timeout, hết hạn token và logout.
- Role/permission: OWNER quản lý device access/geofence; CAREGIVER xem và xác nhận SOS theo quyền; VIEWER chỉ đọc. Check object-level authorization cho mọi device ID, event ID, command ID, SSE, token đăng ký. Không dựa frontend hide button. Simulator chỉ xuất hiện cho tài khoản test phù hợp. Không cho phép ID do người dùng tự đặt là bằng chứng sở hữu.
- Web và App kết nối API qua HTTPS production; CORS allowlist từ config, chỉ origin thực của Web/Capacitor, không wildcard với credentials. Dev local riêng; cleartext Android chỉ dev/debug nếu cần LAN, không bật production.
- Access token trong bộ nhớ hoặc lưu theo cơ chế an toàn phù hợp native platform; refresh token bằng secure storage đã xác minh khả năng Android. Không lưu token dài hạn trong localStorage nếu có giải pháp an toàn. Xóa token khi logout, revoke liên kết FCM installation theo user. Không cache dữ liệu vị trí nhạy cảm vô hạn.

### 9.2. MQTT và privacy

- Dev broker local loopback mặc định; nếu cần LAN hardware, profile riêng, kiểm soát mạng/firewall. Prod: TLS, per-device credentials, ACL chỉ cho device publish telemetry/events/status/command-acks/location scan của chính mình và subscribe event-acks/commands/location result của mình. Backend service account có quyền theo topic cần thiết; không dùng chung mật khẩu cho mọi thiết bị. Kiểm tra thư viện ESP32/LTE có hỗ trợ TLS phù hợp trước khi chốt. Nếu không hỗ trợ thì không mở MQTT plaintext công khai; ghi blocker và dùng demo local hoặc đường kết nối bảo mật phù hợp được xác minh.
- Không gửi vị trí thật tới broker public hoặc log raw coordinates mặc định. User consent, quyền chia sẻ có thể thu hồi, chính sách lưu trữ phù hợp, xóa/thu hồi theo quyền và có xác nhận; không tự xóa DB giữa kỳ. FCM lockscreen mặc định chỉ nội dung chung, mở app đã xác thực để xem tọa độ.
- Rate limit API/scan/command, giới hạn JSON, reject malformed. Audit event_id/device_id/command_id/time/action đã sanitize; không in credential, FCM token, raw BSSID, private URL có key. Không dùng secret trong ảnh chụp báo cáo.
- Test cross-device access, token expiry, wrong role, wrong MQTT topic, invalid command, unauthenticated endpoints, SSE access, CORS origin lạ, secret scanning. Test bằng local credentials/fake, không thử trên dịch vụ bên ngoài không có quyền.

**Exit gate M5:** bảo mật local có test, không anonymous control ở prod template, không leak secrets, real device and simulator separation. Không đưa public deployment khi gate chưa đạt.

---

## 10. M6 — Android Mobile App bằng Capacitor

### 10.1. Phương án kỹ thuật

- Giữ frontend giữa kỳ; chọn một nguồn UI shared (ES modules thuần JS/HTML/CSS, dùng Vite chỉ nếu cần) và script build/copy có kiểm tra; tạo mobile shell và điều hướng phù hợp màn hình nhỏ. Không chỉ mở link Web bằng WebView với localhost hardcode. Capacitor build assets local, API URL cấu hình theo môi trường.
- Xác minh phiên bản Node, npm, JDK, Android Studio/SDK, Capacitor và Gradle tương thích; pin `package-lock.json`, không đoán version. Dùng application ID riêng ví dụ `vn.edu.ptit.smartcane.connect` (chốt trước Firebase). Android ưu tiên; không triển khai iOS.
- Không commit `node_modules`, build outputs, keystore, local.properties, private Firebase configs; commit source Android/Gradle wrapper cần thiết, lockfile, config template. Nếu `google-services.json` được cung cấp, xử lý theo yêu cầu và không đưa private service account JSON vào app. Tách public client Firebase config và server credential.

### 10.2. Thiết kế giao diện (gọn, dễ sử dụng)

| Màn hình | Yêu cầu |
|---|---|
| Đăng nhập | Hiển thị lỗi dễ hiểu, không log password, loading, logout |
| Tổng quan | Tên thiết bị, online/offline/last seen, nguồn kết nối, pin nếu đo, cảnh báo hiện tại, các cảm biến quan trọng |
| Bản đồ | Leaflet, marker, nguồn GNSS/WIFI/LAST_KNOWN/NONE, thời gian và vòng accuracy nếu có; không hiển thị mặc định tọa độ mẫu là thật |
| Lịch sử | Chọn khoảng thời gian, đường đi theo timestamp, bỏ đoạn thiếu dữ liệu thay vì nối bừa, phân trang, loading/empty/error |
| SOS/Thông báo | Danh sách, chi tiết event_id, thời điểm, snapshot vị trí, server/caregiver/device ACK riêng, CTA xác nhận rõ ràng |
| Geofence | Chọn tâm, bán kính, bật/tắt, lưu server có version, hiển thị UNKNOWN khi thiếu vị trí, chỉ người có quyền sửa |
| Cài đặt | Chọn thiết bị được phép, trạng thái notification permission, thông tin phiên bản, logout |

- UI responsive 360–430px, bottom navigation hợp lý, text rõ, tương phản, nút dễ chạm, hỗ trợ TalkBack/aria-label, không chỉ dùng màu phân biệt trạng thái. Không làm app điều khiển gậy trực tiếp bằng giọng nói; giọng nói là tính năng firmware offline.
- Loading/empty/offline/error là state thật; dữ liệu cache gắn timestamp. Không tự chuyển LIVE→MOCK. Nếu user chọn test device, hiển thị badge SIMULATOR trên mọi màn hình liên quan. Web có thể giữ chế độ mock cũ với nhãn rõ.
- API client config, timeout, abort, auth retry một lần khi refresh, 401 logout nếu hết phiên, 403 thông báo quyền. SSE reconnect khi foreground/app resume; REST snapshot khi kết nối lại; background push đảm nhiệm SOS, không giữ SSE nền làm kênh bảo đảm nhận cảnh báo. Dedup events theo event_id, tránh tăng số listener sau re-render.
- Android emulator dùng host bridge phù hợp môi trường (thường `10.0.2.2` khi emulator chuẩn); điện thoại thật dùng IP LAN của máy chạy API ở dev hoặc HTTPS domain ở prod. `localhost` trên điện thoại là điện thoại, không phải laptop. Không tắt firewall hoặc mở public port để giải quyết LAN. Chỉ cho phép kết nối phù hợp mạng test kiểm soát; CORS dev chỉ origin cần thiết.

### 10.3. Build và nghiệm thu

Agent phải xác minh lệnh thực tế theo package scripts/SDK; lệnh sau chỉ là khung:

```powershell
cd mobile
npm ci
npm run build
npx cap sync android
npx cap open android
# Khi Android SDK/Gradle sẵn sàng:
cd android
.\gradlew.bat assembleDebug
```

- Nếu chưa tạo Android project: init Capacitor một lần, `npx cap add android` theo tài liệu version đang dùng. Không chạy add lại nếu platform đã tồn tại.
- Kiểm thử bằng browser/mobile viewport trước, emulator/điện thoại Android sau. API với simulator local; test login, online/offline, bản đồ, GPS lost, lịch sử, geofence, ACK và quyền. APK debug cho demo; release ký bằng keystore do người dùng quản lý nếu cần, không cung cấp khóa trong repo.
- Ghi `mobile/README.md`: prerequisites/version, cách cấu hình API, lệnh build, cài APK theo Android Studio/ADB, troubleshooting CORS/SDK, đường dẫn APK thật khi build thành công. Không claim APK nếu build chưa chạy.

**Exit gate M6:** Web cũ regression, mobile browser chạy, APK debug build/install khi đủ SDK, ít nhất 1 Android test thực tế khi có điện thoại; dữ liệu đi qua Backend thật, không chỉ mock UI. Nếu thiếu SDK, ghi rõ blocker và giữ bản build web có thể kiểm thử.

---

## 11. M7 — Firebase Cloud Messaging và triển khai Cloud

### 11.1. Firebase FCM

- Dùng Firebase Admin SDK phía Spring Boot và Capacitor push plugin phù hợp phiên bản Android. Thiết kế interface `NotificationProvider` (Fake/FCM/Telegram), tái sử dụng outbox M4. Không gắn service account vào Android app hoặc commit.
- Người dùng tạo Firebase project/test credentials theo hướng dẫn; agent chuẩn bị checklist và config, không tạo dịch vụ/tốn phí khi chưa được phép. Backend đọc credential từ môi trường hoặc secret mount; validate config khi bật FCM. FCM disabled/fake mặc định test. Không sử dụng token chat thật giữa kỳ trong test.
- App xin quyền POST_NOTIFICATIONS trên Android phù hợp target SDK; giải thích nếu user từ chối. Notification channel SOS có label rõ, cấu hình âm thanh phù hợp, tôn trọng cài đặt hệ điều hành. Không cam kết vượt DND, force-stop, tiết kiệm pin hoặc đảm bảo delivery. Không yêu cầu quyền vị trí của điện thoại người chăm sóc chỉ để xem vị trí gậy.
- App lấy/refresh FCM registration token, gọi API đăng ký installation sau login; logout xóa/revoke association. Ví dụ `PUT /api/me/installations/{installationId}/push-token` và `DELETE .../push-token`. Backend chỉ gửi tới installation của user có quyền device, xử lý invalid/unregistered token, không log token.
- Payload tối thiểu: notification title/body chung + data event_id, device_id, type, schema_version, simulated flag nếu test. Không đưa tọa độ/secret vào lockscreen. Nhấn push mở trang event theo deep link đã validate, nếu chưa login thì login rồi mở tài nguyên được phép. Foreground hiển thị banner, không tạo notification trùng không cần thiết. Background/lockscreen dùng cơ chế OS/FCM phù hợp.
- Test fake provider, token rotation, revoke/logout, role mismatch, retry, invalid token, duplicate event. Test FCM thật chỉ với thiết bị/app/account test được cung cấp, có consent, nhãn TEST. Đo backend accepted và phone received/opened riêng; không gọi accepted là delivered.
- Nếu không có credentials, triển khai provider fake + contract + UI + docs đầy đủ, ghi BLOCKED phần notification thực tế. Telegram vẫn fallback tùy config, không gửi trùng khi hệ thống restart.

### 11.2. Cloud/VPS (chuẩn bị local trước)

- Dockerfile backend multi-stage (JDK/Maven build, runtime Java 21), non-root khi khả thi, version pin; `.dockerignore`, health/readiness endpoint không lộ info nhạy cảm. Không vô hiệu hóa TLS verification.
- `infra/compose.yaml` giữ dev. Tạo `infra/compose.prod.yaml` hoặc equivalent: backend, postgres, mosquitto, reverse proxy (Nginx/Caddy), private network, persistent volumes, secrets/config mount, healthcheck/restart, resource và log rotation phù hợp. Không publish PostgreSQL ra ngoài; MQTT TLS chỉ khi đã có certificate/ACL và thiết bị tương thích; API HTTPS; hạn chế port theo nhu cầu.
- Reverse proxy SSE: disable buffering cho stream, timeout phù hợp, không cache stream, forward headers chuẩn, CORS đúng. Dùng domain/cert do user cung cấp. Backend dùng JDBC host `postgres:5432` trong Compose, MQTT host service name thay vì localhost. UTC cho JVM/database; UI format local timezone. Không dùng Windows PowerShell fallback ở Linux.
- Migrations được kiểm tra trên bản sao DB; backup, restore drill và hướng dẫn rollback image. Không dùng `down -v` trên DB đang sử dụng. Prod `.env` khác dev, không commit. Có runbook deploy, healthcheck, backup, restore, update, log troubleshoot. Không hardcode IP/VPS giả.
- Triển khai VPS thật chỉ khi user cung cấp/cho phép, đã gate M5 và có người phụ trách bảo mật; trước đó test compose local với test database riêng. Không tự tạo VPS, cấu hình DNS, cấp quyền, gửi secrets hoặc gọi dịch vụ tính phí. Nếu không có VPS, demo LAN/compose và ghi rõ cloud chưa nghiệm thu, không giả vờ tắt laptop mà hệ thống vẫn chạy.
- Kiểm thử từ điện thoại qua mạng khác sau khi deploy được phép: login, telemetry, SSE, notification, ACK; laptop tắt chỉ khi backend thực chạy độc lập. Server mất mạng hoặc mất nguồn là trạng thái lỗi, không cam kết luôn online.

**Exit gate M7:** fake push tests, production compose validation, build images nếu có Docker, security checks. FCM thật và VPS thật PASS riêng khi có thiết bị/credential và chứng cứ. Không mở Internet nếu chưa đạt bảo mật.

---

## 12. M8 — Firmware nâng cấp không phụ thuộc phần cứng mới

### 12.1. Kiến trúc firmware

- Giữ các hành vi safety giữa kỳ và local warnings. Tách logic cũ ở `main.cpp` theo nhu cầu, không refactor toàn bộ trong một commit. Tách IO khỏi logic để test native với clock/transport/player fake. Không áp dụng các thông số cảm biến mới nếu chưa kiểm thử.
- Module/interface gợi ý:

| Module | Input | Output/trách nhiệm |
|---|---|---|
| `LocationManager` | GNSS sample/fix age/clock, Wi-Fi result | Snapshot nguồn và chất lượng; last-known có timestamp |
| `NetworkManager` | Trạng thái Wi-Fi/LTE, broker reachability | Connection state, backoff/failover, không block safety |
| `MqttTransport` | Config, transport adapter | MQTT topics, reconnect, publish/subscribe/ACK |
| `OfflineEventQueue` | SafetyEvent snapshot + stable ID | Durable pending events, retry, ACK, capacity/error |
| `CommandHandler` | Validated command | Dedup/expiry, apply, ACK kết quả |
| `VoiceManager` | State transitions, command result | Priority queue, cooldown, playback scheduling |
| `IVoicePlayer` | Audio clip ID, control | Adapter fake/DFPlayer, playback status/error |
| `VoiceRecognition` | Recognized command ID từ module | Allowlisted action/state, chống lặp, không ghi âm |
| `BatteryMonitor` | Measured status từ module đã xác minh | Voltage/percent/null, low battery event nếu đáng tin cậy |

- `firmware/include/` cho interfaces/config, `firmware/src/` triển khai. Dùng feature flags build `ENABLE_LTE`, `ENABLE_VOICE`, `ENABLE_VOICE_RECOGNITION`, `ENABLE_WIFI_LOCATION`, `ENABLE_BATTERY_MONITOR` hoặc equivalent; disabled/unavailable phải trung thực. Build baseline không yêu cầu driver chưa lắp. Mọi pin mới là TBD cho đến khi BOM/board/giao tiếp được xác minh; không tự dùng chân có chức năng boot/flash hoặc chồng bus mà chưa đánh giá.
- Không làm chậm vòng cảm biến/SOS bằng reconnect, Wi-Fi scan, serial timeout hoặc playback. State machine non-blocking/scheduled; watchdog, bounded buffer và timeout; xử lý millis rollover. Kiểm tra thời gian thực bằng log/bench, không tuyên bố hard real-time.

### 12.2. Offline events và thời điểm

- `SafetyEvent` hiện mới có type + occurredAtMs, queue RAM 10. Bổ sung record event metadata tại thời điểm event phát sinh: stable ID, boot ID, occurred time nếu có, location snapshot. Tách logic tạo ID khỏi retry. Không lấy GPS mới khi resend làm thay đổi snapshot.
- Storage abstraction cho persistent pending SOS (NVS/FS phù hợp flash sau đánh giá); atomic/recoverable, giới hạn ghi/queue, CRC/version nếu phù hợp, xử lý mất nguồn trong test mô phỏng. Không ghi flash mỗi giây telemetry. Nếu hết queue, ưu tiên event critical và báo degraded/error, không silently drop. Không bảo đảm queue vô hạn.
- Khi MQTT reconnect, publish lại pending event QoS1 với cùng ID; chỉ xóa khi ACK `STORED` khớp device/event; timeout/retry backoff. ACK invalid hoặc out-of-order không xóa event. Dùng event ID theo giới hạn contract. Verify không mất hoặc nhân đôi event trong mô phỏng reboot và ACK mất. Với backend V4 chưa có ACK, cấu hình compatibility riêng, không tự downgrade im lặng.

### 12.3. VoiceManager

- Mục tiêu: phản hồi offline bằng giọng nói ghi sẵn. Dùng bảng audio manifest, mỗi clip có ID, file, nội dung, event/state, priority, cooldown và điều kiện phát. File MP3 dùng giọng tự thu có đồng ý hoặc TTS hợp pháp; không cần Internet khi phát. Không tải hoặc sao chép giọng người thật trái phép.

| Clip | Nội dung mẫu | Điều kiện phát |
|---|---|---|
| READY | Gậy đã sẵn sàng. | Sau khi module cục bộ khởi tạo; không khẳng định GPS/mạng sẵn sàng nếu chưa có |
| OBSTACLE | Có vật cản phía trước. | Chuyển trạng thái cảnh báo, giới hạn lặp |
| GROUND | Có thay đổi khoảng cách mặt đất. | Khi thuật toán baseline cảnh báo, không chỉ đường |
| WATER | Cảm biến phát hiện nước. | Wet transition |
| GPS_LOST | Chưa xác định được vị trí GPS. | Mất FIX sau timeout đã xác định |
| NETWORK_LOST | Mất kết nối mạng. | Chuyển offline |
| WIFI_CONNECTED/LTE_CONNECTED | Đã kết nối mạng Wi-Fi / 4G. | Sau xác nhận broker/network phù hợp |
| SOS_LOCAL | Đã kích hoạt yêu cầu trợ giúp tại chỗ. | Local SOS |
| SOS_STORED | Máy chủ đã nhận yêu cầu trợ giúp. | Sau event ACK STORED |
| CAREGIVER_ACK | Người thân đã xác nhận thông báo. | Sau command hợp lệ, đúng event |
| SOS_CANCEL | Đã hủy cảnh báo tại chỗ. | Sau cancel thực tế |
| LOW_BATTERY | Pin yếu. | Chỉ khi đo pin và ngưỡng đã hiệu chuẩn |

- Ưu tiên SOS và phản hồi quan trọng, không để thông báo trạng thái ngắt cảnh báo tại chỗ. Chống lặp, chống starvation, bounded queue, không block safety. Loa không phát liên tục làm lấn át âm thanh môi trường; rung/còi độc lập. Nếu không có loa/driver lỗi, local safety vẫn hoạt động. Trạng thái PLAYED chỉ khi driver có xác nhận phù hợp; nếu không, ghi QUEUED/UNKNOWN.
- Fake `IVoicePlayer` chỉ log `SIMULATED: CLIP_ID`; test priority, cooldown, preemption, duplicate command, error, absent hardware. DFPlayer adapter chỉ bật sau xác nhận module/nguồn/giao tiếp. Chuẩn bị manifest và script kiểm tra file; không tạo audio giả tuyên bố đã thử loa thật.

### 12.4. NetworkManager và GNSS

- Logic state machine: DISCONNECTED → WIFI_CONNECTING → WIFI_ONLINE; khi mất broker/network và hết retry window, LTE_CONNECTING → LTE_ONLINE nếu có; khi cả hai fail OFFLINE/BACKOFF; thử quay lại Wi-Fi theo cooldown và chính sách rõ. Check MQTT session, không chỉ interface IP. Avoid flapping, reconnect subscribe lại, pending SOS replay, không gửi trùng. Driver fake test trước. LTE chỉ giải quyết truyền dữ liệu, không làm GPS FIX trong nhà.
- GNSS hiện TinyGPSPlus, kiểm tra `isValid`, age, satellites, hdop; parse liên tục, không block loop. `gps_valid` false khi stale; last known có time/age. Không thay NEO-6M nếu chưa đo baseline. Nếu dùng GNSS đa hệ vệ tinh khác, kiểm tra protocol/baud/tài liệu và interface, không hardcode theo module chưa biết. Wi-Fi scan chỉ khi fallback có config, không lấn safety.
- Voice recognition P1: module DF2301Q/VR3 tương đương sau thử tiếng Việt. Chỉ lệnh trạng thái (pin/mạng/GPS/thiết bị/âm lượng) allowlist, nút kích hoạt nghe nếu cần, chống loa tự kích microphone. Không lấy giọng nói làm SOS duy nhất, không bật microphone liên tục nếu không cần, không lưu/stream audio mặc định. Nếu nhận tiếng Việt kém, loại bỏ tính năng nhận lệnh và giữ phát offline; báo cáo kết quả thật. Không tự thêm AI cloud voice.

**Exit gate M8:** native logic tests, build firmware flags off (và flags mock nếu có), regression SafetyModule, simulator/contract ACK tương thích, tài liệu giao tiếp. Upload/driver thực/voice/4G chưa PASS nếu chưa có board và được kiểm tra an toàn.

---

## 13. M9 — BOM, tích hợp và nghiệm thu phần cứng thực tế

### 13.1. BOM (kiểm kê trước, không đặt mua tự động)

| Khối | Linh kiện dự kiến | Số lượng | Quyết định |
|---|---|---:|---|
| Controller | ESP32 DevKit tương thích board hiện tại | 1 + dự phòng nếu cần | Giữ baseline, xác minh board revision và tài nguyên |
| Đo khoảng cách | HC-SR04 | 2 | Giữ front/down |
| IMU | MPU6050 | 1 | Giữ |
| Môi trường | Cảm biến nước, LDR | mỗi loại 1 | Giữ, hiệu chuẩn lại nếu thay |
| Local alerts | Rung, buzzer, LED, nút SOS | mỗi loại 1/bộ | Giữ và kiểm tra |
| GNSS | NEO-6M + anten phù hợp | 1 | Test baseline trước; M8N/M10 chỉ khi cần |
| Voice | DFPlayer Mini, loa tương thích, microSD | mỗi loại 1 | P0, offline playback |
| Recognition | DF2301Q hoặc module học lệnh offline tương thích | 1 | P1, kiểm chứng tiếng Việt |
| LTE | Board phát triển A7670/A7680/SIM7600 hoặc tương đương, anten và SIM dữ liệu | 1 bộ | Chỉ chốt sau kiểm tra băng tần, firmware AT, TLS/MQTT, UART và nguồn |
| Power monitoring | Fuel gauge phù hợp hệ nguồn | 1 | P1, chỉ khi có thông số và nguồn được xác nhận |
| Vỏ/phụ kiện | Vỏ ABS/in 3D, kết cấu gậy, đầu nối, phụ kiện | 1 bộ | Sau khi đo kích thước và đánh giá cơ khí |
| Nguồn | Nguồn thương mại có bảo vệ, phù hợp board/module | 1 bộ | Người có chuyên môn duyệt, không tự chế pin |

Không cần camera, Raspberry Pi, ToF của nhóm 14.2, tai nghe bắt buộc, màn hình OLED, module Wi-Fi rời. Không chốt model theo giá chưa xác minh. SIM/LTE và GNSS là hai chức năng riêng.

### 13.2. Checklist compatibility matrix

Tạo `hardware/BOM.md`, `hardware/COMPATIBILITY_MATRIX.md` với cột: module, mã board/ảnh/version, chức năng, giao tiếp, điện áp logic/nguồn theo datasheet, tài nguyên bus, driver, kích thước, tài liệu chính thức, trạng thái VERIFIED/TBD, người duyệt. Pinout cũ từ `firmware/include/PinConfig.h` chỉ là đề xuất và cần đối chiếu thiết bị thật. Kiểm tra xung đột UART (GPS + DFPlayer + LTE), I2C (MPU + recognition/fuel gauge), GPIO, tài nguyên boot, và tải đồng thời. Không cố nhồi thêm module nếu board không đáp ứng. Có thể đánh giá board khác hoặc giao tiếp khác sau khi xác minh, không tự thay kiến trúc khi chưa có lý do.

### 13.3. Trình tự kiểm thử phần cứng

1. Giảng viên/kỹ thuật viên xác nhận thiết kế nguồn, giao tiếp và lắp ráp. Kiểm tra board baseline và log hiện có; không thử cấp nguồn cấu hình chưa được xác nhận.
2. Kiểm thử riêng GPS trên bàn và điểm ngoài trời an toàn, ghi FIX/satellite/HDOP/age; kiểm tra lại cảm biến cũ sau nâng cấp.
3. Kiểm thử module voice riêng với audio manifest; ghi trạng thái phát và độ trễ; xác minh local alerts không bị chặn.
4. Kiểm thử LTE riêng trong môi trường được giám sát, xác nhận đường truyền và kết nối broker bảo mật; sau đó tích hợp NetworkManager/failover.
5. Thử nhận lệnh tiếng Việt và nguồn/pin khi có thiết bị phù hợp; đánh giá lỗi, nhiễu, tiêu thụ năng lượng dưới giám sát. Không yêu cầu người sử dụng tiếp xúc với nguy cơ.
6. Tích hợp nguyên mẫu cuối, kiểm thử bàn, vỏ và độ chắc chắn với người hướng dẫn. Tắt simulator khi đo thật, hoặc dùng device ID khác; data/source hiển thị đúng. Nếu module chưa đạt, disable feature và giữ baseline chức năng; ghi rõ blocker.

**Exit gate M9:** các chức năng thực tế chỉ PASS khi có log/ảnh/test; phần mềm đã build không thay thế chứng cứ phần cứng. Nguyên mẫu vẫn là thiết bị học tập, không tuyên bố an toàn sử dụng độc lập.

---

## 14. M10 — Kiểm thử tổng thể, số liệu, demo và báo cáo

### 14.1. Ma trận test tối thiểu

| ID | Ca thử | Kết quả mong muốn | Loại |
|---|---|---|---|
| B01 | V4 telemetry/event mẫu | Parse/lưu/API tương thích | Unit/E2E |
| B02 | V5 null và kiểu sai | Null đúng, invalid reject, consumer tiếp tục | Unit |
| B03 | topic/device mismatch | Reject, không ghi dữ liệu | Unit/E2E |
| S01 | Simulator gửi 60s | Online, telemetry thay đổi, đúng ID | E2E |
| S02 | Dừng simulator >15s | Offline/last seen đúng | E2E |
| S03 | GPS lost/last-known | Không tọa độ giả, đúng source/time | E2E |
| S04 | Out-of-order/duplicate telemetry | Không làm vị trí hiện tại lùi | Unit/E2E |
| L01 | GNSS good/stale/no fix | LocationManager đúng state | Unit/native |
| L02 | Wi-Fi provider fake success/fail | Source/accuracy/fallback đúng | Unit/E2E |
| G01 | Inside→outside→inside | 1 transition/alert, không spam | Unit/E2E |
| G02 | Ranh giới/accuracy/disabled | UNKNOWN/pending hoặc no alert đúng | Unit |
| A01 | SOS mới | 1 incident, STORED sau commit | E2E |
| A02 | SOS duplicate/concurrent | 1 incident, ACK lại, không push trùng | Integration |
| A03 | DB rollback/ACK mất | Không false STORED, retry cùng ID | Integration |
| A04 | Offline SOS rồi reconnect | Queue giữ event/snapshot, gửi lại | E2E |
| A05 | Caregiver ACK đúng quyền | ACK + command, trạng thái riêng | E2E |
| A06 | Duplicate/expired command | Không apply lặp hoặc lệnh hết hạn | Unit/E2E |
| A07 | Cancel và ACK | Không nhầm xác nhận với hủy | E2E |
| SEC01 | Không login/sai quyền | Reject REST/SSE/command | Integration |
| SEC02 | MQTT sai topic/credential | Broker ACL reject | Integration |
| SEC03 | CORS/token expired/logout | Policy đúng, token revoke | Integration |
| N01 | Fake FCM/Telegram | Outbox/recipient/notification test đúng | Unit/E2E |
| N02 | FCM lỗi/invalid token | Retry giới hạn/revoke đúng | Unit |
| N03 | FCM Android foreground/background/lock | Đo nhận thật, không claim force-stop | Physical phone |
| UI01 | Android/web responsive | Không tràn, loading/error/empty rõ | UI |
| UI02 | Map offline/last-known | Nhãn và timestamp chính xác | UI |
| UI03 | ACK trên App | Hiển thị server/caregiver/device riêng | UI/E2E |
| F01 | SafetyModule regression | Nút, tilt, cancel, queue giữ đúng | Native/bench |
| F02 | Voice priority/cooldown | Không block safety, no duplicate | Native/bench |
| F03 | Network failover mock | Backoff, resubscribe, queue | Native |
| H01 | GNSS ngoài trời/trong nhà | Thu số liệu thật, ghi hạn chế | Hardware |
| H02 | Wi-Fi/LTE failover thật | Đo reconnect/mất bản tin | Hardware |
| H03 | Voice playback/recognition | Đo độ trễ/tỷ lệ nhận | Hardware |
| D01 | Compose, backup/restore test DB | Khởi động và khôi phục không mất dữ liệu test | Integration |
| D02 | VPS + mạng ngoài (được phép) | API/FCM/SOS hoạt động độc lập laptop | Deployment |

Thêm test cụ thể theo bug phát hiện. `mvn test`, integration tests (PostgreSQL test container hoặc DB test riêng), Python tests, JS tests, firmware native test, Android build. Không test trên dữ liệu thật mặc định. Test runner phải trả exit code !=0 khi fail, lưu JSON/CSV, không in secret. Có thể thêm CI (GitHub Actions) chạy unit/build với fake providers, không cần secret; không tự push workflow nếu chưa được phép. Chạy lint/format phù hợp dự án, tránh chỉnh style hàng loạt code cũ.

### 14.2. Thực nghiệm định lượng (kế hoạch, không phải số liệu đã đo)

- GNSS: tối thiểu 50 mẫu mỗi điều kiện (ngoài trời, gần cửa, trong nhà) và 10 lần khởi động nếu khả thi. Đo FIX rate, TTFF, sai số Haversine với tọa độ tham chiếu đáng tin cậy, MAE/trung vị/P95; ghi phương pháp tham chiếu và sai số tham chiếu. Không dùng điện thoại làm ground truth tuyệt đối. So sánh baseline GNSS-only và V5 hybrid; tách source và môi trường.
- Wi-Fi positioning: 5–10 điểm đã biết, tỷ lệ có kết quả, accuracy provider và sai số thực riêng, thời gian phản hồi, chi phí/requests; ghi nếu thiếu provider hoặc không định vị được trong nhà.
- Network: 20 lần mất/chuyển mạng có kiểm soát, MQTT recovery time, event resend/dedup, telemetry gap; simulator network_type không phải đo 4G thật. Đo cả thất bại.
- SOS/FCM: 30 lần với test account/phone được phép; thời điểm local event, DB commit, push accepted, phone receipt, caregiver ACK, device ACK; median/P95 và tỷ lệ. Đồng bộ clock hoặc dùng cùng clock đo từng segment, ghi sai số; không gộp server accepted thành phone delivered.
- Voice: 10 lần mỗi sự kiện, độ trễ từ event đến playback, priority/interrupt/cooldown; recognition thử vài người có đồng ý, mức nhiễu, tỷ lệ đúng/nhầm/bỏ sót, không lưu audio nhạy cảm. Nếu không đạt, ghi hạn chế và giữ playback.
- Nguồn/vỏ: đo thời gian hoạt động và độ ổn định theo quy trình được người hướng dẫn xác nhận. Không dùng test nguy hiểm hoặc người thật ngã/đi qua chướng ngại. Pin chưa đo → UI null.

Công thức: `success_rate = success / total * 100%`; `MAE = sum(abs(error_i))/N`; `RMSE = sqrt(sum(error_i^2)/N)`; P95 theo phương pháp percentile ghi rõ; latency tính bằng timestamp tương thích. Tạo `tests/results/` hoặc thư mục evidence riêng, schema CSV có `test_id,run_id,device_id,is_simulated,scenario,timestamp_utc,expected,actual,pass,latency_ms,error_note` và trường chuyên biệt. Không commit GPS riêng tư. Biểu đồ bằng matplotlib hoặc công cụ hiện có; không sinh số liệu đẹp giả.

### 14.3. Demo cuối kỳ

1. Giới thiệu hai phiên bản giữa kỳ/cuối kỳ, phần cứng mới và App; nhấn mạnh nguyên mẫu.
2. App đăng nhập, hiển thị thiết bị thật đã cấp quyền, telemetry và GNSS; chỉ demo vị trí thực khi có FIX. Nếu mất FIX, hiển thị last-known/NONE trung thực.
3. Phát thông báo tiếng Việt từ trạng thái local; lệnh kiểm tra GPS/mạng nếu module tiếng Việt đạt.
4. Thử chuyển Wi-Fi sang LTE nếu H02 PASS; nếu chưa, dùng simulator và gắn nhãn SIMULATION, không nói là LTE thật.
5. Điện thoại khóa màn hình, kích hoạt SOS thử nghiệm → nhận FCM → mở chi tiết → xác nhận → gậy nhận command và phát clip đúng; tách bằng chứng server/phone/device.
6. Demo geofence bằng tọa độ tổng hợp có nhãn nếu chưa có ca thử thực; không sử dụng vị trí người khác không đồng ý.
7. Nếu VPS đã triển khai và được xác minh, tắt laptop phát triển để chứng minh độc lập. Nếu chỉ local, nói rõ.
8. Trình bày biểu đồ trước/sau, lỗi còn tồn tại và hướng cải tiến. Chuẩn bị video/log dự phòng, không dựng số liệu.

### 14.4. Tài liệu báo cáo (agent chuẩn bị khung + bằng chứng, không bịa kết quả)

- `docs/ARCHITECTURE_V5.md`: architecture, use case, sơ đồ component/deployment, block hardware, state machine, sequence SOS/ACK, location flow, geofence flow, ERD. Mermaid source có thể render; giữ sơ đồ giữa kỳ lịch sử.
- `docs/MQTT_CONTRACT_V5.md`, `docs/API_V5.md`, `docs/DATA_MODEL_V5.md`, `docs/SECURITY_PRIVACY.md`, `docs/DEPLOYMENT_RUNBOOK.md`, `docs/TEST_PLAN_V5.md`, `docs/DEMO_SCRIPT_V5.md`, `docs/IMPLEMENTATION_STATUS.md`.
- `docs/FINAL_REPORT_OUTLINE.md`: 6 chương, gợi ý 40–50 trang; chương 1 mục tiêu/hạn chế baseline (4), chương 2 lý thuyết (7–9), chương 3 phân tích thiết kế (10–12), chương 4 triển khai (10–13), chương 5 thực nghiệm (8–10), chương 6 kết luận/đóng góp (2). Không ép số trang nếu quy định thầy khác. Sơ đồ/hình minh chứng thay vì chèn code dài; trích nguồn kỹ thuật chính thức và version/date đã dùng.
- `docs/REUSE_MATRIX.md`: cột khối chức năng, baseline file/commit, giữ/sửa/mới, mô tả thay đổi, test/evidence, người thực hiện, trọng số nếu đã thống nhất. Tỷ lệ kế thừa = tổng trọng số khối kế thừa / tổng trọng số theo phương pháp được chấp nhận. Không tự gán % cho đẹp. Nêu đóng góp Giang/Tùng riêng.
- `docs/HANDOVER.md`: setup từ máy sạch, config mẫu, dev commands, APK thật nếu có, BOM, phiên bản, giới hạn, test summary, release notes, cách restore test DB, bước cần user làm. Không cung cấp credentials trong artifact.

---

## 15. Thứ tự thực thi khi chưa có linh kiện và phân công

| Giai đoạn | Giang (software) | Tùng (firmware/hardware) | Đầu ra |
|---|---|---|---|
| Tuần 1 / trước khi hàng về | M0, M1, M2; API/contract và Simulator | Audit firmware, kiểm kê board/BOM; chuẩn bị interface/mock test | Simulator → MQTT → DB/API, contract V5 |
| Tuần 2 | M3, M4, M5; bắt đầu M6 | M8 stable ID, queue, location/voice/network mock | SOS/ACK end-to-end test, auth, App dev |
| Tuần 3 | M6, M7 FCM fake/thật nếu được cấp, prod template | M9 từng module đã duyệt; voice, GNSS, LTE | APK nếu SDK đủ, phần cứng từng khối, cloud khi được phép |
| Tuần 4 | Tích hợp, fix regression, M10 báo cáo/slide | Tích hợp nguyên mẫu, thực nghiệm, minh chứng | Demo, số liệu, bàn giao |

Lịch 4 tuần là giả định vì deadline và ngân sách chưa xác nhận. Các milestone phần mềm chạy được trước; không chặn toàn bộ dự án vì chưa có LTE/voice/GNSS mới. Nếu thời gian ngắn, cắt P2 và P1 chưa ổn định trước, giữ P0 và bằng chứng. Công việc có thể song song nhưng không merge mù quáng; thống nhất contract trước.

### 15.1. Quy ước Git

- Nhánh final/connect-pro riêng, commit nhỏ theo mục: `fix: preserve baseline startup`, `feat: add v5 mqtt contract`, `feat: add virtual cane simulator`, `feat: persist sos acknowledgments`, `feat: add android mobile client`, `test: ...`, `docs: ...`. Không commit file build/secret/log cá nhân.
- Trước commit: `git diff --stat`, `git diff --check`, test liên quan, kiểm tra gitignore/secret. Không push nếu chưa được phép. Nếu dùng coding agent trong repo local, ưu tiên sửa local và báo diff/test.
- Không tự tạo branch remote hoặc PR khi user chỉ yêu cầu code. Không merge vào nhánh của nhóm khác.

---

## 16. Chỉ dẫn cuối cùng cho coding agent — cách trả kết quả

**Bắt đầu ngay với M0 → M1 → M2, sau đó thực hiện M3–M8 theo phụ thuộc.** Nếu môi trường cho phép, tiếp tục toàn bộ phần mềm thay vì chỉ trả lời “đây là kế hoạch”. Không hỏi lại các thông tin đã có; khi thiếu phần cứng/credential, tạo adapter/mock và ghi rõ blocker, thực hiện phần còn lại. Chỉ yêu cầu user cung cấp thông tin thật sự không thể tự kiểm tra (ví dụ model board thực tế, Android SDK chưa có, quyền VPS, test Firebase, consent). Không tự điền secrets hoặc giả kết quả.

Sau mỗi milestone, cập nhật `docs/IMPLEMENTATION_STATUS.md` theo mẫu:

```text
Milestone: Mx - ...
Status: PASS / PARTIAL / BLOCKED / NOT RUN
Changed files:
- ...
Tests executed:
- exact command -> result (pass/fail/count)
Evidence:
- path/log/commit SHA (no secret)
Outstanding issues:
- ...
Next step:
- ...
```

Kết thúc lượt thực thi, báo ngắn gọn: (1) nhánh/SHA thực tế; (2) file tạo/sửa; (3) chức năng đã chạy, chưa chạy; (4) lệnh để user tái hiện; (5) test summary; (6) blocker/hardware/credential cần cung cấp; (7) việc tiếp theo. Không nói “đã hoàn thành A–Z” khi mới scaffold. Không cam kết làm việc nền hoặc thời gian giao sau.

### Definition of Done toàn dự án

- [ ] Baseline giữa kỳ còn nguyên, nhánh final riêng, không mất DB/dữ liệu.
- [ ] Contract MQTT V5 và API có schema, fixtures và tương thích V4.
- [ ] Simulator độc lập, MQTT thật, UI/CLI, offline/ACK, test dữ liệu riêng.
- [ ] Backend location, status, history, geofence, SOS/ACK/outbox có test.
- [ ] Auth/ACL/TLS/HTTPS và privacy phù hợp trước khi mở Internet.
- [ ] Android app build APK, kết nối Backend, thông báo/trạng thái đúng, có test điện thoại thật.
- [ ] FCM nhận thật trên điện thoại test nếu credentials/permission có; không coi fake là thật.
- [ ] VPS độc lập laptop nếu được cấp tài nguyên và đã kiểm thử; có backup/restore runbook.
- [ ] Firmware baseline regression pass, stable event_id, offline queue, non-blocking voice/network/location.
- [ ] DFPlayer phát tiếng Việt thực tế, caregiver ACK phản hồi trên gậy, giữ cảnh báo local.
- [ ] LTE/Wi-Fi positioning/voice recognition/pin theo P1 nếu được xác minh; tính năng chưa đạt ghi giới hạn.
- [ ] Nguyên mẫu được kiểm tra kỹ thuật, demo an toàn, số liệu thật tách mô phỏng/phần cứng.
- [ ] Báo cáo, sơ đồ, tài liệu chạy, ma trận kế thừa, bằng chứng và phân công hoàn chỉnh.

### Nguồn tài liệu kỹ thuật để agent đối chiếu trước khi triển khai

- Repository/commit và kế hoạch nhóm 14.1 ở mục 0.2.
- Spring Boot/Spring Security/Spring Integration: https://spring.io/projects/spring-boot ; https://spring.io/projects/spring-security ; https://spring.io/projects/spring-integration
- PostgreSQL: https://www.postgresql.org/docs/ ; Flyway: https://documentation.red-gate.com/fd
- MQTT: https://mqtt.org/ ; Mosquitto: https://mosquitto.org/documentation/ ; Paho Python: https://eclipse.dev/paho/files/paho.mqtt.python/html/
- Capacitor: https://capacitorjs.com/docs ; Android: https://developer.android.com/ ; Leaflet: https://leafletjs.com/reference.html
- Firebase FCM: https://firebase.google.com/docs/cloud-messaging ; Google Geolocation: https://developers.google.com/maps/documentation/geolocation/overview
- ESP32: https://docs.espressif.com/ ; PlatformIO: https://docs.platformio.org/ ; DFRobot: https://wiki.dfrobot.com/ ; GNSS/LTE: datasheet chính thức của model được chọn.
- Docker Compose: https://docs.docker.com/compose/

Các URL trên là tài liệu tham khảo để kiểm tra phiên bản khi triển khai, không phải xác nhận module/SDK đã thử nghiệm. Đặc tả dựa trên code đã kiểm tra ở commit baseline và log người dùng; không phải kết quả kiểm thử của code mới.

**END OF IMPLEMENTATION SPECIFICATION**
