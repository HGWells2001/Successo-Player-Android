#!/usr/bin/env python3
from pathlib import Path
import subprocess
import tempfile
import xml.etree.ElementTree as ET
root=Path(__file__).resolve().parents[1]
src=root/"app/src/main/java/it/successoplayer/app"
main=(src/"MainActivity.java").read_text(encoding="utf-8")
rai=(src/"RaiClient.java").read_text(encoding="utf-8")
svc=(src/"AudioPlaybackService.java").read_text(encoding="utf-8")
bridge=(src/"Media3EpisodePlayer.java").read_text(encoding="utf-8")
offline=(src/"OfflineEpisodeLibrary.java").read_text(encoding="utf-8")
xml=ET.parse(root/"app/src/main/res/layout/activity_main.xml")
ns="{http://schemas.android.com/apk/res/android}"
ids={v.attrib.get(ns+"id"):v for v in xml.iter()}
assert ids["@+id/programTabs"].attrib[ns+"baselineAligned"]=="false"
for key in ("tabSuccesso","tabCento","tabRadioInComune"):
    assert ids["@+id/"+key].attrib[ns+"layout_height"]=="48dp"
    assert ids["@+id/"+key].attrib[ns+"layout_gravity"]=="center_vertical"
    assert ids["@+id/"+key].attrib[ns+"gravity"]=="center"
    assert ids["@+id/"+key].tag=="Button"
    assert float(ids["@+id/"+key].attrib[ns+"layout_weight"])>0
assert 'tabSuccesso.setOnClickListener(v -> switchProgram(RadioProgram.SUCCESSO));' in main
assert 'tabCento.setOnClickListener(v -> switchProgram(RadioProgram.CENTO));' in main
assert 'tabRadioInComune.setOnClickListener(v -> switchProgram(RadioProgram.RADIO_IN_COMUNE));' in main
assert 'String[] programs = RadioProgram.all();' in main
assert 'for (String program : RadioProgram.all())' in main
switch=main.split("private void switchProgram(String program)",1)[1].split("private void loadCatalog(",1)[0]
assert "stopPlayback" not in switch and "service.selectEpisode" not in switch
assert "currentProgram = program;" in switch
assert "tabPositions.put(currentProgram" in switch
assert "catalogCache.put(program, catalog)" in main
assert "loadingPrograms.add(program)" in main
assert "if (program.equals(currentProgram))" in main
assert "RadioProgram.SUCCESSO.equals(program)" in main
assert "EpisodeWatchState.markLatestSeen(" in main
assert "service.setFullCatalog(knownEpisodes());" in main
assert "!playbackProgram.equals(service.getQueueProgram())" in main
assert 'ensureEpisodeProgramQueue(episode);' in svc
assert 'episode.program.equals(candidate.program)' in svc
assert "return loadCatalog(PROGRAM);" in rai
assert 'getJson(BASE + "/programmi/" + program + ".json")' in rai
assert 'parseEpisode(ep, program)' in rai
assert "RadioProgram.title(program)" in bridge
assert "RadioProgram.downloadPrefix(ep.program)" in main and "RadioProgram.downloadPrefix(ep.program)" in offline
assert "addSession(mediaSession);" in svc
with tempfile.TemporaryDirectory() as tmp:
    subprocess.run(["javac","-encoding","UTF-8","-d",tmp,
        str(src/"Episode.java"),str(src/"RadioProgram.java"),
        str(root/"tools/tests/RadioProgramTest.java")],check=True)
    subprocess.run(["java","-cp",tmp,"it.successoplayer.app.RadioProgramTest"],check=True)
print("OK: three archive tabs, isolated loading, shared media session, program-specific queues.")
