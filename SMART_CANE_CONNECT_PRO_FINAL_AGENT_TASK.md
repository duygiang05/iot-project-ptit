# SMART CANE CONNECT PRO — NHIỆM VỤ HOÀN THIỆN CUỐI KỲ (TIẾP NỐI V5)

> **Đọc toàn bộ file này trước khi thực hiện. Đây là chỉ thị triển khai cho coding agent, không phải báo cáo kết quả đã nghiệm thu.**
> Ngày lập: 06/12/2026. Nhóm 14.1 — Giang và Tùng. Phiên bản nguyên mẫu học tập.

## 0. Bối cảnh, quyết định mới và mục tiêu duy nhất

- Repo: `https://github.com/duygiang05/iot-project-ptit/tree/final/connect-pro`.
- Workspace Windows hiện tại: `D:\IOT-PROJECT`.
- Nhánh: `final/connect-pro`; commit đã được người dùng xác nhận tại máy: `922dd84c` (`922dd84cab02f43d9effe0a464a6a81c7122e5a5`, `done app, wait hardware`). `git status` sạch, đồng bộ remote. **Không clone lại**, không pull/checkout nhánh khác nếu không có lý do và không ghi đè tiến độ.
- Agent trước đã triển khai V5 backend, simulator, Android App, auth, geofence, event ACK, command ACK, outbox và mock firmware. File master plan cũ: `SMART_CANE_CONNECT_PRO_AGENT_MASTER_PLAN.md`. File này **thay thế các yêu cầu còn lại mâu thuẫn với phạm vi mới**, không thay thế code và tính năng đã chạy.
- Người dùng xác nhận vẫn còn **đầy đủ linh kiện giữa kỳ**, không mua được bất kỳ linh kiện mới nào. Chưa có kết quả kiểm kê phiên bản board/điện áp/nguồn và chưa chạy kiểm thử phần cứng V5. Thời gian còn lại khoảng 1,5–2 ngày tại thời điểm lập kế hoạch.
- **Bỏ hoàn toàn yêu cầu mua/tích hợp LTE A7670/A7680/SIM7600, SIM riêng, DFPlayer, DF2301Q, GPS mới, module pin, BLE beacon, UWB.** Không tạo driver giả rồi báo hoàn thành; không có BOM mua mới. Không yêu cầu người dùng mua thêm linh kiện để đạt P0.
- Internet: ESP32 kết nối hotspot điện thoại 2.4 GHz hoặc Wi-Fi được phép; laptop cùng mạng chạy broker/backend/DB. Android dùng ADB reverse trong demo local đã có, không bắt buộc VPS. Tính năng điện thoại đọc thông báo và nhận diện câu lệnh (nếu khả thi) thay thế giọng nói trực tiếp trên gậy.
- Định vị: giữ NEO-6M ngoài trời. Khi không có GNSS mới, cho phép vị trí tham chiếu do **điện thoại đang đi cùng gậy** chủ động chia sẻ. Không giả danh GPS của gậy, không mặc định vị trí điện thoại người giám sát ở xa. Định vị Wi-Fi độc lập từ ESP32 chỉ làm thêm nếu có provider phù hợp, đủ thời gian và kiểm thử được; không tuyên bố có khi chưa thực hiện.
- Tên đề tài điều chỉnh đề xuất: **Xây dựng hệ thống gậy thông minh IoT tích hợp định vị đa nguồn, quản lý vùng an toàn và giám sát từ xa thông qua ứng dụng di động**. Người dùng/giảng viên quyết định tên và chấp thuận phạm vi cuối cùng; agent không tự khẳng định đã được duyệt.
- Mục tiêu: hoàn thiện một nguyên mẫu thật dùng linh kiện cũ, với đường truyền gậy → MQTT → Spring Boot → PostgreSQL → App; chiều ngược lại ACK của người thân → backend → firmware; định vị rõ nguồn và độ mới; giữ chức năng cảnh báo tại chỗ độc lập với mạng. Chỉ claim kết quả có bằng chứng.

### 0.1. Nguyên tắc thực hiện bắt buộc

1. Thực thi trực tiếp các thay đổi và test có thể làm trên workspace, không chỉ xuất một kế hoạch rồi dừng. Đọc code trước khi sửa, dùng cấu trúc có sẵn, tránh rewrite. Ưu tiên thay đổi nhỏ, dễ hồi quy, dễ giải thích khi vấn đáp.
2. Không tự clone, không force push, không reset hard, không clean/stash thay đổi của người dùng, không xóa DB, volume Docker, NVS, SDK cache. Không chạy `docker compose down -v`. Không push nếu chưa được yêu cầu. Không gửi/ghi token, mật khẩu, private key, GPS cá nhân vào Git, báo cáo hoặc log.
3. Không tự áp dụng migration trên DB gốc `smartcane`. Dùng DB test riêng, backup/restore và kiểm tra schema trước. Không thay cấu hình local đang hoạt động mà không lưu cách khôi phục.
4. Tách SIM và REAL bằng registry/grant; không đổi nhãn simulator thành REAL để giả kết quả. Không bật push thật cho event mô phỏng; dùng test device và người nhận tự nguyện. Không thêm endpoint ẩn danh, không tắt auth/CORS/TLS để qua test.
5. Prototype không phải thiết bị trợ năng đã thẩm định và không thay thế phương tiện liên hệ khẩn cấp. Kiểm thử thực tế trên bàn với người phụ trách/giảng viên/kỹ thuật viên giám sát. Không thử ngã thật, đi bịt mắt, xuống đường, hay tình huống nguy hiểm. Không tự thiết kế nguồn/pin, không đổi dây/chân/điện áp khi chưa có xác nhận tương thích. Không tự nạp board hoặc tự phát cảnh báo ra người khác nếu chưa được phép.
6. Vị trí là dữ liệu nhạy cảm: chỉ test với thiết bị/tài khoản của nhóm được phép, chia sẻ chủ động, mục đích rõ ràng, không theo dõi nền mặc định, thu hồi được, không lưu địa chỉ/BSSID/GPS thật trong artifact công khai.
7. Nếu thiếu board, quyền thao tác, Firebase credentials, mạng, SDK hoặc tài khoản bên ngoài: hoàn thiện mọi phần code/test độc lập có thể, ghi BLOCKED và đúng bước cần người dùng làm; không dừng cả nhiệm vụ vì một blocker. Không dùng tiền, tạo tài khoản, cấp quyền hoặc thay đổi firewall của người dùng tự động.
8. Mỗi milestone ghi thay đổi, lệnh thực sự chạy, exit code, test pass/fail, bằng chứng và blocker. PASS không được suy ra chỉ từ code hoặc build. Kết quả cũ phải ghi là prior evidence, không ghi như vừa chạy lại.

## 1. Audit tại baseline đã xác nhận

Đây là trạng thái từ cây GitHub và các file chính tại commit 922dd84c, không phải chứng nhận toàn bộ source. Đối chiếu lại thực tế trên máy trước khi triển khai. Đọc tối thiểu:

- `docs/IMPLEMENTATION_STATUS.md`, `docs/HANDOVER.md`, `docs/DEMO_SCRIPT_V5.md`, `docs/TEST_PLAN_V5.md`, `docs/DEPLOYMENT_RUNBOOK.md`, `docs/FINAL_REPORT_DRAFT.md`, `docs/FIRMWARE_V5.md`, `docs/MQTT_CONTRACT_V5.md`, `docs/API_V5.md`, `docs/SECURITY_PRIVACY.md`, `hardware/BOM.md`, `hardware/COMPATIBILITY_MATRIX.md`.
- `tools/Start-LocalDemo.ps1`, `infra/compose.yaml`, `infra/mosquitto.conf`, `.env.example`, `backend/src/main/resources/application*.yml`, `backend/src/main/resources/db/manual/V5__add_contract_fields.sql`.
- Backend: `api/ReadApi.java`, `api/DeviceApi.java`, `api/IncidentAckApi.java`, `api/PushTokenApi.java`, `config/MqttConfig.java`, `service/MessageService.java`, `service/GeofenceService.java`, `service/CommandService.java`, `service/EventAckPublisher.java`, `service/FcmNotificationProvider.java`, `service/FcmOutboxWorker.java`, `security/BearerFilter.java`, `security/SecurityBootstrap.java`, model/repository liên quan (root package `vn.edu.ptit.smartcane`).
- Firmware: `firmware/platformio.ini`, `firmware/src/main.cpp`, `firmware/include/PinConfig.h`, `firmware/include/WifiSecrets.example.h`, `OfflineEventQueue`, `PreferencesEventStore`, `CommandGate`, `UtcTime`, `SafetyModule`, `NetworkManager`, `VoiceManager`.
- Android: `mobile/package.json`, `mobile/src/app.js`, `mobile/src/index.html`, `mobile/src/style.css`, `mobile/android/app/src/main/AndroidManifest.xml`, debug manifest, Gradle, `mobile/README.md`, `frontend/shared-data.js`.
- Tests: `tests/run_software_checks.py`, `tests/v5_local_e2e.py`, `tests/v5_auth_e2e.py`, `tests/v5_sequence_e2e.py`, `tests/v5_push_token_e2e.py`, `tests/v5_phone_*`, native tests, `simulator/tests`, `tests/results/software-20261205T111024Z.json`.

### 1.1. Phần đã có — bảo toàn, không viết lại

| Thành phần | Bằng chứng cũ trong repo | Hành động |
|---|---|---|
| Spring Boot, PostgreSQL, MQTT, auth | Java 31/31 theo status cũ; migration và backup/restore trên bản sao | Chạy hồi quy, giữ schema và API |
| Simulator | Unit test, telemetry, SOS/ACK local | Duy trì như đường demo dự phòng |
| App Android Capacitor | Debug APK đã build/cài trên ZTE 8050 Android 13, login/map/history/SOS/geofence/settings | Giữ giao diện, sửa thêm chức năng |
| Geofence | Server-side, dwell và độ bất định, test với synthetic | Giữ; không dùng phone reference như vị trí gậy |
| SOS ACK | STORED, caregiver ACK, APPLIED/SIMULATED với simulator | Nối gậy thật; không coi mô phỏng là thật |
| FCM | Provider, token API, outbox theo installation | Cấu hình/test thật nếu được cấp tài nguyên |
| Firmware V5 | V4 và `esp32dev_v5_mock` build, native queue/gate/voice test | Tạo môi trường REAL không cần phần cứng mới |
| Tổng hợp test | 24/24 lần chạy cũ, không phải tổng số chức năng hoàn thành | Tạo bằng chứng mới |

### 1.2. Blocker cụ thể cần giải quyết

- `main.cpp` hardcode `cane-01` cho DEVICE_ID, tất cả topic và prefix event ID ngay cả V5. V5 thực cần `cane-connect-01`, còn simulator `cane-connect-sim-01`.
- `infra/compose.yaml` bind Mosquitto `127.0.0.1:1883`, PostgreSQL `127.0.0.1:5433`. Board từ hotspot không thấy broker loopback. Broker dev anonymous không được mở ra LAN/Internet. Cần broker demo LAN riêng có auth/ACL.
- `Start-LocalDemo.ps1` mặc định DB `smartcane_v5_agent_20261205`, port 8082, API bind loopback, ADB reverse, account file ignored, provider fake. Script hiện kiểm tra grant SIM; cần thêm lựa chọn REAL nhưng giữ mặc định cũ.
- `SecurityBootstrap` chỉ tạo account/device khi chưa có user; không tự cấp thêm REAL vào DB có sẵn. Cần provisioning idempotent có kiểm tra owner, device type, không lẫn grant.
- `MessageService` chấp nhận `GNSS/WIFI/LAST_KNOWN/NONE` và tọa độ được gửi sẵn. Không có Wi-Fi provider thực. `ReadApi` dùng `findBestLocation`, đổi thành LAST_KNOWN sau 30s; firmware GNSS chưa có timestamp chuẩn trong V5 telemetry, fallback theo receivedAt có thể làm sai độ mới. HDOP không phải mét.
- `GeofenceService` chỉ nhận GNSS/WIFI, lọc timestamp và uncertainty. Giữ đúng behavior với nguồn điện thoại tách riêng.
- App `mobile/src/app.js` dùng Leaflet/OSM, `validateBase` chỉ cho HTTP loopback hoặc HTTPS, `poll` mỗi 8s foreground. Chưa xin quyền định vị, chưa có TTS/STT. Settings có push registration nhưng không có Firebase config thật.
- Firmware V5 có NVS queue, last STORED SOS và cache command ở RAM, gate cần UTC tin cậy. Mock voice `SerialVoicePlayer` chỉ log; flag `ENABLE_VOICE_MOCK=1` không được dùng cho REAL. `NetworkManager` là policy mock, Wi-Fi thật hiện do `ensureWifi/ensureMqtt` xử lý.
- Backend chưa consume `/status` LWT; hiện online dựa trên tuổi telemetry 15s. Không cần thay bằng LWT ngay nếu còn ít thời gian; chỉ ghi đúng nguồn status.
- `FcmNotificationProvider` dùng ADC, `NOTIFICATION_PROVIDER=fcm` cần credentials. `Start-LocalDemo.ps1` cố ý chọn fake, không được sửa để tự gửi push mọi lần.

## 2. Kiến trúc chốt và thứ tự ưu tiên

```mermaid
flowchart LR
  S[Cam bien giua ky + GPS NEO-6M + nut SOS] --> E[ESP32 V5 REAL]
  E --> L[Buzzer / rung / LED tai cho]
  E <-->|MQTT qua Wi-Fi hotspot| B[Mosquitto demo co auth/ACL]
  B <--> J[Spring Boot V5]
  J <--> D[(PostgreSQL demo)]
  J <-->|REST auth / ADB reverse local| A[Android App]
  A --> P[Chia se vi tri dien thoai tu nguyen]
  P --> J
  J -. FCM khi co cau hinh .-> A
  A --> T[TTS / STT trang thai]
```

- App dùng cùng điện thoại đang ở gần gậy cho demo, hoặc dùng thiết bị giám sát khác chỉ với kết nối được cấu hình hợp lệ. Không gán tọa độ của thiết bị giám sát ở xa cho gậy. Cần minh họa vai trò khác nhau nếu chỉ có một điện thoại.
- Local demo cần laptop hoạt động; không claim hoạt động khi laptop tắt hoặc từ mạng khác nếu chưa triển khai HTTPS/VPS. Hotspot chỉ cấp kết nối mạng, không tự tạo GNSS FIX.
- **P0:** baseline chạy được; board REAL nhận/gửi MQTT, App nhận dữ liệu cảm biến thật; SOS hai chiều, queue/reconnect, GPS thật nếu có FIX; phone-reference trong lớp có consent và freshness; regression; kịch bản demo và tài liệu thực tế.
- **P1 ưu tiên cao:** FCM thật khi đủ tài nguyên (không làm chậm P0); TTS qua App; cải thiện timestamp và command idempotency; geofence/historic test thật có đủ dữ liệu. Nếu FCM thiếu credentials, dùng cảnh báo trong App đang mở và ghi rõ chưa có push thật. Telegram chỉ dùng kênh test đã được phép, không bật bằng dữ liệu giả.
- **P1 mở rộng:** STT cho câu lệnh đọc trạng thái, không điều khiển chức năng an toàn; Wi-Fi positioning độc lập nếu provider/hạ tầng/điều khoản/kiểm thử đáp ứng. P2: VPS, TLS production, quản lý migration dài hạn, release signing, tính năng nâng cao. LTE/DFPlayer/DF2301Q hoãn hoàn toàn.
- Không dành thời gian nâng cấp UI đại trà hoặc xây lại backend. Làm theo các cổng nghiệm thu F0–F8 dưới đây; F4/F5/F6 có thể làm song song trong lúc đợi hardware.

## 3. F0 — Khôi phục chạy local và xác nhận môi trường (P0)

Tại workspace hiện tại, chạy PowerShell chỉ đọc trước:

```powershell
Set-Location D:\IOT-PROJECT
git status --short --branch
git log -1 --oneline
$paths = @('.env','tests/.state/auth-test.json','backend/target/smartcane-backend-0.1.0-SNAPSHOT.jar','mobile/android/app/build/outputs/apk/debug/app-debug.apk','mobile/node_modules','mobile/android/local.properties','mobile/android/app/google-services.json','firmware/include/WifiSecrets.h','firmware/.pio')
foreach ($p in $paths) { Write-Host "$(Test-Path $p) : $p" }
java -version
mvn -version
node -v
npm -v
python --version
docker --version
pio --version
```

Không in nội dung file bí mật. Nếu `pio` không có PATH, tìm executable trong môi trường PlatformIO đã cài; không mặc định cài mới. Xác nhận JDK 21, Node tương thích Capacitor 8, SDK/Gradle hiện có; dùng cache, dependency lock. Không nâng major version tùy tiện.

```powershell
docker compose --env-file .env -f infra/compose.yaml ps
Invoke-RestMethod http://127.0.0.1:8082/api/health
```

Nếu backend chưa chạy, dùng launcher hiện có sau khi kiểm tra DB demo, credential file, artifact và Docker. Nếu thiếu JAR/APK thì build lại đúng source, không tải bản lạ. Dùng DB demo có schema V5, không dùng DB gốc. Kiểm tra health, login và grant thực sự; health UP một mình không chứng minh đúng DB. Giữ nguyên `.env` và DB cũ; dùng process env riêng.

```powershell
# Khi preflight đủ và điện thoại đã được người dùng cho phép ADB:
powershell -NoProfile -ExecutionPolicy Bypass -File tools/Start-LocalDemo.ps1
# Terminal khác, kiểm tra baseline synthetic:
python -m simulator.virtual_cane --scenario gps_fix --duration 120
```

API App local `http://127.0.0.1:8082`, USB ADB reverse. Không tự động cài APK khác lên điện thoại khi chưa có phép; nếu cần thao tác người dùng thì ghi chính xác. Chạy `python -m tests.v5_phone_sos_demo` chỉ khi DB test/provider fake/grant SIM đã xác nhận. Khi chạy test simulator không được kích hoạt push thật. Dùng `python tests/run_software_checks.py --help` và đọc script trước khi chạy, không chạy E2E với nhầm DB.

**Gate F0:** App login, SIM badge, telemetry thay đổi, map, incident/ACK mô phỏng, status/health hoạt động. Lưu log mới; nếu fail, sửa lỗi cụ thể (ví dụ UTC timezone), không rewrite. Nếu không có điện thoại tại thời điểm chạy, backend/simulator vẫn kiểm tra được; ghi BLOCKED phần phone.

## 4. F1 — Môi trường REAL, đăng ký thiết bị và mạng local (P0)

### 4.1. Định danh và contract

- Đọc `firmware/platformio.ini`, `firmware/src/main.cpp` và `PreferencesEventStore.h`; giữ nguyên `esp32dev` (V4) và `esp32dev_v5_mock`. Thêm `esp32dev_v5_real` với V5 bật, mock voice/LTE/voice recognition/battery driver tắt. Không bật driver thiếu phần cứng. Dùng hằng build/config ID hợp lệ thay cho hardcode; toàn bộ topic và event prefix đồng nhất `cane-connect-01`. V4 vẫn dùng `cane-01`.
- Các topic: `smartcane/{id}/telemetry`, `/events`, `/status`, `/event-acks`, `/commands`, `/command-acks`. Telemetry QoS0, events/application ACK/command QoS1; status retained/LWT nhất quán với hợp đồng. Topic và body ID phải khớp; giới hạn payload/buffer, kiểm tra truncate. `simulated=false` cho REAL chỉ khi registry xác nhận REAL; payload flag không cấp quyền.
- NVS namespace của REAL tách khỏi mock/V4, không xóa dữ liệu cũ; tránh replay event khác device. Giữ ID đã persist bất biến qua retry; review `CANCEL_SOS` dạng string chỉ thuộc legacy, không mở lại đường không xác thực cho REAL.
- Giữ `PinConfig.h`, thông số giữa kỳ và toàn bộ local SafetyModule. Không đổi GPIO, điện áp hoặc ngưỡng vì suy đoán. `battery_voltage/battery_percent` vẫn null nếu không có phép đo.
- Tạo script provisioning local (SQL parameterized hoặc admin tool dùng credential hợp lệ), trên DB demo duy nhất: tạo/kiểm tra `device` REAL, cấp OWNER cho account demo đã có; caregiver/viewer cấp riêng nếu cần. Lặp lại không tạo trùng, fail khi type xung đột hoặc account không tồn tại. Không tự chuyển SIM → REAL; không ghi mật khẩu thật vào SQL/Git. Nếu schema chưa đúng, dùng migration trên DB test. Kiểm tra qua `/api/devices` và negative test access, không tắt security.

### 4.2. Broker demo riêng trên LAN

`infra/compose.yaml` hiện chỉ cho host loopback; giữ nguyên. Đề xuất `infra/compose.demo-lan.yaml` hoặc broker demo tách riêng dùng port khác (ví dụ 1884), bind vào địa chỉ Wi-Fi laptop cụ thể, không listen mọi interface/port public. PostgreSQL và API vẫn loopback. Tạo password file/ACL qua quy trình Mosquitto hợp lệ, nằm trong vùng gitignored; backend account có quyền subscribe telemetry/events/command-acks và publish event-acks/commands cần thiết; cane account chỉ own topic, không subscribe/ghi device khác; simulator user riêng nếu cần. Không cho anonymous. Không dùng public broker, không port-forward. MQTT không TLS chỉ phù hợp mạng local test được phép và kiểm soát; production yêu cầu TLS. Không đưa vị trí riêng tư ra mạng chia sẻ công cộng. Mọi firewall thay đổi cần người quản trị chấp thuận, không tắt firewall.

- Cấu hình `MQTT_URL` và thông tin xác thực backend qua biến môi trường của process test; ESP32 `WifiSecrets.h` private, địa chỉ broker là IPv4 laptop trong mạng hotspot, không phải localhost. Dùng `MQTT_PORT` thực tế. Cập nhật `WifiSecrets.example.h` chỉ bằng placeholder.
- Hotspot 2.4GHz; laptop và gậy cùng mạng được phép. Một số hotspot cô lập client. Kiểm tra địa chỉ và kết nối từ thiết bị được phép; nếu isolation, thử Wi-Fi lab riêng đã được cho phép. Không mở mạng công khai để né isolation. App local vẫn dùng USB reverse port 8082.
- Thêm tham số launcher chọn mode SIM/REAL và config broker, DB test, port; mặc định giữ mode SIM/fake. Kiểm tra grant đúng mode, không tự tạo account yếu, không hardcode password, không bắt chạy simulator ở mode REAL. Giữ ADB reverse và kiểm tra binding loopback. JAR cũ không tự cập nhật: build lại khi source đổi và chỉ restart process của dự án sau khi xác minh.

**Gate F1:** unit/native tests và build V4/V5 mock/REAL pass; auth test cấp quyền REAL đúng; broker demo có kết nối xác thực, account device khác bị từ chối; App thấy hai ID riêng. Chưa có telemetry thật thì ghi software-only; không lấy synthetic telemetry của SIM và đổi tên thành REAL.

## 5. F2 — Nối gậy thật, giữ chức năng giữa kỳ (P0)

1. Kiểm kê thực tế với người phụ trách: ESP32 revision, HC-SR04 x2, MPU6050, GPS NEO-6M, LDR, water sensor, buzzer, motor rung/driver, LED, nút SOS, bộ nguồn và thân gậy giữa kỳ. Ghi model/ảnh không nhạy cảm, trạng thái, nguồn cũ có được xác nhận phù hợp. Không mua phần cứng mới, không thay nguồn/pin tự chế, không tự đấu nối module mới.
2. Review phần cứng/nguồn/logic interface và lắp ráp cũ với giảng viên/kỹ thuật viên. Kiểm tra baseline trên bàn, có giám sát. Nếu cần nạp firmware, build trước, người phụ trách xác nhận board/port và cho phép thao tác. Không ghi một pinout mới từ suy đoán. Có phương án quay lại bản V4 đã build, không erase flash/NVS để khắc phục lỗi tùy tiện.
3. Kết nối Wi-Fi/MQTT với broker demo. Chỉ một backend worker quản lý DB demo để tránh đua xử lý. Kiểm tra serial log có ID REAL, MQTT connected, topic đúng và App nhận status/telemetry. Không in Wi-Fi password hoặc vị trí cá nhân trong artifact.
4. Kiểm tra cảm biến trên bàn theo hướng dẫn đã được duyệt: vật cản bằng vật tĩnh, cảm biến nước theo quy trình an toàn của nhóm, sáng/tối, trạng thái góc mô phỏng trên bàn, SOS local và buzzer/rung. Không té ngã thật, không thử đi lại bịt mắt. Nếu thiếu xác nhận an toàn, skip phần đó.
5. Giữ local safety loop hoạt động khi Wi-Fi mất; review `delay`, MQTT connect timeout, sensor cycle, queue và parsing. Đo timing thực tế nếu có điều kiện, không tự claim real-time tuyệt đối.
6. Ngoài trời ở vị trí kiểm thử an toàn, ghi `gps_valid`, tuổi fix, satellites, HDOP; khi chưa có FIX phải null. `location_timestamp` lấy thời điểm phép đo GNSS hợp lệ từ GPS date/time hoặc UTC tin cậy trừ tuổi fix; không dùng thời gian gửi lại làm timestamp đo. Nếu clock không đáng tin, biểu diễn null/unknown và backend không giả freshness từ mẫu cũ. Chỉ thay đổi DTO/validator theo hướng tương thích V4.
7. Khi vào phòng, không có FIX thì `NONE` hoặc `LAST_KNOWN` với thời điểm cũ; GPS ngoài trời không được đảm bảo trong phòng. App phân biệt online và có vị trí. Giữ status 15s telemetry heuristic nếu chưa consume LWT, hiển thị đúng ý nghĩa.

**Gate F2:** có telemetry từ board thật đã được phép thử, App chọn REAL và dữ liệu cảm biến thay đổi tương ứng; cảnh báo tại chỗ giữ nguyên; thử GPS có kết quả hoặc ghi rõ không có FIX ở điều kiện thử. Build không thay thế test vật lý.

## 6. F3 — SOS hai chiều, độ bền truyền sự kiện và ACK (P0)

### 6.1. Luồng cần có

```mermaid
sequenceDiagram
  participant C as Cane REAL
  participant B as Broker
  participant S as Backend
  participant D as DB
  participant A as Android
  C->>C: Local alert + persist event ID
  C->>B: SOS QoS1
  B->>S: events
  S->>D: Validate + commit once
  S->>B: event-acks STORED
  B->>C: Matching STORED
  A->>S: Authenticated caregiver ACK
  S->>D: Persist command idempotently
  S->>B: CAREGIVER_ACK
  B->>C: Command with target and expiry
  C->>B: command-acks APPLIED / REJECTED
  B->>S: Update command state
  A->>S: Read state
```

- Nút SOS vật lý và local cancel giữ theo baseline. Caregiver ACK là xác nhận đã đọc thông báo, **không phải hủy SOS**, không điều khiển cảnh báo tại chỗ. Không dùng lệnh giọng nói để kích hoạt/hủy SOS.
- `OfflineEventQueue` persist trước pop RAM, ID/payload snapshot stable, chỉ xóa sau matching `STORED` đã commit; QoS1 PUBACK không đủ. Review full queue/storage fail và retry fairness; không báo đã gửi khi queue chưa lưu. Khi mất mạng, local warning vẫn hoạt động. Không làm mất dữ liệu khi reconnect.
- `CommandGate` kiểm tra device, target SOS, command ID, issue/expiry, clock UTC. Không bypass kiểm tra UTC để demo thành công. Nếu clock chưa sync, hiển thị REJECTED với nguyên nhân. Review lastStoredSosId/cache RAM-only: nếu còn thời gian, persist nhỏ gọn và namespace theo device, test restart/duplicate; nếu chưa, ghi hạn chế reboot rõ ràng. Không xóa NVS cũ.
- REAL không có loa: `voice_status=UNAVAILABLE` trên firmware, `APPLIED` chỉ nghĩa command hợp lệ được áp dụng/ghi nhận, không phải loa phát hoặc có người cứu trợ. Không thay bằng `PLAYED`, `SIMULATED` cho board thật. Android TTS là một đường phản hồi khác; giữ field riêng, không sửa ACK server thành chứng nhận phát âm thanh.
- Kiểm tra `CommandService` terminal state, retry, duplicate, target mismatch, expiry. Nếu bổ sung trạng thái mới phải cập nhật contract và app/test nhất quán. App nên giải thích STORED/ACK/command status bằng tiếng Việt dễ hiểu; không biến QUEUED thành DELIVERED.
- App hiện chỉ poll overview/map, SOS list có nút refresh. Bổ sung cập nhật cảnh báo foreground có kiểm soát (dựa trên API incidents hiện có hoặc SSE auth đã hỗ trợ), tránh poll chồng nhau, timeout; duy trì trạng thái theo device, dừng khi logout. Không phát thông báo lịch sử như sự kiện mới.

**Gate F3:** local fake provider và board thật trong môi trường test được phép: một SOS tạo đúng một incident, board nhận STORED, owner/caregiver xác nhận được, viewer không ACK, board trả APPLIED/REJECTED rõ nguyên nhân, duplicate không tạo incident/command mới. Kiểm thử mất mạng có kiểm soát, resend sau reconnect, local cancel theo baseline. Nếu chưa có board chỉ test simulator ghi SIMULATED. Không báo đã phát âm thanh trên gậy.

## 7. F4 — Định vị trong lớp học bằng điện thoại (P0)

### 7.1. Đặc tả triển khai an toàn và trung thực

Mục tiêu: ngay cả khi khởi động trong phòng và GNSS chưa FIX, App có thể hiển thị vị trí **tham chiếu điện thoại ở cạnh gậy**, nếu người dùng đồng ý và Android trả về fix phù hợp. Không có cam kết định vị chính xác từng phòng/tầng hoặc ngay lập tức.

Ưu tiên tái sử dụng gói `SMART_CANE_CONNECT_PRO_COMPLETION.zip` do trợ lý đã chuẩn bị trước (nếu người dùng cung cấp cho agent). Gói có script `apply_completion.py`, SQL/ACL, README và VERIFY; gói này không phải source đã merge, chỉ test độc lập một phần. **Không phụ thuộc gói ZIP:** nếu không có, tự implement theo đặc tả dưới đây. Nếu có, dry-run, review diff/anchor với commit hiện tại, áp dụng có chọn lọc; không chạy mù quáng, không ghi đè thay đổi đã có; bỏ các yêu cầu DFPlayer/LTE trong hướng dẫn cũ.

- Tạo service riêng (gợi ý `PhoneReferenceService`), API dưới `/api/devices/{id}/phone-reference`: GET đọc, PUT chia sẻ, DELETE thu hồi. Không nhét tọa độ điện thoại vào telemetry GNSS, incident snapshot, geofence, lịch sử đường đi hoặc device online. Dữ liệu tham chiếu giữ tạm trong bộ nhớ server, TTL mặc định 45 giây (tham số demo, không phải đảm bảo chất lượng). Khi hết hạn/restart/revoke: trả không có tham chiếu. Không cần migration mới cho cache này.
- Bắt buộc có auth ngay cả nếu cấu hình dev vô tình tắt `security.enabled`. Xác minh device registered, enabled, `type=REAL`; OWNER duy nhất ghi/thu hồi, account được grant mới đọc. Không mở API SIM. `BearerFilter` hiện cho CAREGIVER ghi vài endpoint, nên check OWNER ngay trong controller/service. Không cho điện thoại ở xa tự cập nhật vị trí của gậy.
- DTO ví dụ (giá trị null là placeholder, không gửi thực): `latitude`, `longitude`, `accuracy_m`, `measured_at` ISO UTC, `consent=true`, `co_located=true`. Từ chối null, non-finite, ngoài phạm vi lat/lon, accuracy âm hoặc vô lý, timestamp sai/quá cũ/tương lai ngoài tolerance nhỏ. Chống out-of-order update; rate limit phù hợp chia sẻ chủ động; không log request chứa vị trí. Trả source `PHONE_LOCATION`, thời gian đo, tuổi, accuracy và expiration. Người dùng có thể chọn không chia sẻ.
- `mobile/src/app.js` + `index.html`: thêm nút trong map/settings “Chia sẻ vị trí điện thoại (đang ở cạnh gậy)” và “Dừng chia sẻ/Xóa vị trí”. Hiển thị giải thích vị trí tham chiếu không phải GPS của gậy. Xác nhận đồng ý trước khi xin quyền vị trí; dùng Capacitor Geolocation tương thích **major 8** sau khi kiểm tra docs và lockfile. Không tăng version cả framework. Android manifest chỉ xin coarse/fine cần thiết; không xin background location. Không tự mở theo dõi liên tục, chỉ lấy một lần khi nhấn; stop/revoke khi logout/đổi device nếu có thể, TTL là dự phòng. Không lưu vị trí/token cá nhân vào localStorage. Xử lý permission deny, service off, timeout, lỗi plugin/browser, approximate location, race khi logout/đổi device. Không dùng screenshot tọa độ riêng tư.
- Giữ Leaflet/OpenStreetMap và existing `location/latest`; App lấy thêm phone reference nếu nguồn gậy không còn hiện hành. GNSS/WIFI của gậy còn tươi được ưu tiên. Sau đó PHONE_LOCATION tươi là marker tham chiếu màu/nhãn riêng; nếu không có, hiện LAST_KNOWN của gậy với thời điểm cũ, hoặc NONE. Không cập nhật status online theo phone; không vẽ history path từ reference. Hết TTL phải xóa marker tham chiếu/accuracy circle khi poll tiếp, không giữ chấm sai nguồn. Đổi thiết bị phải xóa marker cũ. Accuracy là bán kính ước lượng, không đảm bảo.
- Geofence chỉ dùng dữ liệu GNSS/WIFI đã xác thực theo contract hiện có; phone-reference không kích hoạt geofence/SOS tự động. Hiển thị “vị trí tham chiếu không đánh giá vùng an toàn” nếu phù hợp. Đây là lựa chọn giảm sai cảnh báo, ghi rõ trong báo cáo.

### 7.2. Wi-Fi positioning độc lập (P1, có điều kiện, không phải gate P0)

Không tạo giả `WIFI` fix. Nếu nhóm có thời gian và nhu cầu độc lập với phone-reference, thực hiện sau khi F0–F4 ổn. Có thể nghiên cứu Wi-Fi fingerprinting tại khu vực được phép với AP đã hiệu chuẩn, hoặc provider có giấy phép phù hợp. Không thu/quét dữ liệu mạng của người khác khi chưa được phép; không ghi raw BSSID lâu dài. Google Geolocation Web API không được ghép tùy tiện với Leaflet/OSM hoặc lưu vô hạn; xác minh điều khoản chính thức hiện hành, map/attribution/retention/billing trước. Nếu lựa chọn Google thì cần provider real, cấu hình phù hợp điều khoản, `considerIp=false`, không dùng IP VPS làm vị trí gậy, key chỉ ở backend, rate limit/cache/timeout, dữ liệu AP cố định đủ điều kiện, test tại lớp. Không yêu cầu tạo billing bằng tài khoản chưa đủ điều kiện; cần người phụ trách chấp thuận. Định vị không được bảo đảm chỉ bằng một hotspot điện thoại.

**Gate F4:** unit/service/controller tests (auth, OWNER, SIM deny, invalid/stale/future, out-of-order, TTL, revoke); App xin quyền và chia sẻ chủ động; trên điện thoại thật trong lớp với consent, ghi source/timestamp/accuracy và trạng thái GPS. Nếu chỉ test ở nhà phải ghi đúng địa điểm loại môi trường, không claim đã test lớp học. GNSS còn tươi ưu tiên; hết hạn/thu hồi/deny không hiện marker mới; geofence/history/online không bị thay đổi. Không có fix điện thoại thì hiển thị đúng không xác định được.

## 8. F5 — Firebase thật và cảnh báo App (P1 ưu tiên cao)

Giữ backend `FcmNotificationProvider`, `FcmOutboxWorker`, `NotificationOutboxService`, `PushTokenApi`, Android push plugin. Không viết lại notification service chỉ để demo. Đọc `mobile/README.md`, `docs/DEPLOYMENT_RUNBOOK.md`, các test outbox/token trước.

1. Kiểm tra tồn tại config Android, ADC/service credential, không in nội dung. Nếu thiếu, hướng dẫn người phụ trách tạo/cấp Firebase test project được phép với Android application ID `vn.edu.ptit.smartcane.connect`, file `google-services.json` đúng project đặt `mobile/android/app/`, gitignored. Server credential/ADC riêng chỉ dùng backend, ngoài Git, không gửi vào App/chat. Không tự tạo tài khoản hoặc billing, không lách điều kiện tuổi/tài khoản.
2. Build/sync Android đúng lockfile. Nếu cấu hình thiếu, app vẫn chạy bình thường, hiện thông báo “Firebase chưa cấu hình”; giữ guard native plugin tránh crash logout đã được sửa.
3. Chạy backend test riêng với `NOTIFICATION_PROVIDER=fcm` và `GOOGLE_APPLICATION_CREDENTIALS` hoặc ADC hợp lệ, `TELEGRAM_ENABLED=false`; giữ launcher mặc định fake. Chỉ một worker của test DB. Nếu không có credentials thật giữ fake và ghi BLOCKED.
4. App Settings bật thông báo theo đồng ý, quyền Android 13+, đăng ký installation token, verify server lưu đúng user, test rotate/logout/cross-user. Không log token. Không push event SIM. Chỉ dùng sự kiện từ thiết bị REAL được phép và tài khoản test, nội dung thông báo không chứa tọa độ riêng tư.
5. Test foreground, background, lockscreen trên điện thoại thật; ghi thời điểm event commit, provider accepted, handset received, tap mở đúng incident sau auth. Server accepted không đồng nghĩa handset received. Không bịa độ trễ, không thay state để đạt PASS. Nếu nhận chậm, xem permission, project, Play Services, outbox/retry/lease; không tắt bảo mật.
6. Fallback: danh sách cảnh báo App đang mở, refresh/poll có kiểm soát, hiển thị chưa cấu hình push. Telegram chỉ test kênh đã được cho phép, không tự bật; nếu không có thì bỏ. Không claim nhận thông báo khi khóa màn hình nếu chỉ có polling/TTS.

**Gate F5:** unit/outbox/token regression pass; real FCM chỉ PASS nếu nhận trên điện thoại test có bằng chứng. Thiếu resource ghi BLOCKED không cản gate P0.

## 9. F6 — Giọng nói trên Android, không mua DFPlayer/DF2301Q (P1)

### 9.1. Text-to-Speech — làm trước

- Dùng Android TextToSpeech native thông qua plugin Capacitor tương thích 8 đã kiểm tra nguồn/giấy phép, hoặc bridge native nhỏ (nếu ít dependency hơn). Đừng thêm package không rõ maintenance, không nâng major Capacitor. Giữ web fallback rõ ràng nếu native không có; không cam kết tiếng Việt/offline trên mọi máy vì phụ thuộc TTS engine và gói ngôn ngữ đã cài. Không tự tải thêm voice pack hoặc truy cập mạng khi chưa được phép.
- Settings: bật/tắt đọc thông báo, mặc định tắt, nút thử giọng, trạng thái tiếng Việt khả dụng hoặc báo lỗi; điều chỉnh tốc độ/âm lượng hợp lý qua cơ chế hệ thống. Không chặn khả năng nghe môi trường; lời cảnh báo ngắn, không phát liên tục. Stop và release khi logout/đổi device/activity destroy; không đọc private GPS hay token.
- Dùng queue ưu tiên, dedup theo event_id/command_id, cooldown cảnh báo lặp, kiểm tra busy/finish/error để không phát chồng. Đọc event mới của device đang chọn đã được grant; khi login lần đầu baseline existing event IDs để không phát lại lịch sử. Nếu App offline/đổi device, xóa pending đọc. Phân biệt SIMULATOR (cảnh báo thử) và REAL; chỉ thử với người nghe đồng ý, không tạo báo động giả ngoài phạm vi nhóm.
- Câu nói gợi ý: “Ứng dụng đã kết nối”, “Có cảnh báo SOS mới”, “Máy chủ đã ghi nhận sự kiện” (chỉ khi STORED/DB xác nhận), “Người thân đã xác nhận thông báo” (chỉ khi caregiver ACK thành công), “Chưa có vị trí mới”, “Thiết bị chưa gửi dữ liệu mới”. Không nói “đã cứu trợ/đã an toàn”, không biến sensor reading thành đảm bảo tránh vật cản.
- Có thể đọc trạng thái khi người dùng nhấn nút; TTS trên điện thoại **không phải playback trên gậy**. `voice_status` firmware REAL vẫn UNAVAILABLE. Không đổi mock firmware thành “phát giọng nói thật”. TTS foreground là mục tiêu; không claim chạy background/lockscreen nếu chưa triển khai đúng lifecycle và test.
- Test unit logic queue/dedup/priority/error; test Android thật Vietnamese voice available/absent, toggle, logout, không đọc lại history. Ghi kết quả thực, không tự bịa clip đã phát.

### 9.2. Speech Recognition — làm sau TTS, có điều kiện

- Push-to-talk thủ công, xin microphone permission chỉ khi dùng, giải thích dịch vụ nhận diện có thể gửi audio đến provider; không ghi âm nền, không lưu transcript/giọng, không luôn nghe. Chọn Android SpeechRecognizer/plugin tương thích đã xác minh; offline nếu thực sự engine hỗ trợ, không khẳng định offline mặc định. Nếu thiếu engine/lang/network, báo không hỗ trợ; nút UI vẫn dùng được.
- Chỉ whitelist lệnh trạng thái, ví dụ “trạng thái kết nối”, “vị trí hiện tại”, “đọc cảnh báo gần nhất”. Normalize tiếng Việt và khoảng trắng, confidence/ambiguous → hỏi lại hoặc từ chối; chỉ truy vấn dữ liệu được cấp quyền, không tự phát command MQTT. **Không dùng STT để kích hoạt/hủy SOS, thay đổi geofence, gửi vị trí, thay quyền hoặc thực hiện thao tác an toàn.**
- Hiển thị câu nhận được ngắn gọn, có hủy, timeout; dùng TTS trả lời theo dữ liệu thật và source/age. Không đọc tọa độ riêng tư thành tiếng mặc định. Test command mapping, permission denied, unknown command, lifecycle và thực nghiệm tiếng Việt trong môi trường yên tĩnh/lớp có sự đồng ý. Ghi số lần thành công/tổng, không invent accuracy.

**Gate F6:** App build + test; TTS nghe được trên điện thoại và không lặp nếu có engine; STT chỉ PASS khi test thật, không làm nếu F0–F4 chưa ổn hoặc tài nguyên thiếu. Đây là tính năng bổ sung, không phải phần cứng mới.

## 10. F7 — Hoàn thiện độ ổn định và regression (P0 sau các tích hợp)

- Kiểm tra `git diff --check`, review secret files `.gitignore`, không đưa APK/JAR/cache/private logs/DB dump vào Git. Nếu launcher phải build lại, in đúng lệnh và vị trí file; không ghi credential.
- Giữ backward compatibility: V4 firmware, V5 mock, V5 REAL; simulator, legacy frontend, Android app, DB copy. Không sửa mock để test pass. Unit test mới cho phần thay đổi. Cập nhật tests trong repo để chọn mode rõ ràng và không đụng DB gốc.
- Run theo tool thực tế đã cài (chọn lệnh wrapper phù hợp; ví dụ `mvn`/`mvnw`, `pio` executable). Khi cần dùng isolated backend/DB, verify config trước test.

```powershell
# Backend, chạy từ backend/
# Dùng UTC cho Java process nếu Windows Asia/Saigon gây lỗi PostgreSQL.
mvn test
mvn package -DskipTests
# Mobile, chạy từ mobile/; npm ci chỉ khi thiếu node_modules hoặc lock thay đổi,
# sau khi review dependencies, không cài lại nếu không cần.
npm run check
npm run build
npm run sync:android
# Chạy từ mobile/android/
.\gradlew.bat assembleDebug
# Firmware, từ root
pio run -d firmware -e esp32dev
pio run -d firmware -e esp32dev_v5_mock
pio run -d firmware -e esp32dev_v5_real
python -m unittest discover -s simulator/tests -v
node --check frontend/app.js
git diff --check
```

- `tests/run_software_checks.py` hiện chứa aggregate software checks; đọc danh sách, cập nhật môi trường REAL build/test mới và tách E2E cần DB/phone; tránh test giả lập gửi thật. Chạy native tests cho safety, queue, command gate, UTC, voice/network theo `docs/TEST_PLAN_V5.md`. Với `v5_auth_e2e`, `v5_local_e2e`, `v5_sequence_e2e`, `v5_push_token_e2e` xác nhận isolated DB và fake provider trước. Chạy phone smoke sau rebuild/cài lại nếu được phép; không mặc định dùng APK cũ đang cài. Lưu checksum/version commit local và timestamp build.
- Nếu `mvn`/Gradle/PlatformIO thiếu cache hoặc download lỗi: không thay version tùy tiện, ghi lỗi, làm phần test không phụ thuộc trước; chỉ đề nghị cài dependency chính thức cần thiết. Nếu hardware chưa cắm, không chạy upload. Nếu fail, ghi lỗi thật, sửa và chạy lại; không gỡ assertion để xanh.

### 10.1. Ma trận test nghiệm thu cần tạo

Ghi file `tests/results/final_completion_<UTC>.json` hoặc CSV + `docs/FINAL_ACCEPTANCE.md`. Mỗi row có ID, mode `SIM|REAL|UNIT`, thời gian UTC, commit/build, expected, actual, status `PASS|FAIL|BLOCKED|NOT_RUN`, bằng chứng đã loại secrets, lỗi. Không điền PASS mặc định.

| ID | Ca kiểm thử | Kỳ vọng | Điều kiện |
|---|---|---|---|
| R01 | V4/V5 mock/REAL build | Cả ba compile | P0 software |
| R02 | Auth/grant REAL/SIM | Tách device, viewer không ghi | P0 software |
| R03 | Broker LAN ACL | Device chỉ own topic | P0 software |
| R04 | App nhận telemetry board | ID REAL và giá trị thật | P0 hardware |
| R05 | Cảnh báo tại chỗ | Local functions giữ nguyên | P0 supervised |
| R06 | GNSS ngoài trời | Fix thật hoặc trạng thái no-fix đúng | P0 supervised |
| R07 | Mất GPS trong phòng | LAST_KNOWN/NONE đúng | P0 hardware |
| R08 | Phone-reference cold start | Nguồn/timestamp/accuracy rõ, consent | P0 phone |
| R09 | Deny/expiry/revoke/device switch | Không marker cũ, không giả online | P0 phone/unit |
| R10 | SOS local → STORED | Một incident, ACK matching | P0 REAL |
| R11 | Caregiver ACK → command ACK | Trạng thái đúng, không hủy local | P0 REAL |
| R12 | Duplicate/reconnect | Không trùng incident, retry cùng ID | P0 REAL/unit |
| R13 | Viewer/no grant | 403/404 phù hợp | P0 software |
| R14 | Geofence/synthetic regression | Không tạo alert lặp | P0 software |
| R15 | Geofence bằng phone reference | Không kích hoạt geofence | P0 software |
| R16 | Geofence GNSS thật | Đúng trạng thái/uncertainty nếu có mẫu | P1 supervised |
| R17 | FCM foreground/background/lock | Handset nhận đúng event | P1 credentials/phone |
| R18 | TTS tiếng Việt | Đọc đúng event, không replay history | P1 phone |
| R19 | STT trạng thái | Lệnh whitelist, unknown bị từ chối | P1 phone |
| R20 | Reboot/command cache | Kết quả đúng hoặc ghi known limitation | P1 hardware/unit |
| R21 | Browser/Android smoke + logout | Không crash hoặc rò dữ liệu device | P0 software/phone |
| R22 | Original DB untouched | DB demo riêng, không tác động dữ liệu cũ | P0 audit |

### 10.2. Số liệu thực nghiệm nếu đủ thời gian

- Lấy số mẫu phù hợp với thời gian thật (gợi ý 5–10 lần GNSS/phone-reference mỗi môi trường, 5–10 lần SOS ACK test, 5 lần reconnect có giám sát); ghi số lần thực hiện và số thất bại. Không tự động liên tục gửi SOS thật. Không báo sample count cũ như dữ liệu mới.
- GNSS: thời gian có fix, tỷ lệ fix, tuổi fix; phone: thời gian có tọa độ, accuracy do Android trả, tỷ lệ trả kết quả. Accuracy reported không phải sai số đo; nếu không có ground truth hợp lệ thì không tính MAE/P95 như đã đo. Địa điểm chỉ ghi loại môi trường, không xuất tọa độ riêng tư.
- SOS: local trigger → DB commit → caregiver ACK → firmware ACK; FCM tách provider accepted và handset receive; dùng timestamp UTC hoặc đồng hồ monotonic phù hợp, nêu clock skew. TTS/STT: đo thực tế nếu có; không lấy mock timing làm physical performance.
- Báo cáo test fail và nguyên nhân, không cherry-pick chỉ mẫu thành công.

## 11. F8 — Tài liệu, demo, bàn giao (P0)

Cập nhật các file hiện có, tránh hai phiên bản mâu thuẫn:

| File | Cần cập nhật |
|---|---|
| `README.md`, `docs/HANDOVER.md` | Cách chạy local REAL/SIM, prerequisites, APK/JAR path, rollback |
| `docs/IMPLEMENTATION_STATUS.md` | Trạng thái M0–M10 cũ giữ lịch sử, thêm F0–F8 và bằng chứng mới |
| `docs/ARCHITECTURE_V5.md`, `docs/API_V5.md` | Kiến trúc mới, reference API, consent, source semantics |
| `docs/MQTT_CONTRACT_V5.md`, `docs/FIRMWARE_V5.md` | REAL env, topic, timestamp, ACK, no hardware voice |
| `docs/DEPLOYMENT_RUNBOOK.md`, `mobile/README.md` | Broker local, USB reverse, FCM opt-in, plugin/SDK, troubleshooting |
| `hardware/BOM.md`, `hardware/COMPATIBILITY_MATRIX.md` | Chỉ linh kiện giữa kỳ, không mua mới, trạng thái review thật |
| `docs/SECURITY_PRIVACY.md` | ACL/auth, phone reference TTL, consent, không raw GPS logs |
| `docs/TEST_PLAN_V5.md`, `docs/FINAL_ACCEPTANCE.md` | Test matrix, evidence thật, blockers |
| `docs/DEMO_SCRIPT_V5.md` | Kịch bản REAL + fallback SIM, không claim LTE/voice trên gậy |
| `docs/FINAL_REPORT_DRAFT.md`, `docs/REUSE_MATRIX.md` | Phạm vi điều chỉnh, sơ đồ, kết quả thật, reuse theo chức năng |

Thêm `docs/FINAL_DEMO_QUICKSTART.md` bằng tiếng Việt, **một trang lệnh/hành động thực tế**: từ mở Docker, config môi trường local, chạy launcher, cấp quyền REAL, chọn thiết bị, kiểm tra MQTT, mở App, chia sẻ vị trí, thử SOS, xem ACK, FCM/TTS nếu đạt, dừng demo an toàn. Lệnh chỉ ghi giá trị placeholder cho secrets. Ghi lỗi thường gặp: wrong branch, thiếu JAR/APK, wrong DB, UTC Asia/Saigon, ADB unauthorized, API localhost, broker bound loopback, hotspot isolation, device grant, no GPS fix, thiếu Firebase.

### 11.1. Kịch bản bảo vệ đề xuất (không đòi VPS hoặc linh kiện mới)

1. Giới thiệu nền tảng giữa kỳ và phần nâng cấp V5, gậy thật cùng các cảm biến cũ. Nêu Wi-Fi hotspot, laptop local, App Android. Không nói LTE độc lập.
2. Login App, chọn REAL, xem telemetry thực thay đổi trong thử nghiệm bàn an toàn. Hiện nguồn online/last seen.
3. Mở bản đồ, nếu có GNSS tươi thì hiện GNSS; trong lớp khi mất fix, chia sẻ chủ động vị trí điện thoại ở cạnh gậy, hiển thị PHONE_LOCATION, timestamp/accuracy. Nếu không có fix nào thì trình bày NONE/LAST_KNOWN trung thực. Không cho vị trí điện thoại ghi đè GPS/history/geofence.
4. Test SOS trên bàn với người phụ trách và tài khoản test; trình bày STORED → caregiver ACK → command ACK. Cảnh báo local không bị hủy bởi ACK. Nếu FCM thật đã nghiệm thu, cho thấy push trên phone; nếu không, dùng cảnh báo trong App và ghi hạn chế.
5. TTS trên điện thoại nếu test thành công; STT trạng thái nếu có; không nói phát trên gậy. Geofence/history chỉ dùng dữ liệu phù hợp; geofence synthetic demo phải có SIMULATOR badge, không trộn với board thật.
6. Minh họa mất mạng/reconnect bằng test kiểm soát nếu đã nghiệm thu; nếu chưa, dùng bằng chứng unit/simulator và nhãn đúng. Kết thúc test theo quy trình local, không làm ngã thật.
7. Fallback nếu board/mạng/FCM lỗi: giữ demo local simulator đã được kiểm tra, label rõ SIMULATOR; trình bày source và test thực tế nào đã có, không biến synthetic thành dữ liệu thật. Nếu giảng viên yêu cầu prototype hoàn chỉnh, báo phần bị giới hạn chưa nghiệm thu.

### 11.2. Báo cáo và tỷ lệ kế thừa

Giữ cấu trúc 6 phần báo cáo đã có; bổ sung kiến trúc/luồng MQTT/REST/DB, cải tiến firmware queue, auth, Android, geofence, location reference, SOS ACK và notification, test matrix. Bảng reuse theo từng block chức năng, ghi rõ tiêu chí/ước tính; không tự bịa tỷ lệ 30–70% hay khẳng định giảng viên chấp thuận. Phân biệt phần kế thừa phần cứng, sửa/nâng cấp, mới, hoãn. Hướng phát triển: LTE độc lập, voice trực tiếp trên gậy, positioning Wi-Fi độc lập, VPS/HTTPS, release production. Những mục chưa test phải đứng ở hạn chế/hướng phát triển, không đưa vào kết quả hoàn thành.

## 12. Kế hoạch theo thời gian còn lại và xử lý blocker

Thời gian là ngân sách ưu tiên tham khảo, không cam kết; không bắt người dùng làm xuyên đêm hoặc bỏ nghỉ ngơi. Làm F0–F1 trước; F4 và F3 software song song nếu có thể. Khi board được giám sát sẵn sàng, F2/F3 thực nghiệm trước các tính năng tùy chọn. Nếu thời gian thu hẹp, freeze các chức năng P0 ổn định, không tiếp tục refactor lớn.

| Thứ tự | Khối công việc | Điều kiện chuyển |
|---|---|---|
| 1 | F0 baseline + audit + backup/config | Có log xác nhận đúng môi trường |
| 2 | F1 REAL/broker/registry + F4 code | Build và unit/security checks |
| 3 | F2/F3 board thật & phone-reference | Telemetry, SOS, nguồn vị trí có evidence |
| 4 | F5 FCM nếu có credential, F6 TTS | Không phá đường demo chính |
| 5 | STT, Wi-Fi độc lập, LWT/reboot cải tiến nếu còn dư | Không mở rộng scope làm chậm P0 |
| 6 | F7 regression + F8 demo/báo cáo | Freeze và bàn giao có trạng thái thật |

Agent tự xử lý phần code, build, test trong quyền hạn; chỉ hỏi người dùng khi thật sự cần tác vụ ngoài workspace: cắm/cho phép board/phone, xác nhận an toàn, nhập thông tin bí mật cục bộ, bật hotspot, cấp Firebase tài nguyên, phê duyệt chi phí/giấy phép. Gom các blocker vào một checklist ngắn, hướng dẫn đúng một lần, tiếp tục phần độc lập. Không đưa người dùng danh sách dài câu hỏi đã có đáp án.

## 13. Definition of Done và format kết quả bắt buộc

Hoàn thành P0 khi F0–F4 có kết quả theo gate tương ứng và F7/F8 đã regression/tài liệu; không gọi toàn dự án DONE nếu còn blocker phần cứng. Nếu chỉ software pass, ghi `SOFTWARE READY / HARDWARE NOT VERIFIED`. Nếu P0 thiếu thì ghi `PARTIAL`, liệt kê blocker. FCM/TTS/STT/Wi-Fi independent/VPS được công nhận riêng từng tính năng nếu đạt test thật. Không dùng phần trăm hoàn thành tùy tiện.

Khi kết thúc lượt làm việc, agent phải trả:

1. Branch/commit ban đầu, trạng thái working tree cuối, tóm tắt đã làm và chưa làm.
2. Danh sách file thêm/sửa + mục đích, không paste toàn bộ code vào chat. Không thay file không liên quan.
3. Bảng test mới PASS/FAIL/BLOCKED/NOT_RUN, lệnh thật đã chạy, đường dẫn bằng chứng; tách prior evidence, software, SIM, REAL.
4. Lệnh chạy demo hiện tại trên máy `D:\IOT-PROJECT`, thứ tự khởi động và đóng dịch vụ; chỉ dùng placeholder cho credential, không gửi giá trị bí mật.
5. Đường dẫn JAR/APK mới, firmware environments và kết quả build; nếu chưa có file thì báo rõ, không claim đã xuất.
6. Các việc người dùng cần làm thủ công (nếu có), càng ít càng tốt. Nêu cụ thể bước nào đang blocked và điều kiện gỡ; không yêu cầu clone lại hoặc mua linh kiện mới.
7. Kịch bản dự phòng và known limitations. Không push, không xóa DB, không bật notification thật ngoài test được phép.

**Yêu cầu cuối:** bắt đầu ngay từ F0 trong workspace hiện có. Sau khi kiểm tra môi trường, thực hiện và kiểm thử từng phần còn lại theo thứ tự. Không dừng ở việc sinh kế hoạch, không làm lại app, không cố giữ scope LTE/DFPlayer/DF2301Q cũ. Hãy ưu tiên hoàn thành luồng gậy thật → App → SOS ACK, rồi định vị tham chiếu và giọng nói qua điện thoại, với kết quả có thể kiểm chứng.

## 14. Tài liệu kỹ thuật để agent kiểm tra khi cần

- Repo và baseline: https://github.com/duygiang05/iot-project-ptit/tree/final/connect-pro ; commit https://github.com/duygiang05/iot-project-ptit/commit/922dd84cab02f43d9effe0a464a6a81c7122e5a5
- Capacitor docs: https://capacitorjs.com/docs ; Geolocation: https://capacitorjs.com/docs/apis/geolocation ; Push: https://capacitorjs.com/docs/apis/push-notifications . Kiểm tra version tương thích với package lock trước khi dùng.
- Android TTS: https://developer.android.com/reference/android/speech/tts/TextToSpeech ; STT: https://developer.android.com/reference/android/speech/SpeechRecognizer ; permission/lifecycle theo docs chính thức.
- Firebase Android: https://firebase.google.com/docs/cloud-messaging/android/client ; Admin SDK: https://firebase.google.com/docs/admin/setup ; verify current config and authorization.
- Mosquitto authentication/ACL: https://mosquitto.org/documentation/ ; Google Geolocation policy (nếu chọn provider này ở P1): https://developers.google.com/maps/documentation/geolocation/policies ; https://cloud.google.com/maps-platform/terms/maps-service-terms . Xác minh điều khoản/version tại lúc triển khai, không mặc định dùng dịch vụ có phí.
