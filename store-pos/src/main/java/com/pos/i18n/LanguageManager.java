package com.pos.i18n;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;

/** Stores the UI language per Windows user and loads UTF-8 translations. */
public final class LanguageManager {
    public record Language(String code, String displayName) {
        @Override public String toString() { return displayName; }
    }
    private static final List<Language> LANGUAGES = List.of(
            new Language("en", "English"), new Language("ta", "தமிழ் (Tamil)"),
            new Language("kn", "ಕನ್ನಡ (Kannada)"), new Language("ml", "മലയാളം (Malayalam)"),
            new Language("hi", "हिन्दी (Hindi)"), new Language("te", "తెలుగు (Telugu)"));
    private static final Path SETTINGS = Path.of(System.getProperty("user.home"), ".storepos", "ui.properties");
    private static volatile String language = loadLanguage();
    private static volatile Properties messages = loadMessages(language);
    private LanguageManager() { }

    public static List<Language> languages() { return LANGUAGES; }
    public static String languageCode() { return language; }
    public static String languageName() {
        return LANGUAGES.stream().filter(x -> x.code().equals(language)).map(Language::displayName).findFirst().orElse("English");
    }
    public static synchronized void setLanguage(String code) {
        if (LANGUAGES.stream().noneMatch(x -> x.code().equals(code))) throw new IllegalArgumentException("Unsupported language: " + code);
        language = code;
        messages = loadMessages(code);
        try {
            Files.createDirectories(SETTINGS.getParent());
            Properties p = new Properties(); p.setProperty("language", code);
            try (Writer w = Files.newBufferedWriter(SETTINGS, StandardCharsets.UTF_8)) { p.store(w, "Prixo Billing UI settings"); }
        } catch (IOException e) { throw new IllegalStateException("Could not save language preference", e); }
    }
    public static String text(String key) {
        String value = messages.getProperty(key);
        if (value == null) value = loadMessages("en").getProperty(key);
        return value == null ? key : value;
    }
    private static String loadLanguage() {
        Properties p = new Properties();
        try (Reader r = Files.newBufferedReader(SETTINGS, StandardCharsets.UTF_8)) { p.load(r); }
        catch (IOException ignored) { }
        String code = p.getProperty("language", "en");
        return LANGUAGES.stream().anyMatch(x -> x.code().equals(code)) ? code : "en";
    }
    private static Properties loadMessages(String code) {
        String file = "/i18n/messages_" + code + ".properties";
        Properties p = read(file);
        if (p.isEmpty() && !"en".equals(code)) p = read("/i18n/messages_en.properties");
        return p;
    }
    private static Properties read(String resource) {
        Properties p = new Properties();
        try (InputStream in = LanguageManager.class.getResourceAsStream(resource)) {
            if (in != null) try (Reader r = new InputStreamReader(in, StandardCharsets.UTF_8)) { p.load(r); }
        } catch (IOException ignored) { }
        return p;
    }
}
