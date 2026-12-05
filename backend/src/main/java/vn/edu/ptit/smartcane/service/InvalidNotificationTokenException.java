package vn.edu.ptit.smartcane.service;

public class InvalidNotificationTokenException extends Exception {
    public InvalidNotificationTokenException(Throwable cause) { super("Notification token is unregistered", cause); }
}
