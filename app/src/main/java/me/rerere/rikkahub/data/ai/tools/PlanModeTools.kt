package me.rerere.rikkahub.data.ai.tools

import kotlinx.serialization.json.add
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import me.rerere.ai.core.InputSchema
import me.rerere.ai.core.Tool
import me.rerere.ai.ui.UIMessagePart

const val SUBMIT_PLAN_TOOL_NAME = "submit_plan"

/**
 * Mutating tools filtered out whenever a conversation is in [me.rerere.rikkahub.data.actions.AgentMode.PLAN].
 * Read-only inspection tools (read_file, read_folder, list, read terminal, search, etc.) stay available
 * so the agent can thoroughly explore the codebase before submitting a plan.
 */
val PLAN_MODE_BLOCKED_TOOL_NAMES: Set<String> = setOf(
    "workspace_write_file",
    "workspace_edit_file",
    "workspace_create_folder",
    "workspace_shell",
    "workspace_run_background",
    "workspace_background_kill",
    "workspace_terminal_send",
    "workspace_terminal_create",
    "workspace_terminal_close",
    "termux_run",
    "shizuku_exec",
    "ssh_exec",
    "run_js",
)

fun createSubmitPlanTool(): Tool = Tool(
    name = SUBMIT_PLAN_TOOL_NAME,
    description = """
        Present a structured implementation plan to the user for review and approval before making any changes.
        Use this in Plan Mode once you have finished read-only exploration and are ready for the user to inspect
        the full plan and either Approve & Build, Request Changes, or Reject.
    """.trimIndent().replace("\n", " "),
    parameters = {
        InputSchema.Obj(
            properties = buildJsonObject {
                put("title", buildJsonObject {
                    put("type", "string")
                    put("description", "Short, descriptive title for the plan.")
                })
                put("summary", buildJsonObject {
                    put("type", "string")
                    put("description", "Concise 1-3 sentence executive summary of the plan.")
                })
                put("plan_markdown", buildJsonObject {
                    put("type", "string")
                    put("description", "Complete implementation plan in Markdown (files to change, architecture, edge cases, verification).")
                })
                put("steps", buildJsonObject {
                    put("type", "array")
                    put("items", buildJsonObject { put("type", "string") })
                    put("description", "Ordered list of concise implementation steps.")
                })
            },
            required = listOf("title", "summary", "plan_markdown"),
        )
    },
    needsApproval = { true },
    execute = {
        // Reached only in headless runs (cron / sub-agent) where no UI card can pause for approval.
        listOf(
            UIMessagePart.Text(
                buildJsonObject {
                    put("error", "submit_plan_unavailable")
                    put(
                        "detail",
                        "Interactive plan approval UI is not available in this headless context. Present the plan in plain text instead."
                    )
                }.toString()
            )
        )
    },
)

fun buildPlanModeSystemAddendum(): String = """
<plan-mode>
You are currently in PLAN MODE (read-only).
- Mutating tools (file edits, file writes, shell commands, background commands, terminal writes) are disabled while in Plan Mode.
- Explore the workspace and gather all needed context using read-only tools.
- When ready, call the `submit_plan` tool with `title`, `summary`, `plan_markdown`, and `steps` so the user can review the full plan in the Plan Viewer and tap Approve & Build, Request Changes, or Reject.
- If the user requests changes, revise and call `submit_plan` again. Only start building once the user approves (which automatically switches the session to Build mode and unlocks editing tools).
</plan-mode>
""".trimIndent()
