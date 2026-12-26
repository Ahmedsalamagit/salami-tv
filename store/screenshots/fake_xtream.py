"""
A tiny fake Xtream Codes server with invented titles and generated artwork.
Used only by the screenshot workflow so store screenshots show the real app UI
without any real (copyrighted) movies, shows, or channels.
"""
import base64, colorsys, hashlib, io, json, random, time
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer
from urllib.parse import urlparse, parse_qs
from PIL import Image, ImageDraw, ImageFont

FONT = "/usr/share/fonts/truetype/dejavu/DejaVuSans-Bold.ttf"
BASE = "http://10.0.2.2:8000"
random.seed(7)

ADJ = ["Silent", "Golden", "Crimson", "Hidden", "Last", "Northern", "Midnight", "Broken", "Electric", "Distant",
       "Wild", "Paper", "Iron", "Velvet", "Hollow", "Glass", "Neon", "Quiet", "Lucky", "Frozen"]
NOUN = ["Harbor", "Orchard", "Signal", "Kingdom", "River", "Lantern", "Summit", "Garden", "Voyage", "Echo",
        "Meridian", "Compass", "Horizon", "Atlas", "Canyon", "Station", "Ember", "Tide", "Falcon", "Archive"]
ARABIC = ["الطريق الطويل", "بيت العائلة", "ليالي القاهرة", "حكاية حب", "الرحلة الأخيرة", "سر المدينة"]
VOD_CATS = [("1", "Action"), ("2", "Comedy"), ("3", "Drama"), ("4", "Family"), ("5", "Documentaries"), ("6", "Arabic")]
SER_CATS = [("11", "Drama Series"), ("12", "Comedy Series"), ("13", "Crime"), ("14", "Arabic Series")]
LIVE_CATS = [("21", "News"), ("22", "Sports"), ("23", "Movies"), ("24", "Kids"), ("25", "Music")]
GENRES = {"1": "Action, Thriller", "2": "Comedy", "3": "Drama", "4": "Family, Adventure", "5": "Documentary",
          "6": "Drama", "11": "Drama", "12": "Comedy", "13": "Crime, Mystery", "14": "Drama"}
PLOTS = [
    "A small-town engineer uncovers a signal that shouldn't exist and races to decode it before someone else does.",
    "Two estranged siblings inherit a crumbling seaside hotel and one summer to save it.",
    "When the lights go out across the city, a night-shift crew becomes the only line of defense.",
    "An unlikely team of explorers follows an old map into the mountains, and into each other's secrets.",
    "A rookie detective and a retired legend reopen the case that ended his career.",
]

def title(i):
    return f"The {ADJ[i % len(ADJ)]} {NOUN[(i * 7) % len(NOUN)]}"

movies, series, channels = [], [], []
sid = 1000
for ci, (cid, _) in enumerate(VOD_CATS):
    for k in range(14):
        sid += 1
        name = ARABIC[k % len(ARABIC)] if cid == "6" else title(ci * 14 + k)
        movies.append({"num": sid, "name": name, "stream_id": sid, "stream_icon": f"{BASE}/img/poster/m{sid}.png",
                       "rating": f"{round(random.uniform(5.8, 8.9), 1)}", "added": str(int(time.time()) - sid * 3600),
                       "category_id": cid, "container_extension": "mp4", "year": str(2018 + (sid % 7))})
for ci, (cid, _) in enumerate(SER_CATS):
    for k in range(12):
        sid += 1
        name = ARABIC[(k + 2) % len(ARABIC)] if cid == "14" else title(200 + ci * 12 + k)
        series.append({"num": sid, "name": name, "series_id": sid, "cover": f"{BASE}/img/poster/s{sid}.png",
                       "plot": PLOTS[sid % len(PLOTS)], "genre": GENRES[cid], "releaseDate": f"{2017 + sid % 8}-03-01",
                       "last_modified": str(int(time.time()) - sid * 1800), "rating": f"{round(random.uniform(6.2, 9.0), 1)}",
                       "category_id": cid})
CH = {"21": ["World News 24", "Metro News", "Business Now", "Global Report"],
      "22": ["Sports One", "Goal TV", "Arena HD", "Racing Live", "Court Side"],
      "23": ["Cinema Max", "Classic Films", "Action Plus", "Premiere 1"],
      "24": ["Kids Club", "Cartoon Land", "Junior TV"],
      "25": ["Music Hits", "Chill Radio TV", "Concert Live"]}
n = 0
for cid, names in CH.items():
    for nm in names:
        n += 1
        channels.append({"num": n, "name": nm, "stream_id": 5000 + n, "stream_icon": f"{BASE}/img/logo/{5000 + n}.png",
                         "category_id": cid, "epg_channel_id": f"ch{n}", "tv_archive": 0})

def color(seed):
    h = int(hashlib.md5(seed.encode()).hexdigest()[:6], 16) / 0xFFFFFF
    return [tuple(int(c * 255) for c in colorsys.hsv_to_rgb((h + d) % 1, 0.65, v)) for d, v in ((0, 0.55), (0.08, 0.25))]

def gradient(w, h, seed):
    a, b = color(seed)
    img = Image.new("RGB", (w, h))
    d = ImageDraw.Draw(img)
    for y in range(h):
        t = y / h
        d.line([(0, y), (w, y)], fill=tuple(int(a[i] * (1 - t) + b[i] * t) for i in range(3)))
    # soft shapes so it doesn't look flat
    rnd = random.Random(seed)
    for _ in range(5):
        r = rnd.randint(w // 6, w // 2); x = rnd.randint(-r, w); y = rnd.randint(-r, h)
        d.ellipse([x, y, x + r, y + r], outline=tuple(min(255, c + 40) for c in a), width=max(2, w // 120))
    return img

def wrap(d, text, font, maxw):
    words, lines, cur = text.split(), [], ""
    for wd in words:
        t = (cur + " " + wd).strip()
        if d.textlength(t, font=font) <= maxw: cur = t
        else: lines.append(cur); cur = wd
    if cur: lines.append(cur)
    return lines

def name_for(kind_id):
    for m in movies:
        if f"m{m['stream_id']}" == kind_id: return m["name"]
    for s in series:
        if f"s{s['series_id']}" == kind_id: return s["name"]
    return "Untitled"

def poster(kid):
    img = gradient(400, 600, kid); d = ImageDraw.Draw(img)
    name = name_for(kid)
    if any("\u0600" <= c <= "\u06FF" for c in name):
        font = ImageFont.truetype("/usr/share/fonts/truetype/dejavu/DejaVuSans.ttf", 40)
        d.text((200, 470), "عربي", font=font, fill="white", anchor="mm")
    else:
        font = ImageFont.truetype(FONT, 44)
        y = 380
        for line in wrap(d, name.upper(), font, 340)[:4]:
            d.text((200, y), line, font=font, fill="white", anchor="mm"); y += 54
    return img

def backdrop(kid):
    img = gradient(1280, 720, kid + "bd")
    return img

def logo(cid):
    nm = next((c["name"] for c in channels if str(c["stream_id"]) == cid), "TV")
    img = Image.new("RGBA", (400, 240), (0, 0, 0, 0)); d = ImageDraw.Draw(img)
    a, _ = color(cid)
    d.rounded_rectangle([20, 40, 380, 200], radius=36, fill=a + (255,))
    initials = "".join(w[0] for w in nm.split()[:2]).upper()
    d.text((200, 120), initials, font=ImageFont.truetype(FONT, 92), fill="white", anchor="mm")
    return img

def b64(s): return base64.b64encode(s.encode()).decode()

SHOWS_NOW = ["Morning Briefing", "Match Highlights", "The Big Interview", "Weekend Movie", "Top 20 Countdown",
             "Evening Edition", "Live: Championship Final", "Nature Hour", "Cartoon Marathon", "Late Show"]

class H(BaseHTTPRequestHandler):
    def log_message(self, *a): pass

    def send(self, code, body, ctype):
        self.send_response(code)
        self.send_header("Content-Type", ctype); self.send_header("Content-Length", str(len(body)))
        self.end_headers(); self.wfile.write(body)

    def js(self, obj): self.send(200, json.dumps(obj).encode(), "application/json")

    def png(self, img):
        buf = io.BytesIO(); img.save(buf, "PNG"); self.send(200, buf.getvalue(), "image/png")

    def do_GET(self):
        u = urlparse(self.path); q = {k: v[0] for k, v in parse_qs(u.query).items()}
        if u.path.startswith("/img/poster/"): return self.png(poster(u.path.rsplit("/", 1)[1][:-4]))
        if u.path.startswith("/img/backdrop/"): return self.png(backdrop(u.path.rsplit("/", 1)[1][:-4]))
        if u.path.startswith("/img/logo/"): return self.png(logo(u.path.rsplit("/", 1)[1][:-4]))
        if u.path != "/player_api.php": return self.send(404, b"no", "text/plain")
        a = q.get("action")
        if a is None:
            return self.js({"user_info": {"auth": 1, "status": "Active", "exp_date": str(int(time.time()) + 300 * 86400),
                                          "max_connections": "2", "active_cons": "0", "is_trial": "0"},
                            "server_info": {"url": "10.0.2.2", "port": "8000"}})
        if a == "get_live_categories": return self.js([{"category_id": c, "category_name": n} for c, n in LIVE_CATS])
        if a == "get_vod_categories": return self.js([{"category_id": c, "category_name": n} for c, n in VOD_CATS])
        if a == "get_series_categories": return self.js([{"category_id": c, "category_name": n} for c, n in SER_CATS])
        if a == "get_live_streams": return self.js(channels)
        if a == "get_vod_streams": return self.js(movies)
        if a == "get_series": return self.js(series)
        if a == "get_vod_info":
            m = next((x for x in movies if str(x["stream_id"]) == q.get("vod_id")), movies[0])
            return self.js({"info": {"movie_image": m["stream_icon"], "backdrop_path": [f"{BASE}/img/backdrop/m{m['stream_id']}.png"],
                                     "plot": PLOTS[m["stream_id"] % len(PLOTS)], "cast": "Sam Rivers, Lena Ortiz, Omar Haddad",
                                     "director": "Jordan Blake", "genre": GENRES[m["category_id"]],
                                     "releasedate": f"{m['year']}-06-01", "duration_secs": 6300 + m["stream_id"] % 1800,
                                     "rating": m["rating"]},
                            "movie_data": {"stream_id": m["stream_id"], "name": m["name"], "container_extension": "mp4",
                                           "category_id": m["category_id"]}})
        if a == "get_series_info":
            s = next((x for x in series if str(x["series_id"]) == q.get("series_id")), series[0])
            eps = {}
            for season in (1, 2):
                eps[str(season)] = [{"id": f"{s['series_id']}{season}{e:02d}", "episode_num": e, "season": season,
                                     "title": f"Chapter {e}", "container_extension": "mp4",
                                     "info": {"movie_image": f"{BASE}/img/backdrop/s{s['series_id']}{season}{e}.png",
                                              "plot": PLOTS[(e + season) % len(PLOTS)], "duration_secs": 2700}}
                                    for e in range(1, 9)]
            return self.js({"seasons": [], "info": {"name": s["name"], "cover": s["cover"], "plot": s["plot"],
                                                     "genre": s["genre"], "releaseDate": s["releaseDate"], "rating": s["rating"],
                                                     "cast": "Maya Chen, Daniel Price", "backdrop_path": [f"{BASE}/img/backdrop/s{s['series_id']}.png"]},
                            "episodes": eps})
        if a == "get_short_epg":
            now = int(time.time()); start = now - 1800; sidn = int(q.get("stream_id", "0"))
            lst = []
            for i in range(4):
                t = SHOWS_NOW[(sidn + i) % len(SHOWS_NOW)]
                lst.append({"title": b64(t), "description": b64("Coverage and analysis with our team of hosts and guests."),
                            "start_timestamp": str(start + i * 3600), "stop_timestamp": str(start + (i + 1) * 3600)})
            return self.js({"epg_listings": lst})
        return self.js([])

if __name__ == "__main__":
    ThreadingHTTPServer(("0.0.0.0", 8000), H).serve_forever()
