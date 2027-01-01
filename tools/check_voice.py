"""Verify installed audio segments and native voice-only configuration in the CI APK."""
import json
import sys
import zipfile

with zipfile.ZipFile(sys.argv[1]) as apk:
    def asset(name):
        return apk.read("assets/" + name)
    rows = json.loads(asset("words_sichuan.json"))
    words = {r["w"] for r in rows if r["m"].strip() and r["us"].strip()}
    assert len(words) == len(rows) == 3640
    assert {i["w"]: i["us"] for i in rows if i["w"] in ("contest","insert")} == {
        "contest":"ˈkɑːntest", "insert":"ɪnˈsɝːt"}
    for name,count in (("words_basic.json",80),("words_extra.json",200)):
        book=json.loads(asset(name))
        keys={s["w"] for s in book if s["m"].strip()}
        assert len(keys)==len(book)==count and not words.intersection(keys)
        words.update(keys)
    assert len(words)==3920
    extension = json.loads(asset("words_extension.json"))
    advanced = {r["w"] for r in extension if r["m"].strip()}
    cet = {r["w"] for r in json.loads(asset("words_cet4.json"))}
    assert len(advanced)==len(extension)==580 and advanced <= cet
    assert not ({w.casefold() for w in words} & {w.casefold() for w in advanced})
    words.update(advanced)
    assert len(words)==4500
    index = {}
    chunks = {}
    credits = asset("credits.txt").decode().splitlines()
    credited = {line.split(" · ", 1)[0] for line in credits if "https://commons.wikimedia.org/wiki/File:" in line}
    for line in asset("recordings.tsv").decode().splitlines():
        word, name, off, size = line.split("\t")
        assert word not in index and word in credited, word
        if name not in chunks:
            assert apk.getinfo("assets/" + name).compress_type == zipfile.ZIP_STORED
            chunks[name] = asset(name)
        start, length = int(off), int(size)
        clip = chunks[name][start:start + length]
        assert start >= 0 and length == len(clip) and clip.startswith(b"OggS") and b"OpusHead" in clip[:64], word
        index[word] = (name, start, length)
    missing = words.difference(index)
    assert not missing, sorted(missing)[:12]
    assert "encouragement" in index
    assert index["IT"] != index["it"] and index["AD"] != index["ad"]
    print(f"Sichuan offline audio: {len(words & index.keys())}/{len(words)}. Total indexed: {len(index)}")
