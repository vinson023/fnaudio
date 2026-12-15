"""Bounded reporting for audio files the service account cannot read.

The library scanner keeps unreadable files in the index (their tags may still
be partly visible and playback reports the real 404), but it also counts them
so the status endpoint and the UI can tell the user that the files exist and
why they cannot be played.  Sample paths are truncated and capped so a library
full of unreadable files cannot inflate the scan state or the JSON response.
"""

from __future__ import annotations

MAX_UNREADABLE_SAMPLES = 10
MAX_UNREADABLE_PATH_TEXT = 512


def unreadable_path_text(path):
    """Return the bounded text form of one sample path without stringifying objects."""
    return path[:MAX_UNREADABLE_PATH_TEXT] if isinstance(path, str) else ""


def append_unreadable_sample(samples, path):
    """Append one sample path while the bounded sample list still has room."""
    target = samples if isinstance(samples, list) else []
    if len(target) < MAX_UNREADABLE_SAMPLES:
        target.append(unreadable_path_text(path))
    return target


def snapshot_unreadable_samples(samples):
    """Return a bounded copy that tolerates broken iterables and malformed rows."""
    if not isinstance(samples, (list, tuple)):
        return []
    result = []
    try:
        iterator = iter(samples)
        while len(result) < MAX_UNREADABLE_SAMPLES:
            try:
                item = next(iterator)
            except StopIteration:
                break
            except Exception:
                break
            result.append(unreadable_path_text(item))
    except Exception:
        return result
    return result


__all__ = [
    "MAX_UNREADABLE_PATH_TEXT",
    "MAX_UNREADABLE_SAMPLES",
    "append_unreadable_sample",
    "snapshot_unreadable_samples",
    "unreadable_path_text",
]
