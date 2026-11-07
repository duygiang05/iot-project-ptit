# SMART CANE V3 — NHIỆM VỤ TÍCH HỢP ESP32 THẬT → MQTT → BACKEND → WEB

> **Dành cho AI coding agent trong VS Code.** Đọc hết tài liệu, tự kiểm tra repository và triển khai code, build, test; không yêu cầu người dùng sửa code thủ công. Làm việc trong repo `https://github.com/duygiang05/iot-project-ptit`, ưu tiên code trên ổ đĩa đang mở hơn mô tả cũ trong tài liệu. Ngôn ngữ báo cáo: tiếng Việt.
>
> **Lưu ý:** Agent có thể chỉnh code, kiểm thử tự động và đưa lệnh; nhưng các phép thử vật lý (khoảng cách, bấm SOS, rút Wi-Fi), xác thực kết quả trên thiết bị và cài đặt bí mật/mạng nội bộ cần chủ sở hữu thực hiện hoặc phê duyệt.

## 0. Mục tiêu và phạm vi

Chuyển từ demo giả lập sang hệ thống **dùng cảm biến thật** theo luồng:

`ESP32 (cảm biến thật + còi/SOS) → Wi-Fi 2.4 GHz → Mosquitto MQTT → Spring Boot → PostgreSQL → REST/SSE → Web dashboard`.

- **KHÔNG viết lại backend** khi backend hiện có đã hỗ trợ MQTT, lưu DB, REST/SSE.
- **KHÔNG thay đổi cách mắc dây** hay GPIO của phần cứng đã chạy ổn.
- **KHÔNG thay thế Smart Cane V2 đã test**; lưu làm checkpoint, dùng nó làm nguồn sự thật cho **logic cảnh báo và nút SOS**.
- Ưu tiên sửa `firmware/` (PlatformIO) làm bản tích hợp chính thức; `arduino/SmartCane_G06/` là nhánh code demo MQTT cũ, không trở thành hai entrypoint song song cùng phát dữ liệu. Ghi rõ đường nạp dùng cho thiết bị thật.
- Điểm kết thúc: dữ liệu thay đổi khi đưa vật cản đến gần, được nhận đúng qua broker, lưu DB, và hiển thị trên Web; sự kiện SOS/báo ngã/hủy báo chạy hết luồng.
- GPS, động cơ rung, pin **chưa nối ổn định**: không yêu cầu kết nối phần cứng; `latitude`, `longitude`, `battery_voltage` là `null`, `gps_valid=false`; không giả tạo vị trí PTIT hay điện áp trên màn hình LIVE.

## 1. Khảo sát repo và lập kế hoạch thay đổi trước khi edit

1. Chạy `git status`, đọc README và kiểm tra cấu trúc thực tế; không ghi đè công việc chưa commit của thành viên khác.
2. Kiểm tra các file trọng yếu:
   - `firmware/tests/SmartCane_V2.ino`: phiên bản test vật lý đã chốt.
   - `firmware/src/main.cpp`, `firmware/include/PinConfig.h`, `firmware/include/TelemetryData.h`, `firmware/include/SafetyModule.h`, `firmware/src/SafetyModule.cpp`, `firmware/include/EnvironmentModule.h`, `firmware/src/EnvironmentModule.cpp`, `firmware/platformio.ini`.
   - `arduino/SmartCane_G06/SmartCane_G06.ino`: skeleton Wi-Fi/MQTT cũ.
   - `backend/src/main/java/vn/edu/ptit/smartcane/config/MqttConfig.java`.
   - `backend/src/main/java/vn/edu/ptit/smartcane/service/MessageService.java`.
   - `backend/src/main/java/vn/edu/ptit/smartcane/api/ReadApi.java`, `backend/src/main/java/vn/edu/ptit/smartcane/realtime/RealtimeApi.java` và các record/repository.
   - `frontend/app.js`, `frontend/index.html`, `frontend/mock.js`.
   - `infra/compose.yaml`, `infra/mosquitto.conf`, `.env.example`, `.gitignore`, `docs/MQTT_CONTRACT.md`, `docs/G06_RUNBOOK.md`.
3. Ghi ngắn gọn hiện trạng, liệt kê files sẽ sửa, giải thích nguyên nhân. Nếu có khác biệt so với tài liệu này, ưu tiên **repo tại thời điểm xử lý**.
4. Làm việc trên nhánh mới, ví dụ `feat/esp32-live-telemetry`, nếu không có thay đổi chưa commit cản trở. **Không tự push/merge vào `main`** nếu chưa được người dùng cho phép.

### Các lỗi/điểm lệch đã được phát hiện khi khảo sát phiên bản repo trước

- `firmware/src/main.cpp` và `arduino/SmartCane_G06/SmartCane_G06.ino` có `readTelemetry()` tăng `distanceCm` giả theo `seq`.
- `firmware/include/TelemetryData.h` có default giả như `distanceCm=45.0f`, `lightLevel=1200`.
- `firmware/src/SafetyModule.cpp` sử dụng logic ngã/3 giây SOS cũ, không trùng bản V2 đã test.
- `EnvironmentModule.cpp` tham chiếu `Pin::LDR_ADC` trong khi pinout ghi `Pin::LDR_DO = 34` (LDR 3 chân DO: digital, **không phải ADC**); cần sửa đúng chuẩn module/hardware trước khi dùng.
- `frontend/app.js` polling `${targetUrl}/api/v1/telemetry`, nhưng backend đọc ở `/api/devices/cane-01/telemetry/latest`; backend có SSE `/api/devices/cane-01/stream`, **không có WebSocket như giả định frontend**.
- Frontend khởi tạo state với GPS, pin, ADC, trạng thái online **giả** và nhiều đoạn `.toFixed()` trên trường số; cần xử lý `null` trước khi dùng LIVE.
- `docs/G06_RUNBOOK.md` có lệnh copy `WifiSecrets.example.h`, nhưng file này có thể không tồn tại; agent phải kiểm tra thực tế và bổ sung file mẫu an toàn nếu thiếu.

## 2. Giữ nguyên logic nghiệp vụ Smart Cane V2 (bắt buộc)

**GPIO đã kiểm tra trên breadboard, không đổi:**

| Thành phần | Chân ESP32 |
|---|---|
| HC-SR04 phía trước TRIG / ECHO | GPIO25 / GPIO26 |
| HC-SR04 hướng xuống TRIG / ECHO | GPIO18 / GPIO19 |
| MPU6050 SDA / SCL | GPIO21 / GPIO22 |
| Nút SOS | GPIO13 (`INPUT_PULLUP`, LOW = nhấn) |
| Còi buzzer qua S8050 | GPIO14 |
| Water Sensor analog | GPIO35 |
| LDR digital DO | GPIO34 |
| LED | GPIO32 |
| GPS | GPIO16/17, chưa dùng |
| Motor rung | GPIO27, chưa dùng |

**Logic phải giữ:**

1. HC-SR04 trước đo hợp lệ **dưới 50 cm** → còi kêu **1 giây, ngắt 1 giây**.
2. HC-SR04 dưới đo hợp lệ **trên 25 cm** → còi kêu **1 giây, ngắt 1 giây**. **Không hiệu chỉnh baseline** hoặc ngưỡng động. `-1`/timeout là **không xác định**, không tự coi là hố; ghi log/hiển thị UNKNOWN nếu phù hợp.
3. MPU6050: **gậy nghiêng ≥65° liên tục ≥2 giây** → còi **kêu liên tục**. Đây chỉ là *gậy nghiêng/đổ nghi ngờ*, **không khẳng định người bị ngã**.
4. Trong trạng thái báo ngã, **nhấn SOS ngắn một lần** → tắt báo ngã. Không tái kích hoạt khi gậy vẫn nghiêng; chỉ cho phép phát hiện lần mới khi gậy đã về tư thế thẳng (V2 dùng dưới 45° để reset chốt).
5. **Nhấn giữ SOS 5 giây** → trạng thái cứu hộ, còi kêu liên tục; **nhấn ngắn lần sau** → hủy cứu hộ. Debounce ~40ms. Tránh nhầm một lần thả nút sau giữ 5 giây thành hành động hủy ngay lập tức.
6. Khi không còn cảnh báo khẩn cấp, nếu cảm biến khoảng cách vẫn nằm trong ngưỡng, còi được phép trở về nhịp **1 giây ON / 1 giây OFF** (nhấn ngắn chỉ tắt cảnh báo liên tục, không tắt cảnh báo vật cản).
7. LDR DO điều khiển LED theo logic đã test: mức DO `HIGH` tương ứng bật LED ở bản V2; có thể đặt hằng cấu hình nếu module đảo mức, nhưng mặc định giữ HIGH.
8. Water Sensor đọc **ADC thô** để hiển thị. Không tự suy ra `water_detected=true` chỉ từ một số đo không được hiệu chuẩn; trước khi xác nhận ngưỡng, gửi `water_detected=null` nếu hợp đồng chấp nhận, hoặc chỉ đặt cờ khi có ngưỡng được người dùng chốt, ghi rõ trong docs.
9. Bảo toàn phản ứng **tại chỗ** khi Wi-Fi/MQTT mất; không để thao tác reconnect blocking dài làm còi hoặc nút SOS mất đáp ứng. Ưu tiên state machine/nonblocking (hoặc timeout chặt và đo độ trễ).

**Lưu ý thiết bị:** hai chân ECHO 5V của HC-SR04 **phải đi qua chia áp** trước ESP32 (đã mắc ở phần cứng); code không thay đổi yêu cầu này. Buzzer là mạch bật/tắt qua transistor, giữ `digitalWrite(HIGH/LOW)` theo V2, **không dùng `tone()` nếu làm thay đổi kiểu hoạt động của buzzer active**.

## 3. Tích hợp firmware thật vào MQTT

1. Dùng `firmware/src/main.cpp` làm entrypoint duy nhất cho build PlatformIO; tái sử dụng các module hiện có nếu phù hợp, refactor tối thiểu và test được.
2. Xóa hoàn toàn `seq` / công thức giả trong `readTelemetry`; lấy số đo thật từ HC-SR04, Water ADC, LDR, LED. Đo DOWN cho logic cục bộ; nếu muốn lưu DOWN trong DB/Web, cần **mở rộng contract/backend/frontend đồng bộ**, không tự thêm field vào JSON rồi cho rằng đã được lưu.
3. Đọc ultrasonic không làm hai đầu phát giao thoa; dùng timeout hợp lý; đọc sai/timeout biểu diễn `null` ở MQTT `distance_cm` (backend hiện chấp nhận optional double), tuyệt đối không gửi số âm `-1` vào JSON contract hiện tại.
4. Payload telemetry tương thích code backend hiện tại, ví dụ cấu trúc:
   ```json
   {"device_id":"cane-01","distance_cm":35.4,"latitude":null,"longitude":null,"gps_valid":false,"water_detected":null,"light_level":1,"led_on":true,"battery_voltage":null}
   ```
   **Đây là ví dụ, không phải kết quả đo.** Với LDR DO, `light_level` là mức logic **0 hoặc 1**, **không phải ADC 0–4095**. Dashboard cần hiển thị thành digital status, không vẽ như ADC giả.
5. Telemetry topic `smartcane/cane-01/telemetry`, khoảng **1–5 giây** (mặc định có thể giữ 5s), QoS 0, retained false.
6. Event topic `smartcane/cane-01/events`, QoS 1, retained false. Dùng event hiện backend chấp nhận: `SOS`, `CANE_FALL_SUSPECTED`, `CANE_FALL_ALERT`, `CANCEL`. **Không được thay tên event mà không cập nhật backend và tests.** Đề xuất map rõ `SOS` khi nhấn giữ 5s, `CANE_FALL_ALERT` khi phát hiện gậy đổ theo V2, `CANCEL` khi tắt cảnh báo tương ứng; nếu muốn thêm trạng thái nghi ngờ cần xác định lại ý nghĩa và luồng notification. Chỉ gửi event khi **chuyển trạng thái**, không spam mỗi vòng loop.
7. `event_id` phải duy nhất đủ tốt **kể cả sau reboot**, tránh các giá trị dễ trùng nếu chỉ dựa trên counter reset. Cần xử lý QoS1 retry/dup đúng cách, ghi hạn chế offline nếu chưa có durable queue; ưu tiên hàng đợi sự kiện dung lượng giới hạn trong RAM để giảm nguy cơ mất sự kiện khi mạng chập chờn, nhưng **không được hứa chắc sẽ gửi SOS nếu offline**.
8. MQTT status topic `smartcane/cane-01/status`: `online` retained và Last Will `offline`, như code đang có; kiểm tra lifecycle. Phân biệt status dựa trên MQTT LWT với REST status dựa trên telemetry freshness.
9. Cấu hình riêng `firmware/include/WifiSecrets.h` với `WIFI_SSID`, `WIFI_PASSWORD`, `MQTT_HOST`, `MQTT_PORT` (và auth nếu cần); cung cấp `WifiSecrets.example.h` không có bí mật; thêm ignore. **Không tự điền mật khẩu hoặc đoán IP**, yêu cầu người dùng cung cấp/tự điền ở local. ESP32 và máy chạy broker cần ở cùng mạng truy cập được (2.4 GHz phù hợp ESP32).
10. Kiểm tra bộ nhớ buffer JSON, không overflow, kiểm thử biên trường `null`, reconnect, sensor timeout. Nếu thay thư viện MQTT, cập nhật `platformio.ini` rõ ràng và tránh khai báo dư.

## 4. Backend / Infra: dùng code hiện có, chỉ sửa lỗi cần thiết

- Broker Mosquitto Docker `1883` từ ESP32 phải truy cập được qua IPv4 LAN của Windows, không dùng `localhost` từ ESP32. `infra/compose.yaml` nên bind `1883:1883` cho **DEV trusted LAN**, giữ PostgreSQL chỉ bind `127.0.0.1:5433:5432`.
- `infra/mosquitto.conf` đang `allow_anonymous true`; ghi rõ **chỉ dùng mạng tin cậy, không mở router port-forward 1883 ra Internet**. Không đưa config này vào production.
- Backend Spring Boot port **8081**, PostgreSQL **5433** host, MQTT broker **1883**.
- Backend đã subscribe MQTT, parse JSON, lưu `TelemetryRecord`, `IncidentRecord`, cung cấp:
  - `GET /api/devices/cane-01/telemetry/latest`
  - `GET /api/devices/cane-01/telemetry?from=...&to=...&limit=...`
  - `GET /api/devices/cane-01/incidents?limit=20`
  - `GET /api/devices/cane-01/status`
  - `GET /api/devices/cane-01/stream` (SSE)
- Kiểm tra `MessageService` và model đúng với JSON phát ra; trường không đo được phải được chấp nhận là `null`. Đừng đẩy dữ liệu mẫu vào DB làm lẫn với live.
- Kiểm tra cách hoạt động notification Telegram: backend gửi khi nhận `SOS` hoặc `CANE_FALL_ALERT`, không gửi lại từ frontend. `CANCEL` cần lưu và hiển thị đúng, không tạo thông báo cứu hộ vô hạn.
- Backend có thể giữ `received_at` từ server khi ESP32 không đồng bộ giờ; **không tạo timestamp UTC giả**.
- CORS hiện cho phép `localhost:5500` / `127.0.0.1:5500`, chỉ mở thêm nguồn thực sự cần thiết; không wildcard vô điều kiện.
- **Không thay schema chung nếu chưa có tests và cập nhật docs đồng bộ**. Nếu thêm DOWN/TILT/Water ADC vào DB, thêm migration / model / endpoint / tests / frontend và ghi rõ thay đổi hợp đồng.

## 5. Frontend: LIVE khác MOCK, đọc đúng REST/SSE

1. Giữ nguyên thiết kế frontend của nhóm, không tái tạo giao diện.
2. Sửa endpoint REST đang sai (`/api/v1/telemetry`) thành `/api/devices/cane-01/telemetry/latest`; cân nhắc dùng `EventSource` đến `/api/devices/cane-01/stream` làm realtime và REST làm initial load/fallback. **Backend hỗ trợ SSE, không phải WebSocket**; không báo "connected" khi chưa có kết nối/HTTP thành công.
3. Tách **LIVE** và **SIMULATION** rõ ràng. Khi bật LIVE: tắt jitter `Math.random()`/slider/scenario làm thay đổi state live, không tự động fallback sang mock rồi vẫn gắn nhãn realtime. Khi mất mạng: hiện offline/stale, giữ last valid measurement và thời điểm nhận cuối.
4. Lấy `online` từ `/api/devices/cane-01/status` hoặc tính theo thời điểm telemetry; tuyệt đối không đặt mặc định online=true trước khi backend phản hồi.
5. Backend field có thể snake_case / Java camelCase tùy JSON trả về; inspect API thực tế và mapping cho chính xác, đặc biệt `deviceId` vs `device_id`, `distanceCm` vs `distance_cm`, `receivedAt` vs `timestamp`, `gpsValid` vs `gps_valid`.
6. **GPS chưa gắn:** giao diện LIVE không hiển thị tọa độ PTIT giả, không marker/vệt di chuyển giả; hiển thị “Chưa có tín hiệu GPS”. Kiểm tra mọi chỗ `.toFixed()`/map center với `null` để tránh crash. Demo map PTIT chỉ tồn tại trong SIMULATION.
7. **Battery chưa đo:** hiển thị “Chưa kết nối” / `--`, không hiển thị 4.12V, 94% giả trong LIVE.
8. **LDR DO là 0/1**, đổi nhãn UI từ “ADC ánh sáng 0–4095” sang mức digital tương ứng khi LIVE; không lấy dữ liệu mẫu 2850 trong LIVE.
9. Water ADC chưa có trong schema backend hiện tại: hoặc mở rộng đồng bộ như mục 4, hoặc hiển thị “Chưa có dữ liệu” trên LIVE; không giữ giá trị 340 giả. `water_detected` nếu chưa hiệu chuẩn là “Chưa xác định”, không hiển thị “khô ráo” như một khẳng định.
10. SOS/FALL được truyền qua **events**, không phải trường `sos`/`fall_alert` trong telemetry hiện tại. Load lịch sử incidents từ REST và subscribe SSE event `incident`; xử lý `SOS`, `CANE_FALL_ALERT`, `CANCEL` để cập nhật banner. Xác nhận hình dạng SSE `event.data` từ `RealtimeHub` rồi mới code.
11. Dùng timestamp server để chống stale. Không nói “đã gửi Telegram” nếu không có tín hiệu backend xác nhận; thay bằng “Đã ghi nhận cảnh báo trên hệ thống” nếu phù hợp.
12. Sửa văn bản UI không đúng logic V2 (ngưỡng trước là **50 cm**, không phải phân mức rung 50–150cm; motor hiện chưa gắn; còi 1s ON/1s OFF). Trạng thái ngã là **gậy nghiêng/đổ nghi ngờ**, không khẳng định người ngã.

## 6. Kiểm thử tự động bắt buộc

**Firmware**
- `pio run -d firmware` (hoặc chạy bằng PlatformIO IDE/CLI nếu `pio` không nằm trong PATH).
- Test/đánh giá logic debounce SOS, giữ 5s, thả rồi nhấn ngắn để hủy; fall latch/reset, ưu tiên còi liên tục, không tự huỷ khi thả nút giữ.
- Test ESP32 thiếu Wi-Fi/broker vẫn đọc cảm biến và điều khiển còi/SOS cục bộ.

**Backend**
- Từ `backend/`: `mvn test` (hoặc `./mvnw` nếu repo có wrapper).
- Test parser telemetry: valid/null/timeout, topic match, reject invalid payload.
- Test event `SOS`, `CANE_FALL_ALERT`, `CANCEL`, dedupe `event_id`, persistence, mapping realtime.

**Frontend**
- Test thủ công/mock API hoặc script có cấu hình: LIVE phản ánh dữ liệu thật, null không crash, stale/offline không biến thành fake GPS/telemetry.
- Chứng minh endpoint trong code khớp backend, EventSource nhận đúng kiểu event nếu dùng SSE.

**Yêu cầu không được fake test result**: Nếu thiếu Docker/ESP32/Wi-Fi/credential/PlatformIO, chỉ báo `BLOCKED` và hướng dẫn chạy, không tuyên bố PASS.

## 7. Test end-to-end trên máy người dùng (Windows PowerShell)

> Các lệnh dưới đây là định hướng; agent phải đối chiếu config thật, tự chỉnh lệnh tương ứng. Chỉ hỏi người dùng khi cần secret, thao tác vật lý, hoặc quyền mở firewall. **Không hiện mật khẩu ra log**.

```powershell
# Từ root repo — KHÔNG ghi đè .env đã tồn tại
if (!(Test-Path .env)) { Copy-Item .env.example .env }
# Người dùng tự thay POSTGRES_PASSWORD trong .env

docker compose --env-file .env -f infra/compose.yaml up -d
docker compose --env-file .env -f infra/compose.yaml ps

# Thiết lập DB_PASSWORD từ mật khẩu .env (không hardcode/commit)
cd backend
mvn test
mvn spring-boot:run
```

Ở Terminal khác:

```powershell
# Kiểm tra API backend
Invoke-RestMethod http://localhost:8081/api/devices/cane-01/status

# Kiểm tra subscriber MQTT từ container
# Chạy khi mosquitto đang hoạt động
docker compose --env-file .env -f infra/compose.yaml exec -T mosquitto mosquitto_sub -h localhost -p 1883 -t 'smartcane/cane-01/#' -v

# Khi ESP32 đã kết nối thật:
Invoke-RestMethod http://localhost:8081/api/devices/cane-01/telemetry/latest
Invoke-RestMethod 'http://localhost:8081/api/devices/cane-01/incidents?limit=20'

# Chạy giao diện
python -m http.server 5500 -d frontend
```

Tìm IP Windows bằng `ipconfig`, đặt `MQTT_HOST` trong `WifiSecrets.h` thành IP Wi-Fi LAN Windows, không đặt `127.0.0.1`; nếu firewall chặn, xin phép người dùng trước khi thay rule. Đảm bảo broker không mở Internet.

**Kịch bản nghiệm thu E2E:**

1. MQTT bắt được telemetry mới, `distance_cm` thay đổi theo HC-SR04 **thật**.
2. PostgreSQL lưu telemetry với `received_at` mới, API `/latest` trả chính dữ liệu vừa gửi.
3. Frontend LIVE hiển thị khoảng cách thật, không tự dao động từ `Math.random()`, không gắn GPS/pin giả.
4. Đưa vật cản trước dưới 50cm → còi 1s ON / 1s OFF; đưa xuống mặt xa hơn 25cm → còi như vậy; nếu hai điều kiện không còn → còi im.
5. Nghiêng gậy ≥65° trong ≥2s → còi liên tục; bấm SOS ngắn → dừng báo ngã, event CANCEL ghi nhận; đặt gậy thẳng lại để reset chốt.
6. Giữ SOS 5s → còi liên tục + event SOS; thả rồi nhấn ngắn → tắt + event CANCEL; backend ghi DB, dashboard cập nhật.
7. Ngắt/reconnect Wi-Fi/broker → còi/SOS cục bộ vẫn chạy; MQTT kết nối lại. Nếu có event offline, nêu rõ có được queue hay không và bảo đảm mức nào.
8. `GPS=null`, battery=`null` hiển thị đúng trạng thái chưa sẵn sàng; không lỗi JavaScript/NullPointerException.

**Cảnh báo an toàn:** Chỉ demo cảm biến xuống trên mặt bàn/giả lập độ cao, **không thử tại mép hố/cầu thang thật**. Đây chưa phải thiết bị trợ giúp di chuyển đã được xác nhận an toàn.

## 8. Deliverables phải bàn giao

1. Các commit/changes code có thể build trong repo, giữ `firmware/tests/SmartCane_V2.ino` nguyên vẹn.
2. `WifiSecrets.example.h` và `.gitignore` phù hợp, không lộ password/token.
3. Docs `docs/MQTT_CONTRACT.md` và hướng dẫn `docs/G06_RUNBOOK.md` cập nhật đúng cách chạy thực tế; thêm ghi chú mapping sensor/API/DB/frontend nếu có thay đổi schema.
4. Test tự động và checklist E2E; kết quả có bằng chứng log cụ thể, hoặc `BLOCKED` kèm lý do.
5. Báo cáo cuối ngắn bằng tiếng Việt gồm:
   - File đã sửa và lý do.
   - Lệnh build/test đã chạy và kết quả PASS/FAIL/BLOCKED.
   - Phần đã gửi dữ liệu thật, phần còn giả/không có sensor.
   - Các thao tác người dùng cần làm trên ESP32/Wi-Fi (nếu có).
   - `git status`, tên branch, commit hash (nếu commit); **không tự push main**.

## 9. Ưu tiên triển khai để có kết quả nhanh

- **P0:** Giữ local Smart Cane V2 ổn; build thành công; phát **khoảng cách HC-SR04 thật** qua MQTT → PostgreSQL → REST `/latest`.
- **P1:** Sự kiện SOS/FALL/CANCEL thật; sửa Web nhận telemetry/event LIVE, xử lý null đúng.
- **P2:** Water/LDR hiển thị đúng semantics; SSE/reconnect; cải thiện test/docs, latency/queue.
- **P3 (sau sprint này):** GPS, motor rung, nguồn pin/voltage, triển khai Internet/public broker có auth/TLS, giám sát lâu dài.

**Hãy bắt đầu làm ngay từ repo đang mở, triển khai P0 → P1 → P2 trong khả năng môi trường, tự sửa và tự test code. Chỉ dừng để hỏi những thông tin không thể tự biết (Wi-Fi password, IP thật, phần cứng hoặc quyền truy cập). Không tự ý bịa kết quả chạy trên ESP32 hoặc tự gắn nhãn dữ liệu giả là LIVE.**
