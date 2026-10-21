#!/usr/bin/env python3
"""Generate eight deterministic ambient/chill preview tracks.

The audio is synthesized from scratch with numpy, written to a temporary
16-bit WAV, then encoded to a 96 kbps mono MP3 with ffmpeg.  No external
audio material is used.

Usage:
    python scripts/generate_audio.py
"""

from __future__ import annotations

import json
import math
import subprocess
import tempfile
import time
import wave
from dataclasses import dataclass
from pathlib import Path

import numpy as np

SR = 44_100
DURATION = 100.0
N = int(round(SR * DURATION))
TARGET_PEAK = 0.85
FADE_IN = 1.5
FADE_OUT = 2.5

REPO_ROOT = Path(__file__).resolve().parents[1]
OUTPUT_DIR = REPO_ROOT / "frontend" / "public" / "audio"


@dataclass(frozen=True)
class Chord:
    """A three-note pad voicing plus the bass root."""

    name: str
    notes: tuple[int, int, int]
    bass_midi: int


@dataclass(frozen=True)
class TrackSpec:
    number: int
    name: str
    key: str
    mode: str
    bpm: int
    chords: tuple[Chord, Chord, Chord, Chord]
    pluck_pattern: tuple[int, int, int, int, int, int, int, int]
    seed: int
    heartbeat: bool = False
    pad_attack: float = 3.0
    pad_release: float = 4.0


TRACKS: tuple[TrackSpec, ...] = (
    TrackSpec(
        number=1,
        name="A Minor Drift",
        key="A",
        mode="Aeolian",
        bpm=60,
        chords=(
            Chord("Am", (57, 60, 64), 45),
            Chord("F", (53, 57, 60), 41),
            Chord("C", (60, 64, 67), 36),
            Chord("G", (59, 62, 67), 43),
        ),
        pluck_pattern=(0, 2, 1, 2, 0, 1, 2, 1),
        seed=1_001,
        heartbeat=True,
    ),
    TrackSpec(
        number=2,
        name="C Major Window",
        key="C",
        mode="Ionian",
        bpm=76,
        chords=(
            Chord("C", (60, 64, 67), 36),
            Chord("G", (59, 62, 67), 43),
            Chord("Am", (57, 60, 64), 45),
            Chord("F", (53, 57, 60), 41),
        ),
        pluck_pattern=(0, 1, 2, 1, 2, 1, 0, 2),
        seed=2_002,
        heartbeat=True,
    ),
    TrackSpec(
        number=3,
        name="D Dorian Air",
        key="D",
        mode="Dorian",
        bpm=84,
        chords=(
            Chord("Dm", (62, 65, 69), 38),
            Chord("G", (59, 62, 67), 43),
            Chord("C", (60, 64, 67), 36),
            Chord("Am", (57, 60, 64), 45),
        ),
        pluck_pattern=(0, 2, 1, 0, 1, 2, 1, 2),
        seed=3_003,
    ),
    TrackSpec(
        number=4,
        name="F Lydian Bloom",
        key="F",
        mode="Lydian",
        bpm=68,
        chords=(
            Chord("F", (53, 57, 60), 41),
            Chord("G", (55, 59, 62), 43),
            Chord("Am", (57, 60, 64), 45),
            Chord("C", (60, 64, 67), 36),
        ),
        pluck_pattern=(2, 1, 0, 1, 2, 0, 1, 0),
        seed=4_004,
        heartbeat=True,
    ),
    TrackSpec(
        number=5,
        name="G Mixolydian Tide",
        key="G",
        mode="Mixolydian",
        bpm=88,
        chords=(
            Chord("G", (55, 59, 62), 43),
            Chord("F", (53, 57, 60), 41),
            Chord("C", (55, 60, 64), 36),
            Chord("Am", (57, 60, 64), 45),
        ),
        pluck_pattern=(0, 1, 2, 0, 2, 1, 2, 1),
        seed=5_005,
    ),
    TrackSpec(
        number=6,
        name="B-flat Evening",
        key="Bb",
        mode="Ionian",
        bpm=72,
        chords=(
            Chord("Bb", (58, 62, 65), 46),
            Chord("F", (57, 60, 65), 41),
            Chord("Gm", (55, 58, 62), 43),
            Chord("Eb", (55, 58, 63), 39),
        ),
        pluck_pattern=(0, 2, 1, 2, 1, 0, 2, 0),
        seed=6_006,
        heartbeat=True,
    ),
    TrackSpec(
        number=7,
        name="E Phrygian Ember",
        key="E",
        mode="Phrygian",
        bpm=66,
        chords=(
            Chord("Em", (52, 55, 59), 40),
            Chord("F", (53, 57, 60), 41),
            Chord("C", (55, 60, 64), 36),
            Chord("Dm", (53, 57, 62), 38),
        ),
        pluck_pattern=(0, 1, 0, 2, 1, 2, 0, 1),
        seed=7_007,
        heartbeat=True,
    ),
    TrackSpec(
        number=8,
        name="F-sharp Night",
        key="F#",
        mode="Aeolian",
        bpm=92,
        chords=(
            Chord("F#m", (54, 57, 61), 42),
            Chord("D", (57, 62, 66), 38),
            Chord("A", (57, 61, 64), 45),
            Chord("E", (52, 56, 59), 40),
        ),
        pluck_pattern=(0, 2, 1, 2, 2, 0, 1, 2),
        seed=8_008,
    ),
)


# ---------------------------------------------------------------------------
# Small synthesis helpers
# ---------------------------------------------------------------------------


def midi_to_hz(midi_note: float) -> float:
    return 440.0 * (2.0 ** ((midi_note - 69.0) / 12.0))


def smooth_rise(x: np.ndarray) -> np.ndarray:
    """Raised-cosine rise from 0 to 1."""
    u = np.clip(x, 0.0, 1.0)
    return 0.5 - 0.5 * np.cos(np.pi * u)


def smooth_fall(x: np.ndarray) -> np.ndarray:
    """Raised-cosine fall from 1 to 0."""
    u = np.clip(x, 0.0, 1.0)
    return 0.5 + 0.5 * np.cos(np.pi * u)


def normalize_bus(bus: np.ndarray) -> np.ndarray:
    peak = float(np.max(np.abs(bus)))
    if peak < 1e-12:
        return bus
    return bus / peak


def note_tail_fade(env: np.ndarray, t: np.ndarray, tail: float = 0.08) -> np.ndarray:
    """Force a smooth zero at the end of a locally rendered note."""
    if t.size == 0:
        return env
    tail = min(tail, float(t[-1]) * 0.5)
    if tail <= 0.0:
        return env
    start = float(t[-1]) - tail
    mask = t > start
    if np.any(mask):
        env[mask] *= smooth_fall((t[mask] - start) / tail)
    return env


# ---------------------------------------------------------------------------
# Instruments
# ---------------------------------------------------------------------------


def detuned_pad_note(freq: float, n: int, rng: np.random.Generator) -> np.ndarray:
    """A soft, slightly detuned additive pad note."""
    t = np.arange(n, dtype=np.float64) / SR
    tone = np.zeros(n, dtype=np.float64)
    for cents in (-5.5, 0.0, 5.5):
        f = freq * (2.0 ** (cents / 1200.0))
        phase = float(rng.uniform(0.0, 2.0 * np.pi))
        tone += np.sin(2.0 * np.pi * f * t + phase)
        tone += 0.11 * np.sin(4.0 * np.pi * f * t + phase * 0.7)
        tone += 0.04 * np.sin(6.0 * np.pi * f * t + phase * 1.3)
    return tone / (3.0 * 1.15)


def render_pads(spec: TrackSpec, block_len: float, rng: np.random.Generator) -> np.ndarray:
    """Three-note pads, changing chord every four bars."""
    pad = np.zeros(N, dtype=np.float64)
    block_index = 0
    start = 0.0
    while start < DURATION - 1e-9:
        chord = spec.chords[block_index % len(spec.chords)]
        remaining = DURATION - start
        total = min(block_len + spec.pad_release, remaining)
        n = min(N - int(round(start * SR)), int(round(total * SR)))
        if n <= 0:
            break

        t = np.arange(n, dtype=np.float64) / SR
        env = np.ones(n, dtype=np.float64)
        attack_mask = t < spec.pad_attack
        env[attack_mask] = smooth_rise(t[attack_mask] / spec.pad_attack)
        release_mask = t > block_len
        if np.any(release_mask):
            env[release_mask] = smooth_fall(
                (t[release_mask] - block_len) / spec.pad_release
            )

        # A very slow amplitude drift keeps the chord from sounding static.
        lfo_rate = 0.045 + 0.006 * (spec.number - 1)
        lfo_phase = float(rng.uniform(0.0, 2.0 * np.pi))
        env *= 1.0 + 0.055 * np.sin(
            2.0 * np.pi * lfo_rate * (start + t) + lfo_phase
        )

        start_sample = int(round(start * SR))
        for midi_note in chord.notes:
            velocity = float(rng.uniform(0.90, 1.0))
            note = detuned_pad_note(midi_to_hz(midi_note), n, rng)
            pad[start_sample : start_sample + n] += note * env * velocity

        block_index += 1
        start = block_index * block_len

    return normalize_bus(pad)


def render_bass(spec: TrackSpec, bar_len: float, rng: np.random.Generator) -> np.ndarray:
    """One softly decaying root note per bar."""
    bass = np.zeros(N, dtype=np.float64)
    bar_index = 0
    start = 0.0
    while start < DURATION - 1e-9:
        chord = spec.chords[(bar_index // 4) % len(spec.chords)]
        remaining = DURATION - start
        duration = min(bar_len * 1.22, remaining)
        n = min(N - int(round(start * SR)), int(round(duration * SR)))
        if n <= 0:
            break

        t = np.arange(n, dtype=np.float64) / SR
        freq = midi_to_hz(chord.bass_midi)
        phase = float(rng.uniform(0.0, 0.20))
        decay = max(0.30, bar_len * 0.46)
        env = (1.0 - np.exp(-t / 0.012)) * np.exp(-t / decay)
        env = note_tail_fade(env, t, tail=min(0.16, duration * 0.20))

        tone = (
            np.sin(2.0 * np.pi * freq * t + phase)
            + 0.17 * np.sin(4.0 * np.pi * freq * t + phase + 0.35)
            + 0.055 * np.sin(6.0 * np.pi * freq * t + phase + 0.80)
        )
        # Gentle saturation adds a little harmonic warmth without buzzing.
        tone = np.tanh(1.15 * tone) / np.tanh(1.15)
        start_sample = int(round(start * SR))
        bass[start_sample : start_sample + n] += tone * env

        bar_index += 1
        start = bar_index * bar_len

    return normalize_bus(bass)


def render_plucks(spec: TrackSpec, eighth_len: float) -> np.ndarray:
    """An eighth-note arpeggio with an exponential pluck envelope."""
    pluck = np.zeros(N, dtype=np.float64)
    pluck_rng = np.random.default_rng(spec.seed + 50_000)
    tau = max(0.10, eighth_len * 0.42)
    note_len = max(0.25, tau * 5.5)
    n = min(N, int(round(note_len * SR)))
    t = np.arange(n, dtype=np.float64) / SR
    base_env = (1.0 - np.exp(-t / 0.0035)) * np.exp(-t / tau)
    base_env = note_tail_fade(base_env, t, tail=0.035)

    step = 0
    start = 0.0
    while start < DURATION - 1e-9:
        chord = spec.chords[(step // 32) % len(spec.chords)]
        pattern_index = spec.pluck_pattern[step % len(spec.pluck_pattern)]
        midi_note = chord.notes[pattern_index] + 12
        if step % 32 == 23:
            midi_note += 12  # Occasional high sparkle once per chord block.
        freq = midi_to_hz(midi_note)
        phase = float(pluck_rng.uniform(0.0, 2.0 * np.pi))

        accent = 1.0 if step % 8 == 0 else (0.76 if step % 2 == 0 else 0.56)
        accent *= float(pluck_rng.uniform(0.90, 1.06))

        tone = (
            np.sin(2.0 * np.pi * freq * t + phase)
            + 0.16 * np.sin(4.0 * np.pi * freq * t + phase * 0.8)
            + 0.055 * np.sin(6.0 * np.pi * freq * t + phase * 1.2)
        )
        start_sample = int(round(start * SR))
        available = min(n, N - start_sample)
        if available > 0:
            pluck[start_sample : start_sample + available] += (
                tone[:available] * base_env[:available] * accent
            )

        step += 1
        start = step * eighth_len

    return normalize_bus(pluck)


def render_heartbeat(spec: TrackSpec, bar_len: float) -> np.ndarray:
    """A very quiet low-frequency heartbeat pulse every other bar."""
    heartbeat = np.zeros(N, dtype=np.float64)
    if not spec.heartbeat:
        return heartbeat

    pulse_len = 0.85
    n = int(round(pulse_len * SR))
    t = np.arange(n, dtype=np.float64) / SR
    # A short downward glide, then an exponential thump.
    f_start, f_end, glide = 58.0, 43.0, 0.055
    phase = 2.0 * np.pi * (f_end * t + (f_start - f_end) * glide * (1.0 - np.exp(-t / glide)))
    thump_env = (1.0 - np.exp(-t / 0.006)) * np.exp(-t / 0.14)
    thump_env = note_tail_fade(thump_env, t, tail=0.10)
    thump = np.sin(phase) * thump_env

    bar_index = 0
    start = 0.0
    while start < DURATION - 1e-9:
        if bar_index % 2 == 0:
            beat = start + 0.035
            second = beat + min(0.27, bar_len * 0.12)
            for when, gain in ((beat, 1.0), (second, 0.58)):
                idx = int(round(when * SR))
                available = min(n, N - idx)
                if available > 0:
                    heartbeat[idx : idx + available] += thump[:available] * gain
        bar_index += 1
        start = bar_index * bar_len

    return normalize_bus(heartbeat)


# ---------------------------------------------------------------------------
# Reverb: parallel feedback combs followed by series allpass filters
# ---------------------------------------------------------------------------


def feedback_comb(x: np.ndarray, delay: int, feedback: float) -> np.ndarray:
    """y[n] = x[n] + feedback * y[n - delay], computed blockwise."""
    if delay <= 0:
        return x.copy()
    y = np.zeros_like(x)
    for start in range(0, x.size, delay):
        end = min(start + delay, x.size)
        block = x[start:end].copy()
        if start >= delay:
            delayed = y[start - delay : end - delay]
            block += feedback * delayed
        y[start:end] = block
    return y


def allpass_filter(x: np.ndarray, delay: int, feedback: float) -> np.ndarray:
    """Schroeder allpass: y[n] = -g*x[n] + x[n-D] + g*y[n-D]."""
    if delay <= 0:
        return x.copy()
    y = np.zeros_like(x)
    for start in range(0, x.size, delay):
        end = min(start + delay, x.size)
        block = -feedback * x[start:end]
        if start >= delay:
            block = (
                block
                + x[start - delay : end - delay]
                + feedback * y[start - delay : end - delay]
            )
        y[start:end] = block
    return y


def render_reverb(x: np.ndarray) -> np.ndarray:
    """A compact Schroeder-style reverb for a mono bus."""
    if not np.any(x):
        return np.zeros_like(x)

    # Short pre-delay keeps the dry attack clear.
    pre_delay = int(round(0.023 * SR))
    delayed = np.concatenate((np.zeros(pre_delay, dtype=np.float64), x[:-pre_delay]))
    comb_times = (0.0297, 0.0371, 0.0411, 0.0437)
    feedback = (0.62, 0.60, 0.58, 0.56)
    wet = np.zeros_like(x)
    for delay_s, fb in zip(comb_times, feedback):
        wet += feedback_comb(delayed, int(round(delay_s * SR)), fb)
    wet /= len(comb_times)

    wet = allpass_filter(wet, int(round(0.0050 * SR)), 0.70)
    wet = allpass_filter(wet, int(round(0.0017 * SR)), 0.68)

    # Gently dull the tail; a short moving average is enough for this texture.
    wet = np.convolve(wet, np.ones(5, dtype=np.float64) / 5.0, mode="same")
    wet -= float(np.mean(wet))
    return normalize_bus(wet)


# ---------------------------------------------------------------------------
# Track rendering and encoding
# ---------------------------------------------------------------------------


def render_track(spec: TrackSpec) -> tuple[np.ndarray, dict[str, float]]:
    rng = np.random.default_rng(spec.seed)
    beat_len = 60.0 / spec.bpm
    bar_len = 4.0 * beat_len
    eighth_len = 0.5 * beat_len
    chord_block = 4.0 * bar_len

    pad = render_pads(spec, chord_block, rng)
    bass = render_bass(spec, bar_len, rng)
    pluck = render_plucks(spec, eighth_len)
    heartbeat = render_heartbeat(spec, bar_len)

    dry = (
        0.44 * pad
        + 0.34 * bass
        + 0.16 * pluck
        + 0.028 * heartbeat
    )
    send = normalize_bus(
        0.70 * pad
        + 0.12 * bass
        + 0.85 * pluck
        + 0.20 * heartbeat
    )
    wet = render_reverb(send)
    mix = dry + 0.20 * wet

    mix -= float(np.mean(mix))

    # Fade in 1.5 s and out 2.5 s with smooth raised-cosine curves.
    fade_in_n = int(round(FADE_IN * SR))
    fade_out_n = int(round(FADE_OUT * SR))
    mix[:fade_in_n] *= smooth_rise(
        np.arange(fade_in_n, dtype=np.float64) / fade_in_n
    )
    mix[-fade_out_n:] *= smooth_fall(
        np.arange(fade_out_n, dtype=np.float64) / fade_out_n
    )
    mix[0] = 0.0
    mix[-1] = 0.0

    # Peak-normalize the finished track to 0.85.
    peak = float(np.max(np.abs(mix)))
    if peak < 1e-12:
        raise RuntimeError(f"track {spec.number} rendered silence")
    mix *= TARGET_PEAK / peak

    if not np.all(np.isfinite(mix)):
        raise RuntimeError(f"track {spec.number} contains non-finite samples")

    stats = {
        "pre_norm_peak": peak,
        "rms": float(np.sqrt(np.mean(mix * mix))),
        "final_peak": float(np.max(np.abs(mix))),
    }
    return mix.astype(np.float64), stats


def write_wav(path: Path, audio: np.ndarray) -> None:
    pcm = np.round(np.clip(audio, -1.0, 1.0) * 32767.0).astype("<i2")
    with wave.open(str(path), "wb") as handle:
        handle.setnchannels(1)
        handle.setsampwidth(2)
        handle.setframerate(SR)
        handle.writeframes(pcm.tobytes())


def encode_mp3(wav_path: Path, mp3_path: Path) -> None:
    cmd = [
        "ffmpeg",
        "-hide_banner",
        "-loglevel",
        "error",
        "-y",
        "-i",
        str(wav_path),
        "-vn",
        "-codec:a",
        "libmp3lame",
        "-b:a",
        "96k",
        "-ar",
        str(SR),
        "-ac",
        "1",
        "-map_metadata",
        "-1",
        str(mp3_path),
    ]
    subprocess.run(cmd, check=True)


def probe_mp3(path: Path) -> dict:
    cmd = [
        "ffprobe",
        "-v",
        "error",
        "-select_streams",
        "a:0",
        "-show_entries",
        "stream=codec_name,sample_rate,channels,bit_rate:format=duration,size",
        "-of",
        "json",
        str(path),
    ]
    result = subprocess.run(cmd, check=True, capture_output=True, text=True)
    return json.loads(result.stdout)


def format_mb(num_bytes: int) -> float:
    return num_bytes / (1024.0 * 1024.0)


def main() -> int:
    OUTPUT_DIR.mkdir(parents=True, exist_ok=True)
    started = time.perf_counter()
    rows: list[dict] = []

    print(f"Rendering {len(TRACKS)} ambient previews to {OUTPUT_DIR}")
    for spec in TRACKS:
        track_started = time.perf_counter()
        mp3_path = OUTPUT_DIR / f"preview-{spec.number}.mp3"
        audio, stats = render_track(spec)

        with tempfile.TemporaryDirectory(prefix="musicplatform-audio-") as tmp:
            wav_path = Path(tmp) / f"preview-{spec.number}.wav"
            write_wav(wav_path, audio)
            encode_mp3(wav_path, mp3_path)

        probe = probe_mp3(mp3_path)
        stream = probe["streams"][0]
        duration = float(probe["format"]["duration"])
        size_bytes = mp3_path.stat().st_size
        codec = stream.get("codec_name", "?")
        sample_rate = int(stream.get("sample_rate", 0))
        channels = int(stream.get("channels", 0))
        bit_rate = int(stream.get("bit_rate", 0))

        if abs(duration - DURATION) > 0.15:
            raise RuntimeError(
                f"{mp3_path.name}: duration {duration:.6f}s outside 100.0 +/- 0.15s"
            )
        if codec != "mp3" or sample_rate != SR or channels != 1:
            raise RuntimeError(
                f"{mp3_path.name}: unexpected format "
                f"{codec}/{sample_rate}Hz/{channels}ch"
            )

        elapsed = time.perf_counter() - track_started
        row = {
            "name": mp3_path.name,
            "duration": duration,
            "size": size_bytes,
            "codec": codec,
            "rate": sample_rate,
            "channels": channels,
            "bitrate": bit_rate,
            "rms": stats["rms"],
            "peak": stats["final_peak"],
            "seconds": elapsed,
        }
        rows.append(row)
        print(
            f"  {row['name']}  {duration:.3f}s  {format_mb(size_bytes):.2f} MB  "
            f"{codec} {sample_rate} Hz {channels}ch {bit_rate // 1000} kbps  "
            f"[{elapsed:.1f}s synth+encode]"
        )

    total_bytes = sum(row["size"] for row in rows)
    print("\nVerification summary")
    print("--------------------")
    for row in rows:
        print(
            f"{row['name']}: {row['duration']:.3f} s, "
            f"{format_mb(row['size']):.2f} MB, "
            f"{row['codec']} {row['rate']} Hz mono, "
            f"{row['bitrate'] // 1000} kbps"
        )
    print(f"Total: {format_mb(total_bytes):.2f} MB ({total_bytes:,} bytes)")
    print(f"Elapsed: {time.perf_counter() - started:.1f}s")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
