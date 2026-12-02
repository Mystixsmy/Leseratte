#!/usr/bin/env python3
"""Compiles German word sources (Hunspell .dic/.aff + plain .txt lists) into the
compact binary DAWG format (`dictionary_de.bin`) used by the Leseratte Android app.

Features:
- Automatically merges Hunspell `.dic`/`.aff` pairs (e.g. `de_DE_frami`) and any
  additional `.txt` wordlists (e.g. Wiktionary / GitHub lists).
- Built-in fast Hunspell affix expander (zero external dependencies required!) with
  optional `spylls` support (`--engine spylls`), supporting `SET` encodings
  (ISO8859-1, UTF-8, ...), `PFX`/`SFX` rules, cross-product combinations, and
  `FORBIDDENWORD` / `ONLYINCOMPOUND` / `NEEDAFFIX` / `CIRCUMFIX` flags.
- Unified German normalization matching `DictionaryNormalizer.kt`:
  - `ß` / `ẞ` -> `SS`
  - Uppercase (`A-Z`, `Ä`, `Ö`, `Ü`)
  - Rejects hyphens, digits, spaces, punctuation, and non-German diacritics
  - Filters strictly to word length 3..16 characters and deduplicates
- Compiles into the minimal binary DAWG (`LRDW` v1, 32-bit packed edges) under
  `app/src/main/assets/dictionary_de.bin`.

Usage (Windows):
  py scripts/build_dictionary.py
  py scripts/build_dictionary.py scripts/raw_dicts -o app/src/main/assets/dictionary_de.bin
"""

from __future__ import annotations

import argparse
import pathlib
import re
import struct
import sys
import time
from collections import deque
from dataclasses import dataclass

MAGIC = b"LRDW"
VERSION = 1
ALPHABET = "ABCDEFGHIJKLMNOPQRSTUVWXYZÄÖÜ"
CHAR_TO_INDEX = {ch: idx for idx, ch in enumerate(ALPHABET)}
ALLOWED_CHARS = frozenset(ALPHABET)
MISSION_VOWELS = frozenset("AEIOUÄÖÜ")
DEFAULT_MIN_LENGTH = 3
DEFAULT_MAX_LENGTH = 16
MAX_EDGE_COUNT = (1 << 25) - 1


def is_fair_mission_word(word: str) -> bool:
    """Quality filter matching DictionaryNormalizer.isFairMissionWord in Kotlin."""
    length = len(word)
    if length < 3 or length > 5:
        return False
    has_vowel = False
    has_consonant = False
    for i, ch in enumerate(word):
        if ch in ("X", "Y"):
            return False
        if ch == "Q":
            if length < 5 or i + 1 >= length or word[i + 1] != "U":
                return False
        if ch in MISSION_VOWELS:
            has_vowel = True
        else:
            has_consonant = True
    return has_vowel and has_consonant

ENCODING_MAP = {
    "ISO8859-1": "iso-8859-1",
    "ISO-8859-1": "iso-8859-1",
    "ISO8859-15": "iso-8859-15",
    "ISO-8859-15": "iso-8859-15",
    "LATIN1": "iso-8859-1",
    "UTF-8": "utf-8",
    "UTF8": "utf-8",
}


def normalize_word(
    raw: str,
    min_length: int = DEFAULT_MIN_LENGTH,
    max_length: int = DEFAULT_MAX_LENGTH,
) -> str | None:
    """Applies exact Leseratte German normalization and validation."""
    word = raw.strip()
    if not word:
        return None
    # Replace Eszett before uppercasing so ß and ẞ always become SS.
    if "ß" in word or "ẞ" in word:
        word = word.replace("ß", "SS").replace("ẞ", "SS")
    word = word.upper()
    length = len(word)
    if length < min_length or length > max_length:
        return None
    for ch in word:
        if ch not in ALLOWED_CHARS:
            return None
    return word


# ==============================================================================
# Hunspell .aff / .dic Expansion (Zero-Dependency Native Engine + Optional spylls)
# ==============================================================================


@dataclass(slots=True)
class AffixRule:
    strip: str
    add: str
    cont_flags: str
    cond_regex: re.Pattern[str] | None


@dataclass(slots=True)
class AffixGroup:
    kind: str  # "PFX" or "SFX"
    flag: str
    cross_product: bool
    rules: list[AffixRule]


@dataclass
class HunspellConfig:
    encoding: str = "utf-8"
    forbidden_flag: str | None = None
    only_in_compound_flag: str | None = None
    need_affix_flag: str | None = None
    circumfix_flag: str | None = None
    prefixes: dict[str, AffixGroup] = None  # type: ignore[assignment]
    suffixes: dict[str, AffixGroup] = None  # type: ignore[assignment]

    def __post_init__(self) -> None:
        if self.prefixes is None:
            self.prefixes = {}
        if self.suffixes is None:
            self.suffixes = {}


def detect_aff_encoding(aff_path: pathlib.Path) -> str:
    raw = aff_path.read_bytes()
    for line in raw.splitlines()[:60]:
        text = line.decode("ascii", errors="ignore").strip()
        if text.startswith("SET "):
            declared = text.split(None, 1)[1].strip().upper()
            return ENCODING_MAP.get(declared, declared.lower())
    return "utf-8"


def parse_aff_file(aff_path: pathlib.Path) -> HunspellConfig:
    encoding = detect_aff_encoding(aff_path)
    config = HunspellConfig(encoding=encoding)
    regex_cache: dict[tuple[str, str], re.Pattern[str]] = {}

    def compile_cond(kind: str, cond: str) -> re.Pattern[str] | None:
        if cond == "." or not cond:
            return None
        key = (kind, cond)
        cached = regex_cache.get(key)
        if cached is not None:
            return cached
        pattern_str = f"^{cond}" if kind == "PFX" else f"{cond}$"
        compiled = re.compile(pattern_str)
        regex_cache[key] = compiled
        return compiled

    with aff_path.open("r", encoding=encoding, errors="replace") as fh:
        for raw_line in fh:
            line = raw_line.strip()
            if not line or line.startswith("#"):
                continue
            parts = line.split()
            directive = parts[0]

            if directive == "FORBIDDENWORD" and len(parts) >= 2:
                config.forbidden_flag = parts[1]
            elif directive == "ONLYINCOMPOUND" and len(parts) >= 2:
                config.only_in_compound_flag = parts[1]
            elif directive == "NEEDAFFIX" and len(parts) >= 2:
                config.need_affix_flag = parts[1]
            elif directive == "CIRCUMFIX" and len(parts) >= 2:
                config.circumfix_flag = parts[1]
            elif directive in ("PFX", "SFX") and len(parts) >= 4:
                flag = parts[1]
                target_map = config.prefixes if directive == "PFX" else config.suffixes
                if len(parts) == 4 and parts[2] in ("Y", "N") and parts[3].isdigit():
                    target_map[flag] = AffixGroup(
                        kind=directive,
                        flag=flag,
                        cross_product=(parts[2] == "Y"),
                        rules=[],
                    )
                elif len(parts) >= 5 and flag in target_map:
                    strip_str = "" if parts[2] == "0" else parts[2]
                    add_raw = parts[3]
                    if "/" in add_raw:
                        add_part, cont_flags = add_raw.split("/", 1)
                    else:
                        add_part, cont_flags = add_raw, ""
                    add_str = "" if add_part == "0" else add_part
                    cond = parts[4]
                    target_map[flag].rules.append(
                        AffixRule(
                            strip=strip_str,
                            add=add_str,
                            cont_flags=cont_flags,
                            cond_regex=compile_cond(directive, cond),
                        )
                    )

    return config


def _is_disallowed_flags(flags: str, cfg: HunspellConfig) -> bool:
    if not flags:
        return False
    if cfg.forbidden_flag and cfg.forbidden_flag in flags:
        return True
    if cfg.only_in_compound_flag and cfg.only_in_compound_flag in flags:
        return True
    if cfg.circumfix_flag and cfg.circumfix_flag in flags:
        return True
    return False


def expand_hunspell_native(
    dic_path: pathlib.Path,
    aff_path: pathlib.Path,
    min_length: int,
    max_length: int,
    out_words: set[str],
) -> tuple[int, int]:
    """Expands a Hunspell .dic/.aff pair into normalized German word forms."""
    cfg = parse_aff_file(aff_path)
    stems_read = 0
    raw_forms = 0

    def try_add(candidate: str) -> None:
        nonlocal raw_forms
        raw_forms += 1
        norm = normalize_word(candidate, min_length, max_length)
        if norm is not None:
            out_words.add(norm)

    with dic_path.open("r", encoding=cfg.encoding, errors="replace") as fh:
        first_line = True
        for raw_line in fh:
            line = raw_line.strip()
            if not line or line.startswith("#") or line.startswith("\t"):
                continue
            if first_line and line.isdigit():
                first_line = False
                continue
            first_line = False

            # Strip morphological fields separated by tab/space after the word/flags token.
            token = line.split()[0]
            if "/" in token:
                stem, flags = token.split("/", 1)
            else:
                stem, flags = token, ""

            if not stem:
                continue

            # Skip forbidden or compound-only stems completely.
            if cfg.forbidden_flag and cfg.forbidden_flag in flags:
                continue
            if cfg.only_in_compound_flag and cfg.only_in_compound_flag in flags:
                continue

            stems_read += 1

            # Emit bare stem unless NEEDAFFIX requires an affix.
            if not (cfg.need_affix_flag and cfg.need_affix_flag in flags):
                try_add(stem)

            if not flags:
                continue

            # Apply prefix rules and collect cross-product prefixes.
            cross_prefixed: list[str] = []
            for flag in flags:
                pfx_group = cfg.prefixes.get(flag)
                if pfx_group is None:
                    continue
                for rule in pfx_group.rules:
                    if _is_disallowed_flags(rule.cont_flags, cfg):
                        continue
                    if rule.strip and not stem.startswith(rule.strip):
                        continue
                    if rule.cond_regex is not None and not rule.cond_regex.search(stem):
                        continue
                    prefixed = rule.add + stem[len(rule.strip):]
                    # Skip hyphenated prefix rules (e.g. PFX m in de_DE_frami) early.
                    if "-" in prefixed:
                        continue
                    if not (cfg.need_affix_flag and cfg.need_affix_flag in rule.cont_flags):
                        try_add(prefixed)
                    if pfx_group.cross_product:
                        cross_prefixed.append(prefixed)

            # Apply suffix rules (both to bare stem and to cross-product prefixed forms).
            for flag in flags:
                sfx_group = cfg.suffixes.get(flag)
                if sfx_group is None:
                    continue
                for rule in sfx_group.rules:
                    if _is_disallowed_flags(rule.cont_flags, cfg):
                        continue
                    if rule.strip and not stem.endswith(rule.strip):
                        continue
                    if rule.cond_regex is not None and not rule.cond_regex.search(stem):
                        continue
                    strip_len = len(rule.strip)
                    base = stem[:-strip_len] if strip_len else stem
                    suffixed = base + rule.add
                    if "-" in suffixed:
                        continue
                    try_add(suffixed)

                    # Cross-product: combine prefix (Y) + suffix (Y)
                    if sfx_group.cross_product and cross_prefixed:
                        for p_word in cross_prefixed:
                            p_base = p_word[:-strip_len] if strip_len else p_word
                            try_add(p_base + rule.add)

    return stems_read, raw_forms


def expand_hunspell_spylls(
    dic_path: pathlib.Path,
    min_length: int,
    max_length: int,
    out_words: set[str],
) -> tuple[int, int]:
    """Optional expander using the `spylls` Python library if installed."""
    from spylls.hunspell import Dictionary  # type: ignore[import-not-found]

    dict_stem = str(dic_path.with_suffix(""))
    dictionary = Dictionary.from_files(dict_stem)
    stems_read = 0
    raw_forms = 0

    for word_entry in dictionary.dic.words:
        stems_read += 1
        stem = word_entry.stem
        flags = set(word_entry.flags)
        if dictionary.aff.FORBIDDENWORD and dictionary.aff.FORBIDDENWORD in flags:
            continue
        if dictionary.aff.ONLYINCOMPOUND and dictionary.aff.ONLYINCOMPOUND in flags:
            continue
        if not (dictionary.aff.NEEDAFFIX and dictionary.aff.NEEDAFFIX in flags):
            raw_forms += 1
            norm = normalize_word(stem, min_length, max_length)
            if norm is not None:
                out_words.add(norm)
        for form in dictionary.aff.expand_word(stem, flags):
            raw_forms += 1
            norm = normalize_word(form, min_length, max_length)
            if norm is not None:
                out_words.add(norm)

    return stems_read, raw_forms


def load_text_wordlist(
    txt_path: pathlib.Path,
    min_length: int,
    max_length: int,
    out_words: set[str],
) -> int:
    """Loads a plain `.txt` wordlist (UTF-8 with ISO-8859-1 fallback), one word per line."""
    raw_bytes = txt_path.read_bytes()
    try:
        content = raw_bytes.decode("utf-8-sig")
    except UnicodeDecodeError:
        content = raw_bytes.decode("iso-8859-1")

    lines_read = 0
    for line in content.splitlines():
        stripped = line.strip()
        if not stripped or stripped.startswith("#"):
            continue
        lines_read += 1
        # Support optional whitespace/tab-separated metadata columns by taking first token.
        token = stripped.split()[0]
        norm = normalize_word(token, min_length, max_length)
        if norm is not None:
            out_words.add(norm)
    return lines_read


# ==============================================================================
# Minimal Binary DAWG Construction & Serialization (LRDW v1)
# ==============================================================================


class _DawgNode:
    __slots__ = ("is_word_end", "edges")

    def __init__(self) -> None:
        self.is_word_end: bool = False
        self.edges: dict[int, _DawgNode] = {}


def build_dawg(sorted_words: list[str]) -> tuple[_DawgNode, int]:
    """Builds a minimal DAWG using Daciuk's incremental minimization algorithm."""
    root = _DawgNode()
    unchecked: list[tuple[_DawgNode, int, _DawgNode]] = []
    minimized: dict[tuple[bool, tuple[tuple[int, int], ...]], _DawgNode] = {}

    def minimize(down_to: int) -> None:
        while len(unchecked) > down_to:
            parent, ch_idx, child = unchecked.pop()
            sig = (
                child.is_word_end,
                tuple((c, id(target)) for c, target in sorted(child.edges.items())),
            )
            existing = minimized.get(sig)
            if existing is not None:
                parent.edges[ch_idx] = existing
            else:
                minimized[sig] = child

    prev_word = ""
    char_map = CHAR_TO_INDEX
    for word in sorted_words:
        common = 0
        limit = min(len(prev_word), len(word))
        while common < limit and prev_word[common] == word[common]:
            common += 1

        minimize(common)

        node = root if common == 0 else unchecked[-1][2]
        for ch in word[common:]:
            ch_idx = char_map[ch]
            nxt = _DawgNode()
            node.edges[ch_idx] = nxt
            unchecked.append((node, ch_idx, nxt))
            node = nxt
        node.is_word_end = True
        prev_word = word

    minimize(0)
    return root, len(minimized) + 1


def serialize_dawg(root: _DawgNode, word_count: int) -> bytes:
    """Serializes the minimized DAWG into the LRDW v1 big-endian binary format."""
    ordered_internal: list[_DawgNode] = []
    visited: set[int] = set()

    if root.edges:
        queue: deque[_DawgNode] = deque([root])
        visited.add(id(root))
        while queue:
            current = queue.popleft()
            ordered_internal.append(current)
            for _, child in sorted(current.edges.items()):
                if child.edges and id(child) not in visited:
                    visited.add(id(child))
                    queue.append(child)

    offsets: dict[int, int] = {}
    next_offset = 1  # Index 0 is sentinel NO_CHILDREN
    for node in ordered_internal:
        offsets[id(node)] = next_offset
        next_offset += len(node.edges)

    if next_offset > MAX_EDGE_COUNT:
        raise ValueError(
            f"DAWG exceeds 25-bit offset capacity ({next_offset:,} > {MAX_EDGE_COUNT:,})"
        )

    edges: list[int] = [0]
    for node in ordered_internal:
        items = sorted(node.edges.items())
        last_idx = len(items) - 1
        for i, (ch_idx, child) in enumerate(items):
            is_word_end = 1 if child.is_word_end else 0
            is_last = 1 if i == last_idx else 0
            child_offset = offsets.get(id(child), 0)
            packed = (
                (ch_idx << 27)
                | (is_word_end << 26)
                | (is_last << 25)
                | child_offset
            )
            edges.append(packed)

    header = struct.pack(">4sIII", MAGIC, VERSION, word_count, len(edges))
    payload = struct.pack(f">{len(edges)}I", *edges)
    return header + payload


def verify_dawg_binary(data: bytes, sorted_words: list[str], full: bool = False) -> None:
    magic, version, word_count, edge_count = struct.unpack_from(">4sIII", data, 0)
    assert magic == MAGIC, f"Invalid magic: {magic!r}"
    assert version == VERSION, f"Invalid version: {version}"
    assert word_count == len(sorted_words), "Word count mismatch"
    edges = struct.unpack_from(f">{edge_count}I", data, 16)

    def lookup(word: str, prefix_only: bool = False) -> bool:
        if edge_count <= 1 or not word:
            return False
        offset = 1
        last_pos = len(word) - 1
        for i, ch in enumerate(word):
            target = CHAR_TO_INDEX.get(ch)
            if target is None or offset == 0:
                return False
            idx = offset
            matched = False
            while idx < edge_count:
                edge = edges[idx]
                edge_char = (edge >> 27) & 0x1F
                if edge_char == target:
                    if i == last_pos:
                        return True if prefix_only else (((edge >> 26) & 1) == 1)
                    offset = edge & 0x01FFFFFF
                    matched = True
                    break
                if edge_char > target or ((edge >> 25) & 1) == 1:
                    return False
                idx += 1
            if not matched:
                return False
        return False

    sample = sorted_words if full else sorted_words[:: max(1, len(sorted_words) // 5000)]
    for w in sample:
        if not lookup(w, prefix_only=False):
            raise AssertionError(f"Round-trip verification failed for word: {w}")
        if not lookup(w[:2], prefix_only=True):
            raise AssertionError(f"Prefix verification failed for word: {w}")

    for bogus in ("XYZQ", "ÄÄÄÖÖ", "QQQQ", "A", "AB"):
        if lookup(bogus, prefix_only=False):
            raise AssertionError(f"Unexpected false positive in DAWG: {bogus}")


def discover_sources(inputs: list[pathlib.Path]) -> tuple[list[tuple[pathlib.Path, pathlib.Path]], list[pathlib.Path]]:
    """Collects Hunspell (.dic + .aff) pairs and plain .txt wordlists from files/directories."""
    hunspell_pairs: list[tuple[pathlib.Path, pathlib.Path]] = []
    txt_files: list[pathlib.Path] = []
    seen_dics: set[pathlib.Path] = set()
    seen_txts: set[pathlib.Path] = set()

    def handle_file(file_path: pathlib.Path) -> None:
        suffix = file_path.suffix.lower()
        resolved = file_path.resolve()
        if suffix == ".dic":
            if resolved in seen_dics:
                return
            aff_path = file_path.with_suffix(".aff")
            if not aff_path.exists():
                raise FileNotFoundError(
                    f"Missing matching .aff file for {file_path}: expected {aff_path}"
                )
            seen_dics.add(resolved)
            hunspell_pairs.append((file_path, aff_path))
        elif suffix == ".txt":
            if resolved not in seen_txts:
                seen_txts.add(resolved)
                txt_files.append(file_path)

    for item in inputs:
        if not item.exists():
            raise FileNotFoundError(f"Input path does not exist: {item}")
        if item.is_dir():
            for child in sorted(item.iterdir()):
                if child.is_file():
                    handle_file(child)
        else:
            handle_file(item)

    return hunspell_pairs, txt_files


def main() -> int:
    parser = argparse.ArgumentParser(
        description=(
            "Merge & expand German Hunspell (.dic/.aff) and plain (.txt) wordlists "
            "into a compact binary DAWG (dictionary_de.bin) for Leseratte."
        )
    )
    parser.add_argument(
        "inputs",
        nargs="*",
        type=pathlib.Path,
        default=[pathlib.Path("scripts/raw_dicts")],
        help=(
            "Input directory or files (.dic with matching .aff, and/or .txt wordlists). "
            "Defaults to scripts/raw_dicts."
        ),
    )
    parser.add_argument(
        "-o",
        "--output",
        type=pathlib.Path,
        default=pathlib.Path("app/src/main/assets/dictionary_de.bin"),
        help="Output binary DAWG path (default: app/src/main/assets/dictionary_de.bin).",
    )
    parser.add_argument(
        "--mission-output",
        type=pathlib.Path,
        default=pathlib.Path("app/src/main/assets/mission_words.txt"),
        help="Output fair 3..5-letter mission pool path (default: app/src/main/assets/mission_words.txt).",
    )
    parser.add_argument(
        "--min-length",
        type=int,
        default=DEFAULT_MIN_LENGTH,
        help=f"Minimum normalized word length (default: {DEFAULT_MIN_LENGTH}).",
    )
    parser.add_argument(
        "--max-length",
        type=int,
        default=DEFAULT_MAX_LENGTH,
        help=f"Maximum normalized word length (default: {DEFAULT_MAX_LENGTH}).",
    )
    parser.add_argument(
        "--engine",
        choices=("native", "spylls"),
        default="native",
        help="Hunspell expander engine: built-in 'native' (default, zero deps) or 'spylls'.",
    )
    parser.add_argument(
        "--verify-all",
        action="store_true",
        help="Verify every single word in the output DAWG (default verifies 5,000-word sample).",
    )
    args = parser.parse_args()

    t0 = time.perf_counter()
    hunspell_pairs, txt_files = discover_sources(args.inputs)
    if not hunspell_pairs and not txt_files:
        print("No .dic or .txt dictionary sources found.", file=sys.stderr)
        return 1

    unique_words: set[str] = set()

    for dic_path, aff_path in hunspell_pairs:
        t_src = time.perf_counter()
        before = len(unique_words)
        if args.engine == "spylls":
            stems, forms = expand_hunspell_spylls(
                dic_path, args.min_length, args.max_length, unique_words
            )
        else:
            stems, forms = expand_hunspell_native(
                dic_path, aff_path, args.min_length, args.max_length, unique_words
            )
        added = len(unique_words) - before
        print(
            f"[Hunspell:{args.engine}] {dic_path.name}: "
            f"stems={stems:,}, expanded_forms={forms:,}, unique_added={added:,} "
            f"({time.perf_counter() - t_src:.2f}s)"
        )

    for txt_path in txt_files:
        t_src = time.perf_counter()
        before = len(unique_words)
        lines = load_text_wordlist(txt_path, args.min_length, args.max_length, unique_words)
        added = len(unique_words) - before
        print(
            f"[Text] {txt_path.name}: lines={lines:,}, unique_added={added:,} "
            f"({time.perf_counter() - t_src:.2f}s)"
        )

    print(
        f"Sorting {len(unique_words):,} unique normalized words "
        f"(length {args.min_length}..{args.max_length}) ..."
    )
    t_sort = time.perf_counter()
    # Note: 'A'..'Z' (65..90) < 'Ä'(196) < 'Ö'(214) < 'Ü'(220) matches ALPHABET order exactly,
    # so native str sorting is identical to CHAR_TO_INDEX tuple sorting and 10x faster!
    sorted_words = sorted(unique_words)
    del unique_words
    print(f"Sorted in {time.perf_counter() - t_sort:.2f}s. Building minimal DAWG ...")

    t_dawg = time.perf_counter()
    root, node_count = build_dawg(sorted_words)
    binary = serialize_dawg(root, len(sorted_words))
    print(f"DAWG built & serialized in {time.perf_counter() - t_dawg:.2f}s.")

    args.output.parent.mkdir(parents=True, exist_ok=True)
    args.output.write_bytes(binary)

    mission_words = [w for w in sorted_words if is_fair_mission_word(w)]
    args.mission_output.parent.mkdir(parents=True, exist_ok=True)
    args.mission_output.write_text("\n".join(mission_words) + "\n", encoding="utf-8")
    m3 = sum(1 for w in mission_words if len(w) == 3)
    m4 = sum(1 for w in mission_words if len(w) == 4)
    m5 = sum(1 for w in mission_words if len(w) == 5)

    t_verify = time.perf_counter()
    verify_dawg_binary(binary, sorted_words, full=args.verify_all)
    print(f"Verification passed in {time.perf_counter() - t_verify:.2f}s.")

    edge_count = (len(binary) - 16) // 4
    size_bytes = len(binary)
    size_mb = size_bytes / (1024 * 1024)
    mission_size_kb = args.mission_output.stat().st_size / 1024.0
    print(
        f"\nDONE -> {args.output}\n"
        f"  Wörter:       {len(sorted_words):,}\n"
        f"  DAWG-Knoten:  {node_count:,}\n"
        f"  DAWG-Kanten:  {edge_count:,}\n"
        f"  Dateigröße:   {size_bytes:,} Bytes ({size_mb:.2f} MB)\n"
        f"  Missionspool: {len(mission_words):,} Wörter (3er={m3:,}, 4er={m4:,}, 5er={m5:,}) "
        f"-> {args.mission_output} ({mission_size_kb:.1f} KB)\n"
        f"  Gesamtzeit:   {time.perf_counter() - t0:.2f}s"
    )
    return 0


if __name__ == "__main__":
    sys.exit(main())
