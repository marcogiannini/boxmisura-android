from esporta import *
@torch.no_grad()
def arrotonda(m):
    m.eval()
    for c,bn,act in strati(m):
        w,b=fondi(c,bn); o=w.shape[0]; v=w.reshape(o,-1); s=(v.abs().max(1).values/127).clamp(min=1e-12)[:,None]; q=((v/s).round()*s).view_as(w)
        if bn is None: c.weight.copy_(q)
        else:
            k=bn.weight/torch.sqrt(bn.running_var+bn.eps); k=torch.where(k.abs()<1e-9,torch.ones_like(k)*1e-9,k); c.weight.copy_(q/k.view(-1,1,1,1))
    return m
