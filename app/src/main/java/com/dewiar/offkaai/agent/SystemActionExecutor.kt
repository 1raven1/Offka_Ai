package com.dewiar.offkaai.agent

import android.accessibilityservice.AccessibilityService
import android.content.Context
import android.content.Intent

/** Actions the model may ask the agent to perform (Stage 2 "hands"). */
sealed interface AgentCommand {
    data class OpenApp(val packageName: String) : AgentCommand
    data object GoHome : AgentCommand
    data object GoBack : AgentCommand
}

/** Executes an [AgentCommand] through the accessibility service or plain Intents. */
object SystemActionExecutor {

    fun execute(context: Context, command: AgentCommand): Boolean {
        val service: AccessibilityService? = AccessibilityMonitorService.instance
        return when (command) {
            is AgentCommand.OpenApp -> openApp(context, command.packageName)
            is AgentCommand.GoHome -> global(service, AccessibilityService.GLOBAL_ACTION_HOME)
            is AgentCommand.GoBack -> global(service, AccessibilityService.GLOBAL_ACTION_BACK)
        }
    }

    private fun global(service: AccessibilityService?, action: Int): Boolean {
        if (service == null) {
            AgentLog.w("accessibility service is not enabled")
            return false
        }
        return service.performGlobalAction(action)
    }

    private fun openApp(context: Context, packageName: String): Boolean {
        val launchIntent = context.packageManager.getLaunchIntentForPackage(packageName) ?: return false
        launchIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        return runCatching { context.startActivity(launchIntent) }.isSuccess
    }
}
