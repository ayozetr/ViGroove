import importlib
import json
import os
import shutil
import sys
import time
import traceback

yt_dlp = None
_updated = None
_visitor = None


def load(path=None):
    """Loads yt-dlp from `path`, or the bundled one if there is none or it does not work. Returns its version."""
    global yt_dlp, _updated

    if _updated in sys.path:
        sys.path.remove(_updated)
    for name in list(sys.modules):
        if name.partition(".")[0] in ("yt_dlp", "yt_dlp_ejs"):
            del sys.modules[name]

    _updated = path
    if path:
        sys.path.insert(0, path)
    importlib.invalidate_caches()

    try:
        importlib.import_module("yt_dlp_ejs")
        yt_dlp = importlib.import_module("yt_dlp")
        return importlib.import_module("yt_dlp.version").__version__
    except Exception:
        if not path:
            raise
        traceback.print_exc()
        return load()


def _options(quickjs_bin: str, cache_dir: str) -> dict:
    return {
        "format": "bestaudio",
        # Without a QuickJS of our own (the desktop app run from the sources), the one yt-dlp looks for.
        "js_runtimes": {"quickjs": {"path": quickjs_bin}} if quickjs_bin else {"deno": {}},
        "cachedir": os.path.join(cache_dir, yt_dlp.version.__version__),
    }


def _solved_players(cache_dir: str) -> list:
    """The players of YouTube already worked out by this yt-dlp, newest first."""
    folder = os.path.join(cache_dir, yt_dlp.version.__version__, "challenge-solver")
    if not os.path.isdir(folder):
        return []
    files = [entry.path for entry in os.scandir(folder) if entry.name.startswith("player")]
    return sorted(files, key=os.path.getmtime, reverse=True)


def _keep_solved_players(cache_dir: str):
    """
    Working out YouTube's player takes QuickJS over ten seconds on a phone, and yt-dlp does it again for every
    song: it can keep the result, but leaves that off because it never deletes the old ones. They are 4 MB each.
    """
    try:
        from yt_dlp.extractor.youtube.jsc._builtin.ejs import EJSBaseJCP

        EJSBaseJCP._ENABLE_PREPROCESSED_PLAYER_CACHE = True
        for path in _solved_players(cache_dir)[2:]:
            os.remove(path)
        # What another version kept may not suit this one.
        for name in os.listdir(cache_dir) if os.path.isdir(cache_dir) else ():
            if name != yt_dlp.version.__version__:
                shutil.rmtree(os.path.join(cache_dir, name), ignore_errors=True)
    except Exception:
        traceback.print_exc()


def _remember_visitor():
    """Keeps the visitor id of the first page, so that the next songs do not have to load theirs."""
    from yt_dlp.extractor.youtube import YoutubeIE

    original = YoutubeIE._extract_visitor_data
    if getattr(original, "remembers", False):
        return

    def extract(self, *args):
        global _visitor
        visitor = original(self, *args)
        _visitor = _visitor or visitor
        return visitor

    extract.remembers = True
    YoutubeIE._extract_visitor_data = extract


def start(video_id: str) -> str:
    """
    Where the first minute of a song is, in about a second. This client needs neither the player nor to wait, but
    YouTube answers 403 to it from there on: `download` is still needed for the rest. The file is the same one.
    """
    global _visitor
    try:
        _remember_visitor()
    except Exception:
        traceback.print_exc()

    visitor = _visitor
    args = {"player_client": ["visionos"], "skip": ["hls", "dash"]}
    if visitor:
        args.update(player_skip=["webpage", "configs", "js", "initial_data"], visitor_data=[visitor])
    options = {
        "format": "bestaudio",
        "extractor_args": {"youtube": args},
        "extractor_retries": 0,
        "socket_timeout": 8,
        "cachedir": False,
        "no_warnings": True,
    }
    try:
        return json.dumps(yt_dlp.YoutubeDL(options).extract_info(video_id, download=False))
    except Exception:
        if not visitor:
            raise
        # It may be the visitor that no longer works, and not the song.
        _visitor = None
        return start(video_id)


def prepare(quickjs_bin: str, cache_dir: str):
    """Gets ready what every song needs, with a video that is always there."""
    try:
        start("jNQXAC9IVRw")
    except Exception:
        traceback.print_exc()

    # The player lasts for days: once it is worked out, it is only checked now and then.
    _keep_solved_players(cache_dir)
    players = _solved_players(cache_dir)
    if players and time.time() - os.path.getmtime(players[0]) < 12 * 60 * 60:
        return
    yt_dlp.YoutubeDL(_options(quickjs_bin, cache_dir)).extract_info("jNQXAC9IVRw", download=False)
    # If the player is still the same one, nothing was written: note that it was checked.
    for path in _solved_players(cache_dir)[:1]:
        os.utime(path)


def download(quickjs_bin: str, video_id: str, cache_dir: str) -> str:
    _keep_solved_players(cache_dir)

    info = yt_dlp.YoutubeDL(_options(quickjs_bin, cache_dir)).extract_info(video_id, download=False)
    # YouTube answers 403 to whoever asks for the audio before an ad would have ended.
    time.sleep(min(max((info.get("available_at") or 0) - time.time(), 0), 10))
    return json.dumps(info, indent=4)
