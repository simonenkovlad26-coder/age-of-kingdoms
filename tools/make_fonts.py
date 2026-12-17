"""Podkova (SIL OFL) з пакета @fontsource/podkova -> ttf + описи шрифтів Minecraft. Аргумент: тека files пакета."""
import json, pathlib, sys
from fontTools.ttLib import TTFont
o=pathlib.Path(__file__).parents[1]/'src/main/resources/assets/age_of_kingdoms/font'; o.mkdir(parents=True,exist_ok=True)
for s in('cyrillic','latin'):
    for w in('500','700'):
        f=TTFont(f'{sys.argv[1]}/podkova-{s}-{w}-normal.woff2'); f.flavor=None; f.save(o/f'podkova_{s}_{w}.ttf')
        if s=='cyrillic': print(w,'немає:',[c for c in 'іїєґІЇЄҐёы' if ord(c) not in f.getBestCmap()])
for n,w,sz in(('ui','500',10.5),('ui_bold','700',11.0),('title','700',18.0)):
    (o/f'{n}.json').write_text(json.dumps({"providers":[{"type":"ttf","file":f"age_of_kingdoms:podkova_{s}_{w}.ttf","size":sz,"oversample":6.0,"shift":[0,0.5]} for s in('latin','cyrillic')]+[{"type":"reference","id":"minecraft:default"}]}))
