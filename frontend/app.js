/**
 * Smart Cane IoT - PTIT | Frontend Application Logic
 * Conforming to MQTT Contract: docs/MQTT_CONTRACT.md & SMART_CANE_V3_AGENT_TASK.md
 */

// Định nghĩa vị trí mặc định cho chế độ Mô Phỏng (PTIT - Hà Đông)
const DEFAULT_COORDS = {
  lat: 20.9806,
  lng: 105.7876,
  name: "Học viện Công nghệ Bưu chính Viễn thông (PTIT) - Hà Đông, Hà Nội"
};
const TILT_WARNING_DEG = 70;

// Trạng thái hệ thống (State)
const state = {
  telemetry: {
    device_id: "cane-01",
    timestamp: new Date().toISOString(),
    distance_cm: 85.0,
    distance_down_cm: 12.0,
    tilt_angle: 8.0,
    water_detected: false,
    water_adc: 340,
    light_level: 2850,
    led_on: false,
    latitude: null,
    longitude: null,
    gps_valid: false,
    motor_on: false,
    fall_warning: false,
    fall_warning_remaining_ms: 0,
    fall_warning_started_at: null,
    sos_active: false,
    battery_voltage: null,
    battery_percent: null,
    status: "NORMAL"
  },
  safety: {
    sos: false,
    fall_alert: false,
    obstacle_level: "SAFE",
    is_online: false
  },
  geofence: {
    center: [DEFAULT_COORDS.lat, DEFAULT_COORDS.lng],
    radius: 350,
    enabled: true,
    is_outside: false,
    pickMode: false
  },
  config: {
    sound_enabled: true,
    auto_refresh: true,
    geofence_visible: true,
    path_visible: true
  },
  path_history: [],
  events: []
};

const GEOFENCE_STORAGE_KEY = 'smartcane-geofence-v1';

function loadGeofenceSettings() {
  try {
    const saved = JSON.parse(localStorage.getItem(GEOFENCE_STORAGE_KEY) || 'null');
    if (!saved || !Array.isArray(saved.center) || saved.center.length !== 2) return;
    const lat = Number(saved.center[0]);
    const lng = Number(saved.center[1]);
    const radius = Number(saved.radius);
    if (!Number.isFinite(lat) || lat < -90 || lat > 90) return;
    if (!Number.isFinite(lng) || lng < -180 || lng > 180) return;
    if (!Number.isFinite(radius) || radius < 20 || radius > 50000) return;
    state.geofence.center = [lat, lng];
    state.geofence.radius = Math.round(radius);
    state.geofence.enabled = saved.enabled !== false;
    state.config.geofence_visible = state.geofence.enabled;
  } catch (error) {
    console.warn('Không đọc được cấu hình hàng rào đã lưu:', error);
  }
}

function saveGeofenceSettings() {
  localStorage.setItem(GEOFENCE_STORAGE_KEY, JSON.stringify({
    center: state.geofence.center,
    radius: state.geofence.radius,
    enabled: state.geofence.enabled
  }));
}

function setGeofenceCenter(lat, lng) {
  const nextLat = Number(lat);
  const nextLng = Number(lng);
  if (!Number.isFinite(nextLat) || !Number.isFinite(nextLng)) return false;
  state.geofence.center = [nextLat, nextLng];
  if (geofenceCircle) geofenceCircle.setLatLng(state.geofence.center);
  saveGeofenceSettings();
  updateUI();
  return true;
}

loadGeofenceSettings();

// Map & Audio handles
let map = null;
let caneMarker = null;
let geofenceCircle = null;
let pathPolyline = null;
let audioCtx = null;
let activeFilter = 'all';

// ============================================================================
// KHỞI TẠO BẢN ĐỒ LEAFLET
// ============================================================================
function initMap() {
  const mapElement = document.getElementById('map-container');
  if (!mapElement) return;

  if (typeof L === 'undefined') {
    mapElement.innerHTML = `<div style="padding: 20px; text-align: center; color: #94a3b8;">
      Không tải được thư viện Leaflet (vui lòng kiểm tra kết nối mạng).
    </div>`;
    return;
  }

  map = L.map('map-container', {
    zoomControl: true,
    attributionControl: true
  }).setView(state.geofence.center, 16);

  L.tileLayer('https://{s}.tile.openstreetmap.org/{z}/{x}/{y}.png', {
    maxZoom: 19,
    attribution: '&copy; <a href="https://www.openstreetmap.org/copyright">OpenStreetMap</a> contributors | PTIT Smart Cane'
  }).addTo(map);

  const customCaneIcon = L.divIcon({
    className: 'custom-cane-marker',
    html: `
      <div style="
        position: relative;
        width: 34px;
        height: 34px;
        background: #06b6d4;
        border: 3px solid #ffffff;
        border-radius: 50%;
        display: flex;
        align-items: center;
        justify-content: center;
        font-size: 16px;
        color: white;
        box-shadow: 0 0 15px #06b6d4;
      ">
        🦯
        <div style="
          position: absolute;
          inset: -8px;
          border-radius: 50%;
          border: 2px solid rgba(6, 182, 212, 0.6);
          animation: pulse-dot 1.5s infinite;
        "></div>
      </div>
    `,
    iconSize: [34, 34],
    iconAnchor: [17, 17]
  });

  caneMarker = L.marker([DEFAULT_COORDS.lat, DEFAULT_COORDS.lng], {
    icon: customCaneIcon
  });

  geofenceCircle = L.circle(state.geofence.center, {
    color: '#10b981',
    fillColor: '#10b981',
    fillOpacity: 0.12,
    radius: state.geofence.radius,
    dashArray: '6, 8',
    weight: 2
  }).addTo(map);

  pathPolyline = L.polyline(state.path_history, {
    color: '#06b6d4',
    weight: 3,
    opacity: 0.7,
    dashArray: '4, 6'
  }).addTo(map);

  map.on('click', (event) => {
    if (!state.geofence.pickMode) return;
    if (setGeofenceCenter(event.latlng.lat, event.latlng.lng)) {
      state.geofence.pickMode = false;
      const pickButton = document.getElementById('btn-pick-geofence-center');
      if (pickButton) {
        pickButton.classList.remove('geofence-pick-mode');
        pickButton.textContent = 'Chọn tâm trên bản đồ';
      }
      map.closePopup();
    }
  });

  updateMarkerPopup();
}

function updateMarkerPopup() {
  if (!caneMarker) return;
  const t = state.telemetry;
  const statusColor = state.safety.sos ? '#ef4444' : (t.water_detected ? '#06b6d4' : '#10b981');
  const statusText = state.safety.sos ? 'KHẨN CẤP (SOS)' : (state.safety.fall_alert ? 'CẢNH BÁO GẬY ĐỔ' : 'HOẠT ĐỘNG BÌNH THƯỜNG');

  const latText = (t.latitude !== null && t.latitude !== undefined) ? Number(t.latitude).toFixed(5) : 'Chưa có GPS';
  const lngText = (t.longitude !== null && t.longitude !== undefined) ? Number(t.longitude).toFixed(5) : 'Chưa có GPS';
  const distText = (t.distance_cm !== null && t.distance_cm !== undefined) ? `${Number(t.distance_cm).toFixed(1)} cm` : 'Chưa xác định';

  const popupContent = `
    <div style="font-family: system-ui; min-width: 200px; color: #1e293b;">
      <h4 style="margin: 0 0 6px 0; font-size: 14px; color: #0f172a; border-bottom: 1px solid #e2e8f0; padding-bottom: 4px;">
        🦯 Smart Cane [${t.device_id}]
      </h4>
      <div style="font-size: 12px; margin-bottom: 4px;">
        <strong>Trạng thái:</strong> <span style="color: ${statusColor}; font-weight: bold;">${statusText}</span>
      </div>
      <div style="font-size: 12px; margin-bottom: 4px;">
        <strong>Tọa độ:</strong> ${latText}, ${lngText}
      </div>
      <div style="font-size: 12px; margin-bottom: 4px;">
        <strong>Khoảng cách:</strong> ${distText}
      </div>
      <div style="font-size: 11px; color: #64748b; margin-top: 6px;">
        ${backendManager.isLive ? 'Dữ liệu thiết bị thật' : '📍 Vị trí Mô Phỏng PTIT'}
      </div>
    </div>
  `;
  caneMarker.bindPopup(popupContent);
}

function calculateDistanceMeters(lat1, lon1, lat2, lon2) {
  const R = 6371e3;
  const phi1 = (lat1 * Math.PI) / 180;
  const phi2 = (lat2 * Math.PI) / 180;
  const deltaPhi = ((lat2 - lat1) * Math.PI) / 180;
  const deltaLambda = ((lon2 - lon1) * Math.PI) / 180;

  const a =
    Math.sin(deltaPhi / 2) * Math.sin(deltaPhi / 2) +
    Math.cos(phi1) * Math.cos(phi2) * Math.sin(deltaLambda / 2) * Math.sin(deltaLambda / 2);
  const c = 2 * Math.atan2(Math.sqrt(a), Math.sqrt(1 - a));
  return R * c;
}

// ============================================================================
// ÂM THANH CẢNH BÁO (WEB AUDIO API)
// ============================================================================
let lastAlarmBeepAt = 0;

function playAlarmBeep(type = 'danger') {
  if (!state.config.sound_enabled) return;
  // updateUI can run from both SSE telemetry and the local countdown timer.
  // Throttle browser audio so a prolonged SOS/fall warning cannot create an
  // oscillator on every render and freeze the dashboard.
  const now = Date.now();
  if (now - lastAlarmBeepAt < 1000) return;
  lastAlarmBeepAt = now;
  try {
    if (!audioCtx) audioCtx = new (window.AudioContext || window.webkitAudioContext)();
    if (audioCtx.state === 'suspended') audioCtx.resume();

    const osc = audioCtx.createOscillator();
    const gain = audioCtx.createGain();
    osc.connect(gain);
    gain.connect(audioCtx.destination);

    if (type === 'danger') {
      osc.type = 'sawtooth';
      osc.frequency.setValueAtTime(880, audioCtx.currentTime);
      osc.frequency.setValueAtTime(440, audioCtx.currentTime + 0.15);
      gain.gain.setValueAtTime(0.15, audioCtx.currentTime);
      gain.gain.exponentialRampToValueAtTime(0.01, audioCtx.currentTime + 0.35);
      osc.start();
      osc.stop(audioCtx.currentTime + 0.35);
    } else {
      osc.type = 'triangle';
      osc.frequency.setValueAtTime(523.25, audioCtx.currentTime);
      gain.gain.setValueAtTime(0.08, audioCtx.currentTime);
      gain.gain.exponentialRampToValueAtTime(0.01, audioCtx.currentTime + 0.15);
      osc.start();
      osc.stop(audioCtx.currentTime + 0.15);
    }
  } catch (err) {
    console.warn("Audio Context init pending user gesture:", err);
  }
}

// ============================================================================
// CẬP NHẬT GIAO DIỆN (UI RENDER)
// ============================================================================
function getFallWarningRemainingMs() {
  if (!state.telemetry.fall_warning) return 0;
  const serverMs = Number(state.telemetry.fall_warning_remaining_ms) || 0;
  const startedAt = state.telemetry.fall_warning_started_at;
  if (!startedAt) return serverMs || 10000;
  const localMs = Math.max(0, 10000 - (Date.now() - startedAt));
  return serverMs > 0 ? Math.min(serverMs, localMs) : localMs;
}

function updateUI() {
  const t = state.telemetry;
  const s = state.safety;
  const liveSos = s.is_online && s.sos;
  const liveFall = s.is_online && (s.fall_alert || t.fall_warning || Number(t.tilt_angle) >= TILT_WARNING_DEG);

  // 1. Header & Online/Offline
  const statusDot = document.getElementById('status-dot');
  const statusText = document.getElementById('status-text');
  const lastSync = document.getElementById('last-sync-time');

  if (s.is_online) {
    if (liveSos) {
      statusDot.className = 'status-dot danger';
      statusText.textContent = 'BÁO ĐỘNG';
    } else if (liveFall) {
      statusDot.className = 'status-dot warning';
      statusText.textContent = 'CẢNH BÁO GẬY ĐỔ';
    } else {
      statusDot.className = 'status-dot pulsing';
      statusText.textContent = 'TRỰC TUYẾN';
    }
  } else {
    statusDot.className = 'status-dot offline';
    statusText.textContent = backendManager.isLive ? 'MẤT KẾT NỐI (OFFLINE)' : 'MÔ PHỎNG NỘI BỘ';
  }

  if (lastSync) lastSync.textContent = new Date().toLocaleTimeString('vi-VN');

  // 2. Banner Cảnh Báo Khẩn Cấp
  const emergencyBanner = document.getElementById('emergency-banner');
  const emergencyTitle = document.getElementById('emergency-title');
  const emergencyDesc = document.getElementById('emergency-desc');

  if (liveSos) {
    emergencyBanner.classList.add('active');
    emergencyBanner.style.background = '';
    emergencyTitle.textContent = '🚨 BÁO ĐỘNG KHẨN CẤP: NÚT SOS ĐÃ NHẤN!';
    emergencyDesc.textContent = 'Người dùng đã nhấn giữ nút SOS khẩn cấp (3 giây). Hệ thống đã ghi nhận cảnh báo trên hệ thống!';
    playAlarmBeep('danger');
  } else if (liveFall) {
    emergencyBanner.classList.add('active');
    emergencyBanner.style.background = 'linear-gradient(135deg, #b45309 0%, #92400e 100%)';
    emergencyTitle.textContent = '⚠️ CẢNH BÁO: GẬY ĐANG NGHIÊNG!';
    const remainingMs = getFallWarningRemainingMs();
    const remainingSec = Math.ceil(remainingMs / 1000);
    emergencyDesc.textContent = `Góc nghiêng ${Number(t.tilt_angle).toFixed(1)}° — hãy dựng gậy lại. Tự chuyển SOS sau ${remainingSec > 0 ? remainingSec : 10} giây nếu không điều chỉnh.`;
    playAlarmBeep('water');
  } else if (false) {
    emergencyBanner.classList.add('active');
    emergencyBanner.style.background = 'linear-gradient(135deg, #0284c7 0%, #0369a1 100%)';
    emergencyTitle.textContent = '💧 CẢNH BÁO MÔI TRƯỜNG: TIẾP XÚC NƯỚC!';
    emergencyDesc.textContent = `Đầu dò cảm biến nước phát hiện tiếp xúc chất lỏng!`;
    playAlarmBeep('water');
  } else {
    emergencyBanner.classList.remove('active');
    emergencyBanner.style.background = '';
  }

  // 3. Card 1: Cảm Biến Siêu Âm (Trước & Dưới - HC-SR04 V2 Logic)
  const valDistance = document.getElementById('val-distance');
  const barDistance = document.getElementById('bar-distance');
  const badgeDistance = document.getElementById('badge-distance');

  const valDistanceDown = document.getElementById('val-distance-down');
  const barDistanceDown = document.getElementById('bar-distance-down');
  const badgeDistanceDown = document.getElementById('badge-distance-down');

  const noteDistance = document.getElementById('note-distance');

  let frontDanger = false;
  let downDanger = false;

  // 3a. Cảm biến phía trước (GPIO 25/26)
  if (t.distance_cm === null || t.distance_cm === undefined) {
    if (valDistance) valDistance.textContent = '--';
    if (barDistance) barDistance.style.width = '0%';
    if (badgeDistance) {
      badgeDistance.className = 'state-badge';
      badgeDistance.textContent = 'CHƯA XÁC ĐỊNH';
    }
  } else {
    const dist = Number(t.distance_cm);
    if (valDistance) valDistance.textContent = dist.toFixed(1);
    const distPercent = Math.min(100, Math.max(5, (dist / 200) * 100));
    if (barDistance) barDistance.style.width = `${distPercent}%`;

    if (dist > 0 && dist < 50.0) {
      frontDanger = true;
      if (barDistance) barDistance.className = "progress-bar progress-danger";
      if (badgeDistance) {
        badgeDistance.className = "state-badge danger";
        badgeDistance.textContent = "NGUY HIỂM (<50cm)";
      }
    } else {
      if (barDistance) barDistance.className = "progress-bar progress-safe";
      if (badgeDistance) {
        badgeDistance.className = "state-badge safe";
        badgeDistance.textContent = "AN TOÀN (≥50cm)";
      }
    }
  }

  // 3b. Cảm biến hướng xuống (GPIO 18/19 - Ngưỡng hố > 25cm)
  if (t.distance_down_cm === null || t.distance_down_cm === undefined) {
    if (valDistanceDown) valDistanceDown.textContent = '--';
    if (barDistanceDown) barDistanceDown.style.width = '0%';
    if (badgeDistanceDown) {
      badgeDistanceDown.className = 'state-badge';
      badgeDistanceDown.textContent = 'CHƯA XÁC ĐỊNH';
    }
  } else {
    const distDown = Number(t.distance_down_cm);
    if (valDistanceDown) valDistanceDown.textContent = distDown.toFixed(1);
    const distDownPercent = Math.min(100, Math.max(5, (distDown / 100) * 100));
    if (barDistanceDown) barDistanceDown.style.width = `${distDownPercent}%`;

    if (distDown > 25.0) {
      downDanger = true;
      if (barDistanceDown) barDistanceDown.className = "progress-bar progress-danger";
      if (badgeDistanceDown) {
        badgeDistanceDown.className = "state-badge danger";
        badgeDistanceDown.textContent = "CẢNH BÁO HỐ (>25cm)";
      }
    } else {
      if (barDistanceDown) barDistanceDown.className = "progress-bar progress-safe";
      if (badgeDistanceDown) {
        badgeDistanceDown.className = "state-badge safe";
        badgeDistanceDown.textContent = "MẶT ĐẤT AN TOÀN";
      }
    }
  }

  // 3c. Trạng thái còi tổng thể theo logic V2
  if (noteDistance) {
    if (frontDanger || downDanger) {
      s.obstacle_level = "DANGER";
      noteDistance.textContent = "Còi cảnh báo 0,1s ON / 0,1s OFF (" + (frontDanger && downDanger ? "Vật cản & Hố" : (frontDanger ? "Vật cản <50cm" : "Hố/Bước hụt >25cm")) + ")";
      noteDistance.style.color = "#ef4444";
    } else {
      s.obstacle_level = "SAFE";
      noteDistance.textContent = "Còi im lặng (Đường thông thoáng & mặt đất an toàn)";
      noteDistance.style.color = "#94a3b8";
    }
  }

  // 4. Card 2: Cảm biến Nước (Water Sensor)
  const valWater = document.getElementById('val-water');
  const valWaterAdc = document.getElementById('val-water-adc');
  const badgeWater = document.getElementById('badge-water');
  const barWater = document.getElementById('bar-water');

  if (backendManager.isLive) {
    if (t.water_detected === null || t.water_detected === undefined) {
      valWater.textContent = "CHƯA XÁC ĐỊNH";
      valWater.style.color = "#94a3b8";
      badgeWater.className = "state-badge";
      badgeWater.textContent = "Chưa hiệu chuẩn";
      barWater.style.width = "0%";
      valWaterAdc.textContent = "ADC: Chưa hiệu chuẩn";
    } else if (t.water_detected === true) {
      valWater.textContent = "CHẠM NƯỚC";
      valWater.style.color = "#38bdf8";
      badgeWater.className = "state-badge danger";
      badgeWater.textContent = "⚠️ PHÁT HIỆN NƯỚC";
      barWater.className = "progress-bar progress-danger";
      barWater.style.width = "100%";
      valWaterAdc.textContent = "Tiếp xúc nước";
    } else {
      valWater.textContent = "KHÔ RÁO";
      valWater.style.color = "#f8fafc";
      badgeWater.className = "state-badge safe";
      badgeWater.textContent = "✓ AN TOÀN";
      barWater.className = "progress-bar progress-cyan";
      barWater.style.width = "10%";
      valWaterAdc.textContent = "Khô ráo";
    }
  } else {
    // Simulation mode
    valWaterAdc.textContent = `${t.water_adc} / 4095`;
    const waterPercent = Math.min(100, (t.water_adc / 4095) * 100);
    barWater.style.width = `${waterPercent}%`;
    if (t.water_detected) {
      valWater.textContent = "CHẠM NƯỚC";
      valWater.style.color = "#38bdf8";
      badgeWater.className = "state-badge danger";
      badgeWater.textContent = "⚠️ PHÁT HIỆN NƯỚC";
      barWater.className = "progress-bar progress-danger";
    } else {
      valWater.textContent = "KHÔ RÁO";
      valWater.style.color = "#f8fafc";
      badgeWater.className = "state-badge safe";
      badgeWater.textContent = "✓ AN TOÀN";
      barWater.className = "progress-bar progress-cyan";
    }
  }

  // 5. Card 3: Ánh Sáng & Đèn LED (LDR DO & LED)
  const valLight = document.getElementById('val-light');
  const valLightPercent = document.getElementById('val-light-percent');
  const badgeLed = document.getElementById('badge-led');
  const barLight = document.getElementById('bar-light');
  const ledIndicator = document.getElementById('led-indicator-text');

  if (backendManager.isLive) {
    valLightPercent.textContent = "DO";
    if (t.light_level === 1 || t.led_on) {
      valLight.textContent = "TỐI (1)";
      barLight.style.width = "100%";
      badgeLed.className = "state-badge warning";
      badgeLed.innerHTML = "💡 ĐANG BẬT (TỐI)";
      ledIndicator.textContent = "LED sáng tự động (Trời tối)";
      ledIndicator.style.color = "#f59e0b";
    } else {
      valLight.textContent = "SÁNG (0)";
      barLight.style.width = "0%";
      badgeLed.className = "state-badge safe";
      badgeLed.innerHTML = "🌙 ĐANG TẮT (SÁNG)";
      ledIndicator.textContent = "LED tắt (Đủ sáng)";
      ledIndicator.style.color = "#94a3b8";
    }
  } else {
    valLight.textContent = t.light_level;
    const lightPct = Math.round((t.light_level / 4095) * 100);
    valLightPercent.textContent = `(${lightPct}%)`;
    barLight.style.width = `${lightPct}%`;

    if (t.led_on) {
      badgeLed.className = "state-badge warning";
      badgeLed.innerHTML = "💡 ĐANG BẬT (TỐI)";
      ledIndicator.textContent = "LED sáng tự động (Trời tối)";
      ledIndicator.style.color = "#f59e0b";
    } else {
      badgeLed.className = "state-badge safe";
      badgeLed.innerHTML = "🌙 ĐANG TẮT (SÁNG)";
      ledIndicator.textContent = "LED tắt (Đủ sáng)";
      ledIndicator.style.color = "#94a3b8";
    }
  }

  // 6. Card 4: Gia tốc MPU6050 & SOS
  const valSafety = document.getElementById('val-safety');
  const valTilt = document.getElementById('val-tilt');
  const barTilt = document.getElementById('bar-tilt');
  const badgeSafety = document.getElementById('badge-safety');
  const noteSafety = document.getElementById('note-safety');

  const tiltAngle = t.tilt_angle !== null && t.tilt_angle !== undefined && Number.isFinite(Number(t.tilt_angle))
    ? Number(t.tilt_angle) : null;
  if (valTilt) valTilt.textContent = tiltAngle === null ? '--' : tiltAngle.toFixed(1);
  if (barTilt) {
    barTilt.style.width = tiltAngle === null ? '0%' : `${Math.min(100, Math.max(0, tiltAngle / 90 * 100))}%`;
    barTilt.className = `progress-bar ${tiltAngle !== null && tiltAngle >= TILT_WARNING_DEG ? 'progress-danger' : 'progress-safe'}`;
  }

  if (liveSos) {
    valSafety.textContent = "SOS ACTIVE";
    valSafety.style.color = "#ef4444";
    badgeSafety.className = "state-badge danger";
    badgeSafety.textContent = "KHẨN CẤP";
    noteSafety.textContent = "Còi cứu hộ liên tục";
  } else if (liveFall) {
    valSafety.textContent = "GẬY ĐỔ";
    valSafety.style.color = "#f59e0b";
    badgeSafety.className = "state-badge warning";
    badgeSafety.textContent = "CẢNH BÁO GẬY ĐỔ";
    // Render from the browser clock so the countdown continues between MQTT
    // packets and does not freeze when SSE/REST delivery is delayed.
    const remainingSec = Math.ceil(getFallWarningRemainingMs() / 1000);
    noteSafety.textContent = `Góc ${tiltAngle === null ? '--' : tiltAngle.toFixed(1)}° — chuyển SOS sau ${remainingSec > 0 ? remainingSec : 10}s`;
  } else {
    valSafety.textContent = "ỔN ĐỊNH";
    valSafety.style.color = "#f8fafc";
    badgeSafety.className = "state-badge safe";
    badgeSafety.textContent = "BÌNH THƯỜNG";
    noteSafety.textContent = `Góc nghiêng ${tiltAngle === null ? '--' : tiltAngle.toFixed(1)}° (an toàn <${TILT_WARNING_DEG}°)`;
  }

  // 7. Card 5: Mức Pin 18650
  const valBattery = document.getElementById('val-battery');
  const valBatteryVolt = document.getElementById('val-battery-volt');
  const barBattery = document.getElementById('bar-battery');

  if (valBattery && valBatteryVolt && barBattery) {
    if (t.battery_percent === null || t.battery_percent === undefined) {
      valBattery.textContent = "--";
      valBatteryVolt.textContent = t.battery_voltage == null ? "Chưa đo" : `${Number(t.battery_voltage).toFixed(2)} V`;
      barBattery.style.width = "0%";
      barBattery.className = "progress-bar";
    } else {
      valBattery.textContent = `${t.battery_percent}%`;
      valBatteryVolt.textContent = t.battery_voltage == null ? "Chưa đo" : `${Number(t.battery_voltage).toFixed(2)} V`;
      barBattery.style.width = `${t.battery_percent}%`;
      barBattery.className = "progress-bar progress-safe";
    }
  }

  // 8. Bản đồ Leaflet & GPS
  const badgeGeofence = document.getElementById('badge-geofence');
  const badgeGps = document.getElementById('badge-gps');
  const badgeMotor = document.getElementById('badge-motor');
  const geofenceDistText = document.getElementById('geofence-dist-text');
  const hasValidGps = Boolean(t.gps_valid) && t.latitude !== null && t.longitude !== null;

  if (badgeGps) {
    badgeGps.className = hasValidGps ? 'state-badge safe' : 'state-badge';
    badgeGps.textContent = hasValidGps ? 'GPS: FIX' : 'GPS: CHƯA CÓ FIX';
  }
  if (badgeMotor) {
    badgeMotor.className = t.motor_on ? 'state-badge warning' : 'state-badge safe';
    badgeMotor.textContent = t.motor_on ? 'RUNG: BẬT' : 'RUNG: TẮT';
  }

  if (map && caneMarker) {
    if (backendManager.isLive && !hasValidGps) {
      // Live mode without valid GPS -> hide marker and indicate clearly
      if (map.hasLayer(caneMarker)) map.removeLayer(caneMarker);
      if (geofenceCircle && map.hasLayer(geofenceCircle)) map.removeLayer(geofenceCircle);
      if (pathPolyline && map.hasLayer(pathPolyline)) map.removeLayer(pathPolyline);

      badgeGeofence.className = 'state-badge';
      badgeGeofence.textContent = 'CHƯA CÓ GPS';
      geofenceDistText.textContent = 'Chưa có tín hiệu GPS (chưa gắn phần cứng)';
    } else {
      // Simulation or valid GPS
      const lat = (t.latitude !== null && t.latitude !== undefined) ? Number(t.latitude) : DEFAULT_COORDS.lat;
      const lng = (t.longitude !== null && t.longitude !== undefined) ? Number(t.longitude) : DEFAULT_COORDS.lng;
      const newLatLng = [lat, lng];

      if (!map.hasLayer(caneMarker)) caneMarker.addTo(map);
      caneMarker.setLatLng(newLatLng);
      updateMarkerPopup();

      const geofenceEnabled = state.geofence.enabled;
      if (geofenceEnabled && state.config.geofence_visible && geofenceCircle && !map.hasLayer(geofenceCircle)) {
        geofenceCircle.addTo(map);
      }
      if ((!geofenceEnabled || !state.config.geofence_visible) && geofenceCircle && map.hasLayer(geofenceCircle)) {
        map.removeLayer(geofenceCircle);
      }
      if (state.config.path_visible && pathPolyline && !map.hasLayer(pathPolyline)) {
        pathPolyline.addTo(map);
      }

      if (!geofenceEnabled) {
        state.geofence.is_outside = false;
        badgeGeofence.className = 'state-badge';
        badgeGeofence.textContent = 'HÀNG RÀO TẮT';
        geofenceDistText.textContent = 'Hàng rào đang tắt';
      } else {
        const distFromCenter = calculateDistanceMeters(
          state.geofence.center[0],
          state.geofence.center[1],
          lat,
          lng
        );

        if (distFromCenter > state.geofence.radius) {
          state.geofence.is_outside = true;
          if (geofenceCircle) geofenceCircle.setStyle({ color: '#ef4444', fillColor: '#ef4444' });
          badgeGeofence.className = 'state-badge danger';
          badgeGeofence.textContent = '⚠️ NGOÀI VÙNG';
          geofenceDistText.textContent = `Cách tâm: ${Math.round(distFromCenter)}m (Vượt ngưỡng ${state.geofence.radius}m)`;
        } else {
          state.geofence.is_outside = false;
          if (geofenceCircle) geofenceCircle.setStyle({ color: '#10b981', fillColor: '#10b981' });
          badgeGeofence.className = 'state-badge safe';
          badgeGeofence.textContent = '✓ TRONG VÙNG AN TOÀN';
          geofenceDistText.textContent = `Cách tâm: ${Math.round(distFromCenter)}m / ${state.geofence.radius}m`;
        }
      }
    }
  }

  // 9. Cập nhật JSON Output Box
  const jsonBox = document.getElementById('json-preview');
  if (jsonBox) {
    const exportTelemetry = {
      device_id: t.device_id,
      timestamp: t.timestamp,
      distance_cm: t.distance_cm,
      distance_down_cm: t.distance_down_cm,
      tilt_angle: t.tilt_angle,
      water_detected: t.water_detected,
      water_adc: backendManager.isLive ? null : t.water_adc,
      light_level: t.light_level,
      led_on: t.led_on,
      latitude: t.latitude,
      longitude: t.longitude,
      gps_valid: t.gps_valid,
      motor_on: t.motor_on,
      fall_warning: t.fall_warning,
      fall_warning_remaining_ms: t.fall_warning_remaining_ms,
      battery_voltage: t.battery_voltage,
      status: s.sos ? "SOS_ALERT" : (s.fall_alert ? "FALL_ALERT" : t.status)
    };
    jsonBox.textContent = JSON.stringify(exportTelemetry, null, 2);
  }
}

// ============================================================================
// HỆ THỐNG GHI LOG SỰ KIỆN (REAL-TIME EVENT LOG)
// ============================================================================
function addEventLog(type, title, description, category = 'info', eventTime = null) {
  const event = {
    id: 'evt-' + Date.now().toString(36) + '-' + Math.random().toString(36).substr(2, 4),
    time: eventTime || new Date().toLocaleTimeString('vi-VN'),
    type,
    title,
    description,
    category
  };

  state.events.unshift(event);
  if (state.events.length > 50) state.events.pop();
  renderEventList();
}

function renderEventList() {
  const container = document.getElementById('event-list-container');
  if (!container) return;

  const filtered = activeFilter === 'all'
    ? state.events
    : state.events.filter(e => e.category === activeFilter);

  if (filtered.length === 0) {
    container.innerHTML = `
      <div style="padding: 30px; text-align: center; color: var(--text-dim); font-size: 0.85rem;">
        Chưa có sự kiện nào trong danh mục này.
      </div>
    `;
    return;
  }

  container.innerHTML = filtered.map(item => {
    let icon = 'ℹ️';
    if (item.category === 'danger') icon = '🚨';
    else if (item.category === 'warning') icon = '⚠️';
    else if (item.category === 'water') icon = '💧';
    else if (item.category === 'environment') icon = '💡';

    return `
      <div class="event-item">
        <div class="event-left">
          <div class="event-icon ${item.category}">${icon}</div>
          <div class="event-info">
            <strong>${item.title}</strong>
            <span>${item.description}</span>
          </div>
        </div>
        <div class="event-time">${item.time}</div>
      </div>
    `;
  }).join('');
}

// ============================================================================
// BỘ GIẢ LẬP KỊCH BẢN (CHỈ DÙNG TRONG CHẾ ĐỘ SIMULATION)
// ============================================================================
function applyScenario(scenarioId) {
  if (backendManager.isLive) {
    alert("Hệ thống đang chạy ở chế độ LIVE từ thiết bị thật. Vui lòng chuyển sang chế độ Mô Phỏng nếu muốn thử kịch bản giả lập!");
    return;
  }

  document.querySelectorAll('.btn-sim-preset').forEach(btn => {
    btn.classList.toggle('active', btn.dataset.scenario === scenarioId);
  });

  const t = state.telemetry;
  const s = state.safety;

  switch (scenarioId) {
    case 'normal':
      t.distance_cm = 165.0;
      t.tilt_angle = 8.0;
      t.water_detected = false;
      t.water_adc = 310;
      t.light_level = 3200;
      t.led_on = false;
      t.latitude = DEFAULT_COORDS.lat;
      t.longitude = DEFAULT_COORDS.lng;
      t.gps_valid = true;
      s.sos = false;
      s.fall_alert = false;
      s.is_online = true;
      addEventLog('NORMAL', 'Kịch bản Bình Thường', 'Đường đi thông thoáng, khô ráo, pin đầy', 'info');
      break;

    case 'obstacle_danger':
      t.distance_cm = 32.5;
      t.tilt_angle = 8.0;
      t.water_detected = false;
      t.water_adc = 290;
      s.sos = false;
      s.fall_alert = false;
      s.is_online = true;
      addEventLog('OBSTACLE_DANGER', 'Vật Cản Gần (<50cm)', 'Còi kêu ngắt quãng 1s ON / 1s OFF cảnh báo va chạm', 'danger');
      break;

    case 'water_warning':
      t.water_detected = true;
      t.tilt_angle = 8.0;
      t.water_adc = 2650;
      t.distance_cm = 85.0;
      s.sos = false;
      s.fall_alert = false;
      s.is_online = true;
      addEventLog('WATER_DETECTED', 'Phát Hiện Chạm Nước!', 'Đầu gậy tiếp xúc vũng nước sâu/ngập (ADC 2650)', 'water');
      break;

    case 'night_mode':
      t.light_level = 820;
      t.tilt_angle = 8.0;
      t.led_on = true;
      t.water_detected = false;
      t.water_adc = 280;
      s.sos = false;
      s.fall_alert = false;
      s.is_online = true;
      addEventLog('NIGHT_MODE', 'Trời Tối - Bật Đèn LED', 'LDR DO kích hoạt -> Tự động bật đèn LED an toàn', 'environment');
      break;

    case 'sos_emergency':
      t.tilt_angle = 8.0;
      s.sos = true;
      s.fall_alert = false;
      s.is_online = true;
      addEventLog('SOS_EVENT', 'BÁO ĐỘNG SOS KHẨN CẤP', 'Người dùng nhấn giữ nút SOS 3 giây gọi trợ giúp', 'danger');
      break;

    case 'cane_fall':
      t.tilt_angle = 88.0;
      s.sos = false;
      s.fall_alert = true;
      s.is_online = true;
      addEventLog('CANE_FALL', 'Nghi Ngờ Gậy Bị Ngã / Đổ', `Góc nghiêng gậy ≥${TILT_WARNING_DEG}° liên tục 10 giây`, 'warning');
      break;

    case 'geofence_out':
      t.latitude = DEFAULT_COORDS.lat + 0.0055;
      t.longitude = DEFAULT_COORDS.lng + 0.0055;
      t.gps_valid = true;
      s.sos = false;
      s.fall_alert = false;
      s.is_online = true;
      addEventLog('GEOFENCE_ALERT', 'Rời Khỏi Vùng An Toàn', 'Vị trí gậy đã vượt quá bán kính bảo vệ 350m', 'warning');
      if (map) map.panTo([t.latitude, t.longitude]);
      break;

    case 'offline':
      s.is_online = false;
      addEventLog('STATUS_OFFLINE', 'Mất Kết Nối Thiết Bị', 'Broker MQTT kích hoạt Last Will and Testament (LWT)', 'warning');
      break;
  }

  syncSlidersFromState();
  updateUI();
}

function syncSlidersFromState() {
  const t = state.telemetry;
  const s = state.safety;

  const sliderDist = document.getElementById('slider-dist');
  const sliderWater = document.getElementById('slider-water');
  const sliderLight = document.getElementById('slider-light');
  const chkWater = document.getElementById('chk-water');
  const chkSos = document.getElementById('chk-sos');
  const chkLed = document.getElementById('chk-led');

  if (sliderDist) sliderDist.value = (t.distance_cm !== null && t.distance_cm !== undefined) ? t.distance_cm : 50;
  if (sliderWater) sliderWater.value = t.water_adc || 300;
  if (sliderLight) sliderLight.value = t.light_level || 0;
  if (chkWater) chkWater.checked = Boolean(t.water_detected);
  if (chkSos) chkSos.checked = s.sos;
  if (chkLed) chkLed.checked = t.led_on;

  if (document.getElementById('lbl-slider-dist')) {
    document.getElementById('lbl-slider-dist').textContent = (t.distance_cm !== null) ? `${Number(t.distance_cm).toFixed(1)} cm` : '--';
  }
}

// ============================================================================
// LẮNG NGHE SỰ KIỆN GIAO DIỆN
// ============================================================================
function setupEventListeners() {
  document.querySelectorAll('.btn-sim-preset').forEach(btn => {
    btn.addEventListener('click', () => {
      applyScenario(btn.dataset.scenario);
    });
  });

  const sliderDist = document.getElementById('slider-dist');
  if (sliderDist) {
    sliderDist.addEventListener('input', (e) => {
      if (backendManager.isLive) return;
      const val = parseFloat(e.target.value);
      state.telemetry.distance_cm = val;
      document.getElementById('lbl-slider-dist').textContent = `${val.toFixed(1)} cm`;
      updateUI();
    });
  }

  const sliderWater = document.getElementById('slider-water');
  if (sliderWater) {
    sliderWater.addEventListener('input', (e) => {
      if (backendManager.isLive) return;
      const val = parseInt(e.target.value);
      state.telemetry.water_adc = val;
      state.telemetry.water_detected = val >= 250;
      document.getElementById('lbl-slider-water').textContent = `${val} ADC`;
      document.getElementById('chk-water').checked = state.telemetry.water_detected;
      updateUI();
    });
  }

  const sliderLight = document.getElementById('slider-light');
  if (sliderLight) {
    sliderLight.addEventListener('input', (e) => {
      if (backendManager.isLive) return;
      const val = parseInt(e.target.value);
      state.telemetry.light_level = val;
      state.telemetry.led_on = (val < 1600);
      document.getElementById('lbl-slider-light').textContent = `${val} ADC`;
      document.getElementById('chk-led').checked = state.telemetry.led_on;
      updateUI();
    });
  }

  const chkWater = document.getElementById('chk-water');
  if (chkWater) {
    chkWater.addEventListener('change', (e) => {
      if (backendManager.isLive) return;
      state.telemetry.water_detected = e.target.checked;
      state.telemetry.water_adc = e.target.checked ? 2800 : 350;
      updateUI();
    });
  }

  const chkSos = document.getElementById('chk-sos');
  if (chkSos) {
    chkSos.addEventListener('change', (e) => {
      if (backendManager.isLive) return;
      state.safety.sos = e.target.checked;
      updateUI();
    });
  }

  const chkLed = document.getElementById('chk-led');
  if (chkLed) {
    chkLed.addEventListener('change', (e) => {
      if (backendManager.isLive) return;
      state.telemetry.led_on = e.target.checked;
      updateUI();
    });
  }

  const btnDismissAlert = document.getElementById('btn-dismiss-alert');
  if (btnDismissAlert) {
    btnDismissAlert.addEventListener('click', async () => {
      btnDismissAlert.disabled = true;
      btnDismissAlert.textContent = 'Đang gửi lệnh...';
      let remoteCancelled = !backendManager.isLive;
      if (backendManager.isLive) {
        try {
          const response = await fetch(`${backendManager.targetUrl}/api/devices/${backendManager.deviceId}/commands/cancel-sos`, {
            method: 'POST',
            cache: 'no-store'
          });
          remoteCancelled = response.ok;
        } catch (error) {
          console.error('Không gửi được lệnh hủy SOS:', error);
        }
      }
      if (!remoteCancelled) {
        btnDismissAlert.disabled = false;
        btnDismissAlert.textContent = 'Xác Nhận & Tắt Còi';
        addEventLog('ALERT_DISMISS_FAILED', 'Chưa gửi được lệnh tắt còi', 'Kiểm tra backend/MQTT rồi thử lại', 'warning');
        return;
      }
      state.safety.sos = false;
      state.safety.fall_alert = false;
      if (!backendManager.isLive) {
        state.telemetry.water_detected = false;
        state.telemetry.water_adc = 300;
      }
      addEventLog('ALERT_DISMISSED', 'Đã tắt còi cảnh báo', 'Người giám sát đã bấm xác nhận trên dashboard', 'info');
      syncSlidersFromState();
      updateUI();
      btnDismissAlert.disabled = false;
      btnDismissAlert.textContent = 'Xác Nhận & Tắt Còi';
    });
  }

  const btnCenterMap = document.getElementById('btn-center-map');
  if (btnCenterMap) {
    btnCenterMap.addEventListener('click', () => {
      if (map) {
        const lat = state.telemetry.latitude !== null ? state.telemetry.latitude : DEFAULT_COORDS.lat;
        const lng = state.telemetry.longitude !== null ? state.telemetry.longitude : DEFAULT_COORDS.lng;
        map.setView([lat, lng], 17);
      }
    });
  }

  const btnToggleGeofence = document.getElementById('btn-toggle-geofence');
  if (btnToggleGeofence) {
    btnToggleGeofence.textContent = state.geofence.enabled ? '⭕ Hàng Rào: BẬT' : '⭕ Hàng Rào: TẮT';
    btnToggleGeofence.classList.toggle('active', state.geofence.enabled);
    btnToggleGeofence.addEventListener('click', () => {
      state.geofence.enabled = !state.geofence.enabled;
      state.config.geofence_visible = state.geofence.enabled;
      saveGeofenceSettings();
      btnToggleGeofence.textContent = state.geofence.enabled ? '⭕ Hàng Rào: BẬT' : '⭕ Hàng Rào: TẮT';
      if (geofenceCircle && map) {
        if (state.geofence.enabled) {
          map.addLayer(geofenceCircle);
          btnToggleGeofence.classList.add('active');
        } else {
          map.removeLayer(geofenceCircle);
          btnToggleGeofence.classList.remove('active');
        }
      }
      updateUI();
    });
  }

  const radiusInput = document.getElementById('input-geofence-radius');
  if (radiusInput) {
    radiusInput.value = String(state.geofence.radius);
    radiusInput.addEventListener('change', () => {
      const radius = Math.round(Number(radiusInput.value));
      if (!Number.isFinite(radius) || radius < 20 || radius > 50000) {
        radiusInput.value = String(state.geofence.radius);
        return;
      }
      state.geofence.radius = radius;
      if (geofenceCircle) geofenceCircle.setRadius(radius);
      saveGeofenceSettings();
      updateUI();
    });
  }

  const btnSetGeofenceCurrent = document.getElementById('btn-set-geofence-current');
  if (btnSetGeofenceCurrent) {
    btnSetGeofenceCurrent.addEventListener('click', () => {
      const { latitude, longitude, gps_valid } = state.telemetry;
      if (!gps_valid || latitude === null || longitude === null) {
        alert('Chưa có GPS FIX hợp lệ để đặt tâm hàng rào.');
        return;
      }
      setGeofenceCenter(latitude, longitude);
      if (map) map.setView(state.geofence.center, Math.max(map.getZoom(), 16));
    });
  }

  const btnPickGeofenceCenter = document.getElementById('btn-pick-geofence-center');
  if (btnPickGeofenceCenter) {
    btnPickGeofenceCenter.addEventListener('click', () => {
      state.geofence.pickMode = !state.geofence.pickMode;
      btnPickGeofenceCenter.classList.toggle('geofence-pick-mode', state.geofence.pickMode);
      btnPickGeofenceCenter.textContent = state.geofence.pickMode
        ? 'Đang chọn... (bấm lên bản đồ)'
        : 'Chọn tâm trên bản đồ';
    });
  }

  const btnClearPath = document.getElementById('btn-clear-path');
  if (btnClearPath) {
    btnClearPath.addEventListener('click', () => {
      state.path_history = [];
      if (pathPolyline) pathPolyline.setLatLngs([]);
    });
  }

  document.querySelectorAll('.filter-btn').forEach(btn => {
    btn.addEventListener('click', () => {
      document.querySelectorAll('.filter-btn').forEach(b => b.classList.remove('active'));
      btn.classList.add('active');
      activeFilter = btn.dataset.filter;
      renderEventList();
    });
  });

  const btnExportLog = document.getElementById('btn-export-log');
  if (btnExportLog) {
    btnExportLog.addEventListener('click', () => {
      const dataStr = "data:text/json;charset=utf-8," + encodeURIComponent(JSON.stringify(state.events, null, 2));
      const downloadAnchor = document.createElement('a');
      downloadAnchor.setAttribute("href", dataStr);
      downloadAnchor.setAttribute("download", `smartcane_events_${Date.now()}.json`);
      document.body.appendChild(downloadAnchor);
      downloadAnchor.click();
      downloadAnchor.remove();
    });
  }

  const btnOpenModal = document.getElementById('btn-open-modal');
  const btnCloseModal = document.getElementById('btn-close-modal');
  const modalOverlay = document.getElementById('modal-overlay');

  if (btnOpenModal && modalOverlay) {
    btnOpenModal.addEventListener('click', () => modalOverlay.classList.add('active'));
  }
  if (btnCloseModal && modalOverlay) {
    btnCloseModal.addEventListener('click', () => modalOverlay.classList.remove('active'));
  }
  if (modalOverlay) {
    modalOverlay.addEventListener('click', (e) => {
      if (e.target === modalOverlay) modalOverlay.classList.remove('active');
    });
  }

  const btnToggleSound = document.getElementById('btn-toggle-sound');
  if (btnToggleSound) {
    btnToggleSound.addEventListener('click', () => {
      state.config.sound_enabled = !state.config.sound_enabled;
      btnToggleSound.textContent = state.config.sound_enabled ? '🔊 Âm Báo: BẬT' : '🔇 Âm Báo: TẮT';
      btnToggleSound.classList.toggle('active', state.config.sound_enabled);
    });
  }

  const btnToggleBackend = document.getElementById('btn-toggle-backend');
  if (btnToggleBackend) {
    btnToggleBackend.addEventListener('click', () => {
      if (backendManager.isLive) {
        backendManager.disconnect();
      } else {
        const modal = document.getElementById('modal-overlay');
        if (modal) modal.classList.add('active');
        const inputUrl = document.getElementById('input-backend-url');
        if (inputUrl) inputUrl.focus();
      }
    });
  }

  const btnConnectBackend = document.getElementById('btn-connect-backend');
  if (btnConnectBackend) {
    btnConnectBackend.addEventListener('click', () => {
      const input = document.getElementById('input-backend-url');
      const url = input ? input.value.trim() : 'http://localhost:8081';
      backendManager.connect(url);
    });
  }

  const btnDisconnectBackend = document.getElementById('btn-disconnect-backend');
  if (btnDisconnectBackend) {
    btnDisconnectBackend.addEventListener('click', () => {
      backendManager.disconnect();
    });
  }
}

// ============================================================================
// QUẢN LÝ KẾT NỐI BACKEND THẬT (LIVE MODE: SSE STREAM + REST API)
// ============================================================================
const backendManager = {
  isLive: false,
  sseConnected: false,
  eventSource: null,
  pollTimer: null,
  reconnectTimer: null,
  pollInFlight: false,
  reconnectDelay: 1000,
  requestTimeoutMs: 5000,
  targetUrl: window.SMARTCANE_CONFIG.apiBaseUrl,
  deviceId: window.SMARTCANE_CONFIG.deviceId,

  updateBadge(status, text, color) {
    const dot = document.getElementById('backend-status-dot');
    const label = document.getElementById('backend-status-text');
    const msg = document.getElementById('backend-conn-status-msg');

    if (dot) dot.style.background = color;
    if (label) label.textContent = text;
    if (msg) {
      msg.textContent = `• Trạng thái: ${status}`;
      msg.style.color = color;
    }
  },

  async fetchJson(url) {
    const controller = new AbortController();
    const timeout = setTimeout(() => controller.abort(), this.requestTimeoutMs);
    try {
      const response = await fetch(url, { signal: controller.signal, cache: 'no-store' });
      if (!response.ok) throw new Error(`HTTP ${response.status}`);
      return await response.json();
    } finally {
      clearTimeout(timeout);
    }
  },

  scheduleReconnect() {
    if (this.reconnectTimer || !this.targetUrl) return;
    const delay = this.reconnectDelay;
    this.reconnectDelay = Math.min(this.reconnectDelay * 2, 15000);
    this.reconnectTimer = setTimeout(() => {
      this.reconnectTimer = null;
      this.connect(this.targetUrl);
    }, delay);
  },

  async connect(url) {
    this.disconnect();
    let baseUrl = (url || this.targetUrl).trim();
    if (baseUrl.endsWith('/')) baseUrl = baseUrl.slice(0, -1);
    // Replace ws:// or wss:// if accidentally typed
    baseUrl = baseUrl.replace(/^ws:\/\//i, 'http://').replace(/^wss:\/\//i, 'https://');
    this.targetUrl = baseUrl;

    this.updateBadge('Đang kết nối tới ' + this.targetUrl + '...', 'Đang kết nối...', '#38bdf8');

    try {
      // 1. Initial Health Check via REST /status
      const statusJson = await this.fetchJson(`${this.targetUrl}/api/devices/${this.deviceId}/status`);
      state.safety.is_online = Boolean(statusJson.online);

      // 2. Fetch Latest Telemetry via REST
      try {
        const latestJson = await this.fetchJson(`${this.targetUrl}/api/devices/${this.deviceId}/telemetry/latest`);
        // The latest database row may be stale. Keep the online flag from
        // /status instead of treating a cached row as a live packet.
        this.handleIncomingTelemetry(latestJson, false);
      } catch (e) {
        console.warn('[Backend] Chưa có bản ghi telemetry trong DB:', e);
      }

      // 3. Fetch Recent Incidents via REST
      try {
        const incList = await this.fetchJson(`${this.targetUrl}/api/devices/${this.deviceId}/incidents?limit=20`);
        {
          if (Array.isArray(incList) && incList.length > 0) {
            // Apply latest incident state only if it occurred recently (within 15 minutes)
            const latestInc = incList[0];
            const incAgeMs = latestInc.receivedAt ? (Date.now() - new Date(latestInc.receivedAt).getTime()) : 0;
            const isFresh = incAgeMs < 15 * 60 * 1000;
            // An offline device must not be shown as a currently active SOS
            // based only on an old database incident. Keep the last telemetry
            // values for diagnosis, but clear the live alarm state.
            if (isFresh && Boolean(statusJson.online)) {
              if (latestInc.type === 'SOS') {
                state.safety.sos = true;
                state.safety.fall_alert = false;
              } else if (latestInc.type === 'CANE_FALL_ALERT') {
                state.safety.fall_alert = true;
                state.safety.sos = false;
              } else if (latestInc.type === 'CANCEL') {
                state.safety.sos = false;
                state.safety.fall_alert = false;
              }
            } else {
              state.safety.sos = false;
              state.safety.fall_alert = false;
            }
            // Populate incident list into event log
            incList.slice().reverse().forEach(inc => {
              const category = (inc.type === 'SOS') ? 'danger' : ((inc.type === 'CANE_FALL_ALERT') ? 'warning' : 'info');
              const timeStr = inc.receivedAt ? new Date(inc.receivedAt).toLocaleTimeString('vi-VN') : null;
              addEventLog(inc.type, `Sự kiện ${inc.type}`, `Mã sự kiện: ${inc.eventId}`, category, timeStr);
            });
          }
        }
      } catch (e) {
        console.warn('[Backend] Lỗi lấy danh sách incidents:', e);
      }

      // 4. Mark LIVE mode as ACTIVE
      this.isLive = true;
      this.updateBadge('Đã kết nối tới ' + this.targetUrl, this.deviceId.includes('-sim-') ? 'SIMULATOR' : 'Trực Tuyến (LIVE)', '#10b981');
      addEventLog('BACKEND_CONNECTED', 'Kết nối Backend LIVE thành công', `Đã kết nối Spring Boot (${this.targetUrl}) qua SSE Stream & REST`, 'info');

      // 5. Connect SSE Stream (/api/devices/{id}/stream)
      this.initSseStream();

      // 6. REST polling is only a fallback while SSE is unavailable.
      this.startPollingFallback();

      updateUI();
    } catch (err) {
      console.warn('[Backend] Không thể kết nối tới Backend:', err);
      this.isLive = false;
      this.updateBadge('Không thể kết nối Backend (Cổng 8081). Vui lòng chạy backend Spring Boot trước!', 'Mô Phỏng (Mock)', '#ef4444');
      this.scheduleReconnect();
    }
  },

  startPollingFallback() {
    if (this.pollTimer || this.sseConnected) return;
    this.pollTimer = setInterval(() => {
      if (!this.sseConnected) this.pollLatestData();
    }, 8000);
  },

  initSseStream() {
    if (typeof EventSource === 'undefined') {
      console.warn('Trình duyệt không hỗ trợ EventSource. Dùng REST polling.');
      return;
    }

    const sseUrl = `${this.targetUrl}/api/devices/${this.deviceId}/stream`;
    try {
      this.eventSource = new EventSource(sseUrl);

      this.eventSource.addEventListener('connected', (e) => {
        this.sseConnected = true;
        if (this.pollTimer) {
          clearInterval(this.pollTimer);
          this.pollTimer = null;
        }
        console.log('[SSE] Connected to device stream:', e.data);
      });

      this.eventSource.addEventListener('status', (e) => {
        try {
          const data = JSON.parse(e.data);
          state.safety.is_online = Boolean(data.online);
          updateUI();
        } catch (ex) {
          console.warn('[SSE] Lỗi parse status:', ex);
        }
      });

      this.eventSource.addEventListener('telemetry', (e) => {
        try {
          const data = JSON.parse(e.data);
          this.handleIncomingTelemetry(data);
        } catch (ex) {
          console.warn('[SSE] Lỗi parse telemetry:', ex);
        }
      });

      this.eventSource.addEventListener('incident', (e) => {
        try {
          const data = JSON.parse(e.data);
          this.handleIncomingIncident(data);
        } catch (ex) {
          console.warn('[SSE] Lỗi parse incident:', ex);
        }
      });

      this.eventSource.addEventListener('heartbeat', (e) => {
        // Heartbeat keeps connection alive
      });

      this.eventSource.onerror = (err) => {
        this.sseConnected = false;
        this.startPollingFallback();
        console.warn('[SSE] Mất kết nối SSE stream, tự động kết nối lại...');
        if (this.isLive) {
          state.safety.is_online = false;
          this.updateBadge('Đang kết nối lại SSE...', 'Tái kết nối...', '#eab308');
          updateUI();
          this.scheduleReconnect();
        }
      };
    } catch (e) {
      console.warn('[SSE] Lỗi khởi tạo EventSource:', e);
    }
  },

  async pollLatestData() {
    if (!this.isLive || this.pollInFlight) return;
    this.pollInFlight = true;
    try {
      const s = await this.fetchJson(`${this.targetUrl}/api/devices/${this.deviceId}/status`);
      state.safety.is_online = Boolean(s.online);
      const data = await this.fetchJson(`${this.targetUrl}/api/devices/${this.deviceId}/telemetry/latest`);
      // Online/offline is decided by the dedicated freshness endpoint above.
      this.handleIncomingTelemetry(data, false);
      this.reconnectDelay = 1000;
    } catch (e) {
      if (this.isLive) {
        state.safety.is_online = false;
        this.updateBadge('Mất kết nối backend server', 'Mất mạng', '#ef4444');
        updateUI();
        this.scheduleReconnect();
      }
    } finally {
      this.pollInFlight = false;
    }
  },

  disconnect() {
    if (this.reconnectTimer) {
      clearTimeout(this.reconnectTimer);
      this.reconnectTimer = null;
    }
    if (this.eventSource) {
      try { this.eventSource.close(); } catch (e) {}
      this.eventSource = null;
    }
    this.sseConnected = false;
    if (this.pollTimer) {
      clearInterval(this.pollTimer);
      this.pollTimer = null;
    }
    this.isLive = false;
    this.updateBadge('Đang hoạt động ở chế độ Mô Phỏng (Mock)', 'Mô Phỏng (Mock)', '#eab308');
    updateUI();
  },

  handleIncomingTelemetry(payload, markOnline = true) {
    if (!payload || typeof payload !== 'object') return;
    const t = state.telemetry;
    const shared = window.SmartCaneShared.telemetry(payload);

    // Map fields supporting both Java camelCase and MQTT snake_case
    t.device_id = payload.deviceId || payload.device_id || this.deviceId;

    const rawDist = (payload.distanceCm !== undefined) ? payload.distanceCm : payload.distance_cm;
    t.distance_cm = (rawDist !== undefined && rawDist !== null) ? parseFloat(rawDist) : null;

    const rawDown = (payload.downDistanceCm !== undefined) ? payload.downDistanceCm : payload.distance_down_cm;
    t.distance_down_cm = (rawDown !== undefined && rawDown !== null) ? parseFloat(rawDown) : null;

    const rawTilt = (payload.tiltAngle !== undefined) ? payload.tiltAngle
      : (payload.tilt_angle !== undefined ? payload.tilt_angle : payload.pitch);
    t.tilt_angle = (rawTilt !== undefined && rawTilt !== null) ? parseFloat(rawTilt) : null;

    const rawWater = (payload.waterDetected !== undefined) ? payload.waterDetected : payload.water_detected;
    t.water_detected = (rawWater !== undefined && rawWater !== null) ? Boolean(rawWater) : null;

    const rawWaterAdc = (payload.waterAdc !== undefined) ? payload.waterAdc : payload.water_adc;
    if (rawWaterAdc !== undefined && rawWaterAdc !== null) t.water_adc = parseInt(rawWaterAdc);

    const rawLight = (payload.lightLevel !== undefined) ? payload.lightLevel : payload.light_level;
    t.light_level = (rawLight !== undefined && rawLight !== null) ? parseInt(rawLight) : 0;

    const rawLed = (payload.ledOn !== undefined) ? payload.ledOn : payload.led_on;
    t.led_on = (rawLed !== undefined && rawLed !== null) ? Boolean(rawLed) : false;

    const rawGps = (payload.gpsValid !== undefined) ? payload.gpsValid : payload.gps_valid;
    t.gps_valid = Boolean(rawGps);

    const rawMotor = (payload.motorOn !== undefined) ? payload.motorOn : payload.motor_on;
    t.motor_on = (rawMotor !== undefined && rawMotor !== null) ? Boolean(rawMotor) : false;

    const wasFallWarning = t.fall_warning;
    const rawFallWarning = (payload.fallWarning !== undefined) ? payload.fallWarning : payload.fall_warning;
    t.fall_warning = (rawFallWarning !== undefined && rawFallWarning !== null) ? Boolean(rawFallWarning) : false;
    if (t.fall_warning && !wasFallWarning) t.fall_warning_started_at = Date.now();
    if (!t.fall_warning) t.fall_warning_started_at = null;
    const rawSos = (payload.sosActive !== undefined) ? payload.sosActive : payload.sos_active;
    if (rawSos !== undefined && rawSos !== null) state.safety.sos = Boolean(rawSos);
    const rawRemaining = (payload.fallWarningRemainingMs !== undefined)
      ? payload.fallWarningRemainingMs : payload.fall_warning_remaining_ms;
    t.fall_warning_remaining_ms = (rawRemaining !== undefined && rawRemaining !== null)
      ? Number(rawRemaining) : 0;

    const rawLat = payload.latitude;
    t.latitude = (rawLat !== undefined && rawLat !== null) ? parseFloat(rawLat) : null;

    const rawLng = payload.longitude;
    t.longitude = (rawLng !== undefined && rawLng !== null) ? parseFloat(rawLng) : null;

    const rawVolt = shared.batteryVoltage;
    t.battery_voltage = (rawVolt !== undefined && rawVolt !== null) ? parseFloat(rawVolt) : null;

    const rawPercent = shared.batteryPercent;
    t.battery_percent = rawPercent == null ? null : Number(rawPercent);
    t.timestamp = payload.receivedAt || payload.timestamp || null;
    if (markOnline) state.safety.is_online = true;

    syncSlidersFromState();
    updateUI();
  },

  handleIncomingIncident(payload) {
    if (!payload || typeof payload !== 'object') return;
    const type = payload.type;
    const eventId = payload.eventId || payload.event_id || 'unknown';
    const timeStr = payload.receivedAt ? new Date(payload.receivedAt).toLocaleTimeString('vi-VN') : null;

    if (type === 'SOS') {
      state.safety.sos = true;
      state.safety.fall_alert = false;
      addEventLog('SOS', '🚨 BÁO ĐỘNG SOS KHẨN CẤP', `Thiết bị gửi sự kiện SOS (Mã: ${eventId})`, 'danger', timeStr);
    } else if (type === 'CANE_FALL_ALERT') {
      state.safety.fall_alert = true;
      state.safety.sos = false;
      addEventLog('CANE_FALL_ALERT', '⚠️ CẢNH BÁO: NGHI NGỜ GẬY BỊ NGÃ', `MPU6050 phát hiện gậy nghiêng ≥${TILT_WARNING_DEG}° liên tục 10 giây (Mã: ${eventId})`, 'warning', timeStr);
    } else if (type === 'CANCEL') {
      state.safety.sos = false;
      state.safety.fall_alert = false;
      addEventLog('CANCEL', '✓ ĐÃ HỦY CẢNH BÁO KHẨN CẤP', `Người dùng nhấn ngắn SOS để tắt còi (Mã: ${eventId})`, 'info', timeStr);
    }

    updateUI();
  }
};

// ============================================================================
// KHỞI ĐỘNG ỨNG DỤNG
// ============================================================================
window.addEventListener('DOMContentLoaded', () => {
  initMap();
  setupEventListeners();

  addEventLog('SYSTEM_BOOT', 'Hệ thống Smart Cane sẵn sàng', 'Bảng điều khiển IoT PTIT đã sẵn sàng', 'info');

  syncSlidersFromState();
  updateUI();

  // Tự động kết nối LIVE tới Backend Spring Boot nếu đang hoạt động
  if (window.SMARTCANE_CONFIG.mode === 'live') backendManager.connect(window.SMARTCANE_CONFIG.apiBaseUrl);

  // Simulation jitter only runs when NOT in Live mode
  setInterval(() => {
    if (!backendManager.isLive && state.safety.is_online) {
      state.telemetry.timestamp = new Date().toISOString();
      const jitter = (Math.random() - 0.5) * 2;
      state.telemetry.distance_cm = Math.max(15, Math.min(220, state.telemetry.distance_cm + jitter * 0.5));
      updateUI();
    }
  }, 2500);

  // The fall countdown is a local UI animation, not a side effect of
  // telemetry arrival.  Keep it moving even during a temporary network lag.
  setInterval(() => {
    if (state.safety.is_online && state.telemetry.fall_warning) updateUI();
  }, 250);

  // The header clock is local UI time, not the timestamp of the last MQTT packet.
  setInterval(() => {
    const lastSync = document.getElementById('last-sync-time');
    if (lastSync) lastSync.textContent = new Date().toLocaleTimeString('vi-VN');
  }, 1000);
});
