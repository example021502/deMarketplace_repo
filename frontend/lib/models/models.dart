// Plain data classes mirroring the backend DTOs. The backend omits null fields, so every optional value is read
// defensively. (Hand-written instead of generated to keep the build free of code generation.)

DateTime? _date(dynamic v) => v == null ? null : DateTime.tryParse('$v')?.toLocal();
double _num(dynamic v, [double d = 0]) => v is num ? v.toDouble() : (v == null ? d : double.tryParse('$v') ?? d);
double? _numN(dynamic v) => v == null ? null : _num(v);
int _int(dynamic v, [int d = 0]) => v is num ? v.toInt() : (v == null ? d : int.tryParse('$v') ?? d);
List<T> _list<T>(dynamic v, T Function(Map<String, dynamic>) f) =>
    v is List ? v.whereType<Map>().map((e) => f(e.cast<String, dynamic>())).toList() : <T>[];

class PageData<T> {
  PageData({required this.items, required this.page, required this.totalItems, required this.hasNext});
  final List<T> items;
  final int page;
  final int totalItems;
  final bool hasNext;

  factory PageData.fromJson(Map<String, dynamic> j, T Function(Map<String, dynamic>) f) => PageData(
        items: _list(j['items'], f),
        page: _int(j['page']),
        totalItems: _int(j['totalItems']),
        hasNext: j['hasNext'] == true,
      );
}

class Currency {
  Currency({required this.id, required this.code, required this.symbol, this.decimals = 2});
  final int id;
  final String code;
  final String symbol;
  final int decimals;

  factory Currency.fromJson(Map<String, dynamic> j) =>
      Currency(id: _int(j['id']), code: j['code'] ?? '', symbol: j['symbol'] ?? '', decimals: _int(j['decimalPlaces'], 2));
}

class NamedRef {
  NamedRef(this.id, this.name);
  final int id;
  final String name;
  static NamedRef? fromJson(dynamic j) => j is Map ? NamedRef(_int(j['id']), '${j['name']}') : null;
}

class SellerSummary {
  SellerSummary({
    required this.id,
    required this.displayName,
    this.profileImageUrl,
    this.ratingAverage = 0,
    this.ratingCount = 0,
    this.verified = false,
    this.accountType = 'INDIVIDUAL',
    this.memberSince,
    this.businessName,
  });
  final String id;
  final String displayName;
  final String? profileImageUrl;
  final double ratingAverage;
  final int ratingCount;
  final bool verified;
  final String accountType;
  final DateTime? memberSince;
  final String? businessName;

  String get name => businessName ?? displayName;

  factory SellerSummary.fromJson(Map<String, dynamic> j) => SellerSummary(
        id: j['id'],
        displayName: j['displayName'] ?? 'Seller',
        profileImageUrl: j['profileImageUrl'],
        ratingAverage: _num(j['ratingAverage']),
        ratingCount: _int(j['ratingCount']),
        verified: j['verified'] == true,
        accountType: j['accountType'] ?? 'INDIVIDUAL',
        memberSince: _date(j['memberSince']),
        businessName: j['businessName'],
      );
}

class ListingSummary {
  ListingSummary({
    required this.id,
    required this.title,
    required this.price,
    this.currency,
    this.condition,
    this.negotiable = false,
    this.thumbnailUrl,
    this.categoryName,
    this.cityName,
    this.areaName,
    this.status = 'ACTIVE',
    this.featured = false,
    this.favorite = false,
    this.distanceKm,
    this.viewCount = 0,
    this.favoriteCount = 0,
    this.sellerId,
    this.sellerName,
    this.sellerVerified = false,
    this.createdAt,
    this.expiresAt,
  });
  final String id;
  final String title;
  final double price;
  final Currency? currency;
  final String? condition;
  final bool negotiable;
  final String? thumbnailUrl;
  final String? categoryName;
  final String? cityName;
  final String? areaName;
  final String status;
  final bool featured;
  final bool favorite;
  final double? distanceKm;
  final int viewCount;
  final int favoriteCount;
  final String? sellerId;
  final String? sellerName;
  final bool sellerVerified;
  final DateTime? createdAt;
  final DateTime? expiresAt;

  String get location => [areaName, cityName].whereType<String>().join(', ');

  ListingSummary copyWith({bool? favorite}) => ListingSummary(
        id: id, title: title, price: price, currency: currency, condition: condition, negotiable: negotiable,
        thumbnailUrl: thumbnailUrl, categoryName: categoryName, cityName: cityName, areaName: areaName, status: status,
        featured: featured, favorite: favorite ?? this.favorite, distanceKm: distanceKm, viewCount: viewCount,
        favoriteCount: favoriteCount, sellerId: sellerId, sellerName: sellerName, sellerVerified: sellerVerified,
        createdAt: createdAt, expiresAt: expiresAt,
      );

  factory ListingSummary.fromJson(Map<String, dynamic> j) => ListingSummary(
        id: j['id'],
        title: j['title'] ?? '',
        price: _num(j['price']),
        currency: j['currency'] is Map ? Currency.fromJson((j['currency'] as Map).cast()) : null,
        condition: j['condition'],
        negotiable: j['negotiable'] == true,
        thumbnailUrl: j['thumbnailUrl'],
        categoryName: j['categoryName'],
        cityName: j['cityName'],
        areaName: j['areaName'],
        status: j['status'] ?? 'ACTIVE',
        featured: j['featured'] == true,
        favorite: j['favorite'] == true,
        distanceKm: _numN(j['distanceKm']),
        viewCount: _int(j['viewCount']),
        favoriteCount: _int(j['favoriteCount']),
        sellerId: j['sellerId'],
        sellerName: j['sellerName'],
        sellerVerified: j['sellerVerified'] == true,
        createdAt: _date(j['createdAt']),
        expiresAt: _date(j['expiresAt']),
      );
}

class ListingImage {
  ListingImage(this.id, this.url);
  final String id;
  final String url;
}

class ListingDetail {
  ListingDetail({
    required this.id,
    required this.title,
    required this.description,
    required this.price,
    this.currency,
    this.condition,
    this.negotiable = false,
    this.category,
    this.country,
    this.city,
    this.area,
    this.latitude,
    this.longitude,
    this.status = 'ACTIVE',
    this.moderationNote,
    this.viewCount = 0,
    this.favoriteCount = 0,
    this.favorite = false,
    this.featured = false,
    this.images = const [],
    this.seller,
    this.owner = false,
    this.createdAt,
    this.expiresAt,
  });
  final String id;
  final String title;
  final String description;
  final double price;
  final Currency? currency;
  final String? condition;
  final bool negotiable;
  final NamedRef? category;
  final NamedRef? country;
  final NamedRef? city;
  final NamedRef? area;
  final double? latitude;
  final double? longitude;
  final String status;
  final String? moderationNote;
  final int viewCount;
  final int favoriteCount;
  final bool favorite;
  final bool featured;
  final List<ListingImage> images;
  final SellerSummary? seller;
  final bool owner;
  final DateTime? createdAt;
  final DateTime? expiresAt;

  String get location => [area?.name, city?.name].whereType<String>().join(', ');

  factory ListingDetail.fromJson(Map<String, dynamic> j) => ListingDetail(
        id: j['id'],
        title: j['title'] ?? '',
        description: j['description'] ?? '',
        price: _num(j['price']),
        currency: j['currency'] is Map ? Currency.fromJson((j['currency'] as Map).cast()) : null,
        condition: j['condition'],
        negotiable: j['negotiable'] == true,
        category: NamedRef.fromJson(j['category']),
        country: NamedRef.fromJson(j['country']),
        city: NamedRef.fromJson(j['city']),
        area: NamedRef.fromJson(j['area']),
        latitude: _numN(j['latitude']),
        longitude: _numN(j['longitude']),
        status: j['status'] ?? 'ACTIVE',
        moderationNote: j['moderationNote'],
        viewCount: _int(j['viewCount']),
        favoriteCount: _int(j['favoriteCount']),
        favorite: j['favorite'] == true,
        featured: j['featured'] == true,
        images: _list(j['images'], (m) => ListingImage(m['id'], m['url'])),
        seller: j['seller'] is Map ? SellerSummary.fromJson((j['seller'] as Map).cast()) : null,
        owner: j['owner'] == true,
        createdAt: _date(j['createdAt']),
        expiresAt: _date(j['expiresAt']),
      );
}

class Business {
  Business({required this.id, required this.name, this.description, this.logoUrl, this.registrationNumber, this.address,
      this.contactPhone, this.contactEmail, this.verificationStatus = 'UNVERIFIED'});
  final String id;
  final String name;
  final String? description;
  final String? logoUrl;
  final String? registrationNumber;
  final String? address;
  final String? contactPhone;
  final String? contactEmail;
  final String verificationStatus;

  bool get verified => verificationStatus == 'VERIFIED';

  factory Business.fromJson(Map<String, dynamic> j) => Business(
        id: j['id'],
        name: j['businessName'] ?? '',
        description: j['description'],
        logoUrl: j['logoUrl'],
        registrationNumber: j['registrationNumber'],
        address: j['address'],
        contactPhone: j['contactPhone'],
        contactEmail: j['contactEmail'],
        verificationStatus: j['verificationStatus'] ?? 'UNVERIFIED',
      );
}

class AppUser {
  AppUser({
    required this.id,
    this.email,
    this.phoneNumber,
    this.emailVerified = false,
    this.phoneVerified = false,
    this.accountType = 'INDIVIDUAL',
    this.accountStatus = 'ACTIVE',
    this.roles = const {},
    this.firstName,
    this.lastName,
    this.displayName = '',
    this.profileImageUrl,
    this.bio,
    this.countryId,
    this.cityId,
    this.countryName,
    this.cityName,
    this.business,
  });
  final String id;
  final String? email;
  final String? phoneNumber;
  final bool emailVerified;
  final bool phoneVerified;
  final String accountType;
  final String accountStatus;
  final Set<String> roles;
  final String? firstName;
  final String? lastName;
  final String displayName;
  final String? profileImageUrl;
  final String? bio;
  final int? countryId;
  final int? cityId;
  final String? countryName;
  final String? cityName;
  final Business? business;

  bool get isBusiness => accountType == 'BUSINESS';
  bool get isStaff => roles.contains('ADMIN') || roles.contains('MODERATOR');

  factory AppUser.fromJson(Map<String, dynamic> j) {
    final p = (j['profile'] as Map?)?.cast<String, dynamic>() ?? {};
    return AppUser(
      id: j['id'],
      email: j['email'],
      phoneNumber: j['phoneNumber'],
      emailVerified: j['emailVerified'] == true,
      phoneVerified: j['phoneVerified'] == true,
      accountType: j['accountType'] ?? 'INDIVIDUAL',
      accountStatus: j['accountStatus'] ?? 'ACTIVE',
      roles: ((j['roles'] as List?) ?? const []).map((e) => '$e').toSet(),
      firstName: p['firstName'],
      lastName: p['lastName'],
      displayName: p['displayName'] ?? '',
      profileImageUrl: p['profileImageUrl'],
      bio: p['bio'],
      countryId: p['countryId'] == null ? null : _int(p['countryId']),
      cityId: p['cityId'] == null ? null : _int(p['cityId']),
      countryName: p['countryName'],
      cityName: p['cityName'],
      business: j['business'] is Map ? Business.fromJson((j['business'] as Map).cast()) : null,
    );
  }
}

class PublicUser {
  PublicUser({required this.id, required this.displayName, this.profileImageUrl, this.bio, this.countryName, this.cityName,
      this.memberSince, this.accountType = 'INDIVIDUAL', this.verified = false, this.ratingAverage = 0, this.ratingCount = 0,
      this.activeListings = 0, this.business});
  final String id;
  final String displayName;
  final String? profileImageUrl;
  final String? bio;
  final String? countryName;
  final String? cityName;
  final DateTime? memberSince;
  final String accountType;
  final bool verified;
  final double ratingAverage;
  final int ratingCount;
  final int activeListings;
  final Business? business;

  String get name => business?.name ?? displayName;

  factory PublicUser.fromJson(Map<String, dynamic> j) => PublicUser(
        id: j['id'],
        displayName: j['displayName'] ?? 'User',
        profileImageUrl: j['profileImageUrl'],
        bio: j['bio'],
        countryName: j['countryName'],
        cityName: j['cityName'],
        memberSince: _date(j['memberSince']),
        accountType: j['accountType'] ?? 'INDIVIDUAL',
        verified: j['verified'] == true,
        ratingAverage: _num(j['ratingAverage']),
        ratingCount: _int(j['ratingCount']),
        activeListings: _int(j['activeListings']),
        business: j['business'] is Map ? Business.fromJson((j['business'] as Map).cast()) : null,
      );
}

class Category {
  Category({required this.id, required this.name, this.icon, this.children = const []});
  final int id;
  final String name;
  final String? icon;
  final List<Category> children;

  factory Category.fromJson(Map<String, dynamic> j) =>
      Category(id: _int(j['id']), name: j['name'] ?? '', icon: j['icon'], children: _list(j['children'], Category.fromJson));
}

class Country {
  Country({required this.id, required this.code, required this.name, this.phoneCountryCode, this.currency});
  final int id;
  final String code;
  final String name;
  final String? phoneCountryCode;
  final Currency? currency;

  factory Country.fromJson(Map<String, dynamic> j) => Country(
        id: _int(j['id']),
        code: j['code'] ?? '',
        name: j['name'] ?? '',
        phoneCountryCode: j['phoneCountryCode'],
        currency: j['defaultCurrency'] is Map ? Currency.fromJson((j['defaultCurrency'] as Map).cast()) : null,
      );
}

class Place {
  Place({required this.id, required this.name, this.latitude, this.longitude});
  final int id;
  final String name;
  final double? latitude;
  final double? longitude;

  factory Place.fromJson(Map<String, dynamic> j) =>
      Place(id: _int(j['id']), name: j['name'] ?? '', latitude: _numN(j['latitude']), longitude: _numN(j['longitude']));
}

class Participant {
  Participant({required this.id, required this.displayName, this.profileImageUrl, this.verified = false, this.blockedByMe = false});
  final String id;
  final String displayName;
  final String? profileImageUrl;
  final bool verified;
  final bool blockedByMe;

  factory Participant.fromJson(Map<String, dynamic> j) => Participant(
        id: j['id'],
        displayName: j['displayName'] ?? 'User',
        profileImageUrl: j['profileImageUrl'],
        verified: j['verified'] == true,
        blockedByMe: j['blockedByMe'] == true,
      );
}

class Conversation {
  Conversation({required this.id, this.listing, required this.other, this.lastMessage, this.lastMessageSenderId,
      this.lastMessageAt, this.unreadCount = 0});
  final String id;
  final ListingSummary? listing;
  final Participant other;
  final String? lastMessage;
  final String? lastMessageSenderId;
  final DateTime? lastMessageAt;
  final int unreadCount;

  factory Conversation.fromJson(Map<String, dynamic> j) => Conversation(
        id: j['id'],
        listing: j['listing'] is Map ? ListingSummary.fromJson((j['listing'] as Map).cast()) : null,
        other: Participant.fromJson((j['otherUser'] as Map).cast()),
        lastMessage: j['lastMessage'],
        lastMessageSenderId: j['lastMessageSenderId'],
        lastMessageAt: _date(j['lastMessageAt']),
        unreadCount: _int(j['unreadCount']),
      );
}

class Message {
  Message({required this.id, required this.senderId, required this.type, this.content, this.attachmentUrl, this.offerAmount,
      this.createdAt, this.readAt});
  final String id;
  final String senderId;
  final String type;
  final String? content;
  final String? attachmentUrl;
  final double? offerAmount;
  final DateTime? createdAt;
  final DateTime? readAt;

  factory Message.fromJson(Map<String, dynamic> j) => Message(
        id: j['id'],
        senderId: j['senderId'],
        type: j['type'] ?? 'TEXT',
        content: j['content'],
        attachmentUrl: j['attachmentUrl'],
        offerAmount: _numN(j['offerAmount']),
        createdAt: _date(j['createdAt']),
        readAt: _date(j['readAt']),
      );
}

class Order {
  Order({required this.id, required this.listingId, this.listingTitle, this.listingImageUrl, required this.buyerId,
      this.buyerName, required this.sellerId, this.sellerName, required this.price, this.currency, required this.status,
      required this.deliveryMethod, this.notes, this.paid = false, this.createdAt});
  final String id;
  final String listingId;
  final String? listingTitle;
  final String? listingImageUrl;
  final String buyerId;
  final String? buyerName;
  final String sellerId;
  final String? sellerName;
  final double price;
  final Currency? currency;
  final String status;
  final String deliveryMethod;
  final String? notes;
  final bool paid;
  final DateTime? createdAt;

  factory Order.fromJson(Map<String, dynamic> j) => Order(
        id: j['id'],
        listingId: j['listingId'],
        listingTitle: j['listingTitle'],
        listingImageUrl: j['listingImageUrl'],
        buyerId: j['buyerId'],
        buyerName: j['buyerName'],
        sellerId: j['sellerId'],
        sellerName: j['sellerName'],
        price: _num(j['agreedPrice']),
        currency: j['currency'] is Map ? Currency.fromJson((j['currency'] as Map).cast()) : null,
        status: j['status'] ?? 'PENDING',
        deliveryMethod: j['deliveryMethod'] ?? 'COLLECTION',
        notes: j['notes'],
        paid: j['paid'] == true,
        createdAt: _date(j['createdAt']),
      );
}

class PaymentProvider {
  PaymentProvider(this.code, this.name, this.online);
  final String code;
  final String name;
  final bool online;
  factory PaymentProvider.fromJson(Map<String, dynamic> j) => PaymentProvider(j['code'], j['name'] ?? j['code'], j['online'] == true);
}

class Payment {
  Payment({required this.id, required this.reference, required this.purpose, this.orderId, required this.amount, this.currency,
      required this.status, this.providerCode, this.providerName, this.authorizationUrl, this.failureReason, this.createdAt, this.paidAt});
  final String id;
  final String reference;
  final String purpose;
  final String? orderId;
  final double amount;
  final Currency? currency;
  final String status;
  final String? providerCode;
  final String? providerName;
  final String? authorizationUrl;
  final String? failureReason;
  final DateTime? createdAt;
  final DateTime? paidAt;

  bool get isManual => providerCode == 'manual';

  factory Payment.fromJson(Map<String, dynamic> j) => Payment(
        id: j['id'],
        reference: j['reference'] ?? '',
        purpose: j['purpose'] ?? 'ORDER',
        orderId: j['orderId'],
        amount: _num(j['amount']),
        currency: j['currency'] is Map ? Currency.fromJson((j['currency'] as Map).cast()) : null,
        status: j['status'] ?? 'PENDING',
        providerCode: j['providerCode'],
        providerName: j['providerName'],
        authorizationUrl: j['authorizationUrl'],
        failureReason: j['failureReason'],
        createdAt: _date(j['createdAt']),
        paidAt: _date(j['paidAt']),
      );
}

class DeliveryQuote {
  DeliveryQuote({required this.partnerId, required this.partnerName, required this.fee, this.currency, this.estimatedDays = 1,
      this.distanceKm, this.negotiated = false});
  final int partnerId;
  final String partnerName;
  final double fee;
  final Currency? currency;
  final int estimatedDays;
  final double? distanceKm;
  final bool negotiated;

  factory DeliveryQuote.fromJson(Map<String, dynamic> j) => DeliveryQuote(
        partnerId: _int(j['partnerId']),
        partnerName: j['partnerName'] ?? '',
        fee: _num(j['fee']),
        currency: j['currency'] is Map ? Currency.fromJson((j['currency'] as Map).cast()) : null,
        estimatedDays: _int(j['estimatedDays'], 1),
        distanceKm: _numN(j['distanceKm']),
        negotiated: j['negotiated'] == true,
      );
}

class Delivery {
  Delivery({required this.id, required this.orderId, this.partnerName, this.collectionAddress, this.destinationAddress,
      required this.fee, this.currency, required this.status, this.trackingReference, this.sellerArranged = false, this.createdAt});
  final String id;
  final String orderId;
  final String? partnerName;
  final String? collectionAddress;
  final String? destinationAddress;
  final double fee;
  final Currency? currency;
  final String status;
  final String? trackingReference;
  final bool sellerArranged;
  final DateTime? createdAt;

  factory Delivery.fromJson(Map<String, dynamic> j) => Delivery(
        id: j['id'],
        orderId: j['orderId'],
        partnerName: j['partnerName'],
        collectionAddress: j['collectionAddress'],
        destinationAddress: j['destinationAddress'],
        fee: _num(j['deliveryFee']),
        currency: j['currency'] is Map ? Currency.fromJson((j['currency'] as Map).cast()) : null,
        status: j['status'] ?? 'REQUESTED',
        trackingReference: j['trackingReference'],
        sellerArranged: j['sellerArranged'] == true,
        createdAt: _date(j['createdAt']),
      );
}

class TrackingEvent {
  TrackingEvent(this.status, this.location, this.source, this.timestamp);
  final String status;
  final String? location;
  final String? source;
  final DateTime? timestamp;
  factory TrackingEvent.fromJson(Map<String, dynamic> j) =>
      TrackingEvent(j['status'] ?? '', j['locationDescription'], j['source'], _date(j['timestamp']));
}

class AppNotification {
  AppNotification({required this.id, required this.type, required this.title, required this.message, this.referenceType,
      this.referenceId, this.read = false, this.createdAt});
  final String id;
  final String type;
  final String title;
  final String message;
  final String? referenceType;
  final String? referenceId;
  final bool read;
  final DateTime? createdAt;

  factory AppNotification.fromJson(Map<String, dynamic> j) => AppNotification(
        id: j['id'],
        type: j['type'] ?? '',
        title: j['title'] ?? '',
        message: j['message'] ?? '',
        referenceType: j['referenceType'],
        referenceId: j['referenceId'],
        read: j['read'] == true,
        createdAt: _date(j['createdAt']),
      );
}

class Review {
  Review({required this.id, required this.reviewerName, this.reviewerImageUrl, required this.rating, this.comment, this.createdAt});
  final String id;
  final String reviewerName;
  final String? reviewerImageUrl;
  final int rating;
  final String? comment;
  final DateTime? createdAt;

  factory Review.fromJson(Map<String, dynamic> j) => Review(
        id: j['id'],
        reviewerName: j['reviewerName'] ?? 'User',
        reviewerImageUrl: j['reviewerImageUrl'],
        rating: _int(j['overallRating']),
        comment: j['comment'],
        createdAt: _date(j['createdAt']),
      );
}

class Eligibility {
  Eligibility(this.eligible, this.alreadyReviewed, this.reason);
  final bool eligible;
  final bool alreadyReviewed;
  final String? reason;
  factory Eligibility.fromJson(Map<String, dynamic> j) => Eligibility(j['eligible'] == true, j['alreadyReviewed'] == true, j['reason']);
}

class Plan {
  Plan({required this.id, required this.name, required this.tier, this.description, required this.price, this.currency,
      required this.durationDays, required this.listingLimit, required this.analyticsLevel});
  final int id;
  final String name;
  final String tier;
  final String? description;
  final double price;
  final Currency? currency;
  final int durationDays;
  final int listingLimit;
  final String analyticsLevel;

  factory Plan.fromJson(Map<String, dynamic> j) => Plan(
        id: _int(j['id']),
        name: j['name'] ?? '',
        tier: j['tier'] ?? 'FREE',
        description: j['description'],
        price: _num(j['price']),
        currency: j['currency'] is Map ? Currency.fromJson((j['currency'] as Map).cast()) : null,
        durationDays: _int(j['durationDays']),
        listingLimit: _int(j['listingLimit']),
        analyticsLevel: j['analyticsLevel'] ?? 'NONE',
      );
}

class Subscription {
  Subscription({required this.id, required this.plan, required this.status, this.expiresAt});
  final String id;
  final Plan plan;
  final String status;
  final DateTime? expiresAt;

  factory Subscription.fromJson(Map<String, dynamic> j) => Subscription(
        id: j['id'],
        plan: Plan.fromJson((j['plan'] as Map).cast()),
        status: j['status'] ?? '',
        expiresAt: _date(j['expiresAt']),
      );
}

class PromoPackage {
  PromoPackage({required this.id, required this.name, required this.type, this.description, required this.price, this.currency,
      required this.durationDays});
  final int id;
  final String name;
  final String type;
  final String? description;
  final double price;
  final Currency? currency;
  final int durationDays;

  factory PromoPackage.fromJson(Map<String, dynamic> j) => PromoPackage(
        id: _int(j['id']),
        name: j['name'] ?? '',
        type: j['type'] ?? '',
        description: j['description'],
        price: _num(j['price']),
        currency: j['currency'] is Map ? Currency.fromJson((j['currency'] as Map).cast()) : null,
        durationDays: _int(j['durationDays']),
      );
}

class Promotion {
  Promotion({required this.id, required this.listingId, this.listingTitle, required this.package, required this.status, this.endDate});
  final String id;
  final String listingId;
  final String? listingTitle;
  final PromoPackage package;
  final String status;
  final DateTime? endDate;

  factory Promotion.fromJson(Map<String, dynamic> j) => Promotion(
        id: j['id'],
        listingId: j['listingId'],
        listingTitle: j['listingTitle'],
        package: PromoPackage.fromJson((j['promotionPackage'] as Map).cast()),
        status: j['status'] ?? '',
        endDate: _date(j['endDate']),
      );
}

class SellerAnalytics {
  SellerAnalytics({required this.level, required this.days, this.activeListings = 0, this.soldListings = 0, this.totalViews,
      this.totalFavorites, this.totalConversations, this.completedOrders, this.revenue, this.conversionRate, this.viewsByDay = const [],
      this.topListings = const []});
  final String level;
  final int days;
  final int activeListings;
  final int soldListings;
  final int? totalViews;
  final int? totalFavorites;
  final int? totalConversations;
  final int? completedOrders;
  final double? revenue;
  final double? conversionRate;
  final List<MapEntry<DateTime, int>> viewsByDay;
  final List<({String title, int views, int favorites, int conversations})> topListings;

  factory SellerAnalytics.fromJson(Map<String, dynamic> j) => SellerAnalytics(
        level: j['level'] ?? 'NONE',
        days: _int(j['days'], 30),
        activeListings: _int(j['activeListings']),
        soldListings: _int(j['soldListings']),
        totalViews: j['totalViews'] == null ? null : _int(j['totalViews']),
        totalFavorites: j['totalFavorites'] == null ? null : _int(j['totalFavorites']),
        totalConversations: j['totalConversations'] == null ? null : _int(j['totalConversations']),
        completedOrders: j['completedOrders'] == null ? null : _int(j['completedOrders']),
        revenue: _numN(j['revenue']),
        conversionRate: _numN(j['conversionRate']),
        viewsByDay: _list(j['viewsByDay'], (m) => MapEntry(DateTime.parse(m['date']), _int(m['views']))),
        topListings: _list(
            j['topListings'],
            (m) => (title: '${m['title']}', views: _int(m['views']), favorites: _int(m['favorites']), conversations: _int(m['conversations']))),
      );
}

class Ad {
  Ad(this.id, this.imageUrl, this.targetUrl);
  final String id;
  final String imageUrl;
  final String targetUrl;
  factory Ad.fromJson(Map<String, dynamic> j) => Ad(j['id'], j['imageUrl'], j['targetUrl']);
}

class BlockedUser {
  BlockedUser(this.userId, this.displayName, this.profileImageUrl);
  final String userId;
  final String displayName;
  final String? profileImageUrl;
  factory BlockedUser.fromJson(Map<String, dynamic> j) => BlockedUser(j['userId'], j['displayName'] ?? 'User', j['profileImageUrl']);
}

class AuthResult {
  AuthResult(this.accessToken, this.refreshToken, this.user);
  final String accessToken;
  final String refreshToken;
  final AppUser user;
}
