"""Original pixel-block avatars; no downloaded skins, game textures or logos."""
from pathlib import Path
from PIL import Image, ImageDraw
import random

root = Path(__file__).resolve().parents[1] / 'src/main/resources/assets/chessmc'
out = root / 'textures/gui/avatars'
out.mkdir(parents=True, exist_ok=True)
# Three faces of an isometric cube, each painted from our own palette.
schemes = [
    ('grass', (104, 177, 79), (135, 95, 62), (106, 70, 46), (81, 149, 61)),
    ('stone', (153, 159, 164), (112, 122, 133), (78, 92, 107), (190, 195, 202)),
    ('copper', (223, 145, 99), (167, 83, 53), (119, 63, 54), (97, 173, 148)),
    ('lapis', (78, 135, 220), (42, 88, 165), (29, 59, 126), (125, 199, 245)),
    ('amber', (239, 194, 91), (201, 138, 39), (147, 89, 25), (255, 230, 131)),
    ('wood', (199, 167, 113), (125, 91, 56), (86, 61, 43), (227, 198, 142)),
    ('moss', (151, 191, 100), (73, 123, 83), (42, 87, 72), (194, 212, 120)),
    ('amethyst', (190, 136, 226), (128, 81, 177), (83, 53, 125), (238, 190, 255)),
]
faces = [
    [(3,8),(16,1),(28,8),(16,15)],
    [(3,8),(16,15),(16,30),(3,23)],
    [(16,15),(28,8),(28,23),(16,30)],
]
for idx, (name, top, left, right, spark) in enumerate(schemes):
    rng = random.Random(42681+idx)
    im = Image.new('RGBA',(32,32))
    d = ImageDraw.Draw(im)
    for face, color in zip(faces, [top,left,right]):
        mask = Image.new('1',(32,32))
        ImageDraw.Draw(mask).polygon(face,fill=1)
        d.polygon(face,fill=(*color,255))
        for y in range(2,30,2):
            for x in range(2,30,2):
                if not all(mask.getpixel((xx,yy)) for xx in [x,x+1] for yy in [y,y+1]):
                    continue
                if rng.randrange(4)==0:
                    adj = rng.choice((-21,-13,15,24))
                    c = tuple(max(0,min(255,k+adj)) for k in color)
                    if idx in (1,2,3,4,6,7) and rng.randrange(4)==0:
                        c = spark
                    if idx==0 and color!=top and y<12+(x-3)//2:
                        c=spark
                    d.rectangle((x,y,x+1,y+1),fill=(*c,255))
    d.line(faces[0]+[faces[0][0]],fill=(35,49,47,255),width=1)
    d.line(faces[1]+[faces[1][0]],fill=(35,49,47,255),width=1)
    d.line(faces[2]+[faces[2][0]],fill=(35,49,47,255),width=1)
    # small light on the top edge, keeping the cube readable at 14px
    d.line([(4,8),(16,2),(27,8)],fill=tuple(min(255,k+35) for k in top)+(255,),width=1)
    im.save(out / f'{name}.png')
# Mod icon: original chess knight over a green cube, using already-authored piece sprite.
icon = Image.new('RGBA',(96,96),(18,29,38,255))
draw=ImageDraw.Draw(icon)
draw.rounded_rectangle((3,3,92,92),radius=14,fill=(29,46,54,255),outline=(108,177,91,255),width=3)
cube=Image.open(out/'grass.png').resize((78,78),Image.Resampling.NEAREST)
icon.alpha_composite(cube,(9,9))
knight=Image.open(root/'textures/gui/pieces/white_knight.png').convert('RGBA').resize((60,60),Image.Resampling.LANCZOS)
icon.alpha_composite(knight,(18,17))
icon.save(root/'icon.png')
