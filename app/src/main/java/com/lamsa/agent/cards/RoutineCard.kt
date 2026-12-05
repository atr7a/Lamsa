package com.lamsa.agent.cards

import com.lamsa.agent.routine.Routine
import com.lamsa.agent.routine.RoutineJson
import com.lamsa.agent.routine.RoutineParse
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonObject

/**
 * found there; [permission] is the first runtime permission the routine still needs, shown as the generic
 */
@Serializable
@SerialName("routine")
data class RoutineCard(
    val routine: JsonObject,
    @SerialName("place_from") val placeFrom: String? = null,
    @SerialName("place_address") val placeAddress: String? = null,
    val permission: PermissionCard? = null,
) : CardSpec {
    override fun validate(): String? = (RoutineJson.parse(routine, fromModel = true) as? RoutineParse.Error)?.reason

    /** The routine to save, or null for a stored card that no longer reads. */
    fun parsed(): Routine? = (RoutineJson.parse(routine, fromModel = true) as? RoutineParse.Ok)?.routine?.copy(cardKey = key)

    /** Identifies what was saved from this card ("저장됨"). */
    val key: String get() = "card-" + Integer.toHexString(routine.toString().hashCode())
}
