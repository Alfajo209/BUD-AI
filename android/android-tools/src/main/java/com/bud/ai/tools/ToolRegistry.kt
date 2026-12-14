package com.bud.ai.tools

import java.time.LocalDateTime
import java.time.format.DateTimeParseException

sealed interface Validation {
    data class Valid(val tool: Tool, val args: ToolArgs) : Validation
    data class Invalid(val reason: String) : Validation
}

/** All tools BUD can use. Requests naming anything else are rejected. */
class ToolRegistry(tools: List<Tool>) {

    private val byName: Map<String, Tool> = tools.associateBy { it.spec.name }

    init {
        require(byName.size == tools.size) { "Duplicate tool names" }
    }

    val tools: List<Tool> get() = byName.values.toList()

    fun tool(name: String): Tool? = byName[name]

    /** Tools this phone can actually run, for help text and the Capabilities screen. */
    fun available(): List<Tool> = byName.values.filter { it.isAvailable() }

    /**
     * Checks a request against the tool's declared parameters: tool exists, no unknown or missing
     * arguments, every value has the right type. Returns normalised arguments (trimmed, choices lower-case).
     */
    fun validate(call: ToolCall): Validation {
        val tool = byName[call.tool] ?: return Validation.Invalid("unknown tool \"${call.tool}\"")
        val spec = tool.spec
        val known = spec.params.associateBy { it.name }
        call.args.keys.firstOrNull { it !in known }?.let {
            return Validation.Invalid("\"${spec.name}\" has no argument \"$it\"")
        }
        val out = LinkedHashMap<String, String>()
        for (p in spec.params) {
            val raw = call.args[p.name]?.trim()
            if (raw.isNullOrEmpty()) {
                if (p.required) return Validation.Invalid("\"${spec.name}\" needs \"${p.name}\"")
                continue
            }
            out[p.name] = when (val t = p.type) {
                ParamType.Text -> {
                    if (raw.length > MAX_TEXT) return Validation.Invalid("\"${p.name}\" is too long")
                    raw
                }
                is ParamType.Integer -> {
                    val n = raw.toIntOrNull() ?: return Validation.Invalid("\"${p.name}\" must be a whole number")
                    if (n !in t.min..t.max) return Validation.Invalid("\"${p.name}\" must be between ${t.min} and ${t.max}")
                    n.toString()
                }
                is ParamType.Choice -> {
                    val v = raw.lowercase()
                    if (v !in t.values) return Validation.Invalid("\"${p.name}\" must be one of ${t.values.joinToString()}")
                    v
                }
                ParamType.DateTime -> try {
                    LocalDateTime.parse(raw).toString()
                } catch (e: DateTimeParseException) {
                    return Validation.Invalid("\"${p.name}\" must be a date-time like 2026-12-15T18:30")
                }
            }
        }
        return Validation.Valid(tool, ToolArgs(out))
    }

    companion object {
        const val MAX_TEXT = 1000
    }
}
