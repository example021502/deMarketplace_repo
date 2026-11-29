import 'package:geolocator/geolocator.dart';

class DeviceLocationException implements Exception {
  DeviceLocationException(this.message);
  final String message;
  @override
  String toString() => message;
}

/// One-off position lookup, requested only when the user taps "near me" (never in the background).
Future<({double lat, double lng})> currentPosition() async {
  if (!await Geolocator.isLocationServiceEnabled()) {
    throw DeviceLocationException('Turn on location services to find items near you.');
  }
  var permission = await Geolocator.checkPermission();
  if (permission == LocationPermission.denied) permission = await Geolocator.requestPermission();
  if (permission == LocationPermission.denied || permission == LocationPermission.deniedForever) {
    throw DeviceLocationException('Location permission is needed to find items near you. You can allow it in Settings.');
  }
  final p = await Geolocator.getCurrentPosition(locationSettings: const LocationSettings(accuracy: LocationAccuracy.low, timeLimit: Duration(seconds: 12)));
  return (lat: p.latitude, lng: p.longitude);
}
