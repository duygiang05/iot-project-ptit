package vn.edu.ptit.smartcane.service;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;
import vn.edu.ptit.smartcane.model.DeviceTokenRecord;
import vn.edu.ptit.smartcane.model.IncidentRecord;

@Component
@ConditionalOnProperty(name = "smartcane.notification.provider", havingValue = "fake", matchIfMissing = true)
public class FakeNotificationProvider implements NotificationProvider {
    @Override public String channel() { return "FAKE"; }
    @Override public void accept(IncidentRecord incident, DeviceTokenRecord recipient) { /* no network call */ }
}
