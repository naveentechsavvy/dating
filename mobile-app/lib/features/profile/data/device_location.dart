import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:geolocator/geolocator.dart';

enum LocationProblem { serviceDisabled, denied, deniedForever, failed }

sealed class LocationResult {
  const LocationResult();
}

class LocationFound extends LocationResult {
  const LocationFound(this.latitude, this.longitude);

  final double latitude;
  final double longitude;
}

class LocationUnavailable extends LocationResult {
  const LocationUnavailable(this.problem);

  final LocationProblem problem;
}

/// Device location access. Only approximate (coarse) location is requested.
abstract interface class DeviceLocation {
  Future<LocationResult> current();
  Future<void> openAppSettings();
  Future<void> openLocationSettings();
}

class GeolocatorDeviceLocation implements DeviceLocation {
  @override
  Future<LocationResult> current() async {
    try {
      if (!await Geolocator.isLocationServiceEnabled()) {
        return const LocationUnavailable(LocationProblem.serviceDisabled);
      }
      var permission = await Geolocator.checkPermission();
      if (permission == LocationPermission.denied) {
        permission = await Geolocator.requestPermission();
      }
      if (permission == LocationPermission.deniedForever) {
        return const LocationUnavailable(LocationProblem.deniedForever);
      }
      if (permission == LocationPermission.denied || permission == LocationPermission.unableToDetermine) {
        return const LocationUnavailable(LocationProblem.denied);
      }
      final position = await Geolocator.getCurrentPosition(
        locationSettings: const LocationSettings(accuracy: LocationAccuracy.low, timeLimit: Duration(seconds: 20)),
      );
      return LocationFound(position.latitude, position.longitude);
    } catch (_) {
      return const LocationUnavailable(LocationProblem.failed);
    }
  }

  @override
  Future<void> openAppSettings() => Geolocator.openAppSettings();

  @override
  Future<void> openLocationSettings() => Geolocator.openLocationSettings();
}

final deviceLocationProvider = Provider<DeviceLocation>((ref) => GeolocatorDeviceLocation());
