import { Capacitor, registerPlugin } from '@capacitor/core';
import { Geolocation } from '@capacitor/geolocation';

const VoiceAssistant = registerPlugin('VoiceAssistant');
const isNative = Capacitor.isNativePlatform();
const $ = id => document.getElementById(id);

const STORAGE = {
  server: 'sc_server_url',
  device: 'sc_device_id',
  phone: 'sc_emergency_phone',
  uiMode: 'sc_ui_mode',
  tts: 'sc_tts_enabled',
  alarm: 'sc_alarm_enabled'
};

const state = {
  server: (localStorage.getItem(STORAGE.server) || 'http://192.168.1.100:8081').replace(/\/+$/, ''),
  deviceId: localStorage.getItem(STORAGE.device) || 'cane-01',
  phone: localStorage.getItem(STORAGE.phone) || '',
  uiMode: localStorage.getItem(STORAGE.uiMode) || 'caregiver',
  ttsEnabled: localStorage.getItem(STORAGE.tts) !== 'false',
  alarmEnabled: localStorage.getItem(STORAGE.alarm) !== 'false',
  handsFree: false,
  listening: false,
  online: false,
  telemetry: null,
  location: null,
  fence: null,
  fenceDraft: { lat: null, lon: null, radius: 200, enabled: false },
  activeIncident: null,
  seenEvents: new Set(),
  lastProactiveAlert: {},
  lastSpokenAt: 0,
  lastActionSpeakAt: 0,
  prevDark: null,
  prevOnline: null,
  currentMode: 'OUTDOOR',
  sse: null,
  pollTimer: null,
  geoTimer: null,
  phoneFix: null,
  toastTimer: null,
  map: null,
  caneMarker: null,
  accuracyCircle: null,
  fenceCircle: null,
  pathLayer: null,
  pathVisible: false
};

/* ================= HELPERS ================= */

function showToast(text) {
  const el = $('toast');
  el.textContent = text;
  el.hidden = false;
  clearTimeout(state.toastTimer);
  state.toastTimer = setTimeout(() => { el.hidden = true; }, 2600);
}

function formatTime(iso) {
  if (!iso) return '';
  const d = new Date(iso);
  return isNaN(d.getTime()) ? '' : d.toLocaleTimeString('vi-VN', { hour: '2-digit', minute: '2-digit', second: '2-digit' });
}

function formatDateTime(iso) {
  if (!iso) return '';
  const d = new Date(iso);
  return isNaN(d.getTime()) ? '' : d.toLocaleString('vi-VN', { hour: '2-digit', minute: '2-digit', day: '2-digit', month: '2-digit' });
}

function normalizeServer(raw) {
  const trimmed = (raw || '').trim().replace(/\/+$/, '');
  if (!trimmed) return '';
  const withProto = /^https?:\/\//i.test(trimmed) ? trimmed : `http://${trimmed}`;
  const url = new URL(withProto);
  return url.origin;
}

async function api(path, method = 'GET', body = undefined) {
  if (!state.server) throw new Error('Chưa nhập địa chỉ máy chủ');
  const controller = new AbortController();
  const timer = setTimeout(() => controller.abort(), 7000);
  try {
    const res = await fetch(state.server + path, {
      method,
      headers: { 'Content-Type': 'application/json' },
      body: body === undefined ? undefined : JSON.stringify(body),
      signal: controller.signal,
      cache: 'no-store'
    });
    if (!res.ok) throw Object.assign(new Error(`HTTP ${res.status}`), { status: res.status });
    return res.status === 204 ? null : res.json();
  } finally {
    clearTimeout(timer);
  }
}

/* ================= NATIVE VOICE & ALERT BRIDGE ================= */

function speak(text, flush = true) {
  if (!text) return;
  if (isNative) {
    VoiceAssistant.speak({ text, flush }).catch(() => {});
  } else if ('speechSynthesis' in window) {
    if (flush) window.speechSynthesis.cancel();
    const u = new SpeechSynthesisUtterance(text);
    u.lang = 'vi-VN';
    window.speechSynthesis.speak(u);
  }
}

function vibrateShort(durationMs = 60) {
  if (isNative) {
    VoiceAssistant.vibrateShort({ durationMs }).catch(() => {});
  } else if (navigator.vibrate) {
    navigator.vibrate(durationMs);
  }
}

function triggerEmergencyAlarm(title, message) {
  if (isNative) {
    VoiceAssistant.triggerAlarm({
      title,
      message,
      vibrate: state.alarmEnabled,
      ringtone: state.alarmEnabled,
      speak: state.ttsEnabled
    }).catch(() => {});
  } else {
    if (state.alarmEnabled && navigator.vibrate) navigator.vibrate([400, 150, 400]);
    if (state.ttsEnabled) speak(message, true);
  }
}

function stopEmergencyAlarm() {
  if (isNative) {
    VoiceAssistant.stopAlarm().catch(() => {});
  } else if ('speechSynthesis' in window) {
    window.speechSynthesis.cancel();
  }
}

function dialEmergency(direct = false) {
  if (!state.phone) {
    if (state.uiMode === 'blind') {
      replyVoice('Chưa cài đặt số điện thoại người thân.');
    } else {
      showToast('Vui lòng nhập SĐT khẩn cấp trong Cài đặt');
      switchTab('tab-settings');
    }
    return;
  }
  if (isNative) {
    VoiceAssistant.dialPhone({ phone: state.phone, direct: direct === true }).catch(() => {});
  } else {
    window.location.href = `tel:${encodeURIComponent(state.phone)}`;
  }
}

function openExternalMaps() {
  const lat = state.location?.latitude ?? state.telemetry?.latitude;
  const lon = state.location?.longitude ?? state.telemetry?.longitude;
  if (lat == null || lon == null) {
    showToast('Chưa có tọa độ GPS của gậy');
    return;
  }
  if (isNative) {
    VoiceAssistant.openMaps({ lat, lon, label: 'Vị trí gậy thông minh' }).catch(() => {});
  } else {
    window.open(`https://www.google.com/maps/search/?api=1&query=${lat},${lon}`, '_blank');
  }
}

/* ================= VOICE RECOGNITION & COMMAND PARSER ================= */

let webRecognition = null;

function setMicVisual(listening, statusText) {
  state.listening = listening;
  $('voice-mic-btn').classList.toggle('listening', listening);
  $('voice-mic-label').textContent = listening ? 'Đang nghe…' : 'Chạm để nói';
  if (statusText) $('voice-heard').textContent = statusText;
}

async function startVoiceListening() {
  if (state.listening) {
    stopVoiceListening();
    return;
  }
  vibrateShort(50);
  if (isNative) {
    try {
      setMicVisual(true, 'Đang lắng nghe…');
      await VoiceAssistant.startListening();
    } catch (_) {
      setMicVisual(false, 'Chưa cấp quyền micro');
      speak('Vui lòng cấp quyền micro để sử dụng giọng nói.');
    }
    return;
  }
  const SR = window.SpeechRecognition || window.webkitSpeechRecognition;
  if (!SR) {
    showToast('Trình duyệt không hỗ trợ nhận dạng giọng nói');
    return;
  }
  webRecognition = new SR();
  webRecognition.lang = 'vi-VN';
  webRecognition.interimResults = true;
  webRecognition.onstart = () => setMicVisual(true, 'Đang lắng nghe…');
  webRecognition.onresult = event => {
    const res = event.results[event.results.length - 1];
    const text = res[0].transcript;
    $('voice-heard').textContent = `"${text}"`;
    if (res.isFinal) handleVoiceCommand(text);
  };
  webRecognition.onend = () => {
    setMicVisual(false);
    scheduleHandsFreeRestart();
  };
  webRecognition.onerror = () => setMicVisual(false);
  webRecognition.start();
}

function stopVoiceListening() {
  if (isNative) {
    VoiceAssistant.stopListening().catch(() => {});
  } else if (webRecognition) {
    try { webRecognition.stop(); } catch (_) {}
  }
  setMicVisual(false);
}

function scheduleHandsFreeRestart() {
  if (state.handsFree && state.uiMode === 'blind' && !state.listening) {
    setTimeout(() => {
      if (state.handsFree && state.uiMode === 'blind' && !state.listening) {
        startVoiceListening();
      }
    }, 2400);
  }
}

function removeAccents(str) {
  return (str || '').toLowerCase()
    .normalize('NFD').replace(/[\u0300-\u036f]/g, '')
    .replace(/đ/g, 'd').trim();
}

function replyVoice(message) {
  $('voice-reply').textContent = message;
  speak(message, true);
}

async function handleVoiceCommand(rawText) {
  const norm = removeAccents(rawText);
  $('voice-heard').textContent = `"${rawText}"`;

  try {
    if (norm.includes('tim gay') || norm.includes('gay o dau') || norm.includes('goi gay')) {
      await sendFindCane(true);
      replyVoice('Đang gọi gậy, hãy lắng nghe tiếng bíp.');
    } else if (norm.includes('trong nha')) {
      await sendCaneMode('INDOOR', true);
      replyVoice('Đã chuyển sang chế độ trong nhà, ngưỡng 30 xăng ti mét.');
    } else if (norm.includes('ngoai duong') || norm.includes('ra ngoai') || norm.includes('binh thuong')) {
      await sendCaneMode('OUTDOOR', true);
      replyVoice('Đã chuyển sang chế độ ngoài đường, ngưỡng 70 xăng ti mét.');
    } else if (norm.includes('yen tinh') || norm.includes('chi rung') || norm.includes('tat coi vat can')) {
      await sendCaneMode('SILENT', true);
      replyVoice('Đã chuyển sang chế độ yên tĩnh, chỉ rung tay cầm.');
    } else if (norm.includes('bat den')) {
      await sendLedMode('ON', true);
      replyVoice('Đã bật đèn định vị trên gậy.');
    } else if (norm.includes('tat den')) {
      await sendLedMode('OFF', true);
      replyVoice('Đã tắt đèn trên gậy.');
    } else if (norm.includes('den tu dong')) {
      await sendLedMode('AUTO', true);
      replyVoice('Đã bật chế độ đèn tự động theo ánh sáng.');
    } else if (norm.includes('cuu toi') || norm.includes('khan cap') || norm.includes('sos') || norm.includes('et o et')) {
      await triggerVoiceSos();
      replyVoice('Đã gửi tín hiệu khẩn cấp tới người thân, hãy giữ bình tĩnh.');
    } else if (norm.includes('huy bao dong') || norm.includes('tat bao dong') || norm.includes('toi an toan') || norm.includes('tat coi')) {
      await sendCancelSos(true);
      replyVoice('Đã tắt báo động.');
    } else if (norm.includes('goi nguoi than') || norm.includes('goi dien') || norm.includes('goi ve nha') || norm.includes('goi cho nguoi nha')) {
      if (!state.phone) {
        replyVoice('Chưa cài đặt số điện thoại người thân.');
      } else {
        replyVoice('Đang gọi cho người thân.');
        setTimeout(() => dialEmergency(true), 900);
      }
    } else if (norm.includes('trang thai') || norm.includes('kiem tra') || norm.includes('phia truoc') || norm.includes('o dau') || norm.includes('vung an toan')) {
      replyVoice(buildSpokenStatus());
    } else {
      replyVoice('Chưa rõ lệnh. Hãy nói: Tìm gậy, Trong nhà, Yên tĩnh, Bật đèn, Gọi người thân, Trạng thái, hoặc Cứu tôi.');
    }
  } catch (_) {
    replyVoice('Chưa kết nối được với máy chủ của gậy.');
  }
}

function activeFrontLimit() {
  if (state.currentMode === 'INDOOR') return 30;
  if (state.currentMode === 'SILENT') return 50;
  return 70;
}

function buildSpokenStatus() {
  if (!state.online || !state.telemetry) {
    return 'Gậy hiện chưa kết nối với máy chủ.';
  }
  const t = state.telemetry;
  const limit = activeFrontLimit();
  const modeText = state.currentMode === 'INDOOR' ? 'trong nhà' : state.currentMode === 'SILENT' ? 'yên tĩnh' : 'ngoài đường';
  const parts = [`Gậy đang kết nối ở chế độ ${modeText}`];
  if (t.distanceCm != null && t.distanceCm > 0 && t.distanceCm < limit) {
    parts.push(`có vật cản phía trước cách ${Math.round(t.distanceCm)} xăng ti mét`);
  } else {
    parts.push('phía trước thông thoáng');
  }
  if (t.downDistanceCm != null && t.downDistanceCm > 25) parts.push('chú ý có bậc sâu');
  if (t.tiltAngle != null && t.tiltAngle >= 45) parts.push(`gậy đang nghiêng ${Math.round(t.tiltAngle)} độ`);
  if (t.lightLevel === 1) parts.push('trời đang tối');
  if (state.fence?.enabled) {
    if (state.fence.state === 'OUTSIDE') parts.push('bạn đang ở ngoài vùng an toàn');
    else if (state.fence.state === 'INSIDE') parts.push('bạn đang ở trong vùng an toàn');
  }
  return parts.join(', ') + '.';
}

/* ================= PROACTIVE & ACTION VOICE FEEDBACK ================= */

function speakAction(message) {
  if (!message) return;
  $('voice-reply').textContent = message;
  state.lastActionSpeakAt = Date.now();
  state.lastSpokenAt = Date.now();
  if (state.ttsEnabled && !state.listening) {
    speak(message, true);
  }
}

function maybeProactiveSpeak(key, message, cooldownMs = 6000, urgent = false) {
  if (!state.ttsEnabled || state.listening) return false;
  const now = Date.now();
  if (!urgent && now - state.lastSpokenAt < 3500) return false;
  if (now - (state.lastProactiveAlert[key] || 0) < cooldownMs) return false;
  state.lastProactiveAlert[key] = now;
  state.lastSpokenAt = now;
  $('voice-reply').textContent = message;
  speak(message, urgent);
  return true;
}

/* ================= 2-WAY COMMANDS ================= */

async function sendFindCane(silent = false) {
  const id = encodeURIComponent(state.deviceId);
  await api(`/api/devices/${id}/commands/find-cane`, 'POST', { duration_s: 10 });
  vibrateShort(70);
  if (!silent) {
    showToast('Đang gọi gậy kêu còi và nháy đèn…');
    speakAction('Đang gọi gậy kêu còi và nháy đèn.');
  }
}

async function sendCaneMode(mode, silent = false) {
  const id = encodeURIComponent(state.deviceId);
  await api(`/api/devices/${id}/commands/mode`, 'POST', { mode });
  updateModeUI(mode);
  vibrateShort(50);
  const label = mode === 'INDOOR' ? 'Trong nhà, ngưỡng 30 xăng ti mét'
    : mode === 'SILENT' ? 'Yên tĩnh, chỉ rung tay cầm'
    : 'Ngoài đường, ngưỡng 70 xăng ti mét';
  if (!silent) {
    showToast(`Đã chuyển chế độ: ${mode === 'INDOOR' ? 'Trong nhà' : mode === 'SILENT' ? 'Yên tĩnh' : 'Ngoài đường'}`);
    speakAction(`Đã chuyển sang chế độ ${label}.`);
  }
}

async function sendLedMode(led, silent = false) {
  const id = encodeURIComponent(state.deviceId);
  await api(`/api/devices/${id}/commands/led`, 'POST', { led });
  updateLedUI(led);
  vibrateShort(40);
  const msg = led === 'ON' ? 'Đã bật đèn định vị trên gậy.'
    : led === 'OFF' ? 'Đã tắt đèn trên gậy.'
    : 'Đã chuyển đèn sang chế độ tự động.';
  if (!silent) {
    showToast(msg);
    speakAction(msg);
  }
}

async function sendReassure() {
  const id = encodeURIComponent(state.deviceId);
  const eventId = state.activeIncident?.eventId || null;
  await api(`/api/devices/${id}/commands/reassure`, 'POST', eventId ? { event_id: eventId } : {});
  stopEmergencyAlarm();
  $('alert-banner').hidden = true;
  state.activeIncident = null;
  vibrateShort(80);
  showToast('Đã gửi tín hiệu trấn an xuống gậy');
  speakAction('Đã gửi tín hiệu trấn an xuống gậy.');
  loadIncidents();
}

async function sendCancelSos(silent = false) {
  const id = encodeURIComponent(state.deviceId);
  await api(`/api/devices/${id}/commands/cancel-sos`, 'POST', {});
  stopEmergencyAlarm();
  $('alert-banner').hidden = true;
  state.activeIncident = null;
  vibrateShort(60);
  if (!silent) {
    showToast('Đã tắt còi báo động trên gậy');
    speakAction('Đã tắt còi báo động trên gậy.');
  }
}

async function triggerVoiceSos() {
  const id = encodeURIComponent(state.deviceId);
  let coords = {};
  try {
    const pos = await Geolocation.getCurrentPosition({ enableHighAccuracy: true, timeout: 4000, maximumAge: 15000 });
    coords = { latitude: pos.coords.latitude, longitude: pos.coords.longitude };
  } catch (_) {}
  await api(`/api/devices/${id}/commands/trigger-sos`, 'POST', coords);
  vibrateShort(150);
}

/* ================= LIVE TELEMETRY & SSE ================= */

function updateModeUI(mode) {
  if (!mode) return;
  state.currentMode = mode;
  const label = mode === 'INDOOR' ? 'Trong nhà' : mode === 'SILENT' ? 'Yên tĩnh' : 'Ngoài đường';
  $('cg-mode-badge').textContent = label;
  document.querySelectorAll('[data-cane-mode]').forEach(btn => {
    btn.classList.toggle('active', btn.dataset.caneMode === mode);
  });
}

function updateLedUI(led) {
  if (!led) return;
  document.querySelectorAll('[data-led-mode]').forEach(btn => {
    btn.classList.toggle('active', btn.dataset.ledMode === led);
  });
}

function renderOnline(online) {
  const next = !!online;
  if (state.prevOnline !== null && state.prevOnline !== next) {
    maybeProactiveSpeak('conn', next ? 'Gậy đã kết nối lại.' : 'Đã mất kết nối với gậy.', 8000, false);
  }
  state.prevOnline = next;
  state.online = next;
  $('conn-dot').classList.toggle('online', state.online);
  $('cg-online').textContent = state.online ? 'Đang hoạt động' : 'Ngoại tuyến';
  $('blind-conn-text').textContent = state.online ? 'Gậy đang kết nối' : 'Chưa kết nối gậy';
}

function renderTelemetry(raw) {
  if (!raw) return;
  const mapped = typeof SmartCaneShared !== 'undefined' ? SmartCaneShared.telemetry(raw) : raw;
  const t = { ...raw, ...mapped };
  state.telemetry = t;
  renderOnline(true);

  if (t.caneMode) updateModeUI(t.caneMode);
  if (t.ledMode) updateLedUI(t.ledMode);

  const limit = activeFrontLimit();
  const front = t.distanceCm;
  const down = t.downDistanceCm;
  const tilt = t.tiltAngle ?? raw.tiltAngle ?? raw.tilt_angle;
  const isDark = t.lightLevel === 1;
  const ledOn = !!t.ledOn;
  const fallWarning = !!t.fallWarning;

  const frontDanger = front != null && front > 0 && front < limit;
  const downDanger = down != null && down > 25;
  const tiltDanger = tilt != null && tilt >= 45;

  $('val-front').textContent = front != null && front > 0 ? `${Math.round(front)} cm` : 'Thông thoáng';
  $('card-front').className = 'sensor-item' + (frontDanger ? ' warn' : '');

  $('val-down').textContent = down != null && down > 0 ? `${Math.round(down)} cm` : 'Bình thường';
  $('card-down').className = 'sensor-item' + (downDanger ? ' danger' : '');

  $('val-tilt').textContent = tilt != null ? `${Number(tilt).toFixed(1)}°` : '—';
  $('card-tilt').className = 'sensor-item' + (fallWarning || (tilt != null && tilt >= 70) ? ' danger' : tiltDanger ? ' warn' : '');

  $('val-light').textContent = ledOn ? (isDark ? 'Trời tối · Đèn bật' : 'Đèn đang bật') : (isDark ? 'Trời tối' : 'Đủ sáng');
  $('card-light').className = 'sensor-item' + (isDark ? ' warn' : '');

  if (raw.latitude != null && raw.longitude != null && !state.phoneFix) {
    state.location = {
      latitude: raw.latitude,
      longitude: raw.longitude,
      accuracy_m: raw.locationAccuracyM || 15,
      source: raw.locationSource || 'GNSS',
      location_timestamp: raw.receivedAt || new Date().toISOString()
    };
    updateMapMarker();
  }

  // Full prioritized Vietnamese voice alerts (obstacles, drop, tilt, fall, dark)
  if (fallWarning) {
    maybeProactiveSpeak('fall', 'Cảnh báo, gậy đang bị nghiêng mạnh, hãy dựng thẳng hoặc bấm nút để hủy!', 5500, true);
  } else if (frontDanger && downDanger) {
    maybeProactiveSpeak('combo', `Chú ý, có vật cản phía trước cách ${Math.round(front)} xăng ti mét và bậc sâu!`, 5500, false);
  } else if (frontDanger) {
    maybeProactiveSpeak('front', `Chú ý, vật cản phía trước cách ${Math.round(front)} xăng ti mét!`, 5500, false);
  } else if (downDanger) {
    maybeProactiveSpeak('down', 'Chú ý, có bậc sâu phía trước!', 6000, false);
  } else if (tiltDanger) {
    maybeProactiveSpeak('tilt', `Chú ý, gậy đang bị nghiêng ${Math.round(tilt)} độ.`, 7000, false);
  }

  if (state.prevDark === false && isDark) {
    maybeProactiveSpeak('dark', 'Trời đang tối, đèn định vị đã bật.', 20000, false);
  }
  state.prevDark = isDark;
}

function handleIncomingIncident(incident, isLive = true) {
  if (!incident || !incident.eventId) return;
  if (isLive && state.seenEvents.has(incident.eventId)) return;
  state.seenEvents.add(incident.eventId);

  if (!isLive) return;

  if (incident.type === 'CANCEL') {
    stopEmergencyAlarm();
    $('alert-banner').hidden = true;
    state.activeIncident = null;
    speakAction('Đã tắt báo động an toàn.');
    loadIncidents();
    return;
  }

  const isSos = incident.type === 'SOS';
  const isFall = incident.type === 'CANE_FALL_ALERT';
  const isGeo = incident.type === 'GEOFENCE_ALERT';
  if (!isSos && !isFall && !isGeo) return;

  state.activeIncident = incident;
  const title = isSos ? 'KHẨN CẤP SOS' : isFall ? 'CẢNH BÁO NGÃ GẬY' : 'RỜI KHỎI VÙNG AN TOÀN';
  const desc = isSos
    ? 'Người sử dụng gậy đang cần hỗ trợ ngay lập tức!'
    : isFall
    ? 'Phát hiện gậy bị đổ quá thời gian an toàn!'
    : 'Người sử dụng gậy vừa di chuyển ra ngoài vùng an toàn!';

  $('alert-title').textContent = title;
  $('alert-time').textContent = formatTime(incident.receivedAt || new Date().toISOString());
  $('alert-desc').textContent = desc;
  $('alert-banner').hidden = false;

  if (state.uiMode === 'blind') {
    if (isSos) speakAction('Đã kích hoạt tín hiệu khẩn cấp SOS, đang gửi tới người thân!');
    else if (isFall) speakAction('Cảnh báo gậy bị đổ! Đã gửi tín hiệu khẩn cấp tới người thân!');
    else if (isGeo) speakAction('Cảnh báo, bạn vừa đi ra khỏi vùng an toàn!');
  } else {
    triggerEmergencyAlarm(title, desc);
  }
  loadIncidents();
  if (isGeo) loadGeofence();
}

function handleRemoteCommandEvent(cmd) {
  if (!cmd || !cmd.type) return;
  // Avoid double-speaking on the same phone that just tapped the button
  if (Date.now() - state.lastActionSpeakAt < 2500) return;
  if (cmd.type === 'FIND_CANE') {
    speakAction('Đang phát tín hiệu tìm gậy.');
  } else if (cmd.type === 'SET_MODE') {
    updateModeUI(cmd.mode);
    const label = cmd.mode === 'INDOOR' ? 'trong nhà' : cmd.mode === 'SILENT' ? 'yên tĩnh, chỉ rung' : 'ngoài đường';
    speakAction(`Gậy đã chuyển sang chế độ ${label}.`);
  } else if (cmd.type === 'SET_LED') {
    updateLedUI(cmd.led);
    const msg = cmd.led === 'ON' ? 'Đèn định vị đã bật.' : cmd.led === 'OFF' ? 'Đèn định vị đã tắt.' : 'Đèn đã chuyển sang chế độ tự động.';
    speakAction(msg);
  } else if (cmd.type === 'CANCEL_SOS') {
    stopEmergencyAlarm();
    $('alert-banner').hidden = true;
    speakAction('Báo động SOS đã được tắt.');
  }
}

function handleReassuranceEvent() {
  if (state.uiMode === 'blind') {
    vibrateShort(250);
    replyVoice('Người thân đã nhận được tín hiệu SOS và đang đến hỗ trợ bạn, hãy yên tâm chờ tại chỗ!');
  } else {
    stopEmergencyAlarm();
    $('alert-banner').hidden = true;
    showToast('Người thân đã xác nhận hỗ trợ');
  }
}

function connectLive() {
  if (state.sse) {
    try { state.sse.close(); } catch (_) {}
    state.sse = null;
  }
  if (!state.server) return;
  const id = encodeURIComponent(state.deviceId);

  try {
    const es = new EventSource(`${state.server}/api/devices/${id}/stream`);
    es.addEventListener('status', ev => {
      try { renderOnline(JSON.parse(ev.data).online); } catch (_) {}
    });
    es.addEventListener('telemetry', ev => {
      try { renderTelemetry(JSON.parse(ev.data)); } catch (_) {}
    });
    es.addEventListener('incident', ev => {
      try { handleIncomingIncident(JSON.parse(ev.data), true); } catch (_) {}
    });
    es.addEventListener('location', ev => {
      try {
        const loc = JSON.parse(ev.data);
        if (loc && loc.latitude != null && loc.longitude != null) {
          state.location = loc;
          updateMapMarker();
        }
      } catch (_) {}
    });
    es.addEventListener('reassurance', () => handleReassuranceEvent());
    es.addEventListener('command', ev => {
      try { handleRemoteCommandEvent(JSON.parse(ev.data)); } catch (_) {}
    });
    es.onerror = () => { /* EventSource reconnects automatically; poll keeps state fresh */ };
    state.sse = es;
  } catch (_) {}

  refreshSnapshot(true);
  clearInterval(state.pollTimer);
  state.pollTimer = setInterval(() => {
    if (!document.hidden) refreshSnapshot(false);
  }, 4000);
}

async function refreshSnapshot(initial = false) {
  if (!state.server) return;
  const id = encodeURIComponent(state.deviceId);
  try {
    const status = await api(`/api/devices/${id}/status`);
    renderOnline(status.online);
    try {
      const latest = await api(`/api/devices/${id}/telemetry/latest`);
      if (latest) renderTelemetry(latest);
    } catch (_) {}

    const incRows = await api(`/api/devices/${id}/incidents?limit=15`);
    if (Array.isArray(incRows)) {
      if (initial) {
        incRows.forEach(r => state.seenEvents.add(r.eventId));
      } else {
        for (const r of incRows) {
          if (!state.seenEvents.has(r.eventId)) handleIncomingIncident(r, true);
        }
      }
      renderIncidentList(incRows);
    }
  } catch (_) {
    renderOnline(false);
  }
}

/* ================= MAP & VISUAL GEOFENCE ================= */

function ensureMap() {
  if (state.map || typeof L === 'undefined') return;
  state.map = L.map('map', { zoomControl: true }).setView([20.9809, 105.7874], 15);
  L.tileLayer('https://{s}.tile.openstreetmap.org/{z}/{x}/{y}.png', {
    maxZoom: 19,
    attribution: '&copy; OpenStreetMap'
  }).addTo(state.map);

  state.map.on('click', ev => {
    state.fenceDraft.lat = ev.latlng.lat;
    state.fenceDraft.lon = ev.latlng.lng;
    drawFenceCircle();
    showToast('Đã chọn tâm vùng an toàn — bấm Lưu vùng');
  });
}

function updateMapMarker() {
  if (!state.map) return;
  const loc = state.location;
  if (!loc || loc.latitude == null || loc.longitude == null) {
    $('map-loc-label').textContent = 'Chưa có tọa độ GPS';
    return;
  }
  const pt = [loc.latitude, loc.longitude];
  $('map-loc-label').textContent = loc.source === 'LAST_KNOWN'
    ? `Vị trí gần nhất · ${formatTime(loc.location_timestamp)}`
    : `Định vị trực tiếp · ${formatTime(loc.location_timestamp)}`;

  if (!state.caneMarker) {
    state.caneMarker = L.marker(pt).addTo(state.map);
    state.map.setView(pt, 16);
  } else {
    state.caneMarker.setLatLng(pt);
  }
  if (state.accuracyCircle) state.map.removeLayer(state.accuracyCircle);
  if (loc.accuracy_m) {
    state.accuracyCircle = L.circle(pt, {
      radius: loc.accuracy_m,
      color: '#2563eb',
      weight: 1,
      fillOpacity: 0.12
    }).addTo(state.map);
  }
}

function drawFenceCircle() {
  if (!state.map) return;
  if (state.fenceCircle) {
    state.map.removeLayer(state.fenceCircle);
    state.fenceCircle = null;
  }
  const { lat, lon, radius, enabled } = state.fenceDraft;
  if (lat == null || lon == null) return;
  const isOutside = state.fence?.state === 'OUTSIDE' && enabled;
  const color = isOutside ? '#dc2626' : enabled ? '#16a34a' : '#2563eb';
  state.fenceCircle = L.circle([lat, lon], {
    radius: Number(radius) || 200,
    color,
    weight: 2,
    fillOpacity: 0.12
  }).addTo(state.map);
}

async function loadLocation() {
  ensureMap();
  const id = encodeURIComponent(state.deviceId);
  try {
    const loc = await api(`/api/devices/${id}/location/latest`);
    if (loc && loc.latitude != null && loc.longitude != null) {
      state.location = loc;
      updateMapMarker();
    }
  } catch (_) {}
}

async function loadGeofence() {
  const id = encodeURIComponent(state.deviceId);
  try {
    const fence = await api(`/api/devices/${id}/geofence`);
    state.fence = fence;
    state.fenceDraft = {
      lat: fence.centerLat,
      lon: fence.centerLon,
      radius: Math.round(fence.radiusM || 200),
      enabled: !!fence.enabled
    };
    $('fence-radius').value = Math.min(1000, Math.max(50, state.fenceDraft.radius));
    $('fence-radius-val').textContent = `${state.fenceDraft.radius} m`;
    $('fence-enabled').checked = state.fenceDraft.enabled;

    const pill = $('fence-status-pill');
    if (!fence.enabled) {
      pill.textContent = 'Đang tắt';
      pill.className = 'pill muted';
    } else if (fence.state === 'OUTSIDE') {
      pill.textContent = 'Ngoài vùng';
      pill.className = 'pill danger';
    } else if (fence.state === 'INSIDE') {
      pill.textContent = 'Trong vùng';
      pill.className = 'pill safe';
    } else {
      pill.textContent = 'Đang theo dõi';
      pill.className = 'pill';
    }
    drawFenceCircle();
  } catch (_) {
    $('fence-status-pill').textContent = 'Chưa thiết lập';
    $('fence-status-pill').className = 'pill muted';
  }
}

async function syncPhoneLocation() {
  if (document.hidden) return;
  try {
    const pos = await Geolocation.getCurrentPosition({
      enableHighAccuracy: true,
      timeout: 6000,
      maximumAge: 4000
    });
    const fix = {
      latitude: pos.coords.latitude,
      longitude: pos.coords.longitude,
      accuracy_m: pos.coords.accuracy || 15,
      source: 'PHONE_GPS',
      location_timestamp: new Date(pos.timestamp || Date.now()).toISOString()
    };
    state.phoneFix = fix;
    state.location = fix;
    updateMapMarker();
    if (state.server) {
      const id = encodeURIComponent(state.deviceId);
      api(`/api/devices/${id}/location/phone`, 'POST', {
        latitude: fix.latitude,
        longitude: fix.longitude,
        accuracy_m: fix.accuracy_m
      }).catch(() => {});
    }
  } catch (_) {}
}

async function startPhoneLocationTracking() {
  try {
    if (isNative) {
      await Geolocation.requestPermissions();
    }
  } catch (_) {}
  await syncPhoneLocation();
  clearInterval(state.geoTimer);
  state.geoTimer = setInterval(syncPhoneLocation, 5000);
}

async function setFenceCenterHere() {
  await syncPhoneLocation();
  if (state.location?.latitude != null && state.location?.longitude != null) {
    state.fenceDraft.lat = state.location.latitude;
    state.fenceDraft.lon = state.location.longitude;
    ensureMap();
    state.map.setView([state.fenceDraft.lat, state.fenceDraft.lon], 16);
    drawFenceCircle();
    showToast('Đã lấy vị trí hiện tại làm tâm vùng');
    return;
  }
  showToast('Chưa lấy được vị trí — hãy chạm lên bản đồ');
}

async function saveGeofence() {
  if (state.fenceDraft.lat == null || state.fenceDraft.lon == null) {
    showToast('Hãy chạm lên bản đồ để chọn tâm vùng trước');
    return;
  }
  const id = encodeURIComponent(state.deviceId);
  try {
    const saved = await api(`/api/devices/${id}/geofence`, 'PUT', {
      centerLat: state.fenceDraft.lat,
      centerLon: state.fenceDraft.lon,
      radiusM: Number($('fence-radius').value),
      enabled: $('fence-enabled').checked,
      version: null
    });
    state.fence = saved;
    await loadGeofence();
    showToast('Đã lưu vùng an toàn');
    speakAction(saved.enabled ? `Đã bật vùng an toàn bán kính ${Math.round(saved.radiusM)} mét.` : 'Đã tắt vùng an toàn.');
  } catch (_) {
    showToast('Không lưu được vùng an toàn');
  }
}

async function toggleHistoryPath() {
  ensureMap();
  if (state.pathVisible) {
    if (state.pathLayer) state.map.removeLayer(state.pathLayer);
    state.pathLayer = null;
    state.pathVisible = false;
    $('btn-path-toggle').textContent = 'Lộ trình 24h';
    return;
  }
  const id = encodeURIComponent(state.deviceId);
  try {
    const to = new Date();
    const from = new Date(to.getTime() - 24 * 3600 * 1000);
    const rows = await api(`/api/devices/${id}/locations?from=${encodeURIComponent(from.toISOString())}&to=${encodeURIComponent(to.toISOString())}&limit=300`);
    if (!rows.length) {
      showToast('Chưa có lộ trình trong 24 giờ qua');
      return;
    }
    const pts = rows.slice().reverse().map(r => [r.latitude, r.longitude]);
    if (state.pathLayer) state.map.removeLayer(state.pathLayer);
    state.pathLayer = L.polyline(pts, { color: '#2563eb', weight: 3 }).addTo(state.map);
    state.map.fitBounds(state.pathLayer.getBounds(), { padding: [24, 24] });
    state.pathVisible = true;
    $('btn-path-toggle').textContent = 'Ẩn lộ trình';
  } catch (_) {
    showToast('Không tải được lộ trình');
  }
}

/* ================= INCIDENTS LIST ================= */

async function loadIncidents() {
  if (!state.server) return;
  const id = encodeURIComponent(state.deviceId);
  try {
    const rows = await api(`/api/devices/${id}/incidents?limit=25`);
    renderIncidentList(rows);
  } catch (_) {}
}

function renderIncidentList(rows) {
  const box = $('incident-list');
  box.replaceChildren();
  if (!rows || !rows.length) {
    const empty = document.createElement('div');
    empty.className = 'empty-text';
    empty.textContent = 'Chưa có sự cố nào được ghi nhận.';
    box.append(empty);
    return;
  }
  const labels = {
    SOS: 'Khẩn cấp SOS',
    CANE_FALL_ALERT: 'Cảnh báo ngã gậy',
    GEOFENCE_ALERT: 'Rời khỏi vùng an toàn',
    CANCEL: 'Đã tắt báo động'
  };
  for (const row of rows) {
    const item = document.createElement('div');
    item.className = 'incident-row';
    const left = document.createElement('div');
    const title = document.createElement('strong');
    title.textContent = labels[row.type] || row.type;
    const time = document.createElement('span');
    time.textContent = formatDateTime(row.receivedAt);
    left.append(title, time);

    const badge = document.createElement('span');
    badge.className = 'pill ' + (row.type === 'CANCEL' ? 'safe' : 'danger');
    badge.textContent = row.type === 'CANCEL' ? 'An toàn' : 'Cảnh báo';
    item.append(left, badge);
    box.append(item);
  }
}

/* ================= NAVIGATION & UI MODES ================= */

function setUiMode(mode) {
  state.uiMode = mode === 'blind' ? 'blind' : 'caregiver';
  localStorage.setItem(STORAGE.uiMode, state.uiMode);

  $('mode-caregiver').classList.toggle('active', state.uiMode === 'caregiver');
  $('mode-blind').classList.toggle('active', state.uiMode === 'blind');
  $('caregiver-view').hidden = state.uiMode !== 'caregiver';
  $('blind-view').hidden = state.uiMode !== 'blind';

  if (isNative) {
    VoiceAssistant.setVolumeKeyTrigger({ enabled: state.uiMode === 'blind' }).catch(() => {});
  }
  if (state.uiMode === 'blind') {
    speak('Chế độ người khiếm thị. Chạm vào giữa màn hình hoặc bấm phím âm lượng để nói lệnh.', true);
  } else {
    stopVoiceListening();
  }
}

function switchTab(tabId) {
  document.querySelectorAll('.tab-panel').forEach(p => { p.hidden = p.id !== tabId; });
  document.querySelectorAll('.nav-btn').forEach(b => { b.classList.toggle('active', b.dataset.tab === tabId); });
  if (tabId === 'tab-map') {
    ensureMap();
    setTimeout(() => state.map?.invalidateSize(), 60);
    loadLocation();
    loadGeofence();
  }
  if (tabId === 'tab-sos') loadIncidents();
}

function loadSettingsUI() {
  $('cfg-server').value = state.server;
  $('cfg-device').value = state.deviceId;
  $('cfg-phone').value = state.phone;
  $('cfg-tts').checked = state.ttsEnabled;
  $('cfg-alarm').checked = state.alarmEnabled;
}

function saveSettings() {
  try {
    const cleanServer = normalizeServer($('cfg-server').value);
    const cleanDevice = ($('cfg-device').value || 'cane-01').trim();
    if (!cleanServer) throw new Error('Nhập địa chỉ máy chủ hợp lệ');
    state.server = cleanServer;
    state.deviceId = cleanDevice;
    state.phone = $('cfg-phone').value.trim();
    state.ttsEnabled = $('cfg-tts').checked;
    state.alarmEnabled = $('cfg-alarm').checked;

    localStorage.setItem(STORAGE.server, state.server);
    localStorage.setItem(STORAGE.device, state.deviceId);
    localStorage.setItem(STORAGE.phone, state.phone);
    localStorage.setItem(STORAGE.tts, String(state.ttsEnabled));
    localStorage.setItem(STORAGE.alarm, String(state.alarmEnabled));

    $('cfg-server').value = state.server;
    state.seenEvents.clear();
    connectLive();
    showToast('Đã lưu và kết nối lại');
  } catch (err) {
    showToast(err.message || 'Địa chỉ máy chủ không hợp lệ');
  }
}

/* ================= EVENT BINDINGS ================= */

function bindEvents() {
  $('mode-caregiver').addEventListener('click', () => setUiMode('caregiver'));
  $('mode-blind').addEventListener('click', () => setUiMode('blind'));

  document.querySelectorAll('.nav-btn').forEach(btn => {
    btn.addEventListener('click', () => switchTab(btn.dataset.tab));
  });

  // Control tab
  $('btn-find-cane').addEventListener('click', () => sendFindCane().catch(() => showToast('Không gửi được lệnh')));
  document.querySelectorAll('[data-cane-mode]').forEach(btn => {
    btn.addEventListener('click', () => sendCaneMode(btn.dataset.caneMode).catch(() => showToast('Không gửi được lệnh')));
  });
  document.querySelectorAll('[data-led-mode]').forEach(btn => {
    btn.addEventListener('click', () => sendLedMode(btn.dataset.ledMode).catch(() => showToast('Không gửi được lệnh')));
  });

  // Map & Geofence tab
  $('fence-radius').addEventListener('input', ev => {
    state.fenceDraft.radius = Number(ev.target.value);
    $('fence-radius-val').textContent = `${state.fenceDraft.radius} m`;
    drawFenceCircle();
  });
  $('fence-enabled').addEventListener('change', ev => {
    state.fenceDraft.enabled = ev.target.checked;
    drawFenceCircle();
  });
  $('btn-fence-here').addEventListener('click', setFenceCenterHere);
  $('btn-fence-save').addEventListener('click', saveGeofence);
  $('btn-path-toggle').addEventListener('click', toggleHistoryPath);
  $('btn-open-maps').addEventListener('click', openExternalMaps);
  $('btn-map-call').addEventListener('click', dialEmergency);

  // SOS tab & banner
  $('btn-reassure').addEventListener('click', () => sendReassure().catch(() => showToast('Không gửi được tín hiệu')));
  $('banner-reassure').addEventListener('click', () => sendReassure().catch(() => showToast('Không gửi được tín hiệu')));
  $('btn-cancel-sos').addEventListener('click', () => sendCancelSos().catch(() => showToast('Không tắt được còi')));
  $('banner-cancel').addEventListener('click', () => sendCancelSos().catch(() => showToast('Không tắt được còi')));
  $('btn-sos-call').addEventListener('click', dialEmergency);
  $('banner-call').addEventListener('click', dialEmergency);
  $('btn-refresh-sos').addEventListener('click', loadIncidents);

  // Settings tab
  $('btn-save-cfg').addEventListener('click', saveSettings);
  $('btn-check-update').addEventListener('click', () => checkAppUpdates(true));
  $('cfg-tts').addEventListener('change', ev => {
    state.ttsEnabled = ev.target.checked;
    localStorage.setItem(STORAGE.tts, String(state.ttsEnabled));
  });
  $('cfg-alarm').addEventListener('change', ev => {
    state.alarmEnabled = ev.target.checked;
    localStorage.setItem(STORAGE.alarm, String(state.alarmEnabled));
  });

  // Blind Voice Companion controls
  $('voice-mic-btn').addEventListener('click', startVoiceListening);
  $('handsfree-toggle').addEventListener('change', ev => {
    state.handsFree = ev.target.checked;
    if (state.handsFree) startVoiceListening();
    else stopVoiceListening();
  });
  $('blind-find').addEventListener('click', () => handleVoiceCommand('tìm gậy'));
  $('blind-silent').addEventListener('click', () => handleVoiceCommand('yên tĩnh'));
  $('blind-led').addEventListener('click', () => handleVoiceCommand('bật đèn'));
  $('blind-sos').addEventListener('click', () => handleVoiceCommand('cứu tôi'));

  // Native plugin listeners
  if (isNative) {
    VoiceAssistant.addListener('voiceState', data => {
      if (data.state === 'listening') setMicVisual(true, 'Đang lắng nghe…');
      else if (data.state === 'processing') setMicVisual(false, 'Đang xử lý…');
      else {
        setMicVisual(false);
        scheduleHandsFreeRestart();
      }
    });
    VoiceAssistant.addListener('voiceResult', data => {
      if (data.partial) $('voice-heard').textContent = `"${data.text}"`;
      else if (data.text) handleVoiceCommand(data.text);
    });
    VoiceAssistant.addListener('hardwareTrigger', () => {
      if (state.uiMode === 'blind') startVoiceListening();
    });
  }
}

async function initVersionAndOta() {
  if (!isNative) {
    $('app-version').textContent = 'Web';
    return;
  }
  try {
    const info = await VoiceAssistant.getAppVersion();
    if (info?.versionName) {
      $('app-version').textContent = `v${info.versionName}`;
    }
  } catch (_) {}
  setTimeout(() => checkAppUpdates(false), 2500);
}

async function checkAppUpdates(manual) {
  if (!isNative) {
    if (manual) showToast('Cập nhật tự động chỉ dùng trên ứng dụng Android');
    return;
  }
  if (manual) showToast('Đang kiểm tra bản cập nhật…');
  try {
    await VoiceAssistant.checkForUpdates({ manual });
  } catch (_) {
    if (manual) showToast('Không kiểm tra được cập nhật lúc này');
  }
}

/* ================= INIT ================= */

loadSettingsUI();
bindEvents();
setUiMode(state.uiMode);
connectLive();
startPhoneLocationTracking();
initVersionAndOta();
