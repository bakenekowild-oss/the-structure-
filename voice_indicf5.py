"""User's own voice for NJK Workz videos - IndicF5 voice clone (free).

PROVEN LOCALLY 2026-11-25 (user listened, "Audio baganey undhi"):
  - Model: ai4bharat/IndicF5 (gated on Hugging Face, free, terms accepted
    2026-11-25, read token needed).
  - Ref audio: trimmed 14.90s copy of the user's recording. The original
    is 15.67s and f5_tts clips ANY ref over 15s (preprocess_ref_audio_text),
    which cut the last ~4.8s while the ref text stayed full - text/audio
    mismatch. Trimmed ref -> NO "clipping short" warning, output 2.76s.
  - Ref text MUST be the Telugu-script transcript of the ref audio,
    word-for-word (see REF_TEXT below - the Raju purse story).
  - Target text MUST be Telugu script, not Roman. Roman Tanglish test
    (run4, 2.28s) was unintelligible; Telugu script is what worked.
  - torch.set_num_threads(2): with 1 thread a single sentence took
    11+ min with no progress on a 1.5-CPU VM. Model is loaded ONCE
    (get_model) and reused for all segments of a video - do NOT reload
    per segment.
  - Whisper-small transcribed the fixed output as garbage, but the user
    listening said it is good. Human listening is the final judge here,
    not Whisper.

HONEST LIMITS - read before turning this on for automatic runs:
  - SLOW. One short sentence took ~25 min on the 1.5-CPU sandbox VM.
    A Shorts (5 segments) and a Long (many more) will take far longer
    than edge-tts (seconds). GitHub Actions runners are faster, but
    this has NOT been timed there yet. Do ONE manual test run first
    and measure it before flipping config voice_engine to "indicf5"
    for the scheduled 09:00 / 13:00 / 19:00 runs.
  - If IndicF5 fails for any segment, generator.py falls back to
    edge-tts for the WHOLE video (one voice per video, never mixed),
    so a scheduled slot is never lost because of the clone.
  - The ref audio is the user's REAL voice. NEVER commit it to the
    public repo. On GitHub it comes from the INDICF5_REF_B64 secret
    (base64 of the trimmed 14.9s mp3), restored by daily.yml.
    HF token comes from the HF_TOKEN secret (gated model).

Usage from generator.py:
    from voice_indicf5 import make_voiceover_indicf5
    make_voiceover_indicf5(text_te, ref_audio, REF_TEXT, out_wav)
"""
import os

os.environ.setdefault("TOKENIZERS_PARALLELISM", "false")

# Telugu-script transcript of the trimmed ref audio, user-confirmed.
# (Raju purse story - same text as generate_test_te_fixed.py)
REF_TEXT = (
    "హాయ్ రా ఎలా ఉన్నావ్ రా బాగున్నావా తిన్నావా ఏ రా గోబి ఆహ్ ఇంకా చెప్పాలి "
    "అంటే రాజు మనోడే పర్స్ దొరికింది వాడికి ఇంకా చాలా పనులు ఉన్నాయి "
    "బడికి కూడా పోతాడు వాడు పర్స్ దొరుకుతానే, పర్స్ దొరుకుతానే "
    "పోయేసి పోలీస్ స్టేషన్ లో ఇచ్చేసాడు ఆ ఓకేనా"
)

_MODEL = None

# ---------------------------------------------------------------------------
# VOICE STYLES (2026-12-06, from output/kinetic-test/VOICE_STYLE.md).
# CANONICAL table — generator.py imports this (voice_style_for_category);
# its _FALLBACK_VOICE_STYLES copy is only used if this import fails.
# Keep the two in sync. Category -> style; style -> speed (playback
# rate), pitch (semitones), pause (extra silence between sentences).
# Speed NEVER above 1.15x (Telugu sounds rushed/choppy above that) and
# never below 0.88x. Hook (first sentence) = style speed +0.05x, capped
# at 1.15x. End-card CTA = Strong (1.00x, +1). Keyword ~10% slower is
# NOT implemented — it needs per-word TTS splits.
# The IndicF5 model itself takes NO speed/pitch arguments: styling is a
# post-process on the generated WAV (see apply_voice_style below), so it
# can never break the clone — on any ffmpeg failure the original audio
# is kept. edge-tts gets speed only, via its rate kwarg (plain text;
# SSML is forbidden — edge-tts 7.x speaks SSML markup aloud).
# ---------------------------------------------------------------------------
VOICE_STYLES = {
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
_STYLE_FOR_GEN_STYLE = {"story": "calm", "facts": "energetic",
                        "funny": "fun", "motivational": "strong"}


def style_for_category(category, style_name=None):
    """(style_name, {speed, pitch, pause}) for a topic category.
    Category wins; else the generator style name maps; else Strong
    (1.00x, neutral). Categories not in VOICE_STYLE.md's original table
    (health, food, tech, money, culture, sports) are mapped by nearest
    feel — see the table above."""
    cat = (category or "").strip().lower()
    for name, st in VOICE_STYLES.items():
        if cat and cat in [c.lower() for c in st.get("categories", [])]:
            return name, st
    mapped = _STYLE_FOR_GEN_STYLE.get((style_name or "").strip().lower())
    if mapped and mapped in VOICE_STYLES:
        return mapped, VOICE_STYLES[mapped]
    return "strong", VOICE_STYLES["strong"]


def apply_voice_style(in_path, out_path, speed=1.0, pitch=0, sample_rate=24000):
    """Tempo + pitch shift on a WAV (ffmpeg only). Pitch: asetrate raises
    pitch AND tempo by f=2^(pitch/12); atempo then corrects tempo back
    to `speed`, keeping the pitch. Returns True if applied, False if
    skipped (speed 1.0 + pitch 0) or failed — on failure the caller MUST
    keep the original audio (voice never breaks because of styling)."""
    import subprocess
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


def get_model(hf_token=None):
    """Load IndicF5 once and cache it. Raises on failure so the caller
    can fall back to edge-tts honestly."""
    global _MODEL
    if _MODEL is not None:
        return _MODEL
    import torch
    torch.set_num_threads(2)
    from transformers import AutoModel
    kwargs = {"trust_remote_code": True}
    if hf_token:
        kwargs["token"] = hf_token
    print("IndicF5: loading ai4bharat/IndicF5 ...", flush=True)
    _MODEL = AutoModel.from_pretrained("ai4bharat/IndicF5", **kwargs)
    print("IndicF5: model loaded.", flush=True)
    return _MODEL


def check_ref_audio(ref_audio):
    """Ref must be <= 15s or f5_tts clips it silently (text/audio
    mismatch). Returns duration in seconds; raises if missing."""
    import soundfile as sf
    if not os.path.exists(ref_audio):
        raise RuntimeError(f"IndicF5 ref audio ledu: {ref_audio} "
                           "(INDICF5_REF_B64 secret nunchi restore cheyyali, daily.yml chudandi)")
    info = sf.info(ref_audio)
    if info.duration > 15.0:
        raise RuntimeError(f"IndicF5 ref audio {info.duration:.2f}s > 15s - "
                           "f5_tts clips it. 14.9s ki trim cheyyali.")
    return info.duration


def make_voiceover_indicf5(text_te, ref_audio, ref_text, out_wav, hf_token=None):
    """Generate one segment in the user's voice. text_te = Telugu script.
    Returns engine name ('indicf5'). Raises on failure."""
    import numpy as np
    import soundfile as sf
    check_ref_audio(ref_audio)
    model = get_model(hf_token)
    print(f"IndicF5: generating ({len(text_te)} chars) ...", flush=True)
    audio = model(text_te, ref_audio_path=ref_audio, ref_text=ref_text)
    if audio.dtype == np.int16:
        audio = audio.astype(np.float32) / 32768.0
    audio = np.array(audio, dtype=np.float32)
    sf.write(out_wav, audio, samplerate=24000)
    print(f"IndicF5: wrote {out_wav} dur={len(audio) / 24000:.2f}s", flush=True)
    return "indicf5"
