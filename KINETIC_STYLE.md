# KINETIC STYLE — NJKWorkz (v8 merged final, 2026-12-06)

Source of the look: Jesse Rurka Instagram reel `Dgkxd-5iY6Z`
(Riemann proof / Meta AI chief), watched in full. The reel is a
faceless motion-graphics explainer — **the text IS the visual**.
This file is the exact spec the code in `generator.py`
(`make_kinetic_frames` / `make_kinetic_image` / `_kinetic_base_image`)
implements. If code and this file ever disagree, fix the code to match
this file.

v8 merges the three approved test renderers in
`output/kinetic-test/` (user: "Nice yes", 2026-12-06) into the
generator, so ALL videos get the final look automatically:
- `render_stylish.py` — badge v2 + Noto Serif Telugu Black + keyword
  gradient + glow + underline
- `render_epic.py` — per-beat picture list + rotate-and-stop
- `render_final.py` — the merged final test (badge v2 + Serif + 4
  cartoon pictures changing every 2s)
- `VOICE_STYLE.md` — per-category voice styles (same approval)

## Why the old style was boring

Old style (`make_image`, still available with `--no-kinetic`):
full-frame content photo or colour gradient, one big dark panel in
the centre, the WHOLE segment sentence in white on it, one static
frame per segment, centred zoom only (1.00x -> 1.06x) + fade +
crossfade, "Carefree" bg music underneath. The text never changes
inside a segment, nothing is highlighted, the photo is the visual
and the text sits on top of it. Result: a slideshow, not a video.

## The kinetic recipe (copy this exactly)

1. **Background: pure black** `(0, 0, 0)`, with a faint dark grid
   `(26, 26, 26)`, 120 px spacing. No gradient, no photo background,
   no colour per category. Every video looks the same — that IS the
   brand.
2. **ONE accent colour only: lime `#C6FF00` = `(198, 255, 0)`.**
   It is used for exactly three things: the spoken keyword (gradient
   fill + glow), the lime underline bar under that keyword, and the
   lime border around the evidence card. Nothing else is lime.
   (The reel uses orange-gold only for the zeta spiral / fireball
   and orange-red only for the Claude asterisk — we have no such
   element, so we use no second accent at all.)
3. **Badge v2 on EVERY frame (top centre) — this replaces the old
   plain typed title line.** Red-gradient pill (bright red
   `(245, 32, 42)` -> dark red `(130, 4, 12)`), double glow (red
   halo + lime halo), 4 px lime outline + thin inner dark line.
   Left: headphones emblem — black disc, white ring, white play
   triangle, headphones arc + ear pads (drawn, no image asset).
   Text: "NJK" white-gradient + "WORKZ" lime-gradient, Noto Sans
   Black 58 px, wide letter-spacing. Under the badge, the tagline
   "EVERY FRAME • A UNIQUE WORLD" in grey, 22 px, wide spacing.
   Shorts: pill 780x104 at y 36, tagline at y ~150. Long: same badge
   at 0.8x scale. The topic title is NOT drawn as text any more —
   the badge IS the title; the hook sentence carries the topic.
4. **Text: Noto Serif Telugu Black (editorial / premium serif Black),
   sentence case, one short sentence at a time.** Latin/digits:
   Noto Serif Black. Shorts 88 px, Long 76 px, line height 1.30x.
   Every word gets a soft drop shadow (offset +3/+4, blur 2).
   Unspoken words are grey `(158, 158, 158)`; words already spoken
   are white `(255, 255, 255)`; the spoken keyword is a white->lime
   vertical gradient fill + lime glow (blur 10) + 8 px lime
   underline bar. Unspoken keyword is dim grey `(110, 110, 110)`.
   Words not yet spoken stay grey — the viewer reads ahead in grey
   and the voice "lights up" the words.
5. **Kinetic timing: the keyword / highlight changes every 1–2 s.**
   Implementation: each segment is split into word chunks of
   ~1.5 s each (`round(duration / 1.5)`, min 1 chunk, max one chunk
   per word). Each chunk is one BEAT; the beat change is a
   **hard cut** — no crossfade, no fade-in. Chunk durations sum to
   exactly the segment voice duration, so voice sync is untouched.
6. **Visual beats: 3–5 s per segment** (one segment = one sentence /
   one point). ~5–7 segments per Short (25–30 s), ~10+ per Long.
7. **Evidence card: the proof, not the background — and it MOVES.**
   One picture per beat, entering with a 3D rotate-and-stop:
   Y-rotation 75deg -> 0deg over the first 1.2 s of the beat
   (smoothstep ease-out, perspective warp, brightness 0.55 -> 1.0
   as it turns), then STOPS front-facing, sharp, for the rest of
   the beat. Hard cut to the next picture at each beat boundary.
   Card: 960x640, centre (540, 1320) Shorts; 820x546, centre
   (1420, 540) Long. Soft shadow under the card, 6 px lime border.
   Beat 0 is always the segment's own content photo (Wikimedia
   Commons / Openverse, same free sources as before). Later beats
   rotate through the on-disk content-image pool
   (`assets/content_images`, already downloaded — no network, no
   generation). No photo available -> dark panel `(18, 18, 18)`
   with the keyword in big lime text, same box/border, no rotation.
   The old v7 tilted -2deg panel with grey border is RETIRED.
8. **No presenter, no background music, voiceover only.**
   `bg_music_volume` is ignored in kinetic mode; the mix is voice
   only. The user's own voice via IndicF5 (config `voice_engine`:
   `indicf5`) is unchanged.
9. **Voice styles (per category, automatic — see VOICE_STYLE.md).**
   The voice is still the user's own (IndicF5 clone); only pace,
   pitch and pauses change per video type. Speed never above 1.15x
   (Telugu sounds rushed/choppy above that) and never below 0.88x.
   Hook (first sentence) always energetic: style speed +0.05x,
   capped at 1.15x. End-card CTA always Strong (1.00x, pitch +1).

   | Style | Categories | Speed | Pitch | Pause |
   |---|---|---|---|---|
   | Energetic | facts, cinema, tollywood, trending, sports | 1.08x | +2 | 0.25s |
   | Calm story | stories, kids, moral, health, culture | 0.92x | −1 | 0.55s |
   | Strong | motivation, success, life-lessons, money | 1.00x | +1 | 0.45s |
   | Curious | science, history, unknown-facts, tech | 0.97x | 0 | 0.50s |
   | Devotional | devotion, bhakti | 0.90x | −1 | 0.60s |
   | Fun | comedy, animals, kids-facts, food | 1.10x | +3 | 0.20s |

   Categories not in the original table (health, food, tech, money,
   culture, sports) are mapped by nearest feel. How each engine
   applies it: edge-tts = rate kwarg only (plain text — SSML is
   FORBIDDEN, v6 lesson); IndicF5 = ffmpeg post-process on the WAV
   (asetrate pitch shift + atempo tempo correction — any failure
   keeps the original clone audio); Piper = atempo lift x style
   speed + pitch in one ffmpeg pass; gTTS = atempo x style speed.
   Keyword ~10% slower is NOT implemented (needs per-word TTS
   splits — would double TTS calls per segment).
10. **End card = comment CTA.** Black bg, channel name white,
    lime SUBSCRIBE button (black text), then in white:
    "COMMENT లో మీ అభిప్రాయం చెప్పండి", then grey
    "LIKE • SHARE • బెల్ నొక్కండి". The old red-gradient end card
    is kept only for non-kinetic runs.

## Layout — exact coordinates

### Shorts, 9:16, 1080 x 1920
- Badge v2: x 150–930, y 36–140; tagline y ~150–172.
- Text zone: x 72–1008, y starts 230. Text size 88 px, line
  height 1.30x. List number chip: lime Serif numeral above body.
- Evidence card: 960 x 640, centre (540, 1320) -> y 1000–1640.
- Auto-fit: if wrapped lines x line height exceed the text zone
  (card top − 40 − y), shrink the font 0.9x, max 3 tries.

### Long, 16:9, 1920 x 1080 (text LEFT, evidence RIGHT)
- Badge v2 at 0.8x scale, top centre; tagline under it.
- Text zone: x 90–910 (820 px wide), y starts ~194.
  Text size 76 px, line height 1.30x.
- Evidence card: 820 x 546, centre (1420, 540) -> x 1010–1830,
  y 267–813.
- Same number / auto-fit rules as Shorts.

## Keyword rule (pick_keyword)

1. A number in the sentence wins first (reel: "167", "41").
2. Else the longest content word (length >= 3), stopwords excluded
   (అంటే, ఇది, మీకు, ఒక, లో, కి, తెలుసా, … — full list in code).
3. Else the first word. One keyword per segment, highlighted
   everywhere that exact word appears in that segment.

## Timing rules

- Segment duration = its voice duration (measured per segment
  after TTS, as before). Nothing else changes duration.
- Chunk (beat) = ~1.5 s. A 4.5 s segment = 3 beats; a 2 s segment
  = 1 beat. Each beat renders at 12 fps sub-frames
  (`kinetic_fps`): a 1.5 s beat = 18 PNGs; rotation runs over the
  first 1.2 s (or 75% of the beat if the beat is shorter), then
  the card sits still. Sub-frame durations sum to exactly the
  beat duration (last sub-frame takes the rounding remainder).
- Beat = one segment, 3–5 s. No beat may exceed the voice.
- Hard cuts only between beats. Ken Burns ffmpeg zoom/crossfade
  is FORCED OFF for kinetic runs (`CFG["ken_burns"] = False` in
  `main()`); the only motion is the card rotation + the
  word-highlight change.
- Shorts target stays 25–30 s (compact plan unchanged). Long stays
  the same script length as before.

## Performance (measured 2026-12-06, this VM, 1.5 CPU)

- One 6 s segment (4 beats, 72 sub-frames, 1080x1920) renders in
  ~24 s = ~0.33 s/frame. A Short (~6 segments, ~300 frames) is
  ~100 s of frame rendering; a Long (~12 segments) ~3–4 min.
  GitHub Actions runners are faster, but the first scheduled run
  after this change is still the real test — check its timing.
- Caching (so it is not slower): the text+badge base layer is
  rendered ONCE per beat and reused for all 18 sub-frames; the
  badge is cached once per frame size; card shadows are cached
  per rounded angle (the same angle sequence repeats every beat);
  the perspective warp runs on the card's bounding box only, not
  the full frame (~3x faster than the test scripts, same pixels).
- If a run is too slow: `--no-kinetic-rotate` (or
  `"kinetic_rotate": false`) keeps badge + Serif text + per-beat
  pictures but renders ONE static frame per chunk — same look
  minus the rotation, much faster. `kinetic_fps` can also be
  lowered (12 -> 8).

## What is NOT in this style (do not add)

- No per-category colours (old gold/cyan/orange/rose accents are
  OFF in kinetic mode — the thumbnail still uses them, the video
  does not).
- No category chip on video frames, no progress bar, no channel
  logo bug, no lower-thirds, no captions beyond the kinetic text.
- No presenter / talking head, no animated characters.
- No bg music, no sound effects.
- No AI-generated scenes, no copyrighted movie stills/posters.
- No per-topic cartoon pictures yet — later beats rotate through
  the on-disk content-image pool, which is NOT guaranteed
  topic-matched for that beat (beat 0 always is). A per-topic
  cartoon-generation step (4 topic-related cartoon pictures per
  video, like the approved test's 167-trophy / mathematician /
  zeta-spiral / manuscript set) does NOT exist yet — it is the
  known follow-up, not part of this merge.

## Switches / rollback

- `config.json`: `"kinetic_style": true`, `"kinetic_accent": "#C6FF00"`,
  `"kinetic_rotate": true`, `"kinetic_fps": 12`.
- Off for one run: `python3 generator.py --format shorts --no-kinetic`
  (old photo-panel style + bg music + Ken Burns, exactly as before).
- Rotation off only: `--no-kinetic-rotate` (or
  `"kinetic_rotate": false` in `config.json`).
- Off permanently: set `"kinetic_style": false` in `config.json`.
- Nothing else changed: upload schedule (09:00 / 13:00 / 19:00 IST,
  3/day), channel (@NJKWorkz), voice (IndicF5), topics
  (`topics.json`), thumbnail style, and `used_log.json` dedup are
  all untouched. `metadata.json` now also records `kinetic_style`,
  `kinetic_accent`, `kinetic_rotate`, `kinetic_fps`,
  `kinetic_frames` (total frames incl. sub-frames), `voice_style`,
  `voice_style_speed`, `voice_style_pitch`, `voice_style_pause`.
- Originals kept for rollback: `/tmp/generator.py.bak`,
  `/tmp/voice_indicf5.py.bak`, `/tmp/config.json.bak`,
  `/tmp/KINETIC_STYLE.md.bak` (this VM only — re-copy before
  relying on them).

## Verification (2026-12-06, this VM)

- `python3 -m py_compile generator.py voice_indicf5.py` — pass.
- `config.json` valid JSON.
- PIL-only test `output/kinetic-test/test_merged_v8.py` — ALL 14
  checks pass: Shorts 72 frames for a 6 s segment, durations sum
  to exactly 6.000 s; badge red pill present (67,647 px); keyword
  lime present (106,093 px); beat 0 vs beat 1 card differs
  (mean abs diff 84.9); mid-rotation vs stopped differs (56.2);
  Long 1920x1080 badge + keyword present; no-photo dark card
  renders; rotate-off = 1 frame per chunk, durations sum;
  all 12 topics.json categories map to a voice style with speed
  in [0.88, 1.15]; ffmpeg style on a sine WAV: 2.00 s -> 1.85 s
  at 1.08x (expected ~1.85 s); speed 1.0 + pitch 0 = no-op.
  Sample frames (visually checked): `v8check_shorts_stopped.png`
  (card front-facing), `v8check_shorts_midrot.png` (card visibly
  mid-rotation, perspective tilt), `v8check_long.png`.
- Full main-loop smoke test (real `generator.py`, --no-tts, Shorts
  topic `amazing-human-body`, 7 segments, 414 frames, 37.7 s):
  GEN_EXIT:0, video.mp4 12.8 MB, thumbnail OK, metadata
  `kinetic_frames: 414`, `voice_style: energetic`, `rendered: true`.
  ffprobe: **duration 37.700000 s, 1131 frames — exactly the voice
  duration**. Getting there took three fixes, all in
  `_render_video_synced_demuxer` (read before touching it):
  1. One ffmpeg input per frame OOM-killed ffmpeg (414 open
     1080x1920 inputs, video.mp4 0 bytes).
  2. Temp-clip chunking fixed the OOM but lost 1.13 s
     (`-loop` image inputs run at 25 fps, so a 0.083 s sub-frame
     lost ~0.003 s each; chunk boundaries also lost/gained 1–2
     frames at the 30 fps resample).
  3. Concat demuxer, one input, exact durations — but it
     TRUNCATES a single long-duration still (the 2.64 s end-card
     frame showed for ~0.43 s; video came out 35.53 s). Fix:
     expand every frame to ~1/12 s slices in the demuxer list.
     Residual: the very last slice may lose ~1 frame (0.033 s)
     — the end card freezes 1 frame early, invisible.
  `used_log.json` was restored after each smoke run (4 entries —
  no topic was consumed by testing).
- NOT yet verified: a full rendered video with real TTS voice
  (needs TTS + ffmpeg on GitHub Actions) and the look on the
  user's phone. The first scheduled run after this change is the
  real test — check the first Short frame-by-frame before
  trusting it.
