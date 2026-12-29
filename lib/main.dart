import 'package:flutter/material.dart';
import 'package:flutter/foundation.dart';
import 'package:flutter/services.dart';

import 'data/models.dart';
import 'state/app_state.dart';

void main() {
  runApp(const CoolDownApp());
}

class CoolDownApp extends StatefulWidget {
  const CoolDownApp({super.key});

  @override
  State<CoolDownApp> createState() => _CoolDownAppState();
}

class _CoolDownAppState extends State<CoolDownApp> {
  late final AppState appState;

  @override
  void initState() {
    super.initState();
    appState = AppState();
  }

  @override
  void dispose() {
    appState.dispose();
    super.dispose();
  }

  @override
  Widget build(BuildContext context) {
    return MaterialApp(
      title: 'Cool Down',
      themeMode: ThemeMode.system,
      theme: ThemeData(
        colorScheme: ColorScheme.fromSeed(seedColor: Colors.teal),
        useMaterial3: true,
      ),
      darkTheme: ThemeData(
        colorScheme: ColorScheme.fromSeed(
          seedColor: Colors.teal,
          brightness: Brightness.dark,
        ),
        useMaterial3: true,
      ),
      home: TemporaryDebugScreen(appState: appState),
    );
  }
}

class TemporaryDebugScreen extends StatefulWidget {
  const TemporaryDebugScreen({required this.appState, super.key});

  final AppState appState;

  @override
  State<TemporaryDebugScreen> createState() => _TemporaryDebugScreenState();
}

class _TemporaryDebugScreenState extends State<TemporaryDebugScreen> {
  static const _debugPackage = 'com.example.cooldown.debug';
  final _daysController = TextEditingController(text: '7');
  final _minutesController = TextEditingController(text: '1');
  bool _showingError = false;

  @override
  void dispose() {
    _daysController.dispose();
    _minutesController.dispose();
    super.dispose();
  }

  @override
  Widget build(BuildContext context) {
    return Scaffold(
      appBar: AppBar(title: const Text('Cool Down')),
      body: ListenableBuilder(
        listenable: widget.appState,
        builder: (context, _) {
          final state = widget.appState.state;
          final error = widget.appState.lastError;
          if (error != null && !_showingError) {
            _showingError = true;
            WidgetsBinding.instance.addPostFrameCallback((_) {
              if (!mounted) return;
              ScaffoldMessenger.of(context)
                ..hideCurrentSnackBar()
                ..showSnackBar(SnackBar(content: Text(error)));
            });
          } else if (error == null) {
            _showingError = false;
          }
          return ListView(
            padding: const EdgeInsets.all(16),
            children: [
              Text(
                'TEMPORARY DEBUG SCREEN',
                style: Theme.of(context).textTheme.titleMedium,
              ),
              const SizedBox(height: 8),
              const Text(
                'Milestone 2 testing only. This screen will be replaced.',
              ),
              const SizedBox(height: 16),
              TextField(
                controller: _daysController,
                keyboardType: TextInputType.number,
                decoration: const InputDecoration(labelText: 'Lock days'),
              ),
              if (kDebugMode)
                TextField(
                  controller: _minutesController,
                  keyboardType: TextInputType.number,
                  decoration: const InputDecoration(
                    labelText: 'Debug lock minutes',
                  ),
                ),
              const SizedBox(height: 8),
              Wrap(
                spacing: 8,
                runSpacing: 8,
                children: [
                  _button(
                    'Add draft app',
                    () => _perform(() {
                      return widget.appState.saveApp(
                        _debugPackage,
                        const AppRules(
                          label: 'Temporary debug app',
                          daily: 3600,
                          continuous: 1200,
                          breakSeconds: 3600,
                          awayRefill: 3600,
                          activated: false,
                          lockedUntilElapsedMs: null,
                          lockedUntilWallMs: null,
                          lockBootCount: null,
                        ),
                      );
                    }),
                  ),
                  _button(
                    'Lock for N days',
                    () => _perform(() {
                      return widget.appState.lockApp(
                        _debugPackage,
                        _readNumber(_daysController, 'Lock days'),
                      );
                    }),
                  ),
                  if (kDebugMode)
                    _button(
                      'Lock for N minutes (debug)',
                      () => _perform(() {
                        return widget.appState.debugLockAppMinutes(
                          _debugPackage,
                          _readNumber(_minutesController, 'Lock minutes'),
                        );
                      }),
                    ),
                  _button(
                    'Extend lock by N days',
                    () => _perform(() {
                      return widget.appState.extendLock(
                        _debugPackage,
                        _readNumber(_daysController, 'Lock days'),
                      );
                    }),
                  ),
                  _button(
                    'Try to remove app',
                    () => _perform(() {
                      return widget.appState.removeApp(_debugPackage);
                    }),
                  ),
                  _button(
                    'Set reset time to 04:00',
                    () => _perform(() {
                      return widget.appState.setResetTime('04:00');
                    }),
                  ),
                  _button('Refresh state', widget.appState.refresh),
                ],
              ),
              const SizedBox(height: 20),
              Text(
                'Native state',
                style: Theme.of(context).textTheme.titleSmall,
              ),
              const SizedBox(height: 8),
              SelectableText(
                state?.toJsonString() ?? 'Waiting for native state…',
                style: const TextStyle(fontFamily: 'monospace'),
              ),
            ],
          );
        },
      ),
    );
  }

  Widget _button(String label, Future<void> Function() onPressed) =>
      FilledButton.tonal(
        onPressed: () => _perform(onPressed),
        child: Text(label),
      );

  Future<void> _perform(Future<void> Function() action) async {
    try {
      await action();
    } catch (error) {
      if (!mounted) return;
      ScaffoldMessenger.of(context)
        ..hideCurrentSnackBar()
        ..showSnackBar(SnackBar(content: Text(_errorMessage(error))));
    }
  }

  int _readNumber(TextEditingController controller, String label) {
    final value = int.tryParse(controller.text);
    if (value == null || value < 1) {
      throw FormatException('$label must be a whole number greater than zero.');
    }
    return value;
  }

  String _errorMessage(Object error) => error is PlatformException
      ? error.message ?? error.code
      : error.toString();
}
