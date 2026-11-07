# MQTT / JSON Contract — Smart Cane V3 (Tích Hợp Cảm Biến Thật)

## 1. Topic Structure
- Tiền tố: `smartcane/{device_id}`. Mặc định `device_id` là `cane-01` (không chứa ký tự gạch chéo `/`).
- `smartcane/cane-01/telemetry` — QoS 0, retain=false, chu kỳ gửi: 5000ms.
- `smartcane/cane-01/events` — QoS 1, retain=false. Có `event_id` duy nhất chống trùng khi broker phát lại.
- `smartcane/cane-01/status` — LWT `offline` (retained=true, QoS 0) và khi kết nối phát `online` (retained=true).

---

## 2. Telemetry Payload Format
Được gửi định kỳ từ ESP32 lên topic `smartcane/cane-01/telemetry`.

```json
{
  "device_id": "cane-01",
  "distance_cm": 42.5,
  "latitude": null,
  "longitude": null,
  "gps_valid": false,
  "water_detected": null,
  "light_level": 1,
  "led_on": true,
  "battery_voltage": null
}
```

### Chi tiết các trường:
| Trường | Kiểu | Mô tả | Trạng thái V3 |
|---|---|---|---|
| `device_id` | String | Mã định danh thiết bị (`cane-01`) | **Thật** |
| `distance_cm` | Float / null | Khoảng cách đo từ HC-SR04 trước (cm). Nếu ngoài tầm đo (2–400cm) hoặc timeout thì mang giá trị `null` (không gửi số âm) | **Thật** |
| `latitude` | Float / null | Vĩ độ GPS. Mang giá trị `null` khi chưa gắn phần cứng | Chưa gắn |
| `longitude` | Float / null | Kinh độ GPS. Mang giá trị `null` khi chưa gắn phần cứng | Chưa gắn |
| `gps_valid` | Boolean | Cờ GPS hợp lệ. Mặc định `false` trong V3 | `false` |
| `water_detected` | Boolean / null | Cờ phát hiện chạm nước. V3 gửi `null` do cảm biến nước đọc ADC thô chưa có ngưỡng hiệu chuẩn chính thức | `null` |
| `light_level` | Integer | Trạng thái quang trở LDR DO (Digital 0: Sáng, 1: Tối) | **Thật** (0 hoặc 1) |
| `led_on` | Boolean | Trạng thái đèn LED ban đêm (true: bật, false: tắt) | **Thật** |
| `battery_voltage` | Float / null | Điện áp pin. Mang giá trị `null` khi chưa có mạch đo pin | `null` |

---

## 3. Events Payload Format
Được gửi khi có sự thay đổi trạng thái an toàn trên topic `smartcane/cane-01/events` (QoS 1).

```json
{
  "event_id": "cane-01-A1B2C3D4-1",
  "device_id": "cane-01",
  "type": "SOS",
  "latitude": null,
  "longitude": null,
  "gps_valid": false
}
```

### Các kiểu sự kiện (`type`):
1. `SOS`: Kích hoạt khi người dùng nhấn giữ nút SOS liên tục **5 giây**. Còi cứu hộ kêu liên tục tại chỗ. Backend gửi cảnh báo Telegram.
2. `CANE_FALL_ALERT`: Kích hoạt khi MPU6050 ghi nhận góc nghiêng gậy $\ge 65^\circ$ duy trì liên tục $\ge 2$ giây (trạng thái nghi ngờ gậy ngã/đổ). Còi kêu liên tục.
3. `CANCEL`: Kích hoạt khi nhấn ngắn nút SOS trong lúc đang có báo động cứu hộ hoặc báo ngã để tắt còi và hủy cảnh báo.

### Quy tắc `event_id`:
- Định dạng: `cane-01-{MAC_HEX}-{COUNTER}` (ví dụ `cane-01-5C013B2A-1`).
- Đảm bảo tính duy nhất và không bị trùng lặp ngay cả sau khi ESP32 reboot.
- Backend sử dụng bảng `incident` với ràng buộc duy nhất trên `event_id` để loại bỏ các bản tin bị trùng (idempotency).

---

## 4. REST & SSE Endpoints (Backend Spring Boot cổng 8081)
- `GET /api/devices/{id}/status`: Trả về trạng thái online/offline dựa trên độ tươi của telemetry (ngưỡng 15s).
- `GET /api/devices/{id}/telemetry/latest`: Trả về bản ghi telemetry mới nhất.
- `GET /api/devices/{id}/incidents?limit=20`: Trả về danh sách 20 sự kiện an toàn gần nhất.
- `GET /api/devices/{id}/stream`: SSE Stream thời gian thực (Server-Sent Events) đẩy các event `status`, `telemetry`, `incident`, `heartbeat`.
