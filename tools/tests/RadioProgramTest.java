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
        check(RadioProgram.other(cento.program).equals(legacy.program),"tab routing");
        check(RadioProgram.downloadPrefix(legacy.program).isEmpty(),"old filename unchanged");
        check(RadioProgram.downloadPrefix(cento.program).equals("Cento - "),"separate download filename");
        check(RadioProgram.title(cento.program).contains("secolo"),"media metadata");
        check(RadioProgram.normalize(null).equals(RadioProgram.SUCCESSO),"default program");
        System.out.println("OK: old and new episode identities, download names and tab routing.");
    }
}
