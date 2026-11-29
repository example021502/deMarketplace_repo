import 'dart:io';

import 'package:dio/dio.dart';
import 'package:dio/io.dart';

/// Debug only: accept the self-signed development certificate, but ONLY for [host] - every other host is still
/// validated normally.
void trustDevHost(Dio dio, String host) {
  final adapter = dio.httpClientAdapter;
  if (adapter is IOHttpClientAdapter) {
    adapter.createHttpClient = () {
      final client = HttpClient();
      client.badCertificateCallback = (X509Certificate cert, String h, int port) => h == host;
      return client;
    };
  }
}
