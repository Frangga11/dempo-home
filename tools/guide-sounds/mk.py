"""The guided setup's bells, synthesised from nothing: mk.py <folder for the .ogg files> [demo.wav]

Needs numpy and ffmpeg. Run from the repository: python3 tools/guide-sounds/mk.py launcher/app/src/main/res/raw
"""
import os, subprocess, sys, tempfile, wave
import numpy as np
TMP = tempfile.mkdtemp()
SR=48000; rng=np.random.default_rng(11)
N=lambda name:440*2**((dict(C=-9,Cs=-8,D=-7,Ds=-6,E=-5,F=-4,Fs=-3,G=-2,Gs=-1,A=0,As=1,B=2)[name[:-1]]+12*(int(name[-1])-4))/12)
def bell(f,dur,decay=.45,bright=1.0):
    t=np.arange(int(dur*SR))/SR; x=np.zeros_like(t)
    for ratio,amp,d in ((1,1,1),(2.0,.28,.7),(2.756,.34*bright,.42),(5.404,.16*bright,.2),(8.93,.06*bright,.1)):
        if f*ratio<17000:
            x+=amp*np.sin(2*np.pi*f*ratio*t+rng.uniform(0,.4))*np.exp(-t/(decay*d))
    x*=1+.05*np.sin(2*np.pi*5.2*t)            # a little shimmer
    a=int(.0025*SR); x[:a]*=np.sin(np.linspace(0,np.pi/2,a))**2
    return x
def mix(total,*parts):
    out=np.zeros(int(total*SR))
    for at,g,x in parts:
        i=int(at*SR); n=min(len(x),len(out)-i); out[i:i+n]+=g*x[:n]
    return out
def room(x,wet=.16,length=.55):
    n=int(length*SR); ir=rng.standard_normal(n)*np.exp(-np.arange(n)/SR/(length/5))
    ir=np.convolve(ir,np.ones(6)/6,'same'); ir/=np.sqrt((ir**2).sum())
    m=len(x)+n; w=np.fft.irfft(np.fft.rfft(x,m)*np.fft.rfft(ir,m),m)[:len(x)]
    return x+wet*w*np.sqrt((x**2).mean()/max((w**2).mean(),1e-12))
def save(name,x,peak):
    f=int(.06*SR); f=min(f,len(x)//3); x=x.copy(); x[-f:]*=np.linspace(1,0,f)**2
    x*=10**(peak/20)/np.abs(x).max(); p=os.path.join(TMP,f'{name}.wav')
    with wave.open(p,'wb') as w: w.setnchannels(1);w.setsampwidth(2);w.setframerate(SR);w.writeframes((x*32767).astype('<i2').tobytes())
    subprocess.run(['ffmpeg','-v','error','-y','-i',p,'-c:a','libvorbis','-q:a','5','-map_metadata','-1',f'{sys.argv[1]}/guide_{name}.ogg'],check=True)
    return x
S={}
S['move']=save('move',bell(N('E6'),.16,.045,.5),-11)
t=np.arange(int(.12*SR))/SR
S['bump']=save('bump',np.sin(2*np.pi*247*t)*np.exp(-t/.022)+.3*np.sin(2*np.pi*494*t)*np.exp(-t/.012),-12)
S['choose']=save('choose',room(mix(.75,(0,1,bell(N('B6'),.75,.2)),(0,.35,bell(N('E6'),.75,.22)))),-4)
S['next']=save('next',room(mix(1.15,(0,.8,bell(N('E6'),1.1,.26)),(.095,1,bell(N('B6'),1.0,.32)))),-5)
S['back']=save('back',room(mix(.9,(0,.8,bell(N('B6'),.8,.16,.7)),(.095,.9,bell(N('E6'),.8,.22,.7)))),-6)
S['on']=save('on',room(mix(.6,(0,.7,bell(N('B5'),.5,.12)),(.065,1,bell(N('Fs6'),.5,.17)))),-5)
S['off']=save('off',room(mix(.55,(0,.8,bell(N('Fs6'),.45,.1,.6)),(.065,.8,bell(N('B5'),.45,.14,.6)))),-7)
def swell(f,dur):
    t=np.arange(int(dur*SR))/SR
    return (np.sin(2*np.pi*f*t)+.3*np.sin(4*np.pi*f*t))*np.minimum(t/.5,1)**1.5*np.exp(-np.maximum(t-.5,0)/.6)
S['opening']=save('opening',room(mix(2.9,(0,.22,swell(N('E4'),2.8)),(0,.18,swell(N('B4'),2.8)),
    (.05,.45,bell(N('E5'),2.6,.6,.6)),(.25,.5,bell(N('B5'),2.4,.55,.6)),(.45,.55,bell(N('E6'),2.2,.5,.7)),
    (.65,.5,bell(N('Gs6'),2.0,.5,.6)),(.88,.7,bell(N('B6'),1.9,.55,.6))),.25,1.0),-7)
gap=lambda s:np.zeros(int(s*SR)); g=.8
seq=[S['opening'],gap(.4)]
for k in ('move','move','move'): seq+=[S[k]*g,gap(.18)]
seq+=[gap(.35)]
for k in ('next','next','back','choose','on','off'): seq+=[S[k],gap(.35)]
x=np.concatenate(seq)
if len(sys.argv)>2:
  with wave.open(sys.argv[2],'wb') as w: w.setnchannels(1);w.setsampwidth(2);w.setframerate(SR);w.writeframes((x*32767).astype('<i2').tobytes())
