-- =====================================================================
-- Reference / seed data. Zimbabwe is the only active country at launch;
-- other countries are pre-configured but inactive (activate via admin).
-- Coordinates are approximate area centroids used for nearby search.
-- =====================================================================

INSERT INTO roles (name, description) VALUES
    ('USER', 'Registered buyer / seller'),
    ('MODERATOR', 'Reviews reports and moderates content'),
    ('ADMIN', 'Full administrative access');

INSERT INTO currencies (currency_code, currency_name, currency_symbol, decimal_places) VALUES
    ('USD', 'United States Dollar', '$', 2),
    ('ZWG', 'Zimbabwe Gold (ZiG)', 'ZiG', 2),
    ('ZAR', 'South African Rand', 'R', 2),
    ('KES', 'Kenyan Shilling', 'KSh', 2),
    ('ZMW', 'Zambian Kwacha', 'ZK', 2),
    ('NGN', 'Nigerian Naira', '₦', 2),
    ('GHS', 'Ghanaian Cedi', 'GH₵', 2),
    ('BWP', 'Botswana Pula', 'P', 2),
    ('MZN', 'Mozambican Metical', 'MT', 2),
    ('TZS', 'Tanzanian Shilling', 'TSh', 2),
    ('UGX', 'Ugandan Shilling', 'USh', 0),
    ('MWK', 'Malawian Kwacha', 'MK', 2),
    ('NAD', 'Namibian Dollar', 'N$', 2);

INSERT INTO countries (country_code, country_name, default_currency_id, phone_country_code, default_language, is_active) VALUES
    ('ZW', 'Zimbabwe',     (SELECT id FROM currencies WHERE currency_code = 'USD'), '+263', 'en', TRUE),
    ('ZA', 'South Africa', (SELECT id FROM currencies WHERE currency_code = 'ZAR'), '+27',  'en', FALSE),
    ('KE', 'Kenya',        (SELECT id FROM currencies WHERE currency_code = 'KES'), '+254', 'en', FALSE),
    ('ZM', 'Zambia',       (SELECT id FROM currencies WHERE currency_code = 'ZMW'), '+260', 'en', FALSE),
    ('NG', 'Nigeria',      (SELECT id FROM currencies WHERE currency_code = 'NGN'), '+234', 'en', FALSE),
    ('GH', 'Ghana',        (SELECT id FROM currencies WHERE currency_code = 'GHS'), '+233', 'en', FALSE),
    ('BW', 'Botswana',     (SELECT id FROM currencies WHERE currency_code = 'BWP'), '+267', 'en', FALSE),
    ('MZ', 'Mozambique',   (SELECT id FROM currencies WHERE currency_code = 'MZN'), '+258', 'pt', FALSE),
    ('TZ', 'Tanzania',     (SELECT id FROM currencies WHERE currency_code = 'TZS'), '+255', 'sw', FALSE),
    ('UG', 'Uganda',       (SELECT id FROM currencies WHERE currency_code = 'UGX'), '+256', 'en', FALSE),
    ('MW', 'Malawi',       (SELECT id FROM currencies WHERE currency_code = 'MWK'), '+265', 'en', FALSE),
    ('NA', 'Namibia',      (SELECT id FROM currencies WHERE currency_code = 'NAD'), '+264', 'en', FALSE);

-- Zimbabwe: provinces
INSERT INTO regions (country_id, region_name)
SELECT (SELECT id FROM countries WHERE country_code = 'ZW'), r FROM (VALUES
    ('Harare'), ('Bulawayo'), ('Manicaland'), ('Mashonaland Central'), ('Mashonaland East'),
    ('Mashonaland West'), ('Masvingo'), ('Matabeleland North'), ('Matabeleland South'), ('Midlands')
) AS t (r);

-- Zimbabwe: cities / towns
INSERT INTO cities (region_id, city_name, latitude, longitude)
SELECT (SELECT g.id FROM regions g JOIN countries c ON c.id = g.country_id WHERE c.country_code = 'ZW' AND g.region_name = v.region), v.city, v.lat, v.lng
FROM (VALUES
    ('Harare',              'Harare',          -17.8292, 31.0522),
    ('Harare',              'Chitungwiza',     -18.0127, 31.0756),
    ('Harare',              'Epworth',         -17.8903, 31.1475),
    ('Bulawayo',            'Bulawayo',        -20.1325, 28.6265),
    ('Manicaland',          'Mutare',          -18.9707, 32.6709),
    ('Manicaland',          'Rusape',          -18.5289, 32.1294),
    ('Manicaland',          'Chipinge',        -20.1883, 32.6236),
    ('Mashonaland Central', 'Bindura',         -17.3019, 31.3306),
    ('Mashonaland East',    'Marondera',       -18.1853, 31.5519),
    ('Mashonaland West',    'Chinhoyi',        -17.3667, 30.2000),
    ('Mashonaland West',    'Kadoma',          -18.3328, 29.9150),
    ('Mashonaland West',    'Chegutu',         -18.1333, 30.1500),
    ('Mashonaland West',    'Karoi',           -16.8167, 29.6833),
    ('Masvingo',            'Masvingo',        -20.0744, 30.8328),
    ('Masvingo',            'Chiredzi',        -21.0500, 31.6670),
    ('Matabeleland North',  'Victoria Falls',  -17.9243, 25.8572),
    ('Matabeleland North',  'Hwange',          -18.3693, 26.5000),
    ('Matabeleland South',  'Beitbridge',      -22.2167, 30.0000),
    ('Matabeleland South',  'Gwanda',          -20.9333, 29.0000),
    ('Midlands',            'Gweru',           -19.4500, 29.8167),
    ('Midlands',            'Kwekwe',          -18.9281, 29.8149),
    ('Midlands',            'Zvishavane',      -20.3333, 30.0333),
    ('Midlands',            'Gokwe',           -18.2167, 28.9333)
) AS v (region, city, lat, lng);

-- Areas / suburbs (approximate)
INSERT INTO locations (city_id, area_name, latitude, longitude)
SELECT (SELECT ci.id FROM cities ci JOIN regions r ON r.id = ci.region_id JOIN countries c ON c.id = r.country_id
        WHERE c.country_code = 'ZW' AND ci.city_name = v.city), v.area, v.lat, v.lng
FROM (VALUES
    ('Harare', 'CBD',            -17.8292, 31.0522),
    ('Harare', 'Avondale',       -17.8000, 31.0300),
    ('Harare', 'Borrowdale',     -17.7600, 31.0900),
    ('Harare', 'Mbare',          -17.8600, 31.0400),
    ('Harare', 'Highfield',      -17.9000, 30.9900),
    ('Harare', 'Mabelreign',     -17.8100, 30.9700),
    ('Harare', 'Eastlea',        -17.8300, 31.0700),
    ('Harare', 'Kuwadzana',      -17.8333, 30.9167),
    ('Harare', 'Budiriro',       -17.9167, 30.9167),
    ('Harare', 'Glen Norah',     -17.9167, 31.0000),
    ('Harare', 'Greendale',      -17.8100, 31.1100),
    ('Harare', 'Hatfield',       -17.8700, 31.0900),
    ('Harare', 'Waterfalls',     -17.9000, 31.0100),
    ('Harare', 'Mount Pleasant', -17.7800, 31.0500),
    ('Harare', 'Msasa',          -17.8400, 31.1300),
    ('Harare', 'Warren Park',    -17.8400, 30.9800),
    ('Bulawayo', 'CBD',          -20.1500, 28.5833),
    ('Bulawayo', 'Hillside',     -20.1900, 28.6200),
    ('Bulawayo', 'Suburbs',      -20.1600, 28.6000),
    ('Bulawayo', 'Famona',       -20.1800, 28.5900),
    ('Bulawayo', 'Nkulumane',    -20.2100, 28.5300),
    ('Bulawayo', 'Luveve',       -20.1200, 28.5400),
    ('Bulawayo', 'Pumula',       -20.1700, 28.4900),
    ('Mutare', 'CBD',            -18.9707, 32.6709),
    ('Mutare', 'Sakubva',        -18.9900, 32.6500),
    ('Mutare', 'Dangamvura',     -18.9700, 32.6300),
    ('Gweru', 'CBD',             -19.4500, 29.8167),
    ('Gweru', 'Mkoba',           -19.4800, 29.7900),
    ('Gweru', 'Senga',           -19.4700, 29.8400),
    ('Chitungwiza', 'Zengeza',   -18.0000, 31.0700),
    ('Chitungwiza', 'Seke',      -18.0300, 31.0900)
) AS v (city, area, lat, lng);

-- Categories (spec 4.3)
INSERT INTO categories (category_name, description, icon, display_order) VALUES
    ('Electronics',                 'TVs, audio, cameras and gadgets',      'devices',        1),
    ('Phones and accessories',      'Mobile phones, tablets, chargers',     'smartphone',     2),
    ('Computers and laptops',       'Laptops, desktops, parts',             'laptop',         3),
    ('Vehicles',                    'Cars, trucks, buses and spares',       'directions_car', 4),
    ('Motorcycles and bicycles',    'Motorbikes, scooters and bicycles',    'two_wheeler',    5),
    ('Furniture',                   'Home and office furniture',            'chair',          6),
    ('Home appliances',             'Fridges, stoves, washing machines',    'kitchen',        7),
    ('Fashion and clothing',        'Clothes, shoes and accessories',       'checkroom',      8),
    ('Property',                    'Houses, stands and rentals',           'home_work',      9),
    ('Construction materials',      'Cement, bricks, roofing and more',     'construction',  10),
    ('Tools and equipment',         'Hand tools, power tools, machinery',   'build',         11),
    ('Sports and recreation',       'Sports gear, fitness and outdoors',    'sports_soccer', 12),
    ('Books and education',         'Books, stationery and learning',       'menu_book',     13),
    ('Baby and children''s products','Toys, clothes and baby gear',         'child_care',    14),
    ('Other products',              'Everything else',                      'category',      15);

INSERT INTO categories (parent_category_id, category_name, display_order)
SELECT (SELECT id FROM categories WHERE category_name = v.parent AND parent_category_id IS NULL), v.child, v.ord
FROM (VALUES
    ('Phones and accessories', 'Smartphones',        1),
    ('Phones and accessories', 'Tablets',            2),
    ('Phones and accessories', 'Phone accessories',  3),
    ('Computers and laptops',  'Laptops',            1),
    ('Computers and laptops',  'Desktops',           2),
    ('Computers and laptops',  'Computer accessories', 3),
    ('Vehicles',               'Cars',               1),
    ('Vehicles',               'Trucks and buses',   2),
    ('Vehicles',               'Spare parts',        3),
    ('Property',               'Houses for sale',    1),
    ('Property',               'Houses to rent',     2),
    ('Property',               'Stands and land',    3),
    ('Fashion and clothing',   'Men',                1),
    ('Fashion and clothing',   'Women',              2),
    ('Fashion and clothing',   'Shoes',              3),
    ('Electronics',            'TVs and audio',      1),
    ('Electronics',            'Cameras',            2),
    ('Electronics',            'Gaming',             3)
) AS v (parent, child, ord);

-- Payment providers (gateways stay inactive until credentials are configured and the country is approved)
INSERT INTO payment_providers (provider_code, provider_name, country_id, is_active, configuration_reference) VALUES
    ('manual',      'Direct buyer-seller payment (cash, mobile money, bank transfer)', NULL, TRUE,  NULL),
    ('paystack',    'Paystack',    NULL, FALSE, 'PAYSTACK_SECRET_KEY'),
    ('flutterwave', 'Flutterwave', NULL, FALSE, 'FLUTTERWAVE_SECRET_KEY');

-- Delivery partners
INSERT INTO delivery_partners (partner_code, partner_name, country_id, integration_type, base_fee, per_km_fee, currency_id, is_active) VALUES
    ('seller', 'Seller-arranged delivery', NULL, 'MANUAL', 0, 0,
        (SELECT id FROM currencies WHERE currency_code = 'USD'), TRUE),
    ('courier-demo', 'Demo courier (manual dispatch)', (SELECT id FROM countries WHERE country_code = 'ZW'), 'MANUAL', 3.00, 0.50,
        (SELECT id FROM currencies WHERE currency_code = 'USD'), FALSE);

-- Subscription plans (Zimbabwe pricing, configurable per country in the admin dashboard)
INSERT INTO subscription_plans (plan_name, tier, description, price, currency_id, country_id, duration_days, listing_limit, analytics_level)
SELECT v.name, v.tier, v.descr, v.price,
       (SELECT id FROM currencies WHERE currency_code = 'USD'),
       (SELECT id FROM countries WHERE country_code = 'ZW'),
       v.days, v.lim, v.analytics
FROM (VALUES
    ('Free',               'FREE',     'Limited active listings, standard visibility, basic seller profile', 0.00,   36500, 10,  'NONE'),
    ('Standard (monthly)', 'STANDARD', 'More listings, business profile, basic analytics, promo discounts',  5.00,   30,    50,  'BASIC'),
    ('Standard (annual)',  'STANDARD', 'Standard plan billed yearly - two months free',                      50.00,  365,   50,  'BASIC'),
    ('Premium (monthly)',  'PREMIUM',  'Highest limits, enhanced visibility, advanced analytics, support',   15.00,  30,    500, 'ADVANCED'),
    ('Premium (annual)',   'PREMIUM',  'Premium plan billed yearly - two months free',                       150.00, 365,   500, 'ADVANCED')
) AS v (name, tier, descr, price, days, lim, analytics);

-- Featured-listing packages
INSERT INTO promotion_packages (package_name, promotion_type, description, price, currency_id, country_id, duration_days)
SELECT v.name, 'FEATURED', v.descr, v.price,
       (SELECT id FROM currencies WHERE currency_code = 'USD'),
       (SELECT id FROM countries WHERE country_code = 'ZW'), v.days
FROM (VALUES
    ('Featured - 7 days',  'Shown first in search results for a week', 2.00, 7),
    ('Featured - 14 days', 'Shown first in search results for two weeks', 3.50, 14),
    ('Featured - 30 days', 'Shown first in search results for a month', 6.00, 30)
) AS v (name, descr, price, days);

-- Marketplace settings (editable by administrators)
INSERT INTO marketplace_settings (setting_key, setting_value) VALUES
    ('listing.require_moderation', 'false'),
    ('listing.expiry_days',        '60'),
    ('listing.free_limit',         '10'),
    ('commission.rate',            '0');
