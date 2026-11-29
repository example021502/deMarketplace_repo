package com.demarket;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.MethodOrderer;
import org.junit.jupiter.api.Order;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestMethodOrder;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.http.*;
import org.springframework.jdbc.core.JdbcTemplate;

import org.springframework.core.io.ByteArrayResource;
import org.springframework.util.LinkedMultiValueMap;
import org.springframework.util.MultiValueMap;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Walks the main marketplace journey against a real PostgreSQL: sign-up, listing, search, chat, order, payment,
 * delivery, review and back-office. Also asserts the authorisation boundaries between users.
 */
@TestMethodOrder(MethodOrderer.OrderAnnotation.class)
class MarketplaceFlowTest extends AbstractIntegrationTest {

    @Autowired TestRestTemplate rest;
    @Autowired JdbcTemplate jdbc;
    @Autowired ObjectMapper json;

    static String sellerToken, buyerToken, strangerToken, adminToken;
    static UUID sellerId, buyerId, strangerId, adminId;
    static UUID listingId, orderId, deliveryId, conversationId, paymentId;

    // ------------------------------------------------------------------ helpers

    JsonNode call(HttpMethod method, String path, String token, Object body, HttpStatus expected) {
        HttpHeaders h = new HttpHeaders();
        h.setContentType(MediaType.APPLICATION_JSON);
        if (token != null) h.setBearerAuth(token);
        ResponseEntity<String> res = rest.exchange(path, method, new HttpEntity<>(body, h), String.class);
        assertThat(res.getStatusCode()).as("%s %s -> %s", method, path, res.getBody()).isEqualTo(expected);
        try {
            return res.getBody() == null || res.getBody().isBlank() ? json.createObjectNode() : json.readTree(res.getBody());
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }

    JsonNode get(String path, String token) { return call(HttpMethod.GET, path, token, null, HttpStatus.OK); }

    JsonNode post(String path, String token, Object body) { return call(HttpMethod.POST, path, token, body, HttpStatus.OK); }

    UUID register(String email, String phone, String type) {
        Long countryId = jdbc.queryForObject("select id from countries where country_code = 'ZW'", Long.class);
        Long cityId = jdbc.queryForObject("select id from cities where city_name = 'Harare'", Long.class);
        JsonNode res = call(HttpMethod.POST, "/api/v1/auth/register", null, Map.of("email", email, "phoneNumber", phone,
                "password", "Passw0rdOK1", "firstName", "Test", "lastName", "User", "accountType", type,
                "countryId", countryId, "cityId", cityId), HttpStatus.CREATED);
        UUID id = UUID.fromString(res.get("userId").asText());
        // the OTP is only delivered by SMS/e-mail; shortcut verification for the test
        jdbc.update("update users set account_status = 'ACTIVE', email_verified = true, phone_verified = true where id = ?", id);
        return id;
    }

    String login(String email) {
        return post("/api/v1/auth/login", null, Map.of("identifier", email, "password", "Passw0rdOK1")).get("accessToken").asText();
    }

    /** Uploads a real (generated) PNG through the media endpoint and returns its public URL. */
    String uploadImage(String token) {
        try {
            BufferedImage img = new BufferedImage(64, 64, BufferedImage.TYPE_INT_RGB);
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            ImageIO.write(img, "png", out);
            HttpHeaders fileHeaders = new HttpHeaders();
            fileHeaders.setContentType(MediaType.IMAGE_PNG);
            ByteArrayResource resource = new ByteArrayResource(out.toByteArray()) {
                @Override public String getFilename() { return "phone.png"; }
            };
            MultiValueMap<String, Object> body = new LinkedMultiValueMap<>();
            body.add("file", new HttpEntity<>(resource, fileHeaders));
            HttpHeaders h = new HttpHeaders();
            h.setContentType(MediaType.MULTIPART_FORM_DATA);
            h.setBearerAuth(token);
            ResponseEntity<String> res = rest.exchange("/api/v1/media/images?folder=LISTINGS", HttpMethod.POST, new HttpEntity<>(body, h), String.class);
            assertThat(res.getStatusCode()).as(res.getBody()).isEqualTo(HttpStatus.OK);
            return json.readTree(res.getBody()).get("url").asText();
        } catch (java.io.IOException e) {
            throw new IllegalStateException(e);
        }
    }

    // ------------------------------------------------------------------ journey

    @Test @Order(1)
    void usersCanRegisterAndLogIn() {
        sellerId = register("seller@example.com", "+263771000001", "INDIVIDUAL");
        buyerId = register("buyer@example.com", "+263771000002", "INDIVIDUAL");
        strangerId = register("stranger@example.com", "+263771000003", "INDIVIDUAL");
        adminId = register("admin@example.com", "+263771000004", "INDIVIDUAL");
        jdbc.update("insert into user_roles (user_id, role_id) select ?, id from roles where name = 'ADMIN'", adminId);
        sellerToken = login("seller@example.com");
        buyerToken = login("buyer@example.com");
        strangerToken = login("stranger@example.com");
        adminToken = login("admin@example.com");   // after the role grant, so the token carries ROLE_ADMIN

        JsonNode me = get("/api/v1/users/me", sellerToken);
        assertThat(me.get("id").asText()).isEqualTo(sellerId.toString());
        assertThat(me.has("passwordHash")).isFalse();
    }

    @Test @Order(2)
    void wrongPasswordIsRejectedWithoutRevealingWhichPartWasWrong() {
        JsonNode err = call(HttpMethod.POST, "/api/v1/auth/login", null,
                Map.of("identifier", "seller@example.com", "password", "WrongPass123"), HttpStatus.UNAUTHORIZED);
        JsonNode unknown = call(HttpMethod.POST, "/api/v1/auth/login", null,
                Map.of("identifier", "nobody@example.com", "password", "WrongPass123"), HttpStatus.UNAUTHORIZED);
        assertThat(err.get("message").asText()).isEqualTo(unknown.get("message").asText());
    }

    @Test @Order(3)
    void sellerPublishesAListingThatGuestsCanFindAndOpen() {
        Long categoryId = jdbc.queryForObject("select id from categories where parent_category_id is not null and is_active order by id limit 1", Long.class);
        Long countryId = jdbc.queryForObject("select id from countries where country_code = 'ZW'", Long.class);
        Long cityId = jdbc.queryForObject("select id from cities where city_name = 'Harare'", Long.class);
        JsonNode created = call(HttpMethod.POST, "/api/v1/listings", sellerToken, Map.ofEntries(
                Map.entry("title", "Samsung Galaxy S21 128GB"), Map.entry("description", "Excellent condition, comes with charger and box."),
                Map.entry("categoryId", categoryId), Map.entry("price", 250.00), Map.entry("condition", "EXCELLENT"),
                Map.entry("negotiable", true), Map.entry("countryId", countryId), Map.entry("cityId", cityId),
                Map.entry("latitude", -17.8292), Map.entry("longitude", 31.0522), Map.entry("saveAsDraft", false),
                Map.entry("imageUrls", java.util.List.of(uploadImage(sellerToken)))), HttpStatus.CREATED);
        listingId = UUID.fromString(created.get("id").asText());
        assertThat(created.get("status").asText()).isEqualTo("ACTIVE");

        JsonNode search = get("/api/v1/search?q=samsung", null);
        assertThat(search.get("items").toString()).contains(listingId.toString());
        assertThat(get("/api/v1/search/nearby?lat=-17.83&lng=31.05&radiusKm=10", null).get("items").toString()).contains(listingId.toString());
        assertThat(get("/api/v1/search/suggestions?q=sams", null).toString()).isNotBlank();

        JsonNode detail = get("/api/v1/listings/" + listingId, null);
        assertThat(detail.get("title").asText()).contains("Samsung");
        // a guest must never see the exact pick-up coordinates
        assertThat(detail.get("latitude").asDouble()).isNotEqualTo(-17.8292);
    }

    @Test @Order(4)
    void onlyTheOwnerCanEditAListing() {
        call(HttpMethod.PUT, "/api/v1/listings/" + listingId, buyerToken, Map.of("title", "Hacked title here"), HttpStatus.BAD_REQUEST);
        call(HttpMethod.DELETE, "/api/v1/listings/" + listingId, buyerToken, null, HttpStatus.FORBIDDEN);
    }

    @Test @Order(5)
    void buyerAndSellerCanChat() {
        JsonNode conv = call(HttpMethod.POST, "/api/v1/conversations", buyerToken,
                Map.of("listingId", listingId, "message", "Is this still available?"), HttpStatus.CREATED);
        conversationId = UUID.fromString(conv.get("id").asText());
        call(HttpMethod.POST, "/api/v1/conversations/" + conversationId + "/messages", sellerToken,
                Map.of("type", "TEXT", "content", "Yes it is."), HttpStatus.CREATED);
        assertThat(get("/api/v1/conversations/" + conversationId + "/messages", buyerToken).toString()).contains("Yes it is.");
        assertThat(get("/api/v1/conversations", sellerToken).toString()).contains(conversationId.toString());
        // a third party can neither read nor write
        call(HttpMethod.GET, "/api/v1/conversations/" + conversationId + "/messages", strangerToken, null, HttpStatus.NOT_FOUND);
    }

    @Test @Order(6)
    void orderPaymentAndDeliveryCompleteTheSale() {
        JsonNode order = call(HttpMethod.POST, "/api/v1/orders", buyerToken,
                Map.of("listingId", listingId, "deliveryMethod", "SELLER_DELIVERY"), HttpStatus.CREATED);
        orderId = UUID.fromString(order.get("id").asText());
        call(HttpMethod.GET, "/api/v1/orders/" + orderId, strangerToken, null, HttpStatus.NOT_FOUND);   // existence is not leaked
        call(HttpMethod.PATCH, "/api/v1/orders/" + orderId + "/status", sellerToken, Map.of("status", "CONFIRMED"), HttpStatus.OK);

        // payment: the platform only records it - money moves directly between the parties
        JsonNode payment = call(HttpMethod.POST, "/api/v1/payments/initialize", buyerToken,
                Map.of("purpose", "ORDER", "subjectId", orderId, "providerCode", "manual"), HttpStatus.CREATED);
        paymentId = UUID.fromString(payment.get("id").asText());
        post("/api/v1/payments/" + paymentId + "/manual/paid", buyerToken, null);
        JsonNode confirmed = post("/api/v1/payments/" + paymentId + "/manual/confirm", sellerToken, null);
        assertThat(confirmed.get("status").asText()).isEqualTo("SUCCESSFUL");
        // only the receiving seller can confirm money arrived - the payer gets "not found", never a hint
        call(HttpMethod.POST, "/api/v1/payments/" + paymentId + "/manual/confirm", buyerToken, null, HttpStatus.NOT_FOUND);

        // delivery arranged by the seller
        JsonNode quotes = get("/api/v1/delivery/quotes?orderId=" + orderId, buyerToken);
        assertThat(quotes.size()).isGreaterThan(0);
        long partnerId = quotes.get(0).get("partnerId").asLong();
        JsonNode delivery = call(HttpMethod.POST, "/api/v1/delivery/bookings", buyerToken,
                Map.of("orderId", orderId, "partnerId", partnerId, "destinationAddress", "12 Samora Machel Ave, Harare"), HttpStatus.CREATED);
        deliveryId = UUID.fromString(delivery.get("id").asText());
        for (String status : new String[]{"CONFIRMED", "AWAITING_COLLECTION", "COLLECTED", "IN_TRANSIT", "OUT_FOR_DELIVERY"}) {
            post("/api/v1/delivery/" + deliveryId + "/status", sellerToken, Map.of("status", status));
        }
        // sellers cannot mark their own delivery as received, and invalid jumps are refused
        call(HttpMethod.POST, "/api/v1/delivery/" + deliveryId + "/status", sellerToken, Map.of("status", "DELIVERED"), HttpStatus.FORBIDDEN);
        call(HttpMethod.POST, "/api/v1/delivery/" + deliveryId + "/confirm", sellerToken, null, HttpStatus.NOT_FOUND);
        post("/api/v1/delivery/" + deliveryId + "/confirm", buyerToken, null);

        assertThat(get("/api/v1/orders/" + orderId, buyerToken).get("status").asText()).isEqualTo("COMPLETED");
        assertThat(get("/api/v1/delivery/" + deliveryId + "/tracking", sellerToken).size()).isGreaterThanOrEqualTo(7);
    }

    @Test @Order(7)
    void buyerCanReviewTheSellerOnce() {
        call(HttpMethod.POST, "/api/v1/reviews", buyerToken, Map.of("revieweeId", sellerId, "listingId", listingId,
                "overallRating", 5, "comment", "Great seller, fast delivery."), HttpStatus.CREATED);
        call(HttpMethod.POST, "/api/v1/reviews", buyerToken, Map.of("revieweeId", sellerId, "listingId", listingId,
                "overallRating", 1, "comment", "Second review"), HttpStatus.CONFLICT);
        call(HttpMethod.POST, "/api/v1/reviews", strangerToken, Map.of("revieweeId", sellerId, "listingId", listingId,
                "overallRating", 1, "comment", "I never bought anything"), HttpStatus.FORBIDDEN);
        JsonNode profile = get("/api/v1/users/" + sellerId, null);
        assertThat(profile.get("ratingCount").asInt()).isEqualTo(1);
    }

    @Test @Order(8)
    void backOfficeIsRestrictedToStaff() {
        call(HttpMethod.GET, "/api/v1/admin/dashboard", buyerToken, null, HttpStatus.FORBIDDEN);
        call(HttpMethod.GET, "/api/v1/admin/audit-logs", buyerToken, null, HttpStatus.FORBIDDEN);

        JsonNode dash = get("/api/v1/admin/dashboard", adminToken);
        assertThat(dash.get("totalUsers").asLong()).isGreaterThanOrEqualTo(4);
        assertThat(get("/api/v1/admin/revenue", adminToken).isArray()).isTrue();
        assertThat(get("/api/v1/admin/users?q=seller", adminToken).get("items").toString()).contains("seller@example.com");
        assertThat(get("/api/v1/admin/audit-logs", adminToken).get("items").size()).isGreaterThan(0);
        assertThat(get("/api/v1/admin/categories", adminToken).isArray()).isTrue();
        assertThat(get("/api/v1/admin/subscription-plans", adminToken).isArray()).isTrue();
        assertThat(get("/api/v1/admin/promotion-packages", adminToken).isArray()).isTrue();
        assertThat(get("/api/v1/admin/settings", adminToken).isObject()).isTrue();
    }

    @Test @Order(9)
    void suspendedUsersLoseAccess() {
        call(HttpMethod.POST, "/api/v1/admin/users/" + strangerId + "/suspend", adminToken, Map.of("reason", "Fraud reports"), HttpStatus.OK);
        call(HttpMethod.POST, "/api/v1/auth/login", null, Map.of("identifier", "stranger@example.com", "password", "Passw0rdOK1"), HttpStatus.FORBIDDEN);
        call(HttpMethod.POST, "/api/v1/admin/users/" + adminId + "/suspend", adminToken, Map.of("reason", "Mistake attempt"), HttpStatus.BAD_REQUEST);
        post("/api/v1/admin/users/" + strangerId + "/restore", adminToken, Map.of("reason", "Cleared"));
    }

    @Test @Order(10)
    void sellerAnalyticsAreLimitedWithoutAPlan() {
        JsonNode stats = get("/api/v1/analytics/seller", sellerToken);
        assertThat(stats.get("level").asText()).isEqualTo("NONE");
        assertThat(stats.has("totalViews")).isFalse();
    }

    @Test @Order(11)
    void adsAreServedToGuestsAndRequireHttpsTargets() {
        call(HttpMethod.POST, "/api/v1/admin/ads", adminToken, Map.of("campaignName", "Launch", "imageUrl", "http://insecure.example/x.png",
                "targetUrl", "https://example.com", "placement", "HOME_BANNER", "startDate", "2026-01-01T00:00:00Z",
                "endDate", "2030-01-01T00:00:00Z", "status", "ACTIVE", "amountPaid", 0), HttpStatus.BAD_REQUEST);
        call(HttpMethod.POST, "/api/v1/admin/ads", adminToken, Map.of("campaignName", "Launch", "imageUrl", "https://cdn.example.com/x.png",
                "targetUrl", "https://example.com", "placement", "HOME_BANNER", "startDate", "2026-01-01T00:00:00Z",
                "endDate", "2030-01-01T00:00:00Z", "status", "ACTIVE", "amountPaid", 0), HttpStatus.CREATED);
        assertThat(get("/api/v1/ads?placement=HOME_BANNER", null).size()).isEqualTo(1);
    }
}
