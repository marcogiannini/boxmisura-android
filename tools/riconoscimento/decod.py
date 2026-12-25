import numpy as np,torch,cv2
MEAN=np.array([.485,.456,.406],np.float32); STD=np.array([.229,.224,.225],np.float32)
def prep(im,side):
    h,w=im.shape[:2]; k=side/max(h,w); im=cv2.resize(im,(max(32,round(w*k)),max(32,round(h*k))),interpolation=cv2.INTER_AREA if k<1 else cv2.INTER_LINEAR)
    H,W=[(v+31)//32*32 for v in im.shape[:2]]; p=np.zeros((H,W,3),np.uint8); p[:im.shape[0],:im.shape[1]]=im
    x=(p[:,:,::-1].astype(np.float32)/255-MEAN)/STD; return torch.from_numpy(x.transpose(2,0,1).copy())[None],k
def iou(a,b):
    x0=np.maximum(a[0],b[:,0]);y0=np.maximum(a[1],b[:,1]);x1=np.minimum(a[2],b[:,2]);y1=np.minimum(a[3],b[:,3])
    i=np.clip(x1-x0,0,None)*np.clip(y1-y0,0,None); return i/((a[2]-a[0])*(a[3]-a[1])+(b[:,2]-b[:,0])*(b[:,3]-b[:,1])-i+1e-9)
def decode(hc,hb,k,thr=.05):
    """massimi locali della mappa -> [classe, punteggio, x0,y0,x1,y1] nelle unità della foto"""
    p=torch.sigmoid(hc[0]); mx=torch.nn.functional.max_pool2d(p[None],3,1,1)[0]; p=(p*(p==mx)).numpy(); b=hb[0].clamp(-4,6).exp().numpy(); o=[]
    for c in range(3):
        ys,xs=np.where(p[c]>thr); g=4 if c==2 else 0
        for y,x in zip(ys,xs):
            l,t,r,d=b[g:g+4,y,x]; o.append((c,p[c,y,x],(x+.5-l)*4/k,(y+.5-t)*4/k,(x+.5+r)*4/k,(y+.5+d)*4/k))
    o=np.array(sorted(o,key=lambda v:-v[1]),np.float32).reshape(-1,6)
    keep=[]
    for i,v in enumerate(o):
        g=[j for j in keep if (o[j,0]==2)==(v[0]==2)]
        if not g or iou(v[2:],o[g,2:]).max()<.45: keep.append(i)
    return o[keep]
def valuta(m,data,side,classi=(0,1,2),soglia=.5):
    res={c:[] for c in classi}; n={c:0 for c in classi}; err=[]
    m.eval()
    with torch.no_grad():
        for _,im,gt,_ in data:
            x,k=prep(cv2.imdecode(im,1),side); hc,hb=m(x); d=decode(hc.float(),hb.float(),k); ig=gt[gt[:,0]==-1,1:]
            for c in classi:
                g=gt[gt[:,0]==c,1:]; n[c]+=len(g); used=np.zeros(len(g),bool)
                for v in d[d[:,0]==c]:
                    if len(g):
                        q=iou(v[2:],g)*~used; j=q.argmax()
                        if q[j]>=soglia:
                            used[j]=1; res[c].append((v[1],1))
                            if v[1]>.35: s=np.array([g[j,2]-g[j,0],g[j,3]-g[j,1]]*2); err.append(np.abs(v[2:]-g[j])/s)
                            continue
                    cx,cy=(v[2]+v[4])/2,(v[3]+v[5])/2
                    if any(a<=cx<=e and b<=cy<=f for a,b,e,f in ig): continue
                    res[c].append((v[1],0))
    out={}
    for c in classi:
        r=np.array(sorted(res[c],reverse=True)).reshape(-1,2); tp=r[:,1].cumsum(); rc=tp/max(1,n[c]); pr=tp/np.arange(1,len(r)+1); pm=np.maximum.accumulate(pr[::-1])[::-1] if len(pr) else pr
        ap=float(np.sum(np.diff(np.concatenate([[0],rc]))*pm)) if len(pr) else 0
        f=2*pr*rc/(pr+rc+1e-9) if len(pr) else np.zeros(1); i=int(f.argmax())
        out[c]=dict(ap=round(ap,3),P=round(float(pr[i]),3),R=round(float(rc[i]),3),thr=round(float(r[i,0]),2)) if len(r) else dict(ap=0)
    return out, (round(float(np.median(err)),4) if err else None)
