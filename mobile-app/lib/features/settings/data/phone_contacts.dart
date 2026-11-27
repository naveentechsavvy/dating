import 'package:flutter/foundation.dart' show kIsWeb;
import 'package:flutter_contacts/flutter_contacts.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';

/// Reads the phone numbers in the device's address book, for "Hide me from my contacts".
abstract interface class PhoneContacts {
  /// Whether this device can read contacts at all (not in a browser).
  bool get supported;

  /// Asks for permission, then returns every phone number. Null if permission was refused.
  Future<List<String>?> readNumbers();
}

class DevicePhoneContacts implements PhoneContacts {
  @override
  bool get supported => !kIsWeb;

  @override
  Future<List<String>?> readNumbers() async {
    final status = await FlutterContacts.permissions.request(PermissionType.read);
    if (status != PermissionStatus.granted && status != PermissionStatus.limited) return null;
    final contacts = await FlutterContacts.getAll(properties: {ContactProperty.phone});
    return {
      for (final contact in contacts)
        for (final phone in contact.phones)
          // Android also gives a normalised +E.164 form; the server can read either.
          (phone.normalizedNumber?.isNotEmpty ?? false) ? phone.normalizedNumber! : phone.number,
    }.where((n) => n.trim().isNotEmpty).toList();
  }
}

final phoneContactsProvider = Provider<PhoneContacts>((ref) => DevicePhoneContacts());
