package it.successoplayer.app;

/** Stable identifiers for the two RaiPlay Sound archives. */
final class RadioProgram {
    static final String SUCCESSO = Episode.SUCCESSO_PROGRAM;
    static final String CENTO = Episode.CENTO_PROGRAM;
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