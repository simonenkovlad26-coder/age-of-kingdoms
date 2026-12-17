import numpy as np, math
PAL={'W':(24,26,36),'d':(84,96,128),'k':(236,228,206),'o':(62,64,78)}
PO=(220,170,66)
CREAM=(230,222,202)
RAVEN="""................
.......WWW......
......WWkWoo....
W.....WWWWooo..W
WW....WWWWo...WW
WWW...WWWW...WWW
WWWWWWWWWWWWWWWW
WdWWWWWWWWWWWWdW
WdWdWWWWWWWWdWdW
.WdWdWWWWWWdWdW.
.W.WdWWWWWWdW.W.
...W.WWWWWW.W...
......WWWW......
.....oWWWWo.....
.....WWddWW.....
....WW.WW.WW....""".split()
EAGLE="""WW............WW
WWW...WWk....WWW
WdWW.oWWW...WWdW
WWdW..WWW...WdWW
WdWdW.WWWW.WdWdW
WWdWWWWWWWWWWdWW
.WdWdWWWWWWdWdW.
..WWdWWWWWWdWW..
....WWWWWWWW....
.....WWWWWW.....
......WWWW......
.....oWWWWo.....
....oo.WW.oo....
..oWWWWWWWWWWo..
.....WWddWW.....
.....W.WW.W.....""".split()
C={ # field1, field2, trim
 'nord':((38,72,120),(32,62,106),(220,170,66)),'english':((40,92,58),(150,36,36),(232,222,196)),
 'roman':((150,34,30),(134,28,26),(222,176,70)),'japanese':((236,230,214),(228,221,204),(30,28,34))}
def em(k):
    a=np.zeros((16,16,4),np.uint8)
    if k in('nord','roman'):
        for y,r in enumerate(RAVEN if k=='nord' else EAGLE):
            for x,c in enumerate(r):
                if c!='.': q=PAL[c] if k=='nord' else {'W':(232,186,78),'d':(176,128,44),'k':(60,20,14),'o':(250,222,140)}[c]; a[y,x]=(*q,255)
    for y in range(16):
        for x in range(16):
            u,v=x-7.5,y-7.5; r=math.hypot(u,v); t=math.atan2(u,-v)
            if k=='english':
                p=abs(math.cos(2.5*t)); R=5.0+2.9*p
                if r<2.3: a[y,x]=(*PO,255)
                elif r<R: a[y,x]=(*((178,168,148) if p<.3 or r>R-1 and p<.6 else (244,240,228)),255)
                elif r<7.4 and p<.25: a[y,x]=(120,170,70,255)
            if k=='japanese':
                ink=(30,28,34)
                for q in range(5):
                    b=math.radians(72*q)
                    if math.hypot(u-4.7*math.sin(b),v+4.7*math.cos(b))<2.75: a[y,x]=(*ink,255)
                if r<1.6: a[y,x]=(*ink,255)
    return a
def paste(a,e,x,y,s=1):
    e=e.repeat(s,0).repeat(s,1); m=e[...,3]>0; h,w=m.shape; a[y:y+h,x:x+w][m]=e[m]
def flag(k,mir=False):
    a=np.zeros((48,48,4),np.uint8); f1,f2,tr=C[k]
    for y in range(48):
        for x in range(48):
            c=None
            if k=='nord':
                d=((x/40)**1.75+(y/40)**1.75)**(1/1.75)
                if d<=1:
                    c=f1 if ((x+y)//4)%2 else f2
                    if d>.93 or x in(1,2) or y in(1,2): c=tr
                elif d<1.17 and int(math.degrees(math.atan2(y,x)))%15 in range(4,10): c=tr if d>1.12 else f1
            elif k=='english':
                cut=47-12*(1-abs(y-23.5)/23.5)
                if x<=cut and 6<=y<42:
                    c=f1 if y<24 else f2
                    if x<14: c=(240,236,226); 
                    if x<14 and (5<=x<=8 or 22<=y<=25): c=(178,34,34)
                    if y in(6,41) or x>cut-2: c=tr
            elif k=='roman':
                if 5<=x<43 and 4<=y<40: 
                    c=f1 if (x//4)%2 else f2
                    if x in(6,7,40,41) or y in(5,6,37,38): c=tr
                elif 5<=x<43 and 40<=y<45 and x%3: c=tr
                elif y in(1,2): c=(150,110,62)
                elif y==3 and x%9==4: c=(150,110,62)
            else:
                if 15<=x<33 and y<48: 
                    c=f1
                    if y<7 or y>44: c=tr
                    if 38<y<42: c=(176,42,36)
            if c: a[y,x]=(*c,255)
    e=em(k)
    if mir: a=a[:,::-1].copy()
    if k=='nord':
        cx=15.5 if not mir else 31.5
        for y in range(48):
            for x in range(48):
                d=math.hypot(x-cx,y-15.5)
                if d<11.6: a[y,x]=(*(CREAM if d<10.6 else C[k][2]),255)
        paste(a,e,int(cx-7.5),8)
    elif k=='english': paste(a,e,17,16)
    elif k=='roman': paste(a,e,16,14)
    else: paste(a,e,16,13)
    return a
def shield(k):
    a=np.zeros((48,48,4),np.uint8); f1,f2,tr=C[k]
    for y in range(48):
        for x in range(48):
            u,v=x-23.5,y-23.5; r=math.hypot(u,v); c=None
            if k=='nord':
                if r<24: c=(96,66,42) if r>21.5 else tr if r>20 else [f1,(226,218,198)][int((math.degrees(math.atan2(v,u))+405)%360//90)%2]
                if r<14.5: c=CREAM
                if 13<r<14.5: c=tr
            elif k=='english':
                w=19*min(1,((47-y)/30)**.6) if y>17 else 19
                if abs(u)<=w and 1<=y<47: c=f1 if u<0 else f2; c=tr if abs(u)>w-2 or y<3 else c
            elif k=='roman':
                if abs(u)<16: c=f1; c=tr if abs(u)>14 or y<2 or y>45 else c; c=tr if (abs(v)>14 and abs(u)<1.1) or (14<abs(v)<16 and abs(u)<8) else c
            else:
                if abs(u)<15: c=(92,62,40) if x%5 else (66,44,30); c=tr if y in(4,5,42,43) else c; c=f1 if r<11.5 else c
            if c: a[y,x]=(*c,255)
    paste(a,em(k),16,16); return a
KS=('nord','english','roman','japanese')
if __name__=='__main__':
    import cv2
    out=np.full((620,1260,3),86,np.uint8)
    for i,k in enumerate(KS):
        for j,im in enumerate((flag(k),shield(k))):
            b=cv2.resize(im,None,fx=6,fy=6,interpolation=0); m=b[...,3]>0; t=out[10+j*300:298+j*300,10+i*310:298+i*310]; t[m]=b[m][:,2::-1]
    cv2.imwrite('emb.png',out)
