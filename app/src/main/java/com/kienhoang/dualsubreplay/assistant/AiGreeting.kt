package com.kienhoang.dualsubreplay.assistant

import java.util.Locale

/** Whole messages that only greet, thank or agree, in the app's languages and the ones people learn most. */
private val GREETINGS =
    """
    hi, hii, hello, hey, hi there, hello there, hey there, yo, good morning, good afternoon,
    good evening, good night, how are you, hi how are you, hello how are you,
    thanks, thank you, thank you so much, ok, okay, bye,
    xin chào, chào, chào bạn, alo, cảm ơn, cảm ơn bạn, cám ơn, tạm biệt,
    こんにちは, こんばんは, おはよう, おはようございます, やあ, もしもし, ありがとう, ありがとうございます,
    你好, 您好, 嗨, 早上好, 晚上好, 谢谢, 謝謝, 早安, 哈囉,
    안녕, 안녕하세요, 감사합니다, 고마워, 고마워요,
    hola, buenos días, buenas, buenas tardes, buenas noches, gracias, muchas gracias,
    olá, oi, bom dia, boa tarde, boa noite, obrigado, obrigada,
    bonjour, salut, bonsoir, coucou, merci, merci beaucoup,
    hallo, guten tag, guten morgen, guten abend, danke, danke schön,
    ciao, buongiorno, buonasera, grazie,
    привет, здравствуйте, добрый день, спасибо,
    halo, hai, selamat pagi, selamat siang, selamat malam, terima kasih,
    สวัสดี, สวัสดีครับ, สวัสดีค่ะ, ขอบคุณ, नमस्ते, धन्यवाद, مرحبا, السلام عليكم, شكرا,
    """.split(',', '\n').map(String::trim).filterTo(HashSet(), String::isNotEmpty)

private val NOT_WORDS = Regex("[^\\p{L}\\p{M}]+")

/** True when [text] is only a greeting or a thank you, whatever its punctuation, emoji and capitals. */
internal fun isAiGreeting(text: String): Boolean = text.lowercase(Locale.ROOT).replace(NOT_WORDS, " ").trim() in GREETINGS

/** True when the chat's last question was only a greeting, so its answer has nothing to explain or give examples of. */
internal fun answersAiGreeting(messages: List<AiChatMessage>): Boolean =
    messages.lastOrNull { it.role == AiRole.USER }?.let {
        it.context == null && it.attachments.isEmpty() && isAiGreeting(it.text)
    } == true
