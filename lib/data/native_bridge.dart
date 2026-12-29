import 'dart:convert';

import 'package:flutter/services.dart';

import 'models.dart';

class NativeBridge {
  const NativeBridge();

  static const MethodChannel _methods = MethodChannel('cooldown/core');
  static const EventChannel _events = EventChannel('cooldown/state');

  Stream<NativeState> get stateChanges => _events.receiveBroadcastStream().map(
    (event) => NativeState.fromJsonString(_stateJson(event)),
  );

  Future<NativeState> getState() async => NativeState.fromJsonString(
    _stateJson(await _methods.invokeMethod<String>('getState')),
  );

  Future<List<InstalledApp>> listInstalledApps() async {
    final result =
        await _methods.invokeListMethod<Object?>('listInstalledApps') ??
        const [];
    return result.map(InstalledApp.fromMessage).toList();
  }

  Future<NativeState> saveApp(String packageName, AppRules rules) =>
      _stateCommand('saveApp', {
        'package': packageName,
        'rules': rules.toJson(),
      });

  Future<NativeState> removeApp(String packageName) =>
      _stateCommand('removeApp', {'package': packageName});

  Future<NativeState> lockApp(String packageName, int days) =>
      _stateCommand('lockApp', {'package': packageName, 'days': days});

  Future<NativeState> extendLock(String packageName, int days) =>
      _stateCommand('extendLock', {'package': packageName, 'days': days});

  Future<NativeState> debugLockAppMinutes(String packageName, int minutes) =>
      _stateCommand('debugLockAppMinutes', {
        'package': packageName,
        'minutes': minutes,
      });

  Future<NativeState> setResetTime(String resetTime) =>
      _stateCommand('setResetTime', {'resetTime': resetTime});

  Future<ProtectionStatus> getProtectionStatus() async {
    final result = await _methods.invokeMethod<Object?>('getProtectionStatus');
    return ProtectionStatus.fromMessage(result);
  }

  Future<void> openAccessibilitySettings() =>
      _methods.invokeMethod<void>('openAccessibilitySettings');

  Future<void> openAppInfo() => _methods.invokeMethod<void>('openAppInfo');

  Future<void> openBatterySettings() =>
      _methods.invokeMethod<void>('openBatterySettings');

  Future<NativeState> _stateCommand(
    String method,
    Map<String, Object?> arguments,
  ) async {
    final result = await _methods.invokeMethod<String>(method, arguments);
    return NativeState.fromJsonString(_stateJson(result));
  }

  String _stateJson(Object? value) {
    if (value is String) return value;
    if (value is Map) return jsonEncode(value);
    throw const FormatException('Native state response was not JSON.');
  }
}
