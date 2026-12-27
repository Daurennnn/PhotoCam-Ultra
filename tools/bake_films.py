"""Turns HaldCLUT film pictures (github.com/cyangraphics/clut, CC BY-SA 4.0) into app/src/main/assets/films/*.film.
Each .film: 33 steps per colour, change against "no filter" in 1/1023, neighbour differences, low bytes then high bytes, zlib.
Black-and-white films hold one brightness table instead of three. Read by Look.cube (Looks.kt)."""
import cv2,numpy as np,glob,os,sys
from scipy.ndimage import gaussian_filter,map_coordinates
R=os.environ.get('CLUT_DIR','clut/')          # folder with the pictures of cyangraphics/clut, ending in /
def load(p):
    im=cv2.imread(R+p+'.png',cv2.IMREAD_UNCHANGED); 
    f=65535. if im.dtype==np.uint16 else 255.
    im=im[...,:3][...,::-1].astype(np.float32)/f
    n=round((im.shape[0]*im.shape[1])**(1/3)); return im.reshape(n,n,n,3) # b,g,r
def ident(n):
    a=np.linspace(0,1,n,dtype=np.float32); b,g,r=np.meshgrid(a,a,a,indexing='ij'); return np.stack([r,g,b],-1)
def smooth(l,s):
    d=l-ident(l.shape[0]); return np.clip(np.stack([gaussian_filter(d[...,c],s,mode='nearest') for c in range(3)],-1)+ident(l.shape[0]),0,1)
def apply(l,im): # im rgb 0..1
    n=l.shape[0]-1; c=[im[...,2]*n,im[...,1]*n,im[...,0]*n]
    return np.stack([map_coordinates(l[...,k],c,order=1) for k in range(3)],-1)
def rough(l): return float(np.abs(np.diff(l,2,axis=2)).mean()*1000)
import zlib
# name: (file, strength). Strength under 1 mixes the film with the plain picture: phone pictures already have contrast of their own.
L={'PORTRAIT_400':('negative_new/kodak_portra_400_-',.75),'PRO_400H':('negative_new/fuji_400h_-',.85),'GOLD_200':('negative_color/kodak_elite_color_200',.9),
'SLIDE_50':('colorslide/fuji_velvia_50',.8),'CHROME_64':('colorslide/generic_kodachrome_64',.85),'CINE_PRINT':('print/kodak2383_constlmap',.65),
'INSTANT_100C':('instant_pro/fuji_fp-100c_-',.9),'BW_400':('bw/kodak_tri-x_400',1),'BW_80S':('bw/rollei_retro_80s',.92)}
def full(l):
    """Real black and nearly white ends, evenly for all colours, so no film looks foggy."""
    w=l[-1,-1,-1].mean(); k=l[0,0,0].mean(); return np.clip((l-k*.6)/((w if w>.975 else w/.985)-k*.6),0,1)
def make(k): f,m=L[k]; l=smooth(load(f),1.3); i=ident(l.shape[0]); g=l@np.array([1,1,1],np.float32)/3; l=l if not k.startswith('BW') else l*m+(i@np.array([.2126,.7152,.0722],np.float32))[...,None]*(1-m); return full(l if k.startswith('BW') else i+(l-i)*m)
D=os.path.join(os.path.dirname(os.path.dirname(os.path.abspath(__file__))),'app/src/main/assets/films'); os.makedirs(D,exist_ok=True); tot=0
[os.remove(f) for f in glob.glob(D+'/*.film')]
g=np.linspace(0,63,33,dtype=np.float32); b,gg,r=np.meshgrid(g,g,g,indexing='ij')
for k in L:
    l=make(k); o=np.stack([map_coordinates(l[...,c],[b,gg,r],order=1) for c in range(3)],-1)
    v=np.round((o-ident(33))*1023).astype(np.int32)       # change against "no filter", 10 bit
    bw=k.startswith('BW') and k!='BW_OLD'
    pl=[v[...,c] for c in range(3)]; t=(ident(33)+v/1023.); mono=k.startswith("BW") and np.abs(t[...,0]-t[...,1]).max()<0.012 and np.abs(t[...,2]-t[...,1]).max()<0.012; pl=[np.round(t.mean(-1)*1023).astype(np.int32)] if mono else pl
    d=[]
    for q in pl: e=q.reshape(-1).copy(); e[1:]-=q.reshape(-1)[:-1]; d.append(e)
    a=np.concatenate(d).astype(np.int16); raw=a.view(np.uint8).reshape(-1,2); z=zlib.compress(raw[:,0].tobytes()+raw[:,1].tobytes(),9)
    open(f'{D}/{k}.film','wb').write(z); tot+=len(z)
print(len(L),tot)
