import pickle,sys; from quant import *; from decod import *
torch.set_num_threads(2)
if __name__=='__main__': tr,_,te,spt=pickle.load(open('dati.pkl','rb'))
def allinea(d,tol=.35,sim=.18):
    """porta sulla mediana i lati di finestre e porte simili e allineate"""
    d=d.copy(); o=d.copy()
    for (a,b),(p,q) in(((3,5),(2,4)),((2,4),(3,5))):   # (alto,basso) per file; (sinistra,destra) per colonne
        for i in range(len(o)):
            s=o[i,b]-o[i,a]
            m=(o[:,0]==o[i,0])&(np.abs(o[:,a]-o[i,a])<sim*s)&(np.abs(o[:,b]-o[i,b])<sim*s)
            if m.sum()>=3: d[i,a]=np.median(o[m,a]); d[i,b]=np.median(o[m,b])
    return d
def prova(m,data,side,f=None,thr=.35,classi=(0,1,2)):
    e=[];ew=[];n={c:[0,0,0] for c in classi}; area=[]
    with torch.no_grad():
        for _,im,gt,_ in data:
            im=cv2.imdecode(im,1); h,w=im.shape[:2]; sd=side if side else min(1280,round((768*640*max(h,w)/min(h,w))**.5))
            x,k=prep(im,sd); a,b=m(x); d=decode(a,b,k); d=d[d[:,1]>=thr]; d=f(d) if f and len(d) else d
            ig=gt[gt[:,0]==-1,1:]; g0=0;g1=0
            for c in classi:
                g=gt[gt[:,0]==c,1:]; u=np.zeros(len(g),bool); n[c][2]+=len(g)
                for v in d[d[:,0]==c]:
                    if len(g):
                        q=iou(v[2:],g)*~u; j=q.argmax()
                        if q[j]>=.5:
                            u[j]=1; n[c][0]+=1
                            W,H=g[j,2]-g[j,0],g[j,3]-g[j,1]; e.append(np.abs(v[2:]-g[j])/[W,H,W,H]); ew.append([(v[4]-v[2])/W-1,(v[5]-v[3])/H-1]); continue
                    cx,cy=(v[2]+v[4])/2,(v[3]+v[5])/2
                    if not any(a<=cx<=e_ and b<=cy<=f_ for a,b,e_,f_ in ig): n[c][1]+=1
            A=lambda r:((r[:,-2]-r[:,-4])*(r[:,-1]-r[:,-3])).sum()
            if len(d): area.append(A(d[d[:,0]<2])/max(1,A(gt[(gt[:,0]>=0)&(gt[:,0]<2)]))-1)
    ew=np.array(ew); r={c:f'P{t/(t+fp+1e-9):.2f} R{t/max(1,k):.2f}' for c,(t,fp,k) in n.items()}
    return r,f'lato {np.median(e):.4f} larg med|e| {np.median(np.abs(ew[:,0])):.3f} bias {np.median(ew[:,0]):+.3f} alt {np.median(np.abs(ew[:,1])):.3f} bias {np.median(ew[:,1]):+.3f} area apert. med|e| {np.median(np.abs(area)):.3f}'
if __name__=='__main__':
    m=Rete(); m.load_state_dict(torch.load('modello.pt',weights_only=True)); m.eval()
    print('esatto 768',*prova(m,te,768)); arrotonda(m); print('8bit 768',*prova(m,te,768)); print('8bit area',*prova(m,te,0)); print('8bit 960',*prova(m,te,960))
    print('allineato',*prova(m,te,0,allinea)); print('soglia .45',*prova(m,te,0,thr=.45)); print('SPB test',*prova(m,spt,0,classi=(0,1)))
