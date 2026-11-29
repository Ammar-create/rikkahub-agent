package me.rerere.rikkahub.data.actions

import kotlinx.serialization.Serializable

/**
 * Per-conversation execution mode shown in the composer bottom bar and switchable via `/mode`
 * or `/plan`.
 */
@Serializable
enum class AgentMode(
    val id: String,
    val label: String,
    val description: String,
) {
    AUTO(
        id = "auto",
        label = "Auto",
        description = "Agent decides when to plan and when to execute",
    ),
    PLAN(
        id = "plan",
        label = "Plan",
        description = "Read-only exploration and plan approval before editing",
    ),
    BUILD(
        id = "build",
        label = "Build",
        description = "Full execution mode — edit files, run commands, and ship",
    );

    companion object {
        fun fromId(raw: String?): AgentMode? = entries.firstOrNull {
            it.id.equals(raw?.trim(), ignoreCase = true)
        }
    }
}

@Serializable
enum class ActionKind {
    /** Expands [AgentAction.promptTemplate] with optional `{{args}}` and sends it to the model. */
    PROMPT,
    /** Opens the nested Plan / Build / Auto mode picker. */
    MODE_PICKER,
    /** Opens the nested installed Skills picker and inserts an inline skill badge. */
    SKILL_PICKER,
    /** Switches to Plan mode and starts structured planning (Phase 2 adds `submit_plan` card). */
    PLAN,
    /** Autonomous goal loop (Phase 4 adds persistent Goal Banner + verification loop). */
    GOAL,
    /** Multi-agent swarm / teamwork (Phase 5 adds Swarm Coordinator + Dashboard). */
    SWARM,
    /** Ephemeral side question (Phase 3 adds floating non-polluting overlay). */
    BTW,
    /** Session-scoped interval loop (Phase 4 adds timer runner). */
    LOOP,
    /** Compacts conversation history with optional focus instructions. */
    COMPACT,
    /** Shows an instant on-device context window breakdown sheet (zero tokens). */
    CONTEXT,
    /** Opens the Artifacts Vault (Plans, Walkthroughs, Guides, Reports). */
    ARTIFACTS,
}

@Serializable
data class AgentAction(
    val id: String,
    val trigger: String,
    val aliases: List<String> = emptyList(),
    val description: String,
    val iconKey: String = "custom",
    val kind: ActionKind = ActionKind.PROMPT,
    val promptTemplate: String = "",
    val isBuiltIn: Boolean = false,
    val enabled: Boolean = true,
    val targetMode: String? = null,
) {
    fun matchesQuery(query: String): Boolean {
        val q = query.trim().lowercase()
        if (q.isEmpty()) return true
        if (trigger.lowercase().contains(q)) return true
        if (aliases.any { it.lowercase().contains(q) }) return true
        return description.lowercase().contains(q)
    }

    fun matchesExactTrigger(name: String): Boolean {
        val n = name.trim().lowercase()
        return trigger.equals(n, ignoreCase = true) || aliases.any { it.equals(n, ignoreCase = true) }
    }
}

/**
 * Represents an active action or skill badge locked into the start of the chat composer
 * (matching Antigravity's inline `[icon] name` chip before argument text).
 */
data class SelectedComposerBadge(
    val trigger: String,
    val label: String,
    val iconKey: String,
    val isSkill: Boolean = false,
    val actionId: String? = null,
)

object BuiltInActions {
    val all: List<AgentAction> = listOf(
        AgentAction(
            id = "builtin_goal",
            trigger = "goal",
            description = "Run until the specified goal is completely finished.",
            iconKey = "goal",
            kind = ActionKind.GOAL,
            promptTemplate = "Operate in autonomous GOAL mode. Keep working, verifying each milestone against real tool output, and fixing any issues until the following goal is completely finished and verified:\n\n{{args}}",
            isBuiltIn = true,
        ),
        AgentAction(
            id = "builtin_grill_me",
            trigger = "grill-me",
            description = "Interview me to align on a plan.",
            iconKey = "grill",
            kind = ActionKind.PROMPT,
            promptTemplate = "Interview me concisely before writing code or executing changes. Use `ask_user` in at most 2-3 focused rounds (3-4 high-impact questions per round) to clarify core goals, constraints, and key trade-offs — do NOT drag out endless interrogation. If I signal that questions are enough or to wrap up, stop immediately, summarize the agreed spec, and proceed.\n\nTopic:\n{{args}}",
            isBuiltIn = true,
        ),
        AgentAction(
            id = "builtin_plan",
            trigger = "plan",
            description = "Plan carefully before executing a task.",
            iconKey = "plan",
            kind = ActionKind.PLAN,
            targetMode = AgentMode.PLAN.id,
            promptTemplate = "Enter PLAN mode. Inspect the relevant codebase/context first using read-only tools only — do NOT modify files or run mutating commands yet. Produce a clear, concrete step-by-step implementation plan covering files to touch, edge cases, and verification steps, and wait for my approval before building.\n\nTask:\n{{args}}",
            isBuiltIn = true,
        ),
        AgentAction(
            id = "builtin_swarm",
            trigger = "swarm",
            aliases = listOf("teamwork"),
            description = "Invoke a team of agents to autonomously tackle large projects.",
            iconKey = "swarm",
            kind = ActionKind.SWARM,
            promptTemplate = "Operate as a SWARM orchestrator. Break this project into independent parallel workstreams, delegate specialist subtasks using `subagent_dispatch` where helpful, coordinate their outputs, verify integration, and deliver a unified result.\n\nProject:\n{{args}}",
            isBuiltIn = true,
        ),
        AgentAction(
            id = "builtin_btw",
            trigger = "btw",
            aliases = listOf("side"),
            description = "Ask a quick side question without derailing the main thread.",
            iconKey = "btw",
            kind = ActionKind.BTW,
            promptTemplate = "Quick side question (answer concisely based on current context without modifying any files or running tools):\n\n{{args}}",
            isBuiltIn = true,
        ),
        AgentAction(
            id = "builtin_mode",
            trigger = "mode",
            description = "Switch agent mode (Auto, Plan, or Build).",
            iconKey = "mode",
            kind = ActionKind.MODE_PICKER,
            isBuiltIn = true,
        ),
        AgentAction(
            id = "builtin_skill",
            trigger = "skill",
            description = "Invoke an installed skill directly in the composer.",
            iconKey = "skill",
            kind = ActionKind.SKILL_PICKER,
            isBuiltIn = true,
        ),
        AgentAction(
            id = "builtin_learn",
            trigger = "learn",
            description = "Reflect on recent successes or corrections to capture reusable skills or rules.",
            iconKey = "learn",
            kind = ActionKind.PROMPT,
            promptTemplate = "Reflect on our recent conversation — especially any corrections, gotchas, or winning patterns — and propose concrete reusable rules for `AGENTS.md` or a new Skill so we don't repeat mistakes.\n\nFocus (optional):\n{{args}}",
            isBuiltIn = true,
        ),
        AgentAction(
            id = "builtin_compact",
            trigger = "compact",
            description = "Compact the conversation now (summarize history to free up context).",
            iconKey = "compact",
            kind = ActionKind.COMPACT,
            promptTemplate = "Produce a dense, high-signal checkpoint summary of our conversation so far (decisions, files modified, open tasks, and exact next steps) so we can continue cleanly with minimal context.\n\nKeep focus on:\n{{args}}",
            isBuiltIn = true,
        ),
        AgentAction(
            id = "builtin_schedule",
            trigger = "schedule",
            description = "Run an instruction on a recurring schedule or as a one-time timer.",
            iconKey = "schedule",
            kind = ActionKind.PROMPT,
            promptTemplate = "Set up a scheduled job or one-time timer using the scheduled-job tools for the following request. Confirm the exact schedule/cron expression and action before finalizing if ambiguous:\n\n{{args}}",
            isBuiltIn = true,
        ),
        AgentAction(
            id = "builtin_loop",
            trigger = "loop",
            description = "Repeat a check or prompt on an interval while the session stays open.",
            iconKey = "loop",
            kind = ActionKind.LOOP,
            promptTemplate = "Run this recurring check/instruction cleanly and report concise status updates:\n\n{{args}}",
            isBuiltIn = true,
        ),
        AgentAction(
            id = "builtin_review",
            trigger = "review",
            description = "Deep code review for bugs, regressions, and security issues.",
            iconKey = "review",
            kind = ActionKind.PROMPT,
            promptTemplate = "Perform a thorough, critical code review of the current workspace changes (`git diff` / `git status`) or the specified target. Focus on logic bugs, edge cases, race conditions, security flaws, and missing tests. Cite exact file paths and line numbers.\n\nTarget (optional):\n{{args}}",
            isBuiltIn = true,
        ),
        AgentAction(
            id = "builtin_simplify",
            trigger = "simplify",
            description = "Audit recent changes for dead code and over-engineering, then clean up.",
            iconKey = "simplify",
            kind = ActionKind.PROMPT,
            promptTemplate = "Audit the recent changes (or specified files) for unnecessary complexity, dead code, duplicated logic, and readability issues. Simplify cleanly while preserving exact behavior.\n\nTarget (optional):\n{{args}}",
            isBuiltIn = true,
        ),
        AgentAction(
            id = "builtin_init",
            trigger = "init",
            description = "Explore the workspace and generate or update AGENTS.md.",
            iconKey = "init",
            kind = ActionKind.PROMPT,
            promptTemplate = "Inspect the bound workspace's project structure, build system, conventions, and key entry points, then draft or update `/workspace/AGENTS.md` with concise, high-signal guidance for future agent sessions.\n\nNotes (optional):\n{{args}}",
            isBuiltIn = true,
        ),
        AgentAction(
            id = "builtin_context",
            trigger = "context",
            description = "Inspect what is currently consuming the context window.",
            iconKey = "context",
            kind = ActionKind.CONTEXT,
            isBuiltIn = true,
        ),
        AgentAction(
            id = "builtin_artifacts",
            trigger = "artifacts",
            aliases = listOf("artifact"),
            description = "Open the Artifacts Vault (plans, walkthroughs, guides, reports).",
            iconKey = "init",
            kind = ActionKind.ARTIFACTS,
            isBuiltIn = true,
        ),
    )

    val byId: Map<String, AgentAction> = all.associateBy { it.id }
}
