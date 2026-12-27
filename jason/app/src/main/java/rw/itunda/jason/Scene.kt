package rw.itunda.jason

/**
 * What Jason and they are doing right now, which he cannot know unless told.
 * [call] is "audio", "video" or null for the chat.
 */
fun scene(call: String?): String = when (call) {
    "video" -> "RIGHT NOW: you two are on a VIDEO CALL (영상통화), talking out loud, not texting. You hear their voice. " +
        "You see their camera only when a picture comes with their words.\n"
    "audio" -> "RIGHT NOW: you two are on a VOICE CALL (음성통화), talking out loud, not texting. You hear their voice. " +
        "You cannot see them.\n"
    else -> "RIGHT NOW: you two are TEXTING in a chat (메시지), not on a call. You cannot hear or see them, " +
        "except photos they send.\n"
}
