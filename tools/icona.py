"""L'icona di BoxMisura: python3 tools/icona.py (serve cairosvg)."""
import cairosvg,math
O,D,T,W,K='#FF8A1F','#C2410C','#FFB061','#FFFFFF','#16181D'
c=math.cos(math.radians(30)); A,H=24.2,24.6; CX,TY=55.2,25.2   # vertice alto in (CX,TY)
def L(u,v): return CX-A*c+u*A*c, TY+A*.5+u*A*.5+v*H
def R(u,v): return CX+u*A*c, TY+A-u*A*.5+v*H
def S(u,v): return CX+(u-v)*A*c, TY+(u+v)*A*.5     # faccia superiore
def rc(F,a,b,e,d): return [F(a,b),F(e,b),F(e,d),F(a,d)]
def path(p): return 'M'+'L'.join(f'{x:.2f},{y:.2f}' for x,y in p)+'Z'
parts=[(O,path(rc(L,0,0,1,1))),(D,path(rc(R,0,0,1,1))),(T,path(rc(S,0,0,1,1))),
 # il nastro passa sul coperchio e scende sul fianco
 ('#FFE3C2',path(rc(S,0,.38,1,.62))),('#FFE3C2',path([R(1-.62,0),R(1-.38,0),R(1-.38,.3),R(1-.62,.3)])),
 (K,''.join(path(rc(L,u,v,u+.27,v+.27)) for u,v in((.15,.14),(.58,.14),(.15,.54)))+path(rc(L,.58,.54,.85,1)))]
g=6.9; p,q=L(0,1),L(1,1); p,q=(p[0],p[1]+g),(q[0],q[1]+g)
def tk(x,y,r=3.6): return f'M{x-r*.35:.2f},{y+r:.2f}L{x+r*.35:.2f},{y-r:.2f}'
line=f'M{p[0]:.2f},{p[1]:.2f}L{q[0]:.2f},{q[1]:.2f}'+tk(*p)+tk(*q)
def body(): return ''.join(f'<path fill="{a}" d="{b}"/>' for a,b in parts)+f'<path fill="none" stroke="{W}" stroke-width="2.9" stroke-linecap="round" d="{line}"/>'
def svg(vb='18 18 72 72',bg='#1C1F25',rx=0): 
    x,y,w,h=map(float,vb.split()); return f'<svg xmlns="http://www.w3.org/2000/svg" viewBox="{vb}" width="512" height="512"><rect x="{x}" y="{y}" width="{w}" height="{h}" rx="{rx}" fill="{bg}"/>{body()}</svg>'
if __name__=='__main__':
    # Crea l'icona di Android (con la versione monocromatica) e quella per il Play Store.
    R='app/src/main/res/'
    def vec(note,b,extra='android:viewportWidth="108" android:viewportHeight="108"'): return f'''<?xml version="1.0" encoding="utf-8"?>
<!-- {note} Creata da tools/icona.py. -->
<vector xmlns:android="http://schemas.android.com/apk/res/android"
    android:width="108dp" android:height="108dp" {extra}>
{b}</vector>
'''
    st=lambda col:f'    <path android:strokeColor="{col}" android:strokeWidth="2.9" android:strokeLineCap="round" android:pathData="{line}" />\n'
    col=''.join(f'    <path android:fillColor="#FF{a[1:]}" android:pathData="{b}" />\n' for a,b in parts)
    al={O:1,D:.45,T:.75}; wins=parts[-1][1]
    mono=''.join(f'    <path android:fillColor="#FF000000" android:fillAlpha="{al[a]}"{" android:fillType=\'evenOdd\'" if a==O else ""} android:pathData="{b+(wins if a==O else "")}" />\n' for a,b in parts[:3])
    open(R+'drawable/ic_fg.xml','w').write(vec("La scatola di Marco's Box è un edificio, con la quota lungo la facciata.",col+st('#FFFFFFFF')))
    open(R+'drawable/ic_mono.xml','w').write(vec("Icona per i temi monocromatici.",mono+st('#FFFFFFFF')))
    open(R+'drawable/ic_mark.xml','w').write(vec("Marchio senza sfondo, per l'intestazione.",'  <group android:translateX="-21" android:translateY="-23">\n'+col+st('@color/ink')+'  </group>\n','android:viewportWidth="68" android:viewportHeight="68"'))
    cairosvg.svg2png(svg().encode(),write_to='play-store/icona-play.png',output_width=512,output_height=512)
