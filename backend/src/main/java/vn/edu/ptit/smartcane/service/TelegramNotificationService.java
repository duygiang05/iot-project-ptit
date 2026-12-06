package vn.edu.ptit.smartcane.service;

import java.net.URI;
import java.net.HttpURLConnection;
import java.net.URLEncoder;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.io.InputStream;
import java.io.OutputStreamWriter;
import java.io.InputStreamReader;
import java.io.BufferedReader;
import java.io.StringWriter;
import java.time.Duration;
import java.time.Instant;
import java.time.format.DateTimeFormatter;
import java.util.Locale;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import org.springframework.scheduling.annotation.Async;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

import vn.edu.ptit.smartcane.model.IncidentRecord;
import vn.edu.ptit.smartcane.realtime.RealtimeSaved;

/** Sends Telegram alerts after an incident has committed to the database. */
@Component
public class TelegramNotificationService {
    private static final int MAX_ATTEMPTS = 3;
    private static final long[] RETRY_DELAYS_MS = {0L, 2000L, 5000L};
    private final String botToken;
    private final String chatId;
    private final boolean enabled;
    public TelegramNotificationService(
            @Value("${smartcane.telegram.bot-token:}") String botToken,
            @Value("${smartcane.telegram.chat-id:}") String chatId,
            @Value("${smartcane.telegram.enabled:false}") boolean enabled) {
        this.botToken = botToken;
        this.chatId = chatId;
        this.enabled = enabled;
    }

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    @Async("telegramExecutor")
    public void onSaved(RealtimeSaved saved) {
        if (!"incident".equals(saved.type()) || !(saved.data() instanceof IncidentRecord incident)) return;
        if (!enabled || Boolean.TRUE.equals(incident.simulated) || !shouldNotify(incident)) return;
        if (botToken.isBlank() || chatId.isBlank()) {
            System.out.println("[TELEGRAM] not configured; skipped event_id=" + incident.eventId);
            return;
        }
        send(incident);
    }

    static boolean shouldNotify(IncidentRecord event) {
        return "SOS".equals(event.type) || "CANE_FALL_ALERT".equals(event.type);
    }

    static String formatMessage(IncidentRecord event) {
        boolean sos = "SOS".equals(event.type);
        String title = sos ? "🚨 CẢNH BÁO SOS KHẨN CẤP" : "⚠️ CẢNH BÁO GẬY ĐỔ";
        String instruction = sos
                ? "Vui lòng kiểm tra và hỗ trợ người sử dụng ngay."
                : "Gậy đã nghiêng quá lâu, vui lòng kiểm tra người sử dụng.";
        Instant occurredAt = event.deviceTimestamp != null ? event.deviceTimestamp : event.receivedAt;
        StringBuilder message = new StringBuilder()
                .append(title)
                .append("\n\nThiết bị: ").append(event.deviceId)
                .append("\nThời gian: ").append(DateTimeFormatter.ISO_INSTANT.format(occurredAt)).append(" (UTC)")
                .append("\n\n").append(instruction);

        if ((Boolean.TRUE.equals(event.gpsValid) || "PHONE_GPS".equals(event.locationSource))
                && event.latitude != null && event.longitude != null) {
            message.append(String.format(Locale.ROOT,
                    "\n\n📍 Vị trí: https://maps.google.com/?q=%.6f,%.6f",
                    event.latitude, event.longitude));
        } else {
            message.append("\n\n📍 Vị trí: Chưa có tín hiệu GPS");
        }
        message.append("\n\nMã sự kiện: ").append(event.eventId);
        return message.toString();
    }

    private void send(IncidentRecord event) {
        final Instant started = Instant.now();
        final String body = "chat_id=" + encode(chatId) + "&text=" + encode(formatMessage(event));
        for (int attempt = 0; attempt < MAX_ATTEMPTS; attempt++) {
            if (attempt > 0) sleepBeforeRetry(event, attempt);
            boolean sent = System.getProperty("os.name", "").toLowerCase(Locale.ROOT).contains("win")
                    ? sendViaWindowsPowerShell(event, body, started)
                    : sendViaJavaHttp(event, body, started);
            if (sent) return;
        }
        System.err.printf("[TELEGRAM] giving_up event_id=%s attempts=%d%n", event.eventId, MAX_ATTEMPTS);
    }

    private boolean sendViaJavaHttp(IncidentRecord event, String body, Instant started) {
        HttpURLConnection connection = null;
        try {
            URL url = URI.create("https://api.telegram.org/bot" + botToken + "/sendMessage").toURL();
            connection = (HttpURLConnection) url.openConnection();
            connection.setRequestMethod("POST");
            connection.setConnectTimeout(5000);
            connection.setReadTimeout(10000);
            connection.setDoOutput(true);
            connection.setRequestProperty("Content-Type", "application/x-www-form-urlencoded; charset=UTF-8");
            connection.getOutputStream().write(body.getBytes(StandardCharsets.UTF_8));

            int statusCode = connection.getResponseCode();
            InputStream responseStream = statusCode >= 400
                    ? connection.getErrorStream() : connection.getInputStream();
            String responseBody = responseStream == null ? ""
                    : new String(responseStream.readAllBytes(), StandardCharsets.UTF_8);
            if (statusCode >= 200 && statusCode < 300 && responseBody.contains("\"ok\":true")) {
                logSent(event, started);
                return true;
            }
            System.err.printf("[TELEGRAM] attempt_rejected event_id=%s status=%d%n", event.eventId, statusCode);
        } catch (Exception ex) {
            // Never print request URI or exception details: the URI contains the bot token.
            System.err.printf("[TELEGRAM] attempt_failed event_id=%s error=%s%n",
                    event.eventId, ex.getClass().getSimpleName());
        } finally {
            if (connection != null) connection.disconnect();
        }
        return false;
    }

    /** Windows fallback: the local PowerShell/cURL network path works even
     * when the JDK socket path is blocked by the machine's network policy. */
    private boolean sendViaWindowsPowerShell(IncidentRecord event, String body, Instant started) {
        String script = "$body=[Console]::In.ReadToEnd(); "
                + "$r=Invoke-RestMethod -Method Post "
                + "-Uri ('https://api.telegram.org/bot' + $env:TELEGRAM_BOT_TOKEN + '/sendMessage') "
                + "-Body $body -ContentType 'application/x-www-form-urlencoded'; "
                + "$r | ConvertTo-Json -Compress";
        try {
            ProcessBuilder builder = new ProcessBuilder(
                    "powershell.exe", "-NoProfile", "-NonInteractive", "-Command", script)
                    .redirectErrorStream(true);
            builder.environment().put("TELEGRAM_BOT_TOKEN", botToken);
            Process process = builder.start();
            try (OutputStreamWriter writer = new OutputStreamWriter(process.getOutputStream(), StandardCharsets.UTF_8)) {
                writer.write(body);
            }
            StringWriter output = new StringWriter();
            try (BufferedReader reader = new BufferedReader(
                    new InputStreamReader(process.getInputStream(), StandardCharsets.UTF_8))) {
                String line;
                while ((line = reader.readLine()) != null) output.append(line);
            }
            boolean finished = process.waitFor(15, java.util.concurrent.TimeUnit.SECONDS);
            String response = output.toString();
            if (finished && process.exitValue() == 0
                    && (response.contains("\"ok\":true") || response.contains("\"ok\": true"))) {
                logSent(event, started);
                return true;
            } else {
                System.err.printf("[TELEGRAM] attempt_rejected event_id=%s status=windows-powershell%n", event.eventId);
            }
        } catch (Exception ex) {
            System.err.printf("[TELEGRAM] attempt_failed event_id=%s error=%s%n",
                    event.eventId, ex.getClass().getSimpleName());
        }
        return false;
    }

    private static void logSent(IncidentRecord event, Instant started) {
        System.out.printf("[TELEGRAM] sent event_id=%s end_to_end_ms=%d http_ms=%d%n",
                event.eventId, Duration.between(event.receivedAt, Instant.now()).toMillis(),
                Duration.between(started, Instant.now()).toMillis());
    }

    private static void sleepBeforeRetry(IncidentRecord event, int attempt) {
        try {
            Thread.sleep(RETRY_DELAYS_MS[attempt]);
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
            System.err.printf("[TELEGRAM] retry_interrupted event_id=%s%n", event.eventId);
        }
    }

    private static String encode(String value) {
        return URLEncoder.encode(value, StandardCharsets.UTF_8);
    }
}
