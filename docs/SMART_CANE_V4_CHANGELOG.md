# Smart Cane V4 — GPS và motor rung

## Đã triển khai

- GPS NEO-6M dùng `HardwareSerial(2)`, RX GPIO16 và TX GPIO17, tốc độ 9600 baud.
- TinyGPSPlus chỉ đưa latitude/longitude vào telemetry hoặc event khi GPS có fix hợp lệ và tuổi fix không quá 10 giây. Khi chưa có fix, gửi `latitude:null`, `longitude:null`, `gps_valid:false`.
- Motor rung dùng GPIO27 qua transistor:
  - Vật cản phía trước `< 50 cm` hoặc cảm biến phía dưới `> 25 cm`: 1 giây bật, 3 giây tắt.
  - SOS hoặc cảnh báo gậy đổ: rung liên tục.
- Nút SOS nhấn giữ 3 giây, nhấn một lần để hủy; còi và MQTT vẫn giữ nguyên.
- Ngưỡng cảnh báo gậy đổ được hiệu chỉnh còn `70°`, vẫn yêu cầu duy trì 10 giây.
- SOS nút nhấn giữ `3 giây`; cảnh báo nghiêng hiển thị màu vàng và đếm ngược 10 giây, sau đó tự nâng cấp thành SOS nếu chưa dựng gậy lại.
- Telemetry thêm `motor_on`; backend lưu/trả trường này; giao diện hiển thị trạng thái GPS FIX và motor.
- Chế độ LIVE không còn dùng tọa độ giả: chưa có GPS sẽ hiển thị chưa có FIX và không đặt marker thật.

## Kiểm tra

- `python -m platformio run -d firmware`: đạt.
- `mvn -Dmaven.repo.local=D:\IOT-PROJECT\.m2\repository clean compile -DskipTests`: đạt.
- Nạp firmware vào ESP32 COM5: đạt.
- Serial sau nạp: `GPS:NOFIX`, `Motor:ON`, `MQTT:ONLINE`; telemetry gửi `gps_valid:false`, tọa độ `null`, `motor_on:true` khi trạng thái hiện tại có cảnh báo.
- API latest trả `motorOn` và tọa độ null khi chưa có GPS fix.
