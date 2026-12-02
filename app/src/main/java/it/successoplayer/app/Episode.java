package it.successoplayer.app;

public final class Episode {
    static final String SUCCESSO_PROGRAM = "successostorieevocidalnovecento";
    static final String CENTO_PROGRAM = "centounsecolodiradio";
    static final String RADIO_IN_COMUNE_PROGRAM = "laradioincomune";
    public final String id;
    public final String program;
    public final String title;
    public final String description;
    public final String dateIso;
    public final String dateDisplay;
    public final String webUrl;
    public final String audioUrl;
    public final String downloadUrl;
    public final long durationMs;
    public final int episodeNumber;

    public Episode(String id, String title, String description, String dateIso,
                   String dateDisplay, String webUrl, String audioUrl,
                   String downloadUrl, long durationMs, int episodeNumber) {
        this(id, title, description, dateIso, dateDisplay, webUrl, audioUrl,
                downloadUrl, durationMs, episodeNumber, SUCCESSO_PROGRAM);
    }

    public Episode(String id, String title, String description, String dateIso,
                   String dateDisplay, String webUrl, String audioUrl,
                   String downloadUrl, long durationMs, int episodeNumber, String program) {
        this.id = id;
        this.program = CENTO_PROGRAM.equals(program) ? CENTO_PROGRAM
                : RADIO_IN_COMUNE_PROGRAM.equals(program) ? RADIO_IN_COMUNE_PROGRAM : SUCCESSO_PROGRAM;
        this.title = title;
        this.description = description;
        this.dateIso = dateIso;
        this.dateDisplay = dateDisplay;
        this.webUrl = webUrl;
        this.audioUrl = audioUrl;
        this.downloadUrl = downloadUrl;
        this.durationMs = durationMs;
        this.episodeNumber = episodeNumber;
    }
}
