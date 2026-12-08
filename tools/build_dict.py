#!/usr/bin/env python3
"""Build app/src/main/assets/dict.db from FreeDict StarDict folders.

Usage: python3 tools/build_dict.py <folder with extracted stardict dirs> <output.db>
Folders named *deu-eng* become German->English (dir 0), *eng-deu* English->German (dir 1).
"""
import glob, gzip, html, os, re, sqlite3, struct, sys


def read(path):
    opener = gzip.open if path.endswith((".gz", ".dz")) else open
    with opener(path, "rb") as f:
        return f.read()


def parse_ifo(path):
    info = {}
    for line in open(path, encoding="utf-8", errors="replace"):
        if "=" in line:
            k, v = line.rstrip("\n").split("=", 1)
            info[k.strip()] = v.strip()
    return info


def clean(t):
    t = re.sub(r"<br\s*/?>|</p>|</div>|</li>|</tr>", "\n", t, flags=re.I)
    t = re.sub(r"<[^>]+>", " ", t)
    t = html.unescape(t)
    t = re.sub(r"[\x00-\x08\x0b-\x1f]", " ", t)
    t = re.sub(r"[ \t]+", " ", t)
    t = re.sub(r"\s*\n\s*", "\n", t).strip()
    return t[:700]


def entries(ifo):
    base = ifo[:-4]
    info = parse_ifo(ifo)
    off_bytes = 8 if info.get("idxoffsetbits") == "64" else 4
    fmt = ">Q" if off_bytes == 8 else ">I"
    idx_path = next(p for p in (base + ".idx", base + ".idx.gz") if os.path.exists(p))
    dict_path = next(p for p in (base + ".dict", base + ".dict.dz") if os.path.exists(p))
    idx, data = read(idx_path), read(dict_path)
    pos = 0
    while pos < len(idx):
        end = idx.index(b"\0", pos)
        word = idx[pos:end].decode("utf-8", "replace").strip()
        pos = end + 1
        off = struct.unpack(fmt, idx[pos:pos + off_bytes])[0]
        pos += off_bytes
        size = struct.unpack(">I", idx[pos:pos + 4])[0]
        pos += 4
        meaning = clean(data[off:off + size].decode("utf-8", "replace"))
        lines = meaning.split("\n")
        if lines and lines[0].strip().lower() == word.lower():
            lines = lines[1:]
        meaning = "\n".join(lines).strip()
        if word and meaning:
            yield word, meaning


def main(src, out):
    merged = {}
    for ifo in sorted(glob.glob(os.path.join(src, "**", "*.ifo"), recursive=True)):
        name = os.path.basename(ifo)
        if "deu-eng" in name:
            d = 0
        elif "eng-deu" in name:
            d = 1
        else:
            continue
        n = 0
        for word, meaning in entries(ifo):
            key = (d, word.lower(), word)
            if key in merged:
                if meaning not in merged[key]:
                    merged[key] = (merged[key] + "\n" + meaning)[:900]
            else:
                merged[key] = meaning
            n += 1
        print(name, n, "entries")
    if not merged:
        sys.exit("no dictionary data found")
    if os.path.exists(out):
        os.remove(out)
    con = sqlite3.connect(out)
    con.execute("CREATE TABLE d(dir INTEGER, k TEXT, w TEXT, m TEXT, PRIMARY KEY(dir,k,w)) WITHOUT ROWID")
    con.executemany("INSERT INTO d VALUES(?,?,?,?)", ((a, b, c, m) for (a, b, c), m in merged.items()))
    con.commit()
    con.execute("VACUUM")
    con.close()
    print("wrote", out, os.path.getsize(out) // 1024, "KB,", len(merged), "rows")


if __name__ == "__main__":
    main(sys.argv[1], sys.argv[2])
