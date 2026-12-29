"""Render original BlockKnight classic/pixel chess pieces. Requires Pillow only."""
from PIL import Image, ImageDraw, ImageFont, ImageFilter
from pathlib import Path
import math
ROOT=Path(__file__).resolve().parents[1]
OUT=ROOT/'src/main/resources/assets/blockknight/textures/gui/pieces'
OUT.mkdir(parents=True,exist_ok=True)
S=4;N=96;W=N*S
def coords(points):return [(round(x*S),round(y*S)) for x,y in points]
def bez(start,*segments):
    points=[start]; a=start
    for seg in segments:
        if len(seg)==2:
            points.append(seg);a=seg;continue
        b=(seg[0],seg[1]);c=(seg[2],seg[3]);d=(seg[4],seg[5])
        for i in range(1,25):
            t=i/24;u=1-t
            points.append((u*u*u*a[0]+3*u*u*t*b[0]+3*u*t*t*c[0]+t*t*t*d[0],u*u*u*a[1]+3*u*u*t*b[1]+3*u*t*t*c[1]+t*t*t*d[1]))
        a=d
    return points
def rgb(s):return tuple(int(s[i:i+2],16) for i in (0,2,4))
def make(piece,white):
    im=Image.new('RGBA',(W,W));d=ImageDraw.Draw(im)
    edge=rgb('28313B' if white else '121821')
    light=rgb('FFFCF3' if white else '626A74')
    mid=rgb('E7DECC' if white else '333C46')
    shadow=rgb('AFA591' if white else '171E26')
    detail=rgb('9B8B73' if white else '9AAAB6')
    glint=rgb('FFFFFF' if white else 'AEC0CD')
    def blend(a,b,t):return tuple(round(x*(1-t)+y*t) for x,y in zip(a,b))+(255,)
    gradient=Image.new('RGBA',(W,W))
    gd=ImageDraw.Draw(gradient)
    for y in range(W):
        row=y/W
        for x in range(W):
            # Broad solid fill, subtly illuminated from upper-left.
            t=max(0,min(1,.43*x/W+.38*row+.10*math.sin(x/W*math.pi)))
            v=blend(light,mid,min(1,t*1.35)) if t<.72 else blend(mid,shadow,(t-.72)/.28)
            gd.point((x,y),fill=v)
    def shape(p, solid=None, stroke=1.65):
        p=coords(p);mask=Image.new('L',(W,W));md=ImageDraw.Draw(mask);md.polygon(p,fill=255)
        if solid is None:im.paste(gradient,(0,0),mask)
        else:im.paste(solid+(255,),(0,0,W,W),mask)
        if stroke:
            d.line(p+[p[0]],fill=edge+(255,),width=round(stroke*S),joint='curve')
    def ellipse(x1,y1,x2,y2,solid=None,stroke=1.65):
        mask=Image.new('L',(W,W));ImageDraw.Draw(mask).ellipse((round(x1*S),round(y1*S),round(x2*S),round(y2*S)),fill=255)
        im.paste(gradient if solid is None else solid+(255,),(0,0) if solid is None else (0,0,W,W),mask)
        if stroke:d.ellipse((round(x1*S),round(y1*S),round(x2*S),round(y2*S)),outline=edge+(255,),width=round(stroke*S))
    def line(points,color=detail,width=1.3):
        d.line(coords(points),fill=color+(255,),width=max(1,round(width*S)),joint='curve')
    # Slim shadow underneath, no solid background.
    if white:d.ellipse((17*S,84*S,79*S,91*S), fill=(7,12,19,75))
    # Torso / neck varies by identity. Base visible and completely filled.
    if piece=='pawn':
        shape(bez((28,73),(35,66,39,55,39,45),(57,45),(57,55,61,66,68,73),(68,79),(28,79)),stroke=1.5)
        ellipse(33,20,63,50)
        ellipse(39,25,49,35,solid=glint,stroke=0)
        shape(bez((33,46),(40,44,56,44,63,46),(65,50),(61,53),(35,53),(31,50)),stroke=1.3)
    elif piece=='knight':
        shape(bez((25,73),(31,66,35,56,40,45),(34,51),(25,53),(17,48),(18,41),(29,29),(36,17),(39,9),(46,18),(52,12),(55,18),(68,22,75,32,77,45),(80,59,72,68,71,74),(71,80),(25,80)),stroke=1.8)
        shape(bez((54,20),(66,24,72,33,73,45),(74,52,71,61,67,66),(59,70),(54,68),(62,56,63,44,59,36),(56,29),(54,20)),shadow,stroke=0)
        line(bez((39,20),(39,23,35,28,33,34)),detail,1.5)
        ellipse(34,33,39,38,edge,0)
        ellipse(21,44,25,47,detail,0)
        line(bez((22,49),(27,49,33,45,36,43)),edge,1.1)
    elif piece=='rook':
        shape(bez((23,74),(32,67,34,53,34,41),(62,41),(62,53,64,67,73,74),(73,80),(23,80)),stroke=1.55)
        shape([(21,18),(33,18),(33,27),(41,27),(41,18),(55,18),(55,27),(63,27),(63,18),(75,18),(75,35),(66,45),(30,45),(21,35)],stroke=1.75)
        line([(24,35),(72,35)],detail,1.5)
        line([(36,50),(36,64)],glint,1.5)
    elif piece=='bishop':
        shape(bez((25,74),(35,65,39,53,39,43),(57,43),(57,53,61,65,71,74),(71,79),(25,79)),stroke=1.55)
        shape(bez((48,13),(55,18,67,28,67,36),(67,44,59,50,48,50),(37,50,29,44,29,36),(29,28,41,18,48,13)),stroke=1.7)
        shape([(50,16),(56,21),(40,38),(37,32)],shadow,0)
        line([(56,21),(41,36)],edge,2.3)
        ellipse(44,8,52,16)
        shape(bez((29,46),(39,44,57,44,67,46),(68,50),(64,54),(32,54),(28,50)),stroke=1.35)
    elif piece=='queen':
        shape(bez((25,74),(34,66,39,51,37,40),(59,40),(57,51,62,66,71,74),(71,80),(25,80)),stroke=1.5)
        shape(bez((22,20),(28,22,31,28,35,32),(35,14),(48,30),(48,12),(59,31),(65,14),(65,32),(74,20),(68,44),(64,50),(32,50),(28,44)),stroke=1.65)
        for x,y in [(22,20),(35,14),(48,12),(65,14),(74,20)]:
            ellipse(x-3.5,y-3.5,x+3.5,y+3.5)
        shape(bez((29,45),(39,43,57,43,67,45),(68,49),(64,53),(32,53),(28,49)),stroke=1.25)
        ellipse(45,35,51,41,solid=shadow,stroke=0)
    else: # King: distinct cross and rounded crown.
        shape(bez((24,74),(34,65,38,52,38,43),(58,43),(58,52,62,65,72,74),(72,80),(24,80)),stroke=1.65)
        shape([(44,8),(52,8),(52,15),(60,15),(60,22),(52,22),(52,32),(44,32),(44,22),(36,22),(36,15),(44,15)],stroke=1.6)
        shape(bez((29,49),(18,38,22,27,32,27),(39,26,44,31,48,35),(52,31,58,26,65,27),(75,27,78,38,67,49),(29,49)),stroke=1.8)
        line(bez((29,33),(38,30,45,40,48,44),(52,40,57,33,66,33)),detail,1.4)
        shape(bez((28,47),(39,45,57,45,68,47),(69,51),(65,55),(31,55),(27,51)),stroke=1.3)
    # Shared Staunton stepped foot, gently rounded corners.
    shape(bez((25,72),(22,73,20,76,20,79),(76,79),(76,76,74,73,71,72),(25,72)),stroke=1.45)
    shape(bez((20,79),(17,80,16,84,16,86),(19,89),(77,89),(80,86),(80,84,79,80,76,79),(20,79)),stroke=1.6)
    line([(22,82),(74,82)],glint,1.35)
    if not white:
        mask=im.getchannel('A').filter(ImageFilter.MaxFilter(9))
        rim=Image.new('RGBA',(W,W),(148,161,172,0));rim.putalpha(mask);rim.alpha_composite(im);im=rim
    return im.resize((96,96),Image.Resampling.LANCZOS)
names=['king','queen','rook','bishop','knight','pawn']
for side,white in [('white',True),('black',False)]:
    for piece in names:
        im=make(piece,white)
        im.save(OUT/f'{side}_{piece}.png')
        # A deliberately mild pixel look: 32 cells across, not a coarse 9x11 mask.
        pixel=im.resize((32,32),Image.Resampling.LANCZOS)
        pixel.save(OUT/f'pixel_{side}_{piece}.png')
# Sample sheets are for judging the actual art; no external textures.
sheet=Image.new('RGB',(768,458),'#172533');draw=ImageDraw.Draw(sheet)
try:font=ImageFont.truetype('/usr/share/fonts/truetype/dejavu/DejaVuSans.ttf',18)
except OSError:font=ImageFont.load_default()
draw.text((20,14),'BLOCKKNIGHT  /  CLASSIC',fill='#f5e3ca',font=font)
for i,p in enumerate(names):
    for j,s in enumerate(('white','black')):
        x=20+i*122;y=46+j*90
        draw.rectangle((x,y,x+87,y+87),fill=('#e1d2bb' if (i+j)%2==0 else '#677c70'))
        im=Image.open(OUT/f'{s}_{p}.png').resize((86,86),Image.Resampling.LANCZOS)
        sheet.paste(im,(x+1,y+1),im)
draw.text((20,237),'PIXEL+  /  32 PX SILHOUETTES',fill='#f5e3ca',font=font)
for i,p in enumerate(names):
    for j,s in enumerate(('white','black')):
        x=20+i*122;y=267+j*90
        draw.rectangle((x,y,x+87,y+87),fill=('#d4dce5' if (i+j)%2==0 else '#526783'))
        im=Image.open(OUT/f'pixel_{s}_{p}.png').resize((86,86),Image.Resampling.NEAREST)
        sheet.paste(im,(x+1,y+1),im)
sheet.save(ROOT/'docs/piece-preview.png')
