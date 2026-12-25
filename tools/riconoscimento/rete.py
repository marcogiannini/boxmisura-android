import torch,torch.nn as nn,torch.nn.functional as F
from torchvision.models import mobilenet_v2
def cba(i,o,k=3,g=1): return nn.Sequential(nn.Conv2d(i,o,k,1,k//2,groups=g,bias=False),nn.BatchNorm2d(o),nn.ReLU6(inplace=True))
def ds(i,o): return nn.Sequential(cba(i,i,3,i),cba(i,o,1))
class Rete(nn.Module):
    """MobileNetV2 fino a 1/32, piramide leggera fino a 1/4, poi mappa delle classi e distanze dai lati."""
    def __init__(s,w=64,nc=3):
        super().__init__()
        s.f=mobilenet_v2(weights=None).features[:18]
        s.l5=cba(320,w,1); s.l4=cba(96,w,1); s.l3=cba(32,w,1); s.l2=cba(24,w,1)
        s.ctx=ds(w,w); s.m4=ds(w,w); s.m3=ds(w,w); s.m2=ds(w,w)
        s.hc=nn.Sequential(ds(w,w),nn.Conv2d(w,nc,1)); s.hb=nn.Sequential(ds(w,w),ds(w,w),nn.Conv2d(w,8,1))
        nn.init.constant_(s.hc[-1].bias,-4.6); nn.init.constant_(s.hb[-1].bias,1.6)
    def forward(s,x):
        c=[]
        for i,m in enumerate(s.f):
            x=m(x)
            if i in(3,6,13,17): c.append(x)
        up=lambda a:F.interpolate(a,scale_factor=2,mode='nearest')
        p=s.ctx(s.l5(c[3])); p=s.m4(up(p)+s.l4(c[2])); p=s.m3(up(p)+s.l3(c[1])); p=s.m2(up(p)+s.l2(c[0]))
        return s.hc(p), s.hb(p)   # logit delle classi; log delle distanze l,t,r,b in celle da 4 px
def carica_timm(m,path):
    from leggi_pesi import leggi; a=leggi(path)
    src=[(k,v) for k,v in a.items() if 'num_batches' not in k and not k.startswith(('classifier','conv_head','bn2'))]
    dst=[(k,v) for k,v in m.f.state_dict().items() if 'num_batches' not in k]
    assert len(src)==len(dst),(len(src),len(dst))
    sd=m.f.state_dict()
    for (ks,vs),(kd,vd) in zip(src,dst):
        assert vs.shape==vd.shape,(ks,kd,vs.shape,vd.shape); sd[kd]=vs
    m.f.load_state_dict(sd)
