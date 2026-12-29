package roadwear.client;

import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.Entity;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.fml.event.lifecycle.FMLClientSetupEvent;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.event.entity.EntityLeaveLevelEvent;
import roadwear.Finish;
import roadwear.Patina;
import roadwear.Roadwear;
import roadwear.Surface;
import roadwear.Treads;
import roadwear.Weathering;

import java.util.*;
import java.util.concurrent.*;
import java.util.function.Supplier;

/** Per-entity, bounded residency. Only opaque pixel preparation runs on workers.
 * The renderer always supplies the current frame's matrices and damage mesh. */
@EventBusSubscriber(modid=suite.VetturaSuite.ID,value=Dist.CLIENT)
public final class Finishes {
    private Finishes(){}
    private static final int LIMIT=40;
    private static final int CHANNELS=Weathering.SIZE;
    private static final Map<UUID,Transition> states=new HashMap<>();
    private static final Map<UUID,Sheet> sheets=new HashMap<>();
    private static final BitSet slots=new BitSet(LIMIT);
    private static final ExecutorService pool=Executors.newFixedThreadPool(2,
        Thread.ofPlatform().name("Pinecamp roadwear ",1).daemon(true).factory());
    private static final float[] HUSK=Arrays.copyOf(new float[]{.28f,0,0,0,0,0,0,0,0,.80f},CHANNELS);
    private static int tick;
    private static final org.slf4j.Logger log=com.mojang.logging.LogUtils.getLogger();
    @EventBusSubscriber(modid=suite.VetturaSuite.ID, value=Dist.CLIENT)
    public static final class Setup {
        @SubscribeEvent public static void setup(FMLClientSetupEvent e){Roadwear.receive=Finishes::sync;}
    }
    private static final class Transition {
        final int entity;
        final float[] a=new float[CHANNELS], b=new float[CHANNELS], sample=new float[CHANNELS];
        int at, duration, spray;
        Transition(int id){entity=id;}
        float[] read(float t){
            float f=duration==0?1f:Math.clamp((t-at)/duration,0f,1f);
            for(int i=0;i<CHANNELS;i++)sample[i]=a[i]+(b[i]-a[i])*f;
            return sample;
        }
        void take(Roadwear.Snapshot s){
            System.arraycopy(read(tick),0,a,0,CHANNELS);
            for(int i=0;i<CHANNELS;i++)b[i]=s.values()[i]/(float)Finish.UNIT;
            int elapsed=tick-at;
            boolean weather=false;
            for(int i=Weathering.MUD;i<CHANNELS;i++)if(a[i]!=b[i]){weather=true;break;}
            at=tick;
            duration=s.initial()?0:weather?Math.clamp(elapsed,5,12):5;
            spray=s.spray();
        }
    }
    private static void sync(Roadwear.Snapshot s){
        Transition state=states.get(s.id());
        if (state==null || state.entity!=s.entity()){
            state=new Transition(s.entity()); states.put(s.id(),state);
        }
        state.take(s);
    }
    public static float[] read(Entity e,float partial,boolean husk){
        if(husk)return HUSK;
        Transition t=states.get(e.getUUID());
        if(t==null || t.entity!=e.getId())return null;
        float[] state=t.read(tick+partial);
        for(float f:state)if(f>0)return state;
        return null;
    }
    @SubscribeEvent public static void leave(EntityLeaveLevelEvent e){
        if(!e.getLevel().isClientSide())return;
        UUID id=e.getEntity().getUUID();
        Transition t=states.get(id);
        if(t!=null && t.entity==e.getEntity().getId())states.remove(id);
        Sheet old=sheets.remove(id);
        if(old!=null)old.close();
    }
    @SubscribeEvent public static void reset(ClientPlayerNetworkEvent.LoggingOut e){
        states.clear(); for(var s:sheets.values())s.close(); sheets.clear(); tick=0;
    }
    @SubscribeEvent public static void advance(ClientTickEvent.Post e){
        var mc=Minecraft.getInstance();
        if(mc.level==null || mc.isPaused())return;
        tick++;
        if((tick&1)==0 && mc.player!=null){
            int left=18;
            for(var t:states.values()){
                if(t.spray==0)continue;
                left-=Spray.throwFrom(mc,t.entity,t.spray,left);
                if(left<=0)break;
            }
        }
        if(tick%50==0) {
            sheets.values().removeIf(s->{if(tick-s.seen>200){s.close();return true;}return false;});
            states.entrySet().removeIf(x->{
                var t=x.getValue();
                if(tick-t.at<100)return false;
                var entity=mc.level.getEntity(t.entity);
                return entity==null || !entity.getUUID().equals(x.getKey());
            });
        }
    }

    private record Paint(Surface.Atlas shape,Patina mask,Treads tread,Canopy cover,int[] pixels) {}
    static final class Sheet {
        final Object model;
        final int slot;
        final ResourceLocation name;
        int seen,uploadedAt,drawnWheels;
        boolean tracked;
        float distance;
        private float[] input;
        private DynamicTexture texture;
        private CompletableFuture<Paint> bake;
        private boolean failed;
        Surface.Atlas shape;
        Treads tread;
        Canopy cover;

        Sheet(UUID id,Object key,Supplier<Surface> build,float[] values,int tent){
            model=key;
            slot=slots.nextClearBit(0);
            slots.set(slot);
            name=ResourceLocation.fromNamespaceAndPath(Roadwear.ID,"dynamic/body_"+slot);
            float[] first=values.clone();
            input=first;
            bake=CompletableFuture.supplyAsync(()->{
                Surface map=build.get();
                var tiles=new Treads(map,id);
                var canopy=Canopy.make(tent,map,tiles.height,id);
                var mask=new Patina(map,id,canopy==null?0:tent);
                int[] result=new int[map.width*tiles.height];
                mask.paint(first,result);tiles.paint(first,result);
                if(canopy!=null)canopy.paint(first,result);
                return new Paint(map.atlas(),mask,tiles,canopy,result);
            },pool);
        }
        private Paint ready;
        boolean use(float[] values){
            if(failed)return false;
            if(bake!=null && bake.isDone()) {
                try {
                    ready=bake.join();
                    bake=null;
                    shape=ready.shape;tread=ready.tread;cover=ready.cover;
                    if(shape.faceCount()==0){failed=true;return false;}
                    if(texture==null){
                        texture=new DynamicTexture(shape.width(),tread.height,true);
                        Minecraft.getInstance().getTextureManager().register(name,texture);
                    }
                    var image=texture.getPixels();
                    if(image==null){failed=true;return false;}
                    int[] src=ready.pixels;
                    for(int i=0,y=0;y<tread.height;y++)
                        for(int x=0;x<shape.width();x++)image.setPixelRGBA(x,y,src[i++]);
                    texture.upload();
                    uploadedAt=tick;
                }catch(CompletionException ex){
                    failed=true;
                    log.error("Failed to prepare the surface layer for an exterior mesh",ex.getCause());
                    return false;
                }
            }
            if(bake==null && tick-uploadedAt>=(distance>42?6:distance>22?3:1)) {
                for(int i=0;i<CHANNELS;i++)if(Math.abs(values[i]-input[i])>(i<Weathering.MUD?.000035f:.0028f) ||
                        (values[i]==0 && input[i]!=0) || (values[i]==1 && input[i]!=1)){
                    final Paint job=ready;
                    final float[] v=values.clone();
                    input=v;
                    bake=CompletableFuture.supplyAsync(()->{
                        job.mask.paint(v,job.pixels);
                        job.tread.paint(v,job.pixels);
                        if(job.cover!=null)job.cover.paint(v,job.pixels);
                        return job;
                    },pool);
                    break;
                }
            }
            return texture!=null;
        }
        void close(){
            if(bake!=null)bake.cancel(false);
            if(texture!=null)Minecraft.getInstance().getTextureManager().release(name);
            slots.clear(slot);
        }
    }
    static boolean resident(Entity e,Sheet s){return sheets.get(e.getUUID())==s;}
    static Sheet get(Entity e,Object model,Supplier<Surface> build,float[] values,float distance){
        UUID id=e.getUUID();
        Sheet s=sheets.get(id);
        if(s!=null&&!s.model.equals(model)){
            s.close();sheets.remove(id);s=null;
        }
        if(s==null){
            if(sheets.size()>=LIMIT){
                UUID which=null;
                float score=distance*1.18f;
                for(var x:sheets.entrySet()){
                    var q=x.getValue();
                    float penalty=q.distance+Math.max(0,tick-q.seen-5)*6;
                    if(penalty>score){which=x.getKey();score=penalty;}
                }
                if(which==null)return null;
                sheets.remove(which).close();
            }
            s=new Sheet(id,model,build,values,Canopy.kind(e));
            sheets.put(id,s);
        }
        s.seen=tick;s.distance=distance;
        return s.use(values)?s:null;
    }
}
