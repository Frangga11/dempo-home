"""The guided setup's opening, made from nothing: opening.py <file.ogg> [file.wav]

Needs numpy and ffmpeg. From the repository:
python3 tools/guide-sounds/opening.py launcher/app/src/main/res/raw/guide_opening.ogg
Saved at 32 kHz: SoundPool keeps at most 1 MB of a sound once decoded, and nothing here is above 8 kHz.
"""
import subprocess, sys
import numpy as np
SR=48000; rng=np.random.default_rng(8)
def N(s):
    n={'C':-9,'Db':-8,'D':-7,'Eb':-6,'E':-5,'F':-4,'Gb':-3,'G':-2,'Ab':-1,'A':0,'Bb':1,'B':2}; return 440*2**((n[s[:-1]]+12*(int(s[-1])-4))/12)
def filt(x,fc,o=2,hi=False):
    m=2*len(x); F=np.fft.rfft(x,m); f=np.fft.rfftfreq(m,1/SR); H=1/np.sqrt(1+(f/fc)**(2*o)); return np.fft.irfft(F*(1-H if hi else H),m)[:len(x)]
def T(d): return np.arange(int(d*SR))/SR
def env(t,att,hold,rel): return np.sin(np.clip(t/att,0,1)*np.pi/2)**2*np.exp(-np.maximum(t-att-hold,0)/rel)
def pad(note,d,att,hold,rel,bright=5):           # soft strings: a few voices slightly apart, left and right
    t=T(d); f=N(note); out=np.zeros((2,len(t)))
    for i,c in enumerate((-.0035,-.0018,.0004,.0021,.0037)):
        v=np.zeros_like(t); vib=.0009*np.sin(2*np.pi*(4.3+.3*i)*t+rng.uniform(0,6))*np.clip(t/1.5,0,1); ph=2*np.pi*np.cumsum(f*(1+c+vib))/SR
        for h in range(1,9): v+=np.sin(h*ph+rng.uniform(0,6.28))/h*np.exp(-(h-1)/bright*1.6)
        p=.5+.42*(-1)**i*(i+1)/5; out[0]+=v*np.sqrt(1-p); out[1]+=v*np.sqrt(p)
    return out/4*env(t,att,hold,rel)
def keys(note,d,dec):                            # a felt piano
    t=T(d); f=N(note); v=np.zeros_like(t)
    for h,a in ((1,1),(2,.36),(3,.13),(4,.06),(5,.025)):
        fh=f*h*np.sqrt(1+.0003*h*h); v+=a*(np.sin(2*np.pi*fh*t)+.7*np.sin(2*np.pi*fh*1.0011*t))*(.35*np.exp(-t/(dec*.25/h**.5))+.65*np.exp(-t/(dec/h**.7)))
    v*=np.sin(np.clip(t/.012,0,1)*np.pi/2)**2; return np.stack([v*.75,v*.7])/1.7
def drum(d=1.6,f=52,dec=.42):
    t=T(d); ph=2*np.pi*(f*t+1.1*(1-np.exp(-t/.05))); v=(np.sin(ph)*np.exp(-t/dec)+(.42*np.sin(2*ph)+.24*np.sin(3*ph))*np.exp(-t/(dec*.55)))*np.minimum(t/.008,1); v+=.12*filt(rng.standard_normal(len(t)),300)*np.exp(-t/.09)*6; return np.stack([v,v])
def riser(d):
    t=T(d); return np.stack([(lambda n:(filt(n,2200)-filt(n,300)))(rng.standard_normal(len(t))) for _ in 'LR'])*(t/d)**2.6*np.clip((d-t)/.06,0,1)
def build(total,parts,peak,wet=.42):
    n=int(total*SR); o=np.zeros((2,n))
    for at,g,x in parts: i=int(at*SR); x=x[:,:n-i]; o[:,i:i+x.shape[1]]+=g*x
    m=int(3*SR); out=[]
    for ch in o:
        ir=filt(rng.standard_normal(m)*np.exp(-np.arange(m)/SR/.62)*np.minimum(np.arange(m)/SR/.02,1),2600); ir=filt(ir,140,2,True); w=np.fft.irfft(np.fft.rfft(ch,n+m)*np.fft.rfft(ir,n+m),n+m)[:n]
        out.append(filt(ch,5200)+wet*w*np.sqrt((ch**2).mean()/(w**2).mean()))
    o=np.stack(out); k=int(1.4*SR); o[:,-k:]*=np.cos(np.linspace(0,np.pi/2,k))**2; o=np.tanh(1.3*o/abs(o).max())
    return o*10**(peak/20)/abs(o).max()
P=1.7
lift=lambda x:x*(1+1.1*np.exp(-np.arange(x.shape[1])/SR/.55))   # the first second is heard on a small TV too
x=build(6.2,[(0,.42,lift(pad('Ab2',6,1.15,1.35,1.3))),(0,.36,lift(pad('Eb3',6,1.15,1.35,1.3))),(0,.12,lift(pad('Ab3',2.2,1.0,.4,.4))),(0,.05,riser(P)),(P,.85,drum()),
   (P-.05,.34,pad('Ab3',4.4,.22,1,1.1)),(P-.05,.27,pad('Eb4',4.4,.25,1,1.1)),(P,.2,pad('C5',4.4,.35,.9,1.0,4)),
   (P,.55,keys('Ab4',4,1.5)),(P,.4,keys('Eb5',4,1.4)),(P+.75,.34,keys('Bb5',3.5,1.2))],-4)
raw=['ffmpeg','-v','error','-y','-f','f32le','-ar',str(SR),'-ac','2','-i','-']; data=x.T.astype('f4').tobytes()
subprocess.run(raw+['-ar','32000','-c:a','libvorbis','-q:a','5','-map_metadata','-1','-fflags','+bitexact',sys.argv[1]],input=data,check=True)
if len(sys.argv)>2: subprocess.run(raw+[sys.argv[2]],input=data,check=True)
