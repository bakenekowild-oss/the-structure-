#!/usr/bin/env python3
"""
Automatic Telugu YouTube Video Generator - v4 (god-mode scripts + Piper voice)
FREE only: edge-tts (Microsoft Edge TTS, free) + Piper TTS (free, local neural)
+ gTTS fallback (Google TTS, free) + Pillow + FFmpeg. No paid API, no paid AI.

v4 PRESENTATION FIX (2026-11-25, user: "presentation antha bagaledhu"):
 - TEXT: pixel-width text wrapping + auto-fit (v3 wrapped by CHARACTER
   count - measured 10 lines across the 142 topics wider than the panel,
   worst +195px - and Ken Burns PANS cropped the baked-in text at the
   frame edge, proven on a real v3 render: the same line was complete in
   the static frame but cut on the left in the video). v4 wraps by
   measured pixel width, shrinks the font if a line still does not fit,
   and Ken Burns is CENTRED ZOOM ONLY (no pans) at 1.06x so no text is
   ever cropped. Text panel is more opaque (alpha 200) so a photo's own
   baked text cannot show through it.
 - PHOTOS: junk-title list now also rejects museum / exhibition /
   timeline / display / plaque / memorial / signage / gallery photos
   (v3 picked a Gandhi museum exhibit photo for an old-movies topic -
   its baked Hindi/English text collided with the overlay text).
   Cinema query is now "film camera" instead of "indian cinema".
 - THUMBNAIL: question text now sits on its own dark rounded panel
   (never bare on a bright photo), the big data line sits on a dark
   pill, and a thin accent border frames the whole thumbnail.
 - VOICE (v6, 2026-11-25): edge-tts gets PLAIN TEXT + rate kwarg
   (+5%, was +15% - rushed). v4's hand-built SSML pauses BACKFIRED:
   edge-tts >= 7.0 XML-escapes its input and builds its own SSML
   envelope, so the voice SPOKE the markup aloud ("speak version one
   dot zero", "break time 150 ms" - proven on the real 13:00 video,
   108 s instead of 25-30 s, hook never spoken). Never pass SSML to
   edge-tts again; pauses come from plain-text punctuation.
   Piper sentence silence 0.30 -> 0.45s and Shorts lift 1.25x -> 1.20x.
   HONEST LIMIT: free TTS can never be 100% human - a real human
   recording is the only way to get that. These changes make it more
   natural (pauses + slower pace), not human.
 - MUSIC: assets/bg_music.mp3 ("Carefree" by Kevin MacLeod, CC BY 4.0,
   ID3-verified) is NOW SHIPPED in the zip and committed to the repo -
   v3's zip never included it, so every Actions run fell back to the
   generated ambient pad. No more fallback on normal runs.

Voice priority (honest, tested 2026-11-24 in this VM):
 1. edge-tts neural (te-IN-ShrutiNeural female / te-IN-MohanNeural male,
    rate +15%) - MOST realistic, free. BUT it FAILS in this sandbox VM
    (proxy breaks the websocket to speech.platform.bing.com). It SHOULD
    work on GitHub Actions (direct internet, no MITM proxy) - that is why
    it stays first: on Actions the videos get the best voice automatically.
 2. Piper TTS (te_IN-padmavathi-medium female / te_IN-venkatesh-medium male,
    VITS neural, local, free) - WORKS in this VM, measurably more expressive
    than gTTS (F0 std 55Hz vs 40Hz on the same sentence). This is what the
    demo video_realistic.mp4 actually uses. Models are 61MB each, NOT
    committed - workflow downloads + caches them.
 3. gTTS last only, sped up 1.25x with atempo. NOT acceptable as final voice
    (user verdict 2026-11-24) - only a last-resort fallback so a run never
    produces a silent video.
 Engine + rate are recorded in metadata.json.

Scripts - GOD MODE quality (user rule, 2026-11-24):
 - topics.json: all 100 topics rewritten - hook (real question/situation),
   4 points that are specific, complete, real-life sentences (facts are
   specific + verifiable, no invented numbers/dates), and a `takeaway`
   on EVERY topic (even jokes/facts). No generic filler anywhere.
 - Script builder: hook + points as written + takeaway + ONE short natural
   CTA. No generic STYLE_OPEN/CLOSE filler, no "deep thinking" expand
   paragraphs. Style is matched to the topic category (stories->story,
   facts->facts, comedy->funny, motivation->motivational) - the old bug
   rotated style by used-count and put a "funny" opening on a story.
 - Long: same + one short engagement line per point + recap + takeaway.

Sync - video follows voice:
 - Script is split into segments (one per frame/point). TTS is generated PER
   segment, each segment audio duration is measured with ffprobe, and that
   frame's video duration = segment audio duration (speech + 0.3s pause).
   Total video duration == total voice duration (verified with ffprobe).
 - No more fixed 5s frames.

Animation - Ken Burns (FREE, FFmpeg only, user approved 2026-11-25):
 - Default ON (config ken_burns=true, --no-ken-burns to turn off). Each
   segment slowly zooms in (1.00x -> 1.08x) or out, with a slight pan on
   alternating segments, a 0.4s fade-in and a 0.3s crossfade between
   segments. Segment start times are preserved, so voice sync is untouched.
 - HONEST LIMIT: zoom/pan/fade motion only. NOT true character animation
   (rabbit hopping, lion roaring) - that needs paid AI video tools.

Content-matched images (FREE, user approved 2026-11-25):
 - Prathi segment ki daani Telugu content ni batti matching photo vasthundi
   (simham -> lion photo, kundelu -> rabbit photo). Source: Wikimedia
   Commons (free, CC-licensed, NO API key) -> Openverse fallback -> gradient
   background fallback (download fail ayithe). Photos are cached in
   assets/content_images/ (gitignored, GitHub Actions cache).
 - Telugu text photo meedha readable ga undali ani semi-transparent dark
   panel (transparency) text venaka vestham. Ken Burns zoom/pan + 0.3s
   crossfade transitions alage untayi.
 - HONEST LIMIT: free stock photos matrame - character ki exact ga match
   ayye AI-generated scene kadu, nijamaina character animation kadu.
   Konni topics ki free photo dorakakapothe gradient background vasthundi.

Background music:
 - assets/bg_music.mp3 ("Carefree" by Kevin MacLeod, incompetech.com -
   royalty-free CC BY 4.0, attribution in description) is looped under the
   voice at low volume (config bg_music_volume, default 0.12) and mixed into
   ONE audio stream. If the file is missing, a soft ffmpeg ambient pad is
   generated as fallback (README says so honestly).

Sync - video follows voice:
 - Script is split into segments (one per frame/point). TTS is generated PER
   segment, each segment audio duration is measured with ffprobe, and that
   frame's video duration = segment audio duration (speech + 0.3s pause).
   Total video duration == total voice duration (verified with ffprobe).
 - No more fixed 5s frames.

Background music:
 - assets/bg_music.mp3 ("Carefree" by Kevin MacLeod, incompetech.com -
   royalty-free CC BY 4.0, attribution in description) is looped under the
   voice at low volume (config bg_music_volume, default 0.12) and mixed into
   ONE audio stream. If the file is missing, a soft ffmpeg ambient pad is
   generated as fallback (README says so honestly).

Variety - Tollywood was ONLY one sample topic:
 - topics.json has 100 topics in 12 categories (stories 16, facts 14,
   motivation 12, cinema 11, comedy 8, health 7, tech 7, food 6, sports 5,
   history 5, culture 5, money 4). The picker rotates categories, so
   consecutive videos are always different categories.

Prathi saari NEW video:
 - used_log.json lo already vachina (topic_id, style, format) combo ni malli vadadu.
 - Bank lo topics anni ayipoyaka, cycle+1 tho malli start avthundi,
   kani style marustundi + title/hook/script marustundi.
 - Script text hash chusi exact duplicate ni refuse chestundi.

Usage:
  python3 generator.py --format shorts --dry-run
  python3 generator.py --format long
  python3 generator.py --format auto        # IST time batti: 09:00/13:00 Shorts, 19:00 Long
  python3 generator.py --format shorts --topic-id clever-rabbit
  python3 generator.py --format shorts --no-tts --no-render   # script + metadata only
"""
import argparse
import asyncio
import hashlib
import json
import math
import os
import random
import re
import subprocess
import sys
import urllib.parse
import urllib.request
from datetime import datetime, timezone, timedelta
from pathlib import Path

BASE = Path(__file__).resolve().parent
TOPICS_FILE = BASE / "topics.json"
USED_LOG = BASE / "used_log.json"
OUTPUT_DIR = BASE / "output"
CONFIG_FILE = BASE / "config.json"


def load_config():
    cfg = load_json(CONFIG_FILE, {})
    return {
        "voice_rate": cfg.get("voice_rate", "+5%"),
        "voice_female": cfg.get("voice_female", "te-IN-ShrutiNeural"),
        "voice_male": cfg.get("voice_male", "te-IN-MohanNeural"),
        # Voice engine (user, 2026-11-25): "edge-tts" = production default
        # (fast, proven on GitHub Actions). "indicf5" = user's OWN voice
        # via IndicF5 clone (voice_indicf5.py) - SLOW (~25 min/sentence
        # locally), test ONE manual run first before using it for the
        # scheduled 09:00/13:00/19:00 slots. --voice-engine overrides.
        # Ref audio is NEVER committed: it comes from INDICF5_REF_B64
        # secret (daily.yml). Ref must be <= 15s (trimmed 14.9s).
        "voice_engine": cfg.get("voice_engine", "edge-tts"),
        "indicf5_ref_audio": cfg.get("indicf5_ref_audio",
                                      "assets/voice/ref_trimmed_14p9.mp3"),
        "indicf5_speed": float(cfg.get("indicf5_speed", 1.0)),
        "bg_music_volume": float(cfg.get("bg_music_volume", 0.12)),
        "bg_music_file": cfg.get("bg_music_file", "assets/bg_music.mp3"),
        "bg_music_track": cfg.get("bg_music_track", ""),
        "segment_gap_sec": float(cfg.get("segment_gap_sec", 0.3)),
        "gtts_speedup": float(cfg.get("gtts_speedup", 1.25)),
        # Piper TTS (local neural fallback, free). piper_python: venv python
        # that has piper-tts installed; on GitHub Actions it is plain python3
        # after `pip install piper-tts`. Models are downloaded by the
        # workflow (cached) - never committed (*.onnx is in .gitignore).
        "piper_python": cfg.get("piper_python", "python3"),
        "piper_model_female": cfg.get("piper_model_female",
                                      "assets/piper/te_IN-padmavathi-medium.onnx"),
        "piper_model_male": cfg.get("piper_model_male",
                                    "assets/piper/te_IN-venkatesh-medium.onnx"),
        "piper_sentence_silence": float(cfg.get("piper_sentence_silence", 0.45)),
        # Piper speaks slower than gTTS (~1.5 words/sec here). A Short MUST
        # be <= 60s for YouTube, so Piper segments get a tempo lift
        # (atempo preserves pitch). 65.1s raw -> ~56.6s at 1.15x.
        # Shorts target is 25-30s, hard cap 30s (user, 2026-11-25 - was
        # ~35s, then numbers/Tanglish/CTA pushed it to 41-51s, user asked
        # "30 secs ani cheppina kadhaa" and then 25-30s). Shorts use a
        # compact script (see _compact_plan: hook + 2 points + takeaway +
        # short CTA, each segment = first clause only, 3rd point added
        # only if the estimate stays in band) + piper_speedup_shorts
        # 1.20x (was 1.25x - v4 slowed it for a more natural voice; the
        # compact estimator uses the same lift, so the 25-30s band still
        # holds - re-swept 2026-11-25, see _compact_plan). Long keeps the
        # normal 1.15x lift so the voice stays relaxed. piper_speedup =
        # Long speed, never changed by a Shorts run.
        # HONEST LIMIT (2026-11-25, measured): TTS can never be 100%
        # human - a real human recording is the only way to get that.
        # Free realism levers used here: natural Tanglish loanwords in
        # Telugu script, slower Shorts tempo (1.20x), 0.45s pauses between
        # segments, plain-text punctuation pauses for edge-tts (v6:
        # hand-built SSML backfired - edge-tts 7.x escapes it and the
        # voice speaks the markup aloud; never pass SSML again), edge-tts
        # ShrutiNeural first on GitHub Actions (more natural than Piper;
        # it fails in this sandbox VM - proxy breaks the websocket - so
        # Piper is what local tests can hear).
        "piper_speedup": float(cfg.get("piper_speedup", 1.15)),
        "piper_speedup_shorts": float(cfg.get("piper_speedup_shorts", 1.20)),
        # Measured Piper raw pace (2026-11-25, tollywood baseline):
        # 94 expanded spoken words -> 51.0s voiceover at 1.20x lift, so
        # raw = 51.0 * 1.20 = 61.2s -> ~1.54 words/sec. Used only to
        # estimate compact-Shorts duration before TTS (see _compact_plan).
        "piper_raw_wps": 1.54,
        # Natural Tanglish mix in spoken voice (user, 2026-11-25): common
        # English loanwords in Telugu script (see apply_tanglish_mix).
        # Set tanglish_mix=false for pure-Telugu spoken text.
        "tanglish_mix": bool(cfg.get("tanglish_mix", True)),
        # Ken Burns animation (FREE, FFmpeg only, user approved 2026-11-25).
        # Default ON for Shorts + Long. v4: CENTRED ZOOM ONLY (1.00x ->
        # 1.06x, alternating in/out) + 0.4s fade-in + 0.3s crossfade.
        # v3 had 6 patterns INCLUDING PANS (L->R, R->L, top->bottom) at
        # 1.12x zoom - the pans CROPPED the baked-in text at the frame
        # edge (proven on a real v3 render 2026-11-25: the same line was
        # complete in the static frame but cut on the left in the video).
        # Centred zoom at 1.06x cuts at most 30px per side, and the text
        # panel starts 36px in, so no text is ever cropped. Set
        # ken_burns=false in config.json or pass --no-ken-burns to go
        # back to plain static frames.
        # HONEST LIMIT: the text is baked into the Pillow frame image, so the
        # fade-in moves the whole frame (text pops in WITH the frame) - there
        # is no separate text layer. And this is zoom/fade motion only,
        # NOT true character animation (rabbit hopping, lion roaring) - that
        # needs paid AI video tools (Runway/Pika/Kling) and is NOT in this
        # free build.
        "ken_burns": bool(cfg.get("ken_burns", True)),
        "ken_burns_zoom": float(cfg.get("ken_burns_zoom", 0.06)),
        "ken_burns_crossfade_sec": float(cfg.get("ken_burns_crossfade_sec", 0.3)),
        "ken_burns_fade_in_sec": float(cfg.get("ken_burns_fade_in_sec", 0.4)),
        # KINETIC STYLE v7 (2026-12-05, user: "reel lo laga ... same
        # animations kavali" — Jesse Rurka reel Dgkxd-5iY6Z).
        # Black bg + ONE lime accent + kinetic typography (see
        # KINETIC_STYLE.md). Default ON; --no-kinetic reverts to the
        # old photo-panel style. When ON: no bg music (voice only,
        # like the reel), hard cuts instead of Ken Burns crossfades
        # (evidence drift is done inside the frame, PIL-level).
        "kinetic_style": bool(cfg.get("kinetic_style", True)),
        "kinetic_accent": str(cfg.get("kinetic_accent", "#C6FF00")),
        # KINETIC STYLE v8 (2026-12-06, merged approved final test —
        # output/kinetic-test/render_final.py, user: "Nice yes").
        # kinetic_rotate: per-beat picture enters with a 3D rotate-and-stop
        # (Y-rotation 75deg -> 0deg over 1.2s, then stops front-facing,
        # hard cut to the next picture). kinetic_fps: sub-frames per second
        # inside a beat (test videos used 12). Set kinetic_rotate=false
        # (or pass --no-kinetic-rotate) to go back to one static frame
        # per chunk — same text/badge, no rotation, much faster render.
        "kinetic_rotate": bool(cfg.get("kinetic_rotate", True)),
        "kinetic_fps": int(cfg.get("kinetic_fps", 12)),
        # Content-matched images (FREE, user approved 2026-11-25).
        # Prathi segment ki Telugu keyword batti matching photo (Wikimedia
        # Commons free CC photos, no key; Openverse fallback; gradient
        # fallback). Default ON for Shorts + Long. Set content_images=false
        # in config.json or pass --no-content-images for gradient-only frames.
        "content_images": bool(cfg.get("content_images", True)),
        "content_images_dir": cfg.get("content_images_dir", "assets/content_images"),
        "content_images_timeout_sec": int(cfg.get("content_images_timeout_sec", 20)),
        # Cinematic photo look (FREE, 2026-11-25, user: "movie-like, sharp,
        # vibrant, film-like"). No copyrighted movie stills/posters/trailer
        # frames - sources stay Wikimedia Commons + Openverse free CC only;
        # the film look comes from processing (below), not from movie art.
        "photo_min_width": int(cfg.get("photo_min_width", 1200)),
        "photo_tint_alpha": int(cfg.get("photo_tint_alpha", 28)),
        "photo_enhance": bool(cfg.get("photo_enhance", True)),
    }

STYLES = ["story", "facts", "funny", "motivational"]
# Style -> Telugu TTS voice (edge-tts, free, te-IN)
STYLE_VOICES = {
    "story": "te-IN-ShrutiNeural",
    "facts": "te-IN-ShrutiNeural",
    "funny": "te-IN-MohanNeural",
    "motivational": "te-IN-MohanNeural",
}
# Style -> Piper model (config paths). Same gender mapping as edge-tts.
def piper_model_for_style(style):
    key = "piper_model_female" if STYLE_VOICES[style].endswith("ShrutiNeural") else "piper_model_male"
    return BASE / CFG[key]
# Category -> style. GOD-MODE FIX (2026-11-24): style must match the topic,
# not rotate by used-count - the old rotation put a "funny" opening on a
# story topic (clever-rabbit demo). Default = facts (most topics are factual).
CATEGORY_STYLE = {
    "stories": "story",
    "facts": "facts",
    "comedy": "funny",
    "motivation": "motivational",
}
# One short natural CTA (not a style-specific sales pitch).
CTA_SHORT = "మీకు ఈ వీడియో నచ్చితే లైక్ చేయండి, మీ అభిప్రాయం కామెంట్‌లో చెప్పండి. సబ్‌స్క్రైబ్ చేయడం మర్చిపోవద్దు!"
STYLE_TITLE_SUFFIX = {
    "story": "",
    "facts": " | తెలియని నిజాలు",
    "funny": " | ఫన్నీ వీడియో",
    "motivational": " | మీరు తప్పక వినాలి",
}
# Background gradient colours per style (R,G,B) start -> end
STYLE_COLORS = {
    "story": ((30, 41, 82), (88, 28, 135)),
    "facts": ((7, 68, 92), (13, 148, 136)),
    "funny": ((124, 45, 18), (234, 88, 12)),
    "motivational": ((69, 26, 3), (220, 38, 38)),
}
# Trendy accent colour per style (title highlight, panel border, chip).
# Gold = stories, cyan = facts, orange = comedy, rose = motivation.
STYLE_ACCENT = {
    "story": (255, 201, 60),
    "facts": (34, 211, 238),
    "funny": (251, 146, 60),
    "motivational": (244, 63, 94),
}
# Category chip label shown on every frame (changes per video/content).
CATEGORY_LABEL = {
    "stories": "STORY", "facts": "FACTS", "motivation": "MOTIVATION",
    "cinema": "CINEMA", "comedy": "COMEDY", "health": "HEALTH",
    "tech": "TECH", "food": "FOOD", "sports": "SPORTS",
    "history": "HISTORY", "culture": "CULTURE", "money": "MONEY",
}

# ---------------------------------------------------------------------------
# Content-matched images (FREE, user approved 2026-11-25)
# Prathi segment lo Telugu keyword ni batti matching photo vasthundi.
# List order = priority: specific nouns (characters/places/objects) first,
# generic nouns last. Substring match - Telugu inflections (సింహం/సింహాన్ని)
# alage match avthayi. Map topics.json lo 100 topics ni batti derive chesam:
# story characters (simham, kundelu, batu...), people (teacher, raitu...),
# places (adavi, charminar...), objects (cricket, phone, chess...) anni cover.
# "రాజు" oka boy peru kuda (honesty-story) - anduke "పర్స్"/"సేవకుడు" lanti
# specific nouns ni daani kante mundu pettam, avi unte avi gelusthayi.
# ---------------------------------------------------------------------------
CONTENT_KEYWORDS = [
    # Specific places / proper nouns
    ("చార్మినార్", "charminar hyderabad"),
    ("కూచిపూడి", "kuchipudi dance"),
    ("అమరావతి", "amaravati stupa"),
    ("కాకతీయ", "kakatiya temple"),
    ("అల్లూరి", "alluri sitarama raju"),
    ("మాయా చెట్టు", "magic tree"),
    ("రామోజీ", "ramoji film city"),
    ("బాహుబలి", "baahubali film"),
    ("ఆర్‌ఆర్‌ఆర్", "rrr film"),
    ("మాయాబజార్", "mayabazar film"),
    ("సచిన్", "sachin tendulkar"),
    ("నీరజ్", "javelin throw"),
    # Animals (story + facts topics)
    ("సింహం", "lion"),
    ("కుందేలు", "rabbit"),
    ("బాతు", "duck"),
    ("ఏనుగు", "elephant"),
    ("గుర్రం", "horse"),
    ("కోతి", "monkey"),
    ("పాము", "snake"),
    ("ఆక్టోపస్", "octopus"),
    ("తాబేలు", "turtle"),
    ("నెమలి", "peacock"),
    ("చిలుక", "parrot"),
    ("కాకి", "crow"),
    ("జింక", "deer"),
    ("పులి", "tiger"),
    ("ఎలుగుబంటి", "bear"),
    ("నక్క", "fox"),
    ("తోడేలు", "wolf"),
    ("ఒంటె", "camel"),
    ("మేక", "goat"),
    ("ఆవు", "cow"),
    ("కోడి", "hen"),
    ("గొర్రె", "sheep"),
    ("గుడ్లగూబ", "owl"),
    ("తేనెటీగ", "bee"),
    ("సీతాకోకచిలుక", "butterfly"),
    ("కప్ప", "frog"),
    ("పంది", "pig"),
    ("గాడిద", "donkey"),
    ("హంస", "swan"),
    ("ఎలుక", "mouse"),
    ("పిల్లి", "cat"),
    ("కుక్క", "dog"),
    ("పక్షులు", "birds"),
    ("పక్షి", "bird"),
    ("చేప", "fish"),
    # Specific objects / situations (specific first)
    ("పర్స్", "wallet"),
    ("సేవకుడు", "servant"),
    ("బావి", "water well"),
    ("గోళీలు", "marbles game"),
    ("అల్పాహారం", "indian breakfast"),
    ("ఊరగాయ", "indian pickle"),
    ("పకోడీ", "pakora"),
    ("చేనేత", "handloom weaving"),
    ("జానపద", "indian folk art"),
    # Kitchen / home / money / tech (list-format topics, 2026-11-25).
    # Prathi point lo modhati padamga vache keyword - photo point ki
    # match avvali (reel lo peanut-butter-jar mismatch vaddu).
    ("వంటగది", "indian home kitchen"),
    ("నిమ్మకాయ", "lemon"),
    ("నిమ్మరసం", "lemon juice"),
    ("అన్నం", "cooked rice"),
    ("ఉప్పు", "salt"),
    ("బియ్యం", "rice grains"),
    ("కూరగాయలు", "fresh vegetables"),
    ("కొత్తిమీర", "coriander leaves"),
    ("టమాటా", "tomato"),
    ("ఫ్రిజ్", "refrigerator"),
    ("బేకింగ్ సోడా", "baking soda"),
    ("గుడ్డు", "boiled egg"),
    ("పెరుగు", "curd yogurt"),
    ("అరటి", "banana"),
    ("మసాలా", "indian spices"),
    ("పసుపు", "turmeric"),
    ("అల్లం", "ginger"),
    ("వెల్లుల్లి", "garlic"),
    ("జీతం", "salary money"),
    ("క్రెడిట్ కార్డు", "credit card"),
    ("అప్పు", "loan"),
    ("యూపీఐ", "upi payment"),
    ("బ్యాటరీ", "battery"),
    ("రూటర్", "wifi router"),
    ("వైఫై", "wifi router"),
    ("పాస్‌వర్డ్", "password"),
    ("థియేటర్", "cinema theatre"),
    ("ఎడిటర్", "film editing"),
    ("క్యారెట్", "carrot"),
    ("కళ్ళు", "eyes"),
    ("నవ్వు", "laughing happy people"),
    ("దీపావళి", "diwali diya lamps"),
    ("సంక్రాంతి", "kite festival india"),
    ("ఉగాది", "ugadi festival"),
    ("భారతదేశం", "india gate delhi"),
    ("కబడ్డీ", "kabaddi"),
    ("బ్యాడ్మింటన్", "badminton"),
    ("ఒలింపిక్స్", "olympics"),
    ("చదరంగం", "chess"),
    ("క్రికెట్", "cricket"),
    ("యోగా", "yoga"),
    ("నడక", "walking"),
    ("నిద్ర", "sleeping"),
    ("గుండె", "heart"),
    ("మెదడు", "brain"),
    ("అంతరిక్షం", "space"),
    ("శుక్రుడు", "venus planet"),
    ("ఎవరెస్ట్", "mount everest"),
    ("పర్వతం", "mountain"),
    ("సముద్రం", "ocean"),
    ("చంద్రుడు", "full moon"),
    ("చంద్రుడి", "full moon"),
    ("సూర్యుడు", "sun"),
    ("సూర్యుడి", "sun"),
    ("నక్షత్ర", "stars"),
    ("మంచు", "snow"),
    ("వర్షం", "rain"),
    ("ఆకాశం", "sky"),
    ("నది", "river"),
    ("పొలం", "farm field india"),
    ("గ్రామం", "indian village"),
    ("అడవి", "forest"),
    ("చెట్టు", "tree"),
    ("పువ్వు", "flower"),
    # People
    ("టీచర్", "teacher classroom"),
    ("విద్యార్థి", "student studying"),
    ("అమ్మమ్మ", "grandmother india"),
    ("రైతు", "indian farmer"),
    ("స్నేహితుడు", "friends"),
    ("బాస్", "office boss"),
    ("డాక్టర్", "doctor"),
    ("హీరోయిన్", "indian actress"),
    ("దర్శకుడు", "film director"),
    ("హీరో", "indian actor"),
    ("రాజు", "indian king"),
    ("రాణి", "indian queen"),
    ("అమ్మ", "indian mother"),
    # Objects / themes
    ("బంగారు", "gold"),
    ("డబ్బు", "indian rupees money"),
    ("పొదుపు", "savings"),
    ("వ్యాపారం", "small business"),
    ("ఫోన్", "smartphone"),
    ("కంప్యూటర్", "computer"),
    ("రోబో", "robot"),
    ("సినిమా", "film camera"),
    ("పాట", "music"),
    ("పుస్తకం", "books"),
    ("స్కూలు", "school"),
    ("రైలు", "train india"),
    ("కారు", "car"),
    ("విమానం", "airplane"),
    ("పరీక్ష", "exam"),
    ("ఇంటర్వ్యూ", "job interview"),
    ("ఉద్యోగం", "job"),
    ("ఆఫీసు", "office"),
    ("భోజనం", "indian food"),
    ("పండ్లు", "fruits"),
    ("స్వీట్లు", "indian sweets"),
    ("చాయ్", "tea"),
    ("పెళ్ళి", "indian wedding"),
    ("పండగ", "indian festival"),
    ("నీళ్ళు", "drinking water"),
    ("భూమి", "earth"),
    ("గ్రహం", "planet"),
]
# Segment lo / topic lo keyword dorakakapothe category fallback query.
CATEGORY_IMAGE_QUERY = {
    "stories": "forest village india",
    "facts": "india",
    "cinema": "film camera",
    "comedy": "funny",
    "motivation": "student studying",
    "health": "yoga",
    "tech": "smartphone",
    "food": "indian food",
    "sports": "cricket",
    "history": "india historic monument",
    "culture": "indian festival",
    "money": "indian rupees money",
}
# Commons search lo vaddu anukune junk titles (diagrams/maps/logos/tiles...).
# v4: museum / exhibition / timeline / display / plaque / memorial /
# signage / gallery photos kuda vaddu - avi mostly wall text tho unna
# exhibit photos (v3 lo Gandhi museum exhibit photo oka old-movies
# topic ki vachindi - daani meedha unna Hindi/English text overlay
# text tho collide ayyindi).
_JUNK_TITLE_WORDS = (
    "tile", "diagram", "map", "logo", "ambigram", "chart", "poster",
    "screenshot", "icon", "coat of arms", "flag of", "stamp", "coin",
    "banknote", "seal", "emblem", "blueprint", "graph", "plan of",
    "location map", "distribution map", "schematic", "floor plan",
    "museum", "exhibition", "timeline", "display", "plaque", "memorial",
    "signage", "gallery", "diorama", "exhibit", "wax museum",
)
# Evidence, not the animal itself (den hole, nest, skeleton...) - photo lo
# animal ye undadu, anduke -10 penalty. Ex: "Rabbit den hole" photo lo
# kundelu undadu, gumpu matrame untundi - adi vaddu.
_EVIDENCE_WORDS = (
    "den", "hole", "nest", "burrow", "track", "footprint", "dropping",
    "skeleton", "skull", "fossil", "feather", "egg", "habitat", "remains",
    "carcass", "dead ",
)
# Query synonyms: same animal, vere peru (bunny = rabbit).
_QUERY_SYNONYMS = {"rabbit": ("bunny",), "lion": ("lioness",)}
_CONTENT_UA = {"User-Agent": "NJKWorkz-VideoBot/1.0 (https://youtube.com/@NJKWorkz; free educational use)"}
CONTENT_IMAGE_DIR = BASE / "assets" / "content_images"


def detect_image_query(text, topic=None):
    """Segment text lo Telugu keyword ni batti English image query return
    chestundi: (telugu_word, english_query). Segment lo lekapothe topic
    hook/points lo vetukuthundi, adi kuda lekapothe category fallback.
    Returns ("", query) when only the category fallback matched.
    Scoring: list priority (specific nouns first) + text lo position
    (segment yokka subject - modhatlo vache padam - gelusthundi):
    score = (N - list_index) * 2 - position. Ex: rabbit segment lo
    "కుందేలు" mundu vasthundi kabatti rabbit gelusthundi, lion segment lo
    "సింహం" gelusthundi; "అడవిలో సింహం" lo forest kadu lion gelusthundi."""
    def best_match(blob):
        n = len(CONTENT_KEYWORDS)
        best = None
        for idx, (tel, query) in enumerate(CONTENT_KEYWORDS):
            pos = (blob or "").find(tel)
            if pos < 0:
                continue
            score = (n - idx) * 2 - pos
            if best is None or score > best[0]:
                best = (score, tel, query)
        return (best[1], best[2]) if best else None
    m = best_match(text)
    if m:
        return m
    if topic:
        blob = " ".join([topic.get("hook", "")] + list(topic.get("points", []))
                        + [topic.get("takeaway", "")])
        m = best_match(blob)
        if m:
            return m
    cat = (topic or {}).get("category", "facts")
    return "", CATEGORY_IMAGE_QUERY.get(cat, "india")


def _slug(s):
    return re.sub(r"[^a-z0-9]+", "-", s.lower()).strip("-") or "img"


def _validate_and_save_image(data, dest):
    """Downloaded bytes ni real JPEG/PNG ga validate chesi JPEG ga save
    chestundi. Fake/corrupt/too-small files ni reject chestundi."""
    try:
        from PIL import Image
        import io
        if len(data) < 15000:
            return False
        im = Image.open(io.BytesIO(data))
        im.load()
        if min(im.size) < 300:
            return False
        im.convert("RGB").save(dest, "JPEG", quality=92)
        return True
    except Exception:
        return False


def _commons_candidates(query):
    """Wikimedia Commons search (free, no key): filetype:bitmap tho photos
    matrame, license CC/Public domain matrame. Score tho sort chestundi -
    query word title lo unte ekkuva score, junk titles (tile/diagram/map)
    reject chestundi."""
    params = urllib.parse.urlencode({
        "action": "query", "generator": "search",
        "gsrsearch": query + " filetype:bitmap", "gsrnamespace": 6,
        "gsrlimit": "8", "prop": "imageinfo",
        "iiprop": "url|size|extmetadata", "iiurlwidth": "1600", "format": "json"})
    req = urllib.request.Request(
        "https://commons.wikimedia.org/w/api.php?" + params, headers=_CONTENT_UA)
    with urllib.request.urlopen(req, timeout=20) as r:
        d = json.load(r)
    words = query.lower().split()
    cands = []
    for p in (d.get("query", {}).get("pages", {}) or {}).values():
        ii = (p.get("imageinfo") or [{}])[0]
        url = ii.get("thumburl") or ii.get("url") or ""
        if not url:
            continue
        clean = url.split("?")[0].lower()
        if not clean.endswith((".jpg", ".jpeg", ".png")):
            continue
        title = p.get("title", "")
        tl = title.lower()
        lic = (ii.get("extmetadata") or {}).get("LicenseShortName", {}).get("value", "")
        if "copyright" in lic.lower() or "fair use" in lic.lower():
            continue
        if any(j in tl for j in _JUNK_TITLE_WORDS):
            continue
        score = 0
        if words and words[0] in tl:
            score += 3
        score += sum(1 for w in words if w in tl)
        for syn in _QUERY_SYNONYMS.get(words[0] if words else "", ()):
            if syn in tl:
                score += 2
        if any(e in tl for e in _EVIDENCE_WORDS):
            score -= 10
        # Baby animal photo - pedda simham lanti story ki cub saripodu,
        # adult photo prefer cheyyali (lekapothe -3 tho kuda gelavochu).
        if any(b in tl for b in ("cub", "baby", "young ")):
            score -= 3
        if clean.endswith((".jpg", ".jpeg")):
            score += 2
        if clean.endswith(".png"):
            # Logos/diagrams/graphics are usually PNG on Commons - a real
            # photo is almost always JPG. Penalise PNG so a logo does not
            # win the thumbnail (seen 2026-11-25: 'Indian cinema BOM.png'
            # logo was picked for tollywood). PNG still usable as fallback.
            score -= 2
        if lic.startswith(("CC", "Public")):
            score += 1
        # Resolution: prefer genuinely large sources - a 1600px+ photo
        # survives the 1080x1920 portrait crop + 1.2x Ken Burns upscale,
        # a 600px one turns to mush. Width/height come from imageinfo size.
        w_px = int(ii.get("width") or 0)
        h_px = int(ii.get("height") or 0)
        if max(w_px, h_px) >= 1600:
            score += 2
        elif max(w_px, h_px) >= 1200:
            score += 1
        cands.append({"title": title, "url": url, "license": lic, "score": score,
                      "width": w_px, "height": h_px})
    return sorted(cands, key=lambda c: -c["score"])


def _openverse_candidates(query):
    """Openverse API (free, no key): CC-licensed images, mostly Flickr.
    Flickr host VM lo 429 isthundi kabatti idi fallback matrame."""
    url = ("https://api.openverse.org/v1/images/?" + urllib.parse.urlencode(
        {"q": query, "license_type": "commercial", "page_size": "8"}))
    req = urllib.request.Request(url, headers=_CONTENT_UA)
    with urllib.request.urlopen(req, timeout=20) as r:
        d = json.load(r)
    out = []
    for res in d.get("results", []):
        u = res.get("url", "")
        if u:
            out.append({"title": res.get("title", ""), "url": u,
                        "license": res.get("license", ""),
                        "width": int(res.get("width") or 0),
                        "height": int(res.get("height") or 0)})
    # Largest first - same resolution preference as Commons.
    out.sort(key=lambda c: -max(c.get("width", 0), c.get("height", 0)))
    return out


def _download_image(url, dest, timeout=20):
    req = urllib.request.Request(url, headers=_CONTENT_UA)
    with urllib.request.urlopen(req, timeout=timeout) as r:
        data = r.read()
    return _validate_and_save_image(data, dest)


def _image_max_dim(path):
    try:
        from PIL import Image
        with Image.open(path) as im:
            return max(im.size)
    except Exception:
        return 0


def _fetch_from_candidates(cands, source, dest, sidecar, timeout, min_width,
                           rotate=0, skip_urls=None):
    """Try candidates in score order, preferring a large photo: a download
    smaller than min_width is kept as a fallback but the loop keeps
    looking for a larger one. Returns a photo dict, or None.
    Photo diversity (2026-11-25): `rotate` shifts the starting point in
    the sorted candidate list, so two topics with the same query (ex:
    two cinema topics both querying 'indian cinema') start at different
    photos instead of both taking the #1 candidate. `skip_urls` are
    photos already used for other topics - skipped when an alternative
    exists (a skipped URL is only reused if every candidate is skipped)."""
    skip_urls = set(skip_urls or [])
    cands = [c for c in cands if c.get("url") not in skip_urls] or list(cands)
    # Prefer real photos (JPG) over graphics: Commons logos/diagrams are
    # almost always PNG, and the old code returned the FIRST large-enough
    # candidate, so a big PNG logo could win over JPG photos (seen
    # 2026-11-25: 'Indian cinema BOM.png' logo picked for tollywood).
    # Only use PNG when no JPG candidate exists at all.
    _jpg = [c for c in cands if c.get("url", "").split("?")[0].lower().endswith((".jpg", ".jpeg"))]
    if _jpg:
        cands = _jpg
    if rotate and len(cands) > 1:
        rotate = rotate % min(len(cands), 4)
        cands = cands[rotate:] + cands[:rotate]
    best_small = None  # (max_dim, info) - largest small photo seen
    best_path = dest.parent / (dest.stem + ".best.jpg")
    for cand in cands:
        try:
            if not _download_image(cand["url"], dest, timeout):
                continue
        except Exception:
            continue
        info = {"source": source, "url": cand["url"],
                "title": cand["title"], "license": cand["license"]}
        dim = _image_max_dim(dest)
        if dim >= min_width:
            save_json(sidecar, info)
            return {"status": "photo", **info, "path": dest}
        if best_small is None or dim > best_small[0]:
            best_small = (dim, info)
            best_path.write_bytes(dest.read_bytes())
    if best_small is not None and best_path.exists():
        best_path.replace(dest)
        save_json(sidecar, best_small[1])
        return {"status": "photo", **best_small[1], "path": dest}
    return None


def fetch_content_image(query, topic_id=None, avoid_urls=None):
    """English query ki matching free photo ni download chesi cache chestundi.
    Chain: cache -> Wikimedia Commons -> Openverse -> gradient fallback.
    Network fail / no match ayina kuda NEVER raise cheyyadu - fallback
    dict return chestundi, video aagadu. Returns dict with
    status (photo/cache/fallback), source, url, title, license, path.
    Resolution: photos >= photo_min_width (default 1200px max-dim) are
    preferred; smaller ones are only used if no larger candidate exists.
    Photo diversity (2026-11-25): the cache file is per (query, topic)
    and the candidate list is rotated by a hash of the topic id, so two
    different topics with the same query get different photos (the bug
    in the user's 2026-11-25 screenshot: two Tollywood videos shared
    the same CINEMA-building photo because the cache was per-query
    only). `avoid_urls` are photo URLs already used for other topics."""
    slug = _slug(query)
    if topic_id:
        slug = f"{slug}-{hashlib.sha1(str(topic_id).encode('utf-8')).hexdigest()[:6]}"
    dest = CONTENT_IMAGE_DIR / f"{slug}.jpg"
    sidecar = CONTENT_IMAGE_DIR / f"{slug}.json"
    rotate = 0
    if topic_id:
        rotate = int(hashlib.sha1(f"{topic_id}|{query}".encode("utf-8")).hexdigest()[:4], 16)
    if dest.exists() and dest.stat().st_size > 15000:
        try:
            from PIL import Image
            with Image.open(dest) as im:
                im.load()
            # Very small cached photo (old 1200px-thumb era or tiny
            # source) - re-fetch for a larger one instead of reusing it.
            if _image_max_dim(dest) >= 1000:
                info = load_json(sidecar, {})
                return {"status": "cache", "source": info.get("source", "cache"),
                        "url": info.get("url", ""), "title": info.get("title", ""),
                        "license": info.get("license", ""), "path": dest}
        except Exception:
            pass
    CONTENT_IMAGE_DIR.mkdir(parents=True, exist_ok=True)
    timeout = CFG.get("content_images_timeout_sec", 20)
    min_width = int(CFG.get("photo_min_width", 1200))
    # 1. Wikimedia Commons (primary - VM lo test chesam, 200 + valid JPEG)
    try:
        got = _fetch_from_candidates(_commons_candidates(query),
                                     "wikimedia commons", dest, sidecar,
                                     timeout, min_width, rotate=rotate,
                                     skip_urls=avoid_urls)
        if got:
            return got
    except Exception as e:
        print(f"  [content-img] Commons failed for '{query}': {str(e)[:120]}")
    # 2. Openverse fallback (Flickr hosts VM lo 429 isthayi - try chesi chudali)
    try:
        got = _fetch_from_candidates(_openverse_candidates(query),
                                     "openverse", dest, sidecar,
                                     timeout, min_width, rotate=rotate,
                                     skip_urls=avoid_urls)
        if got:
            return got
    except Exception as e:
        print(f"  [content-img] Openverse failed for '{query}': {str(e)[:120]}")
    # 3. Gradient fallback - photo ledu, video aagadu.
    return {"status": "fallback", "source": "gradient", "url": "",
            "title": "", "license": "", "path": None}
FONT_BOLD = "/usr/share/fonts/truetype/noto/NotoSansTelugu-Bold.ttf"
FONT_BLACK = "/usr/share/fonts/truetype/noto/NotoSansTelugu-Black.ttf"
FONT_REG = "/usr/share/fonts/truetype/noto/NotoSansTelugu-Regular.ttf"
# KINETIC v8 stylish fonts (merged final test): Noto Serif Telugu Black
# for Telugu body text (editorial / premium serif Black — the only
# stylish Telugu display face on this VM), Noto Serif Black for Latin.
FONT_SERIF_TELUGU_BLACK = "/usr/share/fonts/truetype/noto/NotoSerifTelugu-Black.ttf"
FONT_SERIF_LATIN_BLACK = "/usr/share/fonts/truetype/noto/NotoSerif-Black.ttf"
FONT_LATIN_BLACK = "/usr/share/fonts/truetype/noto/NotoSans-Black.ttf"
FONT_LATIN_BOLD = "/usr/share/fonts/truetype/dejavu/DejaVuSans-Bold.ttf"
FONT_LATIN_REG = "/usr/share/fonts/truetype/dejavu/DejaVuSans.ttf"


def split_by_script(line):
    """Line ni Telugu / Latin segments ga split chestundi.
    Oke line lo Telugu + English kalisi unte (ex: '... #Shorts'), prathi segment
    ki correct font vadali - lekapothe Latin chars boxes la kanipisthayi."""
    segs, cur, cur_tel = [], "", None
    for ch in line:
        is_tel = "\u0c00" <= ch <= "\u0c7f"
        if cur_tel is None:
            cur_tel = is_tel
        if is_tel != cur_tel:
            segs.append((cur, cur_tel))
            cur, cur_tel = ch, is_tel
        else:
            cur += ch
    if cur:
        segs.append((cur, cur_tel))
    return segs


def draw_mixed_line(draw, line, y, w, size_big, fill=(255, 255, 255),
                    black=False, stroke_width=2, shadow=False):
    """Mixed Telugu+Latin line ni center chesi, segment-wise correct font tho draw chestundi.
    black=True -> Noto Sans Telugu Black (thumbnail / What If question text).
    shadow=True -> 3D-look drop shadow (text konchem kinda, black offset
    tho depth vasthundi - true 3D rendering kadu, free 2D depth effect)."""
    segs = split_by_script(line)
    fonts = [font_for_line(s, size_big, bold=True, black=black) for s, _ in segs]
    widths = []
    for (s, _), f in zip(segs, fonts):
        bbox = draw.textbbox((0, 0), s, font=f)
        widths.append(bbox[2] - bbox[0])
    x = (w - sum(widths)) // 2
    xs = []
    for sw in widths:
        xs.append(x)
        x += sw
    if shadow:
        # Drop shadow pass first: solid black, offset down-right.
        dx, dy = max(3, int(size_big * 0.045)), max(4, int(size_big * 0.06))
        for (s, _), f, sx in zip(segs, fonts, xs):
            draw.text((sx + dx, y + dy), s, font=f, fill=(0, 0, 0))
    for (s, _), f, sw, sx in zip(segs, fonts, widths, xs):
        draw.text((sx, y), s, font=f, fill=fill,
                  stroke_width=stroke_width, stroke_fill=(0, 0, 0))


def font_for_line(line, size, bold=True, black=False):
    """Telugu line -> Noto Sans Telugu; Latin-only line (#Shorts, English) -> DejaVu.
    Telugu font lo Latin glyphs levu (boxes vasthayi), anduke idi kavali.
    black=True -> heaviest weight (Noto Sans Telugu Black) for What If
    thumbnail/question text."""
    from PIL import ImageFont
    has_telugu = any("\u0c00" <= ch <= "\u0c7f" for ch in line)
    try:
        if has_telugu:
            if black:
                return ImageFont.truetype(FONT_BLACK, size)
            return ImageFont.truetype(FONT_BOLD if bold else FONT_REG, size)
        return ImageFont.truetype(FONT_LATIN_BOLD if bold else FONT_LATIN_REG, size)
    except Exception:
        return ImageFont.load_default()


def _mixed_line_width(draw, line, size, black=False):
    """Mixed Telugu+Latin line yokka real pixel width (measured with the
    actual fonts, segment by segment). v3 wrapped by CHARACTER count -
    Telugu glyphs are wide, so 10 wrapped lines across the 142 topics
    were wider than the panel (worst +195px) and spilled past its edge.
    Width must be measured, never guessed from character count."""
    total = 0
    for seg, _ in split_by_script(line):
        f = font_for_line(seg, size, bold=True, black=black)
        bbox = draw.textbbox((0, 0), seg, font=f)
        total += bbox[2] - bbox[0]
    return total


def _wrap_by_width(draw, text, max_width, size, black=False):
    """Text ni pixel width batti wrap chestundi: words ni okkokka line lo
    cherusthu, prathi line width max_width datakunda chustundi. Telugu lo
    words spaces tho separate avthayi, kabatti space-split correct.
    Okka word ye max_width kanna peddaga unte adi okate line ga vasthundi
    (caller auto-fit tho font shrink cheyyali). Returns list of lines."""
    lines = []
    for para in str(text).split("\n"):
        words = para.split()
        if not words:
            lines.append("")
            continue
        cur = ""
        for w in words:
            trial = (cur + " " + w).strip() if cur else w
            if not cur or _mixed_line_width(draw, trial, size, black) <= max_width:
                cur = trial
            else:
                lines.append(cur)
                cur = w
        if cur:
            lines.append(cur)
    return lines or [""]


def load_json(path, default):
    if Path(path).exists():
        with open(path, encoding="utf-8") as f:
            return json.load(f)
    return default


def save_json(path, data):
    with open(path, "w", encoding="utf-8") as f:
        json.dump(data, f, ensure_ascii=False, indent=2)


CFG = load_config()


def ist_now():
    return datetime.now(timezone(timedelta(hours=5, minutes=30)))


def pick_next_topic(topics, used):
    """Never-repeat picker WITH category rotation.
    Consecutive videos are always different categories: last video yokka
    category ni vadili, vere category lo unna unused topic ni pick chestundi.
    Tollywood (cinema) was only one sample - 100 topics, 12 categories unnayi:
    stories 16, facts 14, motivation 12, cinema 11, comedy 8, health 7,
    tech 7, food 6, sports 5, history 5, culture 5, money 4.
    Returns (topic, cycle)."""
    by_id = {t["id"]: t for t in topics}
    last_cat = None
    if used:
        last = by_id.get(used[-1].get("topic_id", ""))
        last_cat = last["category"] if last else used[-1].get("category")
    used_ids = {e["topic_id"] for e in used}
    unused = [t for t in topics if t["id"] not in used_ids]
    if unused:
        # Vere category unte dani lo nunche pick cheyyi (rotation)
        diff = [t for t in unused if t["category"] != last_cat] if last_cat else unused
        pool = diff if diff else unused
        return pool[0], (len(used) // max(1, len(topics))) + 1
    # Bank exhausted: cycle+1, vere category tho malli start
    cycle = (len(used) // max(1, len(topics))) + 1
    start = len(used) % len(topics)
    ordered = topics[start:] + topics[:start]
    for t in ordered:
        if t["category"] != last_cat:
            return t, cycle
    return topics[start], cycle


def pick_style(used, fmt, topic=None, cycle=1):
    """Style = topic category ki match avvali (god-mode fix).
    Cycle 1: category-matched style. Cycle 2+ (same topic reused after the
    bank is exhausted): style rotates so the new video is genuinely different
    (otherwise the script hash would be identical and the run refuses)."""
    base = CATEGORY_STYLE.get((topic or {}).get("category", ""), "facts")
    if cycle and cycle > 1:
        idx = (STYLES.index(base) + (cycle - 1)) % len(STYLES)
        return STYLES[idx]
    return base


# Long format lo prathi point tarvata okka short, natural engagement line.
# Paragraphs of generic "deep thinking" filler kadu - okka line matrame.
LONG_POINT_TIE = [
    "ఈ విషయం మీకు ఎప్పుడైనా ఎదురైందా?",
    "దీని గురించి మీరు ఏమనుకుంటున్నారు?",
    "ఇది వింటే మీకు ఏం అనిపిస్తోంది?",
    "చివరి విషయం ఇదే - జాగ్రత్తగా వినండి.",
]


def _short_clause(text):
    """Compact-Shorts short form: first clause only, split on ' - '.
    Topics are written 'fact - elaboration', so the first clause is the
    core fact and the part after the dash is extra detail. If there is
    no dash, or the first clause is a fragment (< 4 words), keep the
    whole text - never cut mid-sentence at an arbitrary word."""
    parts = str(text).split(" - ", 1)
    first = parts[0].strip()
    return first if len(first.split()) >= 4 else str(text).strip()


def _compact_plan(topic):
    """Compact-Shorts spoken plan (user 2026-11-25: 25-30s, hard cap 30s).
    Returns the list of spoken texts: [hook, point1, point2, takeaway,
    CTA-short], with an optional 3rd point inserted before the takeaway.
    Each text is the first clause only (_short_clause) - the full 4
    points still appear in the video description, and Long format still
    uses all 4 points in full, so no fact is lost from the channel.
    Adaptive: estimate duration from expanded word count (numbers
    expand to full Telugu words, so count AFTER expansion) at the
    measured Piper raw pace * Shorts lift + 0.3s gaps. If the base plan
    is under 25s, add point 3 (short clause) only if the new estimate
    stays <= 29s. Sweep over all 142 topics (2026-11-25, v4 lift
    1.20x): median 23.9s, max 29.3s, 0 over 30s, 129/142 in 20-30s;
    the 13 under 20s are very short topics whose clauses are tiny
    even with p3.
    NOTE: expand_numbers_telugu is defined later in this file - this
    runs at call time (main), after the whole module is loaded, so
    the forward reference is fine."""
    points = topic["points"]
    takeaway = topic.get("takeaway", "")
    hook = _short_clause(topic["hook"])
    if "?" not in hook and "తెలుసా" not in hook:
        hook = hook + " తెలుసా?"
    texts = [hook, _short_clause(points[0]),
             _short_clause(points[1]) if len(points) > 1 else _short_clause(points[0])]
    if takeaway:
        texts.append("అంటే, " + _short_clause(takeaway))
    cta = CTA_END_SPOKEN_SHORT
    lift = CFG["piper_speedup_shorts"]
    rate = CFG["piper_raw_wps"] * lift

    def _est(words, nseg):
        return words / rate + 0.3 * (nseg - 1)

    words = sum(len(expand_numbers_telugu(t).split()) for t in texts)
    words += len(cta.split())
    nseg = len(texts) + 1
    if _est(words, nseg) < 25.0 and len(points) > 2:
        p3 = _short_clause(points[2])
        w3 = words + len(expand_numbers_telugu(p3).split())
        if _est(w3, nseg + 1) <= 29.0:
            texts = texts[:-1] + [p3, texts[-1]] if takeaway else texts + [p3]
    return texts + [cta]


def build_script(topic, style, fmt, compact=False):
    """God-mode script: hook + points (as written in topics.json) + takeaway
    + ONE short natural CTA. No generic opening/closing, no filler expand
    paragraphs. Short ~120-150 words (~50-60s). Long = same + one short
    engagement line per point + recap + takeaway (~300-400 words, ~2.5-3
    min - honest estimate; 5-8 min needs per-topic expanded scripts,
    NOT filler paragraphs).
    compact=True (Shorts 25-30s, hard cap 30s, user 2026-11-25): the
    _compact_plan short form - hook + first 2 points + takeaway + short
    CTA, each segment first clause only, 3rd point only if the estimate
    stays in band. ~45-55 expanded words -> ~25-30s at
    piper_speedup_shorts 1.20x. Full points stay in the description."""
    hook = topic["hook"]
    points = topic["points"]
    takeaway = topic.get("takeaway", "")
    if fmt == "long":
        body = []
        for i, p in enumerate(points):
            body.append(f"{p} {LONG_POINT_TIE[i % len(LONG_POINT_TIE)]}")
        recap = "గుర్తుంచుకోండి: " + "; ".join(points) + "."
        parts = [hook, "\n\n".join(body), recap]
        if takeaway:
            parts.append(f"చివరిగా: {takeaway}")
        parts.append(CTA_SHORT)
        script = "\n\n".join(parts)
    else:
        if compact:
            # Script = the same _compact_plan the segments use, so the
            # word estimate / content hash match what is actually spoken.
            script = " ".join(_compact_plan(topic))
        else:
            parts = [hook, " ".join(points)]
            if takeaway:
                parts.append(f"అంటే, {takeaway}")
            parts.append(CTA_SHORT)
            script = " ".join(parts)
    words = len(script.split())
    target_words = f"{words} words, ~{words/2.2:.0f} seconds (est.)" if fmt == "shorts" \
        else f"{words} words, ~{words/2.2/60:.1f} minutes (est.)"
    return script, target_words


def build_title(topic, style, fmt):
    title = topic["title"] + STYLE_TITLE_SUFFIX[style]
    if fmt == "shorts":
        title = title + " #Shorts"
    # YouTube title limit 100 chars - trim safely
    return title[:95]


def tag_to_hashtag(tag):
    """Topic tag -> YouTube hashtag: 'telugu cinema' -> #TeluguCinema,
    'tollywood' -> #Tollywood, 'never give up' -> #NeverGiveUp.
    Spaces/symbols teesesi, prathi word ni Title-Case chestundi."""
    words = re.sub(r"[^A-Za-z0-9 ]", " ", str(tag)).split()
    if not words:
        return ""
    return "#" + "".join(w.capitalize() for w in words)


def build_hashtags(topic, fmt):
    """Description hashtags: topic tags first, tarvata #Shorts (Shorts
    format ke), #NJKWorkz, tarvata generic tags. Duplicates teesestham
    (ex: topic tag 'telugu' -> #Telugu, generic #Telugu tho okate sari)."""
    tags = []
    for t in topic.get("tags", []):
        h = tag_to_hashtag(t)
        if h and h.lower() not in [x.lower() for x in tags]:
            tags.append(h)
    if fmt == "shorts" and "#shorts" not in [x.lower() for x in tags]:
        tags.append("#Shorts")
    if "#njkworkz" not in [x.lower() for x in tags]:
        tags.append("#NJKWorkz")
    for h in ("#Telugu", "#TeluguVideos", "#Entertainment", "#TeluguFacts"):
        if h.lower() not in [x.lower() for x in tags]:
            tags.append(h)
    return tags


def build_description(topic, style, fmt, title):
    takeaway = topic.get("takeaway", "")
    take_line = f"\n\nచివరిగా: {takeaway}" if takeaway else ""
    hashtags = " ".join(build_hashtags(topic, fmt))
    return (
        f"{title}\n\n{topic['hook']}\n\n"
        f"ఈ వీడియోలో: {'; '.join(topic['points'])}{take_line}\n\n"
        f"మీకు ఈ వీడియో నచ్చితే లైక్ చేయండి, షేర్ చేయండి, సబ్‌స్క్రైబ్ చేయండి.\n\n"
        f"Background Music: 'Carefree' by Kevin MacLeod (incompetech.com) — CC BY 4.0.\n\n"
        f"{hashtags}\n"
    )


def content_hash(topic_id, style, fmt, script):
    h = hashlib.sha256(f"{topic_id}|{style}|{fmt}|{script}".encode("utf-8")).hexdigest()
    return h[:16]


def _cinematic_enhance(photo):
    """Free cinematic grade for a content photo (Pillow only, no new deps).
    Brighter + more colourful + sharper, with a subtle warm film tone.
    This only grades FREE CC photos (Wikimedia Commons / Openverse) -
    no copyrighted movie stills, posters or trailer frames are used
    anywhere in this project. Returns an RGB image."""
    from PIL import Image, ImageEnhance
    img = photo.convert("RGB")
    if not CFG.get("photo_enhance", True):
        return img
    img = ImageEnhance.Brightness(img).enhance(1.10)
    img = ImageEnhance.Color(img).enhance(1.22)
    img = ImageEnhance.Contrast(img).enhance(1.12)
    img = ImageEnhance.Sharpness(img).enhance(1.40)
    r, g, b = img.split()
    r = r.point(lambda v: min(255, int(v * 1.04 + 3)))
    b = b.point(lambda v: int(v * 0.96))
    return Image.merge("RGB", (r, g, b))


def _add_vignette(img):
    """Subtle dark corners (film look). Text sits in the centre on its
    own panel, so the vignette never touches readability."""
    from PIL import Image, ImageDraw, ImageFilter
    w, h = img.size
    mask = Image.new("L", (w, h), 0)
    d = ImageDraw.Draw(mask)
    d.ellipse([-w * 0.30, -h * 0.30, w * 1.30, h * 1.30], fill=255)
    mask = mask.filter(ImageFilter.GaussianBlur(min(w, h) // 6))
    black = Image.new("RGB", (w, h), (0, 0, 0))
    return Image.composite(img, black, mask)


def make_image(text, size, colors, out_path, title_text="", bg_image=None,
               accent=None, category_label=None, number=None):
    """Pillow frame - content-adaptive trendy text (2026-11-25).
    Title is bigger/bolder in the style's accent colour with an accent
    underline bar, a category chip (STORY/FACTS/CINEMA/...) sits on top,
    and the text panel has an accent border - so every category looks
    different, not the same white text on every video. Body text stays
    white on the dark panel (alpha 200) so Telugu stays readable.
    bg_image: cinematic-graded photo, light tint (config 28) + vignette.
    number: list-format point number (1/2/3) - a big white numeral on a
    dark chapter card above the text panel, reel-style. None = no card.
    Returns path."""
    from PIL import Image, ImageDraw, ImageFont, ImageOps
    w, h = size
    accent = accent or (255, 201, 60)
    # v4: pixel-width wrapping + auto-fit (see _wrap_by_width).
    # v3 wrapped by character count (22 chars) - measured 10 lines
    # across the 142 topics were wider than the panel (worst +195px).
    # Panel inner width = panel (w-72) minus 48px text padding.
    md = ImageDraw.Draw(Image.new("RGB", (w, h)))
    max_text_w = w - 72 - 48
    size_big = int(w * 0.065)
    title_size = int(w * 0.082)
    # List-format number card (2026-11-25): big white numeral on a dark
    # panel above the text panel, reel chapter-card style.
    badge_h = int(w * 0.19) if number is not None else 0
    badge_space = badge_h + 84 if number is not None else 0

    def _layout(sb, ts):
        tl = _wrap_by_width(md, title_text, max_text_w, ts) if title_text else []
        bl = _wrap_by_width(md, text, max_text_w, sb)
        tlh = int(w * 0.108)
        lh = int(w * 0.085)
        ch = int(w * 0.058) if category_label else 0
        bh = 8 if tl else 0
        th = (ch + (18 if ch else 0) + len(tl) * tlh
              + (bh + 16 if tl else 0) + len(bl) * lh)
        return tl, bl, tlh, lh, ch, bh, th

    title_lines, body_lines, title_line_h, line_h, chip_h, bar_h, total_h = \
        _layout(size_big, title_size)
    # Auto-fit: total height frame lo pattakapothe fonts ni 0.9x shrink
    # chesi malli wrap cheyyi (max 3 tries). Single long words kuda
    # panel lo pattali - longest word in the bank is 714px < 960px,
    # so the base sizes already fit; idi safety net. Number card unte
    # daani height kuda kalipi chudali.
    _tries = 0
    while total_h + badge_space > h - 120 and _tries < 3:
        size_big = int(size_big * 0.9)
        title_size = int(title_size * 0.9)
        title_lines, body_lines, title_line_h, line_h, chip_h, bar_h, total_h = \
            _layout(size_big, title_size)
        _tries += 1
    y = max(60, (h - total_h) // 2)
    if number is not None:
        # Number card needs headroom above the panel.
        y = max(60 + badge_space, y)

    if bg_image and Path(bg_image).exists():
        # Photo background: cinematic grade first, then cover-crop with
        # the subject slightly above centre (faces/subjects usually sit
        # in the upper half - dead-centre crop cuts them in portrait),
        # a LIGHT full-frame tint (was 60, now config 28) + vignette.
        photo = _cinematic_enhance(Image.open(bg_image))
        photo = ImageOps.fit(photo, (w, h), Image.LANCZOS,
                             centering=(0.5, 0.35))
        photo = _add_vignette(photo)
        img = photo.convert("RGBA")
        overlay = Image.new("RGBA", (w, h), (0, 0, 0, 0))
        od = ImageDraw.Draw(overlay)
        od.rectangle([0, 0, w, h],
                     fill=(0, 0, 0, int(CFG.get("photo_tint_alpha", 28))))
        img = Image.alpha_composite(img, overlay).convert("RGBA")
    else:
        img = Image.new("RGB", (w, h)).convert("RGBA")
        c1, c2 = colors
        draw0 = ImageDraw.Draw(img)
        for yy in range(h):
            t = yy / max(1, h)
            r = int(c1[0] + (c2[0] - c1[0]) * t)
            g = int(c1[1] + (c2[1] - c1[1]) * t)
            b = int(c1[2] + (c2[2] - c1[2]) * t)
            draw0.line([(0, yy), (w, yy)], fill=(r, g, b))
        draw0.ellipse([w * 0.7, -h * 0.1, w * 1.2, h * 0.35],
                      outline=(255, 255, 255), width=6)
    # Text panel (all backgrounds): dark fill + accent border.
    # v4: alpha 200 (was 175) - a bright photo's own baked text showed
    # through the panel.
    ov = Image.new("RGBA", (w, h), (0, 0, 0, 0))
    od = ImageDraw.Draw(ov)
    od.rounded_rectangle([36, y - 34, w - 36, y + total_h + 34],
                         radius=28, fill=(0, 0, 0, 200),
                         outline=accent + (255,), width=4)
    img = Image.alpha_composite(img, ov).convert("RGB")
    draw = ImageDraw.Draw(img)
    if number is not None:
        # Chapter card: dark panel + accent border + big white numeral.
        # Panel top edge is y-34; badge sits 16px above it.
        bw = badge_h
        bx0 = (w - bw) // 2
        by0 = y - 34 - 16 - badge_h
        draw.rounded_rectangle([bx0, by0, bx0 + bw, by0 + badge_h],
                               radius=36, fill=(8, 18, 38),
                               outline=accent, width=5)
        try:
            nf = ImageFont.truetype(FONT_LATIN_BOLD, int(badge_h * 0.62))
        except Exception:
            nf = ImageFont.load_default()
        ntxt = str(number)
        nb = draw.textbbox((0, 0), ntxt, font=nf)
        draw.text((bx0 + (bw - (nb[2] - nb[0])) // 2 - nb[0],
                   by0 + (badge_h - (nb[3] - nb[1])) // 2 - nb[1]),
                  ntxt, font=nf, fill=(255, 255, 255))
    if category_label:
        try:
            cf = ImageFont.truetype(FONT_LATIN_BOLD, int(w * 0.038))
        except Exception:
            cf = ImageFont.load_default()
        bbox = draw.textbbox((0, 0), category_label, font=cf)
        cw = (bbox[2] - bbox[0]) + int(w * 0.05)
        cx0 = (w - cw) // 2
        draw.rounded_rectangle([cx0, y, cx0 + cw, y + chip_h],
                               radius=int(chip_h * 0.45), fill=accent)
        draw.text((cx0 + (cw - (bbox[2] - bbox[0])) // 2,
                   y + (chip_h - (bbox[3] - bbox[1])) // 2 - bbox[1]),
                  category_label, font=cf, fill=(0, 0, 0))
        y += chip_h + 18
    for line in title_lines:
        # What If style (2026-11-25): the title/question is WHITE bold
        # (accent underline bar below carries the category colour).
        # shadow=True -> 3D-look drop shadow (depth, not true 3D).
        draw_mixed_line(draw, line, y, w, title_size, fill=(255, 255, 255),
                        shadow=True)
        y += title_line_h
    if title_lines:
        bx0 = (w - int(w * 0.30)) // 2
        draw.rectangle([bx0, y + 4, bx0 + int(w * 0.30), y + 4 + bar_h],
                       fill=accent)
        y += bar_h + 16
    for line in body_lines:
        draw_mixed_line(draw, line, y, w, size_big)
        y += line_h
    # JPEG thumbnails were saved at Pillow's default quality 75 - a
    # clarity killer. PNG frames are lossless, so this only affects .jpg.
    if str(out_path).lower().endswith((".jpg", ".jpeg")):
        img.save(out_path, quality=92)
    else:
        img.save(out_path)
    return out_path


# ---------------------------------------------------------------------------
# KINETIC TYPOGRAPHY v7 (2026-12-05) — Jesse Rurka reel style (Dgkxd-5iY6Z)
# Full spec: KINETIC_STYLE.md. Summary of the look:
#   black bg, white/grey text, ONE lime accent #C6FF00 for the spoken
#   keyword + its underline; one short sentence per screen, upper third
#   (Shorts) or left half (Long); evidence photo panel below / right,
#   tilted -2 deg, soft shadow, slow PIL-level zoom drift; hard cuts
#   every 1-2 s (word chunks), no bg music, voice only.
# How it works with the existing stack (Pillow frames + ffmpeg concat):
#   a segment is NOT one frame any more. make_kinetic_frames() splits
#   its display text into word chunks (~1.5 s each) and renders one PNG
#   per chunk: words already "spoken" are white (keyword lime +
#   underline), words not yet spoken are grey. The frames are then
#   concatenated by the existing render_video_synced() — with Ken Burns
#   forced OFF for kinetic runs (main() does that), so the chunk change
#   is a hard cut, exactly like the reel. Segment duration = voice
#   duration, unchanged, so voice sync is untouched.
# HONEST LIMIT: this is per-word chunk highlighting on static frames,
# NOT per-phoneme lip-sync and NOT true 3D animation. The 3D cube /
# ring / calendar in the reel are approximated by the tilted evidence
# panel + zoom drift, not by a real 3D render (that needs Blender /
# paid AI video, not in this free build).
# ---------------------------------------------------------------------------
KINETIC_BG = (0, 0, 0)
KINETIC_LIME = (198, 255, 0)
KINETIC_WHITE = (255, 255, 255)
KINETIC_GREY = (158, 158, 158)
KINETIC_DIM = (112, 112, 112)
KINETIC_PANEL = (18, 18, 18)
KINETIC_GRID = (26, 26, 26)
_KINETIC_STOPWORDS = {
    "అంటే", "ఇది", "అది", "ఇవి", "అవి", "మీకు", "మనం", "మన", "ఒక",
    "ఒకటి", "ఈ", "ఆ", "ఈ", "కానీ", "మరియు", "లో", "కి", "ను", "తో",
    "చేసి", "ఉంది", "ఉంటుంది", "ఉంటాయి", "ఉన్నారు", "ఎందుకు", "ఎలా",
    "ఏమిటి", "ఏది", "ఎప్పుడు", "ఎక్కడ", "తెలుసా", "చెప్పండి", "చేయండి",
    "వల్ల", "కోసం", "గురించి", "తర్వాత", "ముందు", "అప్పుడు", "ఇప్పుడు",
    "కూడా", "మాత్రమే", "చాలా", "కొన్ని", "అన్ని", "ప్రతి", "మీ", "నా",
    "the", "a", "an", "and", "or", "of", "to", "in", "is", "are",
}


def _kinetic_accent():
    """config kinetic_accent hex -> (r, g, b). Default lime #C6FF00."""
    h = str(CFG.get("kinetic_accent", "#C6FF00")).lstrip("#")
    try:
        return (int(h[0:2], 16), int(h[2:4], 16), int(h[4:6], 16))
    except Exception:
        return KINETIC_LIME


def pick_keyword(text):
    """The ONE word to highlight lime in a segment: a number first
    (reel highlights '167', '41'), else the longest content word.
    Stopwords / tiny words are never the keyword."""
    m = re.search(r"\d[\d,]*", str(text))
    if m:
        return m.group(0)
    words = re.findall(r"[\u0c00-\u0c7fA-Za-z0-9]+", str(text))
    cands = [w for w in words if w not in _KINETIC_STOPWORDS and len(w) >= 3]
    if cands:
        return max(cands, key=len)
    return words[0] if words else ""


# ---------------------------------------------------------------------------
# KINETIC v8 MERGED FINAL STYLE (2026-12-06, user approved "Nice yes").
# Ports the approved test renderers in output/kinetic-test/ into the
# generator so EVERY video gets the final look automatically:
#   render_stylish.py -> badge v2 + Noto Serif Telugu Black + keyword
#     gradient + glow + underline + word drop shadows
#   render_epic.py / render_final.py -> per-beat picture list, each picture
#     entering with a 3D rotate-and-stop (75deg -> 0deg over 1.2s,
#     smoothstep, perspective warp, lime border, soft shadow, then stop
#     front-facing for the rest of the beat; hard cut at beat boundaries)
# Performance: the text+badge base layer is rendered ONCE per chunk (beat)
# and reused for every sub-frame of that beat; the badge is cached once
# per frame size; card shadows are cached per rounded angle (the same
# angle sequence repeats every beat). The perspective warp is done on
# the card's bounding box only, not the full frame (~3x faster than the
# test scripts' full-frame transform — same pixels out).
# ---------------------------------------------------------------------------
KINETIC_ROTATE_DUR = 1.2       # seconds of rotation at the start of a beat
KINETIC_START_ANGLE_DEG = 75.0
KINETIC_CAM_DIST = 1800.0
KINETIC_TAGLINE = "E V E R Y   F R A M E   •   A   U N I Q U E   W O R L D"
_BADGE_CACHE = {}
_CARD_SHADOW_CACHE = {}


def _kinetic_serif_font(line, size):
    """Kinetic v8 text font: Telugu -> Noto Serif Telugu Black, Latin ->
    Noto Serif Black (the test renderers used the Serif Black face for
    everything, digits included). Falls back to the old Sans Black."""
    from PIL import ImageFont
    has_telugu = any("\u0c00" <= ch <= "\u0c7f" for ch in line)
    try:
        if has_telugu:
            return ImageFont.truetype(FONT_SERIF_TELUGU_BLACK, size)
        return ImageFont.truetype(FONT_SERIF_LATIN_BLACK, size)
    except Exception:
        return ImageFont.truetype(FONT_BLACK, size)


def _kinetic_word_width(draw, word, size):
    """Measured pixel width of one word with the kinetic Serif fonts,
    segment by segment (Telugu/Latin split, same fonts as drawing)."""
    total = 0
    for seg, _ in split_by_script(word):
        f = _kinetic_serif_font(seg, size)
        bbox = draw.textbbox((0, 0), seg, font=f)
        total += bbox[2] - bbox[0]
    return total


def _gradient_text(size, text_parts, font_path=FONT_LATIN_BLACK, spacing=6):
    """Render text parts with per-part vertical gradients + wide letter
    spacing. Ported from render_stylish.py (badge v2). Returns RGBA."""
    from PIL import Image, ImageDraw, ImageFont
    font = ImageFont.truetype(font_path, size)
    tmp = Image.new("RGBA", (10, 10))
    td = ImageDraw.Draw(tmp)
    widths = []
    for text, _, _ in text_parts:
        w = 0
        for ch in text:
            w += td.textbbox((0, 0), ch, font=font)[2] + spacing
        widths.append(w)
    total_w = sum(widths) + 16 * (len(text_parts) - 1)
    bbox = td.textbbox((0, 0), "NJKWORKZ", font=font)
    th = bbox[3] - bbox[1]
    img = Image.new("RGBA", (total_w, th + 8), (0, 0, 0, 0))
    x = 0
    for (text, top, bot), pw in zip(text_parts, widths):
        grad = Image.new("RGBA", (pw, th + 8))
        gd = ImageDraw.Draw(grad)
        for yy in range(th + 8):
            t = yy / max(1, th + 7)
            gd.line([(0, yy), (pw, yy)],
                    fill=tuple(int(top[i] + (bot[i] - top[i]) * t)
                               for i in range(3)) + (255,))
        mask = Image.new("L", (pw, th + 8), 0)
        md = ImageDraw.Draw(mask)
        cx = 0
        for ch in text:
            md.text((cx, -bbox[1]), ch, font=font, fill=255)
            cx += md.textbbox((0, 0), ch, font=font)[2] + spacing
        img.paste(grad, (x, 0), mask)
        x += pw + 16
    return img


def _badge_layer(w, h, scale=1.0):
    """Badge v2 as a cached full-frame transparent layer (pill + emblem +
    gradient text + tagline). Ported from render_stylish.py
    draw_logo_badge_v2; all geometry scaled from the 1080x1920 original.
    Cached per (w, h, scale) — identical on every frame, rendered once."""
    from PIL import Image, ImageDraw, ImageFilter, ImageFont
    key = (w, h, round(float(scale), 2))
    if key in _BADGE_CACHE:
        return _BADGE_CACHE[key]
    if len(_BADGE_CACHE) > 4:
        _BADGE_CACHE.clear()
    accent = _kinetic_accent()
    lime = tuple(accent)
    red_top, red_bot = (245, 32, 42), (130, 4, 12)
    bw, bh = int(780 * scale), int(104 * scale)
    bx, by = (w - bw) // 2, int(36 * scale)
    layer = Image.new("RGBA", (w, h), (0, 0, 0, 0))
    # Double glow: red halo + lime halo.
    for col, alpha, blur, pad in [((232, 28, 38), 90, int(22 * scale), int(14 * scale)),
                                  (lime, 60, int(12 * scale), int(8 * scale))]:
        glow = Image.new("RGBA", (w, h), (0, 0, 0, 0))
        ImageDraw.Draw(glow).rounded_rectangle(
            [bx - pad, by - pad, bx + bw + pad, by + bh + pad],
            radius=int(52 * scale), fill=col + (alpha,))
        layer.alpha_composite(glow.filter(ImageFilter.GaussianBlur(max(1, blur))))
    # Pill body: vertical red gradient.
    pill = Image.new("RGBA", (bw, bh), (0, 0, 0, 0))
    pd = ImageDraw.Draw(pill)
    for yy in range(bh):
        t = yy / max(1, bh - 1)
        pd.line([(0, yy), (bw, yy)],
                fill=tuple(int(red_top[i] + (red_bot[i] - red_top[i]) * t)
                           for i in range(3)) + (255,))
    mask = Image.new("L", (bw, bh), 0)
    ImageDraw.Draw(mask).rounded_rectangle([0, 0, bw - 1, bh - 1],
                                           radius=int(52 * scale), fill=255)
    pill.putalpha(mask)
    layer.alpha_composite(pill, (bx, by))
    d = ImageDraw.Draw(layer)
    d.rounded_rectangle([bx, by, bx + bw, by + bh], radius=int(52 * scale),
                        outline=lime, width=max(3, int(4 * scale)))
    d.rounded_rectangle([bx + 6, by + 6, bx + bw - 6, by + bh - 6],
                        radius=int(46 * scale), outline=(0, 0, 0, 180), width=2)
    # Emblem: bigger disc, fully left, clear gap before the text.
    ex, ey, er = bx + int(62 * scale), by + bh // 2, int(38 * scale)
    d.ellipse([ex - er, ey - er, ex + er, ey + er], fill=(8, 8, 8, 255),
              outline=(255, 255, 255, 255), width=4)
    d.arc([ex - er - 8, ey - er - 14, ex + er + 8, ey + er + 2],
          start=200, end=340, fill=(255, 255, 255, 255), width=6)
    d.rounded_rectangle([ex - er - 10, ey - 2, ex - er + 2, ey + 20],
                        radius=5, fill=(255, 255, 255, 255))
    d.rounded_rectangle([ex + er - 2, ey - 2, ex + er + 10, ey + 20],
                        radius=5, fill=(255, 255, 255, 255))
    d.polygon([(ex - 9, ey - 16), (ex - 9, ey + 17), (ex + 17, ey + 1)],
              fill=(255, 255, 255, 255))
    # Text: NJK white gradient, WORKZ lime gradient, wide spacing.
    txt = _gradient_text(int(58 * scale),
                         [("NJK", (255, 255, 255), (200, 200, 200)),
                          ("WORKZ", lime, (120, 190, 0))],
                         font_path=FONT_LATIN_BLACK, spacing=8)
    layer.alpha_composite(txt, (ex + er + int(26 * scale),
                                by + (bh - txt.height) // 2 - 2))
    # Tagline under the badge.
    tag = ImageFont.truetype(FONT_LATIN_BLACK, max(12, int(22 * scale)))
    tb = d.textbbox((0, 0), KINETIC_TAGLINE, font=tag)
    d.text(((w - (tb[2] - tb[0])) // 2 - tb[0], by + bh + int(10 * scale)),
           KINETIC_TAGLINE, font=tag, fill=(170, 170, 170, 255))
    _BADGE_CACHE[key] = layer
    return layer


def _draw_logo_badge_v2(img, w, h, scale=1.0):
    """Composite the cached badge v2 layer onto an RGBA frame."""
    img.alpha_composite(_badge_layer(w, h, scale))
    return img


def _badge_bottom(fmt, scale):
    """Y just below badge v2 + tagline — the kinetic text starts here."""
    bh = int(104 * scale)
    by = int(36 * scale)
    return by + bh + int(10 * scale) + max(12, int(22 * scale))


# --- 3D rotate-and-stop (ported from render_epic.py / render_title.py) ---
def _kinetic_angle_at(t_in_beat, rotate_dur=KINETIC_ROTATE_DUR):
    """Y-rotation angle (radians) at t seconds into a beat: 75deg -> 0deg
    over rotate_dur with a smoothstep ease-out, then STOPS at 0."""
    if t_in_beat >= rotate_dur:
        return 0.0
    u = max(0.0, min(1.0, t_in_beat / rotate_dur))
    ease = 3 * u * u - 2 * u * u * u
    return math.radians(KINETIC_START_ANGLE_DEG * (1.0 - ease))


def _kinetic_project_card(theta, cx, cy, hw, hh, cam_dist=KINETIC_CAM_DIST):
    """Project the card's 4 corners under a Y-rotation (perspective)."""
    out = []
    for x, y in [(-hw, -hh), (hw, -hh), (hw, hh), (-hw, hh)]:
        xr = x * math.cos(theta)
        zr = -x * math.sin(theta)
        f = cam_dist / (cam_dist + zr)
        out.append((cx + xr * f, cy + y * f))
    return out


def _solve_linear(A, b):
    """Solve A x = b (small dense system) by Gaussian elimination with
    partial pivoting. Pure python — no numpy dependency in generator.py."""
    n = len(b)
    M = [list(map(float, row)) + [float(b[i])] for i, row in enumerate(A)]
    for col in range(n):
        piv = max(range(col, n), key=lambda r: abs(M[r][col]))
        if abs(M[piv][col]) < 1e-12:
            raise ValueError("singular matrix")
        M[col], M[piv] = M[piv], M[col]
        for r in range(col + 1, n):
            f = M[r][col] / M[col][col]
            for c in range(col, n + 1):
                M[r][c] -= f * M[col][c]
    x = [0.0] * n
    for i in range(n - 1, -1, -1):
        s = M[i][n] - sum(M[i][j] * x[j] for j in range(i + 1, n))
        x[i] = s / M[i][i]
    return x


def _kinetic_find_coeffs(target, source):
    """Perspective coefficients mapping source rect -> target quad."""
    matrix = []
    for p1, p2 in zip(target, source):
        matrix.append([p1[0], p1[1], 1, 0, 0, 0, -p2[0] * p1[0], -p2[0] * p1[1]])
        matrix.append([0, 0, 0, p1[0], p1[1], 1, -p2[1] * p1[0], -p2[1] * p1[1]])
    return _solve_linear(matrix, [c for p in source for c in p])


def _kinetic_warp_photo(photo, quad, brightness):
    """Perspective-warp photo onto quad. Returns (warped RGBA, mask,
    (x0, y0)) sized to the quad's bounding box only — same pixels as a
    full-frame warp, ~3x faster."""
    from PIL import Image, ImageDraw, ImageEnhance
    xs = [p[0] for p in quad]
    ys = [p[1] for p in quad]
    x0, y0 = int(min(xs)), int(min(ys))
    x1, y1 = int(max(xs)) + 1, int(max(ys)) + 1
    bw, bh = max(1, x1 - x0), max(1, y1 - y0)
    local = [(x - x0, y - y0) for x, y in quad]
    sw, sh = photo.size
    coeffs = _kinetic_find_coeffs(local, [(0, 0), (sw, 0), (sw, sh), (0, sh)])
    warped = photo.transform((bw, bh), Image.PERSPECTIVE, coeffs, Image.BICUBIC)
    if brightness < 0.99:
        warped = ImageEnhance.Brightness(warped).enhance(brightness)
    mask = Image.new("L", (bw, bh), 0)
    ImageDraw.Draw(mask).polygon(local, fill=255)
    return warped.convert("RGBA"), mask, (x0, y0)


def _kinetic_card_box(size, fmt):
    """Evidence card geometry (centre + half-size). Shorts: 960x640 card
    centred at (540, 1320) — the approved final-test layout. Long: same
    3:2 card centred in the right-hand evidence zone."""
    w, h = size
    if fmt == "long":
        return 1420, 540, 410, 273
    return w // 2, 1320, 480, 320


def _kinetic_card_shadow(w, h, cx, cy, hw, hh, theta):
    """Soft shadow under the card at a given rotation angle. Cached per
    rounded angle — the same angle sequence repeats every beat."""
    from PIL import Image, ImageDraw, ImageFilter
    key = (w, h, cx, cy, hw, hh, round(math.degrees(theta), 1))
    if key in _CARD_SHADOW_CACHE:
        return _CARD_SHADOW_CACHE[key]
    if len(_CARD_SHADOW_CACHE) > 64:
        _CARD_SHADOW_CACHE.clear()
    shadow = Image.new("RGBA", (w, h), (0, 0, 0, 0))
    sd = ImageDraw.Draw(shadow)
    sw = hw * abs(math.cos(theta)) * 0.95
    sd.rounded_rectangle([cx - sw, cy - hh + 34, cx + sw, cy + hh + 34],
                         radius=24, fill=(0, 0, 0, 160))
    shadow = shadow.filter(ImageFilter.GaussianBlur(18))
    _CARD_SHADOW_CACHE[key] = shadow
    return shadow


def _kinetic_compose_card(base_img, fitted_photo, size, fmt, theta, zoom=1.0):
    """Copy a base layer and composite one rotated card frame onto it:
    shadow + perspective-warped photo + lime border. fitted_photo must
    already be fitted to (hw*2, hh*2) for this beat (done once per beat,
    not per sub-frame). Returns a new RGBA image; base_img untouched."""
    from PIL import Image, ImageDraw
    w, h = size
    accent = _kinetic_accent()
    cx, cy, hw, hh = _kinetic_card_box(size, fmt)
    hw, hh = int(hw * zoom), int(hh * zoom)
    img = base_img.copy()
    img.alpha_composite(_kinetic_card_shadow(w, h, cx, cy, hw, hh, theta))
    quad = _kinetic_project_card(theta, cx, cy, hw, hh)
    brightness = 0.55 + 0.45 * abs(math.cos(theta))
    warped, mask, (x0, y0) = _kinetic_warp_photo(fitted_photo, quad, brightness)
    img.paste(warped, (x0, y0), mask)
    ImageDraw.Draw(img).line(quad + [quad[0]], fill=tuple(accent), width=6,
                             joint="curve")
    return img


def _kinetic_draw_dark_card(img, size, fmt, keyword):
    """No-photo fallback card: dark panel + keyword in big lime text,
    same box/border as the photo card (front-facing, no rotation)."""
    from PIL import Image, ImageDraw, ImageFont
    w, h = size
    accent = _kinetic_accent()
    cx, cy, hw, hh = _kinetic_card_box(size, fmt)
    d = ImageDraw.Draw(img)
    d.rounded_rectangle([cx - hw, cy - hh, cx + hw, cy + hh], radius=18,
                        fill=KINETIC_PANEL + (255,))
    d.rounded_rectangle([cx - hw, cy - hh, cx + hw, cy + hh], radius=18,
                        outline=tuple(accent), width=6)
    kw = keyword or ""
    if kw:
        ksize = max(40, int(hw * 2 * 0.11))
        try:
            kf = ImageFont.truetype(FONT_BLACK, ksize)
        except Exception:
            kf = ImageFont.load_default()
        kb = d.textbbox((0, 0), kw, font=kf)
        d.text((cx - (kb[2] - kb[0]) // 2 - kb[0],
                cy - (kb[3] - kb[1]) // 2 - kb[1]),
               kw, font=kf, fill=tuple(accent))
    return img


def _kinetic_base_image(text, size, fmt="shorts", spoken_words=0, keyword="",
                        number=None, badge=True, title_text=""):
    """Base layer (RGBA): black bg + faint grid + badge v2 + Serif kinetic
    text. NO evidence card — the caller composites the card (static or
    rotate-and-stop) on top. Rendered ONCE per chunk (beat) and reused
    for every sub-frame of that beat.
    Text: Noto Serif Telugu Black (88px Shorts / 76px Long, line height
    1.30x), centred per line. Every word gets a soft drop shadow; the
    spoken keyword gets a white->lime vertical gradient fill + lime glow
    + 8px lime underline. Unspoken words stay grey."""
    from PIL import Image, ImageDraw, ImageFilter, ImageFont
    w, h = size
    accent = _kinetic_accent()
    img = Image.new("RGBA", (w, h), KINETIC_BG + (255,))
    draw = ImageDraw.Draw(img)
    step = 120
    for gx in range(0, w, step):
        draw.line([(gx, 0), (gx, h)], fill=KINETIC_GRID + (255,), width=1)
    for gy in range(0, h, step):
        draw.line([(0, gy), (w, gy)], fill=KINETIC_GRID + (255,), width=1)
    if fmt == "long":
        tx0, tw = 90, 820
        text_size = 76
        card_top = h  # text is left, card is right — no vertical limit
        badge_scale = 0.8
    else:
        tx0, tw = 72, w - 144
        text_size = 88
        _, card_cy, _, card_hh = _kinetic_card_box(size, fmt)
        card_top = card_cy - card_hh
        badge_scale = 1.0
    # Badge v2 on top of every frame (replaces the old plain title_text
    # line). Text starts below badge + tagline, as in the final test.
    y = _badge_bottom(fmt, badge_scale) + 58 if badge else (170 if fmt == "long" else 150)
    if badge:
        _draw_logo_badge_v2(img, w, h, badge_scale)
    elif title_text:
        # Old layout only (badge off): plain lime title line, as v7 did.
        tsize = max(28, int(w * 0.032))
        draw_mixed_line(draw, title_text, y, w, tsize, fill=tuple(accent))
        y += int(tsize * 1.6)
    # Number chip (list topics): lime numeral above the body text.
    if number is not None:
        nsize = int(text_size * 1.15)
        try:
            nf = ImageFont.truetype(FONT_SERIF_LATIN_BLACK, nsize)
        except Exception:
            nf = ImageFont.load_default()
        draw.text((tx0, y), str(number), font=nf, fill=tuple(accent))
        y += int(nsize * 1.3)
    # Wrap + auto-fit with the Serif fonts (measured, never guessed).
    md = ImageDraw.Draw(Image.new("RGB", (w, h)))
    text_zone_h = (card_top - 40 - y) if fmt == "shorts" else (h - 160 - y)
    lines = _kinetic_wrap_lines(md, text, tw, text_size)
    line_h = int(text_size * 1.30)
    _tries = 0
    while len(lines) * line_h > max(60, text_zone_h) and _tries < 3:
        text_size = int(text_size * 0.9)
        line_h = int(text_size * 1.30)
        lines = _kinetic_wrap_lines(md, text, tw, text_size)
        _tries += 1
    # Layout pass: word positions, fills, keyword flags.
    layout = []
    word_idx = 0
    space_w = _kinetic_word_width(md, " ", text_size)
    for line in lines:
        widths = [_kinetic_word_width(md, wd, text_size) for wd in line]
        total_w = sum(widths) + space_w * max(0, len(line) - 1)
        x = tx0 + max(0, (tw - total_w) // 2)
        for wd, wd_w in zip(line, widths):
            spoken = word_idx < spoken_words
            is_kw = (wd == keyword) and keyword != ""
            if is_kw:
                fill = tuple(accent) if spoken else (110, 110, 110)
            else:
                fill = KINETIC_WHITE if spoken else KINETIC_GREY
            layout.append((wd, x, y, wd_w, fill, is_kw and spoken))
            x += wd_w + space_w
            word_idx += 1
        y += line_h
    # Pass 1: one shadow layer for ALL words (offset, black), blurred once.
    shadow = Image.new("RGBA", (w, h), (0, 0, 0, 0))
    sd = ImageDraw.Draw(shadow)
    for wd, x, yy, _, _, _ in layout:
        for seg, _ in split_by_script(wd):
            f = _kinetic_serif_font(seg, text_size)
            sd.text((x + 3, yy + 4), seg, font=f, fill=(0, 0, 0, 200))
            x += sd.textbbox((0, 0), seg, font=f)[2]
    img.alpha_composite(shadow.filter(ImageFilter.GaussianBlur(2)))
    # Pass 2: one glow layer for spoken keywords only, blurred once.
    kw_items = [(wd, x, yy) for wd, x, yy, _, _, is_kw in layout if is_kw]
    if kw_items:
        glow = Image.new("RGBA", (w, h), (0, 0, 0, 0))
        gd = ImageDraw.Draw(glow)
        for wd, x, yy in kw_items:
            for seg, _ in split_by_script(wd):
                f = _kinetic_serif_font(seg, text_size)
                gd.text((x, yy), seg, font=f, fill=tuple(accent) + (120,))
                x += gd.textbbox((0, 0), seg, font=f)[2]
        img.alpha_composite(glow.filter(ImageFilter.GaussianBlur(10)))
    # Pass 3: the words themselves (keyword = white->lime gradient).
    d2 = ImageDraw.Draw(img)
    for wd, x, yy, wd_w, fill, is_kw in layout:
        if is_kw:
            xx = x
            for seg, _ in split_by_script(wd):
                f = _kinetic_serif_font(seg, text_size)
                bb = d2.textbbox((0, 0), seg, font=f)
                sw, sh = bb[2] - bb[0], bb[3] - bb[1]
                grad = Image.new("RGBA", (max(1, sw), max(1, sh)))
                gd = ImageDraw.Draw(grad)
                for yyy in range(max(1, sh)):
                    t = yyy / max(1, sh - 1)
                    c = tuple(int(255 + (accent[i] - 255) * t) for i in range(3))
                    gd.line([(0, yyy), (sw, yyy)], fill=c + (255,))
                msk = Image.new("L", (max(1, sw), max(1, sh)), 0)
                ImageDraw.Draw(msk).text((-bb[0], -bb[1]), seg, font=f, fill=255)
                img.paste(grad, (xx + bb[0], yy + bb[1]), msk)
                xx += sw
        else:
            xx = x
            for seg, _ in split_by_script(wd):
                f = _kinetic_serif_font(seg, text_size)
                d2.text((xx, yy), seg, font=f, fill=fill + (255,))
                xx += d2.textbbox((0, 0), seg, font=f)[2]
    # Pass 4: 8px lime underline under spoken keywords.
    for wd, x, yy, wd_w, _, is_kw in layout:
        if is_kw:
            d2.rectangle([x, yy + int(text_size * 1.12),
                          x + wd_w, yy + int(text_size * 1.12) + 8],
                         fill=tuple(accent))
    return img


def _kinetic_pool_photos(exclude=None, start=0, count=3):
    """Extra per-beat pictures from the on-disk content-image pool
    (assets/content_images, already downloaded by earlier runs — no
    network, no image generation). Deterministic order; `.best.jpg`
    duplicates excluded. HONEST LIMIT: pool photos are NOT guaranteed
    topic-matched for this beat — the segment's own fetched photo is
    always beat 0; pool photos fill later beats until a per-topic
    cartoon-generation step exists (see KINETIC_STYLE.md)."""
    exclude = {str(p) for p in (exclude or [])}
    d = BASE / CFG.get("content_images_dir", "assets/content_images")
    pool = []
    if d.exists():
        for p in sorted(d.glob("*.jpg")):
            if ".best." in p.name:
                continue
            if str(p) in exclude:
                continue
            pool.append(p)
    if not pool or count <= 0:
        return []
    n = len(pool)
    return [pool[(start + k) % n] for k in range(min(count, n))]


def _kinetic_wrap_lines(draw, text, max_w, size):
    """Word-level wrap by measured pixel width, using the kinetic Serif
    fonts (same fonts as drawing, so centring never drifts). Returns
    lines, each a list of words (order preserved)."""
    words = str(text).split()
    lines, cur = [], []
    for w in words:
        trial = " ".join(cur + [w]) if cur else w
        if not cur or _kinetic_word_width(draw, trial, size) <= max_w:
            cur.append(w)
        else:
            lines.append(cur)
            cur = [w]
    if cur:
        lines.append(cur)
    return lines or [[]]


def _draw_kinetic_word(draw, word, x, y, size, fill):
    """Draw one word (Telugu/Latin mixed) at (x, y) with the given
    fill, segment by segment with the correct font. Returns width."""
    total = 0
    for seg, _ in split_by_script(word):
        f = font_for_line(seg, size, bold=True)
        draw.text((x + total, y), seg, font=f, fill=fill,
                  stroke_width=2, stroke_fill=(0, 0, 0))
        bbox = draw.textbbox((0, 0), seg, font=f)
        total += bbox[2] - bbox[0]
    return total


def make_kinetic_image(text, size, out_path, bg_image=None, fmt="shorts",
                       spoken_words=0, keyword="", title_text="",
                       number=None, zoom=1.0, badge=True, rotate_angle=None):
    """One kinetic snapshot frame (Pillow, black bg) — v8 merged final style.
    Base layer (badge v2 + Serif text, keyword gradient/glow/underline) is
    rendered by _kinetic_base_image; the evidence card is composited on
    top: a photo card at `rotate_angle` (radians; 0 = front-facing), or a
    dark keyword card when there is no photo.
    title_text is KEPT for signature compatibility but no longer drawn
    when badge is on — badge v2 replaces the old plain lime title line
    on every frame (approved final test). Pass badge=False to get the old
    layout (title line at top, no badge) — used by old test scripts only.
    zoom scales the card slightly (the old per-chunk drift 1.00-1.06)."""
    from PIL import Image, ImageOps
    w, h = size
    kw = keyword or pick_keyword(text)
    img = _kinetic_base_image(text, size, fmt=fmt, spoken_words=spoken_words,
                              keyword=kw, number=number, badge=badge,
                              title_text=title_text)
    if bg_image and Path(bg_image).exists():
        cx, cy, hw, hh = _kinetic_card_box(size, fmt)
        photo = _cinematic_enhance(Image.open(bg_image).convert("RGB"))
        fitted = ImageOps.fit(photo, (int(hw * 2 * zoom), int(hh * 2 * zoom)),
                              Image.LANCZOS, centering=(0.5, 0.35))
        theta = 0.0 if rotate_angle is None else rotate_angle
        img = _kinetic_compose_card(img, fitted, size, fmt, theta, zoom=zoom)
    else:
        _kinetic_draw_dark_card(img, size, fmt, kw)
    img.convert("RGB").save(out_path)
    return out_path


def make_kinetic_frames(text, size, out_prefix, duration, bg_photo=None,
                        fmt="shorts", number=None, title_text="", bg_photos=None,
                        badge=True):
    """Split one segment into kinetic chunk frames (one chunk = one beat,
    ~1.5 s). v8: each beat shows ONE picture from bg_photos (beat 0 =
    the segment's own content photo, later beats rotate through the
    on-disk content-image pool) entering with a 3D rotate-and-stop
    (75deg -> 0deg over the first 1.2s of the beat, then stopped
    front-facing; hard cut at beat boundaries). Each beat is rendered as
    sub-frames at CFG kinetic_fps (12); the text+badge base layer is
    rendered ONCE per beat and reused for all its sub-frames.
    Durations sum to exactly `duration`, so voice sync is untouched.
    Returns [(path, dur), ...]. Rotate off (config kinetic_rotate=false
    or --no-kinetic-rotate) or no photo -> one static frame per chunk,
    as v7 did. One chunk = one hard cut."""
    from PIL import Image, ImageOps
    words = str(text).split()
    if not words or duration <= 0:
        return []
    n_steps = max(1, min(len(words), round(duration / 1.5)))
    if duration < 2.0:
        n_steps = 1
    base, rem = divmod(len(words), n_steps)
    chunks, idx = [], 0
    for i in range(n_steps):
        n = base + (1 if i < rem else 0)
        chunks.append(words[idx:idx + n])
        idx += n
    keyword = pick_keyword(text)
    rotate = bool(CFG.get("kinetic_rotate", True))
    fps = max(6, min(30, int(CFG.get("kinetic_fps", 12))))
    photos = list(bg_photos) if bg_photos else ([bg_photo] if bg_photo else [])
    photos = [p for p in photos if p and Path(p).exists()]
    frames = []
    spoken = 0
    dur_so_far = 0.0
    for i, chunk in enumerate(chunks):
        spoken += len(chunk)
        chunk_dur = duration / n_steps
        if i == n_steps - 1:
            chunk_dur = duration - (duration / n_steps) * (n_steps - 1)
        photo = photos[i % len(photos)] if photos else None
        if rotate and photo:
            # Rotate-and-stop beat: base once, sub-frames at kinetic_fps.
            base_img = _kinetic_base_image(text, size, fmt=fmt,
                                           spoken_words=spoken, keyword=keyword,
                                           number=number, badge=badge)
            cx, cy, hw, hh = _kinetic_card_box(size, fmt)
            fitted = ImageOps.fit(
                _cinematic_enhance(Image.open(photo).convert("RGB")),
                (hw * 2, hh * 2), Image.LANCZOS, centering=(0.5, 0.35))
            rotate_dur = min(KINETIC_ROTATE_DUR, chunk_dur * 0.75)
            n_sub = max(1, int(round(chunk_dur * fps)))
            # Round the per-frame duration FIRST, then give the last
            # sub-frame the remainder — otherwise 0.08333 -> 0.083
            # rounding loses ~0.006s per chunk (measured: 5.976s for a
            # 6.00s segment). Durations must sum to chunk_dur exactly.
            sub_dur = round(chunk_dur / n_sub, 3)
            for j in range(n_sub):
                theta = _kinetic_angle_at(j / fps, rotate_dur)
                frame_img = _kinetic_compose_card(base_img, fitted, size, fmt, theta)
                p = f"{out_prefix}_k{i}s{j:02d}.png"
                frame_img.convert("RGB").save(p)
                d = sub_dur if j < n_sub - 1 else round(chunk_dur - sub_dur * (n_sub - 1), 3)
                frames.append((Path(p), float(d)))
                dur_so_far += float(d)
        else:
            # Static card (rotate off, or no photo): one frame per chunk.
            zoom = 1.0 + 0.06 * (i + 1) / max(1, n_steps)
            p = f"{out_prefix}_k{i}.png"
            make_kinetic_image(text, size, p, bg_image=photo, fmt=fmt,
                               spoken_words=spoken, keyword=keyword,
                               title_text=title_text,
                               number=number, zoom=zoom, badge=badge)
            d = round(float(chunk_dur), 3)
            if i == n_steps - 1:
                d = round(duration - dur_so_far, 3)
            frames.append((Path(p), d))
            dur_so_far += d
    return frames


def make_end_card_image(size, out_path, channel_name=None,
                        bg_image=None, button_scale=1.0,
                        colors=((146, 12, 12), (18, 0, 0)), kinetic=False):
    """Subscribe end-card frame (FREE, Pillow only, no external assets).
    Dark-red gradient (or dimmed content photo) + big channel name +
    red rounded SUBSCRIBE button + LIKE/SHARE + bell text.
    button_scale < 1.0 -> smaller button: main loop renders the same
    card at 0.7 / 0.85 / 1.0 scales as 3 quick sub-frames, so the button
    looks like it POPS IN over the first second of the CTA segment.
    Audio is one continuous stream, sub-frame durations add up to the
    segment duration exactly, so voice sync is untouched."""
    from PIL import Image, ImageDraw, ImageFont, ImageOps
    if channel_name is None:
        channel_name = "NJK Workz"
    w, h = size
    if kinetic:
        # KINETIC v7 end card: black bg + lime SUBSCRIBE button + the
        # comment CTA (reel end card: "comment REPORT"). No red gradient.
        accent = _kinetic_accent()
        img = Image.new("RGB", (w, h), KINETIC_BG)
        draw = ImageDraw.Draw(img)
        for gx in range(0, w, 120):
            draw.line([(gx, 0), (gx, h)], fill=KINETIC_GRID, width=1)
        draw_mixed_line(draw, channel_name, int(h * 0.26), w,
                        int(w * 0.095), fill=KINETIC_WHITE)
        bw = int(w * 0.66 * button_scale)
        bh = int(h * 0.072 * button_scale)
        x0, y0 = (w - bw) // 2, int(h * 0.42)
        draw.rounded_rectangle([x0, y0, x0 + bw, y0 + bh],
                               radius=int(bh * 0.35), fill=accent)
        try:
            bf = ImageFont.truetype(FONT_LATIN_BOLD, max(20, int(bh * 0.42)))
        except Exception:
            bf = ImageFont.load_default()
        label = "SUBSCRIBE"
        bbox = draw.textbbox((0, 0), label, font=bf)
        draw.text(((w - (bbox[2] - bbox[0])) // 2,
                   y0 + (bh - (bbox[3] - bbox[1])) // 2 - bbox[1]),
                  label, font=bf, fill=(0, 0, 0))
        draw_mixed_line(draw, "COMMENT లో మీ అభిప్రాయం చెప్పండి",
                        int(h * 0.56), w, int(w * 0.048),
                        fill=KINETIC_WHITE)
        draw_mixed_line(draw, "LIKE  •  SHARE  •  బెల్ నొక్కండి",
                        int(h * 0.64), w, int(w * 0.042),
                        fill=KINETIC_GREY)
        img.save(out_path)
        return out_path
    if bg_image and Path(bg_image).exists():
        img = ImageOps.fit(_cinematic_enhance(Image.open(bg_image)),
                           (w, h), Image.LANCZOS,
                           centering=(0.5, 0.35)).convert("RGBA")
        overlay = Image.new("RGBA", (w, h), (0, 0, 0, 0))
        od = ImageDraw.Draw(overlay)
        od.rectangle([0, 0, w, h], fill=(10, 0, 0, 170))
        img = Image.alpha_composite(img, overlay).convert("RGB")
    else:
        img = Image.new("RGB", (w, h))
        c1, c2 = colors
        draw0 = ImageDraw.Draw(img)
        for yy in range(h):
            t = yy / max(1, h)
            r = int(c1[0] + (c2[0] - c1[0]) * t)
            g = int(c1[1] + (c2[1] - c1[1]) * t)
            b = int(c1[2] + (c2[2] - c1[2]) * t)
            draw0.line([(0, yy), (w, yy)], fill=(r, g, b))
    draw = ImageDraw.Draw(img)
    # Channel name, top third.
    draw_mixed_line(draw, channel_name, int(h * 0.30), w, int(w * 0.095))
    # Red SUBSCRIBE button, centre (scales for the pop-in).
    bw = int(w * 0.66 * button_scale)
    bh = int(h * 0.072 * button_scale)
    x0, y0 = (w - bw) // 2, int(h * 0.44)
    draw.rounded_rectangle([x0, y0, x0 + bw, y0 + bh], radius=int(bh * 0.35),
                           fill=(255, 0, 0), outline=(255, 255, 255), width=3)
    try:
        bf = ImageFont.truetype(FONT_LATIN_BOLD, max(20, int(bh * 0.42)))
    except Exception:
        bf = ImageFont.load_default()
    label = "SUBSCRIBE"
    bbox = draw.textbbox((0, 0), label, font=bf)
    draw.text(((w - (bbox[2] - bbox[0])) // 2,
               y0 + (bh - (bbox[3] - bbox[1])) // 2 - bbox[1]),
              label, font=bf, fill=(255, 255, 255))
    # LIKE / SHARE / bell line, below the button.
    draw_mixed_line(draw, "LIKE  •  SHARE  •  బెల్ నొక్కండి",
                    int(h * 0.56), w, int(w * 0.048))
    img.save(out_path)
    return out_path


def thumbnail_data_line(topic):
    """What If style data line: topic hook/points lo modhati number ni
    teesukoni big data line ga chestundi - ex: '1931', '1800 కోట్లు',
    '10,935 మీటర్లు'. Number ki suffix ('లో/కి/ను') attach ayithe
    number matrame, unit word ('కోట్లు/మీటర్లు') unte number + unit.
    Number lekapothe '' return chestundi (data line undadu)."""
    blob = " ".join([topic.get("hook", "")] + list(topic.get("points", [])))
    m = re.search(r"(\d[\d,]*)([\u0c00-\u0c7f]*)", blob)
    if not m:
        return ""
    num, suffix = m.group(1), m.group(2)
    if suffix in ("", "లో", "కి", "ను", "తో", "ని", "వల్ల", "కో", "కు"):
        return num
    return f"{num} {suffix}".strip()


def make_thumbnail(title, style, out_path, bg_image=None, category_label=None,
                   size=(1280, 720), data_line=None):
    """What If style thumbnail (user example, 2026-11-25) - NOT a video
    frame, and NOT the bright yellow-gradient 'professional thumbnails'
    look (user rejected that: 'No no no, Adhi kadhu'). What If look:
    dark cinematic photo background, WHITE bold question text at the
    top/centre, big data/number line below it when the topic has one
    (ex: DEPTH 10,935 m), category chip top-left, NJK Workz pill
    top-right. Free Pillow only - no copied faces/characters, only the
    free content photo as background. Shorts: size (1080, 1920)
    vertical; Long: (1280, 720). A thumbnail is a STATIC image - it
    can never be animated. Signature kept: make_thumbnail(title, style,
    out_path, bg_image=None) still works for the upload step. Returns path."""
    from PIL import Image, ImageDraw, ImageFont, ImageOps
    w, h = size
    accent = STYLE_ACCENT.get(style, (255, 201, 60))
    if bg_image and Path(bg_image).exists():
        photo = _cinematic_enhance(Image.open(bg_image))
        photo = ImageOps.fit(photo, (w, h), Image.LANCZOS, centering=(0.5, 0.4))
        photo = _add_vignette(photo)
        img = photo.convert("RGBA")
        # Dark cinematic grade: overall dim + strong top gradient so the
        # white question text stays readable on any photo.
        ov = Image.new("RGBA", (w, h), (0, 0, 0, 0))
        od = ImageDraw.Draw(ov)
        od.rectangle([0, 0, w, h], fill=(0, 0, 0, 70))
        for yy in range(int(h * 0.42)):
            a = int(190 * (1 - yy / (h * 0.42)))
            od.line([(0, yy), (w, yy)], fill=(0, 0, 0, a))
        for yy in range(int(h * 0.70), h):
            a = int(180 * (yy - h * 0.70) / (h * 0.30))
            od.line([(0, yy), (w, yy)], fill=(0, 0, 0, a))
        img = Image.alpha_composite(img, ov).convert("RGB")
    else:
        img = Image.new("RGB", (w, h), (12, 14, 26))
        c1, c2 = STYLE_COLORS[style]
        draw0 = ImageDraw.Draw(img)
        for yy in range(h):
            t = yy / max(1, h)
            r = int(c1[0] + (c2[0] - c1[0]) * t)
            g = int(c1[1] + (c2[1] - c1[1]) * t)
            b = int(c1[2] + (c2[2] - c1[2]) * t)
            draw0.line([(0, yy), (w, yy)], fill=(r, g, b))
    draw = ImageDraw.Draw(img)
    # Category chip top-left (dark, accent outline), NJK Workz pill top-right.
    try:
        cf = ImageFont.truetype(FONT_LATIN_BOLD, max(22, int(w * 0.026)))
        nf = ImageFont.truetype(FONT_LATIN_BOLD, max(20, int(w * 0.023)))
    except Exception:
        cf = nf = ImageFont.load_default()
    pad = int(w * 0.032)
    chip_h = int(h * 0.062) if h < 1000 else int(w * 0.040)
    if category_label:
        bbox = draw.textbbox((0, 0), category_label, font=cf)
        cw = (bbox[2] - bbox[0]) + int(w * 0.028)
        draw.rounded_rectangle([pad, pad, pad + cw, pad + chip_h], radius=chip_h // 2,
                               fill=(0, 0, 0, 190), outline=accent, width=3)
        draw.text((pad + (cw - (bbox[2] - bbox[0])) // 2,
                   pad + (chip_h - (bbox[3] - bbox[1])) // 2 - bbox[1]),
                  category_label, font=cf, fill=accent)
    label = "NJK Workz"
    bbox = draw.textbbox((0, 0), label, font=nf)
    pw = (bbox[2] - bbox[0]) + int(w * 0.028)
    draw.rounded_rectangle([w - pad - pw, pad, w - pad, pad + chip_h], radius=chip_h // 2,
                           fill=(255, 0, 0))
    draw.text((w - pad - pw + (pw - (bbox[2] - bbox[0])) // 2,
               pad + (chip_h - (bbox[3] - bbox[1])) // 2 - bbox[1]),
              label, font=nf, fill=(255, 255, 255))
    # v4: White bold question ON ITS OWN dark rounded panel (never bare
    # on the photo - v3 lo question photo meedha unna "Gandhi and CINEMA"
    # text tho collide ayyindi). Pixel-width wrap (v3 char-count wrap
    # lines ni panel kanna peddaga chesindi), max 3 lines, auto-fit:
    # font ni shrink chesi malli wrap cheyyi.
    short = title.replace(" #Shorts", "").split(" | ")[0].strip()
    tsize = int(w * 0.082)
    qmax_w = w - 2 * pad - 64
    tlines = _wrap_by_width(draw, short, qmax_w, tsize, black=True)
    _tries = 0
    while (tlines and _mixed_line_width(draw, tlines[0], tsize, black=True) > qmax_w
           and _tries < 4):
        tsize = int(tsize * 0.9)
        tlines = _wrap_by_width(draw, short, qmax_w, tsize, black=True)
        _tries += 1
    tlines = tlines[:3]
    line_h = int(tsize * 1.22)
    qy = int(h * 0.14)
    qblock_h = len(tlines) * line_h + 26
    # Dark panel behind the question + accent bar, accent outline.
    ovq = Image.new("RGBA", (w, h), (0, 0, 0, 0))
    odq = ImageDraw.Draw(ovq)
    odq.rounded_rectangle([pad, qy - 20, w - pad, qy + qblock_h + 20],
                          radius=26, fill=(0, 0, 0, 205),
                          outline=accent + (255,), width=3)
    img = Image.alpha_composite(img.convert("RGBA"), ovq).convert("RGB")
    draw = ImageDraw.Draw(img)
    y = qy
    for line in tlines:
        draw_mixed_line(draw, line, y, w, tsize, fill=(255, 255, 255),
                        black=True, stroke_width=3, shadow=True)
        y += line_h
    # Accent bar under the question.
    bx0 = (w - int(w * 0.20)) // 2
    draw.rectangle([bx0, y + 6, bx0 + int(w * 0.20), y + 14], fill=accent)
    # Big data line (number + unit) on its OWN dark pill below the
    # question - v3 lo "1957" photo lo unna "1921 CINEMA" text meedha
    # padindi. Pill guarantees contrast on any photo.
    if data_line:
        dsize = int(w * 0.095)
        dy = int(h * 0.58)
        dlw = _mixed_line_width(draw, data_line, dsize, black=True)
        pill_w = dlw + 64
        pill_h = int(dsize * 1.35)
        px0 = (w - pill_w) // 2
        py0 = dy - int(pill_h * 0.18)
        draw.rounded_rectangle([px0, py0, px0 + pill_w, py0 + pill_h],
                               radius=pill_h // 2, fill=(0, 0, 0, 205),
                               outline=accent, width=3)
        draw_mixed_line(draw, data_line, py0 + int(pill_h * 0.10), w, dsize,
                        fill=accent, black=True, stroke_width=3, shadow=True)
    # Thin accent border framing the whole thumbnail - grid lo stand out.
    draw.rectangle([4, 4, w - 5, h - 5], outline=accent, width=8)
    img.save(out_path, quality=92)
    return out_path


async def make_voiceover(script, voice, out_path, rate=None):
    """Primary: free edge-tts, PLAIN TEXT + rate kwarg (default config
    voice_rate, e.g. +5%).
    v6 (2026-11-25): v4's hand-built SSML BACKFIRED and is REMOVED.
    edge-tts >= 7.0 (requirements pins >=7.0; Actions installed 7.3.1)
    XML-escapes its input and wraps it in its OWN <speak><voice>
    <prosody> envelope (communicate.py: Communicate.__init__ runs
    split_text_by_byte_length(escape(...)) then mkssml()). There is NO
    SSML pass-through in 7.x. v4 passed a full <speak version="1.0"
    ...><voice><prosody rate=...> document, so the voice literally
    SPOKE the markup aloud - proven on the real 2026-11-25 13:00 video
    (youtu.be/Njdyzi6LZWE, Whisper transcript): "speak version one dot
    zero", "xmlns http www dot w3 dot org two zero zero one dot one
    zero synthesis xml", "break time 150 ms", "prosody voice speak" -
    4x opening tags, 4x closing tags, 2x break tags; video ran 108 s
    instead of 25-30 s and the hook was never spoken. DO NOT re-add
    hand-built SSML: pass plain text, let the library build its own
    envelope, and let pauses come from plain-text punctuation. rate is
    passed as a Communicate kwarg, so the +5% pace is kept.
    Returns engine name ('edge-tts')."""
    import edge_tts
    communicate = edge_tts.Communicate(script, voice, rate=rate or CFG["voice_rate"])
    await communicate.save(str(out_path))
    return "edge-tts"


def make_voiceover_piper(text, style, out_wav):
    """Piper TTS (local neural VITS, free). Model = style gender:
    story/facts -> padmavathi (female), funny/motivational -> venkatesh (male).
    Piper outputs WAV 22050 Hz; caller converts to MP3 for the concat flow.
    Raises if the piper python or the model file is missing, so the caller
    can fall through to gTTS honestly. Returns engine name ('piper')."""
    model = piper_model_for_style(style)
    if not model.exists():
        raise RuntimeError(f"Piper model ledu: {model} (download_voices.sh chudandi)")
    piper_py = CFG["piper_python"]
    r = subprocess.run([piper_py, "-m", "piper", "--model", str(model),
                        "--output_file", str(out_wav),
                        "--sentence-silence", str(CFG["piper_sentence_silence"])],
                       input=text.encode("utf-8"),
                       capture_output=True, timeout=300)
    if r.returncode != 0 or not Path(out_wav).exists() or Path(out_wav).stat().st_size == 0:
        raise RuntimeError(f"Piper failed: {r.stderr.decode('utf-8', 'replace')[-500:]}")
    return "piper"


def wav_to_mp3(wav_path, mp3_path):
    r = subprocess.run(["ffmpeg", "-y", "-i", str(wav_path), "-c:a", "libmp3lame",
                        "-q:a", "4", str(mp3_path)],
                       capture_output=True, text=True, timeout=120)
    if r.returncode != 0:
        raise RuntimeError(f"wav->mp3 failed: {r.stderr[-500:]}")


def make_voiceover_gtts(script, out_path):
    """Fallback: free gTTS, lang='te'. Long script ni ~1200-char chunks ga split
    chesi, prathi chunk ki mp3 generate chesi, FFmpeg tho okate file ga join chestundi.
    Returns engine name ('gTTS') - raises on failure so caller knows."""
    from gtts import gTTS
    import re
    tmpdir = Path(out_path).parent / "_gtts_chunks"
    tmpdir.mkdir(parents=True, exist_ok=True)
    # Sentence-wise split, 1200 chars ki minchi unte break cheyyi
    sentences = re.split(r"(?<=[।!?])\s+", script)
    chunks, cur = [], ""
    for s in sentences:
        if len(cur) + len(s) > 1200 and cur:
            chunks.append(cur)
            cur = s
        else:
            cur = (cur + " " + s).strip() if cur else s
    if cur:
        chunks.append(cur)
    parts = []
    for i, ch in enumerate(chunks):
        p = tmpdir / f"part_{i:02d}.mp3"
        gTTS(text=ch, lang="te", slow=False).save(str(p))
        parts.append(p)
    if len(parts) == 1:
        parts[0].replace(out_path)
    else:
        lst = tmpdir / "list.txt"
        with open(lst, "w", encoding="utf-8") as f:
            for p in parts:
                f.write(f"file '{p.resolve()}'\n")
        r = subprocess.run(["ffmpeg", "-y", "-f", "concat", "-safe", "0", "-i", str(lst),
                            "-c", "copy", str(out_path)],
                           capture_output=True, text=True, timeout=300)
        if r.returncode != 0:
            raise RuntimeError(f"gTTS concat failed: {r.stderr[-1000:]}")
    for p in parts:
        try:
            p.unlink()
        except Exception:
            pass
    try:
        (tmpdir / "list.txt").unlink()
        tmpdir.rmdir()
    except Exception:
        pass
    return "gTTS"


# ---------------------------------------------------------------------------
# Telugu number-to-words (user bug report, 2026-11-25)
# Piper/edge-tts read digits digit-by-digit: 1931 -> "okati thommidhi
# moodu sunna". Spoken text must say the full year/number instead:
# 1931 -> "panthommidi vandala muppay okati", 2021 -> "rendu vela
# iravai okati". ONLY the "spoken" text is expanded - on-screen "display"
# text keeps the digits (1931 chusinappudu screen meedha 1931 ye undali).
# ---------------------------------------------------------------------------
_TELUGU_ONES = {
    0: "సున్నా", 1: "ఒకటి", 2: "రెండు", 3: "మూడు", 4: "నాలుగు",
    5: "ఐదు", 6: "ఆరు", 7: "ఏడు", 8: "ఎనిమిది", 9: "తొమ్మిది",
    10: "పది", 11: "పదకొండు", 12: "పన్నెండు", 13: "పదమూడు",
    14: "పద్నాలుగు", 15: "పదిహేను", 16: "పదహారు", 17: "పదిహేడు",
    18: "పద్దెనిమిది", 19: "పంతొమ్మిది",
}
_TELUGU_TENS = {
    20: "ఇరవై", 30: "ముప్పై", 40: "నలభై", 50: "యాభై",
    60: "అరవై", 70: "డెబ్భై", 80: "ఎనభై", 90: "తొంభై",
}


def _num_under_100(n):
    if n in _TELUGU_ONES:
        return _TELUGU_ONES[n]
    tens, ones = (n // 10) * 10, n % 10
    return _TELUGU_TENS[tens] if ones == 0 else f"{_TELUGU_TENS[tens]} {_TELUGU_ONES[ones]}"


def _num_under_1000(n):
    if n < 100:
        return _num_under_100(n)
    h, rem = n // 100, n % 100
    if rem == 0:
        return "వంద" if h == 1 else f"{_TELUGU_ONES[h]} వందలు"
    return f"{'వంద' if h == 1 else _TELUGU_ONES[h] + ' వందల'} {_num_under_100(rem)}"


def _num_general(n):
    """Counts (not years): 1000 -> వెయ్యి, 2000 -> రెండు వేలు,
    4000 -> నాలుగు వేలు, 12000 -> పన్నెండు వేలు, 8849 -> ఎనిమిది వేల
    ఎనిమిది వందల నలభై తొమ్మిది. Lakh/crore kuda handle chestundi."""
    if n < 1000:
        return _num_under_1000(n)
    if n < 100000:
        thou, rem = n // 1000, n % 1000
        base = "వెయ్యి" if thou == 1 else f"{_num_under_100(thou)} వేలు"
        if rem == 0:
            return base
        base = base.replace("వేలు", "వేల")
        return f"{base} {_num_under_1000(rem)}"
    if n < 10000000:
        lakh, rem = n // 100000, n % 100000
        base = "లక్ష" if lakh == 1 else f"{_num_under_100(lakh)} లక్షలు"
        if rem == 0:
            return base
        base = base.replace("లక్షలు", "లక్షల")
        return f"{base} {_num_general(rem)}"
    crore, rem = n // 10000000, n % 10000000
    base = "కోటి" if crore == 1 else f"{_num_under_100(crore)} కోట్లు"
    if rem == 0:
        return base
    base = base.replace("కోట్లు", "కోట్ల")
    return f"{base} {_num_general(rem)}"


def number_to_telugu_words(n):
    """0-... -> full Telugu words. 4-digit 1000-2099 (except exact
    thousands) are read YEAR-style: 1931 -> పంతొమ్మిది వందల ముప్పై
    ఒకటి, 2021 -> రెండు వేల ఇరవై ఒకటి, 1800 -> పద్దెనిమిది వందలు.
    Exact thousands stay counts: 1000 -> వెయ్యి, 2000 -> రెండు వేలు."""
    if n < 0:
        return f"మైనస్ {_num_general(-n)}"
    if 1000 <= n <= 1999 and n % 1000 != 0:
        # 1900s year: 1931 -> పంతొమ్మిది వందల ముప్పై ఒకటి
        first, last = n // 100, n % 100
        if last == 0:
            return f"{_num_under_100(first)} వందలు"
        return f"{_num_under_100(first)} వందల {_num_under_100(last)}"
    if 2000 <= n <= 2099 and n % 1000 != 0:
        # 2000s year: 2021 -> రెండు వేల ఇరవై ఒకటి (NOT "ఇరవై వందల")
        return f"రెండు వేల {_num_under_100(n % 100)}"
    return _num_general(n)


# Count nouns: number ki tharuvatha ee padam vasthe, number oblique
# form lo undali (వేలు -> వేల, వందలు -> వందల): "70,000 కిలోమీటర్లు"
# -> "డెబ్భై వేల కిలోమీటర్లు", "1800 కోట్లకు" -> "పద్దెనిమిది వందల
# కోట్లకు", "2000 ఏళ్ళకు" -> "రెండు వేల ఏళ్ళకు".
_COUNT_NOUN_PREFIXES = (
    "కోట", "రూపాయ", "కిలోమీటర్", "మీటర్", "గంట", "రోజు", "నిమిష",
    "సినిమా", "సబ్‌స్క్రైబ", "సబ్స్క్రైబ", "ఏళ్ళ", "ఏళ్ల", "సెంచరీ",
    "మంది", "ఓటర్",
)
_OBLIQUE = (("వందలు", "వందల"), ("వేలు", "వేల"),
            ("లక్షలు", "లక్షల"), ("కోట్లు", "కోట్ల"))


_NUMBER_RE = re.compile(
    r"(?<![0-9A-Za-z\u0c00-\u0c7f])(\d[\d,]*(?:\.\d+)?)([\)\]\}]?)([\u0c00-\u0c7f]*)")


def expand_numbers_telugu(text):
    """Standalone digit sequences ni full Telugu words ga marchustundi.
    Suffixes preserve avthayi: 1931లో -> పంతొమ్మిది వందల ముప్పై ఒకటిలో,
    1000కి -> వెయ్యికి, (2017)కి -> రెండు వేల పదిహేడుకు (closing bracket
    spoken text lo drop avthundi). Commas unna numbers (70,000 / 8,849)
    kuda handle avthayi. Display text ki idi vadakudadu - spoken ke."""
    def _replace(m):
        raw, bracket, suffix = m.group(1), m.group(2), m.group(3)
        clean = raw.replace(",", "")
        if "." in clean:
            ip, frac = clean.split(".", 1)
            words = (number_to_telugu_words(int(ip)) + " పాయింట్ " +
                     " ".join(_TELUGU_ONES[int(d)] for d in frac if d.isdigit()))
        else:
            words = number_to_telugu_words(int(clean))
        # Count noun tharuvatha vasthe oblique form: "70,000 కిలోమీటర్లు"
        # -> "డెబ్భై వేల కిలోమీటర్లు" (not "వేలు కిలోమీటర్లు").
        rest = m.string[m.end():].lstrip()
        nxt = re.match(r"[\u0c00-\u0c7f]+", rest)
        if nxt and any(nxt.group(0).startswith(p) for p in _COUNT_NOUN_PREFIXES):
            for full, obl in _OBLIQUE:
                if words.endswith(full):
                    words = words[: -len(full)] + obl
                    break
        if suffix:
            parts = words.split(" ")
            last = parts[-1]
            # "కి" after a u-ending word becomes "కు": పదిహేడు+కి -> పదిహేడుకు
            if suffix.startswith("కి") and last.endswith("ు"):
                suffix = "కు" + suffix[2:]
            parts[-1] = last + suffix
            return " ".join(parts)
        return words + bracket
    return _NUMBER_RE.sub(_replace, text)


def _expand_spoken_segments(segs):
    """Segments lo 'spoken' matrame expand cheyyi, 'display' as-is.
    Returns a new list (original segments ni mutate cheyyadu)."""
    out = []
    for seg in segs:
        s = dict(seg)
        s["spoken"] = apply_tanglish_mix(expand_numbers_telugu(seg["spoken"]))
        out.append(s)
    return out


# ---------------------------------------------------------------------------
# Natural Tanglish mix (user request, 2026-11-25)
# User: voice motham Telugu lone undhi, madhyalo English words vasthe
# natural ga untundi. Telugu script lo transliterate chesina English
# loanwords matrame vadatham (స్టోరీ, ఫాక్ట్స్, సాంగ్...) - Roman
# letters (story, facts) vadithe Piper/edge-tts Telugu voice sariga
# palakadu, anduke Roman vadakudadu. ONLY 'spoken' text ki idi apply
# avthundi - on-screen 'display' text pure Telugu lone untundi.
# Whole-word + inflected forms matrame replace chestham (longest first),
# vere padam lopala unna stem ni touch cheyyam (ex: కథానాయకుడు lo
# 'కథ' ni marcham). Common ga matlade loanwords matrame - prathi
# Telugu padam ni English cheyyam, natural mix matrame.
# ---------------------------------------------------------------------------
_TANGLISH_REPLACEMENTS = [
    ("నిజాన్ని", "ఫాక్ట్‌ని"),
    ("నిజాలు", "ఫాక్ట్స్"),
    ("నిజం", "ఫాక్ట్"),
    ("కథలు", "స్టోరీలు"),
    ("కథలో", "స్టోరీలో"),
    ("కథను", "స్టోరీని"),
    ("కథ", "స్టోరీ"),
    ("పాటలు", "సాంగ్స్"),
    ("పాట", "సాంగ్"),
    ("స్కూలు", "స్కూల్"),
    ("ఆఫీసు", "ఆఫీస్"),
    ("ఉద్యోగం", "జాబ్"),
    ("పరీక్షలు", "ఎగ్జామ్స్"),
    ("పరీక్ష", "ఎగ్జామ్"),
    ("సమస్యలు", "ప్రాబ్లమ్స్"),
    ("సమస్య", "ప్రాబ్లమ్"),
    ("స్నేహితులు", "ఫ్రెండ్స్"),
    ("స్నేహితుడు", "ఫ్రెండ్"),
    ("ప్రయాణం", "ట్రిప్"),
    ("అలవాట్లు", "హ్యాబిట్స్"),
    ("అలవాటు", "హ్యాబిట్"),
    ("అభిప్రాయం", "ఒపీనియన్"),
    ("ఆరోగ్యం", "హెల్త్"),
    ("విజయం", "సక్సెస్"),
    ("చరిత్ర", "హిస్టరీ"),
    ("రైలు", "ట్రైన్"),
    ("విమానం", "ఫ్లైట్"),
    ("కారు", "కార్"),
    ("డబ్బు", "మనీ"),
]
_TANGLISH_RES = [
    (re.compile(r"(?<![\u0c00-\u0c7f])" + re.escape(src) + r"(?![\u0c00-\u0c7f])"), dst)
    for src, dst in _TANGLISH_REPLACEMENTS
]


def apply_tanglish_mix(text):
    """Spoken Telugu lo natural Tanglish mix: common loanwords ni Telugu
    script transliteration tho replace chestundi. Display text ki idi
    vadakudadu - spoken ke. Disabled via config tanglish_mix=false."""
    if not CFG.get("tanglish_mix", True):
        return text
    for pat, dst in _TANGLISH_RES:
        text = pat.sub(dst, text)
    return text


# Short subscribe end-card CTA (user request, 2026-11-25). Compact Shorts
# lo CTA undedhi kadu - ippudu anni formats lo chivarlo okka short CTA
# segment untundi. Spoken Telugu script lone undali (Piper/edge-tts ki
# Roman text sariga palakadu). Display lo digits/text as-is.
CTA_END_SPOKEN = "మీకు ఈ వీడియో నచ్చితే లైక్ చేయండి, సబ్‌స్క్రైబ్ చేయండి!"
# Compact-Shorts short CTA (2026-11-25, 25-30s rule): same ask, fewer
# words - saves ~1.5s vs the full CTA. Long + non-compact Shorts keep
# the full CTA above.
CTA_END_SPOKEN_SHORT = "నచ్చితే లైక్ చేయండి, సబ్‌స్క్రైబ్ చేయండి!"
CTA_END_DISPLAY = "SUBSCRIBE • LIKE • SHARE"
CHANNEL_NAME = "NJK Workz"


def _end_card_segment(short=False):
    spoken = CTA_END_SPOKEN_SHORT if short else CTA_END_SPOKEN
    return {"spoken": spoken, "display": CTA_END_DISPLAY,
            "end_card": True}


def get_segments(topic, style, fmt, script, compact=False):
    """Script ni segments ga split chestundi - okko segment okko frame ki.
    Returns list of {"spoken": ..., "display": ..., "end_card": bool}.
    Shorts: [hook, point1, point2, point3, point4, takeaway, CTA] (7 frames).
    compact=True (Shorts 25-30s, hard cap 30s, user 2026-11-25):
    the _compact_plan short form - [hook, point1, point2, takeaway,
    short CTA] (5 frames), plus point 3 only when the duration
    estimate stays in band (6 frames). Display = spoken (short form),
    so voice and on-screen text stay in sync; the full points stay in
    the video description and in Long format.
    Long: script paragraphs (\\n\\n split) - prathi section okko frame,
    chivari CTA para ni end-card CTA tho replace chestham.
    Display text short ga untundi, frame lo text overflow avvakunda.
    Spoken text lo numbers ni full Telugu words ga expand chestham
    (expand_numbers_telugu) - display lo digits alage untayi."""
    points = topic["points"]
    takeaway = topic.get("takeaway", "")
    if fmt == "shorts":
        if compact:
            plan = _compact_plan(topic)
            segs = [{"spoken": t, "display": t} for t in plan[:-1]]
            segs.append(_end_card_segment(short=True))
            if topic.get("format") == "list":
                # Number the point segments 1..N (visual badge only;
                # spoken text unchanged so the duration estimate stays
                # exact - hook says "3", so all 3 points must show).
                _short_pts = [_short_clause(p) for p in points]
                _n = 0
                for _s in segs:
                    if _s.get("end_card"):
                        continue
                    if _s["display"] in _short_pts:
                        _n += 1
                        _s["number"] = _n
            return _expand_spoken_segments(segs)
        segs = [{"spoken": topic["hook"], "display": topic["hook"]}]
        for _i, _p in enumerate(points[:4]):
            _seg = {"spoken": _p, "display": _p}
            if topic.get("format") == "list":
                _seg["number"] = _i + 1
            segs.append(_seg)
        if takeaway:
            segs.append({"spoken": f"అంటే, {takeaway}", "display": takeaway})
        segs.append(_end_card_segment())
        return _expand_spoken_segments(segs)
    paras = [p.strip() for p in script.split("\n\n") if p.strip()]
    segs = []
    for p in paras:
        disp = p if len(p) <= 120 else p[:117] + "..."
        segs.append({"spoken": p, "display": disp})
    # Long lo chivari para CTA_SHORT ye - danini end-card CTA tho replace
    # cheyyi (rendu CTA lu vaddu). CTA para lekapothe append cheyyi.
    if segs and CTA_SHORT in segs[-1]["spoken"]:
        segs[-1] = _end_card_segment()
    else:
        segs.append(_end_card_segment())
    return _expand_spoken_segments(segs)


def speed_up_audio(in_path, out_path, factor):
    """gTTS audio ni ffmpeg atempo tho speed up chestundi (1.25x).
    Slow/robotic voice ni faster + natural ga chestundi."""
    r = subprocess.run(["ffmpeg", "-y", "-i", str(in_path),
                        "-filter:a", f"atempo={factor}",
                        "-vn", str(out_path)],
                       capture_output=True, text=True, timeout=120)
    if r.returncode != 0:
        raise RuntimeError(f"atempo failed: {r.stderr[-500:]}")


def pad_with_silence(in_path, out_path, extra_sec):
    """Audio chivarlo extra_sec silence add chestundi (natural pause).
    apad=whole_dur tho exact duration set chestundi."""
    dur = audio_duration(in_path)
    if dur <= 0:
        raise RuntimeError("pad: audio duration 0")
    r = subprocess.run(["ffmpeg", "-y", "-i", str(in_path),
                        "-af", f"apad=whole_dur={dur + extra_sec:.2f}",
                        "-t", f"{dur + extra_sec:.2f}", str(out_path)],
                       capture_output=True, text=True, timeout=120)
    if r.returncode != 0:
        raise RuntimeError(f"apad failed: {r.stderr[-500:]}")


def concat_audios(parts, out_path):
    lst = Path(out_path).parent / "_concat_list.txt"
    with open(lst, "w", encoding="utf-8") as f:
        for p in parts:
            f.write(f"file '{Path(p).resolve()}'\n")
    r = subprocess.run(["ffmpeg", "-y", "-f", "concat", "-safe", "0", "-i", str(lst),
                        "-c", "copy", str(out_path)],
                       capture_output=True, text=True, timeout=300)
    try:
        lst.unlink()
    except Exception:
        pass
    if r.returncode != 0:
        raise RuntimeError(f"audio concat failed: {r.stderr[-1000:]}")


# ---------------------------------------------------------------------------
# VOICE STYLES (2026-12-06, from output/kinetic-test/VOICE_STYLE.md).
# The style table lives in voice_indicf5.py (canonical); the copy below
# is only a fallback if that import fails (e.g. generator loaded via
# importlib from another CWD, as the kinetic test scripts do). Keep the
# two in sync — same speeds, pitches, pauses.
# Rules: speed NEVER above 1.15x (Telugu sounds rushed/choppy above
# that) and never below 0.88x. Hook (segment 0) = style speed +0.05x,
# capped at 1.15x. End-card CTA = Strong (1.00x, +1). Keyword ~10%
# slower is NOT implemented — it needs per-word TTS splits and would
# double TTS calls per segment (see VOICE_STYLE.md).
# How each engine applies it (never touches the voice itself):
#   edge-tts: rate kwarg (plain text only — SSML is FORBIDDEN, v6 lesson:
#     edge-tts 7.x speaks SSML markup aloud). Pitch NOT applied.
#   indicf5: ffmpeg post-process on the 24kHz WAV (asetrate pitch shift
#     + atempo tempo correction). Any ffmpeg failure -> original audio
#     is kept, the segment never fails because of styling.
#   piper: the atempo lift becomes lift * style_speed (clamped 1.35),
#     pitch via the same ffmpeg pass on the 22050Hz WAV.
#   gTTS: atempo speedup * style_speed (clamped 1.5), no pitch.
# Segment pause = style pause (was a flat 0.3s). Durations are measured
# AFTER TTS+padding, so voice sync is untouched by any of this.
# ---------------------------------------------------------------------------
_FALLBACK_VOICE_STYLES = {
    "energetic": {"speed": 1.08, "pitch": 2, "pause": 0.25,
                  "categories": ["facts", "cinema", "tollywood", "trending", "sports"]},
    "calm": {"speed": 0.92, "pitch": -1, "pause": 0.55,
             "categories": ["stories", "kids", "moral", "health", "culture"]},
    "strong": {"speed": 1.00, "pitch": 1, "pause": 0.45,
               "categories": ["motivation", "success", "life-lessons", "money"]},
    "curious": {"speed": 0.97, "pitch": 0, "pause": 0.50,
                "categories": ["science", "history", "unknown-facts", "tech"]},
    "devotional": {"speed": 0.90, "pitch": -1, "pause": 0.60,
                   "categories": ["devotion", "bhakti"]},
    "fun": {"speed": 1.10, "pitch": 3, "pause": 0.20,
            "categories": ["comedy", "animals", "kids-facts", "food"]},
}
_STYLE_NAME_FOR_GEN_STYLE = {"story": "calm", "facts": "energetic",
                             "funny": "fun", "motivational": "strong"}


def _voice_styles_table():
    """Canonical table from voice_indicf5.py, fallback to the copy above."""
    try:
        from voice_indicf5 import VOICE_STYLES
        return VOICE_STYLES
    except Exception:
        return _FALLBACK_VOICE_STYLES


def voice_style_for_category(category, style_name=None):
    """(style_name, {speed, pitch, pause}) for a topic category.
    Category wins; else the generator style name maps (story->calm,
    facts->energetic, funny->fun, motivational->strong); else Strong
    (1.00x, neutral). Categories not in VOICE_STYLE.md's original table
    (health, food, tech, money, culture, sports) are mapped by nearest
    feel — see _FALLBACK_VOICE_STYLES."""
    table = _voice_styles_table()
    cat = (category or "").strip().lower()
    for name, st in table.items():
        if cat and cat in [c.lower() for c in st.get("categories", [])]:
            return name, st
    mapped = _STYLE_NAME_FOR_GEN_STYLE.get((style_name or "").strip().lower())
    if mapped and mapped in table:
        return mapped, table[mapped]
    return "strong", table.get("strong", _FALLBACK_VOICE_STYLES["strong"])


def apply_voice_style_audio(in_path, out_path, speed=1.0, pitch=0, sample_rate=24000):
    """Tempo + pitch shift on a WAV (ffmpeg only). Pitch: asetrate raises
    pitch AND tempo by f=2^(pitch/12); atempo then corrects tempo back
    to `speed`, keeping the pitch. Returns True if applied, False if
    skipped (speed 1.0 + pitch 0) or failed — on failure the caller MUST
    keep the original audio (voice never breaks because of styling)."""
    speed = float(speed)
    pitch = int(pitch)
    if abs(speed - 1.0) < 0.005 and pitch == 0:
        return False
    f = 2.0 ** (pitch / 12.0)
    atempo = speed / f
    if not (0.5 <= atempo <= 100.0):
        return False
    sr2 = int(round(sample_rate * f))
    r = subprocess.run(["ffmpeg", "-y", "-i", str(in_path), "-af",
                        f"asetrate={sr2},aresample={sample_rate},atempo={atempo:.4f}",
                        str(out_path)], capture_output=True, text=True, timeout=120)
    if r.returncode != 0:
        print(f"WARNING: voice style audio failed ({r.stderr[-200:]}), "
              "original voice vaduthunnam.")
        return False
    return True


def _render_segments(segments, voice, out_dir, engine_name, style="facts", fmt="shorts",
                     category=None):
    """Okko engine tho anni segments ni okasari render chestundi.
    VOICE STYLES v8: prathi segment ki topic category batti speed/pitch/
    pause (voice_style_for_category) — hook (segment 0) +0.05x (cap 1.15x),
    end-card CTA Strong (1.00x, +1). Prathi segment ki TTS + style +
    pause (last segment ki pause ledu). Piper lift is format-specific:
    Shorts = piper_speedup_shorts (1.20x, 25-30s target), Long =
    piper_speedup (1.15x, relaxed voice).
    Durations measure chesi return chestundi."""
    vstyle_name, vstyle = voice_style_for_category(category, style)
    _strong = _voice_styles_table().get("strong",
                                        _FALLBACK_VOICE_STYLES["strong"])
    print(f"Voice style: {vstyle_name} (category={category or '-'}, "
          f"speed={vstyle['speed']}x pitch={vstyle['pitch']:+d} "
          f"pause={vstyle['pause']}s)")
    piper_lift = CFG["piper_speedup_shorts"] if fmt == "shorts" else CFG["piper_speedup"]
    seg_dir = Path(out_dir) / "_segments"
    seg_dir.mkdir(parents=True, exist_ok=True)
    padded, durations = [], []
    for i, seg in enumerate(segments):
        # Per-segment style: hook = +0.05x (cap 1.15x), end card = Strong.
        if seg.get("end_card"):
            seg_speed, seg_pitch, seg_pause = (_strong["speed"], _strong["pitch"],
                                                _strong["pause"])
        else:
            seg_speed = min(vstyle["speed"] + (0.05 if i == 0 else 0.0), 1.15)
            seg_pitch, seg_pause = vstyle["pitch"], vstyle["pause"]
        raw = seg_dir / f"seg_{i:02d}_raw.mp3"
        if engine_name == "edge-tts":
            # Plain-text rate only (SSML forbidden — v6 lesson).
            pct = int(round((seg_speed - 1.0) * 100))
            asyncio.run(make_voiceover(seg["spoken"], voice, raw,
                                       rate=f"{pct:+d}%"))
            fast = raw
        elif engine_name == "piper":
            wav = seg_dir / f"seg_{i:02d}.wav"
            make_voiceover_piper(seg["spoken"], style, wav)
            # Format lift x style speed (clamped), + pitch, one ffmpeg pass.
            styled = seg_dir / f"seg_{i:02d}_styled.wav"
            lift_eff = max(1.0, min(1.35, piper_lift * seg_speed))
            if apply_voice_style_audio(wav, styled, lift_eff, seg_pitch, 22050):
                wav = styled
            fast = seg_dir / f"seg_{i:02d}.mp3"
            wav_to_mp3(wav, fast)
            for _tmp in (seg_dir / f"seg_{i:02d}.wav", styled):
                try:
                    _tmp.unlink()
                except Exception:
                    pass
        elif engine_name == "indicf5":
            # User's own voice (IndicF5 clone). Model loads once (cached in
            # voice_indicf5.get_model), so all segments share it. Style is
            # a post-process on the WAV (never touches the model call);
            # on failure the original clone audio is kept.
            from voice_indicf5 import REF_TEXT as INDICF5_REF_TEXT
            from voice_indicf5 import make_voiceover_indicf5
            wav = seg_dir / f"seg_{i:02d}.wav"
            make_voiceover_indicf5(
                seg["spoken"], str(BASE / CFG["indicf5_ref_audio"]),
                INDICF5_REF_TEXT, str(wav),
                hf_token=os.environ.get("HF_TOKEN"))
            styled = seg_dir / f"seg_{i:02d}_styled.wav"
            if apply_voice_style_audio(wav, styled, seg_speed, seg_pitch, 24000):
                wav = styled
            fast = seg_dir / f"seg_{i:02d}.mp3"
            wav_to_mp3(wav, fast)
            for _tmp in (seg_dir / f"seg_{i:02d}.wav", styled):
                try:
                    _tmp.unlink()
                except Exception:
                    pass
        else:
            make_voiceover_gtts(seg["spoken"], raw)
            fast = seg_dir / f"seg_{i:02d}.mp3"
            speed_up_audio(raw, fast, min(1.5, CFG["gtts_speedup"] * seg_speed))
        is_last = (i == len(segments) - 1)
        target = seg_dir / f"seg_{i:02d}_final.mp3"
        if is_last:
            if fast != target:
                fast.replace(target)
        else:
            pad_with_silence(fast, target, seg_pause)
        d = audio_duration(target)
        if d <= 0:
            raise RuntimeError(f"segment {i} audio duration 0")
        durations.append(round(d, 2))
        padded.append(target)
        print(f"  [seg {i}] {d:.2f}s engine={engine_name} :: {seg['spoken'][:40]}...")
    voice_path = Path(out_dir) / "voiceover.mp3"
    concat_audios(padded, voice_path)
    total = audio_duration(voice_path)
    return voice_path, durations, total


def make_segment_audios(segments, voice, out_dir, style="facts", fmt="shorts",
                        category=None):
    """Prathi segment ki alaga TTS chestundi, duration measure chestundi.
    Returns (voiceover_path, engine, segment_durations, total_duration).
    Priority (honest, tested): edge-tts neural first (best, free - works on
    GitHub Actions; fails in this sandbox VM, proxy websocket issue) ->
    Piper neural (works in VM, realistic) -> gTTS last only.
    Okko engine tho ANNI segments ni render chestundi - video motham okate
    voice consistent ga untundi (half edge + half gTTS kalavaddu).
    If config voice_engine (or --voice-engine) is "indicf5", the user's
    own voice is tried FIRST; any failure falls back to the full
    edge -> piper -> gTTS chain for the whole video, so a scheduled
    slot is never lost because of the clone."""
    if CFG.get("voice_engine") == "indicf5":
        try:
            vp, durs, total = _render_segments(segments, voice, out_dir, "indicf5", style, fmt, category)
            return vp, "indicf5", durs, total
        except Exception as e:
            print(f"IndicF5 failed ({str(e)[:150]}). edge-tts fallback...")
    try:
        vp, durs, total = _render_segments(segments, voice, out_dir, "edge-tts", style, fmt, category)
        return vp, "edge-tts", durs, total
    except Exception as e:
        print(f"edge-tts failed ({str(e)[:150]}). Piper TTS try chestunnam...")
    try:
        vp, durs, total = _render_segments(segments, voice, out_dir, "piper", style, fmt, category)
        return vp, "piper", durs, total
    except Exception as e:
        print(f"Piper failed ({str(e)[:150]}). Full gTTS fallback, atempo {CFG['gtts_speedup']}x speedup...")
        vp, durs, total = _render_segments(segments, voice, out_dir, "gTTS", style, fmt, category)
        return vp, "gTTS", durs, total


def ensure_bg_music(out_dir):
    """Background music file check. assets/bg_music.mp3 unte ade vaduthundi.
    Lekapothe soft ambient pad ni ffmpeg tho generate chestundi (fallback -
    README lo honest ga cheptham, real song ani claim cheyyam)."""
    src = BASE / CFG["bg_music_file"]
    if src.exists() and src.stat().st_size > 0:
        return src, "Carefree by Kevin MacLeod (CC BY 4.0, royalty-free)"
    print("WARNING: bg_music.mp3 ledu - soft ambient pad generate chestunnam (fallback).")
    pad = Path(out_dir) / "bg_pad.mp3"
    r = subprocess.run(["ffmpeg", "-y", "-f", "lavfi",
                        "-i", "sine=frequency=220:duration=10",
                        "-f", "lavfi", "-i", "sine=frequency=330:duration=10",
                        "-filter_complex", "[0:a]volume=0.15[a];[1:a]volume=0.10[b];[a][b]amix=inputs=2:duration=longest,lowpass=f=800",
                        "-t", "10", str(pad)],
                       capture_output=True, text=True, timeout=120)
    if r.returncode != 0:
        raise RuntimeError(f"bg pad failed: {r.stderr[-500:]}")
    return pad, "generated ambient pad (fallback, no real song)"


def mix_voice_music(voice_path, music_path, total_sec, out_path):
    """Voice + low-volume bg music ni okate audio stream ga mix chestundi.
    Music ni loop chesi video length varaku trim chestundi, volume 0.12,
    chivarlo 1s fade-out. Voice clear ga undali - music background lone."""
    vol = CFG["bg_music_volume"]
    # normalize=0: amix default ga volume ni half chestundi (voice 6dB
    # thaggipothundi) - anduke normalize=0, voice full volume lone untundi,
    # music 0.12 matrame kindha kalusthundi. alimiter clipping aaputhundi.
    filt = (f"[1:a]aloop=loop=-1:size=2e+09,atrim=0:{total_sec:.2f},"
            f"volume={vol},afade=t=out:st={max(0, total_sec - 1):.2f}:d=1[bg];"
            f"[0:a][bg]amix=inputs=2:duration=first:dropout_transition=0:normalize=0,"
            f"alimiter=limit=0.95[aout]")
    r = subprocess.run(["ffmpeg", "-y", "-i", str(voice_path), "-i", str(music_path),
                        "-filter_complex", filt, "-map", "[aout]",
                        "-t", f"{total_sec:.2f}", "-c:a", "aac", "-b:a", "128k",
                        str(out_path)],
                       capture_output=True, text=True, timeout=300)
    if r.returncode != 0:
        raise RuntimeError(f"music mix failed: {r.stderr[-1500:]}")
    return out_path


def _silent_audio(out_dir, duration):
    """TTS motham fail ayithe: silent audio (music kindha mix cheyyadaniki).
    Duration = estimated voice length, so video length correct ga untundi."""
    p = Path(out_dir) / "silence.mp3"
    r = subprocess.run(["ffmpeg", "-y", "-f", "lavfi", "-i", "anullsrc=r=44100:cl=stereo",
                        "-t", f"{duration:.2f}", "-c:a", "libmp3lame", str(p)],
                       capture_output=True, text=True, timeout=120)
    if r.returncode != 0:
        raise RuntimeError(f"silence failed: {r.stderr[-500:]}")
    return p


def render_video_synced_kenburns(frames, audio_path, out_path, size):
    """Ken Burns version of render_video_synced (FFmpeg only, free).
    v4 motion (2026-11-25): CENTRED ZOOM ONLY, alternating in/out per
    segment, at a gentler zoom (config ken_burns_zoom, 0.06), a 0.4s
    fade-in per segment (the baked-in text pops in with the frame -
    there is no separate text layer, so a text-only pop-in is not
    possible without a full overlay refactor), slide/fade transitions
    alternating between segments, and a mild eq colour-pop + unsharp
    after the zoom. v3 had 6 patterns INCLUDING PANS - the pans
    cropped the baked-in text at the frame edge (proven on a real
    v3 render), so pans are REMOVED.
    Segment start times are preserved exactly (xfade offset = sum of the
    ORIGINAL segment durations), so voice sync is untouched: the 0.3s
    crossfade overlap is paid for by rendering each non-last segment
    0.3s longer, and the last segment is extended to cover the audio
    total exactly as in the static path."""
    w, h = size
    fps = 30
    zoom = CFG["ken_burns_zoom"]
    cross = CFG["ken_burns_crossfade_sec"]
    fade_in = CFG["ken_burns_fade_in_sec"]
    audio_dur = audio_duration(audio_path) if audio_path and Path(audio_path).exists() else 0.0
    video_sum = sum(d for _, d in frames)
    total = max(video_sum, audio_dur)
    n = len(frames)
    # Extended clip durations: non-last segments get +cross (the xfade
    # overlap); the last segment absorbs any audio-vs-video slack.
    ext = [(d + cross) if i < n - 1 else (d + (total - video_sum))
           for i, (_, d) in enumerate(frames)]
    nframes = [max(1, round(e * fps)) for e in ext]
    # Upscale the still first (1.25x) so the 1.12x zoom-in never upscales
    # past the source resolution and stays sharp.
    up_w, up_h = int(w * 1.25), int(h * 1.25)
    cmd = ["ffmpeg", "-y"]
    for im, _ in frames:
        cmd += ["-i", str(im)]
    if audio_path and Path(audio_path).exists():
        cmd += ["-i", str(audio_path)]
    filt = ""
    for i, (_, _) in enumerate(frames):
        ni = nframes[i]
        # v4: CENTRED ZOOM ONLY, alternating in/out. NO PANS - v3 pans
        # (L->R, R->L, top->bottom at 1.12x) CROPPED the baked-in text
        # at the frame edge (proven on a real v3 render 2026-11-25).
        # At 1.06x centred zoom the crop is at most ~30px per side and
        # the text panel starts 36px in, so text is never cut.
        if i % 2 == 0:  # zoom in
            z = f"1+{zoom}*on/{ni}"
        else:  # zoom out
            z = f"1+{zoom}-{zoom}*on/{ni}"
        x = "iw/2-(iw/zoom/2)"
        y = "ih/2-(ih/zoom/2)"
        filt += (f"[{i}:v]scale={up_w}:{up_h},"
                 f"zoompan=z='{z}':d={ni}:x='{x}':y='{y}':"
                 f"s={w}x{h}:fps={fps},unsharp=5:5:0.7:5:5:0.3,"
                 f"eq=saturation=1.12:contrast=1.04:brightness=0.015,"
                 f"format=yuv420p,setsar=1,"
                 f"fade=t=in:st=0:d={fade_in}[v{i}];")
    # xfade chain, transitions alternating fade / slideleft / slideright.
    # Offsets are cumulative sums of the ORIGINAL durations,
    # so each segment still starts exactly when its voice starts.
    _XFADES = ["fade", "slideleft", "slideright", "fade"]
    if n == 1:
        cur = "[v0]"
    else:
        cur = "[v0]"
        off = frames[0][1]
        for k in range(1, n):
            out = f"[x{k}]" if k < n - 1 else "[vx]"
            trans = _XFADES[(k - 1) % len(_XFADES)]
            filt += (f"{cur}[v{k}]xfade=transition={trans}:duration={cross}:"
                     f"offset={off:.2f}{out};")
            cur = out
            off += frames[k][1]
    # Gentle fade-out on the last half-second so the video does not cut dead.
    fade_out_st = max(0.0, total - 0.5)
    filt += (f"{cur}fade=t=out:st={fade_out_st:.2f}:d=0.5,"
             f"format=yuv420p,setsar=1[vout]")
    cmd += ["-filter_complex", filt, "-map", "[vout]"]
    if audio_path and Path(audio_path).exists():
        cmd += ["-map", f"{n}:a"]
    # CRF 20 (was x264 default 23): sharper encode, still small files.
    cmd += ["-t", f"{total:.2f}", "-c:v", "libx264", "-crf", "20", "-r", "30", "-pix_fmt", "yuv420p"]
    if audio_path and Path(audio_path).exists():
        cmd += ["-c:a", "aac", "-b:a", "128k"]
    cmd += [str(out_path)]
    r = subprocess.run(cmd, capture_output=True, text=True, timeout=900)
    if r.returncode != 0:
        raise RuntimeError(f"FFmpeg Ken Burns failed: {r.stderr[-2000:]}")
    return total


def _render_video_synced_demuxer(frames, audio_path, out_path, size):
    """Kinetic v8: hundreds of sub-frames (12 fps beats).
    render_video_synced's one-input-per-frame ffmpeg call OOMs with
    400+ open 1080x1920 inputs (2026-12-06 smoke test: video.mp4
    0 bytes). Encoding groups of frames to temp clips first also
    fails: every chunk boundary loses/gains 1-2 frames at the 30fps
    resample (measured: 5.90-6.17s for a 6.00s clip). The fix is the
    concat DEMUXER with ALL frames as ONE input (no OOM — it streams),
    each frame expanded to ~1/12s slices so the demuxer never sees a
    long-duration still (it truncates those: a 2.64s end-card frame
    showed for only ~0.43s). Measured 2026-12-06: a 72-frame / 6.00s
    test renders as exactly 6.000000s / 180 frames unexpanded, and a
    9.64s mixed test (incl. 2.64s end-card frame) renders as 9.60s /
    288 frames expanded — 1 frame short, the demuxer's last-file
    quirk, invisible. One encode only (no intermediate clips, no
    double-encode quality loss).
    (The old v3-era note that the demuxer "drops ~3s" does not
    reproduce with -vsync cfr -r 30 — that loss was the pre-cfr
    default vsync. Do not re-add per-frame -loop inputs.)"""
    w, h = size
    audio_dur = audio_duration(audio_path) if audio_path and Path(audio_path).exists() else 0.0
    video_sum = sum(d for _, d in frames)
    total = max(video_sum, audio_dur)
    frames = list(frames)
    if total > video_sum and frames:
        frames[-1] = (frames[-1][0], frames[-1][1] + (total - video_sum))
    lst = Path(out_path).parent / "concat_frames.txt"
    # Expand every frame into ~1/12s slices: the demuxer TRUNCATES a
    # single long-duration still image (a 2.64s end-card frame showed
    # for only ~0.43s, and the whole video came out 35.53s instead of
    # 37.71s — measured 2026-12-06). Uniform short slices are honoured
    # exactly (9.64s test -> 9.60s). Residual: the very last slice
    # loses ~1 frame (0.033s) to the demuxer's last-file quirk — the
    # end card freezes 1 frame early, invisible, audio is the master.
    entries = []
    for im, dur in frames:
        n = max(1, int(round(dur * 12)))
        for _ in range(n):
            entries.append((im, dur / n))
    with open(lst, "w", encoding="utf-8") as f:
        for im, dur in entries:
            f.write(f"file '{Path(im).resolve()}'\n")
            f.write(f"duration {dur:.3f}\n")
    cmd = ["ffmpeg", "-y", "-f", "concat", "-safe", "0", "-i", str(lst)]
    n = 1
    if audio_path and Path(audio_path).exists():
        cmd += ["-i", str(audio_path)]
        n = 2
    cmd += ["-vf", f"scale={w}:{h},format=yuv420p,setsar=1",
            "-vsync", "cfr", "-r", "30",
            # -t is padded by half a frame: -t exactly at total can drop
            # the last frame (its end == -t); the input ends at total
            # anyway, so nothing extra leaks in (measured: exact 6.0s).
            "-t", f"{total + 0.017:.3f}", "-c:v", "libx264", "-crf", "20",
            "-pix_fmt", "yuv420p"]
    if audio_path and Path(audio_path).exists():
        cmd += ["-map", "0:v", "-map", "1:a", "-c:a", "aac", "-b:a", "128k"]
    cmd += [str(out_path)]
    r = subprocess.run(cmd, capture_output=True, text=True, timeout=900)
    try:
        lst.unlink()
    except Exception:
        pass
    if r.returncode != 0:
        raise RuntimeError(f"FFmpeg demuxer render failed: {r.stderr[-2000:]}")
    return total


def render_video_synced(frames, audio_path, out_path, size):
    """frames = list of (image_path, duration_sec). Prathi frame duration =
    daani segment voice duration (sync). Total video == total voice.
    Concat demuxer vadam - dani lo still images ki duration drop avthundi
    (~3s pothundi, tested). Andhuke prathi image ni -loop 1 -t dur input ga
    ichi, concat filter tho join chestunnam - idi exact ga untundi.
    MP3 concat padding (~0.3s) kosam last frame ni konchem extend chestundi,
    so video stream == audio stream == total.
    Ken Burns ON (config ken_burns, default True, user approved 2026-11-25):
    same sync, but each segment slowly zooms/pans with a 0.3s crossfade.
    --no-ken-burns (or ken_burns=false) falls back to the static path below."""
    if CFG.get("ken_burns", True):
        return render_video_synced_kenburns(frames, audio_path, out_path, size)
    if len(frames) > 60:
        # Kinetic v8 sub-frames: one ffmpeg input per frame OOMs (see
        # _render_video_synced_demuxer) — use the concat demuxer.
        return _render_video_synced_demuxer(frames, audio_path, out_path, size)
    w, h = size
    audio_dur = audio_duration(audio_path) if audio_path and Path(audio_path).exists() else 0.0
    video_sum = sum(d for _, d in frames)
    total = max(video_sum, audio_dur)
    # Last frame ki extra time (audio padding cover cheyyadaniki)
    frames = list(frames)
    if total > video_sum and frames:
        frames[-1] = (frames[-1][0], frames[-1][1] + (total - video_sum))
    cmd = ["ffmpeg", "-y"]
    for im, dur in frames:
        cmd += ["-loop", "1", "-t", f"{dur:.2f}", "-i", str(im)]
    n = len(frames)
    if audio_path and Path(audio_path).exists():
        cmd += ["-i", str(audio_path)]
    filt = "".join(f"[{i}:v]scale={w}:{h},format=yuv420p,setsar=1[v{i}];" for i in range(n))
    filt += "".join(f"[v{i}]" for i in range(n)) + f"concat=n={n}:v=1:a=0[vout]"
    cmd += ["-filter_complex", filt, "-map", "[vout]"]
    if audio_path and Path(audio_path).exists():
        cmd += ["-map", f"{n}:a"]
    cmd += ["-t", f"{total:.2f}", "-c:v", "libx264", "-crf", "20", "-r", "30", "-pix_fmt", "yuv420p"]
    if audio_path and Path(audio_path).exists():
        cmd += ["-c:a", "aac", "-b:a", "128k"]
    cmd += [str(out_path)]
    r = subprocess.run(cmd, capture_output=True, text=True, timeout=600)
    if r.returncode != 0:
        raise RuntimeError(f"FFmpeg failed: {r.stderr[-2000:]}")
    return total


def audio_duration(path):
    try:
        r = subprocess.run(["ffprobe", "-v", "error", "-show_entries", "format=duration",
                            "-of", "default=noprint_wrappers=1:nokey=1", str(path)],
                           capture_output=True, text=True, timeout=30)
        return float(r.stdout.strip())
    except Exception:
        return 0.0


def render_video(images, audio_path, duration, out_path, size):
    """Concat still images, each equal duration, + audio if present. FFmpeg only."""
    w, h = size
    tmp = Path(out_path).parent / "concat.txt"
    n = len(images)
    per = max(1.0, duration / n) if duration > 0 else 3.0
    total = per * n
    with open(tmp, "w", encoding="utf-8") as f:
        for im in images:
            f.write(f"file '{Path(im).resolve()}'\n")
            f.write(f"duration {per:.2f}\n")
        f.write(f"file '{Path(images[-1]).resolve()}'\n")
    cmd = ["ffmpeg", "-y", "-f", "concat", "-safe", "0", "-i", str(tmp)]
    if audio_path and Path(audio_path).exists():
        cmd += ["-i", str(audio_path), "-t", f"{total:.2f}"]
    else:
        cmd += ["-t", f"{total:.2f}"]
    cmd += ["-vf", f"scale={w}:{h},format=yuv420p", "-c:v", "libx264",
            "-r", "30", "-pix_fmt", "yuv420p"]
    if audio_path and Path(audio_path).exists():
        cmd += ["-c:a", "aac", "-shortest"]
    cmd += [str(out_path)]
    r = subprocess.run(cmd, capture_output=True, text=True, timeout=600)
    if r.returncode != 0:
        raise RuntimeError(f"FFmpeg failed: {r.stderr[-2000:]}")
    return total


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("--format", choices=["shorts", "long", "auto"], default="auto")
    ap.add_argument("--voice-engine", choices=["edge-tts", "piper", "gTTS", "indicf5"],
                    default=None, help="Voice engine override (default: config voice_engine). "
                    "indicf5 = user's own voice clone, slow - test manually first.")
    ap.add_argument("--topic-id", default=None, help="Force one topic (testing kosam)")
    ap.add_argument("--dry-run", action="store_true", help="Script + metadata only, used_log lo rayadu, TTS/render cheyyadu")
    ap.add_argument("--no-tts", action="store_true")
    ap.add_argument("--no-render", action="store_true")
    ap.add_argument("--compact-shorts", action="store_true",
                    help="Shorts 25-30s cut (hard cap 30s): _compact_plan "
                         "short form - hook + 2 points + takeaway + short "
                         "CTA, 3rd point only if the estimate stays in band; "
                         "Piper lift = piper_speedup_shorts (1.25x)")
    ap.add_argument("--no-ken-burns", action="store_true",
                    help="Ken Burns animation OFF for this run (static frames). "
                         "Default is ON (config ken_burns).")
    ap.add_argument("--no-kinetic", action="store_true",
                    help="Kinetic typography OFF for this run (old photo-panel "
                         "style). Default is ON (config kinetic_style) — "
                         "black bg + lime keyword + one sentence per screen, "
                         "voice only, hard cuts (see KINETIC_STYLE.md).")
    ap.add_argument("--no-kinetic-rotate", action="store_true",
                    help="Rotate-and-stop OFF for this run (one static card "
                         "frame per chunk, same badge/text). Default is ON "
                         "(config kinetic_rotate). Faster render; use if a "
                         "run is too slow.")
    ap.add_argument("--no-content-images", action="store_true",
                    help="Content-matched photos OFF for this run (gradient "
                         "frames only). Default is ON (config content_images).")
    ap.add_argument("--out-dir", default=None)
    args = ap.parse_args()
    if args.voice_engine:
        CFG["voice_engine"] = args.voice_engine
    if args.no_ken_burns:
        CFG["ken_burns"] = False
    if args.no_kinetic:
        CFG["kinetic_style"] = False
    if args.no_kinetic_rotate:
        CFG["kinetic_rotate"] = False
    if args.no_content_images:
        CFG["content_images"] = False

    fmt = args.format
    if fmt == "auto":
        # IST time batti: 09:00 / 13:00 Shorts, 19:00 Long. GitHub cron IST ki set chesam.
        hour = ist_now().hour
        fmt = "long" if hour >= 18 else "shorts"
        print(f"[auto] IST hour={hour} -> format={fmt}")

    data = load_json(TOPICS_FILE, {})
    topics = data.get("topics", [])
    if not topics:
        print("ERROR: topics.json lo topics levu", file=sys.stderr)
        return 1
    used = load_json(USED_LOG, [])
    if not isinstance(used, list):
        used = []

    if args.topic_id:
        topic = next((t for t in topics if t["id"] == args.topic_id), None)
        if not topic:
            print(f"ERROR: topic-id {args.topic_id} topics.json lo ledu", file=sys.stderr)
            return 1
        cycle = (len(used) // len(topics)) + 1
    else:
        topic, cycle = pick_next_topic(topics, used)
    style = pick_style(used, fmt, topic, cycle)
    compact = bool(getattr(args, "compact_shorts", False)) and fmt == "shorts"
    script, target = build_script(topic, style, fmt, compact=compact)
    title = build_title(topic, style, fmt)
    desc = build_description(topic, style, fmt, title)
    tags = list(dict.fromkeys(topic.get("tags", []) + ["telugu", "telugu videos"]))
    chash = content_hash(topic["id"], style, fmt, script)

    # --- UNIQUENESS CHECK: exact duplicate refuse ---
    if any(e.get("hash") == chash for e in used):
        print(f"REFUSED duplicate: topic={topic['id']} style={style} format={fmt} hash={chash}")
        print("Next unused topic/style tho malli try cheyyandi.")
        return 2
    if not args.dry_run and any(e.get("topic_id") == topic["id"] and e.get("style") == style
                                and e.get("format") == fmt for e in used):
        print(f"REFUSED: ee combo already used: {topic['id']} / {style} / {fmt}")
        return 2

    size = (1080, 1920) if fmt == "shorts" else (1920, 1080)
    stamp = ist_now().strftime("%Y%m%d-%H%M")
    out_dir = Path(args.out_dir) if args.out_dir else OUTPUT_DIR / f"{stamp}_{fmt}_{topic['id']}"
    out_dir.mkdir(parents=True, exist_ok=True)
    audio_path = out_dir / "voiceover.mp3"
    video_path = out_dir / "video.mp4"
    thumb_path = out_dir / "thumbnail.jpg"

    print(f"Topic: {topic['id']} | Style: {style} | Format: {fmt} | Cycle: {cycle}")
    print(f"Title: {title}")
    print(f"Target: {target}")
    print(f"Hash: {chash}")
    print(f"Out: {out_dir}")

    # --- SYNCED VOICEOVER: per-segment TTS, frame = voice duration ---
    # Voice priority: edge-tts neural -> Piper neural -> gTTS last only.
    # Prathi segment ki alaga TTS + duration measure.
    segments = get_segments(topic, style, fmt, script, compact=compact)
    print(f"Segments: {len(segments)} (one frame per segment, sync kosam)")
    duration = 0.0
    tts_ok = False
    tts_engine = "none"
    seg_durations = []
    voice = STYLE_VOICES[style]
    audio_path = out_dir / "voiceover.mp3"
    final_audio = out_dir / "final_audio.m4a"  # AAC audio -> .m4a container (.mp3 rejects AAC)
    bg_info = "none"
    if not args.dry_run and not args.no_tts:
        try:
            audio_path, tts_engine, seg_durations, duration = make_segment_audios(
                segments, voice, out_dir, style, fmt,
                category=topic.get("category"))
            tts_ok = duration > 0
            print(f"Voiceover OK ({tts_engine}, rate={CFG['voice_rate']}): "
                  f"{audio_path} ({duration:.1f}s, voice={voice})")
        except Exception as e:
            tts_engine = "none"
            print(f"WARNING: TTS motham failed ({str(e)[:200]}). "
                  f"Estimated durations tho silent+music video chestunnam.")
            audio_path = None
    if not tts_ok:
        # Estimate per segment: Telugu ~2.2 words/sec speaking
        seg_durations = [round(len(s["spoken"].split()) / 2.2 + (0.3 if i < len(segments) - 1 else 0), 2)
                         for i, s in enumerate(segments)]
        duration = sum(seg_durations)
        print(f"Estimated duration: {duration:.1f}s (segments: {seg_durations})")

    # --- BACKGROUND MUSIC: voice kindha low-volume instrumental ---
    # Real track: assets/bg_music.mp3 (Kevin MacLeod "Carefree", CC BY 4.0).
    # Lekapothe generated ambient pad fallback (README lo honest ga undi).
    music_path = None
    if CFG.get("kinetic_style"):
        # KINETIC v7: voice only, no bg music — like the Rurka reel.
        bg_info = "none — kinetic style (voice only, no bg music)"
        print("BG music: OFF (kinetic style — voice only)")
    elif not args.dry_run:
        try:
            music_path, bg_info = ensure_bg_music(out_dir)
            print(f"BG music: {music_path} ({bg_info}, volume={CFG['bg_music_volume']})")
        except Exception as e:
            print(f"WARNING: BG music failed ({str(e)[:150]}), music lekunda chestunnam.")
            music_path = None

    # --- Images + Thumbnail + Video (SYNCED: frame duration = voice duration) ---
    rendered = False
    video_duration = 0.0
    segment_images = []
    if not args.dry_run and not args.no_render:
        try:
            frames = []
            # Per-beat picture pool (kinetic v8): the on-disk content-image
            # pool, rotated deterministically per segment. Beat 0 is always
            # the segment's own fetched photo; later beats take pool photos.
            _pool_start = int(hashlib.md5(
                f"{topic['id']}:{fmt}".encode()).hexdigest()[:8], 16)
            for i, seg in enumerate(segments):
                p = out_dir / f"frame_{i}.png"
                # Content-matched photo: segment Telugu text -> keyword ->
                # free photo (Wikimedia Commons -> Openverse -> gradient).
                bg_photo = None
                img_info = {"index": i, "keyword_telugu": "", "query": "",
                            "status": "fallback", "source": "gradient",
                            "url": "", "license": "", "file": ""}
                if CFG.get("content_images", True):
                    tel, query = detect_image_query(seg["display"], topic)
                    img_info["keyword_telugu"] = tel
                    img_info["query"] = query
                    # Photo diversity: avoid photos already used for other
                    # topics (recorded in used_log.json 'photos', plus
                    # photos fetched earlier in this run).
                    _avoid = {s.get("url") for s in segment_images if s.get("url")}
                    for _e in used:
                        _avoid |= set(_e.get("photos") or [])
                    fetched = fetch_content_image(query, topic_id=topic["id"],
                                                  avoid_urls=_avoid)
                    for k in ("status", "source", "url", "license"):
                        img_info[k] = fetched.get(k, "")
                    if fetched.get("path"):
                        bg_photo = fetched["path"]
                        img_info["file"] = str(fetched["path"])
                    print(f"  [img {i}] {img_info['status']}: "
                          f"'{tel or query}' -> {img_info['source']}")
                segment_images.append(img_info)
                if seg.get("end_card"):
                    # Subscribe end-card with button pop-in: same card at
                    # 0.7 / 0.85 / 1.0 button scale as 3 quick sub-frames.
                    # Durations add up to the segment duration exactly,
                    # so the voice stays in sync (audio is untouched).
                    d = seg_durations[i]
                    if d >= 1.6:
                        splits = [(0.7, 0.5), (0.85, 0.5), (1.0, d - 1.0)]
                    else:
                        splits = [(1.0, d)]
                    for j, (scale, sdur) in enumerate(splits):
                        pj = out_dir / f"frame_{i}_card{j}.png"
                        make_end_card_image(size, pj, bg_image=bg_photo,
                                            button_scale=scale,
                                            kinetic=bool(CFG.get("kinetic_style")))
                        frames.append((pj, sdur))
                elif CFG.get("kinetic_style"):
                    # KINETIC v8: one segment -> several hard-cut chunk
                    # frames (word-by-word highlight) + per-beat pictures
                    # with rotate-and-stop. Durations sum to the segment
                    # voice duration, so sync is untouched.
                    seg_photos = [bg_photo] if bg_photo else []
                    seg_photos += _kinetic_pool_photos(
                        exclude=seg_photos,
                        start=_pool_start + i * 3, count=3)
                    frames.extend(make_kinetic_frames(
                        seg["display"], size, str(out_dir / f"frame_{i}"),
                        seg_durations[i], bg_photo=bg_photo, fmt=fmt,
                        number=seg.get("number"),
                        title_text=topic["title"] if i == 0 else "",
                        bg_photos=seg_photos))
                else:
                    make_image(seg["display"], size, STYLE_COLORS[style], p,
                               title_text=topic["title"] if i == 0 else "",
                               bg_image=bg_photo,
                               accent=STYLE_ACCENT[style],
                               number=seg.get("number"),
                               category_label=(CATEGORY_LABEL.get(topic["category"], "")
                                               if i == 0 else None))
                    frames.append((p, seg_durations[i]))
            # Thumbnail photo: the LAST distinct segment photo, NOT the
            # first frame's photo - so the thumbnail is a different image
            # from any video frame. Falls back to the first photo only
            # when every segment used the same photo.
            _thumb_files = list(dict.fromkeys(
                Path(s["file"]) for s in segment_images if s.get("file")))
            thumb_bg = _thumb_files[-1] if _thumb_files else None
            thumb_first = _thumb_files[0] if _thumb_files else None
            # What If style thumbnail: Shorts -> vertical (1080, 1920),
            # Long -> landscape (1280, 720); big data line from the topic.
            thumb_size = (1080, 1920) if fmt == "shorts" else (1280, 720)
            thumb_data = thumbnail_data_line(topic)
            make_thumbnail(title, style, thumb_path, bg_image=thumb_bg,
                           category_label=CATEGORY_LABEL.get(topic["category"], ""),
                           size=thumb_size, data_line=thumb_data)
            # Mix voice + music into ONE audio stream, total length = voice length
            if music_path:
                mix_voice_music(audio_path if tts_ok else _silent_audio(out_dir, duration),
                                music_path, duration, final_audio)
                render_audio = final_audio
            else:
                render_audio = audio_path if tts_ok else None
            if CFG.get("kinetic_style"):
                # KINETIC v7: hard cuts, not Ken Burns crossfades — the
                # chunk change IS the cut. Evidence drift already happens
                # inside each frame (PIL zoom 1.00 -> 1.06).
                CFG["ken_burns"] = False
            video_duration = render_video_synced(frames, render_audio, video_path, size)
            rendered = video_path.exists() and video_path.stat().st_size > 0
            print(f"Video OK: {video_path} ({video_path.stat().st_size/1024:.0f} KB, "
                  f"video={video_duration:.1f}s vs voice={duration:.1f}s, "
                  f"diff={abs(video_duration - duration):.2f}s)")
            print(f"Thumbnail OK: {thumb_path}")
        except Exception as e:
            print(f"ERROR: Render failed: {e}", file=sys.stderr)
            return 3
    else:
        # dry-run / no-render: thumbnail matrame test kosam chestham (fast, no ffmpeg)
        try:
            make_thumbnail(title, style, thumb_path)
            print(f"Thumbnail OK (dry-run): {thumb_path}")
        except Exception as e:
            print(f"WARNING: Thumbnail failed: {e}")

    meta = {
        "topic_id": topic["id"], "category": topic["category"], "style": style,
        "format": fmt, "cycle": cycle, "title": title, "description": desc,
        "tags": tags, "hash": chash, "script": script, "target": target,
        "duration_sec": round(duration, 1),
        "video_duration_sec": round(video_duration, 1) if rendered else 0,
        "sync_diff_sec": round(abs(video_duration - duration), 2) if rendered else None,
        "segment_durations_sec": seg_durations,
        "segments": [{"spoken": s["spoken"], "display": s["display"],
                      "number": s.get("number"),
                      "end_card": bool(s.get("end_card"))} for s in segments],
        "hashtags": build_hashtags(topic, fmt),
        "tts_ok": tts_ok, "tts_engine": tts_engine,
        "voice": voice, "voice_rate": CFG["voice_rate"],
        "piper_speedup": CFG["piper_speedup"],
        "piper_speedup_shorts": CFG["piper_speedup_shorts"],
        "compact_shorts": compact,
        "ken_burns": CFG["ken_burns"],
        "ken_burns_zoom": CFG["ken_burns_zoom"],
        "ken_burns_crossfade_sec": CFG["ken_burns_crossfade_sec"],
        "ken_burns_fade_in_sec": CFG["ken_burns_fade_in_sec"],
        "kinetic_style": bool(CFG.get("kinetic_style")),
        "kinetic_accent": CFG.get("kinetic_accent", "#C6FF00"),
        "kinetic_rotate": bool(CFG.get("kinetic_rotate", True)),
        "kinetic_fps": int(CFG.get("kinetic_fps", 12)),
        "kinetic_frames": len(frames) if 'frames' in dir() else 0,
        "voice_style": voice_style_for_category(
            topic.get("category"), style)[0],
        "voice_style_speed": voice_style_for_category(
            topic.get("category"), style)[1]["speed"],
        "voice_style_pitch": voice_style_for_category(
            topic.get("category"), style)[1]["pitch"],
        "voice_style_pause": voice_style_for_category(
            topic.get("category"), style)[1]["pause"],
        "content_images": CFG["content_images"],
        "content_image_source": ("Wikimedia Commons (free, CC, no key) -> "
                                 "Openverse fallback -> gradient fallback"),
        "segment_images": segment_images,
        "bg_music": bg_info, "bg_music_volume": CFG["bg_music_volume"],
        "rendered": rendered,
        "video_file": str(video_path) if rendered else "",
        "thumbnail_file": str(thumb_path),
        "thumbnail_size": list(thumb_size) if 'thumb_size' in dir() else [1280, 720],
        "thumbnail_data_line": thumb_data if 'thumb_data' in dir() else "",
        "thumbnail_photo": str(thumb_bg) if 'thumb_bg' in dir() else "",
        "thumbnail_photo_differs_from_first_frame": bool(
            'thumb_bg' in dir() and 'thumb_first' in dir()
            and thumb_bg is not None and thumb_first is not None
            and str(thumb_bg) != str(thumb_first)),
        "audio_file": str(final_audio) if rendered and final_audio.exists() else (str(audio_path) if tts_ok else ""),
        "created_ist": ist_now().isoformat(),
    }
    save_json(out_dir / "metadata.json", meta)
    print(f"Metadata: {out_dir / 'metadata.json'}")

    if args.dry_run:
        print("DRY-RUN: used_log.json lo rayaledu. Real run lo matrame topic consume avthundi.")
        return 0

    # --- Log it: idi consume ayyindi, malli raadu ---
    # 'photos' records the photo URLs this video used, so future runs
    # can avoid reusing the same photo for a different topic.
    used.append({"date": ist_now().strftime("%Y-%m-%d %H:%M IST"), "topic_id": topic["id"],
                 "category": topic["category"],
                 "style": style, "format": fmt, "cycle": cycle, "title": title,
                 "hash": chash, "output": str(out_dir),
                 "photos": [s.get("url", "") for s in segment_images if s.get("url")]})
    save_json(USED_LOG, used)
    print(f"Logged to used_log.json (total used: {len(used)} / {len(topics)} topics in bank)")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
