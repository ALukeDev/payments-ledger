package io.github.alukedev.ledger.security;

import jakarta.servlet.http.HttpServletRequest;

public record ClientDetails(String ipAddress, String device) {

    private static final int MAX_DEVICE_LENGTH = 255;

    public static ClientDetails of(HttpServletRequest request) {
        String device = request.getHeader("User-Agent");
        if (device != null && device.length() > MAX_DEVICE_LENGTH) {
            device = device.substring(0, MAX_DEVICE_LENGTH);
        }
        return new ClientDetails(request.getRemoteAddr(), device);
    }
}
