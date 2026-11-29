package com.demarket.admin;

import com.demarket.common.audit.AuditService;
import com.demarket.common.config.AppProperties;
import com.demarket.common.exception.ApiException;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/** Runtime marketplace configuration editable by administrators (falls back to application.yml defaults). */
@Service
public class SettingsService {

    public interface SettingRepository extends JpaRepository<MarketplaceSetting, String> {}

    public static final String REQUIRE_MODERATION = "listing.require_moderation";
    public static final String EXPIRY_DAYS = "listing.expiry_days";
    public static final String FREE_LISTING_LIMIT = "listing.free_limit";
    public static final String COMMISSION_RATE = "commission.rate";
    private static final Set<String> KNOWN = Set.of(REQUIRE_MODERATION, EXPIRY_DAYS, FREE_LISTING_LIMIT, COMMISSION_RATE);

    private final SettingRepository repository;
    private final AuditService audit;
    private final AppProperties props;
    private final Map<String, String> cache = new ConcurrentHashMap<>();

    public SettingsService(SettingRepository repository, AuditService audit, AppProperties props) {
        this.repository = repository;
        this.audit = audit;
        this.props = props;
    }

    public boolean requireModeration() {
        return Boolean.parseBoolean(get(REQUIRE_MODERATION, String.valueOf(props.getListings().isRequireModeration())));
    }

    public int expiryDays() {
        return parseInt(get(EXPIRY_DAYS, String.valueOf(props.getListings().getExpiryDays())), props.getListings().getExpiryDays());
    }

    public int freeListingLimit() {
        return parseInt(get(FREE_LISTING_LIMIT, String.valueOf(props.getListings().getFreeListingLimit())), props.getListings().getFreeListingLimit());
    }

    /** Transaction commission as a fraction (0.05 = 5%). */
    public BigDecimal commissionRate() {
        try {
            return new BigDecimal(get(COMMISSION_RATE, "0"));
        } catch (NumberFormatException e) {
            return BigDecimal.ZERO;
        }
    }

    @Transactional(readOnly = true)
    public Map<String, String> all() {
        Map<String, String> out = new TreeMap<>();
        repository.findAll().forEach(s -> out.put(s.getKey(), s.getValue()));
        return out;
    }

    @Transactional
    public void set(UUID actor, String key, String value) {
        if (!KNOWN.contains(key)) throw ApiException.badRequest("UNKNOWN_SETTING", "Unknown setting: " + key);
        validate(key, value);
        MarketplaceSetting s = repository.findById(key).orElseGet(() -> {
            MarketplaceSetting n = new MarketplaceSetting();
            n.setKey(key);
            return n;
        });
        s.setValue(value);
        s.setUpdatedBy(actor);
        s.setUpdatedAt(Instant.now());
        repository.save(s);
        cache.put(key, value);
        audit.log(actor, "SETTING_CHANGED", "Setting", key, Map.of("value", value));
    }

    private String get(String key, String fallback) {
        String cached = cache.get(key);
        if (cached != null) return cached;
        String v = repository.findById(key).map(MarketplaceSetting::getValue).orElse(fallback);
        cache.put(key, v);
        return v;
    }

    private static void validate(String key, String value) {
        try {
            switch (key) {
                case REQUIRE_MODERATION -> {
                    if (!value.equals("true") && !value.equals("false")) throw new NumberFormatException();
                }
                case EXPIRY_DAYS, FREE_LISTING_LIMIT -> {
                    int n = Integer.parseInt(value);
                    if (n < 1 || n > 3650) throw new NumberFormatException();
                }
                case COMMISSION_RATE -> {
                    BigDecimal r = new BigDecimal(value);
                    if (r.signum() < 0 || r.compareTo(BigDecimal.ONE) > 0) throw new NumberFormatException();
                }
                default -> { }
            }
        } catch (NumberFormatException e) {
            throw ApiException.badRequest("INVALID_SETTING", "Invalid value for " + key);
        }
    }

    private static int parseInt(String v, int fallback) {
        try {
            return Integer.parseInt(v);
        } catch (NumberFormatException e) {
            return fallback;
        }
    }
}
