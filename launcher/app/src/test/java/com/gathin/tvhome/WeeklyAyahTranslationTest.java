package com.gathin.tvhome;

import static org.junit.Assert.assertEquals;

import org.junit.Test;

public class WeeklyAyahTranslationTest {
    @Test
    public void indonesianUsesTheKemenagTranslation() {
        WeeklyAyah.Ayah ayah = new WeeklyAyah.Ayah("arabic", "English meaning", "Makna Indonesia", "2:152");
        assertEquals("Makna Indonesia", ayah.translation(AppLanguage.LANG_ID));
    }

    @Test
    public void englishUsesTheEnglishTranslation() {
        WeeklyAyah.Ayah ayah = new WeeklyAyah.Ayah("arabic", "English meaning", "Makna Indonesia", "2:152");
        assertEquals("English meaning", ayah.translation(AppLanguage.LANG_EN));
    }

    @Test
    public void eachFallsBackToTheOtherWhenItsOwnIsMissing() {
        assertEquals("English meaning",
                new WeeklyAyah.Ayah("arabic", "English meaning", "", "2:152").translation(AppLanguage.LANG_ID));
        assertEquals("Makna Indonesia",
                new WeeklyAyah.Ayah("arabic", "", "Makna Indonesia", "2:152").translation(AppLanguage.LANG_EN));
    }
}
