package it.successoplayer.app;

public final class RadioProgramTest {
    private static void check(boolean ok, String label) {
        if (!ok) throw new AssertionError(label);
    }
    public static void main(String[] args) {
        Episode legacy = new Episode("legacy","titolo","","2024-01-01","01/01/2024","","","",1000L,1);
        Episode cento = new Episode("cento","titolo","","2024-01-01","01/01/2024","","","",1000L,1,RadioProgram.CENTO);
        check(RadioProgram.SUCCESSO.equals(legacy.program),"legacy bookmark compatibility");
        check(RadioProgram.CENTO.equals(cento.program),"cento identity");
        Episode comune = new Episode("comune","titolo","","2019-06-01","01/06/2019","","","",1000L,1,RadioProgram.RADIO_IN_COMUNE);
        check(RadioProgram.RADIO_IN_COMUNE.equals(comune.program),"comune identity");
        check(RadioProgram.all().length==3,"three tabs");
        check(java.util.Arrays.equals(RadioProgram.years(comune.program),
                new int[]{2025,2024,2023,2022,2021,2020,2019}),"seven annual archives");
        check(RadioProgram.programForDownload("La Radio in comune - 2019-06-01.mp3").equals(comune.program),"comune download");
        check(RadioProgram.programForDownload("Cento - 2023.mp3").equals(cento.program),"cento download");
        check(RadioProgram.programForDownload("2019-06-01.mp3").equals(legacy.program),"legacy download");
        check(RadioProgram.downloadPrefix(legacy.program).isEmpty(),"old filename unchanged");
        check(RadioProgram.downloadPrefix(cento.program).equals("Cento - "),"separate download filename");
        check(RadioProgram.title(cento.program).contains("secolo"),"media metadata");
        check(RadioProgram.normalize(null).equals(RadioProgram.SUCCESSO),"default program");
        System.out.println("OK: old and new episode identities, download names and tab routing.");
    }
}
