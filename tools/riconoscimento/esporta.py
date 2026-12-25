"""Scrive i pesi per l'app: convoluzioni con la normalizzazione incorporata, a 8 bit per canale.
Uso: python3 esporta.py modello.pt riconoscimento.bin"""
import struct,sys,numpy as np
from rete import *
def fondi(conv,bn):
    w=conv.weight.detach().clone()
    if bn is None: return w,conv.bias.detach().clone()
    k=bn.weight/torch.sqrt(bn.running_var+bn.eps); return w*k.view(-1,1,1,1),bn.bias-bn.running_mean*k
def strati(m):
    """Stesso ordine in cui li legge Net.kt."""
    def seq(s):
        l=[x for x in s.modules() if isinstance(x,(nn.Conv2d,nn.BatchNorm2d,nn.ReLU6))]; i=0
        while i<len(l):
            c=l[i]; bn=l[i+1] if i+1<len(l) and isinstance(l[i+1],nn.BatchNorm2d) else None; i+=2 if bn else 1
            act=i<len(l) and isinstance(l[i],nn.ReLU6); i+=act; yield c,bn,act
    yield from seq(m.f)
    yield from seq(m.l5); yield from seq(m.l4); yield from seq(m.l3); yield from seq(m.l2)
    for s in (m.ctx,m.m4,m.m3,m.m2,m.hc,m.hb): yield from seq(s)
@torch.no_grad()
def scrivi(m,path):
    m.eval(); L=list(strati(m))
    with open(path,'wb') as f:
        f.write(struct.pack('>ii',0x424F584D,len(L)))
        for c,bn,act in L:
            w,b=fondi(c,bn); o=w.shape[0]; v=w.reshape(o,-1).numpy(); s=np.maximum(np.abs(v).max(1)/127,1e-12)
            dw=c.groups>1
            f.write(struct.pack('>iibb??',c.in_channels,o,c.kernel_size[0],c.stride[0],dw,act)); f.write(s.astype('>f4').tobytes()); f.write(b.numpy().astype('>f4').tobytes())
            f.write(np.clip(np.round(v/s[:,None]),-127,127).astype(np.int8).tobytes())
    return len(L)
if __name__=='__main__':
    m=Rete(); m.load_state_dict(torch.load(sys.argv[1],weights_only=True)); print(scrivi(m,sys.argv[2]),'strati')
