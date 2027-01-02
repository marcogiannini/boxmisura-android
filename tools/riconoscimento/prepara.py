# Riduce le foto a 1024 px, unifica le classi: 0 finestra, 1 porta, 2 balcone, -1 zona da ignorare.
from dati import *
import pickle
def iou1(a0,a1,b0,b1): return max(0,min(a1,b1)-max(a0,b0))/max(1e-9,min(a1-a0,b1-b0))
def unisci(b,W,H):
    o=[]; win=[x[1:] for x in b if x[0]=='window']; bl=[list(x[1:]) for x in b if x[0]=='blind']
    for n,*r in b:
        if n in('window','door','balcony'): o.append(({'window':0,'door':1,'balcony':2}[n],*r))
        if n=='shop': o.append((-1,*r))
    # Due ante chiuse affiancate sono una finestra sola.
    i=0
    while i<len(bl):
        for j in range(i+1,len(bl)):
            a,c=bl[i],bl[j]
            gap=max(a[0],c[0])-min(a[2],c[2]); ww=min(a[2]-a[0],c[2]-c[0])
            if -0.3*ww<gap<0.25*ww and iou1(a[1],a[3],c[1],c[3])>.85 and not any(iou1(w[1],w[3],a[1],a[3])>.5 and w[0]<max(a[0],c[0])+.4*ww and w[2]>min(a[2],c[2])-.4*ww for w in win):
                bl[i]=[min(a[0],c[0]),min(a[1],c[1]),max(a[2],c[2]),max(a[3],c[3])]; bl.pop(j); i=-1; break
        i+=1
    for r in bl:
        w=r[2]-r[0]
        vicino=any(iou1(q[1],q[3],r[1],r[3])>.4 and q[0]<r[2]+.4*w and q[2]>r[0]-.4*w for q in win)
        if not vicino:
            ar=(w*W)/((r[3]-r[1])*H)
            o.append((0 if ar>.33 else -1,*r))
    return o
def go(items,f,tag):
    out=[]
    for j,b in items:
        im=cv2.imread(j); H,W=im.shape[:2]; k=1024/max(H,W)
        b=f(b,W,H)
        if k<1: im=cv2.resize(im,None,fx=k,fy=k,interpolation=cv2.INTER_AREA)
        h,w=im.shape[:2]; a=np.array([[c,x0*w,y0*h,x1*w,y1*h] for c,x0,y0,x1,y1 in b],np.float32).reshape(-1,5)
        out.append((os.path.basename(j),cv2.imencode('.jpg',im,[cv2.IMWRITE_JPEG_QUALITY,95])[1],a,tag))
    return out
if __name__=='__main__':
    M={0:0,5:1,2:1,3:None,1:None,4:None}
    def fs(b,W,H): return [(M[c],*r) for c,*r in b if M.get(c) is not None]
    c=go(cmp(),unisci,'cmp'); te=[x for i,x in enumerate(c) if i%19 in(3,9,15)]; tr=[x for i,x in enumerate(c) if i%19 not in(3,9,15)]
    a,b=go(spb('train'),fs,'spb'),go(spb('test'),fs,'spb')
    pickle.dump((tr,a,te,b),open('dati.pkl','wb')); print(len(tr),len(a),len(te),len(b))
    for n,d in(('cmp train',tr),('cmp test',te),('spb',a)): print(n,{k:int(sum((x[2][:,0]==k).sum() for x in d)) for k in(-1,0,1,2)})
