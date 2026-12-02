#!/usr/bin/env python3
from pathlib import Path
import tempfile
import subprocess
root=Path(__file__).resolve().parents[1]
src=root/"app/src/main/java/it/successoplayer/app"
rai=(src/"RaiClient.java").read_text(encoding="utf-8")
main=(src/"MainActivity.java").read_text(encoding="utf-8")
program=(src/"RadioProgram.java").read_text(encoding="utf-8")
assert "new int[]{2024, 2023}" in program
assert "new int[]{2025, 2024, 2023, 2022, 2021, 2020, 2019}" in program
assert "int[] years = RadioProgram.years(program);" in rai
assert "for (int year : years)" in rai
assert "findSeasonPath(root, program, year)" in rai
assert "findSeasonPathIn(root, program, year, 0)" in rai
assert 'filter.optString("weblink", ""), filter.optString("path_id", "")' in rai
assert "candidates.add(absoluteUrl(discoveredPath))" in rai
assert "candidates.add(CentoArchive.seasonJsonUrl(BASE, program, year))" in rai
assert 'root.optJSONArray("cards")' in rai
assert 'block.optJSONArray("cards")' in rai
assert "if (year == years[0] && CentoArchive.hasYear(result, year)) continue;" in rai
assert "readCatalogCards(getJson(seasonPath))" in rai
assert "result = CentoArchive.merge(result, season)" in rai
assert "new Catalog(programTitle, result, warning)" in rai
assert "if (catalog.warning.isEmpty())" in main
assert "catalog != null && !catalog.warning.isEmpty()" in main
assert "setStatus(catalog.warning.isEmpty() ? status : catalog.warning, false);" in main
with tempfile.TemporaryDirectory() as tmp:
    subprocess.run(["javac","-encoding","UTF-8","-d",tmp,
        str(src/"Episode.java"),str(src/"RadioProgram.java"),str(src/"CentoArchive.java"),
        str(root/"tools/tests/CentoArchiveTest.java")],check=True)
    subprocess.run(["java","-cp",tmp,"it.successoplayer.app.CentoArchiveTest"],check=True)
print("OK: missing Cento seasons requested, partial archive not cached as complete.")
