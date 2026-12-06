package vn.edu.ptit.smartcane.service;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.core.JsonProcessingException;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import vn.edu.ptit.smartcane.model.*;
import vn.edu.ptit.smartcane.repo.*;
import vn.edu.ptit.smartcane.realtime.RealtimeSaved;
import java.time.Instant;
import java.util.Set;
import java.util.List;
import org.springframework.data.domain.PageRequest;
import java.security.MessageDigest;
import java.nio.charset.StandardCharsets;
import java.util.HexFormat;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import vn.edu.ptit.smartcane.model.DeviceRecord;
import vn.edu.ptit.smartcane.repo.DeviceRepository;

@Service
public class MessageService {
 private static final Set<String> EVENT_TYPES=Set.of("SOS","CANE_FALL_SUSPECTED","CANE_FALL_ALERT","CANCEL","GEOFENCE_ALERT");
 private static final Set<String> LOCATION_SOURCES=Set.of("GNSS","WIFI","LAST_KNOWN","NONE","PHONE_GPS");
 private static final Set<String> NETWORK_TYPES=Set.of("WIFI","LTE","NONE","UNKNOWN");
 private static final Set<String> VOICE_STATES=Set.of("IDLE","PLAYING","UNAVAILABLE","ERROR");
 private static final Set<String> CANE_MODES=Set.of("OUTDOOR","INDOOR","SILENT");
 private static final Set<String> LED_MODES=Set.of("AUTO","ON","OFF");
 private final TelemetryRepository telemetry; private final IncidentRepository incidents;
 private final ObjectMapper json;
 private final ApplicationEventPublisher publisher;
 private final DeviceRepository devices;
 private final boolean securityEnabled;
 private final PhoneLocationService phoneLocation;
 public MessageService(TelemetryRepository t,IncidentRepository i,ObjectMapper j,ApplicationEventPublisher p){
   this(t,i,j,p,null,false,null);
 }
 public MessageService(TelemetryRepository t,IncidentRepository i,ObjectMapper j,ApplicationEventPublisher p,
     DeviceRepository devices,boolean securityEnabled){
   this(t,i,j,p,devices,securityEnabled,null);
 }
 @Autowired
 public MessageService(TelemetryRepository t,IncidentRepository i,ObjectMapper j,ApplicationEventPublisher p,
     DeviceRepository devices,@Value("${smartcane.security.enabled:false}") boolean securityEnabled,
     PhoneLocationService phoneLocation){
   telemetry=t;incidents=i;json=j;publisher=p;this.devices=devices;this.securityEnabled=securityEnabled;
   this.phoneLocation=phoneLocation;
 }
 static String stringRequired(JsonNode node,String key){
   JsonNode v=node.get(key);
   if(v==null || !v.isTextual() || v.asText().isBlank() || v.asText().length()>120)throw new IllegalArgumentException("Invalid field: "+key);
   return v.asText();
 }
 static Instant optionalTimestamp(JsonNode node){
   JsonNode v=node.get("timestamp");
   if(v==null || v.isNull()) return null;
   if(!v.isTextual())throw new IllegalArgumentException("timestamp must be ISO-8601 string");
   try{return Instant.parse(v.asText());}catch(Exception e){throw new IllegalArgumentException("Invalid timestamp");}
 }
 static Double optionalDouble(JsonNode n,String k,Double min, Double max){
   JsonNode v=n.get(k);if(v==null||v.isNull())return null;
   if(!v.isNumber()||!Double.isFinite(v.asDouble())||v.asDouble()<min||v.asDouble()>max)throw new IllegalArgumentException("Invalid "+k);
   return v.asDouble();
 }
 static Boolean optionalBool(JsonNode n,String k){
   JsonNode v=n.get(k);if(v==null||v.isNull())return null;
   if(!v.isBoolean())throw new IllegalArgumentException("Invalid "+k);
   return v.asBoolean();
 }
 static Integer optionalInt(JsonNode n,String k){
   JsonNode v=n.get(k);if(v==null||v.isNull())return null;
   if(!v.isIntegralNumber()||!v.canConvertToInt()||v.asInt()<0||v.asInt()>4095)throw new IllegalArgumentException("Invalid "+k);
   return v.asInt();
 }
 static Long optionalLong(JsonNode n,String k){
   JsonNode v=n.get(k);if(v==null||v.isNull())return null;
   if(!v.isIntegralNumber()||!v.canConvertToLong()||v.asLong()<0||v.asLong()>60000)throw new IllegalArgumentException("Invalid "+k);
   return v.asLong();
 }
 static Integer boundedInt(JsonNode n,String k,int min,int max){JsonNode v=n.get(k);if(v==null||v.isNull())return null;if(!v.isIntegralNumber()||!v.canConvertToInt()||v.asInt()<min||v.asInt()>max)throw new IllegalArgumentException("Invalid "+k);return v.asInt();}
 static Long nonnegativeLong(JsonNode n,String k){JsonNode v=n.get(k);if(v==null||v.isNull())return null;if(!v.isIntegralNumber()||!v.canConvertToLong()||v.asLong()<0)throw new IllegalArgumentException("Invalid "+k);return v.asLong();}
 static String optionalEnum(JsonNode n,String k,Set<String> values){JsonNode v=n.get(k);if(v==null||v.isNull())return null;if(!v.isTextual()||!values.contains(v.asText()))throw new IllegalArgumentException("Invalid "+k);return v.asText();}
 static String optionalShortString(JsonNode n,String k){JsonNode v=n.get(k);if(v==null||v.isNull())return null;if(!v.isTextual()||v.asText().isBlank()||v.asText().length()>120)throw new IllegalArgumentException("Invalid "+k);return v.asText();}
 static Instant optionalInstant(JsonNode n,String k){JsonNode v=n.get(k);if(v==null||v.isNull())return null;if(!v.isTextual())throw new IllegalArgumentException("Invalid "+k);try{return Instant.parse(v.asText());}catch(Exception ex){throw new IllegalArgumentException("Invalid "+k);}}
 private JsonNode parse(String payload){if(payload==null||payload.length()>16384)throw new IllegalArgumentException("Invalid payload size");try{JsonNode n=json.readTree(payload);if(n==null||!n.isObject())throw new IllegalArgumentException("Expected JSON object");return n;}catch(JsonProcessingException ex){throw new IllegalArgumentException("Malformed JSON",ex);}}
 static void validateLocation(String source,Boolean gps,Double lat,Double lon,Instant timestamp){
   if((lat==null)!=(lon==null))throw new IllegalArgumentException("Coordinates must be paired");
   if(Boolean.TRUE.equals(gps)&&(lat==null||"WIFI".equals(source)||"NONE".equals(source)||"LAST_KNOWN".equals(source)))throw new IllegalArgumentException("Invalid GNSS fix");
   if("GNSS".equals(source)&&(!Boolean.TRUE.equals(gps)||lat==null))throw new IllegalArgumentException("GNSS requires fix");
   if(("WIFI".equals(source)||"LAST_KNOWN".equals(source))&&(lat==null||timestamp==null||Boolean.TRUE.equals(gps)))throw new IllegalArgumentException("Location source requires coordinates and timestamp");
   if("NONE".equals(source)&&lat!=null)throw new IllegalArgumentException("NONE cannot have coordinates");
 }
 static String eventHash(JsonNode n){
   try {
     StringBuilder canonical=new StringBuilder();
     for(String key: new String[]{"event_id","device_id","type","timestamp","latitude","longitude",
         "gps_valid","location_source","location_timestamp","target_event_id"})
       canonical.append(key).append('=').append(n.path(key).asText("")).append(';');
     byte[] digest=MessageDigest.getInstance("SHA-256").digest(canonical.toString().getBytes(StandardCharsets.UTF_8));
     return HexFormat.of().formatHex(digest);
   }catch(Exception ex){throw new IllegalArgumentException("Cannot hash event",ex);}
 }
 private String validateTopic(JsonNode n,String topic,String suffix){
   String id=stringRequired(n,"device_id");
   if(!id.matches("[A-Za-z0-9_-]{1,64}")||!topic.equals("smartcane/"+id+"/"+suffix))throw new IllegalArgumentException("device_id and topic mismatch");
   if(securityEnabled && (devices==null || devices.findById(id).filter(d -> Boolean.TRUE.equals(d.enabled)).isEmpty()))
     throw new IllegalArgumentException("Unregistered device");
   return id;
 }
 private Boolean deviceSimulated(String id,Boolean payloadValue){
   if(!securityEnabled)return payloadValue;
   DeviceRecord device=devices.findById(id).orElseThrow();
   return "SIM".equals(device.type);
 }
 @Transactional
 public void process(String topic,String payload){
  JsonNode n=parse(payload);
  if(topic.endsWith("/telemetry")){
   String id=validateTopic(n,topic,"telemetry");
   TelemetryRecord t=new TelemetryRecord(id,Instant.now());
   t.deviceTimestamp=optionalTimestamp(n);
   t.distanceCm=optionalDouble(n,"distance_cm",0.0,1000.0);
   t.downDistanceCm=optionalDouble(n,"distance_down_cm",0.0,1000.0);
   t.pitch=optionalDouble(n,"pitch",-180.0,180.0);
   t.tiltAngle=optionalDouble(n,"tilt_angle",0.0,180.0);
   if(t.tiltAngle==null && t.pitch!=null) t.tiltAngle=Math.abs(t.pitch);
   t.latitude=optionalDouble(n,"latitude",-90.0,90.0);t.longitude=optionalDouble(n,"longitude",-180.0,180.0);
   t.gpsValid=optionalBool(n,"gps_valid");t.waterDetected=optionalBool(n,"water_detected");
   t.waterAdc=optionalInt(n,"water_adc");
   t.ledOn=optionalBool(n,"led_on");t.motorOn=optionalBool(n,"motor_on");
   t.fallWarning=optionalBool(n,"fall_warning");t.sosActive=optionalBool(n,"sos_active");
   t.fallWarningRemainingMs=optionalLong(n,"fall_warning_remaining_ms");t.lightLevel=optionalInt(n,"light_level");
   t.batteryVoltage=optionalDouble(n,"battery_voltage",0.0,5.0);
   t.schemaVersion=boundedInt(n,"schema_version",4,5);t.simulated=deviceSimulated(id,optionalBool(n,"simulated"));
   t.bootId=optionalShortString(n,"boot_id");t.seq=nonnegativeLong(n,"seq");
   t.gpsSatellites=boundedInt(n,"gps_satellites",0,255);t.gpsHdop=optionalDouble(n,"gps_hdop",0.0,100.0);
   t.gpsFixAgeMs=nonnegativeLong(n,"gps_fix_age_ms");
   t.locationSource=optionalEnum(n,"location_source",LOCATION_SOURCES);
   t.locationTimestamp=optionalInstant(n,"location_timestamp");
   t.locationAccuracyM=optionalDouble(n,"location_accuracy_m",0.0,100000.0);
   t.networkType=optionalEnum(n,"network_type",NETWORK_TYPES);
   t.voiceState=optionalEnum(n,"voice_state",VOICE_STATES);
   t.caneMode=optionalEnum(n,"cane_mode",CANE_MODES);
   t.ledMode=optionalEnum(n,"led_mode",LED_MODES);
   t.findActive=optionalBool(n,"find_active");
   t.reassuranceActive=optionalBool(n,"reassurance_active");
   t.batteryPercent=boundedInt(n,"battery_percent",0,100);
   validateLocation(t.locationSource,t.gpsValid,t.latitude,t.longitude,t.locationTimestamp);
   if(t.locationSource==null)t.locationSource=Boolean.TRUE.equals(t.gpsValid)?"GNSS":"NONE";
   if(phoneLocation!=null){
     PhoneLocationService.Fix pFix=phoneLocation.getFresh(id);
     if(pFix!=null){
       t.latitude=pFix.latitude();
       t.longitude=pFix.longitude();
       t.locationAccuracyM=pFix.accuracyM();
       t.locationTimestamp=pFix.measuredAt();
       t.locationSource="PHONE_GPS";
     }
   }
   // V5 QoS duplicates and delayed frames from the same boot cannot replace
   // current sensor/location state. Legacy V4 has no sequence to compare.
   if(t.bootId!=null && t.seq!=null){
     List<TelemetryRecord> latest=telemetry.findByDeviceIdAndBootIdAndSeqIsNotNullOrderBySeqDesc(
         id,t.bootId,PageRequest.of(0,1));
     if(!latest.isEmpty() && latest.get(0).seq>=t.seq)return;
   }
   telemetry.save(t);
   publisher.publishEvent(new RealtimeSaved(id,"telemetry",t));
  }else if(topic.endsWith("/events")){
   String id=validateTopic(n,topic,"events");
   String eventId=stringRequired(n,"event_id");String type=stringRequired(n,"type");
   if(!EVENT_TYPES.contains(type))throw new IllegalArgumentException("Unknown event type");
   String hash=eventHash(n);
   if(incidents.existsByEventId(eventId)){
     incidents.findByEventId(eventId).ifPresent(existing -> {
       if(!existing.deviceId.equals(id)||!existing.type.equals(type)||
           existing.payloadHash!=null&&!existing.payloadHash.equals(hash))
         throw new IllegalArgumentException("Conflicting event_id");
       publisher.publishEvent(new EventStored(id,eventId));
     });
     return;
   }
   IncidentRecord e=new IncidentRecord(eventId,id,type,Instant.now());e.deviceTimestamp=optionalTimestamp(n);
   e.latitude=optionalDouble(n,"latitude",-90.0,90.0);e.longitude=optionalDouble(n,"longitude",-180.0,180.0);e.gpsValid=optionalBool(n,"gps_valid");
   e.schemaVersion=boundedInt(n,"schema_version",4,5);e.simulated=deviceSimulated(id,optionalBool(n,"simulated"));
   e.locationSource=optionalEnum(n,"location_source",LOCATION_SOURCES);e.locationTimestamp=optionalInstant(n,"location_timestamp");
   e.targetEventId=optionalShortString(n,"target_event_id");
   e.payloadHash=hash;
   validateLocation(e.locationSource,e.gpsValid,e.latitude,e.longitude,e.locationTimestamp);
   if(e.locationSource==null)e.locationSource=Boolean.TRUE.equals(e.gpsValid)?"GNSS":"NONE";
   if(phoneLocation!=null){
     PhoneLocationService.Fix pFix=phoneLocation.getFresh(id);
     if(pFix!=null){
       e.latitude=pFix.latitude();
       e.longitude=pFix.longitude();
       e.locationTimestamp=pFix.measuredAt();
       e.locationSource="PHONE_GPS";
     }
   }
   incidents.save(e);
   publisher.publishEvent(new RealtimeSaved(id,"incident",e));
   publisher.publishEvent(new EventStored(id,eventId));
  }else throw new IllegalArgumentException("Unsupported topic");
 }
}
