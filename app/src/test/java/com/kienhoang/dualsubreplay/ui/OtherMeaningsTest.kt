package com.kienhoang.dualsubreplay.ui

import org.junit.Assert.assertEquals
import org.junit.Test

class OtherMeaningsTest {
    @Test fun theMeaningAlreadyShownAndTheWordItselfAreLeftOut() {
        assertEquals(listOf("üzərində", "artıq"), otherMeaningsBeside(listOf("bitdi", "üzərində", "artıq"), "over", listOf("Bitdi.")))
        assertEquals(listOf("sahil"), otherMeaningsBeside(listOf("Bank", "sahil"), "bank", listOf("ngân hàng")))
        // With Meaning in this sentence (AI) on, its meaning is on screen too.
        assertEquals(listOf("artıq"), otherMeaningsBeside(listOf("bitdi", "üzərində", "artıq"), "over", listOf("bitdi", "üzərində")))
    }

    @Test fun atMostThreeShow() {
        assertEquals(listOf("b", "c", "d"), otherMeaningsBeside(listOf("a", "b", "B", "c", "d", "e"), "word", listOf("a")))
    }

    @Test fun aWordWithOneMeaningShowsNoLine() {
        assertEquals(emptyList<String>(), otherMeaningsBeside(listOf("acı"), "bitter", listOf("acı")))
    }
}
