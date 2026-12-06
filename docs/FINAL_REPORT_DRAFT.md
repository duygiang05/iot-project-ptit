# Smart Cane Connect Pro — bản thảo báo cáo theo bằng chứng hiện có

**Nhóm 14.1 — Giang và Tùng.** Bản thảo ngày 06/12/2026. Đây là nội dung kỹ thuật để đưa vào mẫu báo cáo của học phần; chưa phải báo cáo đã nộp. Kết quả `SIMULATED` chỉ mô tả thiết bị ảo. Mọi số liệu phần cứng chưa đo được giữ trạng thái **chưa kiểm thử**.

## 1. Mục tiêu và phạm vi

Đề tài mở rộng gậy thông minh giữa kỳ bằng ứng dụng Android, hợp đồng MQTT V5, lưu dữ liệu và xử lý SOS hai chiều. Cảnh báo tại chỗ của mã nguồn giữa kỳ được giữ lại. Phiên bản kiểm chứng hiện tại chạy trên laptop, điện thoại Android nối USB và gậy mô phỏng Python. Phần cứng thật chưa có để kiểm thử trong giai đoạn này.

Nguyên mẫu phục vụ học tập; nó không chứng minh khả năng cứu hộ hoặc hỗ trợ di chuyển an toàn ngoài thực tế. Khi trình bày phải phân biệt SOS tại gậy, sự kiện đã được máy chủ lưu, người chăm sóc đã xác nhận và lệnh đã đến thiết bị. Sơ đồ các bước nằm ở [ARCHITECTURE_V5.md](ARCHITECTURE_V5.md).

## 2. Nền tảng kỹ thuật

- **Firmware:** ESP32/Arduino và PlatformIO. `SafetyModule` giữa kỳ vẫn xử lý nút SOS, cảnh báo nghiêng, buzzer và motor. Nhánh V5 là lựa chọn bật riêng trong build và thêm hàng đợi sự kiện, kiểm soát lệnh, giọng nói giả lập và chính sách mạng giả lập. Build thành công không đồng nghĩa đã nạp và kiểm thử bo mạch.
- **Truyền dữ liệu:** Mosquitto MQTT. QoS 1 chỉ xác nhận broker nhận gói tin; `event-acks` với trạng thái `STORED` xác nhận backend đã lưu sự kiện. `command-acks` trả trạng thái nhận/xử lý lệnh. Chi tiết trường và topic ở [MQTT_CONTRACT_V5.md](MQTT_CONTRACT_V5.md).
- **Backend và dữ liệu:** Spring Boot, PostgreSQL, REST và SSE. Backend kiểm tra định dạng/topic/device, chống trùng event ID, lưu telemetry/SOS, phân quyền tài khoản và thiết bị, tính geofence, đưa thông báo vào outbox. Lược đồ ở [DATA_MODEL_V5.md](DATA_MODEL_V5.md).
- **Ứng dụng:** Capacitor Android dùng REST có bearer token. Màn hình hiển thị thiết bị, tổng quan, bản đồ, lịch sử, SOS, geofence và cài đặt. Thiết bị thử luôn có nhãn `SIMULATOR`; không thay tọa độ hoặc dung lượng pin thiếu bằng số giả.
- **Thông báo:** fake provider dùng trong thử nghiệm local. Adapter FCM đã có trong mã, nhưng chưa có Firebase test project/credentials nên chưa có bằng chứng điện thoại nhận push khi app đóng.

## 3. Thiết kế và giới hạn bảo mật

Thiết bị thử có ID `cane-connect-sim-01` và được đăng ký loại `SIM`; thiết bị thật dự kiến dùng ID riêng. Người dùng chỉ xem hoặc xác nhận SOS đối với thiết bị đã được cấp quyền. Mật khẩu lưu dạng BCrypt, phiên đăng nhập có access/refresh token và logout thu hồi phiên. API demo chỉ lắng nghe tại `127.0.0.1:8082`; điện thoại truy cập qua `adb reverse` trong USB. Không dùng mật khẩu demo ngắn cho triển khai Internet. Cấu hình HTTPS/MQTT ACL/TLS ở thư mục `infra/` là mẫu chưa nghiệm thu triển khai công khai. Xem [SECURITY_PRIVACY.md](SECURITY_PRIVACY.md).

## 4. Triển khai kế thừa và mở rộng

Các khối giữ từ giữa kỳ gồm vòng lặp an toàn, cảm biến/cảnh báo, kết nối Wi-Fi/MQTT/GNSS và backend nhập dữ liệu. Các khối mở rộng gồm hợp đồng V5, hàng đợi sự kiện, ứng dụng Android, phân quyền, geofence và SOS hai chiều. Gậy mô phỏng và giao diện Android là phần mới. [REUSE_MATRIX.md](REUSE_MATRIX.md) liệt kê nguồn mã, thay đổi và bằng chứng; chưa gán tỷ lệ kế thừa vì nhóm chưa thống nhất trọng số chức năng.

Database giữa kỳ `smartcane` còn trong Docker volume. Nhóm đã sao lưu và phục hồi vào bản thử riêng, áp dụng migration V5 hai lần trên bản sao, so sánh dữ liệu cũ và kiểm tra backend production profile. DB gốc không bị đổi. Việc chuyển DB gốc sang V5 chưa thực hiện; quy trình triển khai công khai cần gate bảo mật và backup riêng. Bằng chứng chi tiết ở [IMPLEMENTATION_STATUS.md](IMPLEMENTATION_STATUS.md).

## 5. Kiểm thử và kết quả đã quan sát

| Nội dung | Kết quả quan sát | Giới hạn |
|---|---|---|
| Java backend | Bộ test mới nhất 31/31 PASS (06/12/2026) | Phần FCM dùng mock provider |
| MQTT/SOS local | Event thử được `STORED`; gửi trùng không thêm incident; xác nhận của người xem bị chặn; owner xác nhận tạo lệnh; simulator ACK `APPLIED` và `voice_status=SIMULATED` | Không có phát âm thanh trên gậy thật |
| Tài khoản và phân quyền | E2E 401/403/404, refresh/logout, CORS và SSE đạt; tài khoản demo mới đăng nhập HTTP 200 và có một thiết bị được cấp quyền | Chưa kiểm thử triển khai công khai |
| Android thật | Debug APK cài trên ZTE 8050, Android 13. Đăng nhập, tổng quan, bản đồ, lịch sử, SOS, geofence và cài đặt đạt. Dòng GNSS tổng hợp và SOS tổng hợp hiển thị; xác nhận SOS trên điện thoại tới lệnh simulator `APPLIED` | Không phải GNSS, âm thanh hay push từ gậy thật |
| Migration | Bản sao DB giữa kỳ giữ nguyên 50.267 telemetry và 319 incident sau migration; production-profile health HTTP 200 | DB gốc chưa cutover |
| Lệnh khởi động local | `tools/Start-LocalDemo.ps1` kiểm tra Docker/backend/tài khoản/USB; thử cả backend đang chạy và khởi động JAR từ đầu. Backend demo hiện bind `127.0.0.1:8082`, health HTTP 200 | Cần laptop, Docker và USB trong demo này |
| Phần cứng, FCM thật, VPS | **CHƯA KIỂM THỬ** | Chưa có bo mạch, Firebase credentials, VPS/domain |

Các lệnh, test ID và quy tắc ghi bằng chứng ở [TEST_PLAN_V5.md](TEST_PLAN_V5.md). Ảnh màn hình điện thoại nằm trong `tests/.state/` và bị Git bỏ qua để tránh đưa dữ liệu riêng vào repository. Không điền độ trễ SOS, độ chính xác GNSS, tỷ lệ mất gói hoặc thời lượng pin khi chưa đo theo quy trình thực nghiệm.

## 6. Kịch bản demo local và kết luận

Trên laptop đã chuẩn bị, cắm và mở khóa điện thoại, bật Docker Desktop, rồi chạy `powershell -NoProfile -ExecutionPolicy Bypass -File tools/Start-LocalDemo.ps1` từ thư mục gốc. Đăng nhập bằng tài khoản demo được cung cấp riêng. Chạy `python -m simulator.virtual_cane --scenario gps_fix --duration 120` để tạo dữ liệu vị trí tổng hợp. Hiển thị nhãn `SIMULATOR`, bản đồ, lịch sử và luồng SOS; xem [DEMO_SCRIPT_V5.md](DEMO_SCRIPT_V5.md) để có thứ tự trình bày và câu giải thích giới hạn.

**Kết luận có thể bảo vệ bằng bằng chứng:** phần mềm demo local trên điện thoại thật hoạt động với gậy mô phỏng và database thử nghiệm; SOS hai chiều đến lệnh ACK mô phỏng đã được quan sát. **Chưa thể kết luận:** firmware V5 chạy trên gậy thật, phát tiếng Việt thật, LTE, thông báo FCM khi app đóng và backend độc lập laptop. Khi có bo mạch, cần đối chiếu model và wiring, kiểm thử có người hướng dẫn trên bàn thử, rồi cập nhật bảng kết quả và bản thảo này. Không thay dữ liệu mô phỏng bằng số đo tự suy đoán.
# Final scope/evidence note (F0–F8)

The final prototype target uses the midterm ESP32/sensors and local Wi-Fi broker, backend, isolated DB and Android App. The new REAL build, authenticated broker template, phone reference API and opt-in phone TTS are software additions. The previously proposed LTE, DFPlayer, recognition module, new GPS and fuel gauge are deferred research ideas, not required hardware or achieved results. The report must separate earlier simulator/phone demo evidence, current software build/unit tests, and future supervised board/FCM tests. Do not report accuracy, latency or completion percentages without actual samples. The proposed project title and any final scope approval belong to the group/instructor.
