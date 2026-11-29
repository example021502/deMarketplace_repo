package com.demarket.auth;

import com.demarket.common.exception.ApiException;

import java.util.regex.Pattern;

/** Normalises phone numbers to E.164 ("+263771234567"). */
public final class PhoneNumbers {

    private static final Pattern E164 = Pattern.compile("^\\+[1-9][0-9]{7,14}$");

    private PhoneNumbers() {}

    public static String normalize(String raw, String defaultDialCode) {
        if (raw == null) return null;
        String s = raw.replaceAll("[\\s\\-().]", "");
        if (s.isEmpty()) return null;
        if (s.startsWith("00")) {
            s = "+" + s.substring(2);
        } else if (s.startsWith("0")) {
            s = defaultDialCode + s.substring(1);
        } else if (!s.startsWith("+")) {
            String digits = defaultDialCode.substring(1);
            s = s.startsWith(digits) ? "+" + s : defaultDialCode + s;
        }
        if (!E164.matcher(s).matches()) {
            throw ApiException.badRequest("INVALID_PHONE", "Enter a valid phone number, e.g. 0771234567.");
        }
        return s;
    }

    public static boolean looksLikeEmail(String identifier) {
        return identifier != null && identifier.contains("@");
    }
}
