import sqlite3,zlib,struct,math,collections
db=sqlite3.connect("/tmp/roads.db")
print("metadata:",dict(db.execute("SELECT k,v FROM meta")))
lat,lon=52.5011,-6.5675
for radius in (1000,3000,5000):
    dy=radius/111132; dx=radius/(111320*math.cos(math.radians(lat)))
    def grid(a,b):return math.floor((a+90)/.002),math.floor((b+180)/.002)
    a,b=grid(lat-dy,lon-dx);c,d=grid(lat+dy,lon+dx)
    seen=set();counts=collections.Counter();lengths=collections.Counter();ways=collections.defaultdict(float)
    fmt=struct.Struct(">qiiiihhb")
    for row in range(a,c+1):
        for col in range(b,d+1):
            result=db.execute("SELECT payload FROM tiles WHERE cell=?",(row*1000000+col,)).fetchone()
            if result is None:continue
            for record in fmt.iter_unpack(zlib.decompress(result[0])):
                if record in seen:continue
                seen.add(record)
                way,x,y,u,v,f,back,direction=record
                mx=(x+u)/2e6;my=(y+v)/2e6
                if math.hypot((mx-lat)*111132,(my-lon)*111320*math.cos(math.radians(lat)))>radius:continue
                distance=math.hypot((u-x)/1e6*111132,(v-y)/1e6*111320*math.cos(math.radians(lat)))
                known=bool((f if direction==1 else back if direction==-1 else f or back))
                label="known" if known else "unknown"
                counts[label]+=1;lengths[label]+=distance
                if known:ways[(way,f,back,direction)]+=distance
    print("RADIUS",radius,"segments",dict(counts),"length metres",dict(lengths),"examples",sorted(ways.items(),key=lambda i:-i[1])[:12])
