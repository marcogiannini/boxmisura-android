# Aumento dei dati: chiude persiane e tapparelle sulle finestre delle foto.
import numpy as np,cv2,random
COL=[(60,80,45),(50,70,90),(45,60,100),(150,150,150),(205,205,200),(170,190,205),(110,115,110),(70,95,70),(40,45,50),(190,200,215)]  # BGR
def chiudi(im,b):
    w=b[b[:,0]==0]; bal=b[b[:,0]==2]
    if not len(w): return im
    im=im.copy(); H,W=im.shape[:2]; rol=random.random()<.5; col=np.array(random.choice(COL),np.float32)+np.random.normal(0,12,3); q=random.choice([.3,.6,1.]); gap=random.uniform(.018,.05); cont=random.uniform(.12,.45); fon=random.uniform(.0,.06)
    for _,x0,y0,x1,y1 in w:
        if random.random()>q: continue
        y1b=y1
        for p in bal:
            if p[1]>y0 and p[1]<y1b and min(x1,p[3])-max(x0,p[1+0])>0 and p[2]>y0+.3*(y1-y0) and p[2]<y1b and min(x1,p[3])-max(x0,p[1])>.3*(x1-x0): y1b=p[2]
        a,c,d,e=[int(round(v)) for v in(max(0,x0),max(0,y0),min(W,x1),min(H,y1b))]
        if d-a<5 or e-c<8: continue
        hh,ww=e-c,d-a; yy=(np.arange(hh)+.5)/max(1,y1-y0); xx=(np.arange(ww)+.5)/ww
        g=gap*(.55 if rol else 1); t=(yy/g)%1; r=1-cont*(t>.7)+.12*cont*(t<.25)
        k=np.repeat(r[:,None],ww,1).astype(np.float32)
        if rol:
            f=random.choice([1.,1.,random.uniform(.25,.9)]); n=int(hh*f)
        else:
            n=hh; lv=2 if ww/hh<.95 else 4; u=(xx*lv)%1; bord=(u<.13)|(u>.87); k[:,bord]=1.02; k[yy<.045]=1.02; k[yy>yy.max()-.045]=1.02; k[:,np.minimum(u,1-u)*ww/lv<max(.8,.025*ww)]=.5
        lum=cv2.GaussianBlur(im[c:e,a:d].astype(np.float32).mean(2),(0,0),max(1,.35*ww)); lum=lum/max(20,lum.mean())
        new=col*random.uniform(.9,1.1)*k[...,None]*(.75+.25*lum[...,None])+np.random.normal(0,5,(hh,ww,1))
        al=np.ones((hh,ww,1),np.float32); al[n:]=0
        if n<hh and n>0: new[max(0,n-2):n]*=.6
        m=new*al+im[c:e,a:d]*(1-al); m[:max(1,int(hh*.03))]*=.6    # ombra dell'architrave
        im[c:e,a:d]=np.clip(m,0,255).astype(np.uint8)
    return cv2.GaussianBlur(im,(0,0),.5)
