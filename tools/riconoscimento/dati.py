import glob,re,os,cv2,numpy as np
C='/home/claude/thunderwisking/cmp_facade_toolf4instancesegmentation/base'
U='/home/claude/urban-research-lab/building-facades-advertising-dataset/FacadeDatasetConverted'
def cmp():
    out=[]
    for x in sorted(glob.glob(C+'/cmp_b*.xml')):
        s=open(x).read(); j=x[:-3]+'jpg'; b=[]
        for o in re.findall(r'<object>(.*?)</object>',s,re.S):
            n=re.search(r'<labelname>\s*(\S+)',o).group(1)
            xs=[float(v) for v in re.findall(r'<x>\s*([\d.eE+-]+)',o)]; ys=[float(v) for v in re.findall(r'<y>\s*([\d.eE+-]+)',o)]
            # nel formato CMP x è la riga e y la colonna, da 0 a 1
            b.append((n,min(ys),min(xs),max(ys),max(xs)))
        out.append((j,b))
    return out
def spb(split):
    out=[]
    for t in sorted(glob.glob(f'{U}/labels/{split}/*.txt')):
        j=t.replace('/labels/','/images/')[:-3]+'jpg'
        if not os.path.exists(j): continue
        b=[]
        for l in open(t):
            v=l.split()
            if len(v)<5: continue
            c=int(v[0]); x,y,w,h=map(float,v[1:5]); b.append((c,x-w/2,y-h/2,x+w/2,y+h/2))
        out.append((j,b))
    return out
