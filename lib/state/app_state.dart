import 'dart:async';

import 'package:flutter/foundation.dart';
import 'package:flutter/services.dart';

import '../data/models.dart';
import '../data/native_bridge.dart';

class AppState extends ChangeNotifier {
  AppState([this._bridge = const NativeBridge()]) {
    _stateSubscription = _bridge.stateChanges.listen(
      (nextState) {
        state = nextState;
        notifyListeners();
      },
      onError: (Object error) {
        lastError = _message(error);
        notifyListeners();
      },
    );
    unawaited(refresh());
  }

  final NativeBridge _bridge;
  late final StreamSubscription<NativeState> _stateSubscription;
  List<InstalledApp>? _installedApps;
  Future<List<InstalledApp>>? _installedAppsLoad;

  NativeState? state;
  ProtectionStatus? protection;
  String? lastError;

  Future<void> refresh() async {
    try {
      state = await _bridge.getState();
      lastError = null;
      notifyListeners();
    } catch (error) {
      lastError = _message(error);
      notifyListeners();
    }
  }

  Future<List<InstalledApp>> listInstalledApps() async {
    final cached = _installedApps;
    if (cached != null) return cached;

    final loading = _installedAppsLoad ??= _bridge.listInstalledApps();
    try {
      return _installedApps ??= List.unmodifiable(await loading);
    } finally {
      if (identical(_installedAppsLoad, loading)) {
        _installedAppsLoad = null;
      }
    }
  }

  Future<void> saveApp(String packageName, AppRules rules) =>
      _runStateCommand(() => _bridge.saveApp(packageName, rules));

  Future<void> removeApp(String packageName) =>
      _runStateCommand(() => _bridge.removeApp(packageName));

  Future<void> lockApp(String packageName, int days) =>
      _runStateCommand(() => _bridge.lockApp(packageName, days));

  Future<void> extendLock(String packageName, int days) =>
      _runStateCommand(() => _bridge.extendLock(packageName, days));

  Future<void> debugLockAppMinutes(String packageName, int minutes) =>
      _runStateCommand(() => _bridge.debugLockAppMinutes(packageName, minutes));

  Future<void> setResetTime(String resetTime) =>
      _runStateCommand(() => _bridge.setResetTime(resetTime));

  Future<void> refreshProtectionStatus() async {
    protection = await _bridge.getProtectionStatus();
    notifyListeners();
  }

  Future<void> openAccessibilitySettings() =>
      _bridge.openAccessibilitySettings();

  Future<void> openAppInfo() => _bridge.openAppInfo();

  Future<void> openBatterySettings() => _bridge.openBatterySettings();

  Future<void> _runStateCommand(Future<NativeState> Function() command) async {
    state = await command();
    lastError = null;
    notifyListeners();
  }

  String _message(Object error) {
    if (error is PlatformException && error.message != null) {
      return error.message!;
    }
    return error.toString();
  }

  @override
  void dispose() {
    unawaited(_stateSubscription.cancel());
    super.dispose();
  }
}
