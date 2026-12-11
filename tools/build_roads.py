"""Build the offline road database from the PUBLIC Geofabrik OSM extract.
Database: © OpenStreetMap contributors, ODbL 1.0. No user/changeset metadata."""
import argparse, datetime, math, os, re, sqlite3, struct, zlib, itertools
import osmium
CELL=.002
SCALE=1000000
HIGHWAYS=set("motorway motorway_link trunk trunk_link primary primary_link secondary secondary_link tertiary tertiary_link unclassified residential living_street service road track pedestrian busway bus_guideway construction".split())
def signed_limit(value):
    m=re.fullmatch(r"\s*(\d{1,3})(?:\s*(mph|km/h|kph))?\s*",value or "",re.I)
    if not m: return 0
    n=int(m[1]); mph=(m[2] or "").lower()=="mph"
    return (-n if mph else n) if 5<=n<=(85 if mph else 140) else 0
def limits(tags):
    # No guessing from road type; variable, conditional, lane-specific or vehicle-specific entries fail closed.
    if any((k.startswith("maxspeed:") and ("conditional" in k or "lanes" in k or "variable" in k and v!="no" or k.endswith(":hgv") or k.endswith(":motorcar") or k.endswith(":motor_vehicle"))) for k,v in tags.items()):
        return 0,0
    return signed_limit(tags.get("maxspeed:forward",tags.get("maxspeed"))),signed_limit(tags.get("maxspeed:backward",tags.get("maxspeed")))
def cell(lat,lon): return math.floor((lat+90)/CELL)*1000000+math.floor((lon+180)/CELL)
def main():
    p=argparse.ArgumentParser();p.add_argument("input");p.add_argument("output");a=p.parse_args()
    os.makedirs(os.path.dirname(os.path.abspath(a.output)),exist_ok=True)
    if os.path.exists(a.output): os.remove(a.output)
    stage=a.output+'.stage'
    if os.path.exists(stage): os.remove(stage)
    db=sqlite3.connect(stage)
    db.executescript("""PRAGMA journal_mode=OFF; PRAGMA synchronous=OFF; PRAGMA temp_store=MEMORY;
    CREATE TABLE meta (k TEXT PRIMARY KEY,v TEXT NOT NULL);
    CREATE TABLE segments (id INTEGER PRIMARY KEY, way INTEGER NOT NULL, lat1 INTEGER, lon1 INTEGER, lat2 INTEGER, lon2 INTEGER, f INTEGER, b INTEGER, d INTEGER);
    CREATE TABLE cells (cell INTEGER NOT NULL, seg INTEGER NOT NULL);
    """)
    timestamp=""
    try:
        reader=osmium.io.Reader(a.input);timestamp=reader.header().get("osmosis_replication_timestamp");reader.close()
    except Exception: pass
    extracted=datetime.datetime.now(datetime.timezone.utc).isoformat()
    db.executemany("INSERT INTO meta VALUES (?,?)",[("schema","2"),("attribution","© OpenStreetMap contributors"),("license","https://www.openstreetmap.org/copyright ; ODbL 1.0"),("extract_url","https://download.geofabrik.de/europe/ireland-and-northern-ireland.html"),("source_timestamp",str(timestamp or "")),("built_utc",extracted)])
    class Roads(osmium.SimpleHandler):
        def __init__(self):
            super().__init__();self.segs=[];self.grid=[];self.count=0;self.known=0
        def flush(self):
            db.executemany("INSERT INTO segments VALUES (?,?,?,?,?,?,?,?,?)",self.segs);db.executemany("INSERT INTO cells VALUES (?,?)",self.grid);self.segs.clear();self.grid.clear()
        def way(self,w):
            t=dict(w.tags);h=t.get("highway")
            if (h not in HIGHWAYS and not (h in {"path","cycleway","footway"} and t.get("motor_vehicle") in {"yes","designated","permissive"})) or t.get("area")=="yes":return
            f,b=limits(t)
            if h in {"construction","path","cycleway","footway","pedestrian","busway","bus_guideway"} or t.get("access") in {"no","private"} or t.get("motor_vehicle")=="no" or t.get("motorcar")=="no":f=b=0
            d=1 if t.get("oneway") in {"yes","1","true"} else -1 if t.get("oneway")=="-1" else 1 if "oneway" not in t and (t.get("junction")=="roundabout" or h=="motorway") else 0
            if t.get("oneway") in {"reversible","alternating"}:f=b=0
            prev=None
            for n in w.nodes:
                if not n.location.valid():prev=None;continue
                q=(n.lat,n.lon)
                if prev is None:prev=q;continue
                if prev==q:continue
                la,lo=prev;lb,ln=q;prev=q
                # Split long segments to limit grid fan-out and preserve complete geometry.
                pieces=max(1,math.ceil(max(abs(lb-la),abs(ln-lo))/CELL))
                for i in range(pieces):
                    x=la+(lb-la)*i/pieces;y=lo+(ln-lo)*i/pieces
                    u=la+(lb-la)*(i+1)/pieces;v=lo+(ln-lo)*(i+1)/pieces
                    a1,a2,c1,c2=round(x*SCALE),round(y*SCALE),round(u*SCALE),round(v*SCALE)
                    if a1==c1 and a2==c2:continue
                    self.count+=1
                    self.known+=int(f!=0 or b!=0)
                    self.segs.append((self.count,w.id,a1,a2,c1,c2,f,b,d))
                    x,u=a1/SCALE,c1/SCALE;y,v=a2/SCALE,c2/SCALE
                    for row in range(math.floor((min(x,u)+90)/CELL),math.floor((max(x,u)+90)/CELL)+1):
                        for col in range(math.floor((min(y,v)+180)/CELL),math.floor((max(y,v)+180)/CELL)+1):
                            self.grid.append((row*1000000+col,self.count))
                    if len(self.segs)>=20000:self.flush()
    h=Roads();h.apply_file(a.input,locations=True,idx="flex_mem");h.flush()
    if h.count<10000 or h.known<1000:raise RuntimeError(f"Unexpectedly small database: {h.count} segments, {h.known} known")
    db.execute("CREATE INDEX cells_lookup ON cells(cell,seg)")
    db.executemany("INSERT INTO meta VALUES (?,?)",[("segments",str(h.count)),("known_segments",str(h.known))])
    db.commit()
    assert db.execute("PRAGMA quick_check").fetchone()[0]=="ok"
    # Compact, independently deflated spatial tiles; no giant raw asset or RTree required.
    out=sqlite3.connect(a.output)
    out.executescript("PRAGMA journal_mode=OFF; PRAGMA synchronous=OFF; CREATE TABLE meta (k TEXT PRIMARY KEY,v TEXT NOT NULL); CREATE TABLE tiles (cell INTEGER PRIMARY KEY, payload BLOB NOT NULL);")
    out.executemany("INSERT INTO meta VALUES (?,?)",db.execute("SELECT k,v FROM meta"))
    query=db.execute("SELECT c.cell,s.way,s.lat1,s.lon1,s.lat2,s.lon2,s.f,s.b,s.d FROM cells c JOIN segments s ON s.id=c.seg ORDER BY c.cell")
    batch=[];tilecount=0
    for key,rows in itertools.groupby(query,key=lambda row:row[0]):
        payload=bytearray()
        for row in rows: payload.extend(struct.pack(">qiiiihhb",*row[1:]))
        batch.append((key,zlib.compress(payload,6)));tilecount+=1
        if len(batch)>=2000:
            out.executemany("INSERT INTO tiles VALUES (?,?)",batch);batch.clear()
    out.executemany("INSERT INTO tiles VALUES (?,?)",batch)
    out.execute("INSERT INTO meta VALUES (?,?)",("tiles",str(tilecount)))
    out.commit()
    assert out.execute("PRAGMA quick_check").fetchone()[0]=="ok"
    print(f"Segments {h.count:,}, explicit limit {h.known:,}, tiles {tilecount:,}, compact file {os.path.getsize(a.output):,} bytes")
    out.close();db.close();os.remove(stage)
if __name__=="__main__":main()
