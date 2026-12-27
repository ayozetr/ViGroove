"""
yt-dlp for the desktop app, kept loaded: starting it for every song takes over two seconds. It reads one JSON request
per line and answers with one JSON line, in whatever order they finish.
"""
import json
import os
import sys
import threading
import traceback

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
import download


def save(quickjs_bin: str, video_id: str, cache_dir: str, folder: str):
    """Downloads the song into `folder`, as `<id>.<extension>`."""
    download._keep_solved_players(cache_dir)
    options = {
        **download._options(quickjs_bin, cache_dir),
        "outtmpl": os.path.join(folder.replace("%", "%%"), "%(id)s.%(ext)s"),
        "nopart": True,
        "noprogress": True,
    }
    download.yt_dlp.YoutubeDL(options).download([video_id])


def answer(request: dict, quickjs_bin: str, cache_dir: str) -> dict:
    command, video_id = request["command"], request.get("video")
    if command == "prepare":
        download.prepare(quickjs_bin, cache_dir)
        return {}
    if command == "save":
        save(quickjs_bin, video_id, cache_dir, request["folder"])
        return {}
    found = download.start(video_id) if command == "start" else download.download(quickjs_bin, video_id, cache_dir)
    info = json.loads(found)
    return {key: info.get(key) for key in ("id", "url", "format_id", "filesize")}


def main(updated: str, bundled: str, quickjs_bin: str, cache_dir: str):
    # The answers go alone through the standard output: whatever yt-dlp prints would break them.
    output, sys.stdout = sys.stdout, sys.stderr
    lock = threading.Lock()
    if bundled:
        sys.path.append(bundled)
    download.load(updated or None)

    def run(request: dict):
        try:
            result = answer(request, quickjs_bin, cache_dir)
        except BaseException as error:
            traceback.print_exc()
            result = {"error": str(error)}
        with lock:
            print(json.dumps({**result, "request": request["request"]}), file=output, flush=True)

    # When the app closes, so does the input, and this ends once what is under way has finished.
    sys.stdin.reconfigure(encoding="utf-8")
    for line in sys.stdin:
        threading.Thread(target=run, args=(json.loads(line),)).start()


if __name__ == "__main__":
    main(*sys.argv[1:5])
