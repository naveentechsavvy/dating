import 'package:flutter_riverpod/flutter_riverpod.dart';

import '../../../core/auth/token_storage.dart';
import '../../../core/network/api_client.dart';

/// A code was sent; the user enters it on the verification screen.
class OtpChallenge {
  const OtpChallenge({
    required this.challengeId,
    required this.channel,
    required this.maskedDestination,
    required this.expiresAt,
    required this.resendAvailableAt,
  });

  factory OtpChallenge.fromJson(Map<String, dynamic> json) => OtpChallenge(
    challengeId: json['challengeId'] as String,
    channel: json['channel'] as String,
    maskedDestination: json['maskedDestination'] as String,
    expiresAt: DateTime.parse(json['expiresAt'] as String),
    resendAvailableAt: DateTime.parse(json['resendAvailableAt'] as String),
  );

  final String challengeId;

  /// EMAIL or SMS.
  final String channel;
  final String maskedDestination;
  final DateTime expiresAt;
  final DateTime resendAvailableAt;
}

/// Result of signing in: either tokens, or a verification code to enter first.
sealed class AuthResult {
  const AuthResult();

  factory AuthResult.fromJson(Map<String, dynamic> json) => switch (json['status']) {
    'AUTHENTICATED' => Authenticated(StoredTokens.fromJson(json['tokens'] as Map<String, dynamic>)),
    _ => VerificationRequired(OtpChallenge.fromJson(json['verification'] as Map<String, dynamic>)),
  };
}

class Authenticated extends AuthResult {
  const Authenticated(this.tokens);

  final StoredTokens tokens;
}

class VerificationRequired extends AuthResult {
  const VerificationRequired(this.challenge);

  final OtpChallenge challenge;
}

abstract interface class AuthRepository {
  Future<OtpChallenge> register({required String identifier, required String password});
  Future<AuthResult> verifyRegistration({required String challengeId, required String code});
  Future<OtpChallenge> resendCode(String challengeId);
  Future<AuthResult> login({required String identifier, required String password});
  Future<void> logout(String refreshToken);
  Future<OtpChallenge> forgotPassword(String identifier);
  Future<void> resetPassword({required String challengeId, required String code, required String newPassword});
}

class ApiAuthRepository implements AuthRepository {
  ApiAuthRepository(this._api);

  final ApiClient _api;

  @override
  Future<OtpChallenge> register({required String identifier, required String password}) => _api.post(
    '/auth/register',
    body: {'identifier': identifier, 'password': password, 'acceptTerms': true},
    decode: (d) => OtpChallenge.fromJson(asJson(d)),
  );

  @override
  Future<AuthResult> verifyRegistration({required String challengeId, required String code}) => _api.post(
    '/auth/register/verify',
    body: {'challengeId': challengeId, 'code': code},
    decode: (d) => AuthResult.fromJson(asJson(d)),
  );

  @override
  Future<OtpChallenge> resendCode(String challengeId) => _api.post(
    '/auth/otp/resend',
    body: {'challengeId': challengeId},
    decode: (d) => OtpChallenge.fromJson(asJson(d)),
  );

  @override
  Future<AuthResult> login({required String identifier, required String password}) => _api.post(
    '/auth/login',
    body: {'identifier': identifier, 'password': password},
    decode: (d) => AuthResult.fromJson(asJson(d)),
  );

  @override
  Future<void> logout(String refreshToken) => _api.postNoContent('/auth/logout', body: {'refreshToken': refreshToken});

  @override
  Future<OtpChallenge> forgotPassword(String identifier) => _api.post(
    '/auth/password/forgot',
    body: {'identifier': identifier},
    decode: (d) => OtpChallenge.fromJson(asJson(d)),
  );

  @override
  Future<void> resetPassword({required String challengeId, required String code, required String newPassword}) =>
      _api.postNoContent(
        '/auth/password/reset',
        body: {'challengeId': challengeId, 'code': code, 'newPassword': newPassword},
      );
}

final authRepositoryProvider = Provider<AuthRepository>((ref) => ApiAuthRepository(ref.watch(apiClientProvider)));
