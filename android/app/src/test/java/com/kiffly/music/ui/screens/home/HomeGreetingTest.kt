package com.kiffly.music.ui.screens.home

import org.junit.Assert.assertEquals
import org.junit.Test

class HomeGreetingTest {

    @Test
    fun formatGreetingWithName_formatsLoggedInUserFirstName() {
        assertEquals("Selamat Pagi, Zulkifli", formatGreetingWithName("Selamat Pagi", true, "zulkifli 194"))
        assertEquals("Selamat Siang, Budi", formatGreetingWithName("Selamat Siang", true, "Budi Santoso"))
        assertEquals("Selamat Sore, Ani", formatGreetingWithName("Selamat Sore", true, "@ani"))
    }

    @Test
    fun formatGreetingWithName_fallsBackWhenLoggedOutOrBlank() {
        assertEquals("Selamat Malam", formatGreetingWithName("Selamat Malam", false, "zulkifli 194"))
        assertEquals("Selamat Pagi", formatGreetingWithName("Selamat Pagi", true, ""))
        assertEquals("Selamat Pagi", formatGreetingWithName("Selamat Pagi", true, "Akun YouTube"))
    }
}
