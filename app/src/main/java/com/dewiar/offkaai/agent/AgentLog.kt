package com.dewiar.offkaai.agent

import android.util.Log

/** One logging entry point for every agent/engine module (adb logcat -s OffkaAi). */
object AgentLog {
    private const val TAG = "OffkaAi"

    fun i(message: String) {
        Log.i(TAG, message)
    }

    fun w(message: String) {
        Log.w(TAG, message)
    }
}
