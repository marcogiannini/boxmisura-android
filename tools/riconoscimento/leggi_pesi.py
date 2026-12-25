# Lettore ristretto del vecchio formato: ammette solo i tipi dei tensori, tutto il resto è rifiutato.
import pickle,collections,numpy as np,torch
class St:
    def __init__(s,n): s.n=n
def rebuild(st,off,size,stride,*a): return ('T',st,off,tuple(size),tuple(stride))
OK={('collections','OrderedDict'):collections.OrderedDict,('torch._utils','_rebuild_tensor_v2'):rebuild,
    ('torch','FloatStorage'):('f4',),('torch','LongStorage'):('i8',)}
class U(pickle.Unpickler):
    def find_class(s,m,n):
        if (m,n) not in OK: raise pickle.UnpicklingError(f'rifiutato {m}.{n}')
        return OK[(m,n)]
    def persistent_load(s,p):
        _,t,key,_,num,*_=p; return s.st.setdefault(key,{'t':t[0],'n':num})
def leggi(path):
    with open(path,'rb') as f:
        for _ in range(3): u=U(f); u.st={}; u.load()
        u=U(f); u.st={}; d=u.load(); keys=(lambda k:(setattr(k,'st',{}),k.load())[1])(U(f))
        for k in keys:
            n=int(np.frombuffer(f.read(8),'<i8')[0]); s=u.st[k]; s['d']=np.frombuffer(f.read(n*int(s['t'][1])),'<'+s['t'])
    o={}
    for k,(_,s,off,size,stride) in d.items():
        a=np.lib.stride_tricks.as_strided(s['d'][off:],size,[x*s['d'].itemsize for x in stride]) if size else s['d'][off]
        o[k]=torch.from_numpy(np.array(a))
    return o
