"""Baja las fuentes IPTV, las unifica y sincroniza extras/iptv/out/channels.db (SQLite). Sin parametros: lee config.json.

Se puede correr todas las veces que se quiera: agrega lo nuevo, actualiza lo que cambio y borra lo que ya no existe.
Si una fuente no se puede bajar, aborta sin tocar la base. Para sumar una fuente: agregarla a config.json y, si es de un
tipo nuevo, escribir su loader en LOADERS (devuelve (canales, streams)).
  canal:  dict(key, name, country, languages[list], categories[list], logo)
  stream: dict(key, url, quality, user_agent, referrer, source)
"""
import json
import os
import re
import sqlite3
import sys
import time
import unicodedata
import urllib.request

HERE = os.path.dirname(os.path.abspath(__file__))
CFG = json.load(open(os.path.join(HERE, "config.json"), encoding="utf-8"))
RAW = os.path.join(HERE, CFG.get("raw_dir", "raw"))
DB = os.path.join(HERE, CFG.get("db", "out/channels.db"))
IPTVORG_FILES = ["channels", "feeds", "streams", "logos", "blocklist", "countries", "languages", "categories"]


def download(url, path):
    req = urllib.request.Request(url, headers={"User-Agent": "AAVOD-iptv"})
    with urllib.request.urlopen(req, timeout=120) as r:
        data = r.read()
    if not data:
        raise IOError("respuesta vacia")
    tmp = path + ".tmp"
    with open(tmp, "wb") as f:
        f.write(data)
    os.replace(tmp, path)


def norm(s):
    s = unicodedata.normalize("NFKD", s or "").encode("ascii", "ignore").decode()
    s = re.sub(r"\b(hd|fhd|sd|tv|canal|channel)\b", " ", s.lower())
    return re.sub(r"[^a-z0-9]+", "", s)


def jload(src, name):
    with open(os.path.join(RAW, src["id"] + "_" + name + ".json"), encoding="utf-8") as f:
        return json.load(f)


def fetch_iptvorg(src):
    for n in IPTVORG_FILES:
        download(src["base"] + n + ".json", os.path.join(RAW, src["id"] + "_" + n + ".json"))


def load_iptvorg(src):
    blocked = {b["channel"] for b in jload(src, "blocklist")}
    chans = {}
    for c in jload(src, "channels"):
        if c["id"] in blocked or c.get("is_nsfw") or c.get("closed"):
            continue
        chans[c["id"]] = dict(key=c["id"], name=c["name"], country=c.get("country") or "", languages=[],
                              categories=c.get("categories") or [], logo="")
    for f in jload(src, "feeds"):
        c = chans.get(f["channel"])
        if c:
            for lang in f.get("languages") or []:
                if lang not in c["languages"]:
                    c["languages"].append(lang)
    for lg in jload(src, "logos"):
        c = chans.get(lg["channel"])
        if c and not c["logo"] and lg.get("in_use", True):
            c["logo"] = lg["url"]
    streams = []
    for s in jload(src, "streams"):
        key = s.get("channel")
        if key is None:
            key = "orphan:" + norm(s.get("title"))
            chans.setdefault(key, dict(key=key, name=s.get("title") or "", country="", languages=[], categories=[], logo=""))
        elif key not in chans:
            continue
        streams.append(dict(key=key, url=s["url"], quality=s.get("quality") or "", user_agent=s.get("user_agent") or "",
                            referrer=s.get("referrer") or "", source=src["id"]))
    return list(chans.values()), streams


def fetch_m3u(src):
    download(src["url"], os.path.join(RAW, src["id"] + ".m3u8"))


def load_m3u(src):
    attr = re.compile(r'([\w-]+)="([^"]*)"')
    skip = tuple(src.get("skip_group_prefixes", []))
    chans, streams, cur = [], [], None
    with open(os.path.join(RAW, src["id"] + ".m3u8"), encoding="utf-8") as f:
        for line in f:
            line = line.strip()
            if line.startswith("#EXTINF"):
                a = dict(attr.findall(line))
                cur = None if skip and a.get("group-title", "").startswith(skip) else a
                if cur is not None:
                    cur["_name"] = line.rsplit(",", 1)[-1].strip()
            elif line and not line.startswith("#") and cur is not None:
                name = cur.get("tvg-name") or cur["_name"]
                country = (cur.get("tvg-country") or "").split(";")[0]
                key = cur.get("tvg-id") or "n:" + norm(name) + "|" + country
                chans.append(dict(key=key, name=name, country=country, languages=[], categories=[], logo=cur.get("tvg-logo", "")))
                streams.append(dict(key=key, url=line, quality="", user_agent="", referrer="", source=src["id"]))
                cur = None
    return chans, streams


LOADERS = {"iptvorg": (fetch_iptvorg, load_iptvorg), "m3u": (fetch_m3u, load_m3u)}


def unify(sources):
    channels, by_name, seen, streams = {}, {}, set(), []
    for src in sources:
        chs, sts = LOADERS[src["type"]][1](src)
        remap = {}
        for c in chs:
            nk = norm(c["name"]) + "|" + c["country"]
            key = c["key"] if c["key"] in channels else by_name.get(nk, c["key"])
            if key in channels:
                old = channels[key]
                for fld in ("logo", "country"):
                    old[fld] = old[fld] or c[fld]
                old["languages"] = sorted(set(old["languages"]) | set(c["languages"]))
                old["categories"] = sorted(set(old["categories"]) | set(c["categories"]))
            else:
                channels[key] = dict(c, key=key)
            by_name.setdefault(nk, key)
            remap[c["key"]] = key
        for s in sts:
            s["key"] = remap.get(s["key"], s["key"])
            if s["key"] in channels and s["url"] not in seen:
                seen.add(s["url"])
                streams.append(s)
    used = {s["key"] for s in streams}
    rows = {k: (c["name"], c["country"], ",".join(sorted(c["languages"])), ",".join(sorted(c["categories"])), c["logo"])
            for k, c in channels.items() if k in used}
    srows = {s["url"]: (s["key"], s["quality"], s["user_agent"], s["referrer"], s["source"]) for s in streams}
    return rows, srows


def sync(db, table, cols, new, old_rows):
    """new/old: {clave: tupla}. Aplica altas, cambios y bajas en una tabla. Devuelve (altas, cambios, bajas)."""
    old = {r[0]: tuple(r[1:]) for r in old_rows}
    gone = [k for k in old if k not in new]
    added = [k for k in new if k not in old]
    changed = [k for k in new if k in old and old[k] != new[k]]
    db.executemany("DELETE FROM %s WHERE %s=?" % (table, cols[0]), [(k,) for k in gone])
    q = "INSERT OR REPLACE INTO %s(%s) VALUES(%s)" % (table, ",".join(cols), ",".join("?" * len(cols)))
    db.executemany(q, [(k,) + new[k] for k in added + changed])
    return len(added), len(changed), len(gone)


def export(db):
    """Genera la base liviana para la app (export_db, por defecto out/iptv.db), reconstruida completa en cada corrida.
    Se copia a mano a app/src/main/assets/iptv.db. Sin user_agent/referrer/source: los streams que los exigen se excluyen.
    channel.id sigue el orden alfabetico, asi que ORDER BY id es orden por nombre. Sin idioma = 'und' (la pantalla lo muestra como Otros)."""
    path = os.path.normpath(os.path.join(HERE, CFG.get("export_db", "out/iptv.db")))
    os.makedirs(os.path.dirname(path), exist_ok=True)
    tmp = path + ".tmp"
    if os.path.exists(tmp):
        os.remove(tmp)
    org = next((s for s in CFG["sources"] if s["type"] == "iptvorg"), None)
    names = {t: ({(x.get("code") or x.get("id")): x["name"] for x in jload(org, t)} if org else {})
             for t in ("languages", "countries", "categories")}
    streams = {}
    for url, key, quality, ua, ref in db.execute("SELECT url,key,quality,user_agent,referrer FROM stream ORDER BY url"):
        if not ua and not ref:  # el WebView no puede mandar user-agent/referrer propios
            streams.setdefault(key, []).append((url, quality))
    out = sqlite3.connect(tmp)
    out.executescript("""
        CREATE TABLE channel(id INTEGER PRIMARY KEY, key TEXT, name TEXT, country TEXT, logo TEXT);
        CREATE TABLE channel_lang(channel_id INTEGER, lang TEXT);
        CREATE TABLE channel_cat(channel_id INTEGER, cat TEXT);
        CREATE TABLE stream(channel_id INTEGER, url TEXT, quality TEXT);
        CREATE TABLE language(code TEXT PRIMARY KEY, name TEXT, n INTEGER);
        CREATE TABLE country(code TEXT PRIMARY KEY, name TEXT, n INTEGER);
        CREATE TABLE category(code TEXT PRIMARY KEY, name TEXT, n INTEGER);
    """)
    for key, name, country, langs, cats, logo in db.execute("SELECT * FROM channel ORDER BY name COLLATE NOCASE, key"):
        if key not in streams:
            continue
        cid = out.execute("INSERT INTO channel(key,name,country,logo) VALUES(?,?,?,?)", (key, name, country, logo)).lastrowid
        out.executemany("INSERT INTO channel_lang VALUES(?,?)", [(cid, l) for l in (langs.split(",") if langs else ["und"])])
        out.executemany("INSERT INTO channel_cat VALUES(?,?)", [(cid, c) for c in (cats.split(",") if cats else ["und"])])
        out.executemany("INSERT INTO stream VALUES(?,?,?)", [(cid, u, q) for u, q in streams[key]])
    for table, col, src, other in (("language", "lang", "languages", "channel_lang"), ("country", "country", "countries", "channel"),
                                   ("category", "cat", "categories", "channel_cat")):
        for code, n in out.execute("SELECT %s, COUNT(*) FROM %s GROUP BY %s" % (col, other, col)).fetchall():
            label = "Other" if code in ("und", "") else names[src].get(code, code)
            out.execute("INSERT INTO %s VALUES(?,?,?)" % table, (code or "und", label, n))
    out.executescript("""
        CREATE INDEX channel_lang_i ON channel_lang(lang, channel_id);
        CREATE INDEX channel_cat_i ON channel_cat(cat, channel_id);
        CREATE INDEX channel_country_i ON channel(country, id);
        CREATE INDEX stream_i ON stream(channel_id);
        CREATE INDEX channel_key_i ON channel(key);
    """)
    out.commit()
    out.execute("VACUUM")
    out.close()
    os.replace(tmp, path)
    print("exportado: %s (%d KB)" % (path, os.path.getsize(path) // 1024))


def main():
    sys.stdout.reconfigure(encoding="utf-8")
    os.makedirs(RAW, exist_ok=True)
    os.makedirs(os.path.dirname(DB), exist_ok=True)
    sources = CFG["sources"]
    for src in sources:  # si algo falla aca, la base no se toca
        LOADERS[src["type"]][0](src)
        print("bajado", src["id"])
    rows, srows = unify(sources)
    db = sqlite3.connect(DB)
    if "id" in [r[1] for r in db.execute("PRAGMA table_info(stream)")]:  # esquema viejo (merge.py)
        db.executescript("DROP TABLE IF EXISTS stream; DROP TABLE IF EXISTS channel;")
    db.executescript("""
        CREATE TABLE IF NOT EXISTS channel(key TEXT PRIMARY KEY, name TEXT, country TEXT, languages TEXT, categories TEXT, logo TEXT);
        CREATE TABLE IF NOT EXISTS stream(url TEXT PRIMARY KEY, key TEXT, quality TEXT, user_agent TEXT, referrer TEXT, source TEXT);
        CREATE INDEX IF NOT EXISTS stream_key ON stream(key);
    """)
    prev = db.execute("SELECT COUNT(*) FROM stream").fetchone()[0]
    if prev and len(srows) < prev * CFG.get("min_keep_ratio", 0.5):
        sys.exit("abortado: %d streams nuevos contra %d actuales (posible fuente rota); la base no se toco" % (len(srows), prev))
    with db:
        c = sync(db, "channel", ["key", "name", "country", "languages", "categories", "logo"], rows,
                 db.execute("SELECT * FROM channel").fetchall())
        s = sync(db, "stream", ["url", "key", "quality", "user_agent", "referrer", "source"], srows,
                 db.execute("SELECT * FROM stream").fetchall())
    export(db)
    print("canales: +%d ~%d -%d | streams: +%d ~%d -%d" % (c + s))
    print("total: %d canales, %d streams, %d KB, %s" % (len(rows), len(srows), os.path.getsize(DB) // 1024,
                                                      time.strftime("%Y-%m-%d %H:%M")))


if __name__ == "__main__":
    main()
