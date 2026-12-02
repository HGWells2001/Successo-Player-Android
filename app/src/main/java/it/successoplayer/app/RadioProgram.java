package it.successoplayer.app;

/** Stable identifiers and annual ranges of the three radio archives. */
final class RadioProgram {
    static final String SUCCESSO = Episode.SUCCESSO_PROGRAM;
    static final String CENTO = Episode.CENTO_PROGRAM;
    static final String RADIO_IN_COMUNE = Episode.RADIO_IN_COMUNE_PROGRAM;
    private RadioProgram() {}

    static String normalize(String value) {
        if (CENTO.equals(value)) return CENTO;
        if (RADIO_IN_COMUNE.equals(value)) return RADIO_IN_COMUNE;
        return SUCCESSO;
    }
    static String[] all() {
        return new String[]{SUCCESSO, CENTO, RADIO_IN_COMUNE};
    }
    static String title(String program) {
        if (CENTO.equals(program)) return "Cento un secolo di Radio";
        if (RADIO_IN_COMUNE.equals(program)) return "La Radio in comune";
        return "Successo · Storie e voci dal Novecento";
    }
    static String tabTitle(String program) {
        if (CENTO.equals(program)) return "Cento";
        if (RADIO_IN_COMUNE.equals(program)) return "La Radio in comune";
        return "Successo";
    }
    static int[] years(String program) {
        if (CENTO.equals(program)) return new int[]{2024, 2023};
        if (RADIO_IN_COMUNE.equals(program))
            return new int[]{2025, 2024, 2023, 2022, 2021, 2020, 2019};
        return new int[0];
    }
    static String downloadPrefix(String program) {
        if (CENTO.equals(program)) return "Cento - ";
        if (RADIO_IN_COMUNE.equals(program)) return "La Radio in comune - ";
        return "";
    }
    static String programForDownload(String filename) {
        if (filename != null) {
            for (String program : new String[]{CENTO, RADIO_IN_COMUNE}) {
                if (filename.regionMatches(true, 0, downloadPrefix(program), 0,
                        downloadPrefix(program).length())) return program;
            }
        }
        return SUCCESSO;
    }
}
