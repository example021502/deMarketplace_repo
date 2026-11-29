package com.demarket.common.web;

/** Simple acknowledgement body. */
public record MessageResponse(String message) {
    public static MessageResponse of(String message) {
        return new MessageResponse(message);
    }
}
