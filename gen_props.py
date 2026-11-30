"""Текстуры плакатов, картин, блоков и предметов городской жизни + звуки-заглушки.
Запуск из корня проекта: python gen_props.py  (нужны Pillow и ffmpeg для .ogg)."""
import os, random, subprocess
from PIL import Image, ImageDraw

BASE = os.path.dirname(os.path.abspath(__file__))
RES = os.path.join(BASE, "src/main/resources/assets/sovietcraft")
random.seed(7)
RED=(190,30,30); DK=(120,20,20); CREAM=(240,228,190); BLK=(30,28,26); GOLD=(222,176,40); GRN=(52,110,60)
BLUE=(40,70,130); BRN=(110,72,40); GRY=(120,120,125)

def out(path, im):
    p=os.path.join(RES, path); os.makedirs(os.path.dirname(p), exist_ok=True); im.save(p)

def star(d, cx, cy, r, col):
    import math
    pts=[]
    for i in range(10):
        a=-math.pi/2+i*math.pi/5; rr=r if i%2==0 else r*0.4
        pts.append((cx+rr*math.cos(a), cy+rr*math.sin(a)))
    d.polygon(pts, fill=col)

def frame(im, col=(70,45,20), w=2):
    d=ImageDraw.Draw(im); W,H=im.size
    d.rectangle([0,0,W-1,H-1], outline=col, width=w)

B=32  # пикселей на блок
def canvas(w,h,bg): 
    im=Image.new("RGB",(w*B,h*B),bg); return im, ImageDraw.Draw(im)

# --- картины
im,d=canvas(3,2,(150,40,40))                      # ковёр
for y in range(0,2*B,4):
    for x in range(0,3*B,4):
        if ((x//4)+(y//4))%2==0: d.rectangle([x,y,x+3,y+3], fill=(165,48,44))
d.rectangle([8,8,3*B-9,2*B-9], outline=GOLD, width=3)
for i in range(3): d.polygon([(16+i*30,32),(30+i*30,16),(44+i*30,32),(30+i*30,48)], fill=CREAM, outline=GOLD)
d.polygon([(96-16,32),(96,16),(96+16,32),(96,48)], fill=GRN, outline=GOLD)
frame(im); out("textures/painting/carpet.png", im)

im,d=canvas(3,2,(150,190,150))                    # утро в сосновом лесу
d.rectangle([0,0,3*B,26], fill=(235,215,160))
for x in range(-10,3*B,22):
    d.polygon([(x,2*B),(x+14,10),(x+28,2*B)], fill=(30,80,45)); d.polygon([(x+4,40),(x+14,20),(x+24,40)], fill=(40,100,55))
d.rectangle([0,2*B-14,3*B,2*B], fill=(60,100,50))
for bx in (30,60):
    d.ellipse([bx,36,bx+22,56], fill=BRN); d.ellipse([bx+14,30,bx+28,42], fill=BRN)
frame(im); out("textures/painting/bear.png", im)

im,d=canvas(1,2,(180,40,40))                      # портрет вождя
d.rectangle([4,4,B-5,2*B-5], fill=(215,195,150))
d.ellipse([8,10,B-9,36], fill=(215,170,130)); d.rectangle([6,38,B-7,2*B-6], fill=(60,70,60))
d.rectangle([10,38,B-11,46], fill=(240,240,240)); d.ellipse([10,6,B-11,16], fill=(200,200,200))
star(d,B//2,2*B-12,5,GOLD); frame(im,GOLD,3); out("textures/painting/leader.png", im)

im,d=canvas(2,2,(10,20,60))                       # космонавт
for _ in range(40): x,y=random.randrange(2*B),random.randrange(2*B); d.point((x,y),fill=(255,255,220))
d.ellipse([34,6,58,30], fill=(240,240,240)); d.ellipse([39,11,53,25], fill=(40,80,160))
d.rectangle([36,30,56,50], fill=(240,240,240)); d.polygon([(8,56),(16,20),(24,56)], fill=(220,220,230))
d.polygon([(8,56),(2,62),(8,52)], fill=RED); d.polygon([(24,56),(30,62),(24,52)], fill=RED)
d.polygon([(10,56),(16,63),(22,56)], fill=(255,150,30)); star(d,16,36,4,RED)
frame(im); out("textures/painting/cosmonaut.png", im)

im,d=canvas(2,1,(190,170,120))                    # натюрморт: стакан и хлеб
d.rectangle([0,22,2*B,B], fill=(120,80,45))
d.polygon([(10,22),(26,22),(23,4),(13,4)], fill=(200,225,235), outline=(120,150,160)); d.rectangle([12,12,24,21], fill=(230,240,245))
d.ellipse([34,8,60,26], fill=(190,130,60), outline=(120,75,30)); d.line([(40,12),(44,22)], fill=(140,90,40)); d.line([(48,10),(52,22)], fill=(140,90,40))
frame(im); out("textures/painting/still_life.png", im)

def poster(name,w,h,bg,draw):
    im,d=canvas(w,h,bg); draw(d,w*B,h*B); frame(im,BLK,2); out(f"textures/painting/{name}.png", im)
def p_boltun(d,W,H):
    d.rectangle([0,0,W,12], fill=BLK); d.ellipse([8,10,24,28], fill=(215,170,130)); d.rectangle([12,12,20,14], fill=BLK)
    d.rectangle([6,28,26,H], fill=(70,70,70)); d.line([(2,2),(W-3,H-3)], fill=RED, width=3); d.line([(W-3,2),(2,H-3)], fill=RED, width=3)
poster("poster_boltun",1,1,CREAM,p_boltun)
def p_plan(d,W,H):
    d.rectangle([0,0,W,14], fill=RED)
    for i in range(5): d.rectangle([8+i*11,H-6-i*4,16+i*11,H-1], fill=RED if i<4 else GOLD)
    star(d,W-14,26,8,GOLD)
poster("poster_plan",2,1,CREAM,p_plan)
def p_drink(d,W,H):
    d.rectangle([11,6,21,22], fill=(90,170,90)); d.rectangle([13,2,19,6], fill=(90,170,90)); d.line([(5,5),(27,27)], fill=RED, width=3); d.line([(27,5),(5,27)], fill=RED, width=3)
poster("poster_drink",1,1,CREAM,p_drink)
def p_light(d,W,H):
    d.ellipse([9,4,23,20], fill=(255,230,90)); d.rectangle([12,20,20,26], fill=GRY); d.line([(3,3),(8,8)], fill=GOLD,width=2); d.line([(29,3),(24,8)], fill=GOLD,width=2)
poster("poster_light",1,1,(40,50,90),p_light)

# --- блоки (16x16)
def tile(bg,f):
    im=Image.new("RGB",(16,16),bg); d=ImageDraw.Draw(im); f(d); return im
def r_side(d): d.rectangle([0,0,15,15], outline=(70,45,20))
out("textures/block/radio_side.png", tile((110,72,40), r_side))
out("textures/block/radio_top.png", tile((120,80,45), r_side))
def r_front(on):
    def f(d):
        d.rectangle([0,0,15,15], outline=(70,45,20)); d.rectangle([2,2,13,9], fill=(60,50,40))
        for y in range(3,9,2): d.line([(3,y),(12,y)], fill=(150,130,90))
        d.ellipse([3,11,6,14], fill=GOLD); d.ellipse([9,11,12,14], fill=(255,80,60) if on else (120,40,40))
    return f
out("textures/block/radio_front.png", tile((110,72,40), r_front(False)))
out("textures/block/radio_front_on.png", tile((110,72,40), r_front(True)))
def mb_front(d):
    d.rectangle([0,0,15,15], outline=(40,40,60))
    for i in range(2):
        for j in range(5):
            d.rectangle([1+i*7,1+j*3,6+i*7,2+j*3], fill=(40,60,110), outline=(15,20,40))
out("textures/block/mailbox_front.png", tile((60,90,150), mb_front))
out("textures/block/mailbox_side.png", tile((50,75,130), lambda d: d.rectangle([0,0,15,15], outline=(25,35,70))))
def soda_front(d):
    d.rectangle([0,0,15,15], outline=(90,20,20)); d.rectangle([2,2,9,10], fill=(200,230,240))
    d.rectangle([11,3,13,5], fill=GOLD); d.rectangle([4,12,11,14], fill=(30,30,30)); star(d,6,6,3,RED)
out("textures/block/soda_front.png", tile((170,40,40), soda_front))
out("textures/block/soda_side.png", tile((150,35,35), lambda d: d.rectangle([0,0,15,15], outline=(90,20,20))))
def plank(d):
    for y in (0,5,10,15): d.line([(0,y),(15,y)], fill=(80,50,25))
    for x in (3,11): d.line([(x,0),(x,15)], fill=(95,62,30))
out("textures/block/bench.png", tile((150,105,55), plank))
def domino(d):
    d.rectangle([0,0,15,15], fill=(40,110,60)); d.rectangle([3,4,7,11], fill=(235,235,225), outline=BLK); d.line([(3,7),(7,7)], fill=BLK)
    d.rectangle([9,5,13,12], fill=(235,235,225), outline=BLK); d.point((10,7),fill=BLK); d.point((12,10),fill=BLK)
out("textures/block/domino_top.png", tile((40,110,60), domino))

# --- предметы
def item(name, f):
    im=Image.new("RGBA",(16,16),(0,0,0,0)); d=ImageDraw.Draw(im); f(d); out(f"textures/item/{name}.png", im)
item("cutlet", lambda d:(d.ellipse([1,6,14,14], fill=(235,235,225)), d.ellipse([3,5,12,10], fill=(150,90,45)), d.ellipse([9,9,13,12], fill=(250,240,170))))
item("compote", lambda d:(d.rectangle([4,4,11,14], fill=(170,60,40), outline=(230,230,230)), d.rectangle([4,2,11,3], fill=(230,230,230)), d.point((6,8),fill=(90,20,10))))
item("sandwich", lambda d:(d.rectangle([2,4,13,6], fill=(215,170,100)), d.rectangle([2,7,13,9], fill=(230,120,120)), d.rectangle([2,10,13,12], fill=(215,170,100))))
item("soda", lambda d:(d.rectangle([5,3,10,14], fill=(190,225,240), outline=(110,140,150)), d.rectangle([5,8,10,14], fill=(120,200,140)), d.rectangle([4,2,11,3], fill=GRY)))
item("soviet_painting", lambda d:(d.rectangle([1,2,14,13], fill=(150,100,50)), d.rectangle([3,4,12,11], fill=(90,160,200)), d.rectangle([3,9,12,11], fill=(70,130,70)), d.ellipse([9,5,11,7], fill=GOLD)))

# --- звуки-заглушки
sd=os.path.join(RES,"sounds"); os.makedirs(sd,exist_ok=True)
def snd(name, filt):
    subprocess.run(["ffmpeg","-y","-loglevel","error","-f","lavfi","-i",filt,"-c:a","libvorbis","-ac","1",os.path.join(sd,name+".ogg")],check=False)
snd("paper_rustle","anoisesrc=d=0.25:c=pink:a=0.25,highpass=f=1500,afade=t=out:st=0.05:d=0.2")
snd("stamp_hit","sine=f=110:d=0.18,afade=t=out:st=0.02:d=0.16,volume=0.9")
print("готово")
