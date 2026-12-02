package it.successoplayer.app;

/** Stable identifiers for the two RaiPlay Sound archives. */
final class RadioProgram {
    static final String SUCCESSO = "successostorieevocidalnovecento";
    static final String CENTO = "centounsecolodiradio";
    private RadioProgram() {}
    static String normalize(String value) {
        return CENTO.equals(value) ? CENTO : SUCCESSO;
    }
    static String title(String program) {
        return CENTO.equals(program) ? "Cento un secolo di Radio"
                : "Successo · Storie e voci dal Novecento";
    }
    static String other(String program) {
        return CENTO.equals(program) ? SUCCESSO : CENTO;
    }
    static String downloadPrefix(String program) {
        return CENTO.equals(program) ? "Cento - " : "";
    }
}