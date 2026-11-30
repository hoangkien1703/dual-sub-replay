package com.kienhoang.dualsubreplay.data

import android.content.Context

/**
 * What a card shows before it is turned (owner pick 2026-11-10 for lion737's Migaku-style cards,
 * spec docs/specs/2026-11-10-anki-card-picture-and-front.md). Everything else goes on the back.
 * The front is the note type's template, so changing it changes cards sent before too, like
 * Anki's own card types.
 */
internal enum class CardFront(
    val storageValue: String,
) {
    /** The word with its sentence: the card every version made before. */
    WORD_AND_SENTENCE("word_sentence"),
    WORD("word"),

    /** The sentence with the word in bold. */
    SENTENCE("sentence"),

    /** Only the line's sound; until the sound is there, the sentence shows instead. */
    LISTENING("listening"),

    /**
     * The word's meaning with the sentence's translation, in the learner's language: say the word in
     * the language being learned (ansidalia-lansi, Discussion #257, 2026-11-23: "English on the front,
     * German on the back").
     */
    MEANING("meaning"),

    /**
     * The sentence with the word hidden, to fill in (lion737's movie card, Discussion #81,
     * 2026-11-21). The back shows the word in its place.
     */
    FILL_GAP("fill_gap"),
}

internal fun storedCardFront(value: String?): CardFront =
    CardFront.entries.firstOrNull { it.storageValue == value } ?: CardFront.WORD_AND_SENTENCE

/**
 * Where a card carries one of its media (lion737, #81, 2026-11-12): on the front (so also on the
 * back, which shows the front above it), on the back only, or not at all.
 */
internal enum class CardPlace(
    val storageValue: String,
) {
    FRONT("front"),
    BACK("back"),
    OFF("off"),
}

internal fun storedCardPlace(
    value: String?,
    otherwise: CardPlace,
): CardPlace = CardPlace.entries.firstOrNull { it.storageValue == value } ?: otherwise

/**
 * Which sound plays first on a side of the card that has both (lion737, #81, 2026-11-13). Anki
 * plays a side's sounds in the order they appear; the word's voice comes first unless the learner
 * picks the line's sound.
 */
internal enum class CardSoundFirst(
    val storageValue: String,
) {
    WORD("word"),
    SENTENCE("sentence"),
}

internal fun storedCardSoundFirst(value: String?): CardSoundFirst = pickedCardSoundFirst(value) ?: CardSoundFirst.WORD

/** The learner's Play first pick, or null when they never picked one. */
internal fun pickedCardSoundFirst(value: String?): CardSoundFirst? = CardSoundFirst.entries.firstOrNull { it.storageValue == value }

/**
 * Which sound plays first for [front] when the learner picked [picked] (null: never picked). A
 * Listening front starts with the line unless the learner picks the word (lion737, #81, 2026-11-15);
 * every other front starts with the word, as cards always did.
 */
internal fun cardSoundFirstFor(
    front: CardFront,
    picked: CardSoundFirst?,
): CardSoundFirst = picked ?: if (front == CardFront.LISTENING) CardSoundFirst.SENTENCE else CardSoundFirst.WORD

/**
 * Which parts of the back Anki reads aloud (lion737, #81, 2026-11-15, for hands-free review): the meaning
 * in this sentence, the dictionary meaning and the sentence's translation, each in the voice of the
 * meaning's language. By default only the meaning is read, so the back plays the word's meaning and
 * the line (owner pick 2026-11-16, after trying all three on); a saved meaning without the "in
 * sentence (dictionary)" shape counts as both. [NONE] reads nothing, [ALL] every part.
 */
internal data class CardReadAloud(
    val meaningInSentence: Boolean = true,
    val dictionaryMeaning: Boolean = false,
    val translation: Boolean = false,
) {
    val any: Boolean get() = meaningInSentence || dictionaryMeaning || translation

    companion object {
        val NONE = CardReadAloud(meaningInSentence = false)
        val ALL = CardReadAloud(meaningInSentence = true, dictionaryMeaning = true, translation = true)
    }
}

/** Where the word's voice usually goes for [front]: with the word, so on the back when the front hides the word. */
internal fun usualWordSoundPlace(front: CardFront): CardPlace =
    if (front == CardFront.WORD_AND_SENTENCE || front == CardFront.WORD) CardPlace.FRONT else CardPlace.BACK

/**
 * What Send to puts on each card, and where (Settings → Flashcards & Anki): the word's voice, the
 * line's real sound from the video, a picture of the line, and the front.
 */
internal data class CardOptions(
    val wordSound: CardPlace = CardPlace.OFF,
    val sentenceSound: CardPlace = CardPlace.OFF,
    val picture: CardPlace = CardPlace.OFF,
    val front: CardFront = CardFront.WORD_AND_SENTENCE,
    /** The learner's Play first pick; null when never picked (see [cardSoundFirstFor]). */
    val soundFirst: CardSoundFirst? = null,
    /** Where the card shows the word's reading (kana, pinyin, English IPA). */
    val reading: CardPlace = CardPlace.BACK,
    val readAloud: CardReadAloud = CardReadAloud.NONE,
    /** Where the card shows the sentence's translation; a Meaning front always shows it as its question. */
    val translation: CardPlace = CardPlace.BACK,
) {
    val wordAudio: Boolean get() = wordSound != CardPlace.OFF
    val sentenceAudio: Boolean get() = sentenceSound != CardPlace.OFF
    val pictureWanted: Boolean get() = picture != CardPlace.OFF

    /** The note type's template sides; a medium that is off keeps its usual side, as its field stays empty. */
    val sides: CardSides
        get() {
            val first = cardSoundFirstFor(front, soundFirst)
            return CardSides(
                wordSoundFront = if (wordAudio) wordSound == CardPlace.FRONT else null,
                sentenceSoundFront = sentenceSound == CardPlace.FRONT,
                pictureFront = picture == CardPlace.FRONT,
                sentenceFirst = first == CardSoundFirst.SENTENCE && wordAudio && sentenceAudio,
                listeningWordFirst = front == CardFront.LISTENING && first == CardSoundFirst.WORD && wordSound == CardPlace.FRONT,
                reading = reading,
                translation = translation,
            )
        }
}

/**
 * Which media the template shows on the front. [wordSoundFront] null keeps the word's voice where
 * [usualWordSoundPlace] puts it; the line's sound is always on a Listening front. [sentenceFirst]
 * plays the line's sound before the word's on a side with both.
 */
internal data class CardSides(
    val wordSoundFront: Boolean? = null,
    val sentenceSoundFront: Boolean = false,
    val pictureFront: Boolean = false,
    val sentenceFirst: Boolean = false,
    /** A Listening front plays the word's voice before the line (only with the word's voice on the front). */
    val listeningWordFirst: Boolean = false,
    /** Where `{{Reading}}` shows: with the word on the front, after it on the back (the default), or nowhere. */
    val reading: CardPlace = CardPlace.BACK,
    /**
     * Where `{{Translation}}` shows: on the back (the default), on the front as a hint (lion737's Fill the gap
     * card, Discussion #81, 2026-11-29), or nowhere. A Meaning front keeps it on the front.
     */
    val translation: CardPlace = CardPlace.BACK,
)

/** Whether the word's voice is on the front for [front] and [sides]. */
internal fun wordSoundOnFront(
    front: CardFront,
    sides: CardSides,
): Boolean = sides.wordSoundFront ?: (usualWordSoundPlace(front) == CardPlace.FRONT)

/**
 * Whether a side of the card plays the line's sound before the word's: only where both sounds
 * share a side. A Listening front always starts with the line, which is its question.
 */
internal fun sentenceSoundPlaysFirst(
    front: CardFront,
    sides: CardSides,
): Boolean = sides.sentenceFirst && front != CardFront.LISTENING && wordSoundOnFront(front, sides) == sides.sentenceSoundFront

/** One card template of the DualSub Replay audio note type. */
internal data class AnkiCardTemplate(
    val question: String,
    val answer: String,
)

private const val WORD_HTML = "<div class=word>{{Word}}</div>"
private const val SENTENCE_HTML = "<div class=sentence>{{Sentence}}</div>"

/** The note type's CSS can't change once AnkiDroid made it, so the sentence front sizes itself. */
private const val SENTENCE_FRONT_HTML = "<div class=sentence style=\"font-size:26px\">{{Sentence}}</div>"
private const val READING_HTML = "<div class=reading>{{Reading}}</div>"

/** A Meaning front: the meaning big, as the question. */
private const val MEANING_FRONT_HTML = "<div class=meaning style=\"font-size:24px\">{{Meaning}}</div>"

/**
 * A Fill the gap front: the sentence with its bold word (the tapped word, see `ankiSentenceHtml`)
 * kept in place but not drawn, over a line, so the gap is as long as the word.
 */
private const val GAP_FRONT_HTML =
    "<div class=\"sentence gap\" style=\"font-size:26px\">{{Sentence}}</div>" +
        "<style>.gap b{-webkit-text-fill-color:transparent;border-bottom:2px solid}</style>"

/** The back shows the front above it: this draws the hidden word there again. */
private const val GAP_REVEAL_HTML = "<style>.gap b{-webkit-text-fill-color:inherit!important;border-bottom:0!important}</style>"
private const val MEANING_HTML = "<div class=meaning>{{Meaning}}</div>"
private const val TRANSLATION_HTML = "<div class=translation>{{Translation}}</div>"
private const val SOURCE_HTML = "<div class=source>{{Source}}</div>"
private const val WORD_AUDIO = "{{Word audio}}"
private const val SENTENCE_AUDIO = "{{Sentence audio}}"
private const val BACK_START = "{{FrontSide}}<hr id=answer>"

/** The front plays the word's sound, the back the sentence's. */
internal const val ANKI_QUESTION_FORMAT = WORD_HTML + SENTENCE_HTML + WORD_AUDIO
internal const val ANKI_ANSWER_FORMAT = BACK_START + READING_HTML + MEANING_HTML + TRANSLATION_HTML + SENTENCE_AUDIO + SOURCE_HTML

/**
 * The picture on the front: the Source field holds the picture and the video link, so the front
 * hides the link and the back's Source hides the picture (the back shows the front above it).
 */
private const val PICTURE_FRONT_HTML = "<div class=\"source pf\">{{Source}}</div><style>.pf a,.pf br{display:none}</style>"
private const val SOURCE_LINK_HTML = "<div class=\"source sl\">{{Source}}</div><style>.sl img,.sl br{display:none}</style>"

/**
 * The card template for [front], with [sides] saying which media show on the front. The picture is
 * in the Source field, so without [CardSides.pictureFront] it is on the back of every card.
 */
internal fun ankiCardTemplate(
    front: CardFront,
    sides: CardSides = CardSides(),
): AnkiCardTemplate {
    val wordFront = wordSoundOnFront(front, sides)
    val sentenceFront = sides.sentenceSoundFront || front == CardFront.LISTENING
    // With the line's sound first, the word's voice moves to just after it on their shared side.
    val sentenceFirst = sentenceSoundPlaysFirst(front, sides)
    val wordSound = { onFront: Boolean -> if (wordFront == onFront && !sentenceFirst) WORD_AUDIO else "" }
    val sentenceSound = { onFront: Boolean ->
        when {
            sentenceFront != onFront -> ""
            sentenceFirst -> SENTENCE_AUDIO + WORD_AUDIO
            else -> SENTENCE_AUDIO
        }
    }
    val picture = if (sides.pictureFront) PICTURE_FRONT_HTML else ""
    val source = if (sides.pictureFront) SOURCE_LINK_HTML else SOURCE_HTML
    // The reading goes on the front only where the front shows the word.
    val readingFront = sides.reading == CardPlace.FRONT && readingCanBeOnFront(front)
    val frontWord = WORD_HTML + if (readingFront) READING_HTML else ""
    val readingBack = sides.reading != CardPlace.OFF && !readingFront
    val details = (if (readingBack) READING_HTML else "") + MEANING_HTML
    // On the front, the translation is the last thing (under the picture and the sounds), so its read-aloud voice plays
    // after the sentence and the word (lion737, Discussion #81). The back shows the front above it, so not again.
    val translationFront = if (sides.translation == CardPlace.FRONT) TRANSLATION_HTML else ""
    val translationBack = if (sides.translation == CardPlace.BACK) TRANSLATION_HTML else ""
    return when (front) {
        CardFront.WORD_AND_SENTENCE ->
            AnkiCardTemplate(
                frontWord + SENTENCE_HTML + picture + wordSound(true) + sentenceSound(true) + translationFront,
                BACK_START + wordSound(false) + details + translationBack + sentenceSound(false) + source,
            )
        CardFront.WORD ->
            AnkiCardTemplate(
                frontWord + picture + wordSound(true) + sentenceSound(true) + translationFront,
                BACK_START + wordSound(false) + details + SENTENCE_HTML + translationBack + sentenceSound(false) + source,
            )
        CardFront.SENTENCE ->
            AnkiCardTemplate(
                SENTENCE_FRONT_HTML + picture + wordSound(true) + sentenceSound(true) + translationFront,
                BACK_START + WORD_HTML + wordSound(false) + details + translationBack + sentenceSound(false) + source,
            )
        CardFront.LISTENING ->
            AnkiCardTemplate(
                if (sides.listeningWordFirst) {
                    "$WORD_AUDIO$SENTENCE_AUDIO{{^Sentence audio}}$SENTENCE_HTML{{/Sentence audio}}" + picture + translationFront
                } else {
                    "$SENTENCE_AUDIO{{^Sentence audio}}$SENTENCE_HTML{{/Sentence audio}}" + picture + wordSound(true) + translationFront
                },
                BACK_START + "{{#Sentence audio}}$SENTENCE_HTML{{/Sentence audio}}" +
                    WORD_HTML + wordSound(false) + details + translationBack + source,
            )
        CardFront.MEANING ->
            AnkiCardTemplate(
                // A word saved without a meaning shows itself, so Anki never makes an empty card.
                MEANING_FRONT_HTML + "{{^Meaning}}$WORD_HTML{{/Meaning}}" + TRANSLATION_HTML + picture + wordSound(true) +
                    sentenceSound(true),
                BACK_START + WORD_HTML + wordSound(false) + (if (readingBack) READING_HTML else "") + SENTENCE_HTML +
                    sentenceSound(false) + source,
            )
        CardFront.FILL_GAP ->
            AnkiCardTemplate(
                GAP_FRONT_HTML + picture + wordSound(true) + sentenceSound(true) + translationFront,
                BACK_START + GAP_REVEAL_HTML + WORD_HTML + wordSound(false) + details + translationBack + sentenceSound(false) + source,
            )
    }
}

/**
 * What a note type's template was last set to: the front's storage value, then [FRONT_SOUND_SUFFIX]
 * for the line's sound on the front, a suffix for the word's voice away from its usual side, and
 * [PICTURE_FRONT_SUFFIX] for the picture on the front. Keys stored before the places existed
 * ("word", "word+sound") still name the same template.
 */
internal fun cardTemplateKey(
    front: CardFront,
    sides: CardSides = CardSides(),
): String {
    val usualWordFront = usualWordSoundPlace(front) == CardPlace.FRONT
    val word =
        when (sides.wordSoundFront) {
            null, usualWordFront -> ""
            true -> WORD_FRONT_SUFFIX
            false -> WORD_BACK_SUFFIX
        }
    val sound = if (sides.sentenceSoundFront && front != CardFront.LISTENING) FRONT_SOUND_SUFFIX else ""
    val picture = if (sides.pictureFront) PICTURE_FRONT_SUFFIX else ""
    val order =
        when {
            sentenceSoundPlaysFirst(front, sides) -> SENTENCE_FIRST_SUFFIX
            front == CardFront.LISTENING && sides.listeningWordFirst && wordSoundOnFront(front, sides) -> WORD_FIRST_SUFFIX
            else -> ""
        }
    val reading =
        when (sides.reading) {
            CardPlace.FRONT -> if (readingCanBeOnFront(front)) READING_FRONT_SUFFIX else ""
            CardPlace.BACK -> ""
            CardPlace.OFF -> READING_OFF_SUFFIX
        }
    val translation =
        when {
            front == CardFront.MEANING || sides.translation == CardPlace.BACK -> ""
            sides.translation == CardPlace.FRONT -> TRANSLATION_FRONT_SUFFIX
            else -> TRANSLATION_OFF_SUFFIX
        }
    return front.storageValue + sound + word + picture + order + reading + translation
}

/** Whether [front] shows the word, so its reading can go with it. */
internal fun readingCanBeOnFront(front: CardFront): Boolean = front == CardFront.WORD_AND_SENTENCE || front == CardFront.WORD

private const val FRONT_SOUND_SUFFIX = "+sound"
private const val WORD_FRONT_SUFFIX = "+wordfront"
private const val WORD_BACK_SUFFIX = "+wordback"
private const val PICTURE_FRONT_SUFFIX = "+picture"
private const val SENTENCE_FIRST_SUFFIX = "+sentencefirst"
private const val WORD_FIRST_SUFFIX = "+wordfirst"
private const val READING_FRONT_SUFFIX = "+readingfront"
private const val READING_OFF_SUFFIX = "+readingoff"

// "+translationfront" (v1.9.30) put it above the picture; the new key updates those note types once.
private const val TRANSLATION_FRONT_SUFFIX = "+translationlast"
private const val TRANSLATION_OFF_SUFFIX = "+translationoff"

/**
 * Whether the note type's template has to change: it was last set to [applied] (null: never by this
 * version, so the old fixed word-and-sentence front). A template the learner edited in Anki is left
 * alone until they pick another front or move a sound or the picture.
 */
internal fun cardFrontNeedsUpdate(
    applied: String?,
    wanted: CardFront,
    sides: CardSides = CardSides(),
): Boolean = (applied ?: CardFront.WORD_AND_SENTENCE.storageValue) != cardTemplateKey(wanted, sides)

/** The field text that shows the media file [name] as a picture; empty for a name that isn't a plain file. */
internal fun ankiPicture(name: String?): String {
    val clean = name?.trim()?.removePrefix("/").orEmpty()
    if (clean.isEmpty() || clean.any { it in "[]/\\\"'<>&" || it.isISOControl() || it.isWhitespace() }) return ""
    return "<img src=\"$clean\" style=\"max-width:100%;max-height:50vh;border-radius:8px\">"
}

/** The card front last set on each note type, so the template changes only when the pick does. */
internal interface CardFrontMemory {
    fun applied(noteType: String): String?

    fun remember(
        noteType: String,
        front: CardFront,
        sides: CardSides = CardSides(),
    )
}

internal class InMemoryCardFronts : CardFrontMemory {
    private val fronts = HashMap<String, String>()

    override fun applied(noteType: String): String? = fronts[noteType]

    override fun remember(
        noteType: String,
        front: CardFront,
        sides: CardSides,
    ) {
        fronts[noteType] = cardTemplateKey(front, sides)
    }
}

internal class PreferenceCardFronts(
    context: Context,
    name: String,
) : CardFrontMemory {
    private val preferences = context.applicationContext.getSharedPreferences(name, 0)

    override fun applied(noteType: String): String? = preferences.getString(noteType, null)

    override fun remember(
        noteType: String,
        front: CardFront,
        sides: CardSides,
    ) {
        preferences.edit().putString(noteType, cardTemplateKey(front, sides)).apply()
    }
}
