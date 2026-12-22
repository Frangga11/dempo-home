# An original birthday tune for Dempo Home: a music-box melody in 3/4, composed for the app.
import numpy as np, wave
SR=44100; BPM=132; beat=60/BPM
def hz(n):  # n: semitones from A4
    return 440*2**(n/12)
names={'C':-9,'D':-7,'E':-5,'F':-4,'G':-2,'A':0,'B':2}
def note(s):  # 'C5'
    return hz(names[s[0]]+12*(int(s[1])-4))
melody=[('C5',1),('E5',1),('G5',1),('A5',2),('G5',1),('F5',1),('A5',1),('C6',1),('B5',2),('G5',1),
        ('A5',1),('F5',1),('D5',1),('G5',1),('E5',1),('C5',1),('D5',1),('G5',1),('B5',1),('C6',3)]
chords=[['C3','G3','E4'],['F3','C4','A4'],['F3','A3','C4'],['G3','D4','B4'],['D3','A3','F4'],['C3','G3','E4'],['G3','D4','B4'],['C3','G3','C4']]
total=int(SR*(beat*24+2.4)); out=np.zeros(total)
def mallet(f,t0,dur,amp,tau):
    n=int(SR*min(dur+tau*3,4.0)); t=np.arange(n)/SR
    env=np.exp(-t/tau)*np.minimum(1,t/0.004)
    tone=np.sin(2*np.pi*f*t)+0.32*np.sin(2*np.pi*2*f*t)*np.exp(-t/(tau*0.5))+0.12*np.sin(2*np.pi*3*f*t)*np.exp(-t/(tau*0.3))\
        +0.07*np.sin(2*np.pi*4.17*f*t)*np.exp(-t/(tau*0.2))
    i=int(t0*SR); seg=amp*env*tone; end=min(total,i+n); out[i:end]+=seg[:end-i]
t=0.0
for n_,b in melody:
    mallet(note(n_),t,b*beat,0.55,0.55 if b<3 else 1.1); t+=b*beat
for bar,ch in enumerate(chords):
    for k,n_ in enumerate(ch):   # a soft broken chord under each bar
        mallet(note(n_),bar*3*beat+k*beat,beat,0.2 if k else 0.26,0.7)
# a small room: a few decaying echoes
rev=np.zeros_like(out)
for d,g in [(0.031,0.32),(0.047,0.26),(0.071,0.2),(0.113,0.14),(0.167,0.09)]:
    k=int(d*SR); rev[k:]+=g*out[:-k]
mix=out+0.5*rev
fade=np.ones(total); f=int(1.2*SR); fade[-f:]=np.linspace(1,0,f)**2; mix*=fade
mix/=np.max(np.abs(mix)); mix*=10**(-3/20)
w=wave.open('tune.wav','wb'); w.setnchannels(1); w.setsampwidth(2); w.setframerate(SR)
w.writeframes((mix*32767).astype(np.int16).tobytes()); w.close()
print(total/SR,'s')
