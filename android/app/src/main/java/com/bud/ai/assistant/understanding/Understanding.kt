package com.bud.ai.assistant.understanding

import com.bud.ai.data.server.ServerAnswer
import com.bud.ai.data.server.ServerPlanning
import java.time.LocalDateTime
import java.util.UUID

/** Who understood a request. Shown under the reply so the user always knows. */
enum class PlanSource(val label: String) {
    RULES("On-phone rules"),
    SERVER("BUD model · your server"),
}

data class Understood(val plan: Plan, val source: PlanSource, val note: String? = null)

/** Turns words into a [Plan]. Every plan still goes through the tool validation + permission layer. */
fun interface Understanding {
    suspend fun understand(input: String): Understood
}

class RuleUnderstanding(private val rules: RulePlanner) : Understanding {
    override suspend fun understand(input: String) = Understood(rules.plan(input), PlanSource.RULES)
}

/**
 * Phase 8 routing. When the phone is paired with BUD's own server, the BUD model understands the request;
 * if the server is unreachable, slow, or its answer fails validation, the on-phone rules take over and the
 * reply says so. The model is trained on single requests, so multi-step requests, greetings and help stay
 * on the phone.
 */
class RoutedUnderstanding(
    private val rules: RulePlanner,
    private val server: suspend () -> ServerPlanning?,
    private val now: () -> LocalDateTime = LocalDateTime::now,
    private val newId: () -> String = { UUID.randomUUID().toString() },
) : Understanding {

    override suspend fun understand(input: String): Understood {
        val local = rules.plan(input)
        val client = server() ?: return Understood(local, PlanSource.RULES)
        if (local is Plan.MultiStep || local == Plan.Greeting || local == Plan.Help) return Understood(local, PlanSource.RULES)
        return when (val answer = client.plan(input, now(), newId())) {
            is ServerAnswer.Tool -> Understood(Plan.UseTool(answer.call), PlanSource.SERVER)
            is ServerAnswer.Reply -> Understood(Plan.Clarify(answer.text), PlanSource.SERVER)
            is ServerAnswer.Invalid -> Understood(local, PlanSource.RULES, "The server's answer failed validation, so the phone handled it")
            is ServerAnswer.Unavailable -> Understood(local, PlanSource.RULES, "Server unavailable (${answer.reason}), so the phone handled it")
        }
    }
}
