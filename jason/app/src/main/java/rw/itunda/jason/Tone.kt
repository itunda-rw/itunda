package rw.itunda.jason

/**
 * What the ears noticed besides the words, from SenseVoice's tags such as "<|SAD|>" or
 * "<|Laughter|>". Null when there is nothing worth mentioning. It is a guess, and worded as one.
 */
fun toneOf(emotion: String, event: String): String? = when {
    "laughter" in event.lowercase() -> "laughing"
    "cry" in event.lowercase() -> "crying"
    "cough" in event.lowercase() -> "coughing"
    "happy" in emotion.lowercase() -> "happy"
    "sad" in emotion.lowercase() -> "sad"
    "angry" in emotion.lowercase() -> "upset"
    else -> null
}

/** Put before their words, so he can take it into account without reading too much into it. */
fun toneNote(tone: String): String =
    "(By the sound of their voice they may be $tone. This is a guess: mention it only if it fits what they say.)\n"
