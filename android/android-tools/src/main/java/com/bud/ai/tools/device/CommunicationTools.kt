package com.bud.ai.tools.device

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.ContactsContract.CommonDataKinds.Phone
import android.telephony.TelephonyManager
import com.bud.ai.tools.ChoiceOption
import com.bud.ai.tools.ConfirmationText
import com.bud.ai.tools.Outcome
import com.bud.ai.tools.ParamSpec
import com.bud.ai.tools.ParamType
import com.bud.ai.tools.PhoneNumbers
import com.bud.ai.tools.Resolution
import com.bud.ai.tools.Risk
import com.bud.ai.tools.Tool
import com.bud.ai.tools.ToolArgs
import com.bud.ai.tools.ToolCall
import com.bud.ai.tools.ToolCategory
import com.bud.ai.tools.ToolException
import com.bud.ai.tools.ToolResult
import com.bud.ai.tools.ToolSpec
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

data class ContactPhone(val name: String, val number: String, val type: String)

/** Looks names up in the phone's contacts. Reads only the rows matching the searched name; stores nothing. */
class ContactLookup(context: Context) {
    private val app = context.applicationContext

    fun hasPermission(): Boolean =
        app.checkSelfPermission(Manifest.permission.READ_CONTACTS) == PackageManager.PERMISSION_GRANTED

    suspend fun find(name: String): List<ContactPhone> = withContext(Dispatchers.IO) {
        val uri = Uri.withAppendedPath(Phone.CONTENT_FILTER_URI, Uri.encode(name))
        val projection = arrayOf(Phone.DISPLAY_NAME, Phone.NUMBER, Phone.TYPE, Phone.LABEL)
        val out = ArrayList<ContactPhone>()
        app.contentResolver.query(uri, projection, null, null, Phone.DISPLAY_NAME)?.use { c ->
            while (c.moveToNext() && out.size < 40) {
                val display = c.getString(0) ?: continue
                val number = c.getString(1) ?: continue
                val type = Phone.getTypeLabel(app.resources, c.getInt(2), c.getString(3)).toString()
                out += ContactPhone(display, number, type)
            }
        }
        // The same number is often stored twice (with and without country code).
        out.distinctBy { it.name.lowercase() to it.number.filter(Char::isDigit).takeLast(10) }
    }
}

/** Shared by calls and messages: turns "Mom" or "98765 43210" into one number, or asks. */
internal class RecipientResolver(private val contacts: ContactLookup) {

    sealed interface Result {
        data class Found(val number: String, val name: String?) : Result
        data class Stop(val result: ToolResult) : Result
    }

    suspend fun resolve(args: ToolArgs, call: (number: String, name: String) -> ToolCall, retry: ToolCall): Result {
        val recipient = args.text("recipient")
        if (PhoneNumbers.looksLikeNumber(recipient)) {
            return Result.Found(PhoneNumbers.dialable(recipient), args.textOrNull("name"))
        }
        if (!contacts.hasPermission()) {
            return Result.Stop(
                ToolResult.NeedsPermission(
                    permission = Manifest.permission.READ_CONTACTS,
                    label = "Contacts",
                    reason = "To find \"$recipient\" I need to look in your contacts. BUD only searches for the name " +
                        "you said, on this phone, and keeps nothing.",
                    call = retry,
                ),
            )
        }
        val found = contacts.find(recipient)
        val exact = found.filter { it.name.equals(recipient, ignoreCase = true) }
        val candidates = exact.ifEmpty { found }
        return when {
            candidates.isEmpty() -> Result.Stop(
                ToolResult.Failed("I couldn't find \"$recipient\" in your contacts. Try the full name, or say the number.", retryable = false),
            )
            candidates.size == 1 -> Result.Found(PhoneNumbers.dialable(candidates[0].number), candidates[0].name)
            else -> Result.Stop(
                ToolResult.NeedsChoice(
                    "I found ${candidates.size} matches for \"$recipient\". Which one?",
                    candidates.take(6).map { c ->
                        ChoiceOption(c.name, "${c.type} · ${c.number}", call(PhoneNumbers.dialable(c.number), c.name))
                    },
                ),
            )
        }
    }
}

private fun who(name: String?, number: String) = if (name.isNullOrBlank()) number else "$name ($number)"

/**
 * Opens the dialer with the number filled in. Android's dialer is the confirmation step:
 * nothing is called until you press the call button, so BUD needs no phone-call permission.
 */
class PrepareCallTool(context: Context, contacts: ContactLookup) : Tool {

    private val launcher = Launcher(context)
    private val recipients = RecipientResolver(contacts)

    override val spec = ToolSpec(
        name = NAME,
        title = "Prepare a call",
        category = ToolCategory.COMMUNICATION,
        description = "Finds a contact or number and opens your dialer with it. You press Call yourself.",
        params = listOf(
            ParamSpec("recipient", ParamType.Text, "Contact name or phone number"),
            ParamSpec("name", ParamType.Text, "Display name, when the recipient is a number", required = false),
        ),
        risk = Risk.SAFE,
        examples = listOf("Call Mom", "Dial 98765 43210"),
        opensScreen = true,
    )

    override fun label(args: ToolArgs) = "Preparing a call to ${args.textOrNull("name") ?: args.text("recipient")}"

    override suspend fun resolve(args: ToolArgs): Resolution {
        val retry = ToolCall(NAME, args.values)
        return when (val r = recipients.resolve(args, { n, name -> ToolCall(NAME, mapOf("recipient" to n, "name" to name)) }, retry)) {
            is RecipientResolver.Result.Stop -> Resolution.Stop(r.result)
            is RecipientResolver.Result.Found -> Resolution.Ready(
                buildMap {
                    put("recipient", r.number)
                    r.name?.let { put("name", it) }
                },
            )
        }
    }

    override suspend fun execute(args: ToolArgs): ToolResult {
        val number = args.text("recipient")
        launcher.start(Intent(Intent.ACTION_DIAL, Uri.fromParts("tel", number, null)), "the dialer")
        return ToolResult.Done(
            "Your dialer is ready with ${who(args.textOrNull("name"), number)}. Press the call button to call.",
            Outcome.HANDED_OFF,
        )
    }

    companion object {
        const val NAME = "prepare_call"
    }
}

/**
 * Prepares an SMS or WhatsApp message. Needs your confirmation first, then opens the app with the
 * message filled in; you press Send there. BUD never sends messages on its own.
 */
class PrepareMessageTool(context: Context, contacts: ContactLookup) : Tool {

    private val launcher = Launcher(context)
    private val pm = launcher.app.packageManager
    private val telephony = launcher.app.getSystemService(TelephonyManager::class.java)
    private val recipients = RecipientResolver(contacts)

    override val spec = ToolSpec(
        name = NAME,
        title = "Prepare a message",
        category = ToolCategory.COMMUNICATION,
        description = "Writes an SMS or WhatsApp message to a contact or number. BUD asks you first, then opens " +
            "the app with the message ready; you press Send.",
        params = listOf(
            ParamSpec("recipient", ParamType.Text, "Contact name or phone number"),
            ParamSpec("message", ParamType.Text, "The message text"),
            ParamSpec("app", ParamType.Choice(listOf("sms", "whatsapp")), "SMS (default) or WhatsApp", required = false),
            ParamSpec("name", ParamType.Text, "Display name, when the recipient is a number", required = false),
        ),
        risk = Risk.CONFIRM,
        examples = listOf("Text Mom saying I'm on my way", "Send a WhatsApp message to Ravi saying see you at 6"),
        opensScreen = true,
    )

    private fun whatsAppPackage(): String? = WHATSAPP_PACKAGES.firstOrNull {
        try {
            pm.getPackageInfo(it, 0)
            true
        } catch (e: PackageManager.NameNotFoundException) {
            false
        }
    }

    private fun isWhatsApp(args: ToolArgs) = args.textOrNull("app") == "whatsapp"

    override fun label(args: ToolArgs) =
        "Preparing ${if (isWhatsApp(args)) "a WhatsApp message" else "a text"} to ${args.textOrNull("name") ?: args.text("recipient")}"

    override suspend fun resolve(args: ToolArgs): Resolution {
        if (isWhatsApp(args) && whatsAppPackage() == null) {
            return Resolution.Stop(
                ToolResult.Failed("WhatsApp isn't installed on this phone. I can prepare a text message instead.", retryable = false),
            )
        }
        val base = args.values - "name" - "recipient"
        val retry = ToolCall(NAME, args.values)
        val r = recipients.resolve(args, { n, name -> ToolCall(NAME, base + mapOf("recipient" to n, "name" to name)) }, retry)
        val found = when (r) {
            is RecipientResolver.Result.Stop -> return Resolution.Stop(r.result)
            is RecipientResolver.Result.Found -> r
        }
        if (isWhatsApp(args) && PhoneNumbers.international(found.number, countryCode()) == null) {
            return Resolution.Stop(
                ToolResult.Failed(
                    "For WhatsApp I need ${who(found.name, found.number)}'s number with its country code, like +91 98765 43210.",
                    retryable = false,
                ),
            )
        }
        return Resolution.Ready(
            buildMap {
                putAll(base)
                put("recipient", found.number)
                found.name?.let { put("name", it) }
            },
        )
    }

    override fun confirmation(args: ToolArgs): ConfirmationText {
        val whatsapp = isWhatsApp(args)
        val appName = if (whatsapp) "WhatsApp" else "Messages"
        val to = who(args.textOrNull("name"), args.text("recipient"))
        return ConfirmationText(
            title = if (whatsapp) "WhatsApp message" else "Text message",
            prompt = "Here's your message to ${args.textOrNull("name") ?: args.text("recipient")}. " +
                "Shall I open $appName with it? You'll press Send yourself.",
            details = listOf("To" to to, "Message" to args.text("message"), "App" to appName),
            confirmLabel = "Open $appName",
        )
    }

    override suspend fun execute(args: ToolArgs): ToolResult {
        val number = args.text("recipient")
        val text = args.text("message")
        val name = args.textOrNull("name") ?: number
        if (isWhatsApp(args)) {
            val pkg = whatsAppPackage() ?: throw ToolException("WhatsApp isn't installed on this phone.")
            val intl = PhoneNumbers.international(number, countryCode())
                ?: throw ToolException("For WhatsApp I need the number with its country code.")
            val uri = Uri.parse("https://api.whatsapp.com/send?phone=$intl&text=${Uri.encode(text)}")
            launcher.start(Intent(Intent.ACTION_VIEW, uri).setPackage(pkg), "WhatsApp")
            return ToolResult.Done("WhatsApp is open with your message to $name. Check it and tap Send.", Outcome.HANDED_OFF)
        }
        val intent = Intent(Intent.ACTION_SENDTO, Uri.parse("smsto:" + Uri.encode(number))).putExtra("sms_body", text)
        launcher.start(intent, "your messaging app")
        return ToolResult.Done("Your messaging app is open with the text to $name. Check it and tap Send.", Outcome.HANDED_OFF)
    }

    private fun countryCode(): String? =
        PhoneNumbers.callingCode(telephony?.simCountryIso?.takeIf { it.isNotBlank() } ?: telephony?.networkCountryIso)

    companion object {
        const val NAME = "prepare_message"
        private val WHATSAPP_PACKAGES = listOf("com.whatsapp", "com.whatsapp.w4b")
    }
}
