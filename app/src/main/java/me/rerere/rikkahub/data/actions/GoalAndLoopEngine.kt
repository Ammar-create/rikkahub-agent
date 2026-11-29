package me.rerere.rikkahub.data.actions

import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import me.rerere.ai.core.InputSchema
import me.rerere.ai.core.Tool
import me.rerere.ai.ui.UIMessagePart

const val GOAL_COMPLETE_TOOL_NAME = "goal_complete"

data class ActiveGoalState(
    val goal: String,
    val iteration: Int = 1,
    val maxIterations: Int = 12,
    val completed: Boolean = false,
    val completionSummary: String? = null,
)

data class ActiveLoopState(
    val intervalMs: Long,
    val intervalLabel: String,
    val prompt: String,
    val runCount: Int = 0,
    val nextRunAtMs: Long = 0L,
)

fun createGoalCompleteTool(
    onGoalCompleted: (summary: String, verification: String?) -> Unit,
): Tool = Tool(
    name = GOAL_COMPLETE_TOOL_NAME,
    description = """
        Signal that the active /goal objective has been completely finished and verified.
        Call this ONLY after you have verified all acceptance criteria against real tool output.
    """.trimIndent().replace("\n", " "),
    parameters = {
        InputSchema.Obj(
            properties = buildJsonObject {
                put("summary", buildJsonObject {
                    put("type", "string")
                    put("description", "Concise summary of what was accomplished to satisfy the goal.")
                })
                put("verification", buildJsonObject {
                    put("type", "string")
                    put("description", "How the result was verified (tests, builds, checks).")
                })
            },
            required = listOf("summary"),
        )
    },
    needsApproval = { false },
    execute = { args ->
        val obj = args.jsonObject
        val summary = obj["summary"]?.jsonPrimitive?.contentOrNull?.trim()
            ?.takeIf { it.isNotEmpty() } ?: "Goal completed."
        val verification = obj["verification"]?.jsonPrimitive?.contentOrNull?.trim()
        onGoalCompleted(summary, verification)
        listOf(
            UIMessagePart.Text(
                buildJsonObject {
                    put("goal_completed", true)
                    put("summary", summary)
                }.toString()
            )
        )
    },
)

fun buildGoalModeSystemAddendum(state: ActiveGoalState): String = """
<active-goal iteration="${state.iteration}" max_iterations="${state.maxIterations}">
Active Objective: ${state.goal}
- Continue making concrete progress toward this objective across turns until every requirement is verified.
- When the objective is fully finished and verified against real tool output, call the `goal_complete` tool with a summary and verification notes.
- If you are genuinely blocked on missing user input or credentials, use `ask_user` instead of guessing.
</active-goal>
""".trimIndent()

/**
 * Parses `/loop <interval> <prompt>` syntax such as `30s check status`, `5m check build`, or `1h poll API`.
 * Clamps interval to 15s .. 24h so runaway 1ms loops cannot happen.
 */
fun parseLoopSpecification(raw: String): Triple<Long, String, String>? {
    val trimmed = raw.trim()
    if (trimmed.isEmpty()) return null
    val match = Regex("^(\\d+)([smhSMH])\\s+(.+)$", RegexOption.DOT_MATCHES_ALL).find(trimmed)
        ?: return null
    val amount = match.groupValues[1].toLongOrNull() ?: return null
    val unit = match.groupValues[2].lowercase()
    val prompt = match.groupValues[3].trim()
    if (prompt.isEmpty() || amount <= 0L) return null
    val rawMs = when (unit) {
        "s" -> amount * 1_000L
        "m" -> amount * 60_000L
        "h" -> amount * 3_600_000L
        else -> return null
    }
    val clampedMs = rawMs.coerceIn(15_000L, 24L * 3_600_000L)
    val label = "${amount}${unit}"
    return Triple(clampedMs, label, prompt)
}
