package com.demarket.common.config;

import lombok.Getter;
import lombok.Setter;
import org.springframework.boot.context.properties.ConfigurationProperties;

import java.time.Duration;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** Strongly typed view of the {@code demarket.*} configuration tree. */
@Getter
@Setter
@ConfigurationProperties(prefix = "demarket")
public class AppProperties {

    private String publicBaseUrl = "https://localhost:8443";
    /** Dial code assumed when a user signs in with a local-format number ("077...") without choosing a country. */
    private String defaultPhoneCountryCode = "+263";
    private Security security = new Security();
    private Cors cors = new Cors();
    private Jwt jwt = new Jwt();
    private Otp otp = new Otp();
    private Listings listings = new Listings();
    private Storage storage = new Storage();
    private RateLimit rateLimit = new RateLimit();
    private Push push = new Push();
    private Mail mail = new Mail();
    private Payments payments = new Payments();
    private Delivery delivery = new Delivery();

    @Getter @Setter
    public static class Security {
        /** Reject every request that did not arrive over HTTPS (directly or via a trusted proxy). */
        private boolean requireHttps = true;
    }

    @Getter @Setter
    public static class Cors {
        private List<String> allowedOrigins = new ArrayList<>();
    }

    @Getter @Setter
    public static class Jwt {
        private String secret;
        private String issuer = "demarket";
        private Duration accessTtl = Duration.ofMinutes(15);
        private Duration refreshTtl = Duration.ofDays(30);
    }

    @Getter @Setter
    public static class Otp {
        private int length = 6;
        private Duration ttl = Duration.ofMinutes(10);
        private int maxAttempts = 5;
        private Duration resendCooldown = Duration.ofSeconds(60);
        private boolean logCodes = false;
    }

    @Getter @Setter
    public static class Listings {
        private boolean requireModeration = false;
        private int expiryDays = 60;
        private int maxImages = 8;
        private int freeListingLimit = 10;
        private int reportFlagThreshold = 3;
    }

    @Getter @Setter
    public static class Storage {
        private String type = "local";
        private String localDir = "./uploads";
        private String privateDir = "./uploads-private";
        private String publicBaseUrl = "https://localhost:8443/media";
        private long maxImageBytes = 8 * 1024 * 1024;
        private int maxImageDimension = 1600;
        private long maxDocumentBytes = 10 * 1024 * 1024;
        private S3 s3 = new S3();
    }

    @Getter @Setter
    public static class S3 {
        private String bucket;
        private String region = "us-east-1";
        private String endpoint;
        private String accessKey;
        private String secretKey;
        private boolean pathStyle = true;
    }

    @Getter @Setter
    public static class RateLimit {
        private boolean enabled = true;
        private int authPerMinute = 10;
        private int defaultPerMinute = 240;
    }

    @Getter @Setter
    public static class Push {
        private Fcm fcm = new Fcm();
    }

    @Getter @Setter
    public static class Fcm {
        private boolean enabled = false;
        private String credentialsFile;
    }

    @Getter @Setter
    public static class Mail {
        private String from = "no-reply@demarket.africa";
    }

    @Getter @Setter
    public static class Payments {
        private String returnUrl = "https://demarket.africa/payment/return";
        private Paystack paystack = new Paystack();
        private Flutterwave flutterwave = new Flutterwave();
    }

    @Getter @Setter
    public static class Paystack {
        private String secretKey;
    }

    @Getter @Setter
    public static class Flutterwave {
        private String secretKey;
        private String webhookHash;
    }

    @Getter @Setter
    public static class Delivery {
        /** partnerCode -> shared secret used to verify courier webhooks. */
        private Map<String, String> webhookSecrets = new HashMap<>();
    }
}
