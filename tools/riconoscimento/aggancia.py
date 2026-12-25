from val import *
def aggancia(im,d,rng=.09,sig=.045,lam=1.0,edge=.12):
    """sposta ogni lato sullo spigolo più netto lì vicino, preferendo quelli esterni vicini alla stima"""
    d=d.copy(); g=cv2.GaussianBlur(im,(0,0),.8).astype(np.float32); H,W=g.shape[:2]
    for v in d:
        if v[0]==2: continue
        x0,y0,x1,y1=v[2:]; w,h=x1-x0,y1-y0
        for s in range(4):
            vert=s%2==0; L=w if vert else h; r=max(2,rng*L); c=v[2+s]
            a,b=(y0+edge*h,y1-edge*h) if vert else (x0+edge*w,x1-edge*w)
            lo=int(np.floor(c-r)); hi=int(np.ceil(c+r)); lim=W if vert else H
            lo=max(1,lo); hi=min(lim-1,hi); a,b=int(max(0,a)),int(min(H if vert else W,b)+1)
            if hi-lo<3 or b-a<4: continue
            strip=g[a:b,lo-1:hi+1] if vert else g[lo-1:hi+1,a:b].transpose(1,0,2)
            df=strip[:,1:]-strip[:,:-1]                      # differenza tra pixel vicini, con segno
            m=np.abs(df.mean(0)).sum(1)                      # coerente lungo tutto il lato
            pos=np.arange(lo,lo+len(m)); p=m*np.exp(-lam*((pos-c)**2)/(2*(sig*L)**2+.5))
            j=int(p.argmax())
            if m[j]<8: continue
            o=0
            if 0<j<len(p)-1: q=p[j-1]-2*p[j]+p[j+1]; o=.5*(p[j-1]-p[j+1])/q if q<0 else 0
            v[2+s]=pos[j]+np.clip(o,-.5,.5)
    return d
if __name__=='__main__':
    m=Rete(); m.load_state_dict(torch.load('modello.pt',weights_only=True)); arrotonda(m)
    import val
    # prova() passa solo i rettangoli: tengo l'immagine corrente
    base=prep
    cur={}
    def prep2(im,side): cur['im']=im; return base(im,side)
    val.prep=prep2
    for rng,sig in((.06,.025),(.09,.045),(.09,.03),(.12,.06)):
        print(rng,sig,*[prova(m,te,0,lambda d:aggancia(cur['im'],d,rng,sig))[1]])
        print('   + allineato',prova(m,te,0,lambda d:allinea(aggancia(cur['im'],d,rng,sig)))[1])
    print('   allineato poi agganciato',prova(m,te,0,lambda d:aggancia(cur['im'],allinea(d),.06,.025))[1])
