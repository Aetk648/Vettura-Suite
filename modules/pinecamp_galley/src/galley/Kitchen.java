package galley;

import com.antaurora.vettura.api.VetturaVehicle;
import com.antaurora.vettura.vehicle.PickupTruckEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.CampfireCookingRecipe;
import net.minecraft.world.item.crafting.RecipeHolder;
import net.minecraft.world.item.crafting.RecipeType;
import net.minecraft.world.item.crafting.SingleRecipeInput;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import outrider.Cabin;
import java.util.List;
import java.util.WeakHashMap;

public final class Kitchen {
    private Kitchen(){}
    static final String KEY="pinecamp_galley:counter";
    static final List<String> MODES=List.of("grill","pot","stockpot","chopping_board","steamer","teapot");
    static final List<String> LABELS=List.of("烤架","炒锅","汤锅","菜板","蒸笼","茶壶");
    static String label(String name){return LABELS.get(Math.max(0,MODES.indexOf(name)));}
    // Render surface, virtual heat source and selection bounds share a vehicle-local frame.
    enum Hob {
        SIDE(new Vec3(.827,2.361,.115),2.398,new AABB(.50,2.241,-.145,1.123,2.886,.529)),
        FRONT(new Vec3(.08,1.555,-1.71),1.59,new AABB(-.16,1.461,-1.95,.341,2.029,-1.427));
        final Vec3 base;
        final double heatY;
        final AABB target;
        Hob(Vec3 base,double heatY,AABB target){
            this.base=base;this.heatY=heatY;this.target=target;
        }
    }
    static Hob hob(PickupTruckEntity truck){
        var id=truck.vehicleType().id;
        return id.getNamespace().equals("coastline") && (id.getPath().equals("azure")||id.getPath().equals("sage"))
            ? Hob.FRONT : Hob.SIDE;
    }
    // The right bunk divider and its grab rail start immediately aft of the counter.
    private static final AABB LOWER=new AABB(.418,1.842,.551,1.121,2.103,2.737);
    private static final AABB UPPER=new AABB(.418,2.561,.551,1.121,2.894,2.737);
    private static final AABB DIVIDER=new AABB(.423,1.413,.537,1.155,3.263,.599);
    private static final WeakHashMap<PickupTruckEntity,Runtime> tools=new WeakHashMap<>();
    private static final class Runtime {
        final String kind;
        final CompoundTag data;
        final BlockEntity be;
        Runtime(PickupTruckEntity truck,CompoundTag tag,String mode,BlockPos pos) {
            kind=mode;
            data=tag;
            be=Utensils.create(mode,truck.level(),pos,tag.getCompound(mode).copy());
        }
    }

    // A vehicle's NeoForgeData is the only persistent storage. Caches are disposable.
    public static CompoundTag tag(PickupTruckEntity t){return t.getPersistentData().getCompound(KEY);}
    public static String mode(PickupTruckEntity t) {
        String k=tag(t).getString("mode");
        return MODES.contains(k)?k:"grill";
    }
    public static void forget(PickupTruckEntity t){tools.remove(t);}
    static void reset(){tools.clear();}
    static Vec3 point(PickupTruckEntity t){
        Hob h=hob(t);
        return t.point(-h.base.z,h.base.x,h.heatY);
    }
    static BlockPos anchor(PickupTruckEntity t){return BlockPos.containing(point(t));}
    public static BlockEntity tool(PickupTruckEntity t){
        String k=mode(t);
        if(k.equals("grill"))return null;
        CompoundTag data=tag(t);
        Runtime r=tools.get(t);
        BlockPos pos=anchor(t);
        if(r==null||r.data!=data||!k.equals(r.kind)||r.be.getLevel()!=t.level()||!r.be.getBlockPos().equals(pos)){
            r=new Runtime(t,data,k,pos);
            tools.put(t,r);
        }
        return r.be;
    }
    static void save(CompoundTag d,String k,BlockEntity be){
        CompoundTag stored=Scope.run(be,()->Utensils.save(be));
        if(!d.getCompound(k).equals(stored)) d.put(k,stored);
    }
    public static PickupTruckEntity aim(Player player) {
        if(player==null||!player.isAlive()||player.isSpectator()||player.isSleeping()||player.isPassenger())return null;
        VetturaVehicle v=Cabin.nearby(player);
        if(!Cabin.inside(player,v))return null;
        PickupTruckEntity truck=(PickupTruckEntity)v.entity();
        Hob h=hob(truck);
        Vec3 a=Cabin.eyes(player,v), b=a.add(Cabin.look(player,v).scale(2.36));
        if(h==Hob.FRONT){
            // The open burner lid belongs to the hob. Ignore rays from the washroom or rear bunks.
            return a.z> -1.42 && a.z<.60 && a.x>-.27 && h.target.clip(a,b).isPresent() ? truck : null;
        }
        if(a.x>.50||a.z<-.824||a.z>1.46)return null;
        Vec3 hit=h.target.clip(a,b).orElse(null);
        if(hit==null || DIVIDER.clip(a,hit).isPresent())return null;
        // Keep the same full reach as Outrider's bed picker on grazing side shots.
        if(a.z>=.361){
            Vec3 end=a.add(Cabin.look(player,v).scale(2.65));
            if(LOWER.contains(a)||LOWER.clip(a,end).isPresent())return null;
            if(v.model().getPath().equals("ural") &&
                    (UPPER.contains(a)||UPPER.clip(a,end).isPresent()))return null;
        }
        return truck;
    }
    private static boolean tell(ServerPlayer p,String text){
        p.displayClientMessage(Component.literal(text),true);return false;
    }
    // Server derives both the car and the selected station. Never accept a client item or position.
    public static boolean press(ServerPlayer p,boolean next){
        if(p.containerMenu!=p.inventoryMenu)return false;
        PickupTruckEntity t=aim(p);
        if(t==null)return false;
        var v=Cabin.from(t);
        if(!Cabin.parked(v))return tell(p,"请停稳车辆再使用灶台");
        if(!Cabin.canUse(p,v))return tell(p,"请先解锁房车");
        CompoundTag d=tag(t);
        if(!t.getPersistentData().contains(KEY,10))t.getPersistentData().put(KEY,d);
        String k=mode(t);
        boolean ok;
        if(next){
            int i=Math.floorMod(MODES.indexOf(k)+(p.isShiftKeyDown()?-1:1),MODES.size());
            d.putString("mode",MODES.get(i));
            forget(t);
            if(i!=0)save(d,MODES.get(i),tool(t));
            sound(t,SoundEvents.IRON_TRAPDOOR_CLOSE,.83f);
            ok=true;
        }else if("grill".equals(k)){
            ok=grillUse(t,d,p);
        }else{
            BlockEntity be=tool(t);
            try{ok=Scope.run(be,()->Utensils.use(be,p));}
            finally{save(d,k,be);}
        }
        Galley.sync(t);
        return ok;
    }

    static ItemStack food(PickupTruckEntity t,CompoundTag d){
        return ItemStack.parseOptional(t.registryAccess(),d.getCompound("food"));
    }
    static boolean done(CompoundTag d){return d.getBoolean("ready");}
    private static RecipeHolder<CampfireCookingRecipe> recipe(PickupTruckEntity t, ItemStack stack){
        return t.level().getRecipeManager().getRecipeFor(RecipeType.CAMPFIRE_COOKING,new SingleRecipeInput(stack),t.level()).orElse(null);
    }
    private static void sound(PickupTruckEntity t,net.minecraft.sounds.SoundEvent event,float pitch) {
        Vec3 pt=point(t);
        t.level().playSound(null,pt.x,pt.y,pt.z,event,SoundSource.BLOCKS,.46f,pitch);
    }
    private static boolean grillUse(PickupTruckEntity t,CompoundTag d,ServerPlayer p){
        ItemStack hand=p.getMainHandItem();
        if(d.contains("food")){
            if(!hand.isEmpty())return tell(p,"请空手右键拿取食物");
            ItemStack cooked=food(t,d);
            if(cooked.isEmpty())return tell(p,"无法读取食材，已保留原数据");
            d.remove("food");d.remove("ready");d.remove("time");d.remove("duration");
            p.getInventory().placeItemBackInInventory(cooked);
            sound(t,SoundEvents.ITEM_PICKUP,1.03f);
            return true;
        }
        if(hand.isEmpty())return tell(p,"手持可用营火烤制的食材，右键放上烤架");
        ItemStack one=hand.copyWithCount(1);
        var holder=recipe(t,one);
        if(holder==null)return tell(p,"烤架使用营火配方，请换食材或切换厨具");
        d.put("food",one.save(t.registryAccess()));
        d.putInt("time",0); d.putInt("duration",Math.max(1,holder.value().getCookingTime()));
        d.putBoolean("ready",false);
        if(!p.getAbilities().instabuild)hand.shrink(1);
        sound(t,SoundEvents.FIRE_EXTINGUISH,1.43f);
        return true;
    }
    private static void grillTick(PickupTruckEntity t, CompoundTag d){
        if(!d.contains("food") || done(d))return;
        int time=d.getInt("time")+1;
        if(time%22==1 && t.level() instanceof ServerLevel level){
            Vec3 pt=point(t);
            level.sendParticles(ParticleTypes.SMOKE,pt.x,pt.y+.083,pt.z,1,.042,.011,.042,.006);
            if(time%110==1)sound(t,SoundEvents.CAMPFIRE_CRACKLE,1.23f);
        }
        if(time>=d.getInt("duration")){
            ItemStack raw=food(t,d);
            if(raw.isEmpty())return;
            var holder=recipe(t,raw);
            ItemStack result=holder==null ? ItemStack.EMPTY :
                holder.value().assemble(new SingleRecipeInput(raw),t.registryAccess());
            if(result.isEmpty())return;
            d.put("food",result.save(t.registryAccess()));
            d.putBoolean("ready",true);
            sound(t,SoundEvents.FIRE_EXTINGUISH,1.15f);
        }
        d.putInt("time",time);
        if(done(d)||time%10==0||time==1)Galley.sync(t);
    }
    public static void cook(PickupTruckEntity t){
        if(t.isRemoved()||t.level().isClientSide||!t.getPersistentData().contains(KEY,10))return;
        var v=Cabin.from(t);
        if(v==null||!Cabin.parked(v))return;
        CompoundTag d=tag(t);
        String k=mode(t);
        if(k.equals("grill")){grillTick(t,d);return;}
        BlockEntity be=tool(t);
        Scope.run(be,()->{Utensils.tick(be);return true;});
        save(d,k,be);
        if((t.tickCount&3)==0)Galley.syncChanged(t);
    }
    static Component status(PickupTruckEntity t,CompoundTag d){
        if(!mode(t).equals("grill")){
            BlockEntity be=tool(t);
            return Scope.run(be,()->Utensils.status(be));
        }
        if(!d.contains("food"))return Component.literal("手持食材放上烤架");
        var name=food(t,d).getHoverName().copy();
        if(done(d))return name.append(" · 已烤好，空手取出");
        int n=Math.max(0,d.getInt("duration")-d.getInt("time"));
        return name.append(" · 还需 "+((n+19)/20)+" 秒");
    }
}
