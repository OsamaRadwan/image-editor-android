from pathlib import Path
from hashlib import sha256
import json, shutil, time
repo=Path(__file__).resolve().parents[2]
root=repo/"qa-local/devicecheck/assets"
root.mkdir(parents=True, exist_ok=True)
src=repo/"app/src/androidTest/assets/fixtures"
for variant,tag in [(12,'12'),(48,'48')]:
    file=src/f'lake-{tag}mp.jpg'
    name="StillframeQA71c"+tag
    folder='58fa5ebd-5011-44a0-bc77-3b8878392f'+tag
    dest=root/(tag+'.jpg')
    shutil.copyfile(file,dest)
    scale=1 if variant==12 else 2
    size={'w':4000*scale,'h':3000*scale}
    meta=dict(name=name+'.jpg',mime='image/jpeg',bytes=file.stat().st_size,fingerprint=sha256(file.read_bytes()).hexdigest(),raw=size,upright=size,orientation=1,alpha=False)
    def pt(x,y):return dict(x=x*scale,y=y*scale)
    def obj(k,x,y,w,h,weight,color,**opts):
        return dict(kind=k,at=pt(x,y),width=w*scale,height=h*scale,weight=weight*scale,color=color,**opts)
    objs=[obj('TEXT',2000,1050,3360,300,200,-1,bold=True,text='Stillframe 12\nمرحبا بالعالم • ٢٠٢٦')]
    for i in range(10):
        objs.append(obj('STROKE',844,1578+i*56,1248,156,18,-256,opacity=80,points=[pt(-624+j*32,-78+j*4) for j in range(40)]))
    objs.append(obj('ARROW',2800,2100,800,140,35,-65536,angle=-22))
    objs.append(obj('ELLIPSE',1000,540,600,320,25,-16711681))
    for i,m in enumerate(objs):m['id']='probe-'+str(i)
    recipe=dict(objects=objs,filter='SOFT',strength=70,adjustments=dict(brightness=5,contrast=-7,saturation=9,warmth=25,tint=12))
    project=dict(id=folder,name=name,source=meta,recipe=recipe,schema=2,revision=1,savedRevision=1,created=int(1000*time.time()),modified=int(1000*time.time()))
    (root/(tag+'.json')).write_text(json.dumps(project,ensure_ascii=False),encoding='utf-8')
