"""Original faceted chess evaluation badges; no external artwork."""
from PIL import Image, ImageDraw
from pathlib import Path
import math
out=Path(__file__).resolve().parents[1]/'src/main/resources/assets/chessmc/textures/gui/badges'
out.mkdir(parents=True,exist_ok=True)
colors={'brilliant':'28BBA3','great':'779FC5','best':'88BA50','excellent':'9ABF63','good':'79965B','book':'CDA17D','forced':'91AA84','inaccuracy':'FFD02E','mistake':'FFA457','miss':'FF7973','missed_win':'D8A911','blunder':'FF3D32'}
for key,color in colors.items():
 im=Image.new('RGBA',(144,144)); d=ImageDraw.Draw(im)
 def polygon(points,fill):d.polygon([(x*3,y*3) for x,y in points],fill)
 def line(points,width=4):d.line([(x*3,y*3) for x,y in points],fill='white',width=width*3,joint='curve')
 def rect(x,y,w,h):d.rounded_rectangle((x*3,y*3,(x+w)*3,(y+h)*3),radius=2*3,fill='white')
 polygon([(10,2),(38,2),(46,10),(46,38),(38,46),(10,46),(2,38),(2,10)],'#'+color)
 polygon([(10,2),(38,2),(46,10),(2,10)],'#'+color+'DD')
 def bang(x):rect(x,10,5,19);rect(x,33,5,5)
 def question(x):
  line([(x,15),(x+3,11),(x+9,11),(x+12,15),(x+12,19),(x+6,24),(x+6,28)],4);rect(x+4,33,5,5)
 if key=='brilliant':bang(15);bang(28)
 elif key=='great':bang(22)
 elif key=='blunder':question(9);question(26)
 elif key=='mistake':question(17)
 elif key=='inaccuracy':question(10);bang(29)
 elif key=='miss':line([(14,14),(34,34)],6);line([(34,14),(14,34)],6)
 elif key=='missed_win':rect(11,21,26,6)
 elif key=='good':line([(12,24),(20,33),(36,15)],6)
 elif key=='excellent':line([(9,23),(16,30),(28,17)],4);line([(21,31),(27,37),(39,22)],4)
 elif key=='best':
  polygon([(24+math.cos(-math.pi/2+i*math.pi/5)*(16 if i%2==0 else 7),24+math.sin(-math.pi/2+i*math.pi/5)*(16 if i%2==0 else 7)) for i in range(10)],'white')
 elif key=='book':
  polygon([(9,12),(21,15),(21,36),(9,33)],'white');polygon([(27,15),(39,12),(39,33),(27,36)],'white')
 elif key=='forced':polygon([(10,20),(27,20),(27,11),(39,24),(27,37),(27,28),(10,28)],'white')
 im.resize((48,48),Image.Resampling.LANCZOS).save(out/(key+'.png'))
