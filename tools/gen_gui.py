"""Рамка меню поселення 400x225 та дошки вкладок. Запуск: python3 tools/gen_gui.py"""
import math, pathlib, sys
import numpy as np, cv2
sys.path.insert(0, str(pathlib.Path(__file__).parent))
GOLD=(214,166,66); GOLD2=(160,112,40)
rng=np.random.default_rng(3); BW,BH=400,225
A=np.zeros((BH,BW,4),np.uint8)
def px(x,y,c,a=255):
    if 0<=x<BW and 0<=y<BH: A[y,x]=(*[int(max(0,min(255,v))) for v in c],a)
def planks(x0,y0,x1,y1,c,ph=13,v=5):
    for y in range(y0,y1):
        k=(y-y0)//ph; e=(y-y0)%ph; o=(k*61)%130
        for x in range(x0,x1):
            g=math.sin((x+k*40)*.06+math.sin(y*1.3+k)*1.2)*2.2+((x//5*7+y*31)%5-2)*.5*v/3
            f=-12 if e==ph-1 else 5 if e==0 else 0
            if (x+o)%130==0: f=-11
            px(x,y,[q+g+f for q in c])
def log(x0,y0,x1,y1,vert=True,c=(112,74,44)):
    n=(x1-x0) if vert else (y1-y0); seed=rng.integers(-9,10,400)
    for y in range(y0,y1):
        for x in range(x0,x1):
            t=(x-x0 if vert else y-y0)/(n-1); l=(y if vert else x)
            sh=26*math.cos((t-.3)*2.6)-16+seed[(x if vert else y)%400]*.8+(((l*13+(x if vert else y)*7)//9)%4-1.5)*2.5
            if t in(0,1): sh=-58
            px(x,y,[q+sh for q in c])
L,T,R,B=84,30,388,214
planks(L,T,R,B,(58,40,28))
# soft inner shade
for y in range(T,B):
    for x in range(L,R):
        d=min(x-L,R-1-x,y-T-4,B-1-y)
        if d<12: A[y,x,:3]=(A[y,x,:3]*(.55+.45*max(d,0)/12)).astype(np.uint8)
log(L-4,T-4,L+5,B+6); log(R-5,T-4,R+4,B+6); log(L-8,B-3,R+8,B+6,False); 
log(4,T-6,R+10,T+7,False)
# carved braid on the beam
for x in range(96,378):
    for s in(0,math.pi):
        y=T+.5+3*math.sin((x)*.36+s); over=math.cos(x*.18+s/2)>0
        c=GOLD if s==0 else (196,120,60)
        if s==0 or abs(math.sin(x*.36))>.35: px(x,int(round(y)),c); px(x,int(round(y))+1,[q*.62 for q in c])
# crossed horns
def horns(cx,by,n=20):
    for s in(1,-1):
        for k in range(n):
            x=cx+s*(k-6); y=by-k
            for q in range(5):
                c=GOLD if k>n-5 else (122,82,48); px(x-2+q,y,[v*(1.1 if q==1 else .6 if q in(0,4) else .9) for v in c])
horns(L,T-3,17); horns(R,T-3,17)
# iron plates
for x,y in((L-5,B-5),(R-6,B-5)):
    for j in range(13):
        for i in range(12): px(x+i,y+j,[78+(8 if j==0 or i==0 else -22 if j==12 or i==11 else 0)]*3)
    for i,j in((2,2),(9,2),(2,10),(9,10)): px(x+i,y+j,(190,190,186)); px(x+i+1,y+j+1,(40,40,42))
log(10,T+5,16,206); 
for y in range(200,207): 
    for x in range(8,18): px(x,y,(78,78,80))
def plate(x,y,w,h):
    for j in range(h):
        for i in range(w):
            c=(88,60,38); ed=i in(0,w-1) or j in(0,h-1); px(x+i,y+j,(30,18,12) if ed else (126,90,58) if j==1 else [v+((i*7+j*31)%5-2)*1.5 for v in c])
plate(16,116,56,22)

o=pathlib.Path(__file__).parents[1]/'src/main/resources/assets/age_of_kingdoms/textures/gui'; o.mkdir(parents=True,exist_ok=True)
cv2.imwrite(str(o/'settlement_frame.png'),cv2.cvtColor(A,cv2.COLOR_RGBA2BGRA))
