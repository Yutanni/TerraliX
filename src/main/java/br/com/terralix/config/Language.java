package br.com.terralix.config;

import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.Arrays;
import java.util.Locale;
import java.util.Optional;
import org.jspecify.annotations.Nullable;

/** O idioma do plugin: os arquivos de texto, os comandos e o jeito de escrever números e datas. */
public enum Language {

    PORTUGUESE("pt", "", Locale.of("pt", "BR"), "dd/MM/yyyy HH:mm", "dd/MM HH:mm",
            "Terreno ", "Parte ", "Inteiro", "casa"),
    ENGLISH("en", "en/", Locale.ENGLISH, "yyyy-MM-dd HH:mm", "MM-dd HH:mm",
            "Claim ", "Part ", "Whole", "home");

    /**
     * Um servidor tem um idioma só, e ele não muda enquanto o servidor está ligado. Por isso, quem
     * só precisa escrever um número não recebe o idioma como argumento.
     */
    private static volatile Language current = PORTUGUESE;

    private final String id;
    private final String folder;
    private final Locale locale;
    private final DateTimeFormatter date;
    private final DateTimeFormatter shortDate;
    private final String claim;
    private final String part;
    private final String whole;
    private final String home;

    Language(String id, String folder, Locale locale, String date, String shortDate,
             String claim, String part, String whole, String home) {
        this.id = id;
        this.folder = folder;
        this.locale = locale;
        this.date = DateTimeFormatter.ofPattern(date);
        this.shortDate = DateTimeFormatter.ofPattern(shortDate);
        this.claim = claim;
        this.part = part;
        this.whole = whole;
        this.home = home;
    }

    public static Language current() {
        return current;
    }

    public static void use(Language language) {
        current = language;
    }

    static Optional<Language> byId(@Nullable String id) {
        return Arrays.stream(values()).filter(language -> language.id.equalsIgnoreCase(id)).findFirst();
    }

    public String id() {
        return id;
    }

    /** O caminho de um arquivo neste idioma, igual no jar e na pasta do plugin. */
    public String file(String name) {
        return folder + name;
    }

    /** O nome de um terreno que ninguém nomeou, como "Terreno 1". */
    public String claimName(int number) {
        return claim + number;
    }

    /** O nome de um subterreno que veio de outro plugin, como "Parte 1". */
    public String partName(int number) {
        return part + number;
    }

    /** O nome do subterreno que cobre o terreno todo. */
    public String wholeName() {
        return whole;
    }

    /** O nome da home criada sem nome. */
    public String homeName() {
        return home;
    }

    /** Um número com separador de milhares, como "12.500". */
    public String number(long value) {
        return String.format(locale, "%,d", value);
    }

    /** Um número com uma casa decimal, como "4,5". */
    public String decimal(double value) {
        return String.format(locale, "%.1f", value);
    }

    /** Um valor em dinheiro, para quando o plugin de economia não diz como escrever. */
    public String money(double value) {
        return String.format(locale, "%,.2f", value);
    }

    public String date(Instant when) {
        return date.format(when.atZone(ZoneId.systemDefault()));
    }

    /** Uma data sem o ano. */
    public String shortDate(Instant when) {
        return shortDate.format(when.atZone(ZoneId.systemDefault()));
    }
}
