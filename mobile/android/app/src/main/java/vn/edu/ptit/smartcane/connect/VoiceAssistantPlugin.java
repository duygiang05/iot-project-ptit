package vn.edu.ptit.smartcane.connect;

import android.Manifest;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.media.Ringtone;
import android.media.RingtoneManager;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.VibrationEffect;
import android.os.Vibrator;
import android.speech.RecognitionListener;
import android.speech.RecognizerIntent;
import android.speech.SpeechRecognizer;
import android.speech.tts.TextToSpeech;

import androidx.core.app.NotificationCompat;
import androidx.core.app.NotificationManagerCompat;
import androidx.core.content.ContextCompat;

import com.getcapacitor.JSObject;
import com.getcapacitor.PermissionState;
import com.getcapacitor.Plugin;
import com.getcapacitor.PluginCall;
import com.getcapacitor.PluginMethod;
import com.getcapacitor.annotation.CapacitorPlugin;
import com.getcapacitor.annotation.Permission;
import com.getcapacitor.annotation.PermissionCallback;

import java.util.ArrayList;
import java.util.Locale;

@CapacitorPlugin(
    name = "VoiceAssistant",
    permissions = {
        @Permission(alias = "microphone", strings = { Manifest.permission.RECORD_AUDIO }),
        @Permission(alias = "notifications", strings = { Manifest.permission.POST_NOTIFICATIONS })
    }
)
public class VoiceAssistantPlugin extends Plugin {
    private static final String CHANNEL_ID = "smartcane_connect_alerts";
    private static final int NOTIFICATION_ID = 2001;

    private static volatile VoiceAssistantPlugin activeInstance;
    private static volatile boolean volumeKeyTriggerEnabled = false;

    private TextToSpeech tts;
    private boolean ttsReady = false;
    private SpeechRecognizer recognizer;
    private boolean listening = false;
    private Ringtone currentRingtone;
    private Vibrator vibrator;

    public static boolean isVolumeKeyTriggerEnabled() {
        return volumeKeyTriggerEnabled;
    }

    public static void onVolumeKeyTriggered() {
        VoiceAssistantPlugin plugin = activeInstance;
        if (plugin != null) {
            JSObject data = new JSObject();
            data.put("source", "volume_key");
            plugin.notifyListeners("hardwareTrigger", data);
        }
    }

    @Override
    @SuppressWarnings("deprecation")
    public void load() {
        activeInstance = this;
        Context ctx = getContext().getApplicationContext();
        vibrator = (Vibrator) ctx.getSystemService(Context.VIBRATOR_SERVICE);
        createNotificationChannel(ctx);
        tts = new TextToSpeech(ctx, status -> {
            if (status == TextToSpeech.SUCCESS && tts != null) {
                int res = tts.setLanguage(new Locale("vi", "VN"));
                ttsReady = (res != TextToSpeech.LANG_MISSING_DATA && res != TextToSpeech.LANG_NOT_SUPPORTED);
                if (!ttsReady) {
                    tts.setLanguage(Locale.getDefault());
                    ttsReady = true;
                }
            }
        });
    }

    @Override
    protected void handleOnDestroy() {
        if (activeInstance == this) {
            activeInstance = null;
        }
        stopRingtone();
        if (tts != null) {
            tts.stop();
            tts.shutdown();
            tts = null;
        }
        getActivity().runOnUiThread(() -> {
            if (recognizer != null) {
                try { recognizer.destroy(); } catch (Exception ignored) {}
                recognizer = null;
            }
        });
        super.handleOnDestroy();
    }

    private void createNotificationChannel(Context ctx) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            NotificationChannel channel = new NotificationChannel(
                CHANNEL_ID,
                "Cảnh báo khẩn cấp Smart Cane",
                NotificationManager.IMPORTANCE_HIGH
            );
            channel.setDescription("Thông báo SOS, ngã gậy và cảnh báo vùng an toàn");
            channel.enableVibration(true);
            NotificationManager manager = ctx.getSystemService(NotificationManager.class);
            if (manager != null) {
                manager.createNotificationChannel(channel);
            }
        }
    }

    @PluginMethod
    public void setVolumeKeyTrigger(PluginCall call) {
        volumeKeyTriggerEnabled = Boolean.TRUE.equals(call.getBoolean("enabled", false));
        call.resolve();
    }

    @PluginMethod
    public void speak(PluginCall call) {
        String text = call.getString("text", "");
        boolean flush = Boolean.TRUE.equals(call.getBoolean("flush", true));
        if (text != null && !text.isBlank()) {
            speakInternal(text, flush);
        }
        call.resolve();
    }

    @PluginMethod
    public void stopSpeak(PluginCall call) {
        if (tts != null) {
            tts.stop();
        }
        call.resolve();
    }

    @PluginMethod
    public void startListening(PluginCall call) {
        if (getPermissionState("microphone") != PermissionState.GRANTED) {
            requestPermissionForAlias("microphone", call, "micPermissionCallback");
            return;
        }
        beginSpeechRecognition(call);
    }

    @PermissionCallback
    private void micPermissionCallback(PluginCall call) {
        if (getPermissionState("microphone") == PermissionState.GRANTED) {
            beginSpeechRecognition(call);
        } else {
            call.reject("Chưa cấp quyền micro");
        }
    }

    private void beginSpeechRecognition(PluginCall call) {
        getActivity().runOnUiThread(() -> {
            try {
                if (!SpeechRecognizer.isRecognitionAvailable(getContext())) {
                    emitState("error", "Thiết bị chưa bật nhận dạng giọng nói Google");
                    call.reject("Speech recognition unavailable");
                    return;
                }
                if (tts != null) {
                    tts.stop();
                }
                if (recognizer != null) {
                    try { recognizer.cancel(); recognizer.destroy(); } catch (Exception ignored) {}
                    recognizer = null;
                }
                recognizer = SpeechRecognizer.createSpeechRecognizer(getContext());
                recognizer.setRecognitionListener(new RecognitionListener() {
                    @Override public void onReadyForSpeech(Bundle params) {
                        listening = true;
                        vibrateMs(50);
                        emitState("listening", null);
                    }
                    @Override public void onBeginningOfSpeech() {}
                    @Override public void onRmsChanged(float rmsdB) {}
                    @Override public void onBufferReceived(byte[] buffer) {}
                    @Override public void onEndOfSpeech() {
                        listening = false;
                        emitState("processing", null);
                    }
                    @Override public void onError(int error) {
                        listening = false;
                        emitState("idle", error == SpeechRecognizer.ERROR_NO_MATCH || error == SpeechRecognizer.ERROR_SPEECH_TIMEOUT
                            ? "no_match" : "error_" + error);
                    }
                    @Override public void onResults(Bundle results) {
                        listening = false;
                        ArrayList<String> matches = results.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION);
                        if (matches != null && !matches.isEmpty()) {
                            JSObject payload = new JSObject();
                            payload.put("text", matches.get(0));
                            payload.put("partial", false);
                            notifyListeners("voiceResult", payload);
                        }
                        emitState("idle", null);
                    }
                    @Override public void onPartialResults(Bundle partialResults) {
                        ArrayList<String> matches = partialResults.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION);
                        if (matches != null && !matches.isEmpty()) {
                            JSObject payload = new JSObject();
                            payload.put("text", matches.get(0));
                            payload.put("partial", true);
                            notifyListeners("voiceResult", payload);
                        }
                    }
                    @Override public void onEvent(int eventType, Bundle params) {}
                });

                Intent intent = new Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH);
                intent.putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM);
                intent.putExtra(RecognizerIntent.EXTRA_LANGUAGE, "vi-VN");
                intent.putExtra(RecognizerIntent.EXTRA_LANGUAGE_PREFERENCE, "vi-VN");
                intent.putExtra(RecognizerIntent.EXTRA_ONLY_RETURN_LANGUAGE_PREFERENCE, false);
                intent.putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true);
                intent.putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 3);
                recognizer.startListening(intent);
                call.resolve();
            } catch (Exception ex) {
                listening = false;
                emitState("error", ex.getMessage());
                call.reject(ex.getMessage());
            }
        });
    }

    @PluginMethod
    public void stopListening(PluginCall call) {
        getActivity().runOnUiThread(() -> {
            listening = false;
            if (recognizer != null) {
                try { recognizer.stopListening(); recognizer.cancel(); } catch (Exception ignored) {}
            }
            emitState("idle", null);
            call.resolve();
        });
    }

    @PluginMethod
    public void triggerAlarm(PluginCall call) {
        String title = call.getString("title", "Cảnh báo khẩn cấp Smart Cane");
        String message = call.getString("message", "Phát hiện tín hiệu khẩn cấp từ gậy!");
        boolean vibrate = Boolean.TRUE.equals(call.getBoolean("vibrate", true));
        boolean ringtone = Boolean.TRUE.equals(call.getBoolean("ringtone", true));
        boolean speak = Boolean.TRUE.equals(call.getBoolean("speak", true));

        postNotification(title, message);
        if (vibrate) vibrateEmergency();
        if (ringtone) startRingtone();
        if (speak && message != null && !message.isBlank()) speakInternal(message, true);
        call.resolve();
    }

    @PluginMethod
    public void stopAlarm(PluginCall call) {
        stopRingtone();
        if (vibrator != null) {
            try { vibrator.cancel(); } catch (Exception ignored) {}
        }
        if (tts != null) {
            tts.stop();
        }
        NotificationManagerCompat.from(getContext()).cancel(NOTIFICATION_ID);
        call.resolve();
    }

    @PluginMethod
    public void vibrateShort(PluginCall call) {
        int duration = call.getInt("durationMs", 60);
        vibrateMs(Math.max(20, Math.min(600, duration)));
        call.resolve();
    }

    @PluginMethod
    public void dialPhone(PluginCall call) {
        String phone = call.getString("phone", "").trim();
        if (phone.isEmpty()) {
            call.reject("Thiếu số điện thoại");
            return;
        }
        Intent intent = new Intent(Intent.ACTION_DIAL, Uri.parse("tel:" + Uri.encode(phone)));
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        getContext().startActivity(intent);
        call.resolve();
    }

    @PluginMethod
    public void openMaps(PluginCall call) {
        Double lat = call.getDouble("lat");
        Double lon = call.getDouble("lon");
        String label = call.getString("label", "Vị trí gậy");
        if (lat == null || lon == null) {
            call.reject("Chưa có tọa độ");
            return;
        }
        Uri geo = Uri.parse(String.format(Locale.US, "geo:%.6f,%.6f?q=%.6f,%.6f(%s)",
            lat, lon, lat, lon, Uri.encode(label)));
        Intent intent = new Intent(Intent.ACTION_VIEW, geo);
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        try {
            getContext().startActivity(intent);
        } catch (Exception ex) {
            Uri web = Uri.parse(String.format(Locale.US, "https://www.google.com/maps/search/?api=1&query=%.6f,%.6f", lat, lon));
            Intent fallback = new Intent(Intent.ACTION_VIEW, web);
            fallback.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            getContext().startActivity(fallback);
        }
        call.resolve();
    }

    @PluginMethod
    public void getAppVersion(PluginCall call) {
        JSObject res = new JSObject();
        try {
            PackageInfo info = getContext().getPackageManager().getPackageInfo(getContext().getPackageName(), 0);
            res.put("versionName", info.versionName);
            res.put("versionCode", Build.VERSION.SDK_INT >= Build.VERSION_CODES.P ? info.getLongVersionCode() : info.versionCode);
        } catch (Exception ex) {
            res.put("versionName", "1.0");
            res.put("versionCode", 1);
        }
        call.resolve(res);
    }

    private void emitState(String state, String message) {
        JSObject data = new JSObject();
        data.put("state", state);
        if (message != null) data.put("message", message);
        notifyListeners("voiceState", data);
    }

    private void speakInternal(String text, boolean flush) {
        if (tts != null && ttsReady) {
            int mode = flush ? TextToSpeech.QUEUE_FLUSH : TextToSpeech.QUEUE_ADD;
            tts.speak(text, mode, null, "sc_tts_" + System.currentTimeMillis());
        }
    }

    @SuppressWarnings("deprecation")
    private void vibrateMs(long ms) {
        if (vibrator == null || !vibrator.hasVibrator()) return;
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            vibrator.vibrate(VibrationEffect.createOneShot(ms, VibrationEffect.DEFAULT_AMPLITUDE));
        } else {
            vibrator.vibrate(ms);
        }
    }

    @SuppressWarnings("deprecation")
    private void vibrateEmergency() {
        if (vibrator == null || !vibrator.hasVibrator()) return;
        long[] pattern = { 0, 450, 200, 450, 200, 600 };
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            vibrator.vibrate(VibrationEffect.createWaveform(pattern, -1));
        } else {
            vibrator.vibrate(pattern, -1);
        }
    }

    private void startRingtone() {
        try {
            stopRingtone();
            Uri uri = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM);
            if (uri == null) uri = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION);
            if (uri != null) {
                currentRingtone = RingtoneManager.getRingtone(getContext(), uri);
                if (currentRingtone != null) currentRingtone.play();
            }
        } catch (Exception ignored) {}
    }

    private void stopRingtone() {
        try {
            if (currentRingtone != null && currentRingtone.isPlaying()) currentRingtone.stop();
        } catch (Exception ignored) {}
    }

    private void postNotification(String title, String message) {
        Context ctx = getContext();
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU
                && ContextCompat.checkSelfPermission(ctx, Manifest.permission.POST_NOTIFICATIONS)
                != PackageManager.PERMISSION_GRANTED) {
            return;
        }
        Intent openIntent = new Intent(ctx, MainActivity.class);
        openIntent.setFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP | Intent.FLAG_ACTIVITY_CLEAR_TOP);
        PendingIntent pending = PendingIntent.getActivity(
            ctx, 0, openIntent, PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);

        NotificationCompat.Builder builder = new NotificationCompat.Builder(ctx, CHANNEL_ID)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle(title)
            .setContentText(message)
            .setStyle(new NotificationCompat.BigTextStyle().bigText(message))
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setCategory(NotificationCompat.CATEGORY_ALARM)
            .setAutoCancel(true)
            .setContentIntent(pending);

        NotificationManagerCompat.from(ctx).notify(NOTIFICATION_ID, builder.build());
    }
}
