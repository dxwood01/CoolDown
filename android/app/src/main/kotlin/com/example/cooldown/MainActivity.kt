package com.example.cooldown

import io.flutter.embedding.android.FlutterActivity
import io.flutter.embedding.engine.FlutterEngine
import com.example.cooldown.bridge.Channels
import com.example.cooldown.state.StateHolder

class MainActivity : FlutterActivity() {
    override fun configureFlutterEngine(flutterEngine: FlutterEngine) {
        super.configureFlutterEngine(flutterEngine)
        StateHolder.initialize(applicationContext)
        Channels.configure(flutterEngine, applicationContext)
    }
}
