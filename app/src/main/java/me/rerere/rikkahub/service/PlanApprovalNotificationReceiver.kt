package me.rerere.rikkahub.service

import android.app.NotificationManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.util.Log
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import me.rerere.rikkahub.data.actions.ActionRepository
import me.rerere.rikkahub.data.actions.AgentMode
import org.koin.java.KoinJavaComponent
import kotlin.uuid.Uuid

/**
 * Handles Approve / Decline actions tapped directly from the background Plan Review
 * notification without forcing the user to open the app.
 */
class PlanApprovalNotificationReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val action = intent.action ?: return
        val convIdRaw = intent.getStringExtra(EXTRA_CONVERSATION_ID) ?: return
        val toolCallId = intent.getStringExtra(EXTRA_TOOL_CALL_ID) ?: return
        val notificationId = intent.getIntExtra(EXTRA_NOTIFICATION_ID, 1)

        val convId = runCatching { Uuid.parse(convIdRaw) }.getOrNull() ?: return
        val isApprove = action == ACTION_PLAN_APPROVE
        val isDecline = action == ACTION_PLAN_DECLINE
        if (!isApprove && !isDecline) return

        runCatching {
            val koin = KoinJavaComponent.getKoin()
            val chatService = koin.get<ChatService>()
            if (isApprove) {
                runCatching {
                    koin.get<ActionRepository>().setMode(convId, AgentMode.BUILD)
                }
            }
            val payload = buildJsonObject {
                put("decision", if (isApprove) "approved" else "rejected")
                if (isApprove) put("switch_to_build", true)
            }.toString()
            chatService.handleToolApproval(convId, toolCallId, approved = true, answer = payload)
        }.onFailure {
            Log.w("PlanApprovalReceiver", "Failed to handle notification plan action $action", it)
        }

        runCatching {
            val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
            nm?.cancel(notificationId)
        }
    }

    companion object {
        const val ACTION_PLAN_APPROVE = "me.rerere.rikkahub.ACTION_PLAN_APPROVE"
        const val ACTION_PLAN_DECLINE = "me.rerere.rikkahub.ACTION_PLAN_DECLINE"
        const val EXTRA_CONVERSATION_ID = "conversation_id"
        const val EXTRA_TOOL_CALL_ID = "tool_call_id"
        const val EXTRA_NOTIFICATION_ID = "notification_id"
    }
}
