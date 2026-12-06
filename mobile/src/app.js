/* Capacitor shell: local assets, authenticated REST, no personal data in persistent storage. */
import { Capacitor } from '@capacitor/core';
import { PushNotifications } from '@capacitor/push-notifications';
import { Geolocation } from '@capacitor/geolocation';
const $ = id => document.getElementById(id);
const app = {
  base: '', access: null, refresh: null, user: null, devices: [], device: null,
  pollTimer: null, map: null, marker: null, markerIsPhone: false, accuracy: null, path: null, fenceVersion: 0,
  installationId: null, pushListenersReady: false, pushRegistered: false, pendingOpen: null,
  generation: 0, pollBusy: false, seenIncidents: new Map(), ttsEnabled: false
};

function message(text, error = false) {
  $('global-status').textContent = text;
  $('global-status').className = error ? 'error' : '';
}
function formatTime(value) {
  return value ? new Date(value).toLocaleString('vi-VN') : 'Chưa có';
}
function formatNumber(value, suffix = '') {
  return value === null || value === undefined ? 'Chưa đo' : `${Number(value).toFixed(1)}${suffix}`;
}
function validateBase(value) {
  const url = new URL(value);
  if (url.username || url.password || url.search || url.hash || !['http:', 'https:'].includes(url.protocol))
    throw new Error('Địa chỉ API không hợp lệ.');
  const local = ['127.0.0.1', 'localhost'].includes(url.hostname);
  if (url.protocol !== 'https:' && !local)
    throw new Error('Ứng dụng yêu cầu HTTPS cho máy chủ từ xa.');
  return url.origin;
}

async function rawRequest(path, method = 'GET', body = undefined, token = app.access) {
  const controller = new AbortController();
  const timeout = setTimeout(() => controller.abort(), 8000);
  try {
    const response = await fetch(app.base + path, {
      method, headers: { 'Content-Type': 'application/json', ...(token ? { Authorization: `Bearer ${token}` } : {}) },
      body: body === undefined ? undefined : JSON.stringify(body),
      signal: controller.signal, cache: 'no-store'
    });
    if (!response.ok) throw Object.assign(new Error(`HTTP ${response.status}`), { status: response.status });
    return response.status === 204 ? null : response.json();
  } finally { clearTimeout(timeout); }
}

async function api(path, method = 'GET', body = undefined) {
  try { return await rawRequest(path, method, body); }
  catch (error) {
    if (error.status === 401 && app.refresh) {
      try {
        const tokens = await rawRequest('/api/auth/refresh', 'POST', { refreshToken: app.refresh }, null);
        app.access = tokens.accessToken;
        app.refresh = tokens.refreshToken;
        return await rawRequest(path, method, body);
      } catch (_) { logout(false); throw new Error('Phiên đăng nhập đã hết. Vui lòng đăng nhập lại.'); }
    }
    throw error;
  }
}

async function login() {
  $('login-button').disabled = true;
  $('login-error').textContent = '';
  try {
    app.base = validateBase($('api-url').value.trim());
    const tokens = await rawRequest('/api/auth/login', 'POST',
      { login: $('login-name').value.trim(), password: $('password').value }, null);
    app.access = tokens.accessToken;
    app.refresh = tokens.refreshToken;
    $('password').value = '';
    app.user = await api('/api/auth/me');
    app.devices = await api('/api/devices');
    if (!app.devices.length) throw new Error('Tài khoản chưa được cấp thiết bị.');
    app.device = app.devices[0];
    localStorage.setItem('smartcane-api-base', app.base); // URL only, never credentials
    $('login').hidden = true;
    $('shell').hidden = false;
    $('account').textContent = `Tài khoản: ${app.user.login}`;
    renderDevices();
    go('overview');
    await poll();
    if (app.pendingOpen) {
      const pending = app.pendingOpen;
      app.pendingOpen = null;
      openPushEvent(pending);
    }
    if (app.pollTimer) clearInterval(app.pollTimer);
    app.pollTimer = setInterval(() => { if (!document.hidden) poll(); }, 8000);
  } catch (error) { $('login-error').textContent = error.status === 401 ? 'Sai tài khoản hoặc mật khẩu.' : error.message; }
  finally { $('login-button').disabled = false; }
}

async function logout(callServer = true) {
  const oldAccess = app.access;
  const oldDevice = app.device;
  app.generation++;
  if (callServer && oldAccess && oldDevice?.type === 'REAL' && oldDevice.role === 'OWNER') {
    try { await rawRequest(`/api/devices/${encodeURIComponent(oldDevice.deviceId)}/phone-reference`, 'DELETE', undefined, oldAccess); }
    catch (_) { /* server TTL still expires the reference */ }
  }
  const hadNativePushRegistration = app.pushRegistered;
  if (callServer && oldAccess && app.installationId && app.pushRegistered) {
    try { await rawRequest(`/api/me/installations/${app.installationId}/push-token`, 'DELETE', undefined, oldAccess); }
    catch (_) { /* server logout below still revokes access */ }
  }
  app.access = app.refresh = null;
  app.device = app.user = null;
  app.devices = [];
  app.seenIncidents.clear();
  app.ttsEnabled = false;
  $('tts-enable').checked = false;
  if ('speechSynthesis' in window) window.speechSynthesis.cancel();
  if (app.pollTimer) clearInterval(app.pollTimer);
  app.pollTimer = null;
  if (callServer && oldAccess) {
    try { await rawRequest('/api/auth/logout', 'POST', {}, oldAccess); } catch (_) { /* local logout still applies */ }
  }
  $('shell').hidden = true;
  $('login').hidden = false;
  $('incident-list').replaceChildren();
  $('incident-detail').replaceChildren();
  $('history-list').replaceChildren();
  if (app.marker && app.map) app.map.removeLayer(app.marker);
  if (app.accuracy && app.map) app.map.removeLayer(app.accuracy);
  if (app.path && app.map) app.map.removeLayer(app.path);
  app.marker = app.accuracy = app.path = null;
  app.markerIsPhone = false;
  app.pushRegistered = false;
  if (Capacitor.isNativePlatform() && hadNativePushRegistration) {
    try { await PushNotifications.unregister(); } catch (_) { /* native service may be unavailable */ }
  }
}

function renderDevices() {
  const select = $('device-select');
  select.replaceChildren();
  for (const device of app.devices) {
    const option = document.createElement('option');
    option.value = device.deviceId;
    option.textContent = `${device.displayName} (${device.role})`;
    select.append(option);
  }
  select.value = app.device.deviceId;
  $('device-name').textContent = app.device.displayName;
  $('sim-badge').hidden = app.device.type !== 'SIM';
  $('fence-save').disabled = app.device.role !== 'OWNER';
  $('phone-reference-controls').hidden = app.device.type !== 'REAL';
  $('phone-share').disabled = app.device.type !== 'REAL' || app.device.role !== 'OWNER';
  $('phone-revoke').disabled = app.device.type !== 'REAL' || app.device.role !== 'OWNER';
}

async function poll() {
  if (!app.device || !app.access || app.pollBusy) return;
  app.pollBusy = true;
  const id = encodeURIComponent(app.device.deviceId);
  try {
    const status = await api(`/api/devices/${id}/status`);
    $('online').textContent = status.online ? 'Đang gửi dữ liệu' : 'Không có dữ liệu mới';
    $('last-seen').textContent = formatTime(status.last_seen);
    $('network').textContent = status.network_type || 'UNKNOWN';
    try {
      const row = SmartCaneShared.telemetry(await api(`/api/devices/${id}/telemetry/latest`));
      $('battery').textContent = row.batteryPercent == null ? 'Chưa đo' : `${row.batteryPercent}%`;
      $('front-distance').textContent = formatNumber(row.distanceCm, ' cm');
      $('down-distance').textContent = formatNumber(row.downDistanceCm, ' cm');
      $('water').textContent = row.waterDetected == null ? 'Chưa đo' : row.waterDetected ? 'Phát hiện nước' : 'Không phát hiện';
      $('sos-state').textContent = row.sosActive ? 'Đang kích hoạt tại gậy' : 'Không có trong bản mới nhất';
    } catch (error) { if (error.status !== 404) throw error; }
    message(status.online ? 'Dữ liệu mới' : 'Thiết bị chưa gửi dữ liệu mới');
    if (!$('map-screen').hidden) await loadLocation();
    try { await checkNewIncidents(id); } catch (_) { /* overview remains usable if incident polling fails */ }
  } catch (error) { message(error.status === 403 ? 'Không có quyền xem thiết bị.' : 'Không lấy được dữ liệu từ máy chủ.', true); }
  finally { app.pollBusy = false; }
}

async function checkNewIncidents(id) {
  const rows = await api(`/api/devices/${id}/incidents?limit=10`);
  if (!app.device || encodeURIComponent(app.device.deviceId) !== id) return;
  const current = new Set(rows.map(row => row.eventId));
  const known = app.seenIncidents.get(id);
  app.seenIncidents.set(id, current);
  if (!known) return; // First read is history, never a new alert.
  const fresh = rows.filter(row => !known.has(row.eventId) && ['SOS', 'CANE_FALL_ALERT'].includes(row.type));
  if (!fresh.length) return;
  const latest = fresh[0];
  const note = `${latest.type === 'SOS' ? 'SOS' : 'Cảnh báo ngã'} mới từ ${app.device.displayName}. Mở mục SOS để xem và xác nhận.`;
  message(note, true);
  if (app.ttsEnabled && 'speechSynthesis' in window) {
    const utterance = new SpeechSynthesisUtterance(note);
    utterance.lang = 'vi-VN';
    window.speechSynthesis.speak(utterance);
  }
}

function ensureMap() {
  if (app.map || typeof L === 'undefined') return;
  app.map = L.map('map').setView([15, 105], 5); // map viewport only, no device marker
  L.tileLayer('https://{s}.tile.openstreetmap.org/{z}/{x}/{y}.png', {
    maxZoom: 19, attribution: '&copy; OpenStreetMap contributors'
  }).addTo(app.map);
}

async function loadLocation() {
  ensureMap();
  if (!app.map) { $('location-note').textContent = 'Không tải được thư viện bản đồ.'; return; }
  const id = encodeURIComponent(app.device.deviceId);
  try {
    const cane = await api(`/api/devices/${id}/location/latest`);
    if (!app.device || encodeURIComponent(app.device.deviceId) !== id) return;
    let loc = cane;
    if (app.device.type === 'REAL' && !['GNSS', 'WIFI'].includes(cane.source)) {
      const reference = await api(`/api/devices/${id}/phone-reference`);
      if (!app.device || encodeURIComponent(app.device.deviceId) !== id) return;
      if (reference?.source === 'PHONE_LOCATION') {
        loc = { ...reference, location_timestamp: reference.measured_at };
      }
    }
    if (loc.source === 'NONE' || loc.latitude == null || loc.longitude == null) {
      $('location-note').textContent = 'Chưa có vị trí sử dụng được.';
      if (app.marker) app.map.removeLayer(app.marker);
      if (app.accuracy) app.map.removeLayer(app.accuracy);
      app.marker = app.accuracy = null;
      app.markerIsPhone = false;
      return;
    }
    $('location-note').textContent = `${loc.source}${loc.source === 'LAST_KNOWN' ? ' (vị trí cũ)' : loc.source === 'PHONE_LOCATION' ? ' (tham chiếu điện thoại, không phải GPS gậy)' : ''} · ${formatTime(loc.location_timestamp)}${loc.accuracy_m == null ? '' : ` · bán kính ước lượng ${Math.round(loc.accuracy_m)} m`}`;
    const point = [loc.latitude, loc.longitude];
    const isPhone = loc.source === 'PHONE_LOCATION';
    if (!app.marker || app.markerIsPhone !== isPhone) {
      if (app.marker) app.map.removeLayer(app.marker);
      app.marker = isPhone ? L.circleMarker(point, { radius: 10, color: '#e9a64c', fillOpacity: 0.85 }).addTo(app.map)
        : L.marker(point).addTo(app.map);
      app.markerIsPhone = isPhone;
    } else app.marker.setLatLng(point);
    if (app.accuracy) app.map.removeLayer(app.accuracy);
    app.accuracy = loc.accuracy_m == null ? null : L.circle(point, { radius: loc.accuracy_m, color: loc.source === 'PHONE_LOCATION' ? '#e9a64c' : '#61cddd' }).addTo(app.map);
    app.map.setView(point, 15);
  } catch (error) {
    $('location-note').textContent = 'Không lấy được vị trí hiện tại; đã ẩn dấu vị trí cũ.';
    if (app.marker) app.map.removeLayer(app.marker);
    if (app.accuracy) app.map.removeLayer(app.accuracy);
    app.marker = app.accuracy = null;
    app.markerIsPhone = false;
  }
}

async function sharePhoneReference() {
  const selected = app.device;
  if (!selected || selected.type !== 'REAL' || selected.role !== 'OWNER') return;
  if (!confirm('Bạn đang ở cạnh gậy và đồng ý chia sẻ vị trí điện thoại một lần trong tối đa 45 giây?')) return;
  const generation = app.generation;
  $('phone-share').disabled = true;
  $('phone-reference-state').textContent = 'Đang xin quyền và lấy vị trí…';
  try {
    const permission = await Geolocation.requestPermissions();
    if (permission.location !== 'granted' && permission.coarseLocation !== 'granted')
      throw new Error('Bạn chưa cấp quyền vị trí.');
    const fix = await Geolocation.getCurrentPosition({ enableHighAccuracy: true, timeout: 15000, maximumAge: 0 });
    if (generation !== app.generation || !app.access || app.device?.deviceId !== selected.deviceId) return;
    await api(`/api/devices/${encodeURIComponent(selected.deviceId)}/phone-reference`, 'PUT', {
      latitude: fix.coords.latitude, longitude: fix.coords.longitude,
      accuracy_m: fix.coords.accuracy, measured_at: new Date(fix.timestamp).toISOString(),
      consent: true, co_located: true
    });
    $('phone-reference-state').textContent = 'Đã chia sẻ một lần; tự hết hạn sau 45 giây.';
    await loadLocation();
  } catch (error) {
    $('phone-reference-state').textContent = error.status === 400 ?
      'Vị trí quá cũ hoặc chưa phù hợp; hãy thử lại.' : `Không chia sẻ được vị trí: ${error.message || 'thiết bị không khả dụng'}`;
  } finally {
    if (app.device?.deviceId === selected.deviceId) $('phone-share').disabled = false;
  }
}

async function revokePhoneReference(device = app.device, token = app.access) {
  if (!device || device.type !== 'REAL' || device.role !== 'OWNER' || !token) return;
  try {
    await rawRequest(`/api/devices/${encodeURIComponent(device.deviceId)}/phone-reference`, 'DELETE', undefined, token);
    if (app.device?.deviceId === device.deviceId) {
      $('phone-reference-state').textContent = 'Đã thu hồi vị trí tham chiếu.';
      await loadLocation();
    }
  } catch (_) { if (app.device?.deviceId === device.deviceId) $('phone-reference-state').textContent = 'Chưa thu hồi được; vị trí sẽ tự hết hạn.'; }
}

async function loadHistory() {
  const id = encodeURIComponent(app.device.deviceId);
  $('history-state').textContent = 'Đang tải…';
  try {
    const to = new Date(), from = new Date(to.getTime() - 24 * 3600 * 1000);
    const rows = await api(`/api/devices/${id}/locations?from=${encodeURIComponent(from.toISOString())}&to=${encodeURIComponent(to.toISOString())}&limit=500`);
    $('history-list').replaceChildren();
    if (app.path && app.map) app.map.removeLayer(app.path);
    app.path = null;
    if (!rows.length) { $('history-state').textContent = 'Không có điểm vị trí trong 24 giờ.'; return; }
    $('history-state').textContent = `${rows.length} điểm gần nhất; dữ liệu có thể bị giới hạn ở 500 điểm.`;
    const ordered = rows.slice().reverse();
    let segment = [], segments = [], priorTime = null;
    for (const row of ordered) {
      const item = document.createElement('li');
      item.textContent = `${formatTime(row.location_timestamp)} · ${row.source} · ${Number(row.latitude).toFixed(5)}, ${Number(row.longitude).toFixed(5)}`;
      $('history-list').append(item);
      const timestamp = new Date(row.location_timestamp).getTime();
      if (priorTime !== null && timestamp - priorTime > 5 * 60 * 1000) { if (segment.length > 1) segments.push(segment); segment = []; }
      segment.push([row.latitude, row.longitude]);
      priorTime = timestamp;
    }
    if (segment.length > 1) segments.push(segment);
    if (app.map && segments.length) app.path = L.polyline(segments, { color: '#f5ce73' }).addTo(app.map);
  } catch (error) { $('history-state').textContent = 'Không tải được lịch sử.'; }
}

async function loadIncidents() {
  const id = encodeURIComponent(app.device.deviceId);
  $('incident-list').textContent = 'Đang tải…';
  try {
    const rows = await api(`/api/devices/${id}/incidents?limit=50`);
    $('incident-list').replaceChildren();
    if (!rows.length) { $('incident-list').textContent = 'Chưa có sự kiện.'; return; }
    for (const row of rows) {
      const block = document.createElement('div');
      block.className = 'incident';
      const title = document.createElement('strong');
      title.textContent = `${row.type} · ${formatTime(row.receivedAt)}`;
      const button = document.createElement('button');
      button.textContent = 'Xem trạng thái';
      button.addEventListener('click', () => showIncident(row.eventId));
      block.append(title, button);
      $('incident-list').append(block);
    }
  } catch (error) { $('incident-list').textContent = 'Không tải được sự kiện.'; }
}

async function showIncident(eventId) {
  const id = encodeURIComponent(app.device.deviceId), event = encodeURIComponent(eventId);
  const panel = $('incident-detail');
  panel.textContent = 'Đang tải…';
  try {
    const row = await api(`/api/devices/${id}/incidents/${event}`);
    panel.replaceChildren();
    for (const [label, value] of [
      ['Mã sự kiện', row.event_id], ['Loại', row.type],
      ['Máy chủ đã lưu', formatTime(row.server_stored_at)],
      ['Người thân đã xác nhận', formatTime(row.caregiver_acknowledged_at)],
      ['Gậy đã nhận phản hồi', row.command_state === 'APPLIED' ? 'Đã ghi nhận lệnh; không có nghĩa đã phát âm thanh' : row.command_state || 'Chưa có'],
      ['Âm thanh trên gậy', row.voice_status === 'UNAVAILABLE' ? 'Không có loa trên gậy' : row.voice_status || 'Chưa có thông tin']
    ]) {
      const line = document.createElement('p');
      line.textContent = `${label}: ${value}`;
      panel.append(line);
    }
    if (['OWNER', 'CAREGIVER'].includes(app.device.role) && ['SOS', 'CANE_FALL_ALERT'].includes(row.type) && !row.caregiver_acknowledged_at) {
      const button = document.createElement('button');
      button.textContent = 'Xác nhận đã thấy SOS';
      button.addEventListener('click', async () => {
        button.disabled = true;
        try { await api(`/api/devices/${id}/incidents/${event}/acknowledgments`, 'POST', {}); await showIncident(eventId); }
        catch (_) { button.disabled = false; message('Không xác nhận được sự kiện.', true); }
      });
      panel.append(button);
    }
  } catch (_) { panel.textContent = 'Không lấy được chi tiết sự kiện.'; }
}

async function loadFence() {
  const id = encodeURIComponent(app.device.deviceId);
  try {
    const fence = await api(`/api/devices/${id}/geofence`);
    $('fence-lat').value = fence.centerLat;
    $('fence-lon').value = fence.centerLon;
    $('fence-radius').value = fence.radiusM;
    $('fence-enabled').checked = fence.enabled;
    $('fence-state').textContent = `Trạng thái: ${fence.state}`;
    app.fenceVersion = fence.version;
  } catch (error) {
    app.fenceVersion = 0;
    $('fence-state').textContent = error.status === 404 ? 'Chưa cấu hình vùng.' : 'Không tải được vùng.';
  }
}

async function saveFence() {
  const id = encodeURIComponent(app.device.deviceId);
  try {
    const fence = await api(`/api/devices/${id}/geofence`, 'PUT', {
      centerLat: Number($('fence-lat').value), centerLon: Number($('fence-lon').value),
      radiusM: Number($('fence-radius').value), enabled: $('fence-enabled').checked,
      version: app.fenceVersion
    });
    app.fenceVersion = fence.version;
    $('fence-state').textContent = `Đã lưu · trạng thái ${fence.state}`;
  } catch (error) { $('fence-state').textContent = error.status === 409 ? 'Vùng đã đổi ở nơi khác; tải lại trước khi lưu.' : 'Không lưu được vùng.'; }
}

function go(screen) {
  document.querySelectorAll('.screen').forEach(element => { element.hidden = element.id !== screen; });
  document.querySelectorAll('nav button').forEach(button => { button.classList.toggle('active', button.dataset.screen === screen); });
  if (screen === 'map-screen') { ensureMap(); setTimeout(() => app.map?.invalidateSize(), 50); loadLocation(); }
  if (screen === 'history') loadHistory();
  if (screen === 'sos') loadIncidents();
  if (screen === 'geofence') loadFence();
}

function installationId() {
  let id = localStorage.getItem('smartcane-installation-id');
  if (id && /^[A-Za-z0-9_-]{1,64}$/.test(id)) return id;
  const bytes = new Uint8Array(16);
  crypto.getRandomValues(bytes);
  id = 'android-' + Array.from(bytes, byte => byte.toString(16).padStart(2, '0')).join('');
  localStorage.setItem('smartcane-installation-id', id);
  return id;
}

function openPushEvent(data) {
  const eventId = data?.event_id;
  const deviceId = data?.device_id;
  if (typeof eventId !== 'string' || !/^[A-Za-z0-9_-]{1,120}$/.test(eventId) ||
      typeof deviceId !== 'string' || !/^[A-Za-z0-9_-]{1,64}$/.test(deviceId)) return;
  if (!app.access) { app.pendingOpen = data; return; }
  if (!app.devices.some(device => device.deviceId === deviceId)) return;
  app.device = app.devices.find(device => device.deviceId === deviceId);
  renderDevices();
  go('sos');
  showIncident(eventId);
}

async function enablePush() {
  if (!Capacitor.isNativePlatform()) {
    $('push-state').textContent = 'Thông báo đẩy chỉ chạy trên Android đã cấu hình Firebase.';
    return;
  }
  if (!__SMARTCANE_FIREBASE_CONFIGURED__) {
    $('push-state').textContent = 'Chưa cấu hình Firebase cho bản Android này.';
    return;
  }
  try {
    if (!app.pushListenersReady) {
      await PushNotifications.addListener('registration', async token => {
        try {
          app.installationId = installationId();
          await api(`/api/me/installations/${app.installationId}/push-token`, 'PUT', { token: token.value });
          app.pushRegistered = true;
          $('push-state').textContent = 'Đã đăng ký nhận thông báo; chưa chứng minh điện thoại đã nhận push.';
        } catch (_) { $('push-state').textContent = 'Không lưu được token thông báo trên máy chủ.'; }
      });
      await PushNotifications.addListener('registrationError', () => {
        $('push-state').textContent = 'Đăng ký thông báo thất bại. Kiểm tra cấu hình Firebase.';
      });
      await PushNotifications.addListener('pushNotificationReceived', notification => {
        const data = notification.data || {};
        if (app.devices.some(device => device.deviceId === data.device_id))
          message('Có cảnh báo mới. Mở mục SOS để xem sau khi xác thực.');
      });
      await PushNotifications.addListener('pushNotificationActionPerformed', action =>
        openPushEvent(action.notification?.data));
      app.pushListenersReady = true;
    }
    let permission = await PushNotifications.checkPermissions();
    if (permission.receive !== 'granted') permission = await PushNotifications.requestPermissions();
    if (permission.receive !== 'granted') {
      $('push-state').textContent = 'Bạn chưa cho phép thông báo; vẫn xem dữ liệu trong ứng dụng được.';
      return;
    }
    await PushNotifications.register();
    $('push-state').textContent = 'Đang đăng ký thông báo…';
  } catch (_) { $('push-state').textContent = 'Không bật được thông báo trên thiết bị này.'; }
}

$('api-url').value = localStorage.getItem('smartcane-api-base') || '';
$('login-button').addEventListener('click', login);
$('password').addEventListener('keydown', event => { if (event.key === 'Enter') login(); });
$('logout-button').addEventListener('click', () => logout());
$('device-select').addEventListener('change', () => {
  const oldDevice = app.device;
  app.generation++;
  app.device = app.devices.find(device => device.deviceId === $('device-select').value);
  app.seenIncidents.delete(encodeURIComponent(app.device.deviceId));
  if (app.marker && app.map) app.map.removeLayer(app.marker);
  if (app.accuracy && app.map) app.map.removeLayer(app.accuracy);
  app.marker = app.accuracy = null;
  app.markerIsPhone = false;
  $('location-note').textContent = 'Đang tải vị trí thiết bị đã chọn…';
  revokePhoneReference(oldDevice, app.access);
  renderDevices();
  poll();
  go('overview');
});
$('history-load').addEventListener('click', loadHistory);
$('incidents-load').addEventListener('click', loadIncidents);
$('fence-save').addEventListener('click', saveFence);
$('push-enable').addEventListener('click', enablePush);
$('phone-share').addEventListener('click', sharePhoneReference);
$('phone-revoke').addEventListener('click', () => revokePhoneReference());
$('tts-enable').addEventListener('change', event => {
  app.ttsEnabled = event.target.checked;
  if (!app.ttsEnabled && 'speechSynthesis' in window) window.speechSynthesis.cancel();
});
document.querySelectorAll('nav button').forEach(button => button.addEventListener('click', () => go(button.dataset.screen)));
document.addEventListener('visibilitychange', () => { if (!document.hidden && app.access) poll(); });
