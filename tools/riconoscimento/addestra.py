import pickle,random,time,sys,math,copy
from rete import *; from decod import *; from chiudi import chiudi
torch.set_num_threads(2); random.seed(1); np.random.seed(1); torch.manual_seed(1)
tr,spb,te,spbt,te2=pickle.load(open('dati3.pkl','rb')); S=448; B=8; EP=int(sys.argv[1])
def campione(it):
    _,im,b,tag=it; im=cv2.imdecode(im,1); h,w=im.shape[:2]
    if random.random()<.3: im=chiudi(im,b)
    s=math.exp(random.uniform(math.log(.42),math.log(1.15))); 
    if tag=='spb': s*=.85
    ax=math.exp(random.uniform(-.13,.13)); cx,cy=random.uniform(0,w),random.uniform(0,h)
    # riquadro casuale che copre soprattutto la foto
    def off(L,z): e=L*z-S; return random.uniform(min(0,e)-20,max(0,e)+20)
    fx=s*ax*(-1 if random.random()<.5 else 1); fy=s/ax; ox=off(w,abs(fx)); oy=off(h,fy)
    sh=random.gauss(0,.012); sv=random.gauss(0,.012)
    M=np.array([[fx,sh,(-ox if fx>0 else -ox+w*abs(fx))],[sv,fy,-oy]],np.float32)
    o=cv2.warpAffine(im,M,(S,S),flags=cv2.INTER_AREA if s<.7 else cv2.INTER_LINEAR,borderValue=(0,0,0)) if s>.6 else cv2.warpAffine(cv2.GaussianBlur(im,(0,0),.45/s),M,(S,S),flags=cv2.INTER_LINEAR)
    x=o.astype(np.float32)
    x=x*random.uniform(.6,1.35)+random.uniform(-25,25); x*=np.array([random.uniform(.88,1.12) for _ in range(3)],np.float32)
    if random.random()<.15: x=x.mean(2,keepdims=True).repeat(3,2)
    if random.random()<.25: x=cv2.GaussianBlur(x,(0,0),random.uniform(.4,1.3))
    if random.random()<.3: x+=np.random.normal(0,random.uniform(2,9),x.shape).astype(np.float32)
    x=(np.clip(x,0,255)[:,:,::-1]/255-MEAN)/STD
    if len(b):
        p=np.stack([b[:,[1,2]],b[:,[3,2]],b[:,[3,4]],b[:,[1,4]]],1)@M[:,:2].T+M[:,2]; q=np.concatenate([b[:,:1],p.min(1),p.max(1)],1)
    else: q=np.zeros((0,5),np.float32)
    G=S//4; hm=np.zeros((3,G,G),np.float32); wt=np.ones((3,G,G),np.float32); bx=np.zeros((8,G,G),np.float32); bm=np.zeros((2,G,G),np.float32)
    if tag=='spb': wt[2]=0
    for c,x0,y0,x1,y1 in q:
        if c<0: a=np.clip(np.array([x0,y0,x1,y1])/4,0,G).astype(int); wt[:2,a[1]:a[3]+1,a[0]:a[2]+1]=0
    for c,x0,y0,x1,y1 in sorted(map(tuple,q),key=lambda r:-(r[3]-r[1])*(r[4]-r[2])):
        if c<0: continue
        c=int(c); vx=max(0,min(S,x1)-max(0,x0))/max(x1-x0,1e-3); vy=max(0,min(S,y1)-max(0,y0))/max(y1-y0,1e-3); cx,cy=(x0+x1)/8,(y0+y1)/8; bw,bh=(x1-x0)/4,(y1-y0)/4
        ix,iy=int(cx),int(cy)
        if not(0<=cx<G and 0<=cy<G) or min(bw,bh)<1.2 or vx*vy<.55:
            a=np.clip([x0/4,y0/4,x1/4+1,y1/4+1],0,G).astype(int); wt[c,a[1]:a[3],a[0]:a[2]]*=.0 if vx*vy>0 else 1; continue
        sx,sy=max(.6,bw*.13),max(.6,bh*.13); yy,xx=np.ogrid[:G,:G]; g=np.exp(-((xx-ix)**2/(2*sx*sx)+(yy-iy)**2/(2*sy*sy))).astype(np.float32); hm[c]=np.maximum(hm[c],g)
        k=1 if c==2 else 0; rx,ry=int(min(2,bw*.2)),int(min(2,bh*.2))
        for yy in range(max(0,iy-ry),min(G,iy+ry+1)):
            for xx in range(max(0,ix-rx),min(G,ix+rx+1)):
                bx[k*4:k*4+4,yy,xx]=(xx+.5-x0/4,yy+.5-y0/4,x1/4-xx-.5,y1/4-yy-.5); bm[k,yy,xx]=1 if min(bx[k*4:k*4+4,yy,xx])>.1 else 0
        wt[c,iy,ix]=1
    return x.transpose(2,0,1).copy(),hm,wt,bx,bm
class DS(torch.utils.data.Dataset):
    def __init__(s,l): s.l=l
    def __len__(s): return len(s.l)
    def __getitem__(s,i): return campione(s.l[i])
def loss(hc,hb,hm,wt,bx,bm):
    p=torch.sigmoid(hc).clamp(1e-4,1-1e-4); pos=(hm>.999).float()*wt; n=pos.sum().clamp(min=1); cw=torch.tensor([1.,3.,2.]).view(1,3,1,1)
    lh=-(cw*pos*(1-p)**2*p.log()+(1-pos)*wt*(1-hm)**4*p**2*(1-p).log()).sum()/n; lb=0
    for k in(0,1):
        m=bm[:,k]>0
        if m.any():
            a=hb[:,k*4:k*4+4].permute(0,2,3,1)[m].clamp(-4,6); e=a.exp(); g=bx[:,k*4:k*4+4].permute(0,2,3,1)[m]
            iw=torch.minimum(e[:,0],g[:,0])+torch.minimum(e[:,2],g[:,2]); ih=torch.minimum(e[:,1],g[:,1])+torch.minimum(e[:,3],g[:,3]); i=iw*ih
            u=(e[:,0]+e[:,2])*(e[:,1]+e[:,3])+(g[:,0]+g[:,2])*(g[:,1]+g[:,3])-i
            cw=torch.maximum(e[:,0],g[:,0])+torch.maximum(e[:,2],g[:,2]); ch=torch.maximum(e[:,1],g[:,1])+torch.maximum(e[:,3],g[:,3]); c=cw*ch
            size=torch.stack([g[:,0]+g[:,2],g[:,1]+g[:,3]]*2,1)
            lb=lb+(1-i/u+(c-u)/c).mean()*2+((e-g).abs()/size).mean()*4
    return lh+lb,lh
if __name__=='__main__':
    m=Rete(); m.load_state_dict(torch.load('modello.pt',weights_only=True)); m=m.to(memory_format=torch.channels_last); ema=copy.deepcopy(m).eval()
    fp=[p for n,p in m.named_parameters() if n.startswith('f.')]; hp=[p for n,p in m.named_parameters() if not n.startswith('f.')]
    opt=torch.optim.AdamW([dict(params=fp,lr=4e-4),dict(params=hp,lr=1.3e-3)],weight_decay=1e-2)
    rari=[x for x in tr if ((x[2][:,0]==1)|(x[2][:,0]==2)).any()]; porte=[x for x in spb if (x[2][:,0]==1).any()]
    # Porte e balconi sono pochi: le foto che li contengono si vedono più spesso.
    epoca=lambda:tr+random.choices(rari,k=len(tr))+random.sample(porte,150)+random.sample(spb,70); N=len(epoca())//B; tot=N*EP
    sch=torch.optim.lr_scheduler.LambdaLR(opt,lambda i:min(1,(i+1)/150)*(.03+.97*.5*(1+math.cos(math.pi*min(1,i/tot))))); it=0
    import os
    ep0=0
    if os.path.exists('ck3.pt'):
        k=torch.load('ck3.pt',weights_only=True); m.load_state_dict(k['m']); ema.load_state_dict(k['e']); opt.load_state_dict(k['o']); sch.load_state_dict(k['s']); ep0=k['ep']+1; it=k['it']; random.seed(ep0)
    for ep in range(ep0,EP):
        m.train(); t=time.time(); sl=sh=0; l=epoca(); random.shuffle(l)
        for b in torch.utils.data.DataLoader(DS(l),B,drop_last=True,num_workers=1,prefetch_factor=4,worker_init_fn=lambda i,e=ep:(random.seed(e*7+1),np.random.seed(e*7+1),cv2.setNumThreads(1))):
            with torch.autocast('cpu',torch.bfloat16): hc,hb=m(b[0].to(memory_format=torch.channels_last))
            L,lh=loss(hc.float(),hb.float(),*b[1:]); opt.zero_grad(); L.backward(); torch.nn.utils.clip_grad_norm_(m.parameters(),10); opt.step(); sch.step(); it+=1; sl+=L.item(); sh+=lh.item()
            d=min(.998,(1+it)/(10+it))
            with torch.no_grad():
                for a,c in zip(ema.state_dict().values(),m.state_dict().values()):
                    if a.dtype.is_floating_point: a.mul_(d).add_(c,alpha=1-d)
                    else: a.copy_(c)
        print(ep,f'{sl/N:.3f} {sh/N:.3f} {time.time()-t:.0f}s',end=' ',flush=True)
        if ep%4==3 or ep==EP-1: print(valuta(ema,te,768),'PROVA2',valuta(ema,te2,768),end='')
        print(flush=True); torch.save(ema.state_dict(),'modello3.pt'); torch.save(dict(m=m.state_dict(),e=ema.state_dict(),o=opt.state_dict(),s=sch.state_dict(),ep=ep,it=it),'ck.tmp'); os.replace('ck.tmp','ck3.pt')
