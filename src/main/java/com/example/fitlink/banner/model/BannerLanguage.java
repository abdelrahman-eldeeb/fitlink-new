package com.example.fitlink.banner.model;

import java.util.Locale;

/**
 * The language a banner is written in (owner decision 2026-09-26). The owner
 * makes the Arabic banners separately; a home page in Arabic shows only the
 * Arabic ones, in English only the English ones.
 */
public enum BannerLanguage {
    EN,
    AR;

    /** The app's language tag ("ar", "ar-EG", "en"…) → a banner language.
     *  Anything that is not Arabic reads the English banners. */
    public static BannerLanguage ofTag(String tag) {
        return tag != null && tag.trim().toLowerCase(Locale.ROOT).startsWith("ar") ? AR : EN;
    }
}
