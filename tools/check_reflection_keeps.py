"""TEMPORARY, perf-lab branch only: prints what the release DEX holds, by package. Never merged."""
import collections, re, struct, sys, zipfile
apk = sys.argv[2]
z = zipfile.ZipFile(apk)
for i in sorted(z.infolist(), key=lambda i: -i.compress_size)[:30]:
    print("ENTRY", i.compress_size, i.file_size, i.filename)
print("APK entries total", sum(i.compress_size for i in z.infolist()))
names = {}
for l in open("app/build/outputs/mapping/release/mapping.txt", encoding="utf8"):
    m = re.match(r"^(\S+) -> (\S+):$", l)
    if m: names["L" + m.group(2).replace(".", "/") + ";"] = m.group(1)
for n in z.namelist():
    if not n.endswith(".dex"): continue
    d = z.read(n)
    u = lambda o: struct.unpack_from("<I", d, o)[0]
    sn, so, tn, to, pn, po, fn, fo, mn, mo, cn, co = struct.unpack_from("<12I", d, 56)
    def uleb(o):
        r = s = 0
        while 1:
            b = d[o]; o += 1; r |= (b & 127) << s; s += 7
            if b < 128: return r, o
    def string(i):
        o = u(so + 4 * i); _, o = uleb(o); return d[o:d.index(0, o)].decode("utf8", "replace")
    P = [collections.Counter() for _ in range(5)]; B = []; seen = set()
    for i in range(cn):
        o = co + 32 * i; c = u(o); dat = u(o + 24); size = 0
        if dat:
            c4 = []; p = dat
            for _ in range(4):
                v, p = uleb(p); c4.append(v)
            for _ in range(c4[0] + c4[1]):
                _, p = uleb(p); _, p = uleb(p)
            for _ in range(c4[2] + c4[3]):
                _, p = uleb(p); _, p = uleb(p); q, p = uleb(p)
                if q and q not in seen: seen.add(q); size += 16 + 2 * u(q + 12)
        name = string(u(to + 4 * c)); name = names.get(name, name); B.append((size, name))
        for k in (2, 3, 4): P[k][".".join(name.split(".")[:k])] += size
    print("DEX", n, len(d), "classes", cn)
    for k, top in ((2, 25), (3, 45), (4, 60)):
        for name, s in P[k].most_common(top): print("PKG%d" % k, s, name)
    for s, name in sorted(B, reverse=True)[:60]: print("CLASS", s, name)
