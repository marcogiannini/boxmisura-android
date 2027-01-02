# Facciate «extended» di CMP: le annotazioni sono maschere, qui diventano rettangoli.
from prepara import *
from PIL import Image
from scipy import ndimage as nd
X='/home/claude/dati3/alberi/yuri5712_archichrome/CMP_facade_DB_base/extended_'
L={3:'window',4:'door',7:'balcony',8:'blind',12:'shop'}   # PNG: indice di label_names.txt
def rett(png,nomi=L):
    a=np.array(Image.open(png)); H,W=a.shape; o=[]
    for v,n in nomi.items():
        l,k=nd.label(a==v)
        for s in nd.find_objects(l):
            y,x=s; h,w=y.stop-y.start,x.stop-x.start
            if min(h,w)<.008*max(H,W) or h*w<1e-4*H*W: continue
            o.append((n,x.start/W,y.start/H,x.stop/W,y.stop/H))
    return o
def allunga(r,q):
    """Il balcone copre la parte bassa della finestra: la si prolunga della quota misurata sulle facciate con annotazioni complete."""
    bal=[x[1:] for x in r if x[0]=='balcony']; o=[]
    for n,a,b,c,d in r:
        if n in('window','door','blind'):
            for p in bal:
                if abs(p[1]-d)<.006 and min(c,p[2])-max(a,p[0])>.6*(c-a): d=min(1,d+q*(p[3]-p[1])); break
        o.append((n,a,b,c,d))
    return o
