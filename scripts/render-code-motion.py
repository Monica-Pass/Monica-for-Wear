"""Package native emulator captures as a local-only animation; never synthesize UI frames."""
from pathlib import Path
from PIL import Image, ImageDraw

folder=Path(__file__).resolve().parents[1]/'docs/design/device/verification'
frames=[Image.open(p).convert('RGB') for p in sorted((folder/'motion').glob('frame-*.png'))]
assert len(frames)==32, 'Run CodePresentationTest before rendering'
frames[0].save(folder/'code-expressive-motion.gif',save_all=True,append_images=frames[1:],duration=160,loop=0)
sheet=Image.new('RGB',(384*4,384),'black')
for i,index in enumerate((0,8,16,24)):
    sheet.paste(frames[index],(384*i,0))
sheet.save(folder/'code-expressive-sequence.png')
print('Saved 32 native frames as GIF and four-frame contact sheet')
