package it.successoplayer.app;
import java.util.Arrays;
import java.util.List;
import java.util.Collections;
public final class CentoArchiveTest {
    private static Episode episode(String id,String date,String web) {
        return new Episode(id,id,"",date,date,web,"","",1000L,0,RadioProgram.CENTO);
    }
    private static void check(boolean ok,String label) {
        if (!ok) throw new AssertionError(label);
    }
    public static void main(String[] args) {
        Episode current=episode("2024","2024-12-20","");
        Episode older=episode("2023-last","2023-12-15","");
        Episode first=episode("2023-first","2023-09-25","");
        List<Episode> primary=Collections.singletonList(current);
        check(!CentoArchive.hasYear(primary,2023),"detect missing archive");
        check(CentoArchive.hasYear(primary,2024),"detect current archive");
        check(CentoArchive.seasonJsonUrl("https://www.raiplaysound.it",RadioProgram.CENTO,2023)
                .equals("https://www.raiplaysound.it/programmi/centounsecolodiradio/puntate/puntate-2023.json"),"official season route");
        String web="https://www.raiplaysound.it/programmi/centounsecolodiradio/puntate/puntate-2023";
        String opaque="/dl/raitv/playlist/ContentSet-example.json";
        check(CentoArchive.matchSeasonPath(web,opaque,RadioProgram.CENTO,2023).equals(opaque),
                "use real filter path_id instead of appending .json");
        check(CentoArchive.matchSeasonPath(web+"/?x=1",opaque,RadioProgram.CENTO,2023).equals(opaque),
                "tolerate trailing slash and query");
        check(CentoArchive.matchSeasonPath(web,opaque,RadioProgram.CENTO,2024).isEmpty(),
                "never select wrong season");
        check(CentoArchive.matchSeasonPath(web,"",RadioProgram.CENTO,2023).isEmpty(),
                "missing path cannot select filter");
        for (int year : RadioProgram.years(RadioProgram.RADIO_IN_COMUNE)) {
            String comuneWeb = "https://www.raiplaysound.it/programmi/laradioincomune/puntate/" + year;
            check(CentoArchive.seasonJsonUrl("https://www.raiplaysound.it",
                    RadioProgram.RADIO_IN_COMUNE,year).equals(comuneWeb+".json"),"comune route "+year);
            check(CentoArchive.matchSeasonPath(comuneWeb,opaque,RadioProgram.RADIO_IN_COMUNE,year)
                    .equals(opaque),"comune filter "+year);
            check(CentoArchive.matchSeasonPath(comuneWeb,opaque,RadioProgram.CENTO,year)
                    .isEmpty(),"wrong program "+year);
        }
        List<Episode> merged=CentoArchive.merge(primary,Arrays.asList(first,current,older,first));
        check(merged.size()==3,"unique IDs");
        check(merged.get(0)==current && merged.get(1)==older && merged.get(2)==first,"newest first");
        check(CentoArchive.hasYear(merged,2023)&&CentoArchive.hasYear(merged,2024),"both years");
        check(CentoArchive.hasYear(Collections.singletonList(episode("x","","/audio/2023/09/test.html")),2023),"date fallback");
        System.out.println("OK: 2023+2024, stable IDs, descending dates, duplicate removal.");
    }
}
