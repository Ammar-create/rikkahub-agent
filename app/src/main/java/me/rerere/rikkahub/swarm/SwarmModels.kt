package me.rerere.rikkahub.swarm

import kotlin.uuid.Uuid

enum class SwarmRole(val label: String) {
    COORDINATOR("Coordinator"),
    WORKER("Worker"),
    VERIFIER("Verifier"),
    MONITOR("Monitor");

    companion object {
        fun fromWire(raw: String?): SwarmRole = when (raw?.trim()?.lowercase()) {
            "coordinator", "orchestrator" -> COORDINATOR
            "verifier", "reviewer", "auditor" -> VERIFIER
            "monitor", "watchdog" -> MONITOR
            else -> WORKER
        }
    }
}

enum class SwarmMemberStatus {
    ACTIVE,
    SLEEPING,
    RETIRED,
}

data class SwarmMemberSpec(
    val name: String,
    val role: SwarmRole = SwarmRole.WORKER,
    val brief: String,
    val modelId: String? = null,
)

data class SwarmMember(
    val name: String,
    val role: SwarmRole,
    val brief: String,
    val modelId: String? = null,
    val modelLabel: String? = null,
    val status: SwarmMemberStatus = SwarmMemberStatus.SLEEPING,
    val lastPostId: Int? = null,
    val lastPostPreview: String = "",
    val postCount: Int = 0,
    val lastReadPostId: Int = 0,
    val conversationId: String? = null,
)

data class SwarmPost(
    val id: Int,
    val sender: String,
    val recipients: List<String>,
    val isAllMention: Boolean,
    val body: String,
    val isDoneMarker: Boolean,
    val createdAtMs: Long,
)

data class SwarmSessionState(
    val id: String,
    val conversationId: Uuid,
    val title: String,
    val isLive: Boolean,
    val startedAtMs: Long,
    val finishedAtMs: Long? = null,
    val members: List<SwarmMember> = emptyList(),
    val posts: List<SwarmPost> = emptyList(),
    val bannerDismissed: Boolean = false,
)

data class SwarmModelConfig(
    val orchestratorModelId: Uuid? = null,
    val workerModelId: Uuid? = null,
    val verifierModelId: Uuid? = null,
)
