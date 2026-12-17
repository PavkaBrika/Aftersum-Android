package com.breckneck.debtbook.debt

import org.junit.Assert.assertEquals
import org.junit.Test

class PersonInitialsTest {
    @Test fun firstTwoNamesFitTheAvatar() {
        assertEquals("АО", initials("   анна  Орлова Ивановна "))
        assertEquals("Ё", initials("Ёжик"))
        assertEquals("ÉM", initials("⭐ élise Martin"))
        assertEquals("山", initials("山本"))
    }

    @Test fun namesWithoutLettersOrNumbersHaveNoInitials() {
        assertEquals("", initials(" \t "))
        assertEquals("", initials("🌼 ‒ ❤️"))
    }
}
