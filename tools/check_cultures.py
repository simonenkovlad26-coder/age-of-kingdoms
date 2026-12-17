"""Перевірка файлів культур: python3 tools/check_cultures.py"""
import json,sys,pathlib,re
root=pathlib.Path(__file__).parents[1]/'src/main/resources'
d=root/'data/age_of_kingdoms/aok_culture'; tx=root/'assets/age_of_kingdoms/textures/block'
MOD={"melee","ranged","fortification_defense","siege","cavalry","mining","crafts","agriculture","army_affordability","city_affordability"}
ROLES={"militia","infantry","ranged","elite","siege","commander"}
def lum(h):
    v=[int(h[i:i+2],16)/255 for i in(1,3,5)]; v=[c/12.92 if c<=.04045 else((c+.055)/1.055)**2.4 for c in v]; return .2126*v[0]+.7152*v[1]+.0722*v[2]
err=[]; seen={}
fs=sorted(d.glob('*.json'))
for f in fs:
    c=json.loads(f.read_text('utf8')); n=f.stem
    def ck(ok,m):
        if not ok: err.append(f'{n}: {m}')
    ck(set(c['modifiers'])==MOD,'набір модифікаторів'); ck(sum(c['modifiers'].values())==0,'сума модифікаторів не нуль')
    ck(set(c['units'])==ROLES,'ролі війська')
    h=c['heraldry']; a,b=sorted((lum(h['background']),lum(h['charge'])),reverse=True); ck((a+.05)/(b+.05)>=3,'знак погано видно')
    for t in('flag','shield'): ck((tx/f'{n}_{t}.png').exists(),f'немає текстури {t}')
    ck(h['symbol'] not in seen,'символ уже зайнятий'); seen[h['symbol']]=n
    for g in('male','female'): ck(len(c['names'][g])>=12 and len(set(c['names'][g]))==len(c['names'][g]),f'імена {g}')
    blob=json.dumps({k:v for k,v in c.items() if k!='forbidden'},ensure_ascii=False).lower()
    for w in c['forbidden']['ids']: ck(not re.search(rf'"{w}"',blob),f'заборонений предмет {w}')
    ck(set(c['food']['staples'])<=set(c['food']['produced']+c['food']['imported']),'основна їжа без джерела')
ck=len(fs)==4 or err.append('має бути 4 культури')
print('\n'.join(err) or f'{len(fs)} культури перевірено, помилок немає'); sys.exit(bool(err))
