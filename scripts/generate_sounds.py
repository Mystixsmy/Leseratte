#!/usr/bin/env python3
"""Procedural warm wooden & cozy library sound generator for Leseratte.

Pure Python standard library only (`wave`, `math`, `struct`, `random`, `pathlib`).
Generates 8 multi-layered 44.1 kHz, 16-bit PCM mono WAV files into:
  app/src/main/res/raw/

Sounds generated:
  1. sfx_tile_select.wav    (~70 ms)   Warm wooden tile click
  2. sfx_tile_deselect.wav  (~65 ms)   Softer, deeper wooden undo/trim tap
  3. sfx_word_valid.wav     (~420 ms)  Warm marimba/harp ascending major triad
  4. sfx_word_bonus.wav     (~620 ms)  Festive sparkling chord for 5+ / bonus words
  5. sfx_word_invalid.wav   (~220 ms)  Gentle muted descending wooden double-knock
  6. sfx_level_up.wav       (~1020 ms) Cozy multi-voice library fanfare
  7. sfx_game_over.wav      (~1750 ms) Descending minor chord + mold rumble/bubbles
  8. sfx_board_refresh.wav  (~360 ms)  Wooden tile shuffle clatter/rustle

Tuning tip:
  Adjust `SOUND_GAINS` below to change relative loudness per cue, then re-run:
    py scripts/generate_sounds.py
"""

from __future__ import annotations

import math
import pathlib
import random
import struct
import wave

SAMPLE_RATE = 44_100
OUTPUT_DIR = pathlib.Path("app/src/main/res/raw")

# Central per-sound output gain (0.0 .. 0.95) for easy later tuning
SOUND_GAINS: dict[str, float] = {
    "sfx_tile_select.wav": 0.78,
    "sfx_tile_deselect.wav": 0.70,
    "sfx_word_valid.wav": 0.82,
    "sfx_word_bonus.wav": 0.86,
    "sfx_word_invalid.wav": 0.74,
    "sfx_level_up.wav": 0.88,
    "sfx_game_over.wav": 0.85,
    "sfx_board_refresh.wav": 0.78,
}


# ==============================================================================
# DSP & Acoustic Synthesis Helpers
# ==============================================================================


def make_buffer(duration_sec: float) -> list[float]:
    return [0.0] * int(SAMPLE_RATE * duration_sec)


def lowpass_filter(samples: list[float], cutoff_hz: float) -> list[float]:
    """Simple warm 1-pole IIR low-pass filter."""
    if not samples:
        return samples
    rc = 1.0 / (2.0 * math.pi * cutoff_hz)
    dt = 1.0 / SAMPLE_RATE
    alpha = dt / (rc + dt)
    out = [0.0] * len(samples)
    y = 0.0
    for i, x in enumerate(samples):
        y += alpha * (x - y)
        out[i] = y
    return out


def mix_into(dest: list[float], src: list[float], start_sec: float, gain: float = 1.0) -> None:
    offset = int(start_sec * SAMPLE_RATE)
    limit = min(len(dest) - offset, len(src))
    for i in range(max(0, limit)):
        dest[offset + i] += src[i] * gain


def soft_limit_and_normalize(samples: list[float], target_peak: float) -> list[float]:
    """Applies gentle analog-like soft saturation and scales peak to `target_peak`."""
    if not samples:
        return samples
    peak = max(abs(s) for s in samples)
    if peak <= 1e-9:
        return samples
    scale = target_peak / peak
    out = [0.0] * len(samples)
    for i, s in enumerate(samples):
        v = s * scale
        # Gentle tanh curve prevents harsh digital clipping on dense chords
        out[i] = math.tanh(v * 1.12) / math.tanh(1.12)
    return out


def fade_edges(samples: list[float], attack_ms: float = 2.0, release_ms: float = 12.0) -> list[float]:
    n = len(samples)
    a_len = min(n, int(SAMPLE_RATE * attack_ms / 1000.0))
    r_len = min(n, int(SAMPLE_RATE * release_ms / 1000.0))
    for i in range(a_len):
        samples[i] *= 0.5 * (1.0 - math.cos(math.pi * i / max(1, a_len)))
    for i in range(r_len):
        idx = n - 1 - i
        samples[idx] *= 0.5 * (1.0 - math.cos(math.pi * i / max(1, r_len)))
    return samples


def synth_wood_knock(
    body_freq: float,
    end_freq: float,
    duration_sec: float,
    noise_amp: float,
    rng: random.Random,
    body_decay: float = 48.0,
) -> list[float]:
    """Synthesizes a warm carved-wood tile click/knock with pitch settle and soft transient."""
    n = int(SAMPLE_RATE * duration_sec)
    buf = [0.0] * n
    noise = [0.0] * n
    phase1 = 0.0
    phase2 = 0.0

    for i in range(n):
        t = i / SAMPLE_RATE
        # Smooth downward woody resonance pitch settle
        f = end_freq + (body_freq - end_freq) * math.exp(-t * 95.0)
        phase1 += 2.0 * math.pi * f / SAMPLE_RATE
        phase2 += 2.0 * math.pi * (f * 2.04) / SAMPLE_RATE

        attack = min(1.0, t / 0.0022)
        env1 = attack * math.exp(-t * body_decay)
        env2 = attack * math.exp(-t * (body_decay * 2.3))

        # Subtle mallet/wood surface tap transient (< 8 ms)
        noise_env = math.exp(-t * 320.0)
        noise[i] = rng.uniform(-1.0, 1.0) * noise_env * noise_amp

        buf[i] = math.sin(phase1) * env1 * 0.80 + math.sin(phase2) * env2 * 0.28

    filtered_noise = lowpass_filter(noise, cutoff_hz=1850.0)
    for i in range(n):
        buf[i] += filtered_noise[i]
    return fade_edges(buf, attack_ms=1.5, release_ms=8.0)


def synth_marimba_harp_note(
    freq: float,
    duration_sec: float,
    decay_rate: float = 7.5,
    sparkle: float = 0.0,
) -> list[float]:
    """Warm wooden marimba / nylon harp voice with optional gentle bell sparkle overtones."""
    n = int(SAMPLE_RATE * duration_sec)
    buf = [0.0] * n
    two_pi = 2.0 * math.pi

    for i in range(n):
        t = i / SAMPLE_RATE
        attack = 1.0 - math.exp(-t / 0.0045)
        env_fund = attack * math.exp(-t * decay_rate)
        env_2 = attack * math.exp(-t * (decay_rate * 1.85))
        env_3 = attack * math.exp(-t * (decay_rate * 3.0))
        env_4 = attack * math.exp(-t * (decay_rate * 4.2))

        val = (
            math.sin(two_pi * freq * t) * env_fund * 0.72
            + math.sin(two_pi * (freq * 2.0) * t) * env_2 * 0.24
            + math.sin(two_pi * (freq * 3.0) * t) * env_3 * 0.09
            + math.sin(two_pi * (freq * 3.98) * t) * env_4 * 0.07
        )
        if sparkle > 0.0:
            env_shimmer = attack * math.exp(-t * (decay_rate * 1.4))
            val += (
                math.sin(two_pi * (freq * 4.0) * t) * env_shimmer * 0.14 * sparkle
                + math.sin(two_pi * (freq * 5.01) * t) * env_shimmer * 0.07 * sparkle
            )
        buf[i] = val

    return fade_edges(lowpass_filter(buf, cutoff_hz=6800.0 if sparkle > 0 else 4200.0), attack_ms=2.0, release_ms=25.0)


def synth_warm_pad_voice(freq: float, duration_sec: float, attack_sec: float = 0.06) -> list[float]:
    """Soft, cozy organ/woodwind-like harmonic pad for fanfare and minor chords."""
    n = int(SAMPLE_RATE * duration_sec)
    buf = [0.0] * n
    two_pi = 2.0 * math.pi

    for i in range(n):
        t = i / SAMPLE_RATE
        attack = min(1.0, t / attack_sec)
        # Gentle slow vibrato
        vib = 1.0 + 0.0022 * math.sin(two_pi * 4.8 * t)
        env = attack * math.exp(-t * 2.1)
        f = freq * vib
        buf[i] = (
            math.sin(two_pi * f * t) * 0.65
            + math.sin(two_pi * (f * 2.0) * t) * 0.22
            + math.sin(two_pi * (f * 3.0) * t) * 0.08
        ) * env

    return fade_edges(lowpass_filter(buf, cutoff_hz=2400.0), attack_ms=8.0, release_ms=60.0)


# ==============================================================================
# Individual Leseratte Sound Designers
# ==============================================================================


def build_tile_select(rng: random.Random) -> list[float]:
    """1. Warm wooden tile click (~72 ms)."""
    buf = synth_wood_knock(
        body_freq=590.0,
        end_freq=470.0,
        duration_sec=0.072,
        noise_amp=0.30,
        rng=rng,
        body_decay=54.0,
    )
    return buf


def build_tile_deselect(rng: random.Random) -> list[float]:
    """2. Softer, deeper wooden undo/trim tap (~64 ms)."""
    buf = synth_wood_knock(
        body_freq=365.0,
        end_freq=275.0,
        duration_sec=0.064,
        noise_amp=0.20,
        rng=rng,
        body_decay=58.0,
    )
    return buf


def build_word_valid() -> list[float]:
    """3. Warm ascending C-major marimba/harp arpeggio (~430 ms)."""
    buf = make_buffer(0.43)
    # C5, E5, G5
    notes = [(523.25, 0.00, 0.36, 0.78), (659.25, 0.062, 0.34, 0.85), (783.99, 0.125, 0.30, 0.95)]
    for freq, start, dur, gain in notes:
        mix_into(buf, synth_marimba_harp_note(freq, dur, decay_rate=8.5, sparkle=0.15), start, gain)
    return fade_edges(buf, attack_ms=2.0, release_ms=30.0)


def build_word_bonus() -> list[float]:
    """4. Festive sparkling chord for 5+ letter words and Cheese/Berry/Crystal bonus tiles (~620 ms)."""
    buf = make_buffer(0.62)
    # Warm sparkling Cmaj9 arpeggio: C5 -> E5 -> G5 -> B5 -> C6 + gentle D6 shimmer
    notes = [
        (523.25, 0.000, 0.56, 0.72, 0.45),
        (659.25, 0.052, 0.52, 0.78, 0.55),
        (783.99, 0.104, 0.48, 0.84, 0.70),
        (987.77, 0.156, 0.44, 0.76, 0.85),
        (1046.50, 0.208, 0.40, 0.92, 1.00),
        (1567.98, 0.255, 0.34, 0.40, 1.00),
    ]
    for freq, start, dur, gain, sparkle in notes:
        mix_into(buf, synth_marimba_harp_note(freq, dur, decay_rate=5.8, sparkle=sparkle), start, gain)
    # Warm foundation octave below
    mix_into(buf, synth_warm_pad_voice(261.63, 0.52, attack_sec=0.04), 0.02, 0.28)
    return fade_edges(buf, attack_ms=3.0, release_ms=45.0)


def build_word_invalid(rng: random.Random) -> list[float]:
    """5. Short, gentle muted descending double-knock (~220 ms)."""
    buf = make_buffer(0.22)
    knock1 = synth_wood_knock(body_freq=275.0, end_freq=235.0, duration_sec=0.095, noise_amp=0.16, rng=rng, body_decay=42.0)
    knock2 = synth_wood_knock(body_freq=215.0, end_freq=178.0, duration_sec=0.110, noise_amp=0.14, rng=rng, body_decay=38.0)
    mix_into(buf, knock1, 0.000, 0.90)
    mix_into(buf, knock2, 0.088, 0.85)
    return fade_edges(lowpass_filter(buf, cutoff_hz=1500.0), attack_ms=2.0, release_ms=15.0)


def build_level_up() -> list[float]:
    """6. Warm joyful library fanfare (~1040 ms, multi-voice ascending melody + bell overtones)."""
    buf = make_buffer(1.04)
    # Melody: C5 -> E5 -> G5 -> A5 -> C6
    melody = [
        (523.25, 0.00, 0.28, 0.76, 0.30),
        (659.25, 0.12, 0.28, 0.80, 0.40),
        (783.99, 0.24, 0.30, 0.86, 0.55),
        (880.00, 0.36, 0.32, 0.84, 0.65),
        (1046.50, 0.48, 0.55, 1.00, 0.95),
    ]
    for freq, start, dur, gain, sparkle in melody:
        mix_into(buf, synth_marimba_harp_note(freq, dur, decay_rate=4.6, sparkle=sparkle), start, gain)

    # Warm lower harmony voices (triad support)
    harmony = [
        (261.63, 0.00, 0.45, 0.35),  # C4
        (329.63, 0.12, 0.45, 0.32),  # E4
        (392.00, 0.24, 0.45, 0.34),  # G4
        (523.25, 0.48, 0.55, 0.42),  # C5 warm pad
        (659.25, 0.48, 0.55, 0.34),  # E5 warm pad
        (783.99, 0.48, 0.55, 0.30),  # G5 warm pad
    ]
    for freq, start, dur, gain in harmony:
        mix_into(buf, synth_warm_pad_voice(freq, dur, attack_sec=0.045), start, gain)

    # Final gentle bell sparkle octave
    mix_into(buf, synth_marimba_harp_note(1567.98, 0.46, decay_rate=5.0, sparkle=1.0), 0.54, 0.32)
    return fade_edges(buf, attack_ms=4.0, release_ms=70.0)


def build_game_over(rng: random.Random) -> list[float]:
    """7. Cozy-dramatic descending D-minor progression + mold rumble/bubbling (~1750 ms)."""
    dur = 1.75
    n = int(SAMPLE_RATE * dur)
    buf = [0.0] * n
    two_pi = 2.0 * math.pi

    # Slow descending minor motif: D4 -> C4 -> Bb3 -> A3 -> F3/D3
    notes = [
        (293.66, 0.00, 0.62, 0.72),  # D4
        (261.63, 0.28, 0.62, 0.68),  # C4
        (233.08, 0.58, 0.70, 0.70),  # Bb3
        (220.00, 0.90, 0.84, 0.76),  # A3
        (174.61, 0.90, 0.84, 0.52),  # F3 (warm minor third)
        (146.83, 0.90, 0.84, 0.62),  # D3 (deep root)
    ]
    for freq, start, note_dur, gain in notes:
        mix_into(buf, synth_warm_pad_voice(freq, note_dur, attack_sec=0.05), start, gain)
        mix_into(buf, synth_marimba_harp_note(freq, note_dur * 0.85, decay_rate=3.8, sparkle=0.0), start, gain * 0.35)

    # Low muted rumbling floor underneath the rot wave
    rumble = [0.0] * n
    for i in range(n):
        t = i / SAMPLE_RATE
        env = math.sin(math.pi * min(1.0, t / dur)) ** 0.8
        rumble[i] = (
            math.sin(two_pi * 62.0 * t) * 0.35
            + math.sin(two_pi * 73.42 * t) * 0.25
            + rng.uniform(-1.0, 1.0) * 0.30
        ) * env
    rumble_lp = lowpass_filter(rumble, cutoff_hz=175.0)
    for i in range(n):
        buf[i] += rumble_lp[i] * 0.42

    # Subtle organic mold bubbling pops across the 1.6s wave
    bubble_times = [0.14, 0.36, 0.55, 0.78, 1.02, 1.24, 1.46]
    for idx, bt in enumerate(bubble_times):
        b_dur = 0.075
        bn = int(SAMPLE_RATE * b_dur)
        b_buf = [0.0] * bn
        f_start = 155.0 + (idx % 3) * 32.0
        f_end = f_start * 1.85
        phase = 0.0
        for i in range(bn):
            t = i / SAMPLE_RATE
            frac = t / b_dur
            f = f_start + (f_end - f_start) * (frac * frac)
            phase += two_pi * f / SAMPLE_RATE
            b_env = math.sin(math.pi * frac) * math.exp(-t * 14.0)
            b_buf[i] = math.sin(phase) * b_env
        mix_into(buf, lowpass_filter(b_buf, cutoff_hz=680.0), bt, 0.24)

    return fade_edges(buf, attack_ms=10.0, release_ms=120.0)


def build_board_refresh(rng: random.Random) -> list[float]:
    """8. Wooden tiles clattering & rustling during board shuffle (~360 ms)."""
    dur = 0.36
    buf = make_buffer(dur)

    # Staggered cluster of 9 soft wooden knocks mimicking tiles tumbling & settling
    clatter_events = [
        (0.000, 420.0, 0.58),
        (0.036, 540.0, 0.65),
        (0.074, 370.0, 0.72),
        (0.110, 610.0, 0.62),
        (0.148, 480.0, 0.78),
        (0.184, 340.0, 0.70),
        (0.220, 560.0, 0.68),
        (0.256, 445.0, 0.62),
        (0.292, 510.0, 0.52),
    ]
    for start, freq, gain in clatter_events:
        knock = synth_wood_knock(
            body_freq=freq * 1.12,
            end_freq=freq * 0.88,
            duration_sec=0.055,
            noise_amp=0.35,
            rng=rng,
            body_decay=65.0,
        )
        mix_into(buf, knock, start, gain)

    # Gentle parchment/wood rustle underneath
    n = len(buf)
    rustle = [0.0] * n
    for i in range(n):
        t = i / SAMPLE_RATE
        env = math.sin(math.pi * (t / dur))
        rustle[i] = rng.uniform(-1.0, 1.0) * env * 0.14
    rustle_lp = lowpass_filter(rustle, cutoff_hz=1200.0)
    for i in range(n):
        buf[i] += rustle_lp[i]

    return fade_edges(buf, attack_ms=4.0, release_ms=25.0)


def write_wav_pcm16(path: pathlib.Path, samples: list[float], target_peak: float) -> int:
    normalized = soft_limit_and_normalize(samples, target_peak=target_peak)
    pcm = bytearray(len(normalized) * 2)
    idx = 0
    for s in normalized:
        clamped = max(-1.0, min(1.0, s))
        val = int(round(clamped * 32767.0))
        struct.pack_into("<h", pcm, idx, val)
        idx += 2

    path.parent.mkdir(parents=True, exist_ok=True)
    with wave.open(str(path), "wb") as wf:
        wf.setnchannels(1)
        wf.setsampwidth(2)
        wf.setframerate(SAMPLE_RATE)
        wf.writeframes(pcm)
    return path.stat().st_size


def main() -> int:
    # Fixed seed ensures deterministic, reproducible sound assets across runs.
    rng = random.Random(20261129)

    generators = [
        ("sfx_tile_select.wav", lambda: build_tile_select(rng)),
        ("sfx_tile_deselect.wav", lambda: build_tile_deselect(rng)),
        ("sfx_word_valid.wav", build_word_valid),
        ("sfx_word_bonus.wav", build_word_bonus),
        ("sfx_word_invalid.wav", lambda: build_word_invalid(rng)),
        ("sfx_level_up.wav", build_level_up),
        ("sfx_game_over.wav", lambda: build_game_over(rng)),
        ("sfx_board_refresh.wav", lambda: build_board_refresh(rng)),
    ]

    OUTPUT_DIR.mkdir(parents=True, exist_ok=True)
    total_bytes = 0
    for filename, fn in generators:
        samples = fn()
        out_path = OUTPUT_DIR / filename
        gain = SOUND_GAINS[filename]
        size = write_wav_pcm16(out_path, samples, target_peak=gain)
        total_bytes += size
        duration_ms = int(round(len(samples) * 1000.0 / SAMPLE_RATE))
        print(f"Generated {out_path} ({duration_ms:4d} ms, {size:7,d} bytes, gain={gain:.2f})")

    print(f"\nAll {len(generators)} WAV assets generated ({total_bytes / 1024:.1f} KB total).")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
