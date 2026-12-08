package com.kienhoang.dualsubreplay.ui

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CommentGifScriptsTest {
    private val script = WEB_COMMENT_GIFS_SCRIPT

    @Test
    fun theScriptRunsOnlyOnYouTubeAndOnce() {
        assertTrue(script.contains("window.location.protocol !== 'https:'"))
        assertTrue(script.contains("host.endsWith('.youtube.com')"))
        assertTrue(script.contains("if (window[key]) return true;"))
        assertTrue(script.contains("const key = '$COMMENT_GIFS_STATE_KEY';"))
    }

    @Test
    fun itOnlyReadsAnUnchangedCopyOfTheCommentReplies() {
        assertTrue(script.contains("url.pathname === '/youtubei/v1/next'"))
        // The page's request goes out unchanged; only a clone of the reply is read.
        assertTrue(script.contains("return open.apply(this, arguments);"))
        assertTrue(script.contains("return send.apply(this, arguments);"))
        assertTrue(script.contains("const reply = pageFetch.apply(window, arguments);"))
        assertTrue(script.contains("response.clone().text()"))
        assertTrue(script.contains("return reply;"))
        // A reply without a GIF is not even parsed.
        assertTrue(script.contains("text.indexOf('commentImageAttachmentViewModel') < 0) return;"))
        listOf("fetch(", "preventDefault", ".click()", "sendMessage", "postMessage", "innerHTML").forEach {
            assertFalse(it, script.contains(it))
        }
    }

    @Test
    fun picturesComeOnlyFromYouTubesImageHostsOverHttps() {
        assertTrue(script.contains("if (url.protocol !== 'https:') return null;"))
        assertTrue(script.contains("urlHost === 'ytimg.com' || urlHost.endsWith('.ytimg.com')"))
        assertTrue(script.contains("urlHost.endsWith('.ggpht.com')"))
        assertTrue(script.contains("urlHost.endsWith('.googleusercontent.com')"))
    }

    @Test
    fun itKeepsYouTubesTextWhenThePictureFails() {
        assertTrue(script.contains("image.addEventListener('error'"))
        assertTrue(script.contains("element.removeAttribute('$COMMENT_GIF_MESSAGE_ATTRIBUTE');"))
        assertTrue(script.contains("while (state.gifs.length > $MAX_COMMENT_GIFS)"))
    }
}
