package net

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/**
 * Wire protocol between the agent (client) and the pet (server).
 *
 * Every message is JSON with a `type` discriminator. We use kotlinx.serialization
 * polymorphism over sealed hierarchies so decoding is total: an unknown `type`
 * throws a serialization exception the caller catches and logs (see [PetJson]),
 * rather than silently producing a wrong object.
 */

/** Agent -> Pet. Things the agent tells the pet to react to. */
@Serializable
sealed interface AgentEvent {
    @Serializable
    @SerialName("task_started")
    data class TaskStarted(val id: String, val message: String? = null) : AgentEvent

    @Serializable
    @SerialName("task_progress")
    data class TaskProgress(val id: String, val message: String? = null) : AgentEvent

    @Serializable
    @SerialName("task_done")
    data class TaskDone(val id: String, val message: String? = null) : AgentEvent

    @Serializable
    @SerialName("task_error")
    data class TaskError(val id: String, val message: String? = null) : AgentEvent

    @Serializable
    @SerialName("permission_request")
    data class PermissionRequest(val requestId: String, val message: String) : AgentEvent
}

/** Pet -> Agent. The only thing the pet sends back today: permission decisions. */
@Serializable
sealed interface PetMessage {
    @Serializable
    @SerialName("permission_response")
    data class PermissionResponse(val requestId: String, val granted: Boolean) : PetMessage
}

/**
 * Shared JSON configured with the discriminator and lenient enough to survive
 * additive protocol evolution (unknown keys ignored), but strict on `type`.
 */
val PetJson: Json = Json {
    classDiscriminator = "type"
    ignoreUnknownKeys = true
    encodeDefaults = true
}
