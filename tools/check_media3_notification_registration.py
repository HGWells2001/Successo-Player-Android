#!/usr/bin/env python3
"""Media playback system notification requires a MediaSession registered with the service."""
from pathlib import Path
import xml.etree.ElementTree as ET

root=Path(__file__).resolve().parents[1]
java=root/"app/src/main/java/it/successoplayer/app"
service=(java/"AudioPlaybackService.java").read_text(encoding="utf-8")
engine=(java/"Media3EpisodePlayer.java").read_text(encoding="utf-8")
manifest=ET.parse(root/"app/src/main/AndroidManifest.xml").getroot()
ns="{http://schemas.android.com/apk/res/android}"
assert "extends MediaSessionService" in service
assert "new MediaSession.Builder(this, controls)" in service
assert "super.onBind(intent);" in service
assert "intent.getAction() == null ? binder : controllerBinder" in service
assert "return mediaSession;" in service

# Android system notification needs the session in the MediaSessionService
# registry. An in-app LocalBinder does not trigger automatic onGetSession.
created=service.split("private void createMediaSession()",1)[1].split("private void updateMediaSessionMetadata()",1)[0]
assert created.count("addSession(mediaSession);") == 1
assert created.index(".build();") < created.index("addSession(mediaSession);")
oncreate=service.split("public void onCreate()",1)[1].split("public IBinder onBind(",1)[0]
assert "createMediaSession();" in oncreate
assert "player = new Media3EpisodePlayer(getApplicationContext());" in oncreate
assert service.count("addSession(mediaSession);") == 1
assert "mediaSession.release();" in service

# Media3 automatically supplies the media-style notification / lockscreen
# controls and handles foreground promotion of this registered session.
assert "setMediaMetadata(meta)" in engine
assert "setTitle(episodeTitle)" in engine
assert "setMediaId(episodeId)" in engine
assert "exo.setMediaItem(item(uri));" in engine
for method in ["play()", "pause()", "seekTo(long positionMs)",
               "seekToNext()", "seekToPrevious()"]:
    assert "public void "+method in created
assert "new Notification.Builder" not in service

permissions={x.attrib.get(ns+"name") for x in manifest.findall("uses-permission")}
assert {"android.permission.FOREGROUND_SERVICE",
        "android.permission.FOREGROUND_SERVICE_MEDIA_PLAYBACK",
        "android.permission.POST_NOTIFICATIONS"}.issubset(permissions)
services=[x for x in manifest.iter("service")
          if x.attrib.get(ns+"name")==".AudioPlaybackService"]
assert len(services)==1
assert services[0].attrib.get(ns+"foregroundServiceType")=="mediaPlayback"
assert any(x.attrib.get(ns+"name")=="androidx.media3.session.MediaSessionService"
           for x in services[0].iter("action"))
assert (root/"VERSION.txt").read_text(encoding="utf-8").strip()=="5.5.2"
print("OK: MediaSession registered once, native notification and lockscreen eligible.")
