import importlib
import json
import sys
import traceback

yt_dlp = None
_updated = None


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


def download(quickjs_bin: str, video_id: str) -> str:
    opts = {"format": "bestaudio", "js_runtimes": {"quickjs": {"path": quickjs_bin}}}

    return json.dumps(
        yt_dlp.YoutubeDL(opts).extract_info(video_id, download=False), indent=4
    )
