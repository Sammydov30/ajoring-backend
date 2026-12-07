package com.ajoring.api.notification;

/** Sends an SMS. A real provider (Termii, Twilio, …) replaces the dev simulator later. */
public interface SmsSender {

    void send(String to, String message);
}
