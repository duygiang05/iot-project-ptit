// Local web configuration. Override from an untracked config.local.js when needed.
window.SMARTCANE_CONFIG = Object.assign({
  apiBaseUrl: 'http://127.0.0.1:8081',
  deviceId: 'cane-01',
  mode: 'live'
}, window.SMARTCANE_CONFIG || {});
