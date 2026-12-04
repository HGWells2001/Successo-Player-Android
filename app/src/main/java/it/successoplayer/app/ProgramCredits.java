package it.successoplayer.app;

/** Credits documented in published Rai episode descriptions, not an exhaustive staff roster. */
final class ProgramCredits {
    private ProgramCredits() {}

    static String description(String program) {
        String intro;
        String credits;
        String period;
        if (RadioProgram.CENTO.equals(program)) {
            intro = "Un viaggio nella storia della radio italiana attraverso le voci e i suoni degli archivi.";
            credits = "Conduzione e racconto: Umberto Broccoli\nScrittura con: Patrizia Cavalieri\nRegia: Luca Bernardini";
            period = "Crediti documentati nelle puntate del 2024.";
        } else if (RadioProgram.RADIO_IN_COMUNE.equals(program)) {
            intro = "Trasmissione di Rai Radio 1 condotta da Umberto Broccoli. Archivio 2019–2025.";
            credits = "Conduzione: Umberto Broccoli\nRegia: Luca Bernardini";
            period = "Regia documentata nelle puntate di settembre 2025.";
        } else {
            intro = "Storia, cultura e memoria del Novecento attraverso documenti sonori e testimonianze radiofoniche.";
            credits = "Conduzione: Umberto Broccoli\nScrittura con: Patrizia Cavalieri\nRegia: Luca Bernardini";
            period = "Crediti documentati nelle puntate del 2025 e 2026.";
        }
        return "RAI RADIO 1\n\n" + intro + "\n\nSTAFF\n" + credits
                + "\n\n" + period
                + "\nI crediti possono variare tra le edizioni. Gli altri ruoli non sono documentati nelle fonti consultate."
                + "\n\nFonte: schede delle puntate pubblicate dalla Rai."
                + "\nApplicazione indipendente, non ufficiale.";
    }

    static String source(String program) {
        if (RadioProgram.SUCCESSO.equals(program))
            return "https://www.raiplaysound.it/audio/2026/10/Successo-Storie-e-voci-dal-Novecento-del-01102026-8c07dcc3-b9e3-4a64-a8be-0c1368eac699.html";
        return "https://www.raiplaysound.it/programmi/" + RadioProgram.normalize(program);
    }
}
