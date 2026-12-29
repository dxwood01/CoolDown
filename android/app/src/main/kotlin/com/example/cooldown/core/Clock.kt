package com.example.cooldown.core

interface Clock {
    fun elapsed(): Long
    fun wall(): Long
    fun bootCount(): Long
}

class TrustedTime(private val clock: Clock, private val state: ClockState) {
    fun elapsed(): Long = clock.elapsed()

    fun bootCount(): Long = clock.bootCount()

    fun wall(): Long {
        state.highWaterWallMs = maxOf(state.highWaterWallMs, clock.wall())
        return state.highWaterWallMs
    }
}
