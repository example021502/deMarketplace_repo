import 'package:dio/dio.dart';
import 'package:image_picker/image_picker.dart';

import '../../models/models.dart';
import '../network/api_exception.dart';

typedef Json = Map<String, dynamic>;

/// Filters shared by browse, search, nearby and category listings.
class ListingQuery {
  const ListingQuery({
    this.q,
    this.categoryId,
    this.minPrice,
    this.maxPrice,
    this.conditions = const [],
    this.cityId,
    this.sort,
    this.lat,
    this.lng,
    this.radiusKm,
    this.sellerId,
    this.negotiable,
  });

  final String? q;
  final int? categoryId;
  final double? minPrice;
  final double? maxPrice;
  final List<String> conditions;
  final int? cityId;
  final String? sort;
  final double? lat;
  final double? lng;
  final double? radiusKm;
  final String? sellerId;
  final bool? negotiable;

  ListingQuery copyWith({
    String? q,
    int? categoryId,
    double? minPrice,
    double? maxPrice,
    List<String>? conditions,
    int? cityId,
    String? sort,
    bool clearCategory = false,
    bool clearPrice = false,
    bool clearCity = false,
  }) =>
      ListingQuery(
        q: q ?? this.q,
        categoryId: clearCategory ? null : (categoryId ?? this.categoryId),
        minPrice: clearPrice ? null : (minPrice ?? this.minPrice),
        maxPrice: clearPrice ? null : (maxPrice ?? this.maxPrice),
        conditions: conditions ?? this.conditions,
        cityId: clearCity ? null : (cityId ?? this.cityId),
        sort: sort ?? this.sort,
        lat: lat,
        lng: lng,
        radiusKm: radiusKm,
        sellerId: sellerId,
        negotiable: negotiable,
      );

  /// Same filters, sorted by distance from the given point (or without any location when [lat]/[lng] are null).
  ListingQuery withNearby(double? lat, double? lng, {double? radiusKm}) => ListingQuery(
        q: q,
        categoryId: categoryId,
        minPrice: minPrice,
        maxPrice: maxPrice,
        conditions: conditions,
        cityId: cityId,
        sort: lat == null ? (sort == 'distance' ? null : sort) : 'distance',
        lat: lat,
        lng: lng,
        radiusKm: lat == null ? null : radiusKm,
        sellerId: sellerId,
        negotiable: negotiable,
      );

  bool get isNearby => lat != null && lng != null;

  int get activeFilters =>
      (categoryId != null ? 1 : 0) +
      (minPrice != null || maxPrice != null ? 1 : 0) +
      (conditions.isNotEmpty ? 1 : 0) +
      (cityId != null ? 1 : 0) +
      (negotiable == true ? 1 : 0);

  Json toParams(int page, int size) => {
        if (q != null && q!.trim().isNotEmpty) 'q': q!.trim(),
        if (categoryId != null) 'categoryId': categoryId,
        if (minPrice != null) 'minPrice': minPrice,
        if (maxPrice != null) 'maxPrice': maxPrice,
        if (conditions.isNotEmpty) 'condition': conditions,
        if (cityId != null) 'cityId': cityId,
        if (sort != null) 'sort': sort,
        if (lat != null) 'lat': lat,
        if (lng != null) 'lng': lng,
        if (radiusKm != null) 'radiusKm': radiusKm,
        if (sellerId != null) 'sellerId': sellerId,
        if (negotiable == true) 'negotiable': true,
        'page': page,
        'size': size,
      };

  @override
  bool operator ==(Object other) =>
      other is ListingQuery &&
      other.q == q &&
      other.categoryId == categoryId &&
      other.minPrice == minPrice &&
      other.maxPrice == maxPrice &&
      other.conditions.join(',') == conditions.join(',') &&
      other.cityId == cityId &&
      other.sort == sort &&
      other.lat == lat &&
      other.lng == lng &&
      other.radiusKm == radiusKm &&
      other.sellerId == sellerId &&
      other.negotiable == negotiable;

  @override
  int get hashCode => Object.hash(q, categoryId, minPrice, maxPrice, conditions.join(','), cityId, sort, lat, lng, radiusKm, sellerId, negotiable);
}

/// Every backend call. Errors are converted to [ApiException] so screens only deal with one type.
class Api {
  Api(this._dio);
  final Dio _dio;

  Future<T> _run<T>(Future<Response<dynamic>> Function() call, T Function(dynamic data) parse) async {
    try {
      final res = await call();
      return parse(res.data);
    } catch (e) {
      throw ApiException.from(e);
    }
  }

  Future<void> _void(Future<Response<dynamic>> Function() call) => _run(call, (_) {});

  // ---------------------------------------------------------------- auth

  Future<AuthResult> login(String identifier, String password) => _run(
        () => _dio.post('/auth/login', data: {'identifier': identifier, 'password': password}, options: Options(extra: {'skipAuth': true})),
        _auth,
      );

  Future<String> register(Json body) => _run(
        () => _dio.post('/auth/register', data: body, options: Options(extra: {'skipAuth': true})),
        (d) => (d as Map)['message'] as String? ?? 'Account created.',
      );

  Future<void> verify(String channel, String identifier, String code) => _void(() => _dio.post(
      channel == 'email' ? '/auth/verify-email' : '/auth/verify-phone',
      data: {'identifier': identifier, 'code': code},
      options: Options(extra: {'skipAuth': true})));

  Future<void> resendCode(String identifier) =>
      _void(() => _dio.post('/auth/resend-code', data: {'identifier': identifier}, options: Options(extra: {'skipAuth': true})));

  Future<void> forgotPassword(String identifier) =>
      _void(() => _dio.post('/auth/forgot-password', data: {'identifier': identifier}, options: Options(extra: {'skipAuth': true})));

  Future<void> resetPassword(String identifier, String code, String newPassword) => _void(() => _dio.post('/auth/reset-password',
      data: {'identifier': identifier, 'code': code, 'newPassword': newPassword}, options: Options(extra: {'skipAuth': true})));

  Future<void> changePassword(String current, String next) =>
      _void(() => _dio.post('/auth/change-password', data: {'currentPassword': current, 'newPassword': next}));

  Future<void> logout(String? refreshToken) =>
      _void(() => _dio.post('/auth/logout', data: {'refreshToken': refreshToken}, options: Options(extra: {'skipAuth': true})));

  AuthResult _auth(dynamic d) {
    final m = (d as Map).cast<String, dynamic>();
    return AuthResult(m['accessToken'], m['refreshToken'], AppUser.fromJson((m['user'] as Map).cast()));
  }

  // ---------------------------------------------------------------- users

  Future<AppUser> me() => _run(() => _dio.get('/users/me'), (d) => AppUser.fromJson((d as Map).cast()));

  Future<AppUser> updateMe(Json body) => _run(() => _dio.put('/users/me', data: body), (d) => AppUser.fromJson((d as Map).cast()));

  Future<AppUser> updateAvatar(XFile file) async {
    final form = FormData.fromMap({'file': MultipartFile.fromBytes(await file.readAsBytes(), filename: _safeName(file))});
    return _run(() => _dio.post('/users/me/avatar', data: form), (d) => AppUser.fromJson((d as Map).cast()));
  }

  Future<void> deactivate() => _void(() => _dio.delete('/users/me'));

  Future<PublicUser> publicUser(String id) => _run(() => _dio.get('/users/$id'), (d) => PublicUser.fromJson((d as Map).cast()));

  Future<List<BlockedUser>> blocked() => _run(() => _dio.get('/users/me/blocks'), (d) => _l(d, BlockedUser.fromJson));

  Future<void> block(String id) => _void(() => _dio.post('/users/me/blocks/$id'));

  Future<void> unblock(String id) => _void(() => _dio.delete('/users/me/blocks/$id'));

  // ---------------------------------------------------------------- business

  Future<Business?> myBusiness() async {
    try {
      final res = await _dio.get('/businesses/me');
      return Business.fromJson((res.data as Map).cast());
    } on DioException catch (e) {
      if (e.response?.statusCode == 404) return null;
      throw ApiException.from(e);
    }
  }

  Future<Business> saveBusiness(String? id, Json body) => _run(
      () => id == null ? _dio.post('/businesses', data: body) : _dio.put('/businesses/$id', data: body), (d) => Business.fromJson((d as Map).cast()));

  Future<void> submitVerification(String businessId, String type, XFile file) async {
    final form = FormData.fromMap({
      'type': type,
      'file': MultipartFile.fromBytes(await file.readAsBytes(), filename: _safeName(file)),
    });
    return _void(() => _dio.post('/businesses/$businessId/verification', data: form));
  }

  // ---------------------------------------------------------------- reference data

  Future<List<Category>> categories() => _run(() => _dio.get('/categories'), (d) => _l(d, Category.fromJson));

  Future<List<Currency>> currencies() => _run(() => _dio.get('/locations/currencies'), (d) => _l(d, Currency.fromJson));

  Future<List<Country>> countries() => _run(() => _dio.get('/locations/countries'), (d) => _l(d, Country.fromJson));

  Future<List<Place>> regions(int countryId) => _run(() => _dio.get('/locations/countries/$countryId/regions'), (d) => _l(d, Place.fromJson));

  Future<List<Place>> cities(int regionId) => _run(() => _dio.get('/locations/regions/$regionId/cities'), (d) => _l(d, Place.fromJson));

  Future<List<Place>> areas(int cityId) => _run(() => _dio.get('/locations/cities/$cityId/areas'), (d) => _l(d, Place.fromJson));

  // ---------------------------------------------------------------- listings & search

  Future<PageData<ListingSummary>> browse(ListingQuery q, int page, {int size = 20}) =>
      _run(() => _dio.get('/listings', queryParameters: q.toParams(page, size)), (d) => PageData.fromJson((d as Map).cast(), ListingSummary.fromJson));

  Future<PageData<ListingSummary>> search(ListingQuery q, int page, {int size = 20}) {
    final nearby = q.lat != null && q.lng != null && q.sort == 'distance';
    return _run(() => _dio.get(nearby ? '/search/nearby' : '/search', queryParameters: q.toParams(page, size)),
        (d) => PageData.fromJson((d as Map).cast(), ListingSummary.fromJson));
  }

  Future<List<String>> suggestions(String q) => _run(() => _dio.get('/search/suggestions', queryParameters: {'q': q}), (d) => (d as List).map((e) => '$e').toList());

  Future<ListingDetail> listing(String id) => _run(() => _dio.get('/listings/$id'), (d) => ListingDetail.fromJson((d as Map).cast()));

  Future<ListingDetail> saveListing(String? id, Json body) => _run(
      () => id == null ? _dio.post('/listings', data: body) : _dio.put('/listings/$id', data: body), (d) => ListingDetail.fromJson((d as Map).cast()));

  Future<ListingDetail> setListingStatus(String id, String status, {String? soldToUserId}) => _run(
      () => _dio.patch('/listings/$id/status', data: {'status': status, 'soldToUserId': ?soldToUserId}),
      (d) => ListingDetail.fromJson((d as Map).cast()));

  Future<void> deleteListing(String id) => _void(() => _dio.delete('/listings/$id'));

  Future<PageData<ListingSummary>> myListings(String? status, int page) => _run(
      () => _dio.get('/users/me/listings', queryParameters: {'status': ?status, 'page': page, 'size': 20}),
      (d) => PageData.fromJson((d as Map).cast(), ListingSummary.fromJson));

  Future<PageData<ListingSummary>> favorites(int page) => _run(() => _dio.get('/favorites', queryParameters: {'page': page, 'size': 20}),
      (d) => PageData.fromJson((d as Map).cast(), ListingSummary.fromJson));

  Future<void> addFavorite(String id) => _void(() => _dio.post('/favorites/$id'));

  Future<void> removeFavorite(String id) => _void(() => _dio.delete('/favorites/$id'));

  /// Uploads one image and returns its public URL (to be referenced by a listing, profile, chat message...).
  Future<String> uploadImage(XFile file, {String folder = 'LISTINGS'}) async {
    final form = FormData.fromMap({'file': MultipartFile.fromBytes(await file.readAsBytes(), filename: _safeName(file))});
    return _run(() => _dio.post('/media/images', data: form, queryParameters: {'folder': folder}), (d) => (d as Map)['url'] as String);
  }

  // ---------------------------------------------------------------- messaging

  Future<Conversation> startConversation(String listingId, String message, {double? offer}) => _run(
      () => _dio.post('/conversations', data: {'listingId': listingId, 'message': message, 'offerAmount': ?offer}),
      (d) => Conversation.fromJson((d as Map).cast()));

  Future<PageData<Conversation>> conversations(int page) => _run(() => _dio.get('/conversations', queryParameters: {'page': page, 'size': 20}),
      (d) => PageData.fromJson((d as Map).cast(), Conversation.fromJson));

  Future<Conversation> conversation(String id) => _run(() => _dio.get('/conversations/$id'), (d) => Conversation.fromJson((d as Map).cast()));

  Future<PageData<Message>> messages(String id, int page) => _run(() => _dio.get('/conversations/$id/messages', queryParameters: {'page': page, 'size': 40}),
      (d) => PageData.fromJson((d as Map).cast(), Message.fromJson));

  Future<Message> sendMessage(String id, {required String type, String? content, String? attachmentUrl, double? offer}) => _run(
      () => _dio.post('/conversations/$id/messages', data: {
            'type': type,
            'content': ?content,
            'attachmentUrl': ?attachmentUrl,
            'offerAmount': ?offer,
          }),
      (d) => Message.fromJson((d as Map).cast()));

  Future<void> markConversationRead(String id) => _void(() => _dio.post('/conversations/$id/read'));

  Future<int> unreadMessages() => _run(() => _dio.get('/conversations/unread-count'), (d) => ((d as Map)['count'] as num).toInt());

  Future<void> reportConversation(String id, String reason, String? description) =>
      _void(() => _dio.post('/conversations/$id/report', data: {'reason': reason, 'description': ?description}));

  // ---------------------------------------------------------------- reports & reviews

  Future<void> report({required String type, String? listingId, String? userId, String? conversationId, required String reason, String? description}) =>
      _void(() => _dio.post('/reports', data: {
            'type': type,
            'listingId': ?listingId,
            'reportedUserId': ?userId,
            'conversationId': ?conversationId,
            'reason': reason,
            if (description != null && description.isNotEmpty) 'description': description,
          }));

  Future<PageData<Review>> reviews(String userId, int page) => _run(() => _dio.get('/users/$userId/reviews', queryParameters: {'page': page, 'size': 20}),
      (d) => PageData.fromJson((d as Map).cast(), Review.fromJson));

  Future<Eligibility> reviewEligibility(String revieweeId, String? listingId) => _run(
      () => _dio.get('/reviews/eligibility', queryParameters: {'revieweeId': revieweeId, 'listingId': ?listingId}),
      (d) => Eligibility.fromJson((d as Map).cast()));

  Future<void> createReview({required String revieweeId, String? listingId, required int rating, String? comment}) => _void(() => _dio.post('/reviews',
      data: {'revieweeId': revieweeId, 'listingId': ?listingId, 'overallRating': rating, if (comment != null && comment.isNotEmpty) 'comment': comment}));

  // ---------------------------------------------------------------- orders, payments, delivery

  Future<Order> createOrder(String listingId, String deliveryMethod, {double? price, String? notes}) => _run(
      () => _dio.post('/orders', data: {'listingId': listingId, 'deliveryMethod': deliveryMethod, 'agreedPrice': ?price, if (notes != null && notes.isNotEmpty) 'notes': notes}),
      (d) => Order.fromJson((d as Map).cast()));

  Future<PageData<Order>> orders(String? role, int page) => _run(
      () => _dio.get('/orders', queryParameters: {'role': ?role, 'page': page, 'size': 20}), (d) => PageData.fromJson((d as Map).cast(), Order.fromJson));

  Future<Order> order(String id) => _run(() => _dio.get('/orders/$id'), (d) => Order.fromJson((d as Map).cast()));

  Future<Order> setOrderStatus(String id, String status) =>
      _run(() => _dio.patch('/orders/$id/status', data: {'status': status}), (d) => Order.fromJson((d as Map).cast()));

  Future<Order> disputeOrder(String id, String reason) =>
      _run(() => _dio.post('/orders/$id/dispute', data: {'reason': reason}), (d) => Order.fromJson((d as Map).cast()));

  Future<List<PaymentProvider>> paymentProviders({int? countryId}) =>
      _run(() => _dio.get('/payments/providers', queryParameters: {'countryId': ?countryId}), (d) => _l(d, PaymentProvider.fromJson));

  Future<Payment> initializePayment({required String purpose, required String subjectId, required String providerCode, String? method, String? phone}) {
    return _run(
        () => _dio.post('/payments/initialize',
            data: {'purpose': purpose, 'subjectId': subjectId, 'providerCode': providerCode, 'paymentMethod': ?method, if (phone != null && phone.isNotEmpty) 'phone': phone},
            options: Options(headers: {'Idempotency-Key': '$purpose-$subjectId-${DateTime.now().millisecondsSinceEpoch ~/ 60000}'})),
        (d) => Payment.fromJson((d as Map).cast()));
  }

  Future<Payment> payment(String id) => _run(() => _dio.get('/payments/$id'), (d) => Payment.fromJson((d as Map).cast()));

  Future<List<Payment>> orderPayments(String orderId) => _run(() => _dio.get('/payments/order/$orderId'), (d) => _l(d, Payment.fromJson));

  Future<PageData<Payment>> myPayments(int page) => _run(() => _dio.get('/payments/mine', queryParameters: {'page': page, 'size': 20}),
      (d) => PageData.fromJson((d as Map).cast(), Payment.fromJson));

  Future<Payment> manualMarkPaid(String id) => _run(() => _dio.post('/payments/$id/manual/paid'), (d) => Payment.fromJson((d as Map).cast()));

  Future<Payment> manualConfirm(String id) => _run(() => _dio.post('/payments/$id/manual/confirm'), (d) => Payment.fromJson((d as Map).cast()));

  Future<Payment> cancelPayment(String id) => _run(() => _dio.post('/payments/$id/cancel'), (d) => Payment.fromJson((d as Map).cast()));

  Future<List<DeliveryQuote>> deliveryQuotes(String orderId, {double? lat, double? lng}) => _run(
      () => _dio.get('/delivery/quotes', queryParameters: {'orderId': orderId, 'destinationLat': ?lat, 'destinationLng': ?lng}),
      (d) => _l(d, DeliveryQuote.fromJson));

  Future<Delivery> bookDelivery(String orderId, int partnerId, String address, {double? lat, double? lng}) => _run(
      () => _dio.post('/delivery/bookings', data: {'orderId': orderId, 'partnerId': partnerId, 'destinationAddress': address, 'destinationLat': ?lat, 'destinationLng': ?lng}),
      (d) => Delivery.fromJson((d as Map).cast()));

  Future<Delivery> delivery(String id) => _run(() => _dio.get('/delivery/$id'), (d) => Delivery.fromJson((d as Map).cast()));

  Future<List<Delivery>> orderDeliveries(String orderId) => _run(() => _dio.get('/delivery/order/$orderId'), (d) => _l(d, Delivery.fromJson));

  Future<List<TrackingEvent>> tracking(String deliveryId) => _run(() => _dio.get('/delivery/$deliveryId/tracking'), (d) => _l(d, TrackingEvent.fromJson));

  Future<Delivery> setDeliveryStatus(String id, String status, {String? location}) => _run(
      () => _dio.post('/delivery/$id/status', data: {'status': status, if (location != null && location.isNotEmpty) 'locationDescription': location}),
      (d) => Delivery.fromJson((d as Map).cast()));

  Future<Delivery> confirmDelivery(String id) => _run(() => _dio.post('/delivery/$id/confirm'), (d) => Delivery.fromJson((d as Map).cast()));

  Future<Delivery> cancelDelivery(String id, String reason) =>
      _run(() => _dio.post('/delivery/$id/cancel', data: {'reason': reason}), (d) => Delivery.fromJson((d as Map).cast()));

  Future<Delivery> disputeDelivery(String id, String reason) =>
      _run(() => _dio.post('/delivery/$id/dispute', data: {'reason': reason}), (d) => Delivery.fromJson((d as Map).cast()));

  // ---------------------------------------------------------------- notifications

  Future<PageData<AppNotification>> notifications(int page) => _run(() => _dio.get('/notifications', queryParameters: {'page': page, 'size': 30}),
      (d) => PageData.fromJson((d as Map).cast(), AppNotification.fromJson));

  Future<int> unreadNotifications() => _run(() => _dio.get('/notifications/unread-count'), (d) => ((d as Map)['count'] as num).toInt());

  Future<void> markNotificationRead(String id) => _void(() => _dio.post('/notifications/$id/read'));

  Future<void> markAllNotificationsRead() => _void(() => _dio.post('/notifications/read-all'));

  // ---------------------------------------------------------------- plans, promotions, analytics, ads

  Future<List<Plan>> plans() => _run(() => _dio.get('/subscriptions/plans'), (d) => _l(d, Plan.fromJson));

  Future<List<Subscription>> mySubscriptions() => _run(() => _dio.get('/subscriptions/me'), (d) => _l(d, Subscription.fromJson));

  Future<Subscription> subscribe(int planId) => _run(() => _dio.post('/subscriptions', data: {'planId': planId}), (d) => Subscription.fromJson((d as Map).cast()));

  Future<List<PromoPackage>> promoPackages() => _run(() => _dio.get('/promotions/packages'), (d) => _l(d, PromoPackage.fromJson));

  Future<Promotion> promote(String listingId, int packageId) =>
      _run(() => _dio.post('/promotions', data: {'listingId': listingId, 'packageId': packageId}), (d) => Promotion.fromJson((d as Map).cast()));

  Future<List<Promotion>> myPromotions() => _run(() => _dio.get('/promotions/me'), (d) => _l(d, Promotion.fromJson));

  Future<SellerAnalytics> analytics({int days = 30}) =>
      _run(() => _dio.get('/analytics/seller', queryParameters: {'days': days}), (d) => SellerAnalytics.fromJson((d as Map).cast()));

  Future<List<Ad>> ads(String placement) => _run(() => _dio.get('/ads', queryParameters: {'placement': placement}), (d) => _l(d, Ad.fromJson));

  Future<void> adClick(String id) => _void(() => _dio.post('/ads/$id/click'));

  // ---------------------------------------------------------------- helpers

  static List<T> _l<T>(dynamic d, T Function(Map<String, dynamic>) f) =>
      (d as List).whereType<Map>().map((e) => f(e.cast<String, dynamic>())).toList();

  static String _safeName(XFile f) {
    final n = f.name.isEmpty ? 'image.jpg' : f.name;
    return n.replaceAll(RegExp(r'[^A-Za-z0-9._-]'), '_');
  }
}
