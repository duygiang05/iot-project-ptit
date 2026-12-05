package vn.edu.ptit.smartcane.service;

import vn.edu.ptit.smartcane.model.DeviceTokenRecord;
import vn.edu.ptit.smartcane.model.IncidentRecord;

public interface NotificationProvider {
    String channel();
    void accept(IncidentRecord incident, DeviceTokenRecord recipient) throws Exception;
}
