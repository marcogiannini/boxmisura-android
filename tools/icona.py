"""L'icona di BoxMisura: python3 tools/icona.py (serve cairosvg).

Una facciata fotografata di sbieco dentro gli angoli del mirino: la foto che l'app raddrizza e misura.
"""
import cairosvg
O,C,W,K='#FF8A1F','#FFE3C2','#FFFFFF','#16181D'
Z=.86                                   # riduzione: tutto resta nel cerchio delle icone adattive
P=lambda x,y:(54+(x-54)*Z,54+(y-54)*Z)
def q(u,v):                             # dal rettangolo unitario alla facciata in prospettiva
    t,b=41-7*u,68+6*u; return P(37+34*u,t+(b-t)*v)
def path(p): return 'M'+'L'.join(f'{x:.2f},{y:.2f}' for x,y in p)+'Z'
def rc(a,b,c,d): return path([q(a,b),q(c,b),q(c,d),q(a,d)])
wall=rc(0,0,1,1); door=rc(.42,.56,.59,1)
wins=''.join(rc(u,.15,u+.17,.40) for u in (.14,.42,.70))+rc(.14,.54,.31,.79)+rc(.70,.54,.87,.79)
parts=[(O,wall),(K,wins),(C,door)]
def corner(x,y,a,b): return 'M'+'L'.join('%.2f,%.2f'%P(*k) for k in ((x+a*10,y),(x,y),(x,y+b*10)))
line=''.join(corner(*k) for k in ((28,28,1,1),(80,28,-1,1),(80,80,-1,-1),(28,80,1,-1))); SW=3.44
def body(ink=W): return ''.join(f'<path fill="{a}" d="{b}"/>' for a,b in parts)+f'<path fill="none" stroke="{ink}" stroke-width="{SW}" stroke-linecap="round" stroke-linejoin="round" d="{line}"/>'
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
    st=lambda col:f'    <path android:strokeColor="{col}" android:strokeWidth="{SW}" android:strokeLineCap="round" android:strokeLineJoin="round" android:pathData="{line}" />\n'
    col=''.join(f'    <path android:fillColor="#FF{a[1:]}" android:pathData="{b}" />\n' for a,b in parts)
    mono=f'    <path android:fillColor="#FFFFFFFF" android:fillType="evenOdd" android:pathData="{wall+wins+door}" />\n'
    open(R+'drawable/ic_fg.xml','w').write(vec("Una facciata di sbieco dentro gli angoli del mirino: la foto da raddrizzare.",col+st('#FFFFFFFF')))
    open(R+'drawable/ic_mono.xml','w').write(vec("Icona per i temi monocromatici.",mono+st('#FFFFFFFF')))
    open(R+'drawable/ic_mark.xml','w').write(vec("Marchio senza sfondo, per l'intestazione.",'  <group android:translateX="-28" android:translateY="-28">\n'+col+st('@color/ink')+'  </group>\n','android:viewportWidth="52" android:viewportHeight="52"'))
    cairosvg.svg2png(svg().encode(),write_to='play-store/icona-play.png',output_width=512,output_height=512)
    # Immagine in primo piano: la parte del disegno sta tra <g> e </g>.
    f=open('play-store/grafica.svg').read(); a,b=f.index('<g transform'),f.index('</g>')+4
    f=f[:a]+'<g transform="translate(-85 -29) scale(5.2)">'+body()+'</g>'+f[b:]
    open('play-store/grafica.svg','w').write(f); open('play-store/icona.svg','w').write(svg()+'\n')
    cairosvg.svg2png(f.encode(),write_to='play-store/grafica-1024x500.png')
