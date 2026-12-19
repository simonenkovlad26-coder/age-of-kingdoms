"""Генерує текстури, моделі, мови, рецепти. Запуск: python3 tools/gen_assets.py"""
import json, math, pathlib, shutil, sys
import numpy as np, cv2
sys.path.insert(0, str(pathlib.Path(__file__).parent))
from emblem import flag, shield, em, KS
NS='age_of_kingdoms'; R=pathlib.Path(__file__).parents[1]/'src/main/resources'; A=R/f'assets/{NS}'; D=R/f'data/{NS}'
for d in ('blockstates','models','items','lang','textures/block','textures/item','textures/entity','textures/gear'): shutil.rmtree(A/d, ignore_errors=True)
for d in ('recipe','loot_table'): shutil.rmtree(D/d, ignore_errors=True)
shutil.rmtree(R/'data/minecraft', ignore_errors=True); shutil.rmtree(A/'textures/heraldry', ignore_errors=True)
def js(p,o): p.parent.mkdir(parents=True,exist_ok=True); p.write_text(json.dumps(o,ensure_ascii=False,indent=1),'utf8')
def png(p,a):
    p=A/'textures'/(p+'.png'); p.parent.mkdir(parents=True,exist_ok=True); a=np.clip(a,0,255).astype(np.uint8)
    cv2.imwrite(str(p), cv2.cvtColor(a, cv2.COLOR_RGBA2BGRA if a.shape[2]==4 else cv2.COLOR_RGB2BGR))
def tex(c,v=.1,seed=0,kind=None,n=16):
    r=np.random.default_rng(seed); t=np.ones((n,n,4))*255; f=1+(r.random((n,n))-.5)*2*v; c=np.array(c,float)
    if kind=='plank':
        for y in range(n):
            if y%4==3: f[y]*=.68
        for q in range(4): f[q*4:q*4+3,(q*7+3)%16]*=.75
    if kind=='bark': f*=np.repeat(.78+.4*r.random((1,n)),n,0)
    if kind=='rings':
        y,x=np.mgrid[0:n,0:n]; d=np.maximum(abs(x-7.5),abs(y-7.5)); f*=np.where(d>7,.5,np.where(d.astype(int)%2,1.0,.82))
    if kind=='shingle':
        for y in range(n):
            if y%4==3: f[y]*=.55
            if y%4==0: f[y]*=1.12
            for x in range(n):
                if (x+(y//4)*2)%4==0: f[y,x]*=.72
    if kind=='stone': f*=.93+.14*np.kron(r.random((8,4)),np.ones((2,4)))
    if kind=='brick':
        for y in range(n):
            for x in range(n):
                if y%8==7 or (x+(y//8)*8)%16==15: f[y,x]*=.8
    t[...,:3]=np.clip(c*f[...,None],0,255); return t
TX={}
TX['nord_shingles']=tex((104,92,80),.1,13,'shingle'); TX['clay_tiles']=tex((168,78,54),.1,42,'shingle'); TX['kawara_tiles']=tex((66,72,86),.08,44,'shingle'); TX['roman_tiles']=tex((190,98,58),.1,45,'shingle')
t=tex((110,76,48),.08,9,'bark')
for y in range(16):
    for x in range(16):
        a=7.5+3.6*math.sin(y*math.pi/8); b=7.5-3.6*math.sin(y*math.pi/8)
        if abs(x-a)<1.1: t[y,x,:3]=(206,156,72)
        elif abs(x-b)<1.1: t[y,x,:3]=(176,120,58)
        if x in(0,15): t[y,x,:3]*=.6
TX['carved_timber']=t; TX['carved_timber_top']=tex((150,110,70),.07,7,'rings')
TX['plaster']=tex((226,217,196),.035,40)
beam=tex((74,50,34),.08,41,'bark')
for nm,dg in(('timber_frame',0),('timber_frame_left',1),('timber_frame_right',2)):
    t=TX['plaster'].copy()
    for y in range(16):
        for x in range(16):
            if y<3 or y>12 or x<2 or x>13 or (dg==1 and abs(x-y)<1.5) or (dg==2 and abs(15-x-y)<1.5): t[y,x]=beam[y,x]
    TX[nm]=t
TX['marble']=tex((224,219,208),.03,43,'brick'); t=tex((226,221,210),.025,48)
for x in range(16): t[:,x,:3]*= (.8 if x%4==3 else 1.02 if x%4==1 else .95)
TX['marble_pillar']=t; TX['marble_pillar_top']=tex((224,219,208),.03,49,'rings')
t=tex((238,232,214),.02,50)
for y in range(16):
    for x in range(16):
        if x in(0,15) or y in(0,15) or x in(5,10) or y in(5,10): t[y,x,:3]=(84,58,40)
TX['shoji']=t
TX['settlement_table_top']=tex((128,88,54),.08,60,'plank'); t=TX['settlement_table_top']; t[3:13,3:13,:3]=tex((226,208,166),.05,61)[3:13,3:13,:3]
for (y,x) in [(5,5),(5,6),(5,7),(7,5),(7,6),(7,7),(7,8),(7,9),(9,5),(9,6),(9,7)]: t[y,x,:3]=(92,60,40)
t[9:12,9:12,:3]=(168,42,36)
t=tex((110,74,46),.08,62,'plank'); t[:2,:,:3]=(74,48,30); t[14:,:,:3]=(74,48,30); t[:,[0,1,14,15],:3]=(84,56,34); t[5:10,5:11,:3]=(60,40,28); t[7,7:9,:3]=(220,170,66); TX['settlement_table_side']=t
for k,v in TX.items(): png(f'block/{k}',v)
for k in KS:
    png(f'block/{k}_flag',flag(k)); png(f'block/{k}_shield',shield(k)); png(f'gui/{k}_flag',flag(k)); png(f'gear/{k}_shield',shield(k))
back=shield('nord').copy(); m=back[...,3]>0; back[m,:3]=tex((104,72,46),.1,70,'plank',48)[m][:,:3] if False else (104,72,46); png('block/shield_back',back)
M=lambda p:f'{NS}:block/{p}'
TEXT={}  # key -> (uk, ru, en)
def lang(key,uk,ru,en): TEXT[key]=(uk,ru,en)
def item_def(n,model): js(A/f'items/{n}.json',{'model':{'type':'minecraft:model','model':model}})
def drop(n,slab=False):
    e={'type':'minecraft:item','name':f'{NS}:{n}'}
    if slab: e['functions']=[{'function':'minecraft:set_count','count':2,'add':False,'conditions':[{'condition':'minecraft:block_state_property','block':f'{NS}:{n}','properties':{'type':'double'}}]},{'function':'minecraft:explosion_decay'}]
    js(D/f'loot_table/blocks/{n}.json',{'type':'minecraft:block','pools':[{'rolls':1,'entries':[e],'conditions':[] if slab else [{'condition':'minecraft:survives_explosion'}]}]})
mine={'pickaxe':[],'axe':[]}
def cube(n,tool,names): 
    js(A/f'models/block/{n}.json',{'parent':'minecraft:block/cube_all','textures':{'all':M(n)}}); js(A/f'blockstates/{n}.json',{'variants':{'':{'model':M(n)}}}); item_def(n,M(n)); drop(n); mine[tool].append(f'{NS}:{n}'); lang(f'block.{NS}.{n}',*names)
def pillar(n,tool,names):
    tx={'end':M(n+'_top'),'side':M(n)}
    js(A/f'models/block/{n}.json',{'parent':'minecraft:block/cube_column','textures':tx}); js(A/f'models/block/{n}_horizontal.json',{'parent':'minecraft:block/cube_column_horizontal','textures':tx})
    js(A/f'blockstates/{n}.json',{'variants':{'axis=y':{'model':M(n)},'axis=z':{'model':M(n+'_horizontal'),'x':90},'axis=x':{'model':M(n+'_horizontal'),'x':90,'y':90}}}); item_def(n,M(n)); drop(n); mine[tool].append(f'{NS}:{n}'); lang(f'block.{NS}.{n}',*names)
def stairs_slab(n,tool,sn,ln):
    tx={'bottom':M(n),'top':M(n),'side':M(n)}; s,l=n+'_stairs',n+'_slab'
    for suf,par in(('','stairs'),('_inner','inner_stairs'),('_outer','outer_stairs')): js(A/f'models/block/{s}{suf}.json',{'parent':f'minecraft:block/{par}','textures':tx})
    v={}; base={'east':0,'south':90,'west':180,'north':270}
    for f,y in base.items():
        for half in('bottom','top'):
            for sh in('straight','inner_left','inner_right','outer_left','outer_right'):
                r=y+(0 if sh=='straight' else (-90 if sh.endswith('left') else 0) if half=='bottom' else (0 if sh.endswith('left') else 90)); o={'model':M(s+('' if sh=='straight' else '_inner' if 'inner' in sh else '_outer'))}
                if half=='top': o['x']=180
                if r%360: o['y']=r%360
                if half=='top' or r%360: o['uvlock']=True
                v[f'facing={f},half={half},shape={sh}']=o
    js(A/f'blockstates/{s}.json',{'variants':v}); item_def(s,M(s)); drop(s); mine[tool].append(f'{NS}:{s}'); lang(f'block.{NS}.{s}',*sn)
    js(A/f'models/block/{l}.json',{'parent':'minecraft:block/slab','textures':tx}); js(A/f'models/block/{l}_top.json',{'parent':'minecraft:block/slab_top','textures':tx})
    js(A/f'blockstates/{l}.json',{'variants':{'type=bottom':{'model':M(l)},'type=top':{'model':M(l+'_top')},'type=double':{'model':M(n)}}}); item_def(l,M(l)); drop(l,True); mine[tool].append(f'{NS}:{l}'); lang(f'block.{NS}.{l}',*ln)
    shaped(s,['#  ','## ','###'],{'#':f'{NS}:{n}'},4); shaped(l,['###'],{'#':f'{NS}:{n}'},6)
def shaped(out,pat,key,count=1,name=None): js(D/f'recipe/{name or out}.json',{'type':'minecraft:crafting_shaped','category':'building','pattern':pat,'key':key,'result':{'id':f'{NS}:{out}','count':count}})
cube('nord_shingles','axe',('Нордський гонт','Нордский гонт','Norse Shingles')); cube('clay_tiles','pickaxe',('Англійська черепиця','Английская черепица','English Clay Tiles')); cube('roman_tiles','pickaxe',('Римська черепиця','Римская черепица','Roman Tiles')); cube('kawara_tiles','pickaxe',('Черепиця кавара','Черепица кавара','Kawara Tiles')); cube('marble','pickaxe',('Мармур','Мрамор','Marble'))
for n,tool,a,b,c in(('nord_shingles','axe','нордського гонту','нордского гонта','Norse Shingle'),('clay_tiles','pickaxe','англійської черепиці','английской черепицы','English Tile'),('roman_tiles','pickaxe','римської черепиці','римской черепицы','Roman Tile'),('kawara_tiles','pickaxe','черепиці кавара','черепицы кавара','Kawara'),('marble','pickaxe','мармуру','мрамора','Marble')):
    stairs_slab(n,tool,(f'Сходи з {a}',f'Ступени из {b}',f'{c} Stairs'),(f'Плита з {a}',f'Плита из {b}',f'{c} Slab'))
pillar('carved_timber','axe',('Різьблений брус','Резной брус','Carved Timber')); pillar('marble_pillar','pickaxe',('Мармурова колона','Мраморная колонна','Marble Column'))
cube('plaster','pickaxe',('Білий тиньк','Белая штукатурка','White Plaster')); cube('timber_frame','axe',('Фахверк','Фахверк','Timber Frame'))
for q in('left','right'): js(A/f'models/block/timber_frame_{q}.json',{'parent':'minecraft:block/cube_all','textures':{'all':M('timber_frame_'+q)}})
js(A/'blockstates/timber_frame.json',{'variants':{'':[{'model':M('timber_frame'),'weight':6},{'model':M('timber_frame_left')},{'model':M('timber_frame_right')}]}})
cube('shoji','axe',('Сьодзі','Сёдзи','Shoji Panel'))
shaped('nord_shingles',['##','##'],{'#':'minecraft:spruce_slab'},4); shaped('clay_tiles',['##','##'],{'#':'minecraft:brick'},4); shaped('roman_tiles',['#s','s#'],{'#':'minecraft:terracotta','s':'minecraft:brick'},4); shaped('kawara_tiles',['##','##'],{'#':'minecraft:deepslate_tile_slab'},4)
shaped('marble',['##','##'],{'#':'minecraft:polished_diorite'},4); shaped('marble_pillar',['#','#'],{'#':f'{NS}:marble'},2); shaped('carved_timber',['#','#'],{'#':'minecraft:spruce_log'},2); shaped('plaster',['##','##'],{'#':'minecraft:calcite'},4); shaped('plaster',['cs','sc'],{'c':'minecraft:clay_ball','s':'minecraft:sand'},4,'plaster_from_clay'); shaped('timber_frame',[' # ','#p#',' # '],{'#':'minecraft:stick','p':f'{NS}:plaster'},1); shaped('shoji',['#p#','ppp','#p#'],{'#':'minecraft:stick','p':'minecraft:paper'},4)
# settlement table
js(A/'models/block/settlement_table.json',{'parent':'minecraft:block/cube_bottom_top','textures':{'top':M('settlement_table_top'),'bottom':M('settlement_table_side'),'side':M('settlement_table_side')}})
js(A/'blockstates/settlement_table.json',{'variants':{'':{'model':M('settlement_table')}}}); item_def('settlement_table',M('settlement_table')); mine['axe'].append(f'{NS}:settlement_table'); lang(f'block.{NS}.settlement_table','Стіл старости','Стол старосты','Steward\'s Table')
CN={'nord':('Норди','Норды','Norse','нордів','нордов'),'english':('Англійці','Англичане','English','англійців','англичан'),'roman':('Римляни','Римляне','Romans','римлян','римлян'),'japanese':('Японці','Японцы','Japanese','японців','японцев')}
rot={'north':0,'east':90,'south':180,'west':270}
def face(uv,t): return {'uv':uv,'texture':t}
for k in KS:
    lang(f'culture.{NS}.{k}',*CN[k][:3])
    # banner: pole + flag sheet reaching over one block to the side
    fl=[8,-1+6,7.9]; w=24
    if k in('nord','english'): x0,x1=9,33-1+0; x1=32; 
    else: x0,x1=-4,20
    h=(x1-x0); y1=31; y0=y1-h
    zz=8 if k in('nord','english') else 6.4
    els=[{'from':[7,-0,7],'to':[9,32,9],'faces':{f:face([6,0,10,16],'#pole') for f in('north','south','east','west','up','down')}},
         {'from':[x0,y0,zz],'to':[x1,y1,zz+.05],'shade':False,'faces':{'north':face([16,0,0,16],'#flag'),'south':face([0,0,16,16],'#flag')}}]
    if k=='nord': els[1]['faces']['north']=face([16,0,0,16],'#flag')
    js(A/f'models/block/{k}_banner.json',{'ambientocclusion':False,'render_type':'minecraft:cutout','textures':{'pole':'minecraft:block/stripped_spruce_log' if k!='japanese' else 'minecraft:block/stripped_dark_oak_log','flag':M(k+'_flag'),'particle':'minecraft:block/spruce_planks'},'elements':els})
    js(A/f'blockstates/{k}_banner.json',{'variants':{f'facing={f}':({'model':M(k+'_banner')}|({'y':y} if y else {})) for f,y in rot.items()}})
    for suf,a,b in(('shield',0,16),('crest',-8,24)):
        js(A/f'models/block/{k}_{suf}.json',{'ambientocclusion':False,'render_type':'minecraft:cutout','textures':{'front':M(k+'_shield'),'particle':'minecraft:block/spruce_planks'},'elements':[{'from':[a,a,14.6],'to':[b,b,14.65],'faces':{'north':face([0,0,16,16],'#front'),'south':face([16,0,0,16],'#front')}}]})
        js(A/f'blockstates/{k}_{suf}.json',{'variants':{f'facing={f}':({'model':M(f'{k}_{suf}')}|({'y':y} if y else {})) for f,y in rot.items()}})
        drop(f'{k}_{suf}'); mine['axe'].append(f'{NS}:{k}_{suf}')
    drop(k+'_banner'); mine['axe'].append(f'{NS}:{k}_banner')
    png(f'item/{k}_banner',flag(k)); png(f'item/{k}_shield',shield(k)); e=np.zeros((20,20,4)); s=shield(k); png(f'item/{k}_crest',s)
    for suf in('banner','shield','crest'):
        js(A/f'models/item/{k}_{suf}.json',{'parent':'minecraft:item/generated','textures':{'layer0':f'{NS}:item/{k}_{suf}'}}); item_def(f'{k}_{suf}',f'{NS}:item/{k}_{suf}')
    g,r=CN[k][3:]
    # Бойовий щит: та сама емблема, тримається в руці й справді блокує удари.
    rest={'thirdperson_righthand':{'rotation':[0,-90,0],'translation':[0,1,-1],'scale':[1.1,1.1,1.1]},
          'firstperson_righthand':{'rotation':[0,-15,0],'translation':[1,1,-1],'scale':[0.7,0.7,0.7]}}
    block={'thirdperson_righthand':{'rotation':[0,-30,0],'translation':[-3,3,1],'scale':[1.1,1.1,1.1]},
           'firstperson_righthand':{'rotation':[0,0,0],'translation':[-4,3,-2],'scale':[0.8,0.8,0.8]}}
    for suf,d in(('',rest),('_blocking',block)):
        js(A/f'models/item/{k}_war_shield{suf}.json',{'parent':'minecraft:item/generated','textures':{'layer0':f'{NS}:item/{k}_war_shield'},'display':d})
    png(f'item/{k}_war_shield',shield(k))
    js(A/f'items/{k}_war_shield.json',{'model':{'type':'minecraft:condition','property':'minecraft:using_item',
        'on_false':{'type':'minecraft:model','model':f'{NS}:item/{k}_war_shield'},'on_true':{'type':'minecraft:model','model':f'{NS}:item/{k}_war_shield_blocking'}}})
    lang(f'item.{NS}.{k}_war_shield',f'Бойовий щит {g}',f'Боевой щит {r}',f'{CN[k][2]} Shield')
    shaped(f'{k}_war_shield',['pwp','pip',' p '],{'p':'#minecraft:planks','w':'minecraft:leather','i':'minecraft:iron_ingot'})
    lang(f'block.{NS}.{k}_banner',f'Знамено {g}',f'Знамя {r}',f'{CN[k][2]} Banner'); lang(f'block.{NS}.{k}_shield',f'Настінний щит {g}',f'Настенный щит {r}',f'{CN[k][2]} Wall Shield'); lang(f'block.{NS}.{k}_crest',f'Великий щит {g}',f'Большой щит {r}',f'{CN[k][2]} Great Crest')
    wool={'nord':'blue','english':'green','roman':'red','japanese':'white'}[k]
    shaped(f'{k}_banner',['sww','sww','s  '],{'s':'minecraft:stick','w':f'minecraft:{wool}_wool'}); shaped(f'{k}_shield',['pwp','ppp',' p '],{'p':'minecraft:oak_planks','w':f'minecraft:{wool}_wool'}); shaped(f'{k}_crest',['##','##'],{'#':f'{NS}:{k}_shield'})
# items
def coin(c,edge):
    a=np.zeros((16,16,4))
    for y in range(16):
        for x in range(16):
            d=math.hypot(x-7.5,y-7.5)
            if d<6.3: a[y,x]=(*[v*(.72 if d>5.2 else 1.15 if x+y<12 else .95) for v in c],255)
    for (y,x) in[(5,7),(5,8),(6,6),(6,9),(7,6),(7,9),(8,7),(8,8),(9,6),(9,9),(10,6),(10,9)]: a[y,x,:3]=edge
    return a
for n,c,e,nm in(('copper_coin',(201,118,74),(128,66,38),('Мідна монета','Медная монета','Copper Coin')),('silver_coin',(200,207,214),(118,126,136),('Срібна монета','Серебряная монета','Silver Coin')),('gold_coin',(236,184,66),(150,104,26),('Золота монета','Золотая монета','Gold Coin'))):
    png(f'item/{n}',coin(c,e)); js(A/f'models/item/{n}.json',{'parent':'minecraft:item/generated','textures':{'layer0':f'{NS}:item/{n}'}}); item_def(n,f'{NS}:item/{n}'); lang(f'item.{NS}.{n}',*nm)
for a,b in(('copper_coin','silver_coin'),('silver_coin','gold_coin')):
    js(D/f'recipe/{b}_up.json',{'type':'minecraft:crafting_shapeless','ingredients':[f'{NS}:{a}']*9,'result':{'id':f'{NS}:{b}','count':1}}) if False else None
def scroll(mark,c=(222,200,154)):
    a=np.zeros((16,16,4)); a[2:14,3:13]=(*c,255); a[1:3,2:14]=(*[v*.82 for v in c],255); a[13:15,2:14]=(*[v*.75 for v in c],255); a[2:14,3]=(*[v*.88 for v in c],255)
    for y,r in enumerate(mark):
        for x,ch in enumerate(r):
            if ch!='.': a[4+y,5+x,:3]={'#':(88,56,38),'r':(168,42,36),'b':(44,84,136),'y':(206,150,50)}[ch]
    return a
for k in KS:
    a=scroll(['......']*6); e=cv2.resize(shield(k).astype(np.float32),(9,9),interpolation=cv2.INTER_AREA); 
    for y in range(9):
        for x in range(9):
            if e[y,x,3]>140: a[3+y,4+x,:3]=e[y,x,:3]
    n='charter_'+k; png(f'item/{n}',a); js(A/f'models/item/{n}.json',{'parent':'minecraft:item/generated','textures':{'layer0':f'{NS}:item/{n}'}}); item_def(n,f'{NS}:item/{n}')
    lang(f'item.{NS}.{n}',f'Грамота засновника: {CN[k][0].lower()}',f'Грамота основателя: {CN[k][1].lower()}',f'Founding Charter: {CN[k][2]}')
    mat={'nord':'spruce_log','english':'oak_log','roman':'stone_bricks','japanese':'bamboo'}[k]
    js(D/f'recipe/{n}.json',{'type':'minecraft:crafting_shapeless','category':'misc','ingredients':['minecraft:paper','#minecraft:coals',f'minecraft:{mat}','minecraft:bread'],'result':{'id':f'{NS}:{n}','count':1}})
B={'house':(('..##..','.####.','######','.#..#.','.#..#.','.####.'),('Дім','Дом','House')),'farm':(('y.y.y.','y.y.y.','######','y.y.y.','y.y.y.','######'),('Ферма','Ферма','Farm')),'bakery':(('..##..','.####.','######','######','.####.','......'),('Пекарня','Пекарня','Bakery')),
'lumber_camp':(('##..##','.####.','..##..','..##..','.#..#.','#....#'),('Табір лісорубів','Лагерь лесорубов','Lumber Camp')),'mine':(('.####.','#.##.#','..##..','..##..','..##..','..##..'),('Шахта','Шахта','Mine')),'smithy':(('######','.#####','..###.','...##.','..####','.#####'),('Кузня','Кузница','Smithy')),
'market':(('rrbbrr','rrbbrr','#....#','#.yy.#','######','#....#'),('Ринок','Рынок','Market')),'barracks':(('rr..rr','rrrrrr','rrrrrr','.rrrr.','.rrrr.','..rr..'),('Казарма','Казарма','Barracks')),'town_hall':(('..yy..','.yyyy.','######','.#..#.','.####.','######'),('Ратуша','Ратуша','Town Hall')),
'well':(('######','#....#','.#..#.','.####.','.#bb#.','.####.'),('Колодязь','Колодец','Well')),'warehouse':(('..##..','.####.','######','#yy#y#','#yy#y#','######'),('Склад','Склад','Warehouse')),
'granary':(('..##..','.####.','######','yyyyyy','yyyyyy','######'),('Комора','Амбар','Granary')),'hunter_lodge':(('#....#','.#..#.','..##..','.####.','.#..#.','......'),('Мисливська хижа','Охотничий домик','Hunter Lodge')),
'fishery':(('...#..','...##.','...#.#','...#..','bbbbbb','.bbbb.'),('Рибальська хижа','Рыбацкая хижина','Fishery')),'watchtower':(('#.##.#','######','.#..#.','.#..#.','.#..#.','.####.'),('Сторожова вежа','Сторожевая башня','Watchtower')),
'tavern':(('..##..','.####.','######','.#yy#.','.#yy#.','.####.'),('Таверна','Таверна','Tavern')),'temple':(('..yy..','..yy..','.####.','######','#.##.#','######'),('Храм','Храм','Temple')),
'bathhouse':(('..##..','.####.','######','#bbbb#','#bbbb#','######'),('Лазня','Баня','Bathhouse')),'wall':(('#.#.#.','######','######','######','######','######'),('Мур','Стена','Wall')),
'shipyard':(('...#..','...##.','...###','...#..','######','.####.'),('Верф','Верфь','Shipyard')),
'builder_yard':(('#.....','##..##','.####.','..##..','.#..#.','#....#'),('Двір будівельників','Двор строителей',"Builders' Yard")),
'treasury':(('..yy..','.yyyy.','######','#yy#y#','#yy#y#','######'),('Скарбниця','Сокровищница','Treasury')),
'sawmill':(('######','#....#','##..##','.####.','..##..','.#..#.'),('Лісопилка','Лесопилка','Sawmill')),
'stonemason':(('..##..','.####.','######','#.##.#','######','.#..#.'),('Каменотесня','Каменотёсная','Stonemason')),
'tannery':(('#....#','##..##','.####.','.#yy#.','.####.','#....#'),('Дубильня','Дубильня','Tannery')),
'siege_yard':(('#....#','.#..#.','..##..','.####.','######','#.##.#'),('Осадний двір','Осадный двор','Siege Yard')),
'brewery':(('.####.','#yyyy#','#y##y#','#yyyy#','.####.','#....#'),('Пивоварня','Пивоварня','Brewery')),
'apiary':(('..yy..','.y##y.','y####y','.y##y.','..yy..','..##..'),('Пасіка','Пасека','Apiary')),
'sheepfold':(('......','.####.','######','######','#.##.#','#....#'),('Вівчарня','Овчарня','Sheepfold')),
'weavery':(('######','#.#.##','##.#.#','#.#.##','##.#.#','######'),('Ткацька','Ткацкая','Weavery')),
'pottery':(('..##..','.#..#.','#....#','#....#','.#..#.','.####.'),('Гончарня','Гончарня','Pottery')),
'charcoal':(('..y...','.y.y..','..##..','.####.','######','######'),('Вуглярня','Углежогня','Charcoal Burners')),
'stable':(('..##..','.####.','######','#.##.#','#.##.#','#....#'),('Стайня','Конюшня','Stable')),
'school':(('..##..','.####.','######','#y##y#','#y##y#','######'),('Школа','Школа','School')),
'infirmary':(('######','#.yy.#','#yyyy#','#yyyy#','#.yy.#','######'),('Лікарня','Лечебница','Infirmary'))}
for n,(mk,nm) in B.items():
    lang(f'building.{NS}.{n}',*nm)
    if n in('town_hall','wall'): continue
    i='blueprint_'+n; png(f'item/{i}',scroll(mk,(150,178,206))); js(A/f'models/item/{i}.json',{'parent':'minecraft:item/generated','textures':{'layer0':f'{NS}:item/{i}'}}); item_def(i,f'{NS}:item/{i}'); lang(f'item.{NS}.{i}',f'Креслення: {nm[0].lower()}',f'Чертёж: {nm[1].lower()}',f'Blueprint: {nm[2]}')
# skins
def skin(tunic,legs,hair,sk,beard,fem,belt=(70,44,28),boots=(58,38,26),style='plain',tunic2=None,sleeve=None,eye=(52,84,130),seed=0):
    r=np.random.default_rng(seed); a=np.zeros((64,64,4)); 
    def F(x,y,w,h,c,v=.07):
        a[y:y+h,x:x+w]=np.concatenate([np.clip(np.array(c,float)*(1+(r.random((h,w,1))-.5)*2*v),0,255),np.full((h,w,1),255.)],2)
    # head 0,0 : top 8,0 bottom 16,0 right 0,8 front 8,8 left 16,8 back 24,8
    F(0,8,32,8,sk,.04); F(8,0,8,8,hair); F(16,0,8,8,sk,.04); F(24,8,8,8 if fem else 6,hair)
    for x0 in(0,16): F(x0,8,8,3,hair)
    F(0,11,3,5 if fem else 2,hair); F(21,11,3,5 if fem else 2,hair); F(8,8,8,2,hair); F(8,10,1,2 if not fem else 5,hair); F(15,10,1,2 if not fem else 5,hair)
    for x in(9,14): a[12,x,:3]=(240,240,236)
    for x in(10,13): a[12,x,:3]=eye
    for x in(9,10,13,14): a[11,x,:3]=np.array(hair)*.75
    a[13,11:13,:3]=np.array(sk)*.85; a[14,11:13,:3]=(150,84,74)
    if beard:
        F(8,14,8,2,hair); a[14,11:13,:3]=(120,60,52); F(8,13,1,1,hair); F(15,13,1,1,hair); F(4,14,4,2,hair); F(16,14,4,2,hair)
    t2=tunic2 or tunic; sl=sleeve or tunic
    # body 16,16: top 20,16 ; right 16,20(4) front 20,20(8) left 28,20(4) back 32,20(8)
    F(20,16,8,4,tunic); F(28,16,8,4,tunic); F(16,20,24,12,tunic)
    if style=='halves': F(24,20,4,12,t2); F(28,20,4,12,t2); F(32,20,4,12,t2); F(24,16,4,4,t2)
    if style=='mail':
        for y in range(20,30):
            for x in range(16,40): a[y,x,:3]=np.array((138,142,150))*(.8 if (x+y)%2 else 1.05)
    if style=='bands':
        for y in range(20,29): a[y,16:40,:3]=np.array((168,172,180))*(.55 if y%3==2 else 1)
        a[20:29,[23,24],:3]=(190,146,60)
    if style=='lamellar':
        for y in range(20,32): a[y,16:40,:3]=[(38,38,46),(38,38,46),(170,44,38),(216,208,186)][y%4]
        a[22:26,22:26,:3]=(232,226,210); a[23:25,23:25,:3]=(34,32,38)
    if style=='apron': F(21,22,6,10,(222,212,190),.04)
    if style=='toga':
        for y in range(20,32):
            for x in range(20,28):
                if abs((x-20)-(y-20)*.7)<1.6: a[y,x,:3]=t2
    if style=='kimono':
        for k in range(5): a[20+k,20+k//1 if k<4 else 23,:3]=t2; a[20+k,27-k if k<4 else 24,:3]=t2
    F(16,29,24,1,belt); a[29,23:25,:3]=(206,156,66)
    # legs right 0,16 ; left 16,48
    for ox,oy in((0,16),(16,48)):
        F(ox+4,oy,8,4,legs); F(ox,oy+4,16,12,legs); F(ox,oy+12,16,4,boots); F(ox+8,oy,4,4,boots); F(ox,oy+4,16,3 if not fem else 6,tunic if style!='halves' else (tunic if ox==0 else t2))
    # arms right 40,16 ; left 32,48
    for ox,oy in((40,16),(32,48)):
        c=sl if style!='halves' else (tunic if ox==40 else t2); F(ox+4,oy,8,4,c); F(ox,oy+4,16,12,c); F(ox,oy+13,16,3,sk,.04); F(ox+8,oy,4,4,sk)
        if style in('bands','lamellar'): F(ox,oy+4,16,3,(168,172,180) if style=='bands' else (38,38,46))
    return a
SK=(224,178,144); SK2=(206,156,120); SKJ=(226,186,146)
P={'nord':[((60,92,132),(86,70,54),(206,160,82),SK,1,0),((112,84,58),(62,58,56),(150,74,36),SK,1,0),((150,62,48),(92,76,60),(222,180,104),SK,0,1),((86,112,88),(70,60,50),(122,72,40),SK,0,1)],
'english':[((74,112,72),(92,70,50),(120,80,48),SK,0,0),((150,58,50),(76,62,52),(84,56,36),SK,1,0),((176,140,82),(96,76,60),(170,96,48),SK,0,1),((90,96,136),(84,70,60),(198,152,86),SK,0,1)],
'roman':[((226,218,200),SK2,(58,40,28),SK2,0,0,'toga',(160,44,38)),((196,160,110),SK2,(44,32,26),SK2,1,0,'toga',(120,84,52)),((232,224,206),SK2,(70,44,28),SK2,0,1,'toga',(196,146,60)),((180,92,76),SK2,(40,30,26),SK2,0,1,'toga',(232,224,206))],
'japanese':[((58,66,96),(52,54,64),(26,24,28),SKJ,0,0,'kimono',(232,226,212)),((110,86,62),(60,56,56),(30,28,30),SKJ,1,0,'kimono',(224,214,190)),((168,60,66),(150,54,60),(24,22,26),SKJ,0,1,'kimono',(236,228,214)),((96,126,104),(84,110,92),(28,26,28),SKJ,0,1,'kimono',(236,228,214))]}
for k,v in P.items():
    for i,p in enumerate(v):
        eye=(52,84,130) if k in('nord','english') else (64,40,26)
        png(f'entity/{k}/civil_{i}',skin(p[0],p[1],p[2],p[3],p[4],p[5],style=p[6] if len(p)>6 else 'plain',tunic2=p[7] if len(p)>7 else None,eye=eye,seed=i))
png('entity/nord/guard',skin((44,78,124),(80,66,52),(206,160,82),SK,1,0,style='mail',seed=9)); png('entity/english/guard',skin((46,98,62),(46,98,62),(110,72,44),SK,0,0,style='halves',tunic2=(156,42,40),seed=9))
png('entity/roman/guard',skin((160,40,36),SK2,(50,36,28),SK2,0,0,style='bands',eye=(64,40,26),seed=9)); png('entity/japanese/guard',skin((40,40,48),(58,58,68),(26,24,28),SKJ,0,0,style='lamellar',sleeve=(214,206,188),eye=(64,40,26),seed=9))
png('entity/bandit',skin((74,62,50),(54,48,42),(48,36,30),SK2,1,0,sleeve=(94,78,62),seed=11))
# gear texture sheets 64x32 : rows of flat materials; model uses solid areas
def sheet(main,trim,acc):
    r=np.random.default_rng(5); a=np.zeros((64,64,4)); a[...,3]=255
    a[:32,:,:3]=np.array(main)*(1+(r.random((32,64,1))-.5)*.16); a[32:48,:,:3]=np.array(trim)*(1+(r.random((16,64,1))-.5)*.14); a[48:,:,:3]=np.array(acc)*(1+(r.random((16,64,1))-.5)*.14); return a
png('gear/nord',sheet((158,162,170),(206,156,66),(110,78,50))); png('gear/english',sheet((170,174,182),(120,124,132),(110,78,50))); png('gear/roman',sheet((176,180,188),(206,156,66),(176,40,36))); png('gear/japanese',sheet((40,40,48),(206,156,66),(110,78,50))); 
for k in KS: png(f'gear/{k}_flag',flag(k))
js(R/'data/minecraft/tags/block/mineable/pickaxe.json',{'values':mine['pickaxe']}); js(R/'data/minecraft/tags/block/mineable/axe.json',{'values':mine['axe']})
for nm,suf in(('stairs','_stairs'),('slabs','_slab')):
    v=[f'{NS}:{n}{suf}' for n in('nord_shingles','clay_tiles','roman_tiles','kawara_tiles','marble')]; js(R/f'data/minecraft/tags/block/{nm}.json',{'values':v}); js(R/f'data/minecraft/tags/item/{nm}.json',{'values':v})

# ---- 0.4: зброя, обладунки, лук, ріг
def px(rows,pal):
    a=np.zeros((16,16,4))
    for y,r in enumerate(rows):
        for x,ch in enumerate(r):
            if ch!='.': a[y,x]=(*pal[ch],255)
    return a
STEEL={'#':(205,210,214),'d':(130,136,142),'w':(92,62,38),'g':(214,170,60),'l':(70,46,30),'r':(170,40,34),'b':(36,36,44),'c':(232,226,210)}
WEAP={
'bearded_axe':['................','.....dd.........','....d###d.......','....##.##.......','....#...#.......','.....#.ww.......','.......w#.......','......w..#......','.....w....#.....','....w...........','...w............','..w.............','.l..............','l...............','................','................'],
'arming_sword':['................','..............#.','.............##.','............##..','...........##...','..........##....','.........##.....','........##......','...g...##.......','....g.##........','.....gg.........','.....lg.........','....l..g........','...l............','..g.............','................'],
'gladius':['................','................','.............#..','............##..','...........###..','..........###...','.........###....','........###.....','.....gg.##......','......gg#.......','......lgg.......','.....l..g.......','....g...........','................','................','................'],
'katana':['...............#','..............#.','.............#d.','............#d..','...........#d...','..........#d....','.........#d.....','........#d......','.......#d.......','.....gg#........','......gg........','.....bb.........','....bb..........','...bb...........','..b.............','................'],
}
for n,rows in WEAP.items():
    png(f'item/{n}',px(rows,STEEL)); js(A/f'models/item/{n}.json',{'parent':'minecraft:item/handheld','textures':{'layer0':f'{NS}:item/{n}'}}); item_def(n,f'{NS}:item/{n}')
recipes={'bearded_axe':(['iii','is ',' s '],{'i':'minecraft:iron_ingot','s':'minecraft:stick'}),'arming_sword':([' i ',' i ','lsl'],{'i':'minecraft:iron_ingot','s':'minecraft:stick','l':'minecraft:leather'}),
 'gladius':([' i ','lil',' s '],{'i':'minecraft:iron_ingot','s':'minecraft:stick','l':'minecraft:leather'}),'katana':(['  i',' i ','s  '],{'i':'minecraft:iron_ingot','s':'minecraft:stick'})}
for n,(pat,key) in recipes.items(): shaped(n,pat,key)
# ---- 0.11: легендарна зброя (золоте лезо зі смарагдовою кромкою) і королівський смарагд
LEG={'#':(246,236,180),'d':(40,190,110),'w':(70,34,22),'g':(252,204,48),'l':(130,24,34),'r':(200,40,40),'b':(28,28,36),'c':(250,246,230)}
for n,base in (('jarl_axe','bearded_axe'),('albion_sword','arming_sword'),('legate_gladius','gladius'),('shogun_katana','katana')):
    png(f'item/{n}',px(WEAP[base],LEG)); js(A/f'models/item/{n}.json',{'parent':'minecraft:item/handheld','textures':{'layer0':f'{NS}:item/{n}'}}); item_def(n,f'{NS}:item/{n}')
GEM=['................','.....gggggg.....','....gEEEEEEg....','...gEeeeeeeEg...','..gEeLLeeeeeEg..','..gEeLeeeeeeEg..','..gEeeeeeeeeEg..','..gEeeeeeeedEg..','...gEeeeeeddEg..','....gEeeeddEg...','.....gEeddEg....','......gEEEg.....','.......gEg......','........g.......','................','................']
png('item/royal_emerald',px(GEM,{'g':(222,172,48),'E':(18,120,64),'e':(40,190,100),'L':(190,255,210),'d':(14,90,50)}))
ALE=['................','................','....wwwwwww.....','...wWWWWWWWw....','...bBBBBBBBb.bb.','...bAAAAAAAb..b.','...bAAAAAAAb..b.','...bBBBBBBBb..b.','...bAAAAAAAb..b.','...bAAAAAAAb.b..','...bBBBBBBBbb...','...bAAAAAAAb....','...bbbbbbbbb....','................','................','................']
png('item/ale',px(ALE,{'w':(250,246,232),'W':(236,226,196),'b':(92,56,30),'B':(150,100,54),'A':(190,128,40)}))
png('item/mead',px(ALE,{'w':(250,238,200),'W':(240,214,140),'b':(120,80,30),'B':(200,150,60),'A':(230,170,40)}))
CLOTH=['................','................','..rrrrrrrrrrr...','.rRRRRRRRRRRRr..','.rRwwRRwwRRwwr..','.rRRRRRRRRRRRr..','.rRwwRRwwRRwwr..','.rRRRRRRRRRRRr..','..rrrrrrrrrrrd..','...ddddddddddd..','................','................','................','................','................','................']
png('item/cloth',px(CLOTH,{'r':(120,30,30),'R':(170,48,44),'w':(220,190,120),'d':(90,24,24)}))
POT=['................','......cc........','.....cCCc.......','......cc........','....cCCCCc......','...cCCCCCCc.....','..cCCddddCCc....','..cCCCCCCCCc....','..cCddddddCc....','..cCCCCCCCCc....','...cCCCCCCc.....','....cccccc......','................','................','................','................']
png('item/pottery',px(POT,{'c':(120,58,36),'C':(184,98,60),'d':(90,40,26)}))
for n in ('ale','mead','cloth','pottery'):
    js(A/f'models/item/{n}.json',{'parent':'minecraft:item/generated','textures':{'layer0':f'{NS}:item/{n}'}}); item_def(n,f'{NS}:item/{n}')
js(A/'models/item/royal_emerald.json',{'parent':'minecraft:item/generated','textures':{'layer0':f'{NS}:item/royal_emerald'}}); item_def('royal_emerald',f'{NS}:item/royal_emerald')
# Довгий лук: тис, вищий за звичайний лук.
def bow(stage):
    a=np.zeros((16,16,4)); wood=(120,78,40); st=(220,220,210)
    for i in range(14):
        x=1+i; y=14-i
        if 0<=x<16 and 0<=y<16: a[y,x]=(*wood,255)
    off=[0,2,3,4][stage]
    for i in range(12):
        a[min(15,13-i+0),max(0,1+i-0-0)]=a[min(15,13-i),max(0,1+i)]
    for t in range(3,13):
        x=t-off//2; y=t+off//2
        if 0<=x<16 and 0<=y<16 and a[y,x,3]==0: a[y,x]=(*st,255)
    return a
for k,suf in enumerate(['','_pulling_0','_pulling_1','_pulling_2']):
    png(f'item/longbow{suf}',bow(k)); js(A/f'models/item/longbow{suf}.json',{'parent':'minecraft:item/bow','textures':{'layer0':f'{NS}:item/longbow{suf}'}})
js(A/'items/longbow.json',{'model':{'type':'minecraft:condition','property':'minecraft:using_item','on_false':{'type':'minecraft:model','model':f'{NS}:item/longbow'},
  'on_true':{'type':'minecraft:range_dispatch','property':'minecraft:use_duration','scale':0.05,'entries':[{'threshold':0.65,'model':{'type':'minecraft:model','model':f'{NS}:item/longbow_pulling_1'}},{'threshold':0.9,'model':{'type':'minecraft:model','model':f'{NS}:item/longbow_pulling_2'}}],
  'fallback':{'type':'minecraft:model','model':f'{NS}:item/longbow_pulling_0'}}}})
shaped('longbow',[' Ls','L s',' Ls'],{'L':'#minecraft:logs','s':'minecraft:string'})
horn=px(['................','................','..........cc....','.........cccc...','........ccllc...','.......ccll.....','......ccll......','.....ccl........','....ccl.........','...ccl..........','..ccl...........','..cl............','..g.............','................','................','................'],{'c':(214,196,160),'l':(92,62,38),'g':(214,170,60)})
png('item/war_horn',horn); js(A/'models/item/war_horn.json',{'parent':'minecraft:item/generated','textures':{'layer0':f'{NS}:item/war_horn'}}); item_def('war_horn',f'{NS}:item/war_horn')
js(D/'recipe/war_horn.json',{'type':'minecraft:crafting_shapeless','category':'misc','ingredients':['minecraft:bone','minecraft:bone','minecraft:leather','minecraft:iron_nugget'],'result':{'id':f'{NS}:war_horn','count':1}})
# Обладунки: текстура тіла 64×32 у розкладці скіна, значок предмета.
ARM={'nord':((150,154,160),(92,62,38),(40,70,140)),'english':((170,172,176),(110,32,30),(230,230,230)),'roman':((196,160,90),(150,30,28),(214,170,60)),'japanese':((44,44,52),(150,30,28),(214,170,60))}
for k,(metal,cloth,trim) in ARM.items():
    t=np.zeros((32,64,4)); r=np.random.default_rng(len(k))
    def fill(x0,y0,x1,y1,c,v=.08):
        for y in range(y0,y1):
            for x in range(x0,x1): f=1+(r.random()-.5)*2*v; t[y,x]=(*[min(255,ch*f) for ch in c],255)
    # Шолом: бічні та верхні грані голови.
    fill(0,0,32,8,metal); fill(0,8,32,16,metal)
    for x in range(8,16): t[15,x]=(*trim,255)
    if k=='nord':
        for y in range(8,16): t[y,11]=t[y,12]=(*[c*.8 for c in metal],255)
        for y in range(10,14): t[y,3]=(*metal,255)
    if k=='english':
        fill(0,14,32,16,[c*.85 for c in metal])
    if k=='roman':
        for x in range(10,14): t[0:8,x]=(*cloth,255)
    if k=='japanese':
        fill(0,13,32,16,cloth); t[9:11,11:13]=(*trim,255)
    # Тулуб і руки.
    fill(16,16,40,32,metal if k!='english' else cloth); fill(40,16,56,32,metal)
    if k=='nord':
        for y in range(20,32,2): t[y,16:40,:3]*=.82
    if k=='english':
        for y in range(20,32,3):
            for x in range(20,28,2): t[y,x]=(*metal,255)
    if k=='roman':
        for y in range(20,32,3): t[y,16:40]=(*[c*.7 for c in metal],255)
        fill(20,30,28,32,cloth)
    if k=='japanese':
        for y in range(20,32,2): t[y,16:40]=(*cloth,255) if y%4==0 else t[y,16:40]
        fill(40,16,56,20,cloth)
    png(f'entity/equipment/humanoid/{k}',t)
    js(A/f'equipment/{k}.json',{'layers':{'humanoid':[{'texture':f'{NS}:{k}'}]}})
    for part,rows in (('helmet',['................','................','.....######.....','....########....','...##########...','...###tttt###...','...##......##...','...##......##...','...##......##...','................','................','................','................','................','................','................']),
                      ('armor',['................','...##.....##....','..####...####...','..############..','..############..','...##########...','...####tt####...','...##########...','...##########...','...##########...','...##########...','...##########...','....########....','................','................','................'])):
        n=f'{k}_{part}'; png(f'item/{n}',px(rows,{'#':metal if not(k=='english' and part=='armor') else cloth,'t':trim}))
        js(A/f'models/item/{n}.json',{'parent':'minecraft:item/generated','textures':{'layer0':f'{NS}:item/{n}'}}); item_def(n,f'{NS}:item/{n}')
    shaped(f'{k}_helmet',['ili','i i'],{'i':'minecraft:iron_ingot','l':'minecraft:leather'})
    shaped(f'{k}_armor',['i i','ili','iii'],{'i':'minecraft:iron_ingot','l':'minecraft:leather'})


# ---- 0.8: кораблі
from PIL import Image as _I
HULL={'nord':((74,52,36),(110,80,52)),'english':((120,86,52),(160,122,80)),'roman':((96,46,30),(150,96,60)),'japanese':((52,40,34),(96,76,58))}
SAIL={'nord':((40,70,140),(235,230,215)),'english':((236,232,220),(178,34,34)),'roman':((160,30,28),(214,170,60)),'japanese':((238,234,224),(30,30,30))}
for k in HULL:
    t=np.zeros((512,512,4)); r=np.random.default_rng(len(k)*7)
    dark,light=HULL[k]
    for y in range(512):
        f=0.82 if y%8==0 else 1.0
        for x in range(0,512,1):
            c=dark if (y//8)%2 else light
            t[y,x]=(*[min(255,ch*f*(0.94+0.08*r.random())) for ch in c],255)
    # Палуба світліша.
    for y in range(240,382):
        for x in range(0,348): t[y,x,:3]=np.minimum(255,t[y,x,:3]*1.12)
    bg,fg=SAIL[k]
    def sailrect(u0,v0):
        for y in range(56):
            for x in range(64):
                c=bg
                if k=='nord' and (x//8)%2==1: c=fg
                if k=='english' and (abs(x-32)<4 or abs(y-28)<4): c=fg
                t[v0+y,u0+x]=(*c,255)
        emb=_I.open(A/f'textures/item/{k}_war_shield.png').convert('RGBA').resize((34,34),_I.NEAREST)
        e=np.array(emb).astype(float)
        if k!='english':
            for y in range(34):
                for x in range(34):
                    if e[y,x,3]>128: t[v0+11+y,u0+15+x]=(*e[y,x,:3],255)
    sailrect(1,385); sailrect(66,385)
    # Щити вздовж бортів (норди): кольори культури.
    for y in range(320,340):
        for x in range(360,382): t[y,x]=(*(fg if (x+y)%6<3 else bg),255)
    for y in range(260,290):
        for x in range(360,412): t[y,x]=(150,150,156,255)
    png(f'entity/ship/{k}',t)
    icon=px(['................','.......#........','.......#ss......','.......#sss.....','.......#ssss....','.......#sssss...','.......#ssss....','.......#........','..hhhhhhhhhhhh..','.hhhhhhhhhhhhhh.','..hhhhhhhhhhhh..','...hhhhhhhhhh...','..wwwwwwwwwwwww.','.wwwwwwwwwwwwwww','................','................'],{'#':dark,'s':fg if k!='english' else (178,34,34),'h':light,'w':(60,110,190)})
    png(f'item/{k}_ship',icon); js(A/f'models/item/{k}_ship.json',{'parent':'minecraft:item/generated','textures':{'layer0':f'{NS}:item/{k}_ship'}}); item_def(f'{k}_ship',f'{NS}:item/{k}_ship')

# ---- 0.10: облогові знаряддя
ACC={'nord':(40,70,140),'english':(170,34,34),'roman':(150,30,28),'japanese':(30,30,30)}
for k in HULL:
    t=np.zeros((512,512,4)); r=np.random.default_rng(len(k)*13)
    dark,light=HULL[k]
    for y in range(512):
        for x in range(512):
            plank=(x//16+y//64)%2
            c=light if plank else dark
            f=0.8 if x%16==0 or y%64==0 else 0.93+0.1*r.random()
            t[y,x]=(*[min(255,ch*f) for ch in c],255)
    # Залізо: оковки, голова тарана, противага.
    for y in range(400,512):
        for x in range(0,256):
            v=110+20*r.random()-(25 if (x%12==0 or y%12==0) else 0)
            t[y,x]=(v,v,v+6,255)
    # Колір культури: дах тарана, ківш, обшивка противаги.
    a=ACC[k]
    for y in range(400,512):
        for x in range(256,512):
            f=0.85 if (x+y)%10<2 else 1.0
            t[y,x]=(*[ch*f for ch in a],255)
    png(f'entity/siege/{k}',t)

for l in (R.parents[2]/'tools/lang.txt').read_text('utf8').splitlines():
    if l.strip() and not l.startswith('#'):
        k,u,r_,e=[q.strip() for q in l.split('|')]; lang(k.replace('~',NS),u,r_,e)
for i,c in enumerate(('uk_ua','ru_ru','en_us')): js(A/f'lang/{c}.json',{k:v[i] for k,v in TEXT.items()})
print(len(TEXT),'рядків мови,',len(list((A/'textures').rglob('*.png'))),'текстур')
