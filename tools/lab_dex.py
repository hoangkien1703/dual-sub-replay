import struct,sys,collections,zlib
d=open(sys.argv[1],'rb').read()
u=lambda o:struct.unpack_from('<I',d,o)[0]
sn,so,tn,to,pn,po,fn,fo,mn,mo,cn,co=struct.unpack_from('<12I',d,56)
def uleb(o):
    r=s=0
    while 1:
        b=d[o];o+=1;r|=(b&127)<<s;s+=7
        if b<128:return r,o
S=[]
for i in range(sn):
    o=u(so+4*i);n,o=uleb(o);e=d.index(0,o);S.append(d[o:e])
print('strings',sn,sum(map(len,S)),'types',tn,'protos',pn,'fields',fn,'methods',mn,'classes',cn)
print('nonascii-ish strings bytes',sum(len(x) for x in S if any(c>127 for c in x)))
T=[S[u(to+4*i)].decode('utf8','replace') for i in range(tn)]
P=collections.Counter();B=[];seen=set();tot=0
for i in range(cn):
    o=co+32*i;cls,acc,sup,itf,src,ann,dat,sta=struct.unpack_from('<8I',d,o);z=0
    if dat:
        p=dat;c=[]
        for _ in range(4):
            v,p=uleb(p);c.append(v)
        for _ in range(c[0]+c[1]):
            _,p=uleb(p);_,p=uleb(p)
        for _ in range(c[2]+c[3]):
            _,p=uleb(p);_,p=uleb(p);q,p=uleb(p)
            if q and q not in seen:
                seen.add(q);z+=16+2*u(q+12)
    n=T[cls];B.append((z,n));tot+=z;P['/'.join(n.split('/')[:4 if 'kienhoang' in n else 3]) if '/' in n else '(root)']+=z
print('code',tot);print(P.most_common(25));print(sorted(B,reverse=True)[:25])
print('map'); o=u(52);n=u(o)
for i in range(n):
    t,_,s,of=struct.unpack_from('<HHII',d,o+4+12*i);print(hex(t),s,of,end='; ')
print();print(sorted(S,key=len,reverse=True)[:1][0][:200], [len(x) for x in sorted(S,key=len,reverse=True)[:12]])
