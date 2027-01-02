# Aggiunge CMP extended ai dati: via le foto degli edifici di prova, una parte tenuta per la seconda prova.
from estese import *
import itertools,collections
tr,spb_,te,spbt=pickle.load(open('dati.pkl','rb'))
E=sorted(glob.glob(X+'inputs/cmp_x*.jpg')); ext=go([(j,allunga(rett(j.replace('inputs','targets')[:-3]+'png'),.26)) for j in E],unisci,'cmp')
S=cv2.SIFT_create(700); M_=cv2.BFMatcher()
def ds(j):
    g=cv2.imdecode(j,0); k=640/max(g.shape); g=cv2.resize(g,None,fx=k,fy=k,interpolation=cv2.INTER_AREA); k,d=S.detectAndCompute(g,None); return np.array([q.pt for q in k],np.float32),d
def uguali(a,b):
    m=[p[0] for p in M_.knnMatch(a[1],b[1],k=2) if len(p)==2 and p[0].distance<.72*p[1].distance]
    if len(m)<14: return 0
    _,i=cv2.findHomography(a[0][[x.queryIdx for x in m]],b[0][[x.trainIdx for x in m]],cv2.RANSAC,6); return 0 if i is None else int(i.sum())
D=[ds(x[1]) for x in ext]; T=[ds(x[1]) for x in te]; R=[ds(x[1]) for x in tr]
via={i for i in range(len(ext)) if any(uguali(D[i],t)>=18 for t in T)}; print('stesso edificio della prova:',len(via))
g=list(range(len(ext)))
def rad(i):
    while g[i]!=i: i=g[i]
    return i
for i in range(len(ext)):
    for j in range(i+1,min(i+25,len(ext))):
        if uguali(D[i],D[j])>=18: g[rad(i)]=rad(j)
grp=collections.defaultdict(list)
for i in range(len(ext)):
    if i not in via: grp[rad(i)].append(i)
import random; random.seed(3); k=sorted(grp); random.shuffle(k); te2=[]
for q in k:
    if len(te2)>=30: break
    if any(uguali(D[i],r)>=18 for i in grp[q] for r in R): continue   # edificio già visto nell'addestramento
    te2+=grp[q]
ad=[ext[i] for i in range(len(ext)) if i not in via and i not in te2]; t2=[ext[i] for i in te2]
pickle.dump((tr+ad,spb_,te,spbt,t2),open('dati3.pkl','wb'))
for n,d in(('addestramento prima',tr),('ora',tr+ad),('prova 1',te),('prova 2',t2)): print(n,len(d),{k:int(sum((x[2][:,0]==k).sum() for x in d)) for k in(-1,0,1,2)})
print([x[0] for x in t2])
