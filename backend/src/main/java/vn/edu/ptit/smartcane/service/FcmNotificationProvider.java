package vn.edu.ptit.smartcane.service;

import com.google.auth.oauth2.GoogleCredentials;
import com.google.firebase.FirebaseApp;
import com.google.firebase.FirebaseOptions;
import com.google.firebase.messaging.FirebaseMessaging;
import com.google.firebase.messaging.FirebaseMessagingException;
import com.google.firebase.messaging.Message;
import com.google.firebase.messaging.MessagingErrorCode;
import com.google.firebase.messaging.Notification;
import java.io.IOException;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;
import vn.edu.ptit.smartcane.model.DeviceTokenRecord;
import vn.edu.ptit.smartcane.model.IncidentRecord;

@Component
@ConditionalOnProperty(name = "smartcane.notification.provider", havingValue = "fcm")
public class FcmNotificationProvider implements NotificationProvider {
    public FcmNotificationProvider() throws IOException {
        if (FirebaseApp.getApps().isEmpty()) {
            FirebaseApp.initializeApp(FirebaseOptions.builder()
                    .setCredentials(GoogleCredentials.getApplicationDefault()).build());
        }
    }
    @Override public String channel() { return "FCM"; }
    @Override public void accept(IncidentRecord incident, DeviceTokenRecord recipient) throws Exception {
        Message message = Message.builder()
                .setToken(recipient.token)
                .setNotification(Notification.builder().setTitle("Smart Cane: cảnh báo")
                        .setBody("Mở ứng dụng để xem sự kiện và vị trí sau khi đăng nhập.").build())
                .putData("event_id", incident.eventId)
                .putData("device_id", incident.deviceId)
                .putData("type", incident.type)
                .putData("schema_version", "5")
                .build();
        try {
            FirebaseMessaging.getInstance().send(message); // accepted by FCM, not handset delivery
        } catch (FirebaseMessagingException ex) {
            if (ex.getMessagingErrorCode() == MessagingErrorCode.UNREGISTERED)
                throw new InvalidNotificationTokenException(ex);
            throw ex;
        }
    }
}
