package roadwear;

import java.util.Arrays;

/**
 * A second, reversible layer. One value per physical tyre station (incl. 6-axle
 * trucks), four areas of spray, four areas of settled snow and four rain rinses.
 * The original 1.0 finish and its 31 integers keep their meaning, including age.
 */
public final class Weathering {
    private static final int VERSION=1;
    private static final int U=Finish.UNIT;
    public static final int MAX_WHEELS=12;
    public static final int MUD=Finish.CHANNELS+1, SNOW=MUD+4, CAP=SNOW+4, WASH=CAP+4;
    public static final int RUBBER_MUD=WASH+4, RUBBER_SNOW=RUBBER_MUD+MAX_WHEELS;
    public static final int SIZE=RUBBER_SNOW+MAX_WHEELS;
    public static final int AIR=0, ROAD=1, MIRE=2, SOFT=3, POWDER=4, WATER=5;
    private static final int COUNT=SIZE-MUD;
    private static final int LENGTH=2+COUNT*2;
    private final int[] layer=new int[COUNT], due=new int[COUNT];
    private int washing, spray;
    private boolean present;

    /** Indices 0,1,2,3 mean front-left, front-right, rear-left, rear-right.
     * Rain, snowfall and wheel rotation use a 0..100 scale. This is scratch
     * space for one sample only. There are no world references in saved data. */
    public static final class Input {
        public final int[] climateRain=new int[4], climateSnow=new int[4];
        public final boolean[] cold=new boolean[4];
        public final int[] ground=new int[MAX_WHEELS], zone=new int[MAX_WHEELS];
        public final boolean[] centre=new boolean[MAX_WHEELS];
        public int count, speed;
        private final int[] mud=new int[4], snow=new int[4], ford=new int[4];
        private void collect(int z,int kind){
            if(kind==MIRE || kind==SOFT) mud[z]=Math.max(mud[z],kind==MIRE?100:55);
            if(kind==POWDER) snow[z]=100;
            if(kind==WATER) ford[z]=100;
        }
    }

    public int amount(int index){return layer[index-MUD];}
    public boolean clear(){return !present && washing==0;}
    public boolean washing(){return washing>0;}
    public int spray(){return spray;}
    public boolean soiled(){
        for(int i=MUD;i<SIZE;i++)if((i<WASH || i>=RUBBER_MUD) && amount(i)>0)return true;
        return false;
    }
    public int[] view(Finish base){
        int[] result=Arrays.copyOf(base.view(),SIZE);
        System.arraycopy(layer,0,result,MUD,COUNT);
        return result;
    }
    public int[] save(){
        int[] out=new int[LENGTH];
        out[0]=VERSION;out[1]=washing;
        System.arraycopy(layer,0,out,2,COUNT);
        System.arraycopy(due,0,out,2+COUNT,COUNT);
        return out;
    }
    public static Weathering restore(int[] data){
        var w=new Weathering();
        if(data==null || data.length!=LENGTH || data[0]!=VERSION)return w;
        w.washing=Math.clamp(data[1],0,Finish.CLEAN);
        for(int i=0;i<COUNT;i++){
            w.layer[i]=Math.clamp(data[2+i],0,U);
            w.due[i]=w.washing==0?0:Math.clamp(data[2+COUNT+i],0,w.layer[i]);
            w.present|=w.layer[i]!=0;
        }
        if(!w.present)w.washing=0;
        return w;
    }
    public void service(float fraction){
        if(!present || !(fraction>0))return;
        for(int i=0;i<COUNT;i++){
            // Rinse is *protection* from road dust. Don't turn it off mid-service.
            if(i+MUD>=WASH && i+MUD<RUBBER_MUD)continue;
            int more=Math.round((layer[i]-due[i])*Math.min(1,fraction));
            if(more>0){due[i]+=more;washing=Finish.CLEAN;}
        }
    }
    private boolean add(int index,int delta){
        int i=index-MUD, old=layer[i];
        layer[i]=(int)Math.clamp((long)old+delta,0,U);
        // The rain may already have removed part of a pending wash.
        due[i]=Math.min(due[i],layer[i]);
        return old!=layer[i];
    }
    private static int rate(int perTick,int percent,int dt){
        return (perTick*percent*dt+(perTick<0?-50:50))/100;
    }

    /** Integrate one small interval. Tyres fill in seconds, splatter builds up
     * over several passes. Only loose material responds to water, never oxide. */
    public boolean step(int dt,Input a,boolean hasFinish){
        if(dt<=0)return false;
        boolean changed=false;
        if(washing>0){
            for(int i=0;i<COUNT;i++)if(due[i]>0){
                int remove=dt>=washing?due[i]:(int)(((long)due[i]*dt+washing/2)/washing);
                layer[i]-=remove;due[i]-=remove;
            }
            washing=Math.max(0,washing-dt);
            changed=true;
        }
        Arrays.fill(a.mud,0);Arrays.fill(a.snow,0);Arrays.fill(a.ford,0);
        int splash=0;
        for(int i=0;i<a.count;i++){
            int z=a.zone[i],ground=a.ground[i];
            int speed=ground==AIR?0:a.speed;
            int rain=a.climateRain[z], warm=a.cold[z]?0:1;
            if(speed>0){
                a.collect(z,ground);
                if(a.centre[i])a.collect(z^1,ground);
                if(ground==POWDER)splash|=2<<(2*i);
                if(ground==MIRE || ground==SOFT)splash|=1<<(2*i);
            }
            int pickup=ground==MIRE?302:ground==SOFT?182:ground==POWDER?-45:ground==WATER?-460:-12;
            int coat=ground==POWDER?328:ground==WATER?-525:ground==MIRE || ground==SOFT?-166:-112;
            int mud=rate(pickup,speed,dt)-rate(speed>0 && (ground==MIRE||ground==SOFT)?17:65,rain,dt);
            boolean fresh=ground==POWDER && speed>0;
            int snow=rate(coat,speed,dt)-rate(fresh?36:142,rain,dt)-(fresh?0:warm*18*dt);
            changed|=add(RUBBER_MUD+i,mud);
            changed|=add(RUBBER_SNOW+i,snow);
        }
        for(int z=0;z<4;z++){
            int rain=a.climateRain[z],fall=a.climateSnow[z],warm=a.cold[z]?0:1;
            int muddy=rate(a.mud[z]==100?41:23,a.mud[z]==0?0:a.speed,dt);
            // New wet soil still sticks in rain. Runoff on open roads and
            // fording water remove it. Drying alone doesn't erase a splatter.
            int flow=rate(a.mud[z]==0?26:3,rain,dt)+rate(82,a.ford[z],dt);
            changed|=add(MUD+z,muddy-flow);
            int packed=rate(49,a.snow[z]*a.speed/100,dt);
            int melt=(a.snow[z]>0?rate(9,rain,dt):warm*13*dt+rate(59,rain,dt))+rate(112,a.ford[z],dt);
            int shed=a.snow[z]>0?0:rate(10,a.speed,dt);
            changed|=add(SNOW+z,packed-melt-shed);
            changed|=add(CAP+z,rate(17,fall,dt)-warm*17*dt-rate(73,rain,dt)-rate(5,a.speed,dt));
            // Keep a slow memory of rinsed dust on an old vehicle. The
            // material returns only after fresh driving, not when rain stops.
            int rinse=hasFinish ? rate(25,rain,dt)+rate(22,a.ford[z],dt)-
                    (rain==0 && a.speed>0?dt:0) : -U;
            changed|=add(WASH+z,rinse);
        }
        if(changed){
            present=false;
            for(int n:layer)if(n>0){present=true;break;}
            if(!present)washing=0;
        }
        boolean send=changed || splash!=spray;
        spray=splash;
        return send;
    }
}
