package vn.edu.ptit.smartcane;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
@SpringBootApplication
public class SmartCaneApplication {
 public static void main(String[] args) {
  // Some Windows networks advertise an IPv6 route that cannot reach the
  // Telegram API, while IPv4 is available. Prefer IPv4 before HttpClient is
  // created so incident notifications do not fail with ConnectException.
  System.setProperty("java.net.preferIPv4Stack", "true");
  System.setProperty("java.net.preferIPv6Addresses", "false");
  SpringApplication.run(SmartCaneApplication.class,args);
 }
}
