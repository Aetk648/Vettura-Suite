package galley;

import com.github.ysbbbbbb.kaleidoscopecookery.api.blockentity.*;
import com.github.ysbbbbbb.kaleidoscopecookery.block.kitchen.*;
import com.github.ysbbbbbb.kaleidoscopecookery.blockentity.kitchen.*;
import com.github.ysbbbbbb.kaleidoscopecookery.crafting.serializer.TeapotRecipeSerializer;
import com.github.ysbbbbbb.kaleidoscopecookery.init.ModBlocks;
import com.github.ysbbbbbb.kaleidoscopecookery.init.ModItems;
import com.github.ysbbbbbb.kaleidoscopecookery.init.ModRecipes;
import com.github.ysbbbbbb.kaleidoscopecookery.item.RecipeBinderItem;
import com.github.ysbbbbbb.kaleidoscopecookery.item.RecipeItem;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.component.DataComponents;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.item.crafting.Ingredient;
import net.minecraft.world.item.crafting.SingleRecipeInput;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.items.ItemHandlerHelper;

/** A mounted station owns a genuine cookery block entity but never enters a level chunk.
 * The host controls when to heat, persist, synchronize and re-position each one. */
public final class Utensils {
    private Utensils() {}

    private static final class Wok extends PotBlockEntity {
        Wok(BlockPos p, BlockState s) { super(p,s); }
        @Override public void refresh() {}
        @Override public void setChanged() {}
        @Override public boolean hasHeatSource(Level level) { return true; }
        @Override public boolean hasOil() { return getBlockState().getValue(PotBlock.HAS_OIL); }
        int stirs;
    }

    private static final class Stock extends StockpotBlockEntity {
        Stock(BlockPos p, BlockState s) { super(p,s); }
        @Override public void refresh() {}
        @Override public void setChanged() {}
        @Override public boolean hasHeatSource(Level level) { return true; }
        @Override public boolean hasLid() { return getBlockState().getValue(StockpotBlock.HAS_LID); }
        int ticks;
    }

    private static final class Board extends ChoppingBoardBlockEntity {
        Board(BlockPos p, BlockState s) { super(p,s); }
        @Override public void refresh() {}
        @Override public void setChanged() {}
        @Override public boolean onCutItem(Level level, LivingEntity cook, ItemStack knife) {
            if (!(cook instanceof ServerPlayer player) || getCurrentCutStack().isEmpty()
                    || getCurrentCutCount()<getMaxCutCount()) return super.onCutItem(level,cook,knife);
            // The native final pickup spawns items at a block centre, which can fall
            // through a vehicle floor. Hand the already rolled results to this cook.
            var regs=level.registryAccess();
            var list=saveWithoutMetadata(regs).getList("ResultItem",Tag.TAG_COMPOUND);
            if (list.isEmpty()) return false;
            var products=list.stream().map(t->ItemStack.parseOptional(regs,(CompoundTag)t)).toList();
            if (products.stream().anyMatch(ItemStack::isEmpty)) return false;
            loadWithComponents(new Board(getBlockPos(),getBlockState()).saveWithoutMetadata(regs),regs);
            for (ItemStack item:products) ItemHandlerHelper.giveItemToPlayer(player,item);
            level.playSound(null,getBlockPos(),SoundEvents.WOOD_PLACE,SoundSource.BLOCKS,1f,2f);
            return true;
        }
    }

    /** One permanent basket. A normal falling steamer may place another basket
     * above it or return itself when empty. Neither operation applies on a shelf. */
    private static final class Basket extends SteamerBlockEntity {
        Basket(BlockPos p, BlockState s) { super(p,s); }
        @Override public void refresh() {}
        @Override public void setChanged() {}
        @Override public boolean hasHeatSource(Level level) { return true; }
        boolean covered() { return getBlockState().getValue(SteamerBlock.HAS_LID); }
        boolean useBasket(ServerPlayer player) {
            ItemStack hand=player.getMainHandItem();
            if (hand.isEmpty() && player.isSecondaryUseActive()) {
                setBlockState(getBlockState().setValue(SteamerBlock.HAS_LID,!covered()));
                level.playSound(null,getBlockPos(),SoundEvents.WOOD_PLACE,SoundSource.BLOCKS,.7f,covered()?1f:1.4f);
                return true;
            }
            if(covered()) return false;
            if(!hand.isEmpty()) return placeFood(level,player,hand);
            return getItems().stream().anyMatch(it->!it.isEmpty()) && takeFood(level,player);
        }
        @Override public void tick(Level level) {
            // Native cookingTick calls static BlockEntity.setChanged on the world
            // and sends block updates. Keep the same recipe/time arrays locally.
            if (!covered()) return;
            var items=getItems();
            var progress=getCookingProgress();
            var time=getCookingTime();
            boolean active=false,ready=false;
            for(int i=0;i<items.size();i++) {
                ItemStack item=items.get(i);
                if(item.isEmpty()) continue;
                if(time[i]<0) { ready=true; continue; }
                active=true;
                if(progress[i]++<time[i]) continue;
                var input=new SingleRecipeInput(item);
                ItemStack result=level.getRecipeManager().getRecipeFor(ModRecipes.STEAMER_RECIPE,input,level)
                    .map(r->r.value().assemble(input,level.registryAccess())).orElse(item);
                if (!result.isEmpty()) {
                    items.set(i,result);
                    time[i]=-1;
                }
            }
            if (active) makeCookingParticles(level,getBlockPos());
            if (ready && level.getGameTime()%5==0) makeRipeParticles(level,getBlockPos());
        }
    }

    /** This slot stores the player's own teapot. Only its cookery fields belong
     * to the simulation; retain the original stack's name and other components. */
    private static final class Kettle extends TeapotBlockEntity {
        private ItemStack vessel=ItemStack.EMPTY;
        private static final List<String> fields=List.of("Input","Result","TeaFluidId","Status","CurrentTick");
        Kettle(BlockPos p, BlockState s) { super(p,s); }
        @Override public void refresh() {}
        @Override public void setChanged() {}
        @Override public boolean hasHeatSource(Level level) { return !vessel.isEmpty(); }
        private CompoundTag fresh() {
            return new Kettle(getBlockPos(),getBlockState()).saveWithoutMetadata(level.registryAccess());
        }
        boolean install(ServerPlayer player) {
            ItemStack held=player.getMainHandItem();
            if(!held.is(ModItems.TEAPOT.get()) || !vessel.isEmpty()) return false;
            var itemData=held.getOrDefault(DataComponents.BLOCK_ENTITY_DATA,CustomData.EMPTY).copyTag();
            var current=fresh();
            for(String key:fields) if(itemData.contains(key)) current.put(key,itemData.get(key).copy());
            loadWithComponents(current,level.registryAccess());
            vessel=held.split(1);
            // Only the active BE may own these contents until retrieval.
            for(String key:fields) itemData.remove(key);
            if(itemData.isEmpty()) vessel.remove(DataComponents.BLOCK_ENTITY_DATA);
            else vessel.set(DataComponents.BLOCK_ENTITY_DATA,CustomData.of(itemData));
            level.playSound(null,getBlockPos(),SoundEvents.LANTERN_PLACE,SoundSource.BLOCKS,.55f,1f);
            return true;
        }
        @Override public boolean takeTeapot(Level level, LivingEntity cook) {
            if(!(cook instanceof ServerPlayer player) || vessel.isEmpty() || getStatus()==ITeapot.PROCESSING)
                return false;
            // Cookery normally removes its world block and makes a new item.
            // Merge its prepared contents onto exactly the one installed item.
            var drops=getDrops();
            var prepared=drops.stream().filter(it->it.is(ModItems.TEAPOT.get())).reduce((a,b)->b);
            if(prepared.isEmpty()) return false;
            var result=vessel.copy();
            var tag=result.getOrDefault(DataComponents.BLOCK_ENTITY_DATA,CustomData.EMPTY).copyTag();
            var data=prepared.get().getOrDefault(DataComponents.BLOCK_ENTITY_DATA,CustomData.EMPTY).copyTag();
            if(getStatus()==ITeapot.PUT_INGREDIENT && TeapotRecipeSerializer.EMPTY_TEA_FLUID.equals(getTeaFluidId()))
                data.remove(TEA_FLUID_ID);
            for(String key:fields) if(data.contains(key)) tag.put(key,data.get(key).copy());
            if(tag.size()==1 && tag.contains("id")) tag.remove("id");
            if(tag.isEmpty()) result.remove(DataComponents.BLOCK_ENTITY_DATA);
            else BlockItem.setBlockEntityData(result,ModBlocks.TEAPOT_BE.get(),tag);
            loadWithComponents(fresh(),level.registryAccess());
            vessel=ItemStack.EMPTY;
            ItemHandlerHelper.giveItemToPlayer(player,result,player.getInventory().selected);
            for(var other:drops) if(other!=prepared.get()) ItemHandlerHelper.giveItemToPlayer(player,other);
            level.playSound(null,getBlockPos(),SoundEvents.LANTERN_BREAK,SoundSource.BLOCKS,.6f,1f);
            return true;
        }
    }

    public static boolean installed(BlockEntity be) {
        return be!=null && (!(be instanceof Kettle k) || !k.vessel.isEmpty());
    }

    public static BlockEntity create(String kind,Level level,BlockPos pos,CompoundTag saved) {
        BlockEntity be=switch(kind) {
            case "pot" -> new Wok(pos,ModBlocks.POT.get().defaultBlockState());
            case "stockpot" -> new Stock(pos,ModBlocks.STOCKPOT.get().defaultBlockState());
            case "chopping_board" -> new Board(pos,ModBlocks.CHOPPING_BOARD.get().defaultBlockState());
            case "steamer" -> new Basket(pos,ModBlocks.STEAMER.get().defaultBlockState()
                .setValue(SteamerBlock.HALF,true).setValue(SteamerBlock.HAS_LID,false));
            case "teapot" -> new Kettle(pos,ModBlocks.TEAPOT.get().defaultBlockState());
            default -> throw new IllegalArgumentException("Unknown galley station "+kind);
        };
        be.setLevel(level);
        if(!saved.isEmpty()) update(be,saved);
        return be;
    }

    public static void update(BlockEntity be,CompoundTag saved) {
        var regs=be.getLevel().registryAccess();
        if(be instanceof Wok wok) {
            wok.setBlockState(wok.getBlockState()
                .setValue(PotBlock.HAS_OIL,saved.getBoolean("HasOil"))
                .setValue(PotBlock.SHOW_OIL,saved.getBoolean("ShowOil")));
            wok.stirs=saved.getInt("StirFryCount");
        } else if(be instanceof Stock stock) {
            stock.setBlockState(stock.getBlockState().setValue(StockpotBlock.HAS_LID,saved.getBoolean("HasLid")));
            stock.ticks=saved.getInt("CurrentTick");
            stock.visuals=null;
            stock.renderEntity=null;
        } else if(be instanceof Basket basket) {
            basket.setBlockState(basket.getBlockState().setValue(SteamerBlock.HAS_LID,saved.getBoolean("HasLid")));
        } else if(be instanceof Kettle k) {
            var item=ItemStack.parseOptional(regs,saved.getCompound("MountedTeapot"));
            k.vessel=item.is(ModItems.TEAPOT.get())?item.copyWithCount(1):ItemStack.EMPTY;
            if(!installed(k)) saved=k.fresh();
        }
        be.loadWithComponents(saved,regs);
    }

    public static CompoundTag save(BlockEntity be) {
        var regs=be.getLevel().registryAccess();
        CompoundTag tag=be.saveWithoutMetadata(regs);
        if(be instanceof Wok wok) {
            tag.putBoolean("HasOil",wok.hasOil());
            tag.putBoolean("ShowOil",wok.getBlockState().getValue(PotBlock.SHOW_OIL));
        } else if(be instanceof Stock stock) tag.putBoolean("HasLid",stock.hasLid());
        else if(be instanceof Basket basket) {
            tag.putBoolean("HasLid",basket.covered());
            // Native int-array NBT retains references to the active cooking buffers.
            return tag.copy();
        }
        else if(be instanceof Kettle k) tag.put("MountedTeapot",k.vessel.saveOptional(regs));
        return tag;
    }

    /** Refuse to run native code if the scoped level view is unavailable. */
    private static boolean mounted(BlockEntity be) {
        Level level=be.getLevel();
        var pos=be.getBlockPos();
        return level!=null && !level.isClientSide() && Scope.at(level,pos)==be
            && level.getBlockEntity(pos)==be && level.getBlockState(pos)==be.getBlockState();
    }

    public static boolean use(BlockEntity be,ServerPlayer player) {
        if(!mounted(be) || player.level()!=be.getLevel()) return false;
        if(be instanceof Kettle k && !installed(k)) return k.install(player);
        if(be instanceof Basket basket) return basket.useBasket(player);
        var pos=be.getBlockPos();
        var hit=new BlockHitResult(Vec3.atCenterOf(pos),Direction.UP,pos,false);
        var hand=InteractionHand.MAIN_HAND;
        var held=player.getMainHandItem();
        var level=be.getLevel();
        var state=be.getBlockState();
        if((be instanceof Wok || be instanceof Stock)
                && (held.getItem() instanceof RecipeItem || held.getItem() instanceof RecipeBinderItem)) {
            var context=new UseOnContext(player,hand,hit);
            return held.getItem().useOn(context).consumesAction();
        }
        if (be instanceof Stock stock && stock.hasLid() && !held.isEmpty()) {
            // Native code drops the lid entity into the floor when both hands are full.
            player.displayClientMessage(line("请先空手揭盖，收好锅盖"),true);
            return false;
        }
        var result=switch(state.getBlock()) {
            case PotBlock block -> block.useItemOn(held,state,level,pos,player,hand,hit);
            case StockpotBlock block -> block.useItemOn(held,state,level,pos,player,hand,hit);
            case ChoppingBoardBlock block -> block.useItemOn(held,state,level,pos,player,hand,hit);
            case TeapotBlock block -> block.useItemOn(held,state,level,pos,player,hand,hit);
            default -> throw new IllegalArgumentException("Unknown galley utensil");
        };
        return result.consumesAction();
    }

    public static void tick(BlockEntity be) {
        if(!mounted(be)) return;
        var level=be.getLevel();
        if(be instanceof Wok wok && wok.hasOil()) wok.tick(level);
        else if(be instanceof Stock stock) stock.tick(level);
        else if(be instanceof Basket basket) basket.tick(level);
        else if(be instanceof Kettle k && installed(k)) k.tick(level);
    }

    private static String time(int ticks) {
        return Math.max(0,(ticks+19)/20)+" 秒";
    }
    private static MutableComponent line(String text) { return Component.literal(text); }
    private static Component output(ItemStack dish,String suffix) {
        return dish.getHoverName().copy().append(" · "+suffix);
    }

    /** Keep in-world prompts short. For progress present only in native NBT,
     * read the values cached from the last client sync instead of encoding per frame. */
    public static Component status(BlockEntity be) {
        if(be instanceof Wok pan) {
            if(!pan.hasOil()) return line("炒锅 · 放入油脂");
            String left=time(pan.getCurrentTick());
            return switch (pan.getStatus()) {
                case IPot.COOKING -> {
                    int n=pan.getLevel().isClientSide()?pan.stirs:save(be).getInt("StirFryCount");
                    yield line((n>0?"还需翻炒 "+n+" 次":"等待出锅")+" · "+left);
                }
                case IPot.FINISHED, IPot.BURNT -> {
                    boolean burnt=pan.getStatus()==IPot.BURNT;
                    var item=burnt?line("已烧焦"):pan.getResult().getHoverName().copy();
                    if(!pan.hasCarrier()) yield item.append(" · 潜行用锅铲盛出 · "+left);
                    Tag carrier=save(be).get("Carrier");
                    var choices=carrier==null?new ItemStack[0]:Ingredient.CODEC.parse(NbtOps.INSTANCE,carrier)
                        .result().orElse(Ingredient.EMPTY).getItems();
                    Component name=choices.length>0?choices[0].getHoverName():line("容器");
                    yield item.append(" · ").append(name).append(" ×"+(burnt?1:pan.getResult().getCount())+" · "+left);
                }
                default -> line(pan.isEmpty()?"已下油 · 加入食材":"食材 "+pan.countIngredients()+"/9 · 用锅铲翻炒");
            };
        }
        if(be instanceof Stock pot) {
            if(pot.hasLid()) {
                if(pot.getStatus()==IStockpot.FINISHED) return line("已炖好 · 空手揭盖");
                if(pot.getStatus()!=IStockpot.COOKING) return line("汤锅 · 空手揭盖");
                int ticks=pot.getLevel().isClientSide()?pot.ticks:save(be).getInt("CurrentTick");
                return line("炖煮中 · "+time(ticks));
            }
            if(pot.getStatus()==IStockpot.PUT_SOUP_BASE) return line("汤锅 · 加入水或汤底");
            if(pot.getStatus()==IStockpot.COOKING) return line("已暂停 · 盖上锅盖继续");
            if(pot.getStatus()==IStockpot.FINISHED) {
                if(pot.getSyrupUses()>0) return line("糖浆 · 可蘸 "+pot.getSyrupUses()+" 次");
                Ingredient carrier=pot.getCarrier(be.getLevel());
                var candidates=carrier.getItems();
                if(candidates.length==0) return output(pot.getResult(),"取出 "+pot.getTakeoutCount()+" 份");
                return pot.getResult().getHoverName().copy().append(" · 用").append(candidates[0].getHoverName())
                    .append("盛出 · 剩 "+pot.getTakeoutCount()+" 份");
            }
            return line(pot.isEmpty()?"已有汤底 · 加入食材":"食材 "+pot.countIngredients()+"/9 · 盖上锅盖");
        }
        if(be instanceof Board board) {
            var item=board.getCurrentCutStack();
            int cut=board.getCurrentCutCount(),max=board.getMaxCutCount();
            if(item.isEmpty()) return line("砧板 · 放上食材");
            if(cut>=max) return line("已切好 · 取走成品");
            return output(item,"用菜刀切 "+cut+"/"+max);
        }
        if(be instanceof Basket basket) {
            int count=0,ready=0,remaining=0;
            for(int i=0;i<basket.getItems().size();i++) {
                if(basket.getItems().get(i).isEmpty()) continue;
                count++;
                if(basket.getCookingTime()[i]<0) ready++;
                remaining=Math.max(remaining,basket.getCookingTime()[i]-basket.getCookingProgress()[i]);
            }
            if(basket.covered()) return count==0 || count==ready ?
                line((count>0?"已蒸熟":"蒸笼")+" · 潜行空手揭盖"):line("蒸制中 · "+time(remaining));
            if(count==0) return line("蒸笼 · 放上食材");
            if(count==ready) return line("已蒸熟 · 空手取出");
            return line("食材 "+count+"/4 · 潜行空手合盖");
        }
        if(be instanceof Kettle kettle) {
            if(!installed(be)) return line("茶座 · 放上自己的茶壶");
            if(kettle.getStatus()==ITeapot.FINISHED) return output(kettle.getResult(),"空手取回茶壶");
            if(kettle.getStatus()==ITeapot.PROCESSING) return line("煮茶中 · "+time(kettle.getCurrentTick()));
            if(TeapotRecipeSerializer.EMPTY_TEA_FLUID.equals(kettle.getTeaFluidId())) return line("茶壶 · 加入水或茶底");
            return line(kettle.getInput().isEmpty()?"茶壶 · 加入原料":"等待冲泡 · "+time(kettle.getCurrentTick()));
        }
        return Component.empty();
    }
}
