package ua.simolab.aok.core;

import java.util.*;
import ua.simolab.aok.core.economy.*;
import ua.simolab.aok.core.faction.*;

/** Запуск без Gradle: java -ea ...EconomyCheck */
public final class EconomyCheck {
    static final Map<String,Integer> PRICES = Map.of("wheat",2,"bread",8,"log",3,"cobblestone",1,"raw_iron",10,"coal",4,"iron_axe",50);
    static final Profession FARMER = new Profession("farmer", Map.of(), Map.of("wheat",1), 20);
    static final Profession BAKER = new Profession("baker", Map.of("wheat",3), Map.of("bread",1), 14);
    static final Profession LUMBER = new Profession("lumberjack", Map.of(), Map.of("log",1), 16);
    static final Profession MINER = new Profession("miner", Map.of(), Map.of("raw_iron",2,"coal",1,"cobblestone",6), 4);
    static final Profession SMITH = new Profession("blacksmith", Map.of("raw_iron",3,"coal",1,"log",1), Map.of("iron_axe",1), 4);
    static final Profession TRADER = new Profession("trader", Map.of(), Map.of(), 0);

    static SettlementEconomy make(int tax, Profession... ps) {
        Market m = new Market(PRICES);
        m.add("bread",30); m.add("wheat",30); m.add("log",32);
        var s = new SettlementEconomy(m,"bread","log",Map.of("iron_axe",6,"log",32,"cobblestone",32),500,10,tax);
        int i=0; for (Profession p: ps) s.residents.add(new Resident("r"+i++,p,20));
        return s;
    }
    static void run(String name, SettlementEconomy s, int days, boolean print) {
        long start = s.moneySupply(); int hungry=0;
        for (int d=1; d<=days; d++) {
            s.tickDay(); hungry += s.unfed();
            check(s.moneySupply()==start+s.tradeBalance, "гроші не зʼявляються з нічого");
            check(s.treasury>=0, "казна не відʼємна");
            for (String g: s.market.goods()) check(s.market.stock(g)>=0, "склад не відʼємний");
            if (print && (d==1||d%20==0)) System.out.printf("%-12s день %3d казна %5d щастя %.0f голод %d без_плати %d хліб %d@%d пшениця %d залізо %d сокири %d%n",name,d,s.treasury,s.happiness,s.unfed(),s.unpaid(),s.market.stock("bread"),s.market.price("bread"),s.market.stock("wheat"),s.market.stock("raw_iron"),s.market.stock("iron_axe"));
        }
        System.out.println(name+": голодних людино-днів "+hungry+", сальдо "+s.tradeBalance);
    }
    static void saveLoad(Profession[] full) {
        var a = make(10, full); for (int i=0;i<20;i++) a.tickDay();
        var b = make(0); Map<String,Profession> ps = new HashMap<>(); for (Profession p: full) ps.put(p.id(), p);
        b.load(a.save(), ps);
        for (int i=0;i<50;i++) { a.tickDay(); b.tickDay(); check(a.save().equals(b.save()), "після завантаження світ іде так само"); }
        for (String g: a.market.goods()) System.out.println(g+" "+a.market.stock(g)+"/"+a.market.targetStock(g)+" @"+a.market.price(g));
        check(a.market.stock("cobblestone")<=64, "кругляк не накопичується нескінченно");
    }
    static void rejects(Runnable r, String what) { try { r.run(); } catch (IllegalArgumentException e) { return; } throw new AssertionError(what); }
    static void heraldry() {
        Emblem wolf = new Emblem(0x8E2A24,0xF0E2C4,0xD6A642,"plain","wolf"), raven = new Emblem(0x24405C,0xF0E2C4,0xB9C0C6,"plain","raven");
        check(Emblem.decode(wolf.encode()).equals(wolf), "герб зберігається");
        rejects(() -> new Emblem(0x8E2A24,0x8E2A24,0,"plain","wolf"), "нечитабельний герб");
        Heraldry h = new Heraldry(); UUID a=new UUID(0,1), b=new UUID(0,2), town=new UUID(1,1);
        h.setEmblem(a,wolf); rejects(() -> h.setEmblem(b,wolf), "герб унікальний"); h.setEmblem(b,raven);
        h.setOwner(town,a); check(h.ofSettlement(town).get().equals(wolf),"герб власника");
        int r=h.revision(); h.setOwner(town,a); check(h.revision()==r,"без зайвої синхронізації");
        h.setOwner(town,b); check(h.ofSettlement(town).get().equals(raven) && h.revision()>r,"захоплення змінює знамена");
    }
    static void check(boolean ok, String what) { if(!ok) throw new AssertionError(what); }

    public static void main(String[] a) {
        Market m = new Market(PRICES);
        m.add("wheat",8); check(m.price("wheat")==2,"ціна при нормі = базова");
        m.add("wheat",500); check(m.price("wheat")==1,"надлишок здешевлює");
        check(m.price("raw_iron")==25,"дефіцит дорожчає до 2.5x");
        check(!m.take("raw_iron",1) && m.stock("raw_iron")==0,"нестача не дає мінуса");
        check(Money.format(123).equals("1з 2с 3м"),"формат");
        Profession[] full={FARMER,FARMER,BAKER,LUMBER,LUMBER,MINER,MINER,SMITH,TRADER,FARMER};
        run("баланс", make(10,full),100,true);
        run("податок40", make(40,full),100,true);
        run("без_пекаря", make(10,FARMER,FARMER,LUMBER,LUMBER,MINER,MINER,SMITH,TRADER,FARMER,FARMER),100,true);
        run("без_коваля", make(10,FARMER,FARMER,BAKER,LUMBER,LUMBER,MINER,MINER,TRADER,FARMER,FARMER),100,true);
        saveLoad(full); heraldry();
        System.out.println("УСІ ПЕРЕВІРКИ ПРОЙДЕНО");
    }
}
